package party.iroiro.luajava.luaj;

import org.luaj.vm2.*;
import party.iroiro.luajava.Lua;
import party.iroiro.luajava.luaj.values.JavaObject;

import java.util.ArrayList;
import java.util.List;

import static party.iroiro.luajava.luaj.LuaJConsts.LUA_REGISTRYINDEX;

public class LuaJState {
    public static final int MAX_STACK_SLOTS = 2048;
    /**
     * A pseudo-address used by {@link LuaJNatives}.
     * One may use it against {@link LuaJInstances} to fetch
     * the corresponding {@link LuaJState}.
     */
    protected final int address;
    /**
     * Lua ID used by the main LuaJava library.
     */
    protected final int lid;
    protected final Globals globals;
    protected final LuaThread thread;
    protected final List<List<LuaValue>> luaStacks;
    protected final LuaTable registry;
    protected final List<Integer> childAddresses;

    protected final LuaTable jObjectMetatable = JavaMetatables.objectMetatable();
    protected final LuaTable jClassMetatable = JavaMetatables.classMetatable();
    protected final LuaTable jArrayMetatable = JavaMetatables.arrayMetatable();

    protected LuaJState(int address, int lid, Globals globals,
                        LuaThread thread, LuaJState parent) {
        this.address = address;
        this.lid = lid;
        this.globals = globals;
        this.thread = thread;
        luaStacks = new ArrayList<>();
        luaStacks.add(new ArrayList<>());
        registry = (parent == null ? LuaValue.tableOf() : parent.registry);
        childAddresses = (parent == null ? new ArrayList<Integer>() : parent.childAddresses);
    }

    protected List<LuaValue> stack() {
        if (luaStacks.isEmpty()) {
            throw new IllegalStateException();
        }
        int size = luaStacks.size();
        return luaStacks.get(size - 1);
    }

    public int getTop() {
        return stack().size();
    }

    public void setTop(int top) {
        List<LuaValue> stack = stack();
        if (top < 0) {
            top = stack.size() + top + 1;
            if (top < 0) {
                top = 0;
            }
        }
        if (top == 0) {
            stack.clear();
        } else if (top <= stack.size()) {
            pop(stack.size() - top);
        } else {
            int diff = top - stack.size();
            for (int i = 0; i < diff; i++) {
                push(LuaValue.NIL);
            }
        }
    }

    public LuaValue getRegistry(String name) {
        return registry.get(name);
    }

    public void setRegistry(String name, LuaValue value) {
        registry.set(name, value);
    }

    public void insert(int i, LuaValue value) {
        if (i == LUA_REGISTRYINDEX) {
            return;
        }
        int index = toAbsoluteIndex(i) - 1;
        List<LuaValue> stack = stack();
        if (index < 0 || index > stack.size()) {
            return;
        }
        if (index == stack.size()) {
            stack.add(value);
        } else {
            stack.add(index, value);
        }
    }

    public void push(LuaValue value) {
        List<LuaValue> stack = stack();
        if (stack.size() >= MAX_STACK_SLOTS) {
            throw new RuntimeException("No more stack space available");
        }
        stack.add(value);
    }

    public void pop(int n) {
        List<LuaValue> stack = stack();
        for (int i = 0; i < n && !stack.isEmpty(); i++) {
            stack.remove(stack.size() - 1);
        }
    }

    public LuaValue toLuaValue(int stackIndex) {
        if (stackIndex == LUA_REGISTRYINDEX) {
            return registry;
        }
        List<LuaValue> stack = stack();
        stackIndex = toAbsoluteIndex(stackIndex);
        stackIndex--;
        if (stackIndex < 0 || stackIndex >= stack.size()) {
            return LuaValue.NONE;
        }
        return stack.get(stackIndex);
    }

    public int toAbsoluteIndex(int stackIndex) {
        if (stackIndex < 0) {
            stackIndex = stack().size() + stackIndex + 1;
        }
        return stackIndex;
    }

    public void remove(int i) {
        if (i == LUA_REGISTRYINDEX) {
            return;
        }
        int index = toAbsoluteIndex(i) - 1;
        List<LuaValue> stack = stack();
        if (index < 0 || index >= stack.size()) {
            return;
        }
        stack().remove(index);
    }

    public void replace(int i, LuaValue value) {
        if (i == LUA_REGISTRYINDEX) {
            return;
        }
        int index = toAbsoluteIndex(i) - 1;
        List<LuaValue> stack = stack();
        if (index < 0 || index >= stack.size()) {
            return;
        }
        stack().set(index, value);
    }

    public void pushAll(Varargs args) {
        for (int i = 0; i < args.narg(); i++) {
            push(args.arg(i + 1));
        }
    }

    public int pushFrame() {
        int depth = luaStacks.size();
        luaStacks.add(new ArrayList<LuaValue>());
        return depth;
    }

    public void popFrame() {
        luaStacks.remove(luaStacks.size() - 1);
    }

    public void restoreFrame(int depth) {
        while (luaStacks.size() > depth) {
            luaStacks.remove(luaStacks.size() - 1);
        }
    }

    public Throwable getError() {
        Object o = registry.get(Lua.GLOBAL_THROWABLE).touserdata();
        return o instanceof Throwable ? (Throwable) o : null;
    }

    public void setError(Throwable e) {
        registry.set(Lua.GLOBAL_THROWABLE, e == null
                ? LuaValue.NIL
                : new JavaObject(unwrapLuaError(e), jObjectMetatable, address));
    }

    public static Throwable unwrapLuaError(Throwable e) {
        if (e == null) {
            return null;
        }
        if (e instanceof LuaError) {
            LuaError err = (LuaError) e;
            if (err.getCause() != null) {
                return err.getCause();
            }
        }
        return e;
    }
}
