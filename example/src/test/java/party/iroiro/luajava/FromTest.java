package party.iroiro.luajava;

import org.junit.jupiter.api.Test;
import party.iroiro.luajava.lua51.Lua51;
import party.iroiro.luajava.value.LuaValue;

import java.math.BigInteger;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class FromTest {
    @Test
    public void fromTest() {
        try (Lua L = new Lua51()) {
            L.push(1);
            assertNull(L.toList(-1));
            assertNull(L.toMap(-1));

            L.pushNil();
            assertNull(L.toObject(-1));

            L.push(true);
            assertEquals(true, L.toObject(-1));
            L.push(false);
            assertEquals(false, L.toObject(-1));

            Object obj = new Object();
            L.push(obj, Lua.Conversion.NONE);
            assertEquals(obj, L.toObject(-1));

            L.run("a = function () print('a') end");
            L.getGlobal("a");
            assertInstanceOf(LuaValue.class, L.toObject(-1));

            L.run("b = {[a] = 'value'}");
            L.getGlobal("b");
            Object map = L.toObject(-1);
            assertInstanceOf(Map.class, map);
            assertEquals(1, ((Map<?, ?>) Objects.requireNonNull(map)).size());
            assertInstanceOf(LuaValue.class, ((Map<?, ?>) map).keySet().iterator().next());

            L.pushNil();
            assertNull(L.toObject(-1, Class.class));

            FromTest from = new FromTest();
            L.push(from, Lua.Conversion.NONE);
            assertEquals(from, L.toObject(-1, FromTest.class));
            assertNull(L.toObject(-1, String.class));

            double n = 3.0;
            L.push(n);
            assertNull(L.toObject(-1, BigInteger.class));
            assertEquals((byte) n, L.toObject(-1, byte.class));
            assertEquals((byte) n, L.toObject(-1, Byte.class));
            assertEquals((short) n, L.toObject(-1, short.class));
            assertEquals((short) n, L.toObject(-1, Short.class));
            assertEquals((int) n, L.toObject(-1, int.class));
            assertEquals((int) n, L.toObject(-1, Integer.class));
            assertEquals((long) n, L.toObject(-1, long.class));
            assertEquals((long) n, L.toObject(-1, Long.class));
            assertEquals((float) n, L.toObject(-1, float.class));
            assertEquals((float) n, L.toObject(-1, Float.class));
            assertEquals(n, L.toObject(-1, double.class));
            assertEquals(n, L.toObject(-1, Double.class));

            L.setTop(0);
        }
    }

    public static class Helper {
        public int instanceField = 10;

        public String acceptNumber(Number n) {
            return n.getClass().getSimpleName() + ":" + n;
        }
    }

    @Test
    public void cyclicAndEdgeConversionsTest() {
        try (Lua L = new Lua51()) {
            // pushFull: null key, null value, nested map, cyclic map & list
            Map<Object, Object> cyclicMap = new HashMap<>();
            cyclicMap.put(null, "ignored");
            cyclicMap.put("nullVal", null);
            cyclicMap.put("self", cyclicMap);
            Map<Object, Object> nested = new HashMap<>();
            nested.put("k", "v");
            cyclicMap.put("nested", nested);
            L.push(cyclicMap, Lua.Conversion.FULL);
            L.setGlobal("cm");
            L.run("assert(cm.self == cm and cm.nullVal == nil and cm.nested.k == 'v')");

            List<Object> cyclicList = new ArrayList<>();
            cyclicList.add(null);
            cyclicList.add(cyclicList);
            cyclicList.add(nested);
            L.push(cyclicList, Lua.Conversion.FULL);
            L.setGlobal("cl");
            L.run("assert(cl[1] == nil and cl[2] == cl and cl[3].k == 'v')");

            // toMap / toList on cyclic Lua tables
            L.run("local t = {}; t.self = t; _G.t = t");
            L.getGlobal("t");
            Map<?, ?> convertedMap = L.toMap(-1);
            assertNotNull(convertedMap);
            assertSame(convertedMap, convertedMap.get("self"));
            L.pop(1);

            L.run("local a = {}; a[1] = a; _G.a = a");
            L.getGlobal("a");
            List<?> convertedList = L.toList(-1);
            assertNotNull(convertedList);
            assertEquals(1, convertedList.size());
            assertSame(convertedList, convertedList.get(0));
            L.pop(1);

            // Empty stack get() -> fromNull()
            L.setTop(0);
            assertEquals(Lua.LuaType.NIL, L.get().type());

            // AbstractLuaValue.toNumber()
            assertEquals(42.0, L.from(42).toNumber());

            // LuaTableValue null / nil key rejection
            L.createTable(0, 0);
            LuaValue tableVal = L.get();
            assertThrows(NullPointerException.class, () -> tableVal.put(null, L.from(1)));
            assertThrows(NullPointerException.class, () -> tableVal.put(L.fromNull(), L.from(1)));

            // createProxy on empty stack
            L.setTop(0);
            assertThrows(IllegalArgumentException.class,
                    () -> L.createProxy(new Class<?>[]{Runnable.class}, Lua.Conversion.SEMI));

            // Non-string Lua error object -> "Lua-side error"
            LuaException nonStringErr = assertThrows(LuaException.class, () -> L.run("error({})"));
            assertEquals("Lua-side error", nonStringErr.getMessage());

            // LuaFunction returning a null entry in LuaValue[] -> pushes nil
            L.push((lua, args) -> new LuaValue[]{null});
            L.setGlobal("retNull");
            L.run("assert(retNull() == nil)");

            // JuaAPI edge cases: proxy IllegalArgumentException, Number param, missing/instance fields
            assertThrows(LuaException.class, () -> L.run("java.proxy('java.lang.Runnable', 123)"));
            L.push(new Helper(), Lua.Conversion.NONE);
            L.setGlobal("helper");
            L.run("assert(helper:acceptNumber(42) == 'Double:42.0')");
            assertThrows(LuaException.class, () -> L.run("helper.noSuchFieldEver = 1"));
            L.pushJavaClass(Helper.class);
            L.setGlobal("HelperClass");
            L.run("assert(type(HelperClass.instanceField) == 'function')");

            // Idempotent close + AbstractRefLuaValue closed-state guard
            L.close();
            L.close();
            assertThrows(IllegalStateException.class, () -> tableVal.push(L));
        }
    }
}
