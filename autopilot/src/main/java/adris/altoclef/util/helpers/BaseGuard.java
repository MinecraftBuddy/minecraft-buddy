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

    // the base's box: every cell no more than r blocks from the bed on each axis
    public record Box(int x, int y, int z, int r) {
        public boolean contains(int px, int py, int pz) {
            return Math.abs(px - x) <= r && Math.abs(py - y) <= r && Math.abs(pz - z) <= r;
        }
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
        if (!box.equals(_box)) _own.clear();
        _box = box;
        AltoClefSettings.getInstance().guardOrder(pos -> guards(box, pos, ore, true), pos -> guards(box, pos, ore, false));
    }

    public static void clear() {
        _box = null;
        _own.clear();
        AltoClefSettings.getInstance().guardOrder(null, null);
    }

    // (base_own_cells) the buddy's own cells of the box during the order, packed (pack); read on the pather's thread
    private static final Set<Long> _own = ConcurrentHashMap.newKeySet();

    static long pack(int x, int y, int z) {
        return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | ((long) y & 0xFFFL);
    }

    // the cell is the buddy's own when it lies in the box; true when it was taken in
    static boolean own(Box box, int x, int y, int z) {
        if (box == null || !box.contains(x, y, z)) return false;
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

    public static void useBegins(Level level, BlockHitResult hit) {
        _useAt = null;
        if (_box == null || !ownOn() || level == null || hit == null || hit.getType() != HitResult.Type.BLOCK
                || !Level.OVERWORLD.equals(level.dimension())) return;
        BlockPos at = hit.getBlockPos().immutable();
        BlockPos next = at.relative(hit.getDirection());
        _useAtOpen = open(level.getBlockState(at));
        _useNextOpen = open(level.getBlockState(next));
        _useNext = next;
        _useAt = at;
    }

    // the click is over: a cell that was open and holds a block now got it from this click, the buddy's own
    public static void useEnded(Level level) {
        BlockPos at = _useAt;
        _useAt = null;
        if (at == null || level == null) return;
        if (placedIn(_useAtOpen, open(level.getBlockState(at)))) own(at, true);
        if (placedIn(_useNextOpen, open(level.getBlockState(_useNext)))) own(_useNext, true);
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
        if (!box.contains(pos.getX(), pos.getY(), pos.getZ()) || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) return false;
        // (base_own_cells) a cell the buddy dug out or built in during this order is no part of the base
        if (ownCell(pos.getX(), pos.getY(), pos.getZ())) return false;
        if (!breaking || ore == null) return true;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return true;
        String id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).getPath();
        return !mineable(ore, id);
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
