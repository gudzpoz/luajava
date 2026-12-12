package party.iroiro.luajava.docs;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import party.iroiro.luajava.Lua;
import party.iroiro.luajava.lua54.Lua54;
import party.iroiro.luajava.luajit.LuaJit;

public class ThreadExampleTest {
    private static final Lua L = new Lua54();

    @AfterAll
    public static void end() {
L.close();
    }

    @Test
    public void synchronizedTest() {
// #region synchronizedTest
Lua L = getSharedLua();
synchronized (L.getMainState()) {
    L.run("print('operating...')");
}
// #endregion synchronizedTest
    }

    @Test
    public void differentStatesTest() throws InterruptedException {
// #region differentStatesTest
Lua L = new LuaJit();
Lua J = new LuaJit();
// No synchronization needed at all
Thread t1 = new Thread(new Worker(L));
Thread t2 = new Thread(new Worker(J));
t1.start();
t2.start();
// #endregion differentStatesTest
try {
    t1.join();
    t2.join();
} finally {
    L.close();
    J.close();
}
    }

    private Lua getSharedLua() {
return L;
    }

    @Test
    public void sameStateTest() throws InterruptedException {
// #region sameStateTest
Lua mainState = new LuaJit();
Lua subThread = mainState.newThread();
// Now the two workers need some synchronization mechanism
Thread t1 = new Thread(new SynchronizedWorker(mainState));
Thread t2 = new Thread(new SynchronizedWorker(subThread));
t1.start();
t2.start();
// #endregion sameStateTest
try {
    t1.join();
    t2.join();
} finally {
    mainState.close();
}
    }

    private static class Worker implements Runnable {
protected final Lua L;

public Worker(Lua L) {
    this.L = L;
}

@Override
public void run() {
    L.run("a = a and a + 1 or 1");
}
    }

    private static class SynchronizedWorker extends Worker {
public SynchronizedWorker(Lua L) {
    super(L);
}

@Override
public void run() {
    synchronized (L.getMainState()) {
        super.run();
    }
}
    }
}
