/*
 * Copyright (C) 2022 the original author or authors.
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package party.iroiro.luajava;

import org.jspecify.annotations.Nullable;
import party.iroiro.luajava.util.ClassUtils;
import party.iroiro.luajava.util.LRUCache;
import party.iroiro.luajava.value.LuaValue;

import java.lang.reflect.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Provides complex functions for JNI uses
 * <p>
 * Most reflection features on the lua side rely on this class.
 * </p>
 */
@SuppressWarnings({"Convert2Lambda", "Anonymous2MethodRef"})
public abstract class JuaAPI {
    /**
     * Allocates a direct buffer whose memory is managed by Java
     *
     * @param size the buffer size
     * @return a direct buffer
     */
    @SuppressWarnings("unused")
    public static ByteBuffer allocateDirect(int size) {
        return ByteBuffer.allocateDirect(size);
    }

    /**
     * Pushes on stack the backing Lua table for a proxy
     *
     * @param id  the Lua state id
     * @param obj the proxy object
     * @return -1 on failure, 1 if successfully pushed
     */
    @SuppressWarnings("unused")
    public static int unwrap(int id, Object obj) {
        Lua L = Jua.get(id);
        try {
            InvocationHandler handler = Proxy.getInvocationHandler(obj);
            if (handler instanceof LuaProxy) {
                LuaProxy proxy = (LuaProxy) handler;
                if (proxy.L.mainThread == L.getMainState()) {
                    L.refGet(proxy.ref);
                    return 1;
                }
                L.push("Proxied table is on different states");
            } else {
                L.push("Not a LuaProxy backed object");
            }
            return -1;
        } catch (IllegalArgumentException | SecurityException e) {
            return L.error(e);
        }
    }

    /**
     * Loads a Lua chunk according with {@link Lua#loadExternal(String)}
     *
     * <p>
     * Used in <code>jmoduleLoad</code> in <code>jni/luajava/juaapi.cpp</code>
     * </p>
     *
     * @param id     see {@link AbstractLua#getInstance(int)}
     * @param module the module name
     * @return always 1
     */
    public static int load(int id, String module) {
        AbstractLua L = Jua.get(id);
        try {
            L.loadExternal(module);
        } catch (LuaException e) {
            L.push("\n  no module '" + module + "': " + e);
        }
        return 1;
    }

    /**
     * Loads a Java static method that accepts a single {@link Lua} parameter and returns an integer
     *
     * @param id     see {@link AbstractLua#getInstance(int)}
     * @param module the module name, i.e., the class name and the method name joined by a dot
     * @return the number of elements pushed onto the stack
     */
    @SuppressWarnings("unused")
    public static int loadModule(int id, String module) {
        int i = module.lastIndexOf('.');
        if (i == -1) {
            AbstractLua L = Jua.get(id);
            L.pushNil();
            L.push("\n  no method '" + module + "': invalid name");
            return 2;
        }
        return loadLib(id, module.substring(0, i), module.substring(i + 1));
    }

    private final static LRUCache<String, String, Method> JAVA_LIB_CACHE = new LRUCache<>(500);

    /**
     * Loads a Java static method that accepts a single {@link Lua} parameter and returns an integer
     *
     * @param id         see {@link AbstractLua#getInstance(int)}
     * @param className  the class name
     * @param methodName the method name
     * @return the number of elements pushed onto the stack
     */
    public static int loadLib(int id, String className, String methodName) {
        AbstractLua L = Jua.get(id);
        try {
            Method cached = JAVA_LIB_CACHE.get(className, methodName);
            if (cached == null) {
                Class<?> clazz = ClassUtils.forName(className);
                cached = clazz.getDeclaredMethod(methodName, Lua.class);
            }
            if (cached.getReturnType() == int.class && Modifier.isStatic(cached.getModifiers())) {
                JAVA_LIB_CACHE.put(className, methodName, cached);
                Method method = cached;
                //noinspection Convert2Lambda
                L.push(new JFunction() {
                    @Override
                    public int __call(Lua l) {
                        try {
                            return (Integer) method.invoke(null, l);
                        } catch (IllegalAccessException | IllegalArgumentException | NullPointerException e) {
                            return l.error(e);
                        } catch (InvocationTargetException e) {
                            return l.error(e.getCause());
                        }
                    }
                });
                return 1;
            } else {
                L.pushNil();
                L.push("\n  no method '" + methodName + "': not a static method returning int values");
                return 2;
            }
        } catch (ClassNotFoundException | NoSuchMethodException ignored) {
            L.pushNil();
            L.push("\n  no method '" + methodName + "': no such method");
            return 2;
        }
    }

    /**
     * Creates a proxy
     *
     * <p>
     * See also the <code>java.proxy</code> API and <code>javaProxy</code> in <code>jni/luajava/lualib.cpp</code>.
     * </p>
     *
     * @param id the Lua state id
     * @return the number of return values pushed on stack (i.e., 1 if successful)
     */
    public static int proxy(int id) {
        Lua L = Jua.get(id);
        int interfaces = L.getTop() - 1;
        LinkedList<Class<?>> classes = new LinkedList<>();
        for (int i = 1; i <= interfaces; i++) {
            Class<?> c = looseGetClass(L, i);
            if (c != null && c.isInterface()) {
                classes.add(c);
            } else {
                L.push("bad argument #" + i + " to 'java.proxy' (expecting an interface)");
                return -1;
            }
        }
        try {
            Object o = L.createProxy(classes.toArray(new Class[0]), Lua.Conversion.SEMI);
            L.pushJavaObject(o);
            return 1;
        } catch (IllegalArgumentException e) {
            return L.error(e);
        }
    }

    /**
     * @param L the Lua state
     * @param i the stack position
     * @return a class converted from the value (jobject, jclass or string) at the stack position
     */
    private static @Nullable Class<?> looseGetClass(Lua L, int i) {
        if (L.isUserdata(i)) {
            Object o = L.toJavaObject(i);
            return o instanceof Class ? ((Class<?>) o) : null;
        } else {
            String name = L.toString(i);
            if (name != null) {
                try {
                    return ClassUtils.forName(name);
                } catch (ClassNotFoundException e) {
                    return null;
                }
            } else {
                return null;
            }
        }
    }

    /**
     * Pushes onto the stack a jclass or a package
     *
     * <p>
     * See the <code>java.import</code> API and <code>javaImport</code> in <code>jni/luajava/jualib.cpp</code>.
     * </p>
     *
     * @param id        the lua state id
     * @param className name of a class or a package
     * @return the number of values pushed onto the stack
     */
    @SuppressWarnings("unused")
    public static int javaImport(int id, String className) {
        Lua L = Jua.get(id);
        try {
            L.pushJavaClass(ClassUtils.forName(className));
            return 1;
        } catch (ClassNotFoundException e) {
            return L.error(e);
        }
    }

    /**
     * Converts a value on top of the stack into a more Lua-style form
     *
     * @param id the state id
     * @return the number of return values, always 1
     */
    public static int luaify(int id) {
        Lua L = Jua.get(id);
        Object o = L.toJavaObject(-1);
        if (o != null) {
            L.push(o, Lua.Conversion.FULL);
        }
        return 1;
    }

    /**
     * Allocates an ID for a thread created on the Lua side
     *
     * @param mainId the main thread id
     * @param ptr    the pointer to the lua state who does not have an id
     * @return an allocated id
     */
    @SuppressWarnings("unused")
    public static int threadNewId(int mainId, long ptr) {
        return AbstractLua.adopt(mainId, ptr);
    }

    /**
     * Closes a sub-thread
     *
     * @param id the thread id
     * @return 1
     */
    @SuppressWarnings("unused")
    public static int freeThreadId(int id) {
        AbstractLua L = Jua.get(id);
        if (L.getMainState() != L) {
            L.close();
            return 0;
        } else {
            throw new LuaException(LuaException.LuaError.MEMORY, "unable to detach a main state");
        }
    }

    /**
     * Obtains the value of a certain field of an object
     *
     * <p>
     * This method is mainly used by the JNI side. See {@code jni/luajava/jua.cpp}.
     * </p>
     *
     * <p>
     * For static fields, use {@link #classIndex(int, Class, String)} instead.
     * </p>
     *
     * @param index  the id of {@link Jua} thread calling this method
     * @param object the object
     * @param name   the name of the field
     * @return {@code 1} if a field is found, {@code 2} otherwise
     * @see #fieldIndex(Lua, Class, Object, String)
     */
    @SuppressWarnings("unused")
    public static int objectIndex(int index, Object object, String name) {
        return fieldIndex(Jua.get(index), object.getClass(), object, name);
    }

    /**
     * Invokes a member method of an object
     *
     * <p>
     * This method is mainly used by the JNI side. See {@code jni/luajava/jua.cpp}.
     * If {@code name} is {@code null}, we assume that the object is a {@link JFunction}.
     * </p>
     *
     * <p>
     * For static fields, use {@link #classInvoke(int, Class, String, long)} instead.
     * </p>
     *
     * @param index     the id of {@link Jua} thread calling this method
     * @param obj       the object
     * @param name      the name of the field
     * @param stackInfo description of values on stack
     * @return the number result pushed on stack
     * @see #methodInvoke(int, Class, Object, String, long)
     */
    public static int objectInvoke(int index, Object obj, @Nullable String name, long stackInfo) {
        if (name == null) {
            return juaFunctionCall(index, obj);
        } else {
            return methodInvoke(index, obj.getClass(), obj, name, stackInfo);
        }
    }

    /**
     * Calls a {@link JFunction}
     *
     * @param index   the id of {@link Jua} thread calling this method
     * @param obj     the {@link JFunction} object
     * @return the number result pushed on stack
     */
    private static int juaFunctionCall(int index, Object obj) {
        Lua L = Jua.get(index);
        if (obj instanceof JFunction) {
            return ((JFunction) obj).__call(L);
        } else {
            L.push("error invoking object (expecting a JFunction)");
            return -1;
        }
    }

    /**
     * Invokes a member method of an object
     *
     * @param index        the lua state index
     * @param obj          the object
     * @param name         the method name
     * @param notSignature the method signature (not JNI signature though), comma separated
     * @param stackInfo    description of values on stack
     * @return the number of values pushed onto the stack
     */
    @SuppressWarnings("unused")
    public static int objectInvoke(int index, Object obj, String name,
                                   String notSignature, long stackInfo) {
        int colon = name.indexOf(':');
        if (colon == -1) {
            return methodInvoke(index, obj.getClass(), obj, name, notSignature, stackInfo);
        } else {
            String iClass = name.substring(0, colon);
            String method = name.substring(colon + 1);
            try {
                return methodInvoke(index, ClassUtils.forName(iClass), obj, method,
                        notSignature, stackInfo);
            } catch (ClassNotFoundException e) {
                return Jua.get(index).error(e);
            }
        }
    }

    /**
     * Sets a field of an object
     *
     * @param index the lua state index
     * @param obj   the object
     * @param name  the field name
     * @return always 0
     */
    @SuppressWarnings("unused")
    public static int objectNewIndex(int index, Object obj, String name) {
        return fieldNewIndex(index, obj.getClass(), obj, name);
    }

    private final static LRUCache.Cache<Class<?>, Constructor<?>[]> CONSTRUCTORS_CACHE = new LRUCache.Cache<>(500);

    /**
     * Constructs an instance of a class
     *
     * @param index     the lua state index
     * @param oClazz    the class ({@link Object} typed to manually handle mismatched types)
     * @param stackInfo description of values on stack
     * @return the number of values pushed onto the stack
     */
    @SuppressWarnings("unused")
    public static int classNew(int index, Object oClazz, long stackInfo) {
        Class<?> clazz;
        Lua L = Jua.get(index);
        if (oClazz instanceof Class) {
            clazz = ((Class<?>) oClazz);
        } else {
            L.push("bad argument #1 to java.new (expecting Class<?>)");
            return -1;
        }
        if (clazz.isInterface()) {
            try {
                L.pushJavaObject(L.createProxy(new Class[]{clazz}, Lua.Conversion.SEMI));
                return 1;
            } catch (IllegalArgumentException e) {
                return L.error(e);
            }
        }
        Object[] objects = new Object[(int) (stackInfo & 0xFF)];
        Constructor<?>[] constructors = CONSTRUCTORS_CACHE.get(clazz);
        if (constructors == null) {
            constructors = clazz.getConstructors();
            CONSTRUCTORS_CACHE.put(clazz, constructors);
        }
        Constructor<?> constructor = matchMethod(L, constructors, CONSTRUCTOR_WRAPPER, stackInfo, objects);
        if (constructor != null) {
            return construct(L, objects, constructor);
        }
        L.push("no matching constructor found");
        return -1;
    }

    /**
     * Constructs an instance
     *
     * @param L           the lua state
     * @param objects     the parameters
     * @param constructor the constructor
     * @return the number of values pushed onto the stack
     */
    private static int construct(Lua L, Object[] objects, Constructor<?> constructor) {
        try {
            Object obj = constructor.newInstance(objects);
            L.pushJavaObject(obj);
            return 1;
        } catch (InstantiationException | IllegalAccessException e) {
            return L.error(e);
        } catch (InvocationTargetException e) {
            return L.error(e.getCause());
        }
    }

    /**
     * Pushes a static field of a class onto the stack
     *
     * <p>Used by <code>jobjectIndex</code> in <code>jni/luajava/luaapi.cpp</code></p>
     *
     * @param index the lua state index
     * @param clazz the class
     * @param name  the field name
     * @return the number of values pushed onto the stack
     */
    @SuppressWarnings("unused")
    public static int classIndex(int index, Class<?> clazz, String name) {
        Lua L = Jua.get(index);
        if (name.equals("class")) {
            L.pushJavaObject(clazz);
            return 1;
        } else {
            int i = fieldIndex(L, clazz, null, name);
            if (i == 1) {
                return 1;
            } else {
                try {
                    L.pushJavaClass(ClassUtils.forName(clazz.getName() + '$' + name));
                    return 1;
                } catch (ClassNotFoundException e) {
                    return i;
                }
            }
        }
    }

    /**
     * Invokes a static method of a class
     *
     * @param index     the lua state index
     * @param clazz     the class
     * @param name      the method name
     * @param stackInfo description of values on stack
     * @return the number of values pushed onto the stack
     */
    @SuppressWarnings("unused")
    public static int classInvoke(int index, Class<?> clazz, String name, long stackInfo) {
        return methodInvoke(index, clazz, null, name, stackInfo);
    }

    /**
     * Invokes a static method of a class
     *
     * @param index        the lua state index
     * @param clazz        the class
     * @param name         the method name
     * @param notSignature the signature, comma separated
     * @param stackInfo    description of values on stack
     * @return the number of values pushed onto the stack
     */
    @SuppressWarnings("unused")
    public static int classInvoke(int index, Class<?> clazz, String name,
                                  String notSignature, long stackInfo) {
        return methodInvoke(index, clazz, null, name, notSignature, stackInfo);
    }

    /**
     * Assigns to a static field
     *
     * @param index the lua state index
     * @param clazz the class
     * @param name  the field name
     * @return the number of values pushed onto the stack
     */
    @SuppressWarnings("unused")
    public static int classNewIndex(int index, Class<?> clazz, String name) {
        return fieldNewIndex(index, clazz, null, name);
    }

    /**
     * Pushes a created array onto the stack
     *
     * <p>
     * Use negative <code>size</code> to indicate that we should create a multi-dimensional array,
     * with the dimensions read from the stack.
     * </p>
     *
     * @param index  the lua state index
     * @param oClass the class
     * @param size   the array size
     * @return the number of values pushed onto the stack
     */
    @SuppressWarnings("unused")
    public static int arrayNew(int index, Object oClass, int size) {
        Class<?> clazz;
        Lua L = Jua.get(index);
        if (oClass instanceof Class && oClass != Void.TYPE) {
            clazz = ((Class<?>) oClass);
        } else {
            L.push("bad argument #1 to 'java.array' (expecting Class<?>)");
            return -1;
        }
        if (size >= 0) {
            L.pushJavaArray(Array.newInstance(clazz, size));
        } else {
            int depth = -size;
            int[] sizes = new int[depth];
            for (int i = size; i <= -1; i++) {
                if (!L.isNumber(i)) {
                    L.push("bad argument #" + (i - size + 2) + " to 'java.array' (expecting number)");
                    return -1;
                }
                int current = (int) L.toNumber(i);
                if (current < 0) {
                    L.push("bad argument #" + (i - size + 2) + " to 'java.array' (expecting non negative)");
                    return -1;
                }
                sizes[i - size] = current;
            }
            L.pushJavaArray(Array.newInstance(clazz, sizes));
        }
        return 1;
    }

    /**
     * Gets an element of an array
     *
     * @param index the lua state index
     * @param obj   the array
     * @param i     the index (lua index, starting from 1)
     * @return the number of values pushed onto the stack
     */
    @SuppressWarnings("unused")
    public static int arrayIndex(int index, Object obj, int i) {
        Lua L = Jua.get(index);
        try {
            Object e = Array.get(obj, i - 1);
            L.pushUnsafe(e, Lua.Conversion.SEMI);
            return 1;
        } catch (Exception e) {
            return L.error(e);
        }
    }

    /**
     * Assigns to an element of an array
     *
     * @param index the lua state index
     * @param obj   the array
     * @param i     the index (lua index, starting from 1)
     * @return the number of values pushed onto the stack
     */
    public static int arrayNewIndex(int index, Object obj, int i) {
        Lua L = Jua.get(index);
        try {
            Array.set(obj, i - 1, L.toObject(L.getTop(), obj.getClass().getComponentType()));
            return 0;
        } catch (Exception e) {
            return L.error(e);
        }
    }

    /**
     * Returns the length of a Java array.
     *
     * @param obj the array
     * @return the array length
     */
    public static int arrayLength(Object obj) {
        try {
            return Array.getLength(obj);
        } catch (Exception e) {
            return -1;
        }
    }

    private final static LRUCache<Class<?>, String, Method[]> MEMBER_METHOD_CACHE = new LRUCache<>(1000);

    /**
     * Calls the given method <code>{obj}.{name}(... params from stack)</code>
     * <p>
     * Judge param types from the lua stack and pushes results afterwards.
     * The params are expected to be on stack positions from <code>-paramCount</code>
     * to <code>-1</code>. For example, if you have two params, then the first
     * is expected to be at -2, and the second be at -1.
     * </p>
     *
     * @param index     the index of Java-side {@link Jua}
     * @param clazz     the {@link Class}
     * @param obj       the object (nullable when calling static methods)
     * @param name      the method name
     * @param stackInfo description of values on stack
     * @return the number result pushed on stack
     * @see #methodInvoke(int, Class, Object, String, String, long)
     */
    public static int methodInvoke(int index, Class<?> clazz, @Nullable Object obj,
                                   String name, long stackInfo) {
        Lua L = Jua.get(index);
        /* Storage of converted params */
        Object[] objects = new Object[(int) (stackInfo & 0xFF)];
        Method[] methods = MEMBER_METHOD_CACHE.get(clazz, name);
        if (methods == null) {
            List<Method> namedMethods = new ArrayList<>();
            Class<?> publicClass = clazz;
            while (publicClass != null && !Modifier.isPublic(publicClass.getModifiers())) {
                publicClass = publicClass.getSuperclass();
            }
            if (publicClass != null) {
                addNameMatching(publicClass, name, namedMethods);
            }
            if (namedMethods.isEmpty()) {
                Class<?> cur = clazz;
                while (cur != null) {
                    for (Class<?> i : cur.getInterfaces()) {
                        addNameMatching(i, name, namedMethods);
                    }
                    cur = cur.getSuperclass();
                }
            }
            methods = namedMethods.toArray(new Method[0]);
            MEMBER_METHOD_CACHE.put(clazz, name, methods);
        }
        Method method = matchMethod(L, methods, METHOD_WRAPPER, stackInfo, objects);
        if (method == null) {
            StringBuilder sb = new StringBuilder();
            sb.append("no matching method found: ");
            sb.append(clazz.getCanonicalName()).append(".").append(name).append(Arrays.toString(objects));
            for (Method m : methods) {
                sb.append("\n").append(m.toGenericString());
            }
            L.push(sb.toString());
            return -1;
        } else {
            return methodInvoke(L, method, obj, objects);
        }
    }

    private static void addNameMatching(Class<?> clazz, String name, List<Method> namedMethods) {
        for (Method method : clazz.getMethods()) {
            if (Modifier.isPublic(method.getModifiers() & method.getDeclaringClass().getModifiers())
                    && method.getName().equals(name)) {
                namedMethods.add(method);
            }
        }
    }

    /**
     * Invokes a method
     *
     * <p>
     * The {@code stackInfo} parameter is prepared by the JNI C side to reduce JNI calls.
     * The lowest 8-bit is the number of parameters (since Java methods can't have > 255 parameters).
     * And each subsequent 8-bit is the type of the parameter (see {@link AbstractLua#convertType(int)}).
     * </p>
     *
     * @param index        the lua state index
     * @param clazz        the class
     * @param obj          the object, {@code null} if calling a static method
     * @param name         the method name
     * @param notSignature method signature, comma separated
     * @param stackInfo    description of values on stack
     * @return the number of values pushed onto the stack
     */
    public static int methodInvoke(int index, Class<?> clazz, @Nullable Object obj,
                                   String name, String notSignature, long stackInfo) {
        AbstractLua L = Jua.get(index);
        int paramCount = (int) (stackInfo & 0xFF);
        if ("new".equals(name)) {
            if (obj == null) {
                Constructor<?> constructor = matchMethod(clazz, notSignature);
                if (constructor != null) {
                    Object[] objects = new Object[paramCount];
                    if (matchMethod(L, new Constructor[]{constructor}, CONSTRUCTOR_WRAPPER, stackInfo, objects) != null) {
                        return construct(L, objects, constructor);
                    }
                }
                L.push("no matching constructor found: " + clazz.getCanonicalName());
                return -1;
            }
            L.push("bad argument to constructor (Class<?> expected, got Object)");
            return -1;
        }
        String message;
        Method method = matchMethod(clazz, name, notSignature);
        if (method != null) {
            Object[] objects = new Object[paramCount];
            if (matchMethod(L, new Method[]{method}, METHOD_WRAPPER, stackInfo, objects) != null) {
                if (clazz.isInterface() && !Modifier.isStatic(method.getModifiers())) {
                    return specialInvoke(L, method, obj, objects);
                } else {
                    return methodInvoke(L, method, obj, objects);
                }
            }
            message = "no matching method found: " + clazz.getCanonicalName() + "." + name
                    + "(" + notSignature + "): "
                    + Arrays.toString(objects);
        } else {
            message = "no matching method found: " + clazz.getCanonicalName() + "." + name
                    + "(" + notSignature + ")";
        }
        L.push(message);
        return -1;
    }

    /**
     * Invokes a method and pushes the result onto the stack
     *
     * @param L       the lua state
     * @param method  the method
     * @param obj     the object
     * @param objects the parameters
     * @return the number of values pushed onto the stack
     */
    private static int specialInvoke(AbstractLua L, Method method, @Nullable Object obj, Object[] objects) {
        Object ret;
        try {
            ret = L.invokeSpecial(obj, method, objects);
        } catch (Throwable e) {
            return L.error(e);
        }
        if (ret == null) {
            return 0;
        } else {
            L.pushUnsafe(ret, Lua.Conversion.SEMI);
            return 1;
        }
    }

    /**
     * Invokes a method and pushes the result onto the stack
     *
     * @param L       the lua state
     * @param method  the method
     * @param obj     the object
     * @param objects the parameters
     * @return the number of values pushed onto the stack
     */
    public static int methodInvoke(Lua L, Method method, @Nullable Object obj, Object @Nullable [] objects) {
        Object ret;
        try {
            ret = method.invoke(obj, objects);
        } catch (IllegalAccessException | IllegalArgumentException | NullPointerException e) {
            return L.error(e);
        } catch (InvocationTargetException e) {
            return L.error(e.getCause());
        }
        if (ret == null) {
            return 0;
        } else {
            L.pushUnsafe(ret, Lua.Conversion.SEMI);
            return 1;
        }
    }

    /* TODO: Until we finally support varargs
    private static Object[] transformVarArgs(Executable executable, Object[] objects) {
        if (executable.isVarArgs()) {
            int count = executable.getParameterCount();
            Object[] transformed = new Object[count];

            Class<?>[] types = executable.getParameterTypes();
            Class<?> component = types[types.length - 1].getComponentType();
            // TODO: Handle primitive types
            Object[] args = (Object[]) Array.newInstance(component, objects.length - count + 1);

            System.arraycopy(objects, 0, transformed, 0, count - 1);
            System.arraycopy(objects, count - 1, args, 0, args.length);
            transformed[count - 1] = args;
            return transformed;
        } else {
            return objects;
        }
    }
    */

    private final static class OptionalField {
        @Nullable
        public final Field field;

        private OptionalField(@Nullable Field field) {
            this.field = field;
        }
    }

    private final static LRUCache<Class<?>, String, @Nullable OptionalField> OBJECT_FIELD_CACHE = new LRUCache<>(2000);

    /**
     * Tries to fetch field from an object
     * <p>
     * When a matching field is found, it is pushed to the corresponding lua stack
     * </p>
     *
     * @param L      the {@link Lua} state
     * @param clazz  the {@link Class}
     * @param object the object
     * @param name   the name of the field / method
     * @return 1 if a field is found, 2 otherwise
     */
    public static int fieldIndex(Lua L, Class<?> clazz, @Nullable Object object, String name) {
        try {
            OptionalField optionalField = OBJECT_FIELD_CACHE.get(clazz, name);
            Field field;
            if (optionalField == null) {
                field = clazz.getField(name);
                OBJECT_FIELD_CACHE.put(clazz, name, new OptionalField(field));
            } else {
                field = optionalField.field;
                if (field == null) {
                    return 2;
                }
            }
            Object obj = field.get(object);
            L.pushUnsafe(obj, Lua.Conversion.SEMI);
            return 1;
        } catch (NoSuchFieldException ignored) {
            OBJECT_FIELD_CACHE.put(clazz, name, new OptionalField(null));
            return 2;
        } catch (IllegalAccessException | NullPointerException ignored) {
            return 2;
        }
    }

    /**
     * Assigns to a field
     *
     * @param index  the lua state index
     * @param clazz  the class
     * @param object the object
     * @param name   the field name
     * @return 0
     */
    private static int fieldNewIndex(int index, Class<?> clazz, @Nullable Object object, String name) {
        Lua L = Jua.get(index);
        try {
            OptionalField optionalField = OBJECT_FIELD_CACHE.get(clazz, name);
            Field field;
            if (optionalField == null) {
                field = clazz.getField(name);
                OBJECT_FIELD_CACHE.put(clazz, name, new OptionalField(field));
            } else {
                field = optionalField.field;
                if (field == null) {
                    return L.error(new NoSuchFieldException(name));
                }
            }
            Class<?> type = field.getType();
            Object o = convertFromLua(L, type, 3);
            field.set(object, o);
            return 0;
        } catch (NoSuchFieldException e) {
            OBJECT_FIELD_CACHE.put(clazz, name, new OptionalField(null));
            return L.error(e);
        } catch (IllegalAccessException | IllegalArgumentException | NullPointerException e) {
            return L.error(e);
        }
    }

    /**
     * Matches methods against values on stack
     *
     * @param L         the lua state
     * @param methods   filtered methods that only differ in their parameters
     * @param stackInfo description of values on stack
     * @param params    an array to store converted parameters
     * @param <T>       either {@link Method} or {@link Constructor}
     * @return a match method
     */
    @Nullable
    private static <T> T matchMethod(Lua L, T[] methods,
                                     ExecutableWrapper<T> wrapper,
                                     long stackInfo,
                                     @Nullable Object[] params) {
        stackInfo >>>= 8;
        for (T method : methods) {
            /*
             * This is costly since it clones the internal array.
             * However, getParameterCount() is not available on Android 4.4
             *
             * {@code Call requires API level 24 (current min is 19): java.lang.reflect.Method#isDefault}
             */
            Class<?>[] classes = wrapper.getParameterTypes(method);
            if (classes.length == params.length) {
                try {
                    long currentInfo = stackInfo;
                    for (int i = 0; i != params.length; ++i) {
                        int current = (int) (currentInfo & 0xFF);
                        params[i] = i < 7 && current != 0xFF
                                ? convertFromHintedLua(L, classes[i], current, -params.length + i)
                                : convertFromLua(L, classes[i], -params.length + i);
                        currentInfo >>>= 8;
                    }
                } catch (IllegalArgumentException e) {
                    continue;
                }
                return method;
            }
        }
        return null;
    }

    private final static LRUCache<Class<?>, String, @Nullable Constructor<?>> CONSTRUCTOR_CACHE = new LRUCache<>(500);

    private final static LRUCache<Class<?>, String, @Nullable Method> METHOD_CACHE = new LRUCache<>(5000);

    /**
     * Find a certain constructor
     *
     * @param clazz        the class
     * @param notSignature the signature, comma separated
     * @return the matching constructor
     */
    @Nullable
    private static Constructor<?> matchMethod(Class<?> clazz, String notSignature) {
        Constructor<?> cached = CONSTRUCTOR_CACHE.get(clazz, notSignature);
        if (cached != null) {
            return cached;
        }
        @Nullable Class<?>[] classes = getClasses(notSignature);
        try {
            Constructor<?> constructor = clazz.getConstructor(classes);
            CONSTRUCTOR_CACHE.put(clazz, notSignature, constructor);
            return constructor;
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /**
     * Find a certain method
     *
     * @param clazz        the class
     * @param name         the name of the method
     * @param notSignature the signature, comma separated
     * @return the matching method
     */
    @Nullable
    private static Method matchMethod(Class<?> clazz, String name, String notSignature) {
        String key = name + ",," + notSignature;
        Method cached = METHOD_CACHE.get(clazz, key);
        if (cached != null) {
            return cached;
        }
        @Nullable Class<?>[] classes = getClasses(notSignature);
        try {
            Method method = clazz.getMethod(name, classes);
            METHOD_CACHE.put(clazz, key, method);
            return method;
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /**
     * Converts an element on the lua stack at <code>index</code> to Java
     *
     * @param L     the lua state
     * @param clazz the expected return type
     * @param index a <b>lua</b> index (that is, starts from 1)
     * @return the converted element
     * @throws IllegalArgumentException when unable to convert
     */
    @Nullable
    public static Object convertFromLua(Lua L, Class<?> clazz, int index)
            throws IllegalArgumentException {
        Lua.LuaType type = L.type(index);
        return convertFromTypedLua(L, clazz, index, type);
    }

    @Nullable
    public static Object convertFromHintedLua(Lua L, Class<?> clazz, int typeHint, int index)
            throws IllegalArgumentException {
        Lua.LuaType type = L instanceof AbstractLua
                ? ((AbstractLua) L).convertType(typeHint)
                : L.type(index);
        return convertFromTypedLua(L, clazz, index, type);
    }

    @Nullable
    private static Object convertFromTypedLua(Lua L, Class<?> clazz, int index, Lua.@Nullable LuaType type) {
        if (type == Lua.LuaType.NIL) {
            if (clazz.isPrimitive()) {
                throw new IllegalArgumentException("Primitive not accepting null values");
            } else {
                return null;
            }
        } else if (type == Lua.LuaType.BOOLEAN) {
            if (clazz == boolean.class || clazz.isAssignableFrom(Boolean.class)) {
                return L.toBoolean(index);
            }
        } else if (type == Lua.LuaType.STRING) {
            if (clazz.isAssignableFrom(String.class)) {
                return L.toString(index);
            } else if (clazz.isAssignableFrom(ByteBuffer.class)) {
                return L.toBuffer(index);
            }
        } else if (type == Lua.LuaType.NUMBER) {
            if (clazz.isPrimitive() || Number.class.isAssignableFrom(clazz)) {
                if ((clazz == long.class || clazz == Long.class) && L.isInteger(index)) {
                    return L.toInteger(index);
                }
                return convertNumber(L.toNumber(index), clazz);
            } else if (Character.class == clazz) {
                return (char) L.toNumber(index);
            } else if (Boolean.class == clazz) {
                return L.toNumber(index) != 0;
            } else if (clazz == Object.class) {
                return L.toNumber(index);
            }
        } else if (type == Lua.LuaType.USERDATA) {
            Object object = L.toJavaObject(index);
            if (object != null) {
                if (clazz.isAssignableFrom(object.getClass())) {
                    return object;
                }
                if (Number.class.isAssignableFrom(object.getClass())) {
                    return convertNumber((Number) object, clazz);
                }
            }
        } else if (type == Lua.LuaType.TABLE) {
            if (clazz.isAssignableFrom(List.class)) {
                return L.toList(index);
            } else if (clazz.isArray() && clazz.getComponentType() == Object.class) {
                return Objects.requireNonNull(L.toList(index)).toArray(new Object[0]);
            } else if (clazz.isAssignableFrom(Map.class)) {
                return L.toMap(index);
            } else if (clazz.isInterface() && !clazz.isAnnotation()) {
                L.pushValue(index);
                return L.createProxy(new Class[]{clazz}, Lua.Conversion.SEMI);
            }
        } else if (type == Lua.LuaType.FUNCTION) {
            String descriptor = ClassUtils.getLuaFunctionalDescriptor(clazz);
            if (descriptor != null) {
                L.pushValue(index);
                return L.createProxy(new Class[]{clazz}, Lua.Conversion.SEMI);
            }
        }
        if (clazz.isAssignableFrom(LuaValue.class)) {
            L.pushValue(index);
            return L.get();
        }
        throw new IllegalArgumentException("Unable to convert to " + clazz.getName());
    }

    private static Object convertNumber(Number i, Class<?> clazz)
            throws IllegalArgumentException {
        if (clazz.isPrimitive()) {
            if (boolean.class == clazz) {
                return i.doubleValue() != 0;
            }
            if (char.class == clazz) {
                return (char) i.intValue();
            } else if (byte.class == clazz) {
                return i.byteValue();
            } else if (short.class == clazz) {
                return i.shortValue();
            } else if (int.class == clazz) {
                return i.intValue();
            } else if (long.class == clazz) {
                return i.longValue();
            } else if (float.class == clazz) {
                return i.floatValue();
            } else /* if (double.class == clazz) */ {
                return i.doubleValue();
            }
        } else {
            return convertBoxedNumber(i, clazz);
        }
    }

    private static Number convertBoxedNumber(Number i, Class<?> clazz)
            throws IllegalArgumentException {
        if (Byte.class == clazz) {
            return i.byteValue();
        } else if (Short.class == clazz) {
            return i.shortValue();
        } else if (Integer.class == clazz) {
            return i.intValue();
        } else if (Long.class == clazz) {
            return i.longValue();
        } else if (Float.class == clazz) {
            return i.floatValue();
        } else if (Double.class == clazz) {
            return i.doubleValue();
        } else if (Number.class == clazz) {
            return i;
        }
        throw new IllegalArgumentException("Unsupported conversion");
    }

    private static final Pattern COMMA_SPLIT = Pattern.compile(",");

    /**
     * Converts a comma-separated string of class names to an array of Class objects.
     *
     * @param notSignature comma-separated class names
     * @return array of Class objects
     */
    public static @Nullable Class<?>[] getClasses(@Nullable String notSignature) {
        if (notSignature == null || notSignature.isEmpty()) {
            return new Class<?>[0];
        }
        String[] names = COMMA_SPLIT.split(notSignature);
        @Nullable Class<?>[] classes = new Class[names.length];
        for (int i = 0; i < names.length; i++) {
            try {
                classes[i] = ClassUtils.forName(names[i]);
            } catch (ClassNotFoundException e) {
                classes[i] = null;
            }
        }
        return classes;
    }

    /**
     * A wrapper to extract common parts from {@link Constructor} and {@link Method},
     * since {@code Executable} is not introduced until Java 8.
     */
    interface ExecutableWrapper<T> {
        Class<?>[] getParameterTypes(T executable);
    }

    final static ExecutableWrapper<Constructor<?>> CONSTRUCTOR_WRAPPER =
            new ExecutableWrapper<Constructor<?>>() {
                @Override
                public Class<?>[] getParameterTypes(Constructor<?> executable) {
                    return executable.getParameterTypes();
                }
            };

    final static ExecutableWrapper<Method> METHOD_WRAPPER =
            new ExecutableWrapper<Method>() {
                @Override
                public Class<?>[] getParameterTypes(Method executable) {
                    return executable.getParameterTypes();
                }
            };
}
