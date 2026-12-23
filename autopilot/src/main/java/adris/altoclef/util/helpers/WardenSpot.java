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

    private record Spot(int id, String dimension, double x, double z) {
    }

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
            if (distance <= SEEN && note(w.getId(), dimension(player.level()), w.getX(), w.getZ())) {
                adris.altoclef.Debug.logInternal(String.format(java.util.Locale.ROOT,
                        "warden_spot: a warden at %d %d %d, %.1f blocks off: no mob under the ground within %d of it is hunted for this order",
                        w.getBlockX(), w.getBlockY(), w.getBlockZ(), distance, (int) KEEP_OFF));
            }
        }
        return near;
    }

    /** A warden's place, its last one kept; true when that warden is new. */
    static synchronized boolean note(int id, String dimension, double x, double z) {
        boolean known = SPOTS.removeIf(s -> s.id() == id && s.dimension().equals(dimension));
        if (SPOTS.size() >= MAX) SPOTS.remove(0);
        SPOTS.add(new Spot(id, dimension, x, z));
        return !known;
    }

    /** Within KEEP_OFF across of a warden's place. */
    static synchronized boolean near(String dimension, double x, double z) {
        for (Spot s : SPOTS) {
            if (s.dimension().equals(dimension) && Math.hypot(s.x() - x, s.z() - z) <= KEEP_OFF) return true;
        }
        return false;
    }

    /** Near a warden's place and under the ground (SurfaceWant.DEEP under the column's surface). */
    static boolean refuses(String dimension, double x, int feetY, double z, int surfaceY) {
        return SurfaceWant.deep(feetY, surfaceY) && near(dimension, x, z);
    }

    /** This mob is not hunted: it is under the ground near where a warden was seen. */
    public static boolean refuses(Entity e) {
        if (size() == 0 || !on()) return false;
        Level level = e.level();
        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, e.getBlockX(), e.getBlockZ());
        return refuses(dimension(level), e.getX(), e.getBlockY(), e.getZ(), surface);
    }

    /** Whether a refused drop so far off is left lying: one at the feet is taken, that is no walk back (pure). */
    static boolean leavesDrop(boolean refused, double distance) {
        return refused && distance > DROP_NEAR;
    }

    /** This drop is not walked to: under the ground near where a warden was seen, and not at the buddy's feet. */
    public static boolean refusesDrop(net.minecraft.world.entity.item.ItemEntity drop, Player player) {
        return leavesDrop(refuses(drop), drop.distanceTo(player));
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
    }
}
