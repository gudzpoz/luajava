package party.iroiro.luajava.jsr223;

import party.iroiro.luajava.ClassPathLoader;
import party.iroiro.luajava.Consts;
import party.iroiro.luajava.Lua;
import party.iroiro.luajava.LuaException;
import party.iroiro.luajava.util.ClassUtils;
import party.iroiro.luajava.value.AbstractLuaValue;
import party.iroiro.luajava.value.ImmutableLuaValue;
import party.iroiro.luajava.value.LuaValue;

import javax.script.*;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.stream.Collectors;

public final class LuaScriptEngine extends AbstractScriptEngine implements ScriptEngine, Compilable {
    private final String luaClass;
    private final LuaScriptEngineFactory factory;

    LuaScriptEngine(String luaClass, LuaScriptEngineFactory factory) {
        this.luaClass = luaClass;
        this.factory = factory;
    }

    private Lua getLua() throws ScriptException {
        try {
            Lua L = (Lua) ClassUtils.forName(luaClass).newInstance();
            L.setExternalLoader(new ClassPathLoader());
            L.openLibraries();
            return L;
        } catch (InstantiationException | IllegalAccessException | ClassNotFoundException e) {
            throw new ScriptException(e);
        }
    }

    private void putContext(Lua L, ScriptContext scriptContext) {
        Bindings global = scriptContext.getBindings(ScriptContext.GLOBAL_SCOPE);
        if (global != null) {
            global.forEach((k, v) -> {
                L.push(v, Lua.Conversion.SEMI);
                L.setGlobal(k);
            });
        }
        Bindings engine = scriptContext.getBindings(ScriptContext.ENGINE_SCOPE);
        if (engine != null) {
            engine.forEach((k, v) -> {
                L.push(v, Lua.Conversion.SEMI);
                L.setGlobal(k);
            });
        }
    }

    private static LuaValue[] detachValues(Lua L, LuaValue[] values) {
        for (int i = 0; i < values.length; i++) {
            LuaValue v = values[i];
            if (v == null || v instanceof ImmutableLuaValue) {
                continue;
            }
            Lua.LuaType type = v.type();
            if (type == Lua.LuaType.TABLE || type == Lua.LuaType.USERDATA) {
                Object materialized = v.toJavaObject();
                values[i] = new DetachedLuaValue(L, type, materialized, true);
            } else {
                values[i] = new DetachedLuaValue(L, type, null, false);
            }
        }
        return values;
    }

    private static final class DetachedLuaValue extends AbstractLuaValue<Lua> {
        private final Object value;
        private final boolean materialized;

        private DetachedLuaValue(Lua L, Lua.LuaType type, Object value, boolean materialized) {
            super(L, type);
            this.value = value;
            this.materialized = materialized;
        }

        @Override
        public void push(Lua target) {
            if (!materialized) {
                throw new IllegalStateException(
                        "Lua state is closed; cannot push live " + type + " after JSR-223 eval()");
            }
            target.push(value, Lua.Conversion.FULL);
        }

        @Override
        public Object toJavaObject() {
            if (!materialized) {
                throw new IllegalStateException(
                        "Lua state is closed; cannot access live " + type + " after JSR-223 eval()");
            }
            return value;
        }

        @Override
        public String toString() {
            return materialized ? String.valueOf(value) : ("detached " + type);
        }
    }

    @Override
    public Object eval(String script, ScriptContext scriptContext) throws ScriptException {
        assertNotNull(script, "script");
        assertNotNull(scriptContext, "context");
        try (Lua L = getLua()) {
            putContext(L, scriptContext);
            LuaValue[] values = detachValues(L, L.eval(script));
            return values.length == 0 ? null : values;
        } catch (LuaException e) {
            throw new ScriptException(e);
        }
    }

    @Override
    public Object eval(Reader reader, ScriptContext scriptContext) throws ScriptException {
        return eval(readAll(reader), scriptContext);
    }

    private String readAll(Reader reader) throws ScriptException {
        assertNotNull(reader, "reader");
        try (BufferedReader bufferedReader = new BufferedReader(reader)) {
            return bufferedReader.lines().collect(Collectors.joining("\n"));
        } catch (IOException e) {
            throw new ScriptException(e);
        } catch (UncheckedIOException e) {
            throw new ScriptException(e.getCause() != null ? e.getCause() : e);
        }
    }

    @Override
    public Bindings createBindings() {
        return new SimpleBindings();
    }

    @Override
    public ScriptEngineFactory getFactory() {
        return factory;
    }

    private static <T> void assertNotNull(T t, String name) {
        if (t == null) {
            throw new NullPointerException(name + " must not be null");
        }
    }

    @Override
    public CompiledScript compile(String s) throws ScriptException {
        assertNotNull(s, "script");
        try (Lua L = getLua()) {
            L.load(s);
            ByteBuffer dump = L.dump();
            if (dump == null) {
                throw new ScriptException("Unable to dump compiled Lua script");
            }
            return new CompiledScript() {
                @Override
                public Object eval(ScriptContext scriptContext) throws ScriptException {
                    assertNotNull(scriptContext, "context");
                    try (Lua L = getLua()) {
                        putContext(L, scriptContext);
                        int top = L.getTop();
                        L.load(dump.duplicate(), "CompiledScript");
                        L.pCall(0, Consts.LUA_MULTRET);
                        int returnCount = L.getTop() - top;
                        LuaValue[] returnValues = new LuaValue[returnCount];
                        for (int i = 0; i < returnCount; i++) {
                            returnValues[returnCount - i - 1] = L.get();
                        }
                        detachValues(L, returnValues);
                        return returnValues.length == 0 ? null : returnValues;
                    } catch (LuaException e) {
                        throw new ScriptException(e);
                    }
                }

                @Override
                public ScriptEngine getEngine() {
                    return LuaScriptEngine.this;
                }
            };
        } catch (LuaException e) {
            throw new ScriptException(e);
        }
    }

    @Override
    public CompiledScript compile(Reader reader) throws ScriptException {
        return compile(readAll(reader));
    }
}
