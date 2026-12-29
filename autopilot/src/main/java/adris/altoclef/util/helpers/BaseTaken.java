package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// (Tuning base_give_back, the player's word of 28 Dec 2026, on) what an order took out of the base's containers, by container, so that
// what it did not use goes back at its end (GiveBackTask). K is a kind of stack: the game's is the stack with its wear, potion and
// enchantments (GiveBackTask.Kind), so a worn sword is no longer the one taken and stays in the bag. pure
public final class BaseTaken<P, K> {
    private final Map<P, Map<K, Integer>> _taken = new LinkedHashMap<>();
    // what the bag held of a kind before the first of it was taken: that is the buddy's own
    private final Map<K, Integer> _own = new LinkedHashMap<>();

    public static boolean on() {
        return Tuning.get("base_give_back", 0) > 0;
    }

    // one take over: the bag before and after it. only a kind that grew was taken
    public void took(P from, Map<K, Integer> before, Map<K, Integer> after) {
        for (Map.Entry<K, Integer> e : after.entrySet()) {
            int had = before.getOrDefault(e.getKey(), 0), n = e.getValue() - had;
            if (n <= 0) continue;
            _own.putIfAbsent(e.getKey(), had);
            _taken.computeIfAbsent(from, k -> new LinkedHashMap<>()).merge(e.getKey(), n, Integer::sum);
        }
    }

    // how many of a kind go back, with this many in the bag: no more than was taken, and never the buddy's own
    public int back(K kind, int held) {
        return back(kind, held, 0);
    }

    // the same while a store is under way that has put `given` of it away and is not settled yet (gave)
    public int back(K kind, int held, int given) {
        int taken = -Math.max(0, given);
        for (Map<K, Integer> m : _taken.values()) taken += m.getOrDefault(kind, 0);
        return Math.max(0, Math.min(taken, held - _own.getOrDefault(kind, 0)));
    }

    // this many went into a container: they are no longer out
    public void gave(K kind, int n) {
        for (Map<K, Integer> m : _taken.values()) {
            int out = Math.min(n, m.getOrDefault(kind, 0));
            if (out <= 0) continue;
            m.merge(kind, -out, Integer::sum);
            n -= out;
        }
    }

    // a stack goes in whole (a shift-click), so only one that does not pass what goes back
    public static boolean fits(int stack, int back) {
        return stack > 0 && stack <= back;
    }

    public boolean from(P container, K kind) {
        return _taken.getOrDefault(container, Map.of()).getOrDefault(kind, 0) > 0;
    }

    // the containers something was taken from, in the order of the takes
    public List<P> containers() {
        return new ArrayList<>(_taken.keySet());
    }

    public int size() {
        return _taken.size();
    }

    public void clear() {
        _taken.clear();
        _own.clear();
    }
}
