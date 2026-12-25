package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.entity.ShearSheepTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.trackers.BlockTracker;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.WorldHelper;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

public class CollectWoolTask extends ResourceTask {

    // wool blocks further than this are left for sheep (the buddy's fork)
    private static final double WOOL_REACH = 64;

    private final int _count;

    private final HashSet<DyeColor> _colors;
    private final Item[] _wools;

    // the deep dark pass asks for a biome per tracked wool, a second apart is plenty (DangerFilter does 2 s)
    private static final int DEEP_DARK_EVERY = 20;
    private int _deepDarkTicks;
    private int _deepDarkKnown = -1;

    public CollectWoolTask(DyeColor[] colors, int count) {
        super(new ItemTarget(getWoolColorItems(colors), count));
        _colors = new HashSet<>(Arrays.asList(colors));
        _count = count;
        _wools = getWoolColorItems(colors);
    }

    public CollectWoolTask(DyeColor color, int count) {
        this(new DyeColor[]{color}, count);
    }

    public CollectWoolTask(int count) {
        this(DyeColor.values(), count);
    }

    private static Item[] getWoolColorItems(DyeColor[] colors) {
        Item[] result = new Item[colors.length];
        for (int i = 0; i < result.length; ++i) {
            result[i] = ItemHelper.getColorfulItems(colors[i]).wool;
        }
        return result;
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        mod.getBlockTracker().trackBlock(ItemHelper.itemsToBlocks(_wools));
        _deepDarkTicks = 0;
        _deepDarkKnown = -1;
    }

    // lives here and not in DangerFilter so plain alto's wool gets it too, and this task is the only one tracking wool
    private static void banDeepDarkWool(AltoClef mod, List<BlockPos> known) {
        ClientLevel level = mod.getWorld();
        // only the colours we track get looked at, but the block check is still "is this wool at all" (a stale entry that
        // got recoloured is still city carpet)
        Set<Block> wool = new HashSet<>(Arrays.asList(ItemHelper.itemsToBlocks(ItemHelper.WOOL)));
        DeepDarkRules.banPass(mod.getBans(), WorldHelper.getCurrentDimension(), known,
                pos -> mod.getChunkTracker().isChunkLoaded(pos),
                pos -> wool.contains(level.getBlockState(pos).getBlock()),
                pos -> level.getBiome(pos).is(Biomes.DEEP_DARK));
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {

        // TODO: If we don't find good color wool blocks
        // and we DONT find good color sheep:
        // USE DYES + REGULAR WOOL TO CRAFT THE WOOL COLOR!!

        // If we find a wool block, break it.
        Block[] woolBlocks = ItemHelper.itemsToBlocks(_wools);
        BlockTracker tracker = mod.getBlockTracker();
        List<BlockPos> known = tracker.getKnownLocations(woolBlocks);
        // also the tick a scan brings new wool in, so the mine task never gets a city block to walk at for a second
        if (_deepDarkTicks-- <= 0 || known.size() != _deepDarkKnown) {
            _deepDarkTicks = DEEP_DARK_EVERY;
            _deepDarkKnown = known.size();
            banDeepDarkWool(mod, known);
        }
        // the plain anyFound counts banned blocks too (getNearest skips them, the cache keeps them), so an ancient city in
        // range would park us in a mine task with nothing to mine instead of going for sheep
        // (the buddy's fork: and only wool within WOOL_REACH. one 430 blocks off at y -22 had the bed's wool go after it and
        // after the sheep and a wander in turn, 186 times in five minutes, and no wool came, the runner, 2 Nov 2026, attempt 60)
        var me = mod.getPlayer().position();
        // (city_wool_hard) and never a city's wool, whether the ban pass has got to it yet or not, its chunk loaded or not; and only a
        // cell whose chunk is loaded: a remembered cell the world cannot show started a mine task with nothing it could take, and
        // that task's wander went underground into the deep dark beside the city and met the warden (realfort-wol-proef2 r1)
        ClientLevel level = mod.getWorld();
        if (tracker.anyFound(p -> !tracker.unreachable(p) && p.closerToCenterThan(me, WOOL_REACH)
                && !DeepDarkRules.cityWoolCell(level, p) && mod.getChunkTracker().isChunkLoaded(p)
                // (Tuning base_grounds) with an order from a base, no wool block is a source (sheep are), and none the guard keeps
                && !adris.altoclef.util.helpers.BaseGuard.refusesTarget(level, p)
                && !mod.getExtraBaritoneSettings().shouldAvoidBreaking(p), woolBlocks)) {
            return new MineAndCollectTask(new ItemTarget(_wools), woolBlocks, MiningRequirement.HAND);
        }

        // (Tuning wool_dye_craft, a fix of 2 Dec 2026, on) one colour of wool, not white, whose dye the catalogue can get, and no
        // sheep of that colour in sight: white wool and the dye crafted, as a player does (the TODO above). light blue wool and
        // pink carpet stalled 40 minutes killing white sheep for wool they never dropped (realfort-verf-proef-mc1, 2 Dec 2026)
        if (_colors.size() == 1) {
            DyeColor colour = _colors.iterator().next();
            String dye = ItemHelper.getColorfulItems(colour).colorName + "_dye";
            boolean seen = mod.getEntityTracker().entityFound(e -> e instanceof Sheep sheep && sheep.getColor() == colour
                    && !sheep.isSheared() && !sheep.isBaby(), Sheep.class);
            if (dyeCraft(adris.altoclef.util.helpers.Tuning.get("wool_dye_craft", 0) > 0, colour == DyeColor.WHITE,
                    dyeForWool(colour), seen)) {
                if (adris.altoclef.util.helpers.Tuning.get("wool_dye_any", 0) > 0) return dyeAny(mod, colour, dye);
                setDebugState("Dyeing white wool " + colour.getName());
                ItemTarget white = new ItemTarget("white_wool", 1);
                ItemTarget d = new ItemTarget(dye, 1);
                return new adris.altoclef.tasks.CraftInInventoryTask(new adris.altoclef.util.RecipeTarget(_wools[0],
                        dyeTarget(adris.altoclef.util.helpers.Tuning.get("wool_dye_step", 0) > 0, _count, mod.getItemStorage().getItemCount(_wools[0])),
                        adris.altoclef.util.CraftingRecipe.newShapedRecipe(colour.getName() + "_wool_dyed", new ItemTarget[]{white, d, null, null}, 1)));
            }
        }

        // (Tuning wool_shears) no shears but the iron for a pair in the bag: made here. never without the iron: the catalogue would go
        // and mine it
        if (adris.altoclef.util.helpers.Tuning.get("wool_shears", 0) > 0 && !mod.getItemStorage().hasItem(Items.SHEARS)
                && mod.getItemStorage().getItemCount(Items.IRON_INGOT) >= 2) {
            setDebugState("Making shears for the wool");
            return adris.altoclef.TaskCatalogue.getItemTask("shears", 1);
        }
        Task stay = shearWait(mod);
        if (stay != null || _waiting) return stay;
        // If we have shears, right click nearest sheep
        // Otherwise, kill + loot wool.

        // Dimension
        if (isInWrongDimension(mod) && !mod.getEntityTracker().entityFound(Sheep.class)) {
            return getToCorrectDimensionTask(mod);
        }

        // (shears and no sheep ready to shear used to park us in a shear task that can only wander, so the kill task below
        // never got its turn)
        if (mod.getItemStorage().hasItem(Items.SHEARS) && mod.getEntityTracker().entityFound(e -> ShearSheepTask.readyToShear(e, _colors), Sheep.class)) {
            // Shear sheep.
            return new ShearSheepTask(_colors);
        }

        // Only option left is to Kill la Kill.
        return new KillAndLootTask(Sheep.class, entity -> {
            if (entity instanceof Sheep sheep) {
                // Hunt sheep of the same color.
                // lambs drop nothing, and with shears in hand they are all that is left once the shear task has no sheep
                return _colors.contains(sheep.getColor()) && !sheep.isSheared() && !sheep.isBaby();
            }
            return false;
        }, new ItemTarget(_wools, _count));
    }

    // (Tuning wool_shear_wait, a fix of 24 Dec 2026, on) a colour whose dye the catalogue cannot make (brown, black, gray): with shears
    // in the bag the buddy stays with the shorn sheep of that colour until their wool is back, about 52 s a sheep on grass and 2 wool
    // a time. an order for 16 brown wool walked 85 minutes from one brown sheep to the next, killed 12 of them for a wool each
    // and had 9 at the end (realfort-nieuw5 r31)
    static final double WAIT_NEAR = 32;
    static final double WAIT_LEASH = 8;
    static final int WAIT_TICKS = 3 * 60 * 20;
    private boolean _waiting;
    private int _waitTicks;
    private int _waitWool = -1;
    // the sheep of a flock that gave no wool in WAIT_TICKS: not waited for again
    private final Set<Integer> _letGo = new HashSet<>();

    // black, gray and brown wool still come from their sheep: a squid or a cocoa pod is the longer way to a dye, and sheep of those
    // colours are common enough (black and gray wool home in 9 to 30 minutes, most of them, 22 to 24 Dec 2026)
    static boolean dyeForWool(DyeColor colour) {
        return colour != DyeColor.BLACK && colour != DyeColor.GRAY && colour != DyeColor.BROWN
                && adris.altoclef.TaskCatalogue.taskExists(ItemHelper.getColorfulItems(colour).colorName + "_dye");
    }

    // the walk back to the flock, or null; _waiting says whether the wait holds the tick (null with it: stand here)
    private Task shearWait(AltoClef mod) {
        _waiting = false;
        if (adris.altoclef.util.helpers.Tuning.get("wool_shear_wait", 0) <= 0 || _colors.size() != 1
                || !mod.getItemStorage().hasItem(Items.SHEARS)) return null;
        DyeColor colour = _colors.iterator().next();
        if (colour == DyeColor.WHITE || dyeForWool(colour)) return null;
        int wool = mod.getItemStorage().getItemCount(_wools);
        if (wool != _waitWool) {
            if (_waitWool >= 0) Debug.logInternal("wool: " + wool + " of " + _count + " " + colour.getName() + " after " + _waitTicks / 20 + " s with the flock (wool_shear_wait)");
            _waitWool = wool;
            _waitTicks = 0;
        }
        var me = mod.getPlayer().position();
        // one with its wool on near: shear it
        if (mod.getEntityTracker().entityFound(e -> e.position().closerThan(me, WAIT_NEAR) && ShearSheepTask.readyToShear(e, _colors), Sheep.class)) return null;
        var flock = mod.getEntityTracker().getClosestEntity(me, e -> e instanceof Sheep s && s.isAlive() && s.isSheared() && !s.isBaby()
                && s.getColor() == colour && !_letGo.contains(s.getId()) && s.position().closerThan(me, WAIT_NEAR)
                && grassAt(mod.getWorld(), s.blockPosition()) && mod.getEntityTracker().isEntityReachable(s) && !ShearSheepTask.kept(s), Sheep.class);
        if (flock.isEmpty()) return null;
        if (_waitTicks == 0) Debug.logInternal("wool: staying with the shorn " + colour.getName() + " sheep at " + flock.get().blockPosition().toShortString()
                + ", " + wool + " of " + _count + " (wool_shear_wait)");
        if (++_waitTicks > WAIT_TICKS) {
            for (net.minecraft.world.entity.Entity e : mod.getWorld().entitiesForRendering()) {
                if (e instanceof Sheep s && s.getColor() == colour && s.position().closerThan(me, WAIT_NEAR)) _letGo.add(s.getId());
            }
            Debug.logInternal("wool: no wool back in " + WAIT_TICKS / 20 + " s, on to other sheep (wool_shear_wait)");
            _waitTicks = 0;
            return null;
        }
        _waiting = true;
        setDebugState("Waiting for the wool to grow back");
        return flock.get().position().closerThan(me, WAIT_LEASH) ? null
                : new adris.altoclef.tasks.movement.GetToEntityTask(flock.get(), 4);
    }

    // grass to eat within two blocks of a sheep: without it the wool does not come back
    private static boolean grassAt(ClientLevel level, BlockPos at) {
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, -2, -2), at.offset(2, 0, 2))) {
            if (level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK)) return true;
        }
        return false;
    }

    // (Tuning wool_dye_step, a fix of 7 Dec 2026, on) the wool dyed in one go: a bed's matching wool asks for "all of it"
    // (CraftWithMatchingMaterialsTask, 999999), and the dyeing asked its recipe's resources for 999999 white wool, so it killed
    // white sheep without end and never got to the dye or a craft (9 of 9 dyed bed orders of the final sweep). An endless count
    // is dyed DYE_STEP at a time, the parent asking again for more; a real count as before
    static final int DYE_STEP = 3;
    static final int ENDLESS = 99999;

    static int dyeTarget(boolean step, int count, int held) {
        return step && count >= ENDLESS ? held + DYE_STEP : count;
    }

    // (Tuning wool_dye_any, a fix of 21 Dec 2026, on) the wool to dye is of any colour but the one asked for, as 26.3's recipe
    // takes it: white alone is 5 sheep in 100 where the land is warm or cold (SheepColorSpawnRules), and an order walked past
    // brown and black flocks for it. the wool first, all of it, then the dye: sheep stand up in the daylight, the lapis lies
    // below, and an order that dug for its dye first looked for sheep from down there (realfort-wide4 r2). the crafting goes one
    // colour of wool at a time, each a recipe of its own
    private Task dyeAny(AltoClef mod, DyeColor colour, String dye) {
        DyeColor[] all = DyeColor.values();
        int[] held = new int[all.length];
        for (int i = 0; i < all.length; i++) held[i] = mod.getItemStorage().getItemCount(ItemHelper.getColorfulItems(all[i]).wool);
        int own = colour.ordinal();
        int need = dyeTarget(adris.altoclef.util.helpers.Tuning.get("wool_dye_step", 0) > 0, _count, held[own]) - held[own];
        int from = dyeFrom(held, own, need);
        if (from < 0) {
            int cactus = cactusFirst(adris.altoclef.util.helpers.Tuning.get("wool_cactus_first", 0) > 0, colour, need,
                    mod.getItemStorage().getItemCount(ItemHelper.getColorfulItems(colour).dye),
                    mod.getItemStorage().getItemCount(ItemHelper.getColorfulItems(DyeColor.GREEN).dye));
            if (cactus > mod.getItemStorage().getItemCount(net.minecraft.world.item.Items.CACTUS) && !otherSheepSeen(mod, colour)) {
                setDebugState("Getting " + cactus + " cactus for the dye before the wool: no sheep in sight");
                return adris.altoclef.TaskCatalogue.getItemTask("cactus", cactus);
            }
            setDebugState("Getting wool of any colour to dye " + colour.getName());
            return new CollectWoolTask(Arrays.stream(all).filter(c -> c != colour).toArray(DyeColor[]::new), need);
        }
        setDebugState("Dyeing " + all[from].getName() + " wool " + colour.getName());
        return new adris.altoclef.tasks.CraftInInventoryTask(new adris.altoclef.util.RecipeTarget(_wools[0], held[own] + Math.min(held[from], need),
                adris.altoclef.util.CraftingRecipe.newShapedRecipe(all[from].getName() + "_wool_dyed_" + colour.getName(), new ItemTarget[]{
                        new ItemTarget(ItemHelper.getColorfulItems(all[from]).wool, 1), new ItemTarget(dye, 1), null, null}, 1)));
    }

    // (Tuning wool_cactus_first) how many cactus a colour whose dye needs one takes before the wool, 0 for the other colours: one
    // for a green dye, and a green dye makes two of lime or cyan. only the cactus: its smelting, the bone meal and the lapis come
    // after the wool. the order's one flight is kept for the cactus (BiomeWant.animalOf) and its rings start with the search for
    // it: with the wool first a lime bed walked 27 minutes to its first sheep, looked for a cactus for 7 and never flew
    // (realfort-herkans2 r2). pure
    static int cactusFirst(boolean on, DyeColor colour, int need, int dyeHeld, int greenHeld) {
        if (!on) return 0;
        if (colour == DyeColor.GREEN) return Math.max(0, need - dyeHeld);
        if (colour != DyeColor.LIME && colour != DyeColor.CYAN) return 0;
        return Math.max(0, (Math.max(0, need - dyeHeld) + 1) / 2 - greenHeld);
    }

    // a sheep to go to for wool: one the hunt would take (BiomeWant.animalNear: none a player keeps, off the base's ground, under
    // the open sky) while one of another colour can be reached, and for ten seconds after the last sight, so that one at the
    // edge of the tracked land does not turn the walk back and forth
    private static final long SHEEP_HOLD = 200;
    private long _sheepSeenAt = Long.MIN_VALUE / 2;

    private boolean otherSheepSeen(AltoClef mod, DyeColor colour) {
        long now = mod.getWorld().getGameTime();
        if (mod.getEntityTracker().entityFound(e -> e instanceof Sheep sheep && sheep.getColor() != colour && !sheep.isSheared()
                && !sheep.isBaby() && mod.getEntityTracker().isEntityReachable(sheep), Sheep.class)
                && adris.altoclef.util.helpers.BiomeWant.animalNear(mod.getWorld(), "sheep", mod.getPlayer().getX(), mod.getPlayer().getZ(), 0) != null) {
            _sheepSeenAt = now;
        }
        return now - _sheepSeenAt <= SHEEP_HOLD;
    }

    // (wool_dye_any) the colour of wool (its ordinal) to dye next: the first held one that is not the colour asked for, so a
    // colour is used up before the next; -1 while the bag holds less than need of them all together: more wool first. pure
    static int dyeFrom(int[] held, int own, int need) {
        int first = -1, others = 0;
        for (int i = 0; i < held.length; i++) {
            if (i == own || held[i] <= 0) continue;
            others += held[i];
            if (first < 0) first = i;
        }
        return others >= need ? first : -1;
    }

    // (wool_dye_craft) whether one colour of wool is crafted from white wool and its dye: not white, its dye gettable, no
    // sheep of the colour in sight. pure
    static boolean dyeCraft(boolean on, boolean white, boolean dyeGettable, boolean sheepOfColourSeen) {
        return on && !white && dyeGettable && !sheepOfColourSeen;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        mod.getBlockTracker().stopTracking(ItemHelper.itemsToBlocks(_wools));
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CollectWoolTask task && task._count == _count && task._colors.equals(_colors);
    }

    @Override
    protected String toDebugStringName() {
        return "Collect " + _count + " wool.";
    }

}
