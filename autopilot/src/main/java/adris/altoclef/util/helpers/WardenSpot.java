package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * (Tuning warden_spot, a fix of 22 Dec 2026, on) Where a warden was seen, kept for the order: no mob under the ground near there
 * is hunted, and a search near there climbs out first. A buddy hunting endermen saw a warden in a cave, ran 63 blocks, ate, and
 * the hunt went back down into the same cave for the next enderman: a boom, a creeper and a blow killed it in 1.4 s
 * (realfort-mobs20 r47). The place and not the biome: nothing spawns in the deep dark, the caves beside it are where the hunt
 * goes. For the whole order and not some minutes: the shriek that called the warden leaves the warning level at its top, and it
 * drops one per 10 minutes (WardenSpawnTracker), so till then one more shriek calls the next. Since 23 Dec 2026 a drop there is
 * left lying too: two walks back for one bone 22 blocks off, a warden beside it, ended in a blow and a boom (realfort-mobs20 r77).
 */
public final class WardenSpot {
    public static final String SWITCH = "warden_spot";
    // a warden this near is noted
    public static final double SEEN = 24;
    // across from where it was last seen: no hunt under the ground here
    public static final double KEEP_OFF = 48;
    // a run from other mobs steers clear of a warden this near too (the foe list takes one from 16)
    public static final double CROWD = 32;
    // a drop this near is picked up all the same
    static final double DROP_NEAR = 4;
    static final int MAX = 8;
    // (Tuning warden_trail, a fix of 28 Dec 2026, on) a way back up the buddy's own trail that leads this near to where a warden
    // was in the last RECENT ticks is no way: home it goes otherwise. the way down led past a deep dark, the walk home went back
    // along it with the goods in the bag, ran from the warden and took the same cell up again, twice (realfort-vierjanbmobs r2)
    public static final String TRAIL_SWITCH = "warden_trail";
    static final double TRAIL_OFF = 20;
    // the cells ahead looked at on the walk; and how much nearer to the warden than the feet a cell must be to lead there
    public static final int TRAIL_AHEAD = 32;
    static final double LEADS = 3;
    // a warden digs itself away after a minute with nothing to hear, other mobs can hold it longer
    static final long RECENT = 6000;
    // (Tuning warden_path, a fix of 28 Dec 2026, on) the path finder's price round a warden: as wide as its hearing (16) and its
    // boom (15), and dearer than another mob's (8 wide, twice), so a walk and a run go round it where there is a way round. a
    // price and no ban: the only way out stays open
    public static final String PATH_SWITCH = "warden_path";
    public static final int PATH_RADIUS = 16;
    public static final double PATH_FACTOR = 8;

    // (Tuning warden_wide, a fix of 28 Dec 2026, on) and round one that was agitated or angry in the last RECENT ticks as wide as its anger
    // makes the buddy run (CombatCommit.WARDEN_ANGRY, 24) and two more: the way home went up 17 from it, outside the price, was heard,
    // run from, clear and taken again, 90 runs in 20 minutes (realfort-wardendiep r6)
    public static final String WIDE_SWITCH = "warden_wide";
    static final int WIDE_RADIUS = 26;
    // (Tuning warden_inner, a fix of 28 Dec 2026, on) and PATH_FACTOR once more this near to one: a flat price costs no more at one block than at
    // 25, so inside it a way past the warden was as cheap as one off (realfort-wardendiep r10). still no ban
    public static final String INNER_SWITCH = "warden_inner";
    public static final int INNER_RADIUS = 5;
    public static final String RUN_ON_SWITCH = "warden_run_on";
    // (Tuning warden_way, a fix of 29 Dec 2026, on) prey under the ground is refused by the way to it too: the straight line across from the
    // buddy to it leads by a warden's place (byWarden). the spider beside a warden was dropped, the next one, 52 from it, hunted at once down
    // the same shaft past two of them (realfort-mobs42 r51)
    public static final String WAY_SWITCH = "warden_way";

    // (Tuning warden_ore, 31 Dec 2026, off till a trial beside its own without) no ore is mined this near to where a warden was in the last RECENT ticks, whatever its
    // mood, and a branch mine there first walks AWAY blocks off. calm ones 10 to 20 off were mined and fought beside until three noises
    // had them angry: three dead of eight (realfort-gangweer2-proef r1, r4, r9). it hears 16 off and smells 24
    public static final String ORE_SWITCH = "warden_ore";
    static final double ORE_OFF = 24;
    public static final int AWAY = 48;
    // (Tuning warden_no_perch, 31 Dec 2026, off till the same trial) no pillar with an angry warden about, and one held is left: ten seconds up there
    // against zombies were two booms (r1)
    public static final String PERCH_SWITCH = "warden_no_perch";

    private record Spot(int id, String dimension, double x, double y, double z, long at, int mood, long roused) {
    }

    private static final long NEVER = Long.MIN_VALUE / 2;

    private static final List<Spot> SPOTS = new ArrayList<>();

    private WardenSpot() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    /** Every combat tick: notes the wardens within SEEN and hands back the live ones within CROWD. */
    public static List<Warden> tick(Player player) {
        if (!on()) return List.of();
        List<Warden> near = new ArrayList<>();
        for (Warden w : player.level().getEntitiesOfClass(Warden.class, player.getBoundingBox().inflate(CROWD))) {
            double distance = w.distanceTo(player);
            if (!w.isAlive() || distance > CROWD) continue;
            near.add(w);
            if (distance > SEEN) continue;
            int anger = w.getClientAngerLevel();
            int was = moodOf(w.getId(), dimension(player.level()));
            boolean first = note(w.getId(), dimension(player.level()), w.getX(), w.getY(), w.getZ(), player.level().getGameTime(), mood(anger));
            if (!first && was != mood(anger)) {
                adris.altoclef.Debug.logInternal(String.format(java.util.Locale.ROOT, "warden_spot: the warden at %d %d %d, %.1f blocks off, is %s now (anger %d)",
                        w.getBlockX(), w.getBlockY(), w.getBlockZ(), distance, moodName(mood(anger)), anger));
            }
            if (first) {
                adris.altoclef.Debug.logInternal(String.format(java.util.Locale.ROOT,
                        "warden_spot: a warden at %d %d %d, %.1f blocks off, %s (anger %d): no mob under the ground within %d of it is hunted for this order",
                        w.getBlockX(), w.getBlockY(), w.getBlockZ(), distance, moodName(mood(anger)), anger, (int) KEEP_OFF));
            }
        }
        return near;
    }

    /** A warden's place, its last one kept; true when that warden is new. */
    static boolean note(int id, String dimension, double x, double z) {
        return note(id, dimension, x, 0, z, 0, 0);
    }

    static synchronized boolean note(int id, String dimension, double x, double y, double z, long now, int mood) {
        long roused = mood > 0 ? now : NEVER;
        for (Spot s : SPOTS) if (s.id() == id && s.dimension().equals(dimension)) roused = Math.max(roused, s.roused());
        boolean known = SPOTS.removeIf(s -> s.id() == id && s.dimension().equals(dimension));
        if (SPOTS.size() >= MAX) SPOTS.remove(0);
        SPOTS.add(new Spot(id, dimension, x, y, z, now, mood, roused));
        return !known;
    }

    // (Tuning warden_anger, a fix of 28 Dec 2026, on) a run from a warden goes by its anger (CombatCommit.wardenFacts)
    public static final String ANGER_SWITCH = "warden_anger";

    /** How far the nearest calm, agitated and angry warden is, infinity for none or with the switch off. */
    public static double[] byAnger(Player player, List<? extends Entity> wardens) {
        double[] near = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
        if (wardens.isEmpty() || Tuning.get(ANGER_SWITCH, 0) <= 0) return near;
        for (Entity e : wardens) {
            if (!(e instanceof Warden w) || !w.isAlive()) continue;
            // (warden_boom_goal) out of its boom's reach in height is out of reach
            if (Tuning.get(BOOM_SWITCH, 0) > 0 && Math.abs(w.getY() - player.getY()) >= BOOM_UP + 1) continue;
            int mood = mood(w.getClientAngerLevel());
            near[mood] = Math.min(near[mood], w.distanceTo(player));
        }
        return near;
    }

    // (Tuning warden_dig, a fix of 28 Dec 2026, on) a run from a warden that digs down gains ground (CombatCommit.wardenDig)
    public static final String DIG_SWITCH = "warden_dig";

    // (Tuning warden_boom_goal, 28 Dec 2026, off) the boom reaches under 15 across and under 20 up or down, through rock (SonicBoom's
    // closerThan, asked as it starts and as it hits): a run is done two past either
    public static final String BOOM_SWITCH = "warden_boom_goal";
    static final double BOOM_ACROSS = 15;
    static final double BOOM_UP = 20;
    static final double BOOM_SPARE = 2;

    /** A live warden that is agitated or angry. */
    public static boolean booms(Entity e) {
        return e instanceof Warden w && w.isAlive() && mood(w.getClientAngerLevel()) > 0;
    }

    /** The places of the crowd's wardens after the buddy, null for none or with the switch off. */
    public static double[][] booming(List<? extends Entity> crowd) {
        if (crowd == null || Tuning.get(BOOM_SWITCH, 0) <= 0) return null;
        List<double[]> at = new ArrayList<>();
        for (Entity e : crowd) if (booms(e)) at.add(new double[]{e.getX(), e.getY(), e.getZ()});
        return at.isEmpty() ? null : at.toArray(new double[0][]);
    }

    // (Tuning warden_run_far, 31 Dec 2026, off) a run's legs end RUN_FAR across from an angry or agitated warden, not where they end from
    // other mobs (17): the run is over at 24 only, and between the two the buddy stood or went a cell at a time till the warden was
    // within its boom's 15 again (realfort-gangweer2-proef r1, r4, r9). as far as one is still listed (CROWD); no other end of the run
    public static final String FAR_SWITCH = "warden_run_far";
    static final double RUN_FAR = CROWD;
    // its pull beside the crowd's, which is a mean over all of it: four zombies cut the warden's to a fifth
    static final double FAR_PULL = 4;

    /** The places of the crowd's angry and agitated wardens, null for none or with the switch off. */
    public static double[][] roused(List<? extends Entity> crowd) {
        if (crowd == null || Tuning.get(FAR_SWITCH, 0) <= 0) return null;
        List<double[]> at = new ArrayList<>();
        for (Entity e : crowd) if (booms(e)) at.add(new double[]{e.getX(), e.getY(), e.getZ()});
        return at.isEmpty() ? null : at.toArray(new double[0][]);
    }

    /** The blocks a cell is short of RUN_FAR across from the nearest of them; the height counts for nothing (pure). */
    public static double farShort(double[][] wardens, double x, double z) {
        double most = 0;
        if (wardens != null) for (double[] w : wardens) most = Math.max(most, RUN_FAR - Math.hypot(x - w[0], z - w[2]));
        return most;
    }

    /** What that costs a run's search, in ticks (pure). */
    public static double farCost(double[][] wardens, double x, double z) {
        return farShort(wardens, x, z) * FAR_PULL * CrowdRepulsion.COST_PER_BLOCK;
    }

    /** The blocks a cell is short of being out of every boom's reach, the nearer way of across and height; 0 when it is out (pure). */
    public static double boomShort(double[][] wardens, double x, double y, double z) {
        double most = 0;
        for (double[] w : wardens) {
            double across = BOOM_ACROSS + BOOM_SPARE - Math.hypot(x - w[0], z - w[2]);
            double up = BOOM_UP + BOOM_SPARE - Math.abs(y - w[1]);
            most = Math.max(most, Math.min(across, up));
        }
        return most;
    }

    /** Whether a boom reaches the player now: no meal is begun there. */
    public static boolean inBoom(Player player, List<? extends Entity> wardens) {
        double[][] at = wardens.isEmpty() ? null : booming(wardens);
        return at != null && boomShort(at, player.getX(), player.getY(), player.getZ()) > 0;
    }

    /** AngerLevel's steps: calm, agitated from 40, angry from 80 (pure). */
    static int mood(int anger) {
        return anger >= 80 ? 2 : anger >= 40 ? 1 : 0;
    }

    private static String moodName(int mood) {
        return mood == 2 ? "angry" : mood == 1 ? "agitated" : "calm";
    }

    private static synchronized int moodOf(int id, String dimension) {
        for (Spot s : SPOTS) if (s.id() == id && s.dimension().equals(dimension)) return s.mood();
        return -1;
    }

    /** The places {x, y, z, id, 1 when it was roused of late or 0} of the wardens seen in the last RECENT ticks. */
    static synchronized List<double[]> recent(String dimension, long now) {
        List<double[]> out = new ArrayList<>();
        for (Spot s : SPOTS) {
            if (s.dimension().equals(dimension) && now >= s.at() && now - s.at() <= RECENT) {
                out.add(new double[]{s.x(), s.y(), s.z(), s.id(), now - s.roused() <= RECENT ? 1 : 0});
            }
        }
        return out;
    }

    /** Whether the second price lies round one of recent()'s places. */
    public static boolean inner(double[] place) {
        return place[4] > 0 && Tuning.get(INNER_SWITCH, 0) > 0;
    }

    /** How wide the path finder's price lies round one of recent()'s places. */
    public static int pathRadius(double[] place) {
        return place[4] > 0 && Tuning.get(WIDE_SWITCH, 0) > 0 ? WIDE_RADIUS : PATH_RADIUS;
    }

    /** The places for the path finder's price, none with the switch off. */
    public static List<double[]> pathPlaces(Level level) {
        return size() == 0 || !on() || Tuning.get(PATH_SWITCH, 0) <= 0 ? List.of() : recent(dimension(level), level.getGameTime());
    }

    /**
     * The first cell of the way from index from on, count cells at most, that leads to a warden's place: within TRAIL_OFF of it
     * and LEADS nearer to it than the feet are (a way that leads off it is walked); null when there is none (pure).
     */
    static int[] leadsThere(List<int[]> way, int from, int count, double x, double y, double z, List<double[]> places) {
        for (double[] p : places) {
            double feet = dist(x, y, z, p);
            for (int i = Math.max(0, from); i < way.size() && i - from < count; i++) {
                int[] c = way.get(i);
                double off = dist(c[0] + 0.5, c[1], c[2] + 0.5, p);
                if (off <= TRAIL_OFF && off <= feet - LEADS) return c;
            }
        }
        return null;
    }

    private static double dist(double x, double y, double z, double[] p) {
        double dx = x - p[0], dy = y - p[1], dz = z - p[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** The cell for which this way home is none, null when it may be walked. */
    public static int[] closes(List<int[]> way, int from, int count, Player player) {
        if (size() == 0 || !on() || Tuning.get(TRAIL_SWITCH, 0) <= 0) return null;
        return leadsThere(way, from, count, player.getX(), player.getY(), player.getZ(), recent(dimension(player.level()), player.level().getGameTime()));
    }

    /** The place {x, y, z} of a warden seen of late that is too near to this cell to mine there, null for none. */
    public static double[] byOre(Player player, double x, double y, double z) {
        if (size() == 0 || !on() || Tuning.get(ORE_SWITCH, 0) <= 0) return null;
        return byOre(recent(dimension(player.level()), player.level().getGameTime()), x, y, z);
    }

    static double[] byOre(List<double[]> places, double x, double y, double z) {
        double[] nearest = null;
        double best = Double.POSITIVE_INFINITY;
        for (double[] p : places) {
            double across = Math.hypot(p[0] - x, p[2] - z);
            // (any depth under it: the shaft down to ore 27 below went past the warden, realfort-wardenerts-proef r4 and r5)
            if (across > ORE_OFF || y - p[1] > ORE_OFF || across >= best) continue;
            best = across;
            nearest = p;
        }
        return nearest;
    }

    private static long _oreSaid = NEVER;

    /** Whether this ore is left alone for a warden; said at most once a minute. */
    public static boolean refusesOre(Player player, net.minecraft.core.BlockPos ore) {
        double[] by = byOre(player, ore.getX() + 0.5, ore.getY(), ore.getZ() + 0.5);
        if (by == null) return false;
        long now = player.level().getGameTime();
        if (now < _oreSaid || now - _oreSaid >= 1200) {
            _oreSaid = now;
            adris.altoclef.Debug.logInternal(String.format(java.util.Locale.ROOT, "warden_ore: the ore at %s is left, a warden was seen at %.0f %.0f %.0f",
                    ore.toShortString(), by[0], by[1], by[2]));
        }
        return true;
    }

    /** Within KEEP_OFF across of a warden's place. */
    static synchronized boolean near(String dimension, double x, double z) {
        for (Spot s : SPOTS) {
            if (s.dimension().equals(dimension) && Math.hypot(s.x() - x, s.z() - z) <= KEEP_OFF) return true;
        }
        return false;
    }

    // (29 Dec 2026) prey once refused stays so till its way clears every ring by this much: a buddy 48 from the warden had an enderman
    // refused at one block and allowed at the next, hunt and climb in turn, for three minutes (realfort-prooiparel-proef r2)
    static final double HELD_SPARE = 8;
    private static final int MAX_HELD = 64;
    private static final java.util.LinkedHashSet<Integer> HELD = new java.util.LinkedHashSet<>();

    /**
     * Whether prey under the ground at (bx, bz) is off for a buddy at (ax, az), held when it was off the last time (pure). Its own
     * place in the ring round a warden's, as before; or the straight line across to it leads through the ring: LEADS nearer to the
     * warden than the buddy stands, or any way at all from within SEEN of it. Prey that lies away from the warden is hunted from farther off.
     */
    static boolean byWarden(double wx, double wz, double ax, double az, double bx, double bz, boolean held) {
        double spare = held ? HELD_SPARE : 0;
        if (Math.hypot(wx - bx, wz - bz) <= KEEP_OFF + spare) return true;
        double dx = bx - ax, dz = bz - az, len = dx * dx + dz * dz;
        double t = len == 0 ? 0 : Math.clamp(((wx - ax) * dx + (wz - az) * dz) / len, 0, 1);
        double nearest = Math.hypot(wx - ax - t * dx, wz - az - t * dz), own = Math.hypot(wx - ax, wz - az);
        return nearest <= KEEP_OFF + spare && (own <= SEEN + spare || nearest < own - (held ? 0 : LEADS));
    }

    /** Prey (its entity's id) under the ground by a warden's place, or the way to it from (fromX, fromZ) leads by there. */
    static synchronized boolean refusesWay(int id, String dimension, double fromX, double fromZ, double x, int feetY, double z, int surfaceY) {
        boolean held = HELD.contains(id), off = false;
        if (SurfaceWant.deep(feetY, surfaceY)) {
            for (Spot s : SPOTS) off |= s.dimension().equals(dimension) && byWarden(s.x(), s.z(), fromX, fromZ, x, z, held);
        }
        if (off && !held) {
            if (HELD.size() >= MAX_HELD) HELD.remove(HELD.iterator().next());
            HELD.add(id);
        } else if (!off && held) {
            HELD.remove(id);
        }
        return off;
    }

    /**
     * Whether a climb out begins here though the sky is in view: under the ground near a warden's place. The foot of the buddy's own
     * open shaft counts as sky, and the search went on down there.
     */
    public static boolean climbsOut(Player player) {
        return size() > 0 && on() && Tuning.get(WAY_SWITCH, 0) > 0 && near(dimension(player.level()), player.getX(), player.getZ());
    }

    /** Near a warden's place and under the ground (SurfaceWant.DEEP under the column's surface). */
    static boolean refuses(String dimension, double x, int feetY, double z, int surfaceY) {
        return SurfaceWant.deep(feetY, surfaceY) && near(dimension, x, z);
    }

    /** This mob is not hunted: it is under the ground near where a warden was seen, or the way to it leads by there (warden_way). */
    public static boolean refuses(Entity e) {
        if (size() == 0 || !on()) return false;
        Player p = Tuning.get(WAY_SWITCH, 0) > 0 ? Minecraft.getInstance().player : null;
        if (p == null || p.level() != e.level()) return refusesPlace(e);
        return refusesWay(e.getId(), dimension(e.level()), p.getX(), p.getZ(), e.getX(), e.getBlockY(), e.getZ(), surface(e));
    }

    /** Under the ground near where a warden was seen, wherever the buddy is: a drop's test (loot on the far side is walked to). */
    private static boolean refusesPlace(Entity e) {
        return size() > 0 && on() && refuses(dimension(e.level()), e.getX(), e.getBlockY(), e.getZ(), surface(e));
    }

    private static int surface(Entity e) {
        return e.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, e.getBlockX(), e.getBlockZ());
    }

    /** Whether a refused drop so far off is left lying: one at the feet is taken, that is no walk back (pure). */
    static boolean leavesDrop(boolean refused, double distance) {
        return refused && distance > DROP_NEAR;
    }

    /** This drop is not walked to: under the ground near where a warden was seen, and not at the buddy's feet. */
    public static boolean refusesDrop(net.minecraft.world.entity.item.ItemEntity drop, Player player) {
        return leavesDrop(refusesPlace(drop), drop.distanceTo(player));
    }

    /** A tick of a search for a mob near a warden's place: the search is for the surface, so the wander climbs out first. */
    public static void wander(String what, long now) {
        if (size() == 0 || !on()) return;
        Player p = Minecraft.getInstance().player;
        if (p != null && near(dimension(p.level()), p.getX(), p.getZ())) SurfaceWant.want(what, now);
    }

    private static String dimension(Level level) {
        return level.dimension().toString();
    }

    public static synchronized int size() {
        return SPOTS.size();
    }

    public static synchronized void clear() {
        SPOTS.clear();
        HELD.clear();
        _oreSaid = NEVER;
    }
}
