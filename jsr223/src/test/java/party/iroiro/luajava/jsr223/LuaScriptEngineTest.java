package party.iroiro.luajava.jsr223;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import party.iroiro.luajava.Lua;
import party.iroiro.luajava.lua54.Lua54;
import party.iroiro.luajava.value.LuaValue;

import javax.script.*;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LuaScriptEngineTest {
    private static LuaScriptEngine lua;

    @BeforeAll
    static void init() {
        ScriptEngineManager manager = new ScriptEngineManager();
        lua = (LuaScriptEngine) manager.getEngineByExtension("lua");
    }

    @Test
    public void scriptEngineFactoryTest() {
        ScriptEngineManager manager = new ScriptEngineManager();
        assertInstanceOf(LuaScriptEngine.class, manager.getEngineByExtension("lua"));
        assertInstanceOf(LuaScriptEngine.class, manager.getEngineByName("lua54"));
        assertInstanceOf(LuaScriptEngine.class, manager.getEngineByMimeType("text/x-lua"));
        assertInstanceOf(LuaScriptEngine.class, manager.getEngineByExtension("lua"));
    }

    @Test
    public void evalTest() throws ScriptException {
        LuaValue[] values = (LuaValue[]) lua.eval("assert('Hello')");
        assertNull(values);
        values = (LuaValue[]) lua.eval("return 1");
        assertEquals(1, values.length);
        assertEquals(1., values[0].toJavaObject());

        values = (LuaValue[]) lua.eval(new StringReader("assert('Hello')"));
        assertNull(values);
    }

    @Test
    public void compiledTest() throws ScriptException {
        LuaValue[] values = (LuaValue[]) ((Compilable) lua).compile("assert('Hello')").eval();
        assertNull(values);
        values = (LuaValue[]) ((Compilable) lua).compile("return 1").eval();
        assertEquals(1., values[0].toJavaObject());
        values = (LuaValue[]) ((Compilable) lua).compile(new StringReader("return 1")).eval();
        assertEquals(1., values[0].toJavaObject());
    }

    @Test
    public void scopeTest() throws ScriptException {
        lua.setBindings(null, ScriptContext.GLOBAL_SCOPE);
        lua.eval("assert(true)");
        lua.setBindings(new SimpleBindings(), ScriptContext.GLOBAL_SCOPE);
        lua.getBindings(ScriptContext.GLOBAL_SCOPE).put("javaTest1", "scopeTest");
        lua.getBindings(ScriptContext.ENGINE_SCOPE).put("javaTest2", "scopeTest");
        assertDoesNotThrow(() -> lua.eval("assert(javaTest1 .. javaTest2)"));

        SimpleScriptContext emptyCtx = new SimpleScriptContext() {
            @Override
            public Bindings getBindings(int scope) {
                return null;
            }
        };
        assertNull(lua.eval("assert(true)", emptyCtx));
    }

    @Test
    public void detachedValueTest() throws ScriptException {
        LuaValue[] tableValues = (LuaValue[]) lua.eval("return {a = 1, b = 'hi'}");
        assertEquals(1, tableValues.length);
        assertEquals(Lua.LuaType.TABLE, tableValues[0].type());
        Object obj = tableValues[0].toJavaObject();
        assertInstanceOf(Map.class, obj);
        assertEquals(1.0, ((Map<?, ?>) obj).get("a"));
        assertEquals("hi", ((Map<?, ?>) obj).get("b"));
        assertTrue(tableValues[0].toString().contains("a=1.0"));
        try (Lua L = new Lua54()) {
            tableValues[0].push(L);
            L.getField(-1, "b");
            assertEquals("hi", L.toString(-1));
        }

        LuaValue[] udValues = (LuaValue[]) lua.eval("return java.import('java.lang.StringBuilder')('ok')");
        assertEquals(1, udValues.length);
        assertEquals(Lua.LuaType.USERDATA, udValues[0].type());
        assertEquals("ok", udValues[0].toJavaObject().toString());

        LuaValue[] fnValues = (LuaValue[]) lua.eval("return function() return 1 end");
        assertEquals(1, fnValues.length);
        assertEquals(Lua.LuaType.FUNCTION, fnValues[0].type());
        assertEquals("detached FUNCTION", fnValues[0].toString());
        assertThrows(IllegalStateException.class, fnValues[0]::toJavaObject);
        try (Lua L = new Lua54()) {
            assertThrows(IllegalStateException.class, () -> fnValues[0].push(L));
        }
    }

    @Test
    public void exceptionTest() {
        assertThrows(ScriptException.class, () ->
                lua.eval("print(nil .. 1)"));
        assertThrows(NullPointerException.class, () -> lua.eval((Reader) null));
        //noinspection NullableProblems
        assertThrows(ScriptException.class, () -> lua.eval(new Reader() {
            @Override
            public int read(char[] chars, int i, int i1) {
                return -1;
            }

            @Override
            public void close() throws IOException {
                throw new IOException();
            }
        }));
        assertThrows(ScriptException.class, () -> lua.eval(new Reader() {
            @Override
            public int read(char[] chars, int i, int i1) throws IOException {
                throw new IOException("read failed");
            }

            @Override
            public void close() {
            }
        }));

        Compilable compilable = lua;
        assertThrows(ScriptException.class, () ->
                compilable.compile("((("));
        assertThrows(ScriptException.class, () ->
                compilable.compile("print(nil .. 1)").eval());

        assertThrows(ScriptException.class,
                () -> new LuaScriptEngine("nonsense", null).eval("print()"));
    }

    @Test
    public void stubTest() {
        assertInstanceOf(LuaScriptEngineFactory.class, lua.getFactory());
        assertInstanceOf(SimpleScriptContext.class, lua.getContext());
        assertInstanceOf(SimpleBindings.class, lua.createBindings());
    }
}
