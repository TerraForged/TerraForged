import com.terraforged.engine.concurrent.cache.map.LoadBalanceLongMap;

import java.util.concurrent.atomic.AtomicReference;

public class MapCheck {
    public static void main(String[] args) {
        var cache = new LoadBalanceLongMap<Object>(128, 1);
        var first = new Object();
        cache.put(1, first);
        if (cache.get(1) != first) throw new AssertionError("insert");
        var removed = new AtomicReference<Object>();
        cache.remove(1, removed::set);
        if (removed.get() != first || cache.get(1) != null) throw new AssertionError("remove callback");
        for (int i = 0; i < 1000; i++) cache.computeIfAbsent(i, key -> new Object());
        if (cache.size() != 1) throw new AssertionError("bound");
        System.out.println("Engine cache capacity and removal passed");
    }
}
