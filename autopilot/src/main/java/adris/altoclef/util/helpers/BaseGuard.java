package adris.altoclef.util.helpers;

import baritone.altoclef.AltoClefSettings;
import baritone.api.utils.Dimension;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

// (Tuning base_no_break, a fix of 29 Nov 2026, on) nothing of a player's base is broken or built during an order from it: no
// block in the base's box (the same radius round the bed the stocking pass and the store take their containers from) is
// broken or placed by the pather, a task or a chain, in the overworld, from the order's start to its end; only the ore of the
// ordered item itself may be mined there. the walk to a chest dug through a bedroom's floor (ten dirt, four oak slabs in the
// bag) and opened the way to the fire of a lava farm behind the wall. the box rides in the settings' snapshot as the order's
// own rule (AltoClefSettings.guardOrder), so no behaviour state of a task takes it away; the buddy sets it at the order's start
// and clears it at its end
public final class BaseGuard {
    private BaseGuard() {
    }

    public static boolean on() {
        return Tuning.get("base_no_break", 0) > 0;
    }

    // (Tuning base_own_cells, a fix of 29 Nov 2026, on) a cell of the box in which the buddy broke or put a block during the
    // order is the buddy's own, not the base's: the guard keeps neither a break nor a place from it. the night's
    // shelter by the base (a cell dug into the grass, its open sides shut with cobblestone, by the buddy's own clicks, which
    // the guard does not see) left the walk out with every cell round it guarded, the pillar up too (a place in the box): 45
    // minutes shut in seven blocks from the bed, and a second run walled in on the base's floor the same way. so a way out
    // always stays: back through what the buddy dug out or built. the base's chests, walls and house stay guarded
    public static boolean ownOn() {
        return Tuning.get("base_own_cells", 0) > 0;
    }

    // (Tuning base_guard_give_way, a fix of 29 Nov 2026, on) the guard never leaves the buddy without a way out: shut in inside
    // the box (GiveWay.STUCK_TICKS within two blocks of one spot, with GiveWay.FAILS searches in that time that searched every
    // cell they could reach: no way to anywhere, not one goal out of reach in an open base), or hit by
    // lava or fire there, it first lets blocks go into lava, fire and air in the box (a pillar, a bridge, lava covered); still
    // shut in GiveWay.BREAK_TICKS later, the natural blocks of the box may be broken too (stone, dirt, deepslate, netherrack, the
    // ores: natural), never a container, a bed, a station, a door, glass or a building block. it holds again once the buddy has
    // stood GiveWay.CLEAR_TICKS more than GiveWay.CLEAR_DIST from the spot, or left the box. the base's own lava farm burnt
    // open and its lava ran over the storage room's floor: the guard kept every place and break in the box, and the buddy
    // stood 18 minutes among the chests, 5372 searches with no way out
    public static boolean giveWayOn() {
        return Tuning.get("base_guard_give_way", 0) > 0;
    }

    // how far the guard gives way now: 0 not at all, 1 places into lava, fire and air, 2 the breaks of natural blocks too
    private static volatile int _give;

    public static int giveWay() {
        return _give;
    }

    // the watch of the order under way, on the game's thread
    private static final GiveWay WATCH = new GiveWay();

    // (stair_off_base) a staircase begins this far past the box's edge
    public static final int OFF = 4;

    // the base's box: every cell no more than r blocks from the bed on each axis
    public record Box(int x, int y, int z, int r) {
        public boolean contains(int px, int py, int pz) {
            return Math.abs(px - x) <= r && Math.abs(py - y) <= r && Math.abs(pz - z) <= r;
        }

        // (stair_off_base) where to walk before a staircase down is cut: null where the first step would break nothing of the box
        // (the feet more than one block outside it), else x and z OFF blocks past its edge, on the side the feet are nearest to. pure
        public int[] wayOff(int px, int py, int pz) {
            if (!new Box(x, y, z, r + 1).contains(px, py, pz)) return null;
            int dx = px - x, dz = pz - z, far = r + OFF;
            return Math.abs(dx) >= Math.abs(dz) ? new int[]{x + (dx < 0 ? -far : far), pz} : new int[]{px, z + (dz < 0 ? -far : far)};
        }

        // (stair_off_base) for the way (dx, dz) and the three a quarter turn on from it each: whether one step that way, at height py,
        // stands where wayOff walks off again. pure
        public boolean[] waysIn(int px, int py, int pz, int dx, int dz) {
            boolean[] in = new boolean[4];
            for (int turn = 0; turn < 4; turn++) {
                in[turn] = wayOff(px + dx, py, pz + dz) != null;
                int t = dx;
                dx = -dz;
                dz = t;
            }
            return in;
        }

        // (base_grounds) the base's grounds: GROUNDS round the bed on x and z, at every height, outside the box
        public boolean inGrounds(int px, int py, int pz) {
            return Math.abs(px - x) <= GROUNDS && Math.abs(pz - z) <= GROUNDS && !contains(px, py, pz);
        }
    }

    // (Tuning base_grounds, 15 Dec 2026, the critic's "change, then build"; on since 16 Dec, a fault fix: realfort-grond-proef 8
    // of 8 home with nothing of the base broken by an order, the apples from wild trees past 64, the wool from sheep) the base's grounds round
    // the box, during an order: a column of GROUNDS round the bed at every height (a box's height edge left a shaft under a base
    // free, steering 239.1), where nothing but ground is broken: natural() blocks, small plants, a tree's own leaves (not a
    // player's: PERSISTENT) on a way, and the ore of the order; never logs, planks, wool, glass, crops, fences or any other block
    // a player puts. places stay free there (a pillar, a bridge). leaves and wool are never a mining target of the order in the
    // grounds, and wool blocks nowhere (refusesTarget: sheep only). in a copy of a real base 144 wide the 16 of the box left
    // the order to mine 8 wool from the player's build 53 from the bed, 487 leaves of the trees round it for 2 apples, and 32
    // logs from the trees inside the base (realfort-tcbasis5-proef r1, r3, r6). 64 covers those; a server's view distance is 160
    public static final int GROUNDS = 64;

    public static boolean groundsOn() {
        return Tuning.get("base_grounds", 0) > 0;
    }

    // (base_grounds) the switch as it stood at the order's start: the pather asks for every cell, and Tuning.get is synchronized
    private static volatile boolean _grounds;

    // (Tuning base_hung_keep, a fix of 16 Dec 2026, on) the cells of the base's item frames and paintings, and the blocks they
    // hang on, are kept whatever the guard gives way: a block put into a frame's cell, or its wall broken, pops the frame and its
    // item off. a crafting table put down in the storage room under the give-way's places knocked two of the base's frames off
    // the chests' wall, and the buddy carried them off (realfort-grond-proef r7). the cells, packed, of every hanging entity in
    // the box and the grounds, read once a second on the game's thread (watch) for the pather's thread
    private static volatile Set<Long> _hung = Set.of();
    private static long _hungAt = Long.MIN_VALUE;

    public static boolean hungOn() {
        return Tuning.get("base_hung_keep", 0) > 0;
    }

    // the cells a hanging entity takes (its box) and the cells of the blocks it hangs on (its box moved half a block back)
    static void hungCells(net.minecraft.world.phys.AABB entity, net.minecraft.core.Direction facing, Set<Long> into) {
        cells(entity.deflate(1.0E-4), into);
        if (facing != null) cells(entity.move(facing.step().mul(-0.5F)).deflate(1.0E-4), into);
    }

    private static void cells(net.minecraft.world.phys.AABB box, Set<Long> into) {
        int x0 = (int) Math.floor(box.minX), x1 = (int) Math.floor(box.maxX);
        int y0 = (int) Math.floor(box.minY), y1 = (int) Math.floor(box.maxY);
        int z0 = (int) Math.floor(box.minZ), z1 = (int) Math.floor(box.maxZ);
        if ((long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > 64) return;
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++) into.add(pack(x, y, z));
    }

    static boolean hungCell(BlockPos pos) {
        return _hung.contains(pack(pos.getX(), pos.getY(), pos.getZ()));
    }

    // once a second, with an order under way: the base's hanging entities, in the box and (base_grounds) the grounds
    private static void scanHung(adris.altoclef.AltoClef mod, Box box) {
        long now = mod.getWorld().getGameTime();
        if (now - _hungAt < 20 && now >= _hungAt) return;
        _hungAt = now;
        if (!hungOn() || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) {
            _hung = Set.of();
            return;
        }
        Set<Long> found = new java.util.HashSet<>();
        for (net.minecraft.world.entity.Entity e : mod.getWorld().entitiesForRendering()) {
            if (!(e instanceof net.minecraft.world.entity.decoration.HangingEntity h)) continue;
            BlockPos at = h.getPos();
            if (!box.contains(at.getX(), at.getY(), at.getZ()) && !(_grounds && box.inGrounds(at.getX(), at.getY(), at.getZ()))) continue;
            hungCells(h.getBoundingBox(), h.getDirection(), found);
        }
        _hung = java.util.Collections.unmodifiableSet(found);
    }

    // the box of the order under way, null for none
    private static volatile Box _box;

    public static Box box() {
        return _box;
    }

    // the order from the base at bed starts (or is taken up again): its box, and the ore of its item that may still be mined
    // there. a null bed, or the switch off, clears it
    public static void set(BlockPos bed, int r, String item) {
        if (bed == null || !on()) {
            clear();
            return;
        }
        Box box = new Box(bed.getX(), bed.getY(), bed.getZ(), r);
        String ore = oreOf(item);
        // the order taken up again round the same bed keeps the buddy's own cells; another box starts with none
        if (!box.equals(_box)) {
            _own.clear();
            _placed.clear();
            WATCH.startOver();
            _give = 0;
        }
        _box = box;
        _grounds = groundsOn();
        AltoClefSettings.getInstance().guardOrder(pos -> guards(box, pos, ore, true), pos -> guards(box, pos, ore, false));
    }

    // (RunMemory) the own cells the box holds on to; the box and the guard's hooks stay as the order's command set them
    static long cellsKept() {
        return _own.size() + _placed.size();
    }

    static void forgetCells() {
        _own.clear();
        _placed.clear();
    }

    public static void clear() {
        _box = null;
        _grounds = false;
        _hung = Set.of();
        _hungAt = Long.MIN_VALUE;
        _own.clear();
        _placed.clear();
        WATCH.startOver();
        _give = 0;
        AltoClefSettings.getInstance().guardOrder(null, null);
    }

    // (base_guard_give_way) once a tick, whoever has the wheel: whether the buddy is shut in in the box or hit by lava or fire
    // there, and how far the guard gives way for it
    public static void watch(adris.altoclef.AltoClef mod) {
        Box box = _box;
        if (box != null && mod.getWorld() != null) scanHung(mod, box);
        if (box != null && mod.getWorld() != null && mod.getPlayer() != null) HomeShore.look(mod.getWorld(), mod.getPlayer().blockPosition(), box);
        if (box == null || !giveWayOn() || mod.getPlayer() == null || mod.getWorld() == null) {
            if (_give != 0) {
                _give = 0;
                WATCH.startOver();
            }
            return;
        }
        net.minecraft.client.player.LocalPlayer p = mod.getPlayer();
        int x = p.getBlockX(), y = p.getBlockY(), z = p.getBlockZ();
        boolean in = WorldHelper.getCurrentDimension() == Dimension.OVERWORLD && box.contains(x, y, z);
        net.minecraft.world.damagesource.DamageSource source = p.hurtTime > 0 ? p.getLastDamageSource() : null;
        String type = source == null ? null : source.typeHolder().unwrapKey().map(k -> k.identifier().getPath()).orElse(null);
        boolean hit = p.isInLava() || FireDanger.fireHit(type);
        // (base_portal_cast) under the base's ground with no block the pather may place: a pit only a break gets out of
        boolean pit = HomePortal.on() && in && pitDepth(box, y) && !mod.getClientBaritone().getInventoryBehavior().hasGenericThrowaway();
        var pathing = mod.getClientBaritone().getPathingBehavior();
        // failures first, then the exhausted ones (PathingBehavior.calcExhausted)
        int failures = pathing.calcFailures();
        boolean under = underOn() && in && pitDepth(box, y);
        String line = WATCH.tick(mod.getWorld().getGameTime(), in, x, y, z, pathing.calcExhausted(), failures, pit, under, hit);
        _give = WATCH.level();
        if (line != null) adris.altoclef.Debug.logInternal("base guard: " + line + " (base_guard_give_way)");
    }

    // (Tuning base_under_give_way, a fix of 8 Dec 2026, on) under the base's ground, blocks in the bag or not, failed searches of
    // any kind count toward the give-way. there the searches run out of time, not out of cells, so the exhausted count never
    // came: 37 minutes under a base's pad that floats over the ground, every way up a block put into the guarded box, 239 searches
    // run out of time, none exhausted, the give-way never fired (cascade, realfort-t1v run 29, with 9 rods)
    static boolean underOn() {
        return Tuning.get("base_under_give_way", 0) > 0;
    }

    // (base_portal_cast) the feet PIT_DEPTH or more under the bed: under the base's ground
    static boolean pitDepth(Box box, int y) {
        return y <= box.y() - GiveWay.PIT_DEPTH;
    }

    /**
     * (base_guard_give_way) The watch of one order, pure: the caller hands in the clock, whether the feet are in the box, where
     * they are, baritone's count of empty searches that searched every cell they could reach (calcExhausted) and whether lava
     * or fire hurt the buddy this tick. {@link #tick} gives one plain line whenever the level changes, null otherwise.
     */
    public static final class GiveWay {
        // shut in: this long within STUCK_DIST of one spot, with FAILS exhausted searches in the last STUCK_TICKS
        public static final int STUCK_TICKS = 200;
        public static final int STUCK_DIST = 2;
        public static final int FAILS = 3;
        // still shut in this long after the places were let go: the breaks too
        public static final int BREAK_TICKS = 600;
        // the guard holds again after the feet stood this long more than CLEAR_DIST from the spot it gave way at
        public static final int CLEAR_TICKS = 200;
        public static final int CLEAR_DIST = 3;
        // (base_portal_cast) in a pit (the feet PIT_DEPTH or more under the bed, no block to place): this long within STUCK_DIST
        // of one spot with FAILS failed searches of any kind in that time, and the breaks are let go at once. the searches
        // there run out of time rather than out of cells (the cave under a base goes on), so the exhausted count never came,
        // and the places alone are nothing without a block: five minutes five blocks under the base's chest, each way up
        // through its guarded grass (smoke of 29 Nov 2026, t7)
        public static final int PIT_TICKS = 600;
        public static final int PIT_DEPTH = 2;

        private int _level;
        private long _last = Long.MIN_VALUE;
        // the spot the feet keep to and since when
        private int _ax, _ay, _az;
        private long _anchorAt = Long.MIN_VALUE;
        // the game ticks of the last FAILS exhausted searches, a ring
        private final long[] _fails = new long[FAILS];
        private int _failCount;
        private int _lastExhausted = Integer.MIN_VALUE;
        // the game ticks of the last FAILS failed searches of any kind (the pit's), a ring
        private final long[] _anyFails = new long[FAILS];
        private int _anyFailCount;
        private int _lastFailures = Integer.MIN_VALUE;
        // where and when the guard gave way, and since when the feet are away from there
        private int _gx, _gy, _gz;
        private long _gaveAt, _awaySince = Long.MIN_VALUE;

        public int level() {
            return _level;
        }

        public void startOver() {
            _level = 0;
            _anchorAt = Long.MIN_VALUE;
            _failCount = 0;
            _anyFailCount = 0;
            _awaySince = Long.MIN_VALUE;
        }

        public String tick(long now, boolean inBox, int x, int y, int z, int exhausted, boolean hit) {
            return tick(now, inBox, x, y, z, exhausted, 0, false, hit);
        }

        // as above, with baritone's count of failed searches of any kind (calcFailures) and whether the feet are in a pit
        // (under the base's ground with no block to place)
        public String tick(long now, boolean inBox, int x, int y, int z, int exhausted, int failures, boolean pit, boolean hit) {
            return tick(now, inBox, x, y, z, exhausted, failures, pit, false, hit);
        }

        // as above, with whether the feet are under the base's ground (base_under_give_way): there a failed search of any kind
        // counts toward shut in, as an exhausted one does elsewhere
        public String tick(long now, boolean inBox, int x, int y, int z, int exhausted, int failures, boolean pit, boolean under,
                boolean hit) {
            if (_last != Long.MIN_VALUE && now < _last) startOver();
            _last = now;
            if (_lastExhausted != Integer.MIN_VALUE && exhausted > _lastExhausted) {
                for (int i = 0; i < Math.min(FAILS, exhausted - _lastExhausted); i++) {
                    _fails[_failCount % FAILS] = now;
                    _failCount++;
                }
            }
            _lastExhausted = exhausted;
            if (_lastFailures != Integer.MIN_VALUE && failures > _lastFailures) {
                for (int i = 0; i < Math.min(FAILS, failures - _lastFailures); i++) {
                    _anyFails[_anyFailCount % FAILS] = now;
                    _anyFailCount++;
                }
            }
            _lastFailures = failures;
            if (!inBox) {
                int was = _level;
                startOver();
                return was > 0 ? "holds again, the buddy is out of the base's box" : null;
            }
            if (_anchorAt == Long.MIN_VALUE || far(x, y, z, _ax, _ay, _az, STUCK_DIST)) {
                _ax = x;
                _ay = y;
                _az = z;
                _anchorAt = now;
            }
            boolean stuck = now - _anchorAt >= STUCK_TICKS && (failsSince(now - STUCK_TICKS) >= FAILS
                    || under && since(_anyFails, _anyFailCount, now - STUCK_TICKS) >= FAILS);
            // (base_portal_cast) in a pit the breaks at once, from either level
            if (_level < 2 && pit && now - _anchorAt >= PIT_TICKS && since(_anyFails, _anyFailCount, now - PIT_TICKS) >= FAILS) {
                giveWay(2, now, x, y, z);
                return "gives way to breaking natural blocks in the base's box (and blocks into lava, fire and air): the buddy is under the base's ground at "
                        + x + " " + y + " " + z + " with no block to place and no way out for " + (now - _anchorAt) / 20 + " s";
            }
            if (_level == 0) {
                if (!hit && !stuck) return null;
                giveWay(1, now, x, y, z);
                return "gives way to blocks put into lava, fire and air in the base's box: " + (hit
                        ? "lava or fire hurt the buddy at " + x + " " + y + " " + z
                        : "no way from " + x + " " + y + " " + z + (under ? " under the base's ground" : "") + " for "
                                + (now - _anchorAt) / 20 + " s");
            }
            if (far(x, y, z, _gx, _gy, _gz, CLEAR_DIST) && !hit) {
                if (_awaySince == Long.MIN_VALUE) _awaySince = now;
                if (now - _awaySince >= CLEAR_TICKS) {
                    startOver();
                    return "holds again, the buddy is " + CLEAR_DIST + " blocks or more from " + _gx + " " + _gy + " " + _gz
                            + " for " + CLEAR_TICKS / 20 + " s";
                }
            } else {
                _awaySince = Long.MIN_VALUE;
            }
            if (_level == 1 && stuck && now - _gaveAt >= BREAK_TICKS) {
                giveWay(2, now, x, y, z);
                return "gives way to breaking natural blocks in the base's box too (stone, dirt, deepslate, netherrack, ores): "
                        + "still no way from " + x + " " + y + " " + z + " " + BREAK_TICKS / 20 + " s after the places";
            }
            return null;
        }

        private void giveWay(int level, long now, int x, int y, int z) {
            _level = level;
            _gx = x;
            _gy = y;
            _gz = z;
            _gaveAt = now;
            _awaySince = Long.MIN_VALUE;
        }

        private int failsSince(long from) {
            return since(_fails, _failCount, from);
        }

        private static int since(long[] ring, int count, long from) {
            int n = 0;
            for (int i = 0; i < Math.min(FAILS, count); i++) {
                if (ring[i] >= from) n++;
            }
            return n;
        }

        private static boolean far(int x, int y, int z, int ax, int ay, int az, int d) {
            return Math.abs(x - ax) > d || Math.abs(y - ay) > d || Math.abs(z - az) > d;
        }
    }

    // (base_guard_give_way) a block may go into this cell while the guard gives way: air, lava (still or flowing) or fire
    static boolean placeGives(String block) {
        if (block == null) return false;
        return switch (BasePack.plain(block)) {
            case "air", "cave_air", "void_air", "lava", "fire", "soul_fire" -> true;
            default -> false;
        };
    }

    // (base_guard_give_way) a block of the ground, not of a building, that may be broken at level 2: stone and its kinds,
    // the soils, sand and gravel, netherrack and the nether's ground, the ores. not cobblestone, planks, bricks, glass, wool
    static boolean natural(String block) {
        if (block == null) return false;
        String b = BasePack.plain(block);
        if (b.endsWith("_ore")) return true;
        return switch (b) {
            case "stone", "granite", "diorite", "andesite", "tuff", "calcite", "deepslate", "dirt", "coarse_dirt", "rooted_dirt",
                 "grass_block", "podzol", "mycelium", "mud", "clay", "gravel", "sand", "red_sand", "dripstone_block", "netherrack",
                 "soul_sand", "soul_soil", "basalt", "blackstone", "end_stone", "magma_block", "moss_block", "snow_block" -> true;
            default -> false;
        };
    }

    // (base_own_cells) the buddy's own cells of the box during the order, packed (pack); read on the pather's thread
    private static final Set<Long> _own = ConcurrentHashMap.newKeySet();

    static long pack(int x, int y, int z) {
        return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | ((long) y & 0xFFFL);
    }

    // the cell is the buddy's own when it lies in the box; true when it was taken in
    static boolean own(Box box, int x, int y, int z) {
        if (box == null || !box.contains(x, y, z) && !(_grounds && box.inGrounds(x, y, z))) return false;
        _own.add(pack(x, y, z));
        return true;
    }

    static boolean ownCell(int x, int y, int z) {
        return ownOn() && _own.contains(pack(x, y, z));
    }

    // the buddy broke the block at pos, or put one there (overworld: the guard holds there alone); the game's thread
    public static void own(BlockPos pos, boolean overworld) {
        if (pos == null || !overworld || !ownOn()) return;
        own(_box, pos.getX(), pos.getY(), pos.getZ());
    }

    // (base_own_cells) the click under way (MultiPlayerGameMode.useItemOn, the game's thread): the clicked cell and the one on
    // the clicked face, and whether each was open to a block (air, or what a block replaces: grass, snow, a fluid) before it
    private static BlockPos _useAt, _useNext;
    private static boolean _useAtOpen, _useNextOpen;
    // (order_end_places) whether each was air before the click: a block put into water or lava is never taken back
    private static boolean _useAtAir, _useNextAir;

    // (Tuning order_end_places, a fault fix of 16 Dec 2026, on) the blocks the buddy put into air in the box during this order,
    // and which block: the walk home takes back those still standing as they were put (OwnPlacesBack). the pather's
    // throwaways stayed in the base: cobblestone stepping off the roof after the flight home, at the front wall on the walk
    // home, in the storage room while the guard gave way (realfort-grond2-proef r1 and r7, realfort-kist2-proef r7)
    private static final java.util.Map<BlockPos, String> _placed = new ConcurrentHashMap<>();

    public static boolean placesBackOn() {
        return Tuning.get("order_end_places", 0) > 0;
    }

    // the buddy's own blocks of this order in the box that still stand as they were put (the client's world)
    public static java.util.List<BlockPos> placedLeft(Level level) {
        if (level == null || _placed.isEmpty()) return java.util.List.of();
        java.util.List<BlockPos> left = new java.util.ArrayList<>();
        for (var e : _placed.entrySet()) {
            if (stillPlaced(e.getValue(), BuiltInRegistries.BLOCK.getKey(level.getBlockState(e.getKey()).getBlock()).getPath())) {
                left.add(e.getKey());
            }
        }
        return left;
    }

    // the cell holds the block the buddy put there. pure
    static boolean stillPlaced(String put, String now) {
        return put != null && put.equals(now) && !"air".equals(now);
    }

    // a cell taken back or given up on: no more of the walk home's
    public static void placedDone(BlockPos pos) {
        if (pos != null) _placed.remove(pos);
    }

    public static void useBegins(Level level, BlockHitResult hit) {
        _useAt = null;
        if (_box == null || !ownOn() || level == null || hit == null || hit.getType() != HitResult.Type.BLOCK
                || !Level.OVERWORLD.equals(level.dimension())) return;
        BlockPos at = hit.getBlockPos().immutable();
        BlockPos next = at.relative(hit.getDirection());
        _useAtOpen = open(level.getBlockState(at));
        _useNextOpen = open(level.getBlockState(next));
        _useAtAir = level.getBlockState(at).isAir();
        _useNextAir = level.getBlockState(next).isAir();
        _useNext = next;
        _useAt = at;
    }

    // the click is over: a cell that was open and holds a block now got it from this click, the buddy's own
    public static void useEnded(Level level) {
        BlockPos at = _useAt;
        _useAt = null;
        if (at == null || level == null) return;
        if (placedIn(_useAtOpen, open(level.getBlockState(at)))) {
            own(at, true);
            notePlaced(level, at, _useAtAir);
        }
        if (placedIn(_useNextOpen, open(level.getBlockState(_useNext)))) {
            own(_useNext, true);
            notePlaced(level, _useNext, _useNextAir);
        }
    }

    // (order_end_places) a block put into air in the box: kept with its kind for the walk home
    private static void notePlaced(Level level, BlockPos pos, boolean wasAir) {
        Box box = _box;
        if (!wasAir || box == null || !placesBackOn() || !box.contains(pos.getX(), pos.getY(), pos.getZ())) return;
        _placed.put(pos.immutable(), BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).getPath());
    }

    static boolean open(BlockState state) {
        return state.isAir() || state.canBeReplaced();
    }

    // a block was put into a cell: open before the click, not after it (a door that swings or a bucket's water is no block)
    static boolean placedIn(boolean openBefore, boolean openAfter) {
        return openBefore && !openAfter;
    }

    // for the pather's thread as much as the game's: the box first (no world read outside it), then the dimension, then for a
    // break the block's kind
    private static boolean guards(Box box, BlockPos pos, String ore, boolean breaking) {
        // (base_hung_keep) a frame's cell or its wall, in the box or the grounds, whatever the guard gives way; even a cell the
        // buddy dug or built (a frame hung there since is the base's)
        if (hungCell(pos) && WorldHelper.getCurrentDimension() == Dimension.OVERWORLD) return true;
        if (!box.contains(pos.getX(), pos.getY(), pos.getZ())) {
            // (base_grounds) round the box: a break of what is not ground
            if (!breaking || !_grounds || !box.inGrounds(pos.getX(), pos.getY(), pos.getZ())
                    || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) return false;
            if (ownCell(pos.getX(), pos.getY(), pos.getZ())) return false;
            ClientLevel level = Minecraft.getInstance().level;
            if (level == null) return false;
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) return false;
            String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
            return !groundsBreak(ore, id, wildLeaves(state)) && !(layer(id) && layersOn() && buried(level, pos));
        }
        if (WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) return false;
        // (base_own_cells) a cell the buddy dug out or built in during this order is no part of the base
        if (ownCell(pos.getX(), pos.getY(), pos.getZ())) return false;
        int give = _give;
        if (give == 0 && (!breaking || ore == null)) return true;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return true;
        String id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).getPath();
        return !gives(give, breaking, ore, id);
    }

    // (base_grounds) the block (by its id) may be broken in the grounds: the order's ore, ground, a small plant, a tree's leaves
    static boolean groundsBreak(String ore, String block, boolean wildLeaves) {
        if (block == null) return false;
        return mineable(ore, block) || natural(block) || smallPlant(block) || wildLeaves;
    }

    // (Tuning grounds_buried_layers, a fault fix of 19 Dec 2026, on) the ground of a desert, a beach or a river's bank and of the
    // badlands, which a player builds with as well: free to break in the grounds only where it lies buried (buried). in a base
    // on sand every way up from a mine ended under a sandstone ceiling the guard kept whole, and the walk home went round under
    // it for 5 to 20 minutes (E1219-2310.2: five of six such places)
    static boolean layer(String block) {
        if (block == null) return false;
        String b = BasePack.plain(block);
        return switch (b) {
            case "sandstone", "red_sandstone", "terracotta", "white_terracotta", "light_gray_terracotta", "brown_terracotta",
                 "red_terracotta", "orange_terracotta", "yellow_terracotta" -> true;
            // (Tuning grounds_buried_ice, a fix of 25 Dec 2026, on) an iceberg's inside, the one way up without water from under a base
            // in a frozen ocean: the walk home stood below it for 34 minutes with the goods and never came up
            // (realfort-trapbasis2-proef run 2). a player's ice road, one thick, shows a side and is kept
            case "packed_ice", "blue_ice" -> Tuning.get("grounds_buried_ice", 0) > 0;
            default -> false;
        };
    }

    // (home_shore_ground) the block on top of a column in the grounds is not the ground the guard lets a way break: a floor of the base
    // or an iceberg's outer ice, and a way up under it ends one block short. pure
    public static boolean shutsWayUp(Box box, String block, int x, int y, int z) {
        return box != null && box.inGrounds(x, y, z) && !natural(block);
    }

    private static boolean layersOn() {
        return Tuning.get("grounds_buried_layers", 0) > 0;
    }

    // the cell lies in the ground: on all six sides more ground, or a cell the buddy dug itself during this order. a wall, a
    // floor or a roof shows a side to the air, to glass or to planks, and is kept; a natural cave's wall is kept with it
    private static boolean buried(Level level, BlockPos pos) {
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.values()) {
            BlockPos next = pos.relative(side);
            if (!buriedSide(BuiltInRegistries.BLOCK.getKey(level.getBlockState(next).getBlock()).getPath(),
                    ownCell(next.getX(), next.getY(), next.getZ()))) return false;
        }
        return true;
    }

    static boolean buriedSide(String block, boolean own) {
        return own || natural(block) || layer(block);
    }

    // (base_grounds) a plant a player walks through or tramples: grass, ferns, flowers, snow, vines; not crops or saplings
    static boolean smallPlant(String block) {
        if (block == null) return false;
        String b = BasePack.plain(block);
        return switch (b) {
            case "short_grass", "tall_grass", "fern", "large_fern", "dead_bush", "snow", "vine", "glow_lichen", "seagrass",
                 "tall_seagrass", "dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip",
                 "white_tulip", "pink_tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley", "sunflower", "lilac",
                 "rose_bush", "peony", "short_dry_grass", "tall_dry_grass", "bush", "firefly_bush", "leaf_litter", "wildflowers",
                 "pink_petals", "moss_carpet" -> true;
            default -> false;
        };
    }

    // (base_grounds) a tree's own leaves: the game marks the leaves a player puts PERSISTENT (LeavesBlock)
    static boolean wildLeaves(BlockState state) {
        return state.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock
                && state.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)
                && !state.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT);
    }

    /**
     * (base_grounds) the cell is no target for an order's own mining: with an order from a base under way, wool blocks
     * anywhere (on a server nearly always someone's build: sheep are the order's wool), and leaves in the base's grounds or box
     * (a base's trees are not stripped for apples). the pather may still break a tree's leaves on a way (guards).
     */
    public static boolean refusesTarget(Level level, BlockPos pos) {
        Box box = _box;
        if (box == null || !_grounds || level == null || pos == null || !Level.OVERWORLD.equals(level.dimension())) return false;
        BlockState state = level.getBlockState(pos);
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (id.endsWith("_wool")) return true;
        boolean near = box.contains(pos.getX(), pos.getY(), pos.getZ()) || box.inGrounds(pos.getX(), pos.getY(), pos.getZ());
        return near && state.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock;
    }

    // the block (by its id) may be broken (breaking) or a block put into its cell, as the guard stands: the ore of the order
    // always, and as far as the guard gives way (base_guard_give_way) lava, fire and air to put into, natural blocks to break
    static boolean gives(int give, boolean breaking, String ore, String block) {
        if (breaking) return mineable(ore, block) || give >= 2 && natural(block);
        return give >= 1 && placeGives(block);
    }

    // the ore an order of this item mines it from, by its plain name ("iron", "diamond", "quartz", "ancient_debris"); null for an
    // item mined from no ore (then nothing in the box may be mined)
    public static String oreOf(String item) {
        if (item == null) return null;
        String i = BasePack.plain(item);
        if (i.equals("netherite_scrap") || i.equals("ancient_debris")) return "ancient_debris";
        if (i.equals("lapis_lazuli")) return "lapis";
        if (i.startsWith("raw_")) i = i.substring(4);
        if (i.endsWith("_ingot")) i = i.substring(0, i.length() - "_ingot".length());
        else if (i.endsWith("_nugget")) i = i.substring(0, i.length() - "_nugget".length());
        else if (i.endsWith("_ore")) i = stripOre(i);
        return switch (i) {
            case "coal", "iron", "copper", "gold", "redstone", "emerald", "lapis", "diamond", "quartz" -> i;
            default -> null;
        };
    }

    // the block is that ore: stone, deepslate or nether ("iron_ore", "deepslate_iron_ore", "nether_gold_ore", "nether_quartz_ore")
    public static boolean mineable(String ore, String block) {
        if (ore == null || block == null) return false;
        String b = BasePack.plain(block);
        if (ore.equals("ancient_debris")) return b.equals("ancient_debris");
        return b.endsWith("_ore") && stripOre(b).equals(ore);
    }

    private static String stripOre(String block) {
        String b = block.substring(0, block.length() - "_ore".length());
        if (b.startsWith("deepslate_")) b = b.substring("deepslate_".length());
        else if (b.startsWith("nether_")) b = b.substring("nether_".length());
        return b;
    }
}
