package adris.altoclef.util.helpers;

import java.util.List;

// (the buddy's fork, Tuning run_shore_clear, a fault fix of 23 Dec 2026, on) which shore a run afloat swims to. it was the nearest
// one, with no look at who is run from: a run at 9.7 hp went ashore two blocks from the witch it ran from, and three harming
// splashes killed (hekseten2 run 14, 23 Dec 2026); of 21 runs from a witch to a shore 5 were dead within a minute. each kind of
// foe has its own distances. no minecraft in here: CommittedRunTask.pickGoal asks
public final class RunShore {
    private RunShore() {
    }

    // about: counts within this; clear: a new shore is at least this far from it; keep: a shore picked stays until it is this near
    // to it; pass: the swim there comes no nearer to it than this (or than it is now)
    public enum Kind {
        // she stops 10 off, a bottle flies 8 to 10 and splashes 4 round, and she comes after what she sees within 16
        WITCH(24, 16, 12, 6),
        // it lights within 3 and lets go past 7, and its blast hurts nobody beyond 6
        CREEPER(12, 8, 6, 3),
        // it throws every 2 s at any distance with a line, so land soon is worth more than land far off; afloat it is slow
        TRIDENT(24, 6, 4, 2);

        public final double about, clear, keep, pass;

        Kind(double about, double clear, double keep, double pass) {
            this.about = about;
            this.clear = clear;
            this.keep = keep;
            this.pass = pass;
        }
    }

    public record Foe(Kind kind, double x, double eyeY, double z) {
    }

    // straight away from a witch with no such shore, this long at most (WitchShore's)
    public static final long AWAY_TICKS = WitchShore.AWAY_TICKS;
    // a pick not asked for this long is forgotten
    public static final long AGAIN = 100;

    public static boolean on() {
        return Tuning.get("run_shore_clear", 0) > 0;
    }

    // (Tuning shore_low, a fault fix of 23 Dec 2026, on) land this far above the feet at most is a shore: the look takes a column's
    // top, and a cliff's 33 up was picked from the river under it; six seconds of climbing in the witch's line (hekseten7 run 16)
    public static final int RISE = 6;

    public static boolean low(boolean key, int landY, int feetY) {
        return !key || landY - feetY <= RISE;
    }

    public static boolean low(int landY, int feetY) {
        return low(Tuning.get("shore_low", 0) > 0, landY, feetY);
    }

    // land at (x, z) for a buddy at (px, pz): clear of each foe by its own distance; a new one no nearer to a witch than the buddy
    // is, and with no foe on the way
    public static boolean landOk(double x, double z, double px, double pz, List<Foe> foes, boolean picked) {
        for (Foe f : foes) {
            double end = Math.hypot(x - f.x, z - f.z);
            if (end < (picked ? f.kind.keep : f.kind.clear)) return false;
            if (picked) continue;
            double here = Math.hypot(px - f.x, pz - f.z);
            if (f.kind == Kind.WITCH && end < here) return false;
            if (passes(x, z, px, pz, f) < Math.min(here - 0.5, f.kind.pass)) return false;
        }
        return true;
    }

    // (run_turn_ashore) a shore for a run that turns: not among those it runs from. zombies, spiders and skeletons are no Foe here (a
    // run off the land has them behind it), so a turn back asks this as well. off: how far the shore is from one of them
    public static final double CROWD_CLEAR = 8, ARCHER_CLEAR = 16, TURN_REACH = 24;

    public static boolean crowdOk(double off, boolean archer, java.util.function.BooleanSupplier line) {
        return off >= CROWD_CLEAR && !(archer && off < ARCHER_CLEAR && line.getAsBoolean());
    }

    // the first shore the look finds that is ok, out of the throwers' line (unseen, null: not asked) before one in it, and within each
    // of the two clear of the crowd (noCrowd, null: not asked) before one that is not
    public static <T> java.util.Optional<T> first(java.util.function.Function<java.util.function.Predicate<T>, java.util.Optional<T>> look,
            java.util.function.Predicate<T> ok, java.util.function.Predicate<T> unseen, java.util.function.Predicate<T> noCrowd) {
        java.util.Optional<T> found = java.util.Optional.empty();
        if (unseen != null) {
            if (noCrowd != null) found = look.apply(ok.and(unseen).and(noCrowd));
            if (found.isEmpty()) found = look.apply(ok.and(unseen));
        }
        if (found.isEmpty() && noCrowd != null) found = look.apply(ok.and(noCrowd));
        return found.isEmpty() ? look.apply(ok) : found;
    }

    // how near the straight way from (px, pz) to (x, z) comes to the foe
    static double passes(double x, double z, double px, double pz, Foe f) {
        double dx = x - px, dz = z - pz, way = dx * dx + dz * dz;
        double along = way < 0.01 ? 0 : Math.max(0, Math.min(1, ((f.x - px) * dx + (f.z - pz) * dz) / way));
        return Math.hypot(px + dx * along - f.x, pz + dz * along - f.z);
    }

    // with no such shore: a swim away from the witches, only with one about and never in a trident's sight (seven throws in 15 s)
    public static boolean swimsAway(List<Foe> foes, long ticks) {
        return ticks < AWAY_TICKS && foes.stream().anyMatch(f -> f.kind == Kind.WITCH) && foes.stream().noneMatch(f -> f.kind == Kind.TRIDENT);
    }

    // out of whose line a shore is better: a creeper has none
    public static boolean shoots(Foe f) {
        return f.kind != Kind.CREEPER;
    }

    // the shore picked last, by a run or by the heal stand after it: one pick for both, else the swim turns round where the one
    // hands over to the other
    public record Pick(int x, int y, int z) {
    }

    private static Pick _pick;
    private static long _pickAt = Long.MIN_VALUE / 2;

    public static void picked(Pick pick, long now) {
        _pick = pick;
        _pickAt = now;
    }

    public static Pick last(long now) {
        return _pick != null && now >= _pickAt && now - _pickAt <= AGAIN ? _pick : null;
    }
}
