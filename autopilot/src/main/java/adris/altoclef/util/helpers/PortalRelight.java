package adris.altoclef.util.helpers;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.InteractWithBlockTask;
import adris.altoclef.tasks.movement.EnterNetherPortalTask;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import baritone.api.utils.Dimension;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// (Tuning portal_relight, a fix of 9 Dec 2026, on) a nether portal kept as the way out whose portal blocks went out while its
// obsidian frame stands (a ghast's ball breaks the portal blocks, never the obsidian) is lit again with flint and steel
// before a frame is built from the bag. the rod task's exit dropped the base's portal as gone, the way home built a new
// frame at another spot, and its overworld end came out over a river 1170 blocks from the base, where the buddy died. the
// frame check is the game's own (PortalShape.findEmptyPortalShape: an obsidian ring round an inside of 2 to 21 wide and 3 to
// 21 high of air or fire, the corners not needed), read on a grid so it can be tested. 0: a portal gone is forgotten and a
// frame built, as before
public final class PortalRelight {
    public static final String SWITCH = "portal_relight";
    // the game's largest inside, each way (PortalShape's MAX_WIDTH and MAX_HEIGHT)
    static final int MAX = 21;
    // the light is handed out within this many blocks of the frame's cell (the click's own walk does the rest); farther, the
    // caller's walk to it
    static final double NEAR = 6;
    // the light's ticks at one frame with no portal: then given up, the frame counts as broken and a frame is built as before
    static final int LIGHT_TICKS = 600;
    // the farthest a frame is walked back to by the way between dimensions (as DefaultGoToDimensionTask.closePortal)
    static final double FAR = 2000;

    private PortalRelight() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 1) > 0;
    }

    // what sets the fire (made when asked: the item registry is not there for the unit tests)
    private static Item[] lighters() {
        return new Item[]{Items.FLINT_AND_STEEL, Items.FIRE_CHARGE};
    }

    // ---------- the frame ----------

    // what a cell holds, as the portal's shape reads it; UNSEEN is a cell in a chunk not loaded
    public enum Cell {
        FRAME, AIR, FIRE, OTHER, UNSEEN
    }

    public interface Grid {
        Cell at(int x, int y, int z);
    }

    public enum State {
        // the ring stands round an inside of air or fire: fire set in it makes the portal
        STANDS,
        // a ring cell gone or a block in the inside: no portal comes of a light
        BROKEN,
        // not all of it loaded: not judged yet
        UNSEEN
    }

    // what the look at a frame found: the inside's bottom cell to set fire to (over the frame's obsidian, the kept cell's
    // column first; null with no air in the bottom row), the inside's width and height, and the axis its width runs along
    public record Look(State state, BlockPos light, int width, int height, boolean alongX) {
    }

    private static final Look BROKEN = new Look(State.BROKEN, null, 0, 0, false);
    private static final Look NOT_SEEN = new Look(State.UNSEEN, null, 0, 0, false);

    public static Cell cell(boolean obsidian, boolean air, boolean fire) {
        return obsidian ? Cell.FRAME : air ? Cell.AIR : fire ? Cell.FIRE : Cell.OTHER;
    }

    // the frame round a cell of a portal's inside, the x axis first as the game's fire tries it; a portal block counts as a block
    // (the caller asks only where the portal is out)
    public static Look look(Grid g, BlockPos cell) {
        boolean[] unseen = {false};
        Grid seen = (x, y, z) -> {
            Cell c = g.at(x, y, z);
            if (c != Cell.UNSEEN) return c;
            unseen[0] = true;
            return Cell.OTHER;
        };
        Look l = look(seen, cell, true);
        if (l == null) l = look(seen, cell, false);
        if (l != null) return l;
        return unseen[0] ? NOT_SEEN : BROKEN;
    }

    // one axis as PortalShape.findAnyShape reads it: down to the inside's floor, back along the row to its end, the width from
    // there, the height up both sides, the top across. null when it makes no portal
    private static Look look(Grid g, BlockPos cell, boolean alongX) {
        // (PortalShape: west along x, south along z)
        int dx = alongX ? -1 : 0, dz = alongX ? 0 : 1;
        int x = cell.getX(), y = cell.getY(), z = cell.getZ();
        if (!open(g.at(x, y, z))) return null;
        int floor = y - MAX;
        while (y > floor && open(g.at(x, y - 1, z))) y--;
        int back = edge(g, x, y, z, -dx, -dz) - 1;
        if (back < 0) return null;
        int bx = x - dx * back, bz = z - dz * back;
        int width = edge(g, bx, y, bz, dx, dz);
        if (width < 2 || width > MAX) return null;
        int height = height(g, bx, y, bz, dx, dz, width);
        if (height < 3) return null;
        BlockPos light = g.at(x, y, z) == Cell.AIR ? new BlockPos(x, y, z) : null;
        for (int i = 0; light == null && i < width; i++) {
            if (g.at(bx + dx * i, y, bz + dz * i) == Cell.AIR) light = new BlockPos(bx + dx * i, y, bz + dz * i);
        }
        return new Look(State.STANDS, light, width, height, alongX);
    }

    private static boolean open(Cell c) {
        return c == Cell.AIR || c == Cell.FIRE;
    }

    // the cells from (x, y, z) along (dx, dz) to the frame's side, each open with obsidian under it; 0 when the row ends
    // otherwise (PortalShape.getDistanceUntilEdgeAboveFrame)
    private static int edge(Grid g, int x, int y, int z, int dx, int dz) {
        for (int i = 0; i <= MAX; i++) {
            Cell c = g.at(x + dx * i, y, z + dz * i);
            if (!open(c)) return c == Cell.FRAME ? i : 0;
            if (g.at(x + dx * i, y - 1, z + dz * i) != Cell.FRAME) return 0;
        }
        return 0;
    }

    // the rows up from the bottom row with both sides obsidian and the inside open, and the top of obsidian over them; 0 when
    // under 3 or no top (PortalShape.getDistanceUntilTop and hasTopFrame)
    private static int height(Grid g, int x, int y, int z, int dx, int dz, int width) {
        int h = MAX;
        rows:
        for (int i = 0; i < MAX; i++) {
            if (g.at(x - dx, y + i, z - dz) != Cell.FRAME || g.at(x + dx * width, y + i, z + dz * width) != Cell.FRAME) {
                h = i;
                break;
            }
            for (int j = 0; j < width; j++) {
                if (!open(g.at(x + dx * j, y + i, z + dz * j))) {
                    h = i;
                    break rows;
                }
            }
        }
        if (h < 3) return 0;
        for (int j = 0; j < width; j++) {
            if (g.at(x + dx * j, y + h, z + dz * j) != Cell.FRAME) return 0;
        }
        return h;
    }

    // the world as the look reads it
    public static Grid grid(AltoClef mod) {
        return (x, y, z) -> {
            BlockPos p = new BlockPos(x, y, z);
            if (!mod.getChunkTracker().isChunkLoaded(p)) return Cell.UNSEEN;
            BlockState s = mod.getWorld().getBlockState(p);
            return cell(s.is(Blocks.OBSIDIAN), s.isAir(), s.is(BlockTags.FIRE));
        };
    }

    // ---------- the frames known ----------

    // a portal of this run found with its portal blocks gone: its dimension, the light's ticks at it so far, whether it was
    // given up (broken, or no portal from the light), and whether its line was said
    private static final class Dark {
        final Dimension dim;
        int lightTicks;
        boolean gaveUp;
        boolean said;

        Dark(Dimension dim) {
            this.dim = dim;
        }
    }

    // by the portal's kept cell (the bottom cell of its inside)
    private static final Map<BlockPos, Dark> DARK = new ConcurrentHashMap<>();
    // the cell set fire to last and the frame's kept cell, watched for the portal to stand again (the relit line)
    private record Lit(BlockPos at, BlockPos cell, Dimension dim) {
    }

    private static volatile Lit lighting;

    // the run's memory (RunMemory)
    public static int remembered() {
        return DARK.size() + (lighting == null ? 0 : 1);
    }

    public static void forget() {
        DARK.clear();
        lighting = null;
    }

    // a portal kept (the tracker's portal last used) was found without its portal blocks: kept in mind as a frame to light
    // again, judged when it is asked for. nothing with the switch off
    public static void lost(Dimension dim, BlockPos cell) {
        if (!on() || cell == null || dim == null) return;
        DARK.computeIfAbsent(cell.immutable(), c -> new Dark(dim));
    }

    public static boolean hasLighter(AltoClef mod) {
        return mod.getItemStorage().hasItem(lighters());
    }

    // whether the portal kept at cell, its portal blocks gone, is a frame to light again: the switch on, a lighter in the bag,
    // the frame standing (or not all of it loaded yet), not given up. kept in mind then, with one line; a broken frame is
    // given up with one line
    public static boolean relightable(AltoClef mod, BlockPos cell) {
        if (!on() || cell == null || !hasLighter(mod)) return false;
        boolean loaded = mod.getChunkTracker().isChunkLoaded(cell);
        if (loaded && mod.getWorld().getBlockState(cell).is(Blocks.NETHER_PORTAL)) return false;
        Dark d = DARK.computeIfAbsent(cell.immutable(), c -> new Dark(WorldHelper.getCurrentDimension()));
        if (d.gaveUp) return false;
        if (!loaded) return true;
        Look l = look(grid(mod), cell);
        if (l.state() == State.BROKEN) {
            d.gaveUp = true;
            Debug.logInternal("portal relight: the frame at " + cell.toShortString() + " is broken too, not lit (portal_relight)");
            return false;
        }
        if (!d.said && l.state() == State.STANDS) {
            d.said = true;
            Debug.logInternal(String.format(Locale.ROOT, "portal relight: the portal at %s is out, its frame stands (%dx%d inside), "
                    + "lit again with flint and steel when reached (portal_relight)", cell.toShortString(), l.width(), l.height()));
        }
        return true;
    }

    // the light's result: a portal block in the cell set fire to says the portal stands again; one line, and the frame is no
    // longer one to light
    public static void watch(AltoClef mod) {
        Lit lit = lighting;
        if (lit == null || mod.getWorld() == null || WorldHelper.getCurrentDimension() != lit.dim()
                || !mod.getChunkTracker().isChunkLoaded(lit.at()) || !mod.getWorld().getBlockState(lit.at()).is(Blocks.NETHER_PORTAL)) {
            return;
        }
        lighting = null;
        DARK.remove(lit.cell());
        Debug.logInternal("portal relit at " + lit.at().toShortString() + " (portal_relight)");
    }

    // ---------- the way to a frame and its light ----------

    // a caller's own: the light task and the walk, kept so the same click or walk goes on from tick to tick
    public static final class Way {
        private BlockPos _lightAt;
        private Task _light;
        private BlockPos _walkTo;
        private Task _walk;

        // the light of the frame at cell once within NEAR of it: flint and steel on the obsidian under the inside's bottom cell,
        // as ConstructNetherPortalObsidianTask lights its frame. null when it is no frame to light, out of NEAR, or given up
        // (LIGHT_TICKS of light with no portal: the frame then counts as broken)
        public Task light(AltoClef mod, BlockPos cell) {
            watch(mod);
            if (cell == null || !mod.getChunkTracker().isChunkLoaded(cell) || !relightable(mod, cell)) return null;
            if (mod.getPlayer().position().distanceTo(Vec3.atBottomCenterOf(cell)) > NEAR) return null;
            Dark d = DARK.get(cell);
            if (d == null) return null;
            if (++d.lightTicks > LIGHT_TICKS) {
                d.gaveUp = true;
                Debug.logInternal("portal relight: given up at " + cell.toShortString() + ", no portal after " + LIGHT_TICKS / 20
                        + " s at the frame (portal_relight)");
                return null;
            }
            Look l = look(grid(mod), cell);
            // (fire in the whole bottom row, or a part not loaded: no click yet, the clock runs)
            if (l.state() != State.STANDS || l.light() == null) return null;
            if (_light == null || !l.light().equals(_lightAt)) {
                _lightAt = l.light();
                _light = new InteractWithBlockTask(new ItemTarget(lighters(), 1), Direction.UP, _lightAt.below(), true);
            }
            lighting = new Lit(_lightAt, cell.immutable(), WorldHelper.getCurrentDimension());
            return _light;
        }

        // the way between dimensions, before a frame is built: the nearest frame of this run in this dimension to light again
        // (within FAR, not passed over by the rods' way out), walked to and lit. null with none, and the build goes on
        public Task step(AltoClef mod) {
            watch(mod);
            if (!on() || !hasLighter(mod)) return null;
            Dimension dim = WorldHelper.getCurrentDimension();
            Vec3 me = mod.getPlayer().position();
            BlockPos best = null;
            for (Map.Entry<BlockPos, Dark> e : DARK.entrySet()) {
                BlockPos c = e.getKey();
                if (e.getValue().gaveUp || e.getValue().dim != dim || EnterNetherPortalTask.passedOver(c) || !c.closerToCenterThan(me, FAR)) {
                    continue;
                }
                if (!relightable(mod, c)) continue;
                if (best == null || c.distToCenterSqr(me) < best.distToCenterSqr(me)) best = c;
            }
            if (best == null) return null;
            Task t = light(mod, best);
            if (t != null) return t;
            Dark d = DARK.get(best);
            if (d == null || d.gaveUp) return null;
            if (!best.equals(_walkTo)) {
                _walkTo = best;
                _walk = new GetToBlockTask(best, false);
                Debug.logInternal(String.format(Locale.ROOT, "portal relight: back to the frame at %s, %.0f blocks off, its portal out, "
                        + "none built (portal_relight)", best.toShortString(), Math.sqrt(best.distToCenterSqr(me))));
            }
            return _walk;
        }
    }
}
