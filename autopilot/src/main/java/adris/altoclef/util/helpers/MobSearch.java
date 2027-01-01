package adris.altoclef.util.helpers;

// (Tuning mob_search_giveup, a fix of 16 Dec 2026, on; read by the buddy, Alto.mobSearchGaveUp) the animal search's dry clock.
// A drop of a wild animal (leather, wool, feathers, an ink sac) is hunted by KillAndLootTask, and with no animal of the kind
// tracked its search is a bare TimeoutWanderTask with no end of its own: realfort-trekzo r47 (leather 8, a base on frozen
// ocean and stony shore) wandered 1480 blocks through snowy slopes, ice spikes and jagged peaks for 40 minutes with no cow,
// and realfort-wol-proef r1 and r2 (wool) searched cold mountains 27-35 minutes with no sheep within 128, until the rig
// stopped them, and a player's buddy would wander on without end. So the search counts its own time with no animal of the
// kind in sight; at the limit (Tuning mob_search_minutes) the buddy gives the order up alive with that reason, as the slime
// hunt's dry clock does for slime balls.
// Only a search of a kind that is no monster, in the overworld, for any of its kind (not one given animal): the night's
// monsters come with the dark (their hunts have their own rules), and a food hunt picks one animal it has seen. The clock runs
// only while the search's wander ticks: a meal, a fight or a chase in between stops it, a tick after a gap counts as at most
// GAP_TICKS, and an animal of the kind in sight starts it again.
public final class MobSearch {
    public static final String SWITCH = "mob_search_giveup";
    public static final String MINUTES = "mob_search_minutes";
    // forty-five game minutes of the search with none of the kind in sight: passed orders searched that long and still found
    // their animal (of 22 wool, bed and carpet orders that passed after 12 game minutes or more on cascade, 1-16 Dec 2026, six
    // searched over 15 minutes with none in sight, four over 20, the longest 40.6: white wool, wide3 r105), so a shorter limit
    // gives passes up. The rig stops a stall at 40 minutes anyway; the limit is the end a player's buddy never had
    public static final double DEFAULT_MINUTES = 45;
    public static final long GAP_TICKS = 20;
    // a sighting after a search this long is logged (the data for the limit)
    static final long LOG_TICKS = 2L * 60 * 20;

    private MobSearch() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    public static long limitTicks() {
        return limitTicks(Tuning.get(MINUTES, DEFAULT_MINUTES));
    }

    static long limitTicks(double minutes) {
        return Math.max(1, Math.round(minutes * 1200));
    }

    // the search of this hunt counts: any of a kind (no given animal), no monster, in the overworld
    public static boolean counts(Class<?> kind, int onlyId, boolean overworld) {
        return kind != null && onlyId < 0 && overworld && !net.minecraft.world.entity.monster.Enemy.class.isAssignableFrom(kind);
    }

    // the kind in words: GlowSquid is "glow squid"
    public static String kindName(Class<?> kind) {
        return kind == null ? "animal" : kindName(kind.getSimpleName());
    }

    static String kindName(String simple) {
        if (simple == null || simple.isEmpty()) return "animal";
        return simple.replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase(java.util.Locale.ROOT);
    }

    // the order's search, begun anew at every order's start (RunMemory.orderStart)
    public static final Order ORDER = new Order();

    public static void orderStart() {
        ORDER.reset();
    }

    // why the order gives up after `dry` ticks of the search for `kind` with none in sight at the limit `limit`, or null
    public static String giveUpWhy(long dry, long limit, String kind) {
        return dry >= limit ? Math.round(limit / 1200.0) + " game minutes of the search with no " + (kind == null ? "animal" : kind)
                + " in sight" : null;
    }

    public static final class Order {
        // a clock per kind (a fix of 1 Jan 2027): a sheep seen by the night's hunt for a bed's wool started the clock of an order for
        // rabbit hides again every evening (realfort-wide7 run 67)
        private final java.util.Map<String, Long> _dryOf = new java.util.HashMap<>();
        private long _dry;
        private long _last = Long.MIN_VALUE;
        private String _kind;
        private boolean _said;

        public void reset() {
            _dryOf.clear();
            _dry = 0;
            _last = Long.MIN_VALUE;
            _kind = null;
            _said = false;
        }

        // a tick of the search for `kind` at game time `now`: `seen` one of the kind in sight starts the clock again and returns
        // the search's length before it (for a log line), else the time since the search's last tick, at most GAP_TICKS, is
        // added. Returns -1 when nothing is to be said, -2 once on the tick the clock first reaches `limit`
        public long tick(long now, boolean seen, String kind, long limit) {
            long step = _last == Long.MIN_VALUE ? 0 : Math.max(0, Math.min(GAP_TICKS, now - _last));
            _last = now;
            if (kind != null && !kind.equals(_kind)) {
                if (_kind != null) _dryOf.put(_kind, _dry);
                _dry = _dryOf.getOrDefault(kind, 0L);
                _kind = kind;
                _said = false;
            }
            if (seen) {
                long was = _dry;
                _dry = 0;
                _said = false;
                return was >= LOG_TICKS ? was : -1;
            }
            _dry += step;
            if (_dry >= limit && !_said) {
                _said = true;
                return -2;
            }
            return -1;
        }

        public long dry() {
            return _dry;
        }

        public String kind() {
            return _kind;
        }
    }
}
