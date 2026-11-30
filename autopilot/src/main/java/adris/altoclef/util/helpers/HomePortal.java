package adris.altoclef.util.helpers;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.movement.EnterNetherPortalTask;
import baritone.api.utils.BlockOptionalMetaLookup;
import baritone.api.utils.Dimension;
import baritone.cache.FasterWorldScanner;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

// (Tuning base_portal_cast, the maintainer's rule of 29 Nov 2026, on) the portal of an order into the nether from a stocked
// base is made at home before the buddy sets out: a portal that stands at the base is used (base_portal_known); with none,
// one is built near the bed from the bag's obsidian and flint and steel; without ten obsidian it is cast there from the lava
// buckets and the water bucket the stocking pass took from the base's chests; only then the world (the route's own way). the
// frame goes up outside the base guard's box (base_no_break), so nothing of the base is broken or built for it, on firm
// ground near the bed (HomePortalTask). the portal made or found is the base's for the rest of the order: the way into the
// nether walks back to it (DefaultGoToDimensionTask), and the route asks no obsidian while it stands. pure but for the parts
// marked as the game's, so the choices are tested without a game
public final class HomePortal {
    private HomePortal() {
    }

    public static boolean on() {
        return Tuning.get("base_portal_cast", 0) > 0;
    }

    // a frame without its corners: ten obsidian, so ten lava buckets for a cast of all of it
    public static final int FRAME = 10;
    // the frame's two sides, three high each, every block on the one under it: in a cast the bag's obsidian goes there first,
    // and the rest is cast (the top two have nothing under them before the cast's mould, the bottom two lie in the floor)
    public static final int SIDES = 6;
    // a portal within this many blocks of the bed is the base's (the buddy's base radius)
    public static final double STANDS_NEAR = 48;
    // the site's origin within SITE_NEAR blocks of the bed across, SITE_FAR when nothing nearer will do, and within SITE_DY
    // blocks up or down
    public static final int SITE_NEAR = 24, SITE_FAR = 32, SITE_DY = 6;
    // the most blocks the frame's space may need broken (grass with a flower, a bush, some leaves)
    public static final int SITE_DIG = 8;
    // a new site keeps this far across from every site given up before (ConstructNetherPortalObsidianTask.DROP_AWAY)
    public static final double SITE_AWAY = 8;
    // (Tuning base_portal_site_wide, a fix of 30 Nov 2026, on) with no site by those limits, one more pass within SITE_FAR
    // across, SITE_DY_WIDE up or down and up to SITE_DIG_WIDE natural blocks cut away: a base on a peak or a slope had no
    // floor of three by four within 6 of the bed's height and 8 blocks to break (3 of 16 home portals on box 1, 30 Nov:
    // a bed at y 120 on a rim, the ground 60 below within 20 blocks), and the order fell back on casting single obsidian
    // blocks in the world
    public static final int SITE_DY_WIDE = 16, SITE_DIG_WIDE = 24;

    public static boolean siteWideOn() {
        return Tuning.get("base_portal_site_wide", 0) > 0;
    }

    // ---------- the way: obsidian, lava buckets, or none ----------

    public enum Way {
        OBSIDIAN("a frame of obsidian"), LAVA("a cast from lava buckets"), NONE("none");

        public final String words;

        Way(String words) {
            this.words = words;
        }
    }

    // the lava buckets a cast wants with this much obsidian in the bag: the sides take the obsidian, the rest is cast
    public static int lavaFor(int obsidian) {
        return FRAME - Math.min(Math.max(obsidian, 0), SIDES);
    }

    // how the portal is made at home from the bag: ten obsidian and a flint and steel make a frame; else enough lava buckets
    // (lavaFor), a water bucket and a flint and steel make a cast; else none (the world, the route's own way)
    public static Way way(int obsidian, int lava, boolean water, boolean flint) {
        if (!flint) return Way.NONE;
        if (obsidian >= FRAME) return Way.OBSIDIAN;
        if (water && lava >= lavaFor(obsidian)) return Way.LAVA;
        return Way.NONE;
    }

    // why the bag makes no portal at home
    public static String whyNone(int obsidian, int lava, boolean water, boolean flint) {
        List<String> short_ = new ArrayList<>();
        if (!flint) short_.add("no flint and steel");
        if (obsidian < FRAME) {
            short_.add(String.format(Locale.ROOT, "%d obsidian of %d", obsidian, FRAME));
            if (lava < lavaFor(obsidian)) short_.add(String.format(Locale.ROOT, "%d lava buckets of %d for a cast", lava, lavaFor(obsidian)));
            if (!water) short_.add("no water bucket for a cast");
        }
        return "the bag after the pass holds " + String.join(", ", short_);
    }

    // the lines the stocking pass takes for a cast at home once every container has been looked into, from what the bag and
    // the base's containers hold together: none when the order does not go into the nether, a portal stands at the base,
    // the obsidian makes a frame of its own, or the lava buckets, a water bucket or a flint and steel are short. the obsidian
    // is the loadout's own line (taken as far as the base has it) and it counts: the cast wants that many lava buckets fewer.
    // the lava buckets are taken whatever room the bag has (BasePack.Line.whole): they are emptied before the order sets out.
    // last, the blocks of the cast's mould and a way out (CAST_BLOCKS), whatever room the bag has too: the loadout's 64 blocks
    // are a stock that waits while the bag is nearly full, the lava buckets filled it, and a cast went up with the 16 of the
    // first blocks line, spent them on its first cells, and fetched dirt and cobblestone 104 times (smoke of 29 Nov 2026, t7).
    // after the lava buckets, which take a slot each; the blocks fill the stack the bag holds already
    public static List<BasePack.Line> packLines(boolean intoNether, boolean standing, int obsidian, int lava, int water, int flint) {
        if (!intoNether || standing || obsidian >= FRAME) return List.of();
        int need = lavaFor(obsidian);
        if (lava < need || water < 1 || flint < 1) return List.of();
        return List.of(BasePack.Line.whole("lava buckets for the portal", List.of("lava_bucket"), need),
                new BasePack.Line("water bucket for the portal", List.of("water_bucket"), 1),
                new BasePack.Line("flint and steel for the portal", List.of("flint_and_steel"), 1),
                BasePack.Line.whole("blocks for the cast's mould", List.of("cobblestone", "cobbled_deepslate"), CAST_BLOCKS));
    }

    // the blocks a cast at home packs: the mould round each cell and the pillars up to the top cells and down again
    public static final int CAST_BLOCKS = 64;

    // ---------- the site ----------

    // what a cell holds, as the site's choice reads it
    public enum Cell {
        // air, or what a block replaces (grass, a snow layer): nothing to clear
        OPEN,
        // a plant or leaves: broken to clear, no ground to build the frame's floor in
        LOOSE,
        // natural ground (stone, dirt, sand, the ores): stood on, and broken where the frame goes
        FIRM,
        // a block someone put there (planks, bricks, a path): stood on, never broken for the portal
        BUILT,
        // a block never broken in time (obsidian, bedrock, one too slow for the bag's tools) or one with a block entity
        HARD,
        // lava or water
        WET
    }

    public interface Grid {
        Cell at(int x, int y, int z);
    }

    // the frame's ten cells at an origin: the plane x = origin's, two wide (z and z + 1), three high (y to y + 2), the bottom in
    // the floor (y - 1), the corners left out (the cells of ConstructNetherPortalBucketTask's and ...ObsidianTask's frame)
    public static List<BlockPos> frame(BlockPos o) {
        List<BlockPos> out = new ArrayList<>(FRAME);
        for (int y = 0; y <= 2; y++) out.add(o.offset(0, y, -1));
        for (int y = 0; y <= 2; y++) out.add(o.offset(0, y, 2));
        out.add(o.offset(0, 3, 0));
        out.add(o.offset(0, 3, 1));
        out.add(o.offset(0, -1, 0));
        out.add(o.offset(0, -1, 1));
        return out;
    }

    // the box round an origin that holds no lava or water (the cast's portalable region with its buffer, as
    // ConstructNetherPortalBucketTask.getPortalableRegion checks it)
    static final int RX0 = -2, RX1 = 3, RY0 = -1, RY1 = 5, RZ0 = -3, RZ1 = 4;
    // the space over the floor the frame, its inside and its two stands take, and the cast's ledges up to the top: clear, or
    // cleared of plants
    static final int SX0 = -1, SX1 = 1, SY0 = 0, SY1 = 5, SZ0 = -1, SZ1 = 2;

    // the whole region lies outside the base guard's box across (x and z): nothing of the base is broken or built for it
    public static boolean outsideGuard(BlockPos o, BlockPos bed, int guard) {
        return o.getX() + RX0 > bed.getX() + guard || o.getX() + RX1 < bed.getX() - guard
                || o.getZ() + RZ0 > bed.getZ() + guard || o.getZ() + RZ1 < bed.getZ() - guard;
    }

    // the blocks the frame's space needs broken at this origin, or -1 for no site: the floor under the frame and its two stands
    // not firm (natural ground where the frame's bottom goes, any block to stand on beside it), lava or water in the region, a
    // built or hard block in the space, or more than SITE_DIG to break
    public static int dig(Grid g, BlockPos o) {
        return dig(g, o, SITE_DIG);
    }

    static int dig(Grid g, BlockPos o, int most) {
        int x = o.getX(), y = o.getY(), z = o.getZ();
        for (int dx = SX0; dx <= SX1; dx++) {
            for (int dz = SZ0; dz <= SZ1; dz++) {
                Cell c = g.at(x + dx, y - 1, z + dz);
                boolean plane = dx == 0;
                if (c == Cell.FIRM || !plane && (c == Cell.BUILT || c == Cell.HARD)) continue;
                return -1;
            }
        }
        int n = 0;
        for (int dx = SX0; dx <= SX1; dx++) {
            for (int dz = SZ0; dz <= SZ1; dz++) {
                for (int dy = SY0; dy <= SY1; dy++) {
                    Cell c = g.at(x + dx, y + dy, z + dz);
                    if (c == Cell.OPEN) continue;
                    if (c != Cell.LOOSE && c != Cell.FIRM) return -1;
                    if (++n > most) return -1;
                }
            }
        }
        for (int dx = RX0; dx <= RX1; dx++) {
            for (int dz = RZ0; dz <= RZ1; dz++) {
                for (int dy = RY0; dy <= RY1; dy++) {
                    if (g.at(x + dx, y + dy, z + dz) == Cell.WET) return -1;
                }
            }
        }
        return n;
    }

    // the site for the frame near the bed: outside the guard's box, at least SITE_AWAY across from every site in avoid, the
    // fewest blocks to break, then the nearest to the bed (across, and a block up or down counts double); within SITE_NEAR,
    // else SITE_FAR; null for none
    public static BlockPos site(Grid g, BlockPos bed, int guard, List<BlockPos> avoid) {
        return site(g, bed, guard, avoid, siteWideOn());
    }

    // (base_portal_site_wide) wide: the third pass when the first two find none
    static BlockPos site(Grid g, BlockPos bed, int guard, List<BlockPos> avoid, boolean wide) {
        BlockPos s = site(g, bed, guard, avoid, SITE_NEAR, SITE_DY, SITE_DIG);
        if (s == null) s = site(g, bed, guard, avoid, SITE_FAR, SITE_DY, SITE_DIG);
        if (s == null && wide) s = site(g, bed, guard, avoid, SITE_FAR, SITE_DY_WIDE, SITE_DIG_WIDE);
        return s;
    }

    static BlockPos site(Grid g, BlockPos bed, int guard, List<BlockPos> avoid, int near, int dyMost, int digMost) {
        BlockPos best = null;
        long bestScore = Long.MAX_VALUE;
        for (int dx = -near; dx <= near; dx++) {
            for (int dz = -near; dz <= near; dz++) {
                if (dx * dx + dz * dz > near * near) continue;
                for (int dy = -dyMost; dy <= dyMost; dy++) {
                    BlockPos o = bed.offset(dx, dy, dz);
                    if (!outsideGuard(o, bed, guard) || tooNear(o, avoid)) continue;
                    // a quick look first: the floor under the origin firm, the origin's own cell clear of blocks
                    if (g.at(o.getX(), o.getY() - 1, o.getZ()) != Cell.FIRM) continue;
                    Cell at = g.at(o.getX(), o.getY(), o.getZ());
                    if (at != Cell.OPEN && at != Cell.LOOSE) continue;
                    int d = dig(g, o, digMost);
                    if (d < 0) continue;
                    long score = (long) d * 1_000_000L + (long) dx * dx + (long) dz * dz + 4L * dy * dy;
                    if (score < bestScore) {
                        bestScore = score;
                        best = o;
                    }
                }
            }
        }
        return best;
    }

    static boolean tooNear(BlockPos o, List<BlockPos> avoid) {
        for (BlockPos a : avoid) {
            if (Math.hypot(o.getX() - a.getX(), o.getZ() - a.getZ()) < SITE_AWAY) return true;
        }
        return false;
    }

    // ---------- the game's side ----------

    // a cell of the loaded world as the site's choice reads it (the game's thread)
    public static Grid grid(AltoClef mod) {
        Level level = mod.getWorld();
        List<ItemStack> bag = WorldHelper.bagOf(mod);
        BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
        return (x, y, z) -> cell(level, cell.set(x, y, z), bag);
    }

    static Cell cell(Level level, BlockPos pos, List<ItemStack> bag) {
        BlockState s = level.getBlockState(pos);
        if (!s.getFluidState().isEmpty()) return Cell.WET;
        if (s.isAir() || s.canBeReplaced()) return Cell.OPEN;
        if (s.hasBlockEntity() || s.getDestroySpeed(level, pos) < 0 || s.is(Blocks.OBSIDIAN) || s.is(Blocks.CRYING_OBSIDIAN)
                || BreakRules.tooSlow(bag, s)) return Cell.HARD;
        if (s.is(BlockTags.LEAVES) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS)) return Cell.LOOSE;
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        boolean firm = !s.getCollisionShape(level, pos).isEmpty();
        if (BaseGuard.natural(id)) return firm ? Cell.FIRM : Cell.LOOSE;
        return firm ? Cell.BUILT : Cell.HARD;
    }

    // a portal that stands within STANDS_NEAR blocks of the bed, the cell to walk into nearest the bed: the loaded chunks round
    // the feet looked through at once (the buddy stands at the base), and what the block tracker knows besides. empty: none
    public static Optional<BlockPos> standingNear(AltoClef mod, BlockPos bed) {
        if (mod.getWorld() == null || mod.getPlayer() == null || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) return Optional.empty();
        List<BlockPos> cells = new ArrayList<>(FasterWorldScanner.INSTANCE.scanNearest(mod.getClientBaritone().getPlayerContext(),
                new BlockOptionalMetaLookup(Blocks.NETHER_PORTAL), 64, BasePortal.SCAN_CHUNK_RADIUS, null));
        if (mod.getBlockTracker().isTracking(Blocks.NETHER_PORTAL)) cells.addAll(mod.getBlockTracker().getKnownLocations(Blocks.NETHER_PORTAL));
        return EnterNetherPortalTask.usableAmong(mod, cells, Vec3.atCenterOf(bed))
                .filter(p -> p.closerToCenterThan(Vec3.atCenterOf(bed), STANDS_NEAR));
    }

    // the base's portal of the order under way: built or cast at home, or the one that stood there; null for none. set and
    // read on the game's thread
    private static volatile BlockPos _portal;

    public static BlockPos portal() {
        return _portal;
    }

    public static void remember(BlockPos portal) {
        _portal = portal == null ? null : portal.immutable();
    }

    public static void forget() {
        _portal = null;
    }

    // the base's portal still stands: in the overworld with its chunk loaded, a portal block is there (else it is forgotten);
    // out of sight, or from the nether, as last seen
    public static boolean standing(AltoClef mod) {
        BlockPos p = _portal;
        if (p == null) return false;
        if (mod == null || mod.getWorld() == null || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD || !mod.getWorld().isLoaded(p)) return true;
        if (mod.getWorld().getBlockState(p).is(Blocks.NETHER_PORTAL)) return true;
        adris.altoclef.Debug.logInternal("base portal: the base's portal at " + p.toShortString() + " is gone (base_portal_cast)");
        forget();
        return false;
    }

    // the way into the nether from the overworld walks back to the base's portal while it stands, within 2000 blocks (as
    // DefaultGoToDimensionTask.closePortal): out of the tracker's sight it is not known there any more, and a frame begun where
    // the buddy stands wants obsidian the bag no longer holds
    public static Optional<BlockPos> wayIn(AltoClef mod) {
        BlockPos p = _portal;
        if (!on() || p == null || mod.getPlayer() == null || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) return Optional.empty();
        if (!standing(mod) || !p.closerToCenterThan(mod.getPlayer().position(), 2000)) return Optional.empty();
        return Optional.of(p);
    }
}
