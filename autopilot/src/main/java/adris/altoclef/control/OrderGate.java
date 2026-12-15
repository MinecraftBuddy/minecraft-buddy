package adris.altoclef.control;

import java.util.function.BooleanSupplier;

// (the buddy's fork, 16 Dec 2026) whether the buddy has an order under way, asked of the buddy each time through what it
// hands over once (its Alto). The knock steer and the edge brake's idle keys were decided and measured for orders: they act
// only while one is under way, so a companion with no order (following, fighting, keeping its base) falls as it did without
// this jar. Nothing handed over (plain AltoClef, an older buddy), or the buddy's answer failing: under way, as before
public final class OrderGate {
    private static volatile BooleanSupplier _underWay;

    private OrderGate() {
    }

    public static void set(BooleanSupplier underWay) {
        _underWay = underWay;
    }

    public static boolean underWay() {
        BooleanSupplier s = _underWay;
        if (s == null) return true;
        try {
            return s.getAsBoolean();
        } catch (Throwable t) {
            return true;
        }
    }
}
