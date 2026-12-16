import com.terraforged.engine.concurrent.cache.Cache;
import com.terraforged.engine.concurrent.cache.SafeCloseable;
import com.terraforged.engine.concurrent.cache.map.GenerationalLongMap;
public class GenerationCheck {
    public static void main(String[] args) throws Exception {
        var map = new GenerationalLongMap<Object>(4);
        var promoted = new Object();
        map.put(1, promoted);
        map.put(2, new Object());
        map.put(3, new Object());
        if (map.get(1) != promoted) throw new AssertionError("promotion");
        map.put(4, new Object());
        if (map.get(2) != null || map.get(1) != promoted) throw new AssertionError("rotation");
        for (int i = 5; i < 100; i++) {
            map.put(i, new Object());
            if (map.size() > 4) throw new AssertionError("capacity");
        }
        var creates = new java.util.concurrent.atomic.AtomicInteger();
        var threads = new Thread[8];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = new Thread(() -> map.computeIfAbsent(1000, key -> { creates.incrementAndGet(); return new Object(); }));
            threads[i].start();
        }
        for (var thread : threads) thread.join();
        if (creates.get() != 1) throw new AssertionError("duplicate factory");
        var closes = new java.util.concurrent.atomic.AtomicInteger();
        var cache = new Cache<SafeCloseable>("check", 2);
        cache.computeIfAbsent(1, key -> closes::incrementAndGet);
        cache.computeIfAbsent(2, key -> closes::incrementAndGet);
        cache.computeIfAbsent(3, key -> closes::incrementAndGet);
        if (closes.get() != 0) throw new AssertionError("eviction closed borrowed value");
        cache.remove(3);
        if (closes.get() != 1) throw new AssertionError("explicit close");
        var originalCloses = new java.util.concurrent.atomic.AtomicInteger();
        var replacementCloses = new java.util.concurrent.atomic.AtomicInteger();
        SafeCloseable original = originalCloses::incrementAndGet;
        SafeCloseable replacement = replacementCloses::incrementAndGet;
        cache.computeIfAbsent(10, key -> original);
        cache.computeIfAbsent(11, key -> closes::incrementAndGet);
        cache.computeIfAbsent(12, key -> closes::incrementAndGet);
        cache.computeIfAbsent(10, key -> replacement);
        if (cache.remove(10, original)) throw new AssertionError("stale owner removed replacement");
        if (cache.get(10) != replacement || replacementCloses.get() != 0) throw new AssertionError("replacement ownership");
        original.close();
        if (!cache.remove(10, replacement)) throw new AssertionError("current owner removal");
        if (originalCloses.get() != 1 || replacementCloses.get() != 1) throw new AssertionError("identity close count");
        System.out.println("Generational cache rotation, ownership and atomic creation passed");
    }
}
