package adris.altoclef.tasks.container;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.slot.MoveItemToSlotFromInventoryTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.BrewRules;
import adris.altoclef.util.helpers.HomeBrew;
import adris.altoclef.util.helpers.PotionHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.slots.BrewingStandSlot;
import adris.altoclef.util.slots.Slot;
import adris.altoclef.util.time.TimerGame;
import baritone.Baritone;
import baritone.api.utils.Dimension;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

// fire resistance from the water bottles in the bag: a brewing stand (a rod and three stone), a blaze powder for its fuel, a
// nether wart (water to awkward), a magma cream (awkward to fire resistance) and, if the bag has one, a redstone dust (three
// minutes to eight). each step is twenty seconds, the three bottles brew at once. the stand brews on while the screen is shut,
// so a fight in between costs nothing but the walk back; the stand with our bottles in it is remembered across instances (an
// order stopped and given again is a new task)
public class BrewFireResistanceTask extends ResourceTask {

    private final int _count;
    private final BrewInStand _inner = new BrewInStand();

    // the stand our bottles stand in, what they were when last seen and its fuel then (-1: not seen)
    private static BlockPos _stand;
    private static Dimension _standDim;
    private static BrewRules.Stage _standStage = BrewRules.Stage.NONE;
    private static int _standFuel = -1;
    // this batch is out of the stand and in the bag
    private boolean _done;
    // a potion of the batch taken out of the stand (Tuning brew_once)
    private boolean _takenOut;
    // (brew_take_room) a slot made free for a potion's take-out, said once a task
    private final adris.altoclef.tasks.slot.EnsureFreeInventorySlotTask _room = new adris.altoclef.tasks.slot.EnsureFreeInventorySlotTask();
    private boolean _roomSaid;
    // (Tuning base_brew_home, BrewAtHomeTask) the base's stand this brew is held to, from the bag alone: no stand made or
    // placed, no drop or chest taken from, nothing fetched. what is short ends the brew with why (_short), and the brew at
    // home gives up. null: the route's brew, as before
    private final BlockPos _home;
    private String _short;
    // the home stand's slots read before anything of ours goes in (HOME_SETTLE_TICKS of an open screen): a stand with someone
    // else's bottles or ingredient in it is not used
    private boolean _homeChecked;
    private int _homeSettle;
    private static final int HOME_SETTLE_TICKS = 10;
    // (base_cream_home) the home stand asked for the magma cream (awkward bottles in it, nothing brewing) with none in the bag:
    // the cream is crafted from the bag's slime ball now, and goes in at the next visit
    private boolean _creamAsked;

    public BrewFireResistanceTask(int count) {
        this(count, null);
    }

    public BrewFireResistanceTask(int count, BlockPos home) {
        super(Items.POTION, Math.min(count, BrewRules.BATCH));
        _count = Math.min(count, BrewRules.BATCH);
        _home = home == null ? null : home.immutable();
    }

    // why the brew at home stopped short (no wart, no cream, no powder for the stand, the stand in use), null while it is not
    public String shortOf() {
        return _short;
    }

    // the stand's fuel as last read: with our bottles in it, or at home once it was looked into. -1: not seen
    private int knownFuel() {
        return pending() || _home != null && _homeChecked && BrewRules.standFuelOn() ? _standFuel : -1;
    }

    private Task homeShort(String why) {
        if (_short == null) Debug.logInternal("brew at home: " + why + ", the brew ends");
        _short = why;
        return null;
    }

    // the stand's stage as this brew last saw it, for the brew at home's progress: none while no bottles of ours stand in it
    public static String standStage() {
        return pending() ? _standStage.name() : "none";
    }

    // a brew at home given up: bottles left in its stand are not walked back for later in the order
    public static void forgetAt(BlockPos at) {
        if (_stand != null && _stand.equals(at)) forget("the brew at home was given up");
    }

    public static int fireRes(AltoClef mod) {
        return PotionHelper.count(mod, Potions.FIRE_RESISTANCE) + PotionHelper.count(mod, Potions.LONG_FIRE_RESISTANCE);
    }

    // bottles that a brew makes fire resistance of: water and awkward
    public static int bases(AltoClef mod) {
        return PotionHelper.count(mod, Potions.WATER) + PotionHelper.count(mod, Potions.AWKWARD);
    }

    // our bottles stand in a stand in this dimension
    public static boolean pending() {
        return _stand != null && _standDim == WorldHelper.getCurrentDimension();
    }

    public static BlockPos pendingStand() {
        return pending() ? _stand : null;
    }

    // the buddy's fork: the stand the brew box put in its front cell (BrewBoxTask, Tuning brew_box), used before any other stand
    // about until our bottles are in it; null with none (always with the tuning off)
    private static BlockPos _boxStand;

    public static void pinBoxStand(BlockPos at) {
        _boxStand = at;
    }

    // the stand and the box's stand as a memory of the run (RunMemory): 1 with either known
    public static int remembered() {
        return _stand != null || _boxStand != null ? 1 : 0;
    }

    public static void forgetRun() {
        forget("a fresh run");
        _boxStand = null;
    }

    private static void forget(String why) {
        if (_stand != null) Debug.logInternal("brew: stand at " + _stand.toShortString() + " forgotten, " + why);
        _stand = null;
        _standDim = null;
        _standStage = BrewRules.Stage.NONE;
        _standFuel = -1;
    }

    private static BrewRules.Stage bagStage(AltoClef mod) {
        return BrewRules.stage(PotionHelper.count(mod, Potions.WATER), PotionHelper.count(mod, Potions.AWKWARD), 0, 0);
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return _short != null || !pending() && (_done || fireRes(mod) >= _count);
    }

    @Override
    protected Task onTick(AltoClef mod) {
        // at home the bag and the base's stand are all: ResourceTask's own fetch would take any potion the base's chests hold
        if (_home != null) return onResourceTick(mod);
        return super.onTick(mod);
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    // a brew that wants a magma cream with none in the bag. the catalogue's fetch for it searches the basalt deltas chunk by
    // chunk and walks hundreds of blocks from the fortress (live watch, 7 Nov 2026: 400 blocks in three minutes with the
    // bottles left in the stand), so the caller gives the brew up instead of letting this fetch run
    public static boolean wantsCream(AltoClef mod) {
        BrewRules.Stage stage = pending() ? _standStage : bagStage(mod);
        return BrewRules.needsCream(stage) && !adris.altoclef.util.helpers.SlimeCream.have(mod);
    }

    // magma cream from a slime ball and a blaze powder, shapeless (route_slime_cream, SlimeCream); the powder comes from a rod.
    // public for the cream order's craft at home (cream_order_home, CollectMagmaCreamTask)
    public static final adris.altoclef.util.CraftingRecipe CREAM_FROM_BALL = adris.altoclef.util.CraftingRecipe.newShapedRecipe("magma_cream",
            new ItemTarget[]{new ItemTarget("blaze_powder"), new ItemTarget("slime_ball"), null, null}, 1);

    // a hostile within TradeGoldRules.DANGER_BLOCKS (the gold step's test, piglins aside): no craft out in the open then
    private static boolean dangerNear(AltoClef mod) {
        AABB box = mod.getPlayer().getBoundingBox().inflate(adris.altoclef.util.helpers.TradeGoldRules.DANGER_BLOCKS);
        return !mod.getWorld().getEntities((Entity) null, box,
                e -> e.isAlive() && e instanceof Enemy && !(e instanceof ZombifiedPiglin) && !(e instanceof Piglin)).isEmpty();
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        if (mod.getPlayer().containerMenu instanceof BrewingStandMenu) {
            setDebugState("At the brewing stand");
            return _inner;
        }
        // broken while we were away (a ghast, a creeper): what was in it lies about or burnt
        if (pending() && mod.getChunkTracker().isChunkLoaded(_stand) && !mod.getWorld().getBlockState(_stand).is(Blocks.BREWING_STAND)) {
            forget("the block is gone");
        }
        BrewRules.Stage stage = pending() ? _standStage : bagStage(mod);
        if (stage == BrewRules.Stage.NONE && !pending()) {
            if (fireRes(mod) > 0) {
                // nothing left to brew from and something brewed: that is the batch
                _done = true;
                return null;
            }
            if (_home != null) return homeShort("no water bottles");
            setDebugState("Getting water bottles");
            return TaskCatalogue.getItemTask("water_bottle", _count);
        }
        if (stage == BrewRules.Stage.WATER && !mod.getItemStorage().hasItem(Items.NETHER_WART)) {
            if (_home != null) return homeShort("no nether wart");
            setDebugState("Getting a nether wart");
            return TaskCatalogue.getItemTask("nether_wart", 1);
        }
        // (not at home: the slime ball stays the route's, which still asks for one; at home base_cream_home crafts it below)
        if (_home == null && BrewRules.needsCream(stage) && adris.altoclef.util.helpers.SlimeCream.craft(mod)) {
            setDebugState("Crafting a magma cream from the slime ball");
            return new adris.altoclef.tasks.CraftInInventoryTask(new adris.altoclef.util.RecipeTarget(Items.MAGMA_CREAM, 1, CREAM_FROM_BALL));
        }
        if (BrewRules.needsCream(stage) && !mod.getItemStorage().hasItem(Items.MAGMA_CREAM)) {
            if (_home == null) {
                setDebugState("Getting a magma cream");
                return TaskCatalogue.getItemTask("magma_cream", 1);
            }
            // (base_cream_home) a slime ball and a blaze powder in the bag: on to the stand (its fuel, the bottles, the wart),
            // and the cream is crafted once the stand asks for it (_creamAsked). crafted then, it goes in at once: one crafted
            // before the stand was open could be left in the bag by a brew given up there (a stand in use, no fuel), and on
            // an order of magma cream it would count as the goods
            // (the powder is asked at the craft; till then the stand's fuel below asks its own)
            var bag = mod.getItemStorage();
            if (!HomeBrew.creamOn() || !bag.hasItem(Items.SLIME_BALL)) return homeShort("no magma cream");
            if (_creamAsked) {
                boolean fuelWanted = BrewRules.needsFuel(knownFuel(), stage, bag.hasItem(Items.REDSTONE));
                String no = HomeBrew.craftCream(bag.getItemCount(Items.SLIME_BALL), bag.getItemCount(Items.BLAZE_POWDER), fuelWanted);
                if (no != null) return homeShort(no);
                // (never a craft with danger near: the defence chain fights meanwhile, and the brew's clock gives up after two minutes)
                if (dangerNear(mod)) {
                    setDebugState("The cream's craft waits: danger near");
                    return null;
                }
                setDebugState("Crafting a magma cream from the slime ball at home");
                return new adris.altoclef.tasks.CraftInInventoryTask(new adris.altoclef.util.RecipeTarget(Items.MAGMA_CREAM, 1, CREAM_FROM_BALL));
            }
        }
        // (Tuning home_stand_fuel) at home with no powder the stand itself is looked into first: a used one often has fuel left
        if (BrewRules.needsFuel(knownFuel(), stage, mod.getItemStorage().hasItem(Items.REDSTONE)) && !mod.getItemStorage().hasItem(Items.BLAZE_POWDER)
                && !BrewRules.looksFirst(_home != null, _homeChecked)) {
            if (_home != null) return homeShort("no blaze powder for the stand");
            setDebugState("Getting blaze powder for the stand");
            return TaskCatalogue.getItemTask("blaze_powder", 1);
        }
        // (Tuning brew_hidden_out: the brew's things out of the bag's slots 9 to 12 before the stand's screen opens, hiddenOut)
        if (hiddenOut(mod)) {
            setDebugState("Moving the brew's things where the stand's screen sees them");
            return null;
        }
        setDebugState(pending() ? "Back to the brewing stand" : "Brewing fire resistance");
        return _inner;
    }

    // the brew's things, as the stand's screen must see them in the bag
    private static boolean brewItem(ItemStack s) {
        return s.is(Items.NETHER_WART) || s.is(Items.MAGMA_CREAM) || s.is(Items.BLAZE_POWDER) || s.is(Items.REDSTONE)
                || s.is(Items.POTION) || s.is(Items.GLASS_BOTTLE);
    }

    private int _hidWaitSince = -1;
    private static final int HID_WAIT_TICKS = 40;

    // one swap a slot action, in the player's own inventory with no screen open and the buddy standing (in the shut box); true
    // while the buddy stops for one
    private boolean hiddenOut(AltoClef mod) {
        if (!BrewRules.hiddenOutOn()) return false;
        var me = mod.getPlayer();
        if (me.containerMenu != me.inventoryMenu || !me.inventoryMenu.getCarried().isEmpty()) return false;
        var inv = me.getInventory();
        boolean[] brew = new boolean[36];
        boolean[] empty = new boolean[36];
        boolean[] keep = new boolean[36];
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getItem(i);
            empty[i] = s.isEmpty();
            brew[i] = !s.isEmpty() && brewItem(s);
            keep[i] = i == inv.getSelectedSlot() || s.isDamageableItem() || s.has(net.minecraft.core.component.DataComponents.FOOD);
        }
        int[] mv = BrewRules.hiddenMove(brew, empty, keep);
        if (mv == null) {
            _hidWaitSince = -1;
            return false;
        }
        // (the buddy stops for it: a stand opened first, the cream there read as gone and the brew gave up within the second.
        // at most HID_WAIT_TICKS, then on without the move, as before)
        int now = WorldHelper.getTicks();
        if (!me.onGround() || me.getDeltaMovement().horizontalDistanceSqr() > 1e-3) {
            if (_hidWaitSince < 0 || now < _hidWaitSince) _hidWaitSince = now;
            return now - _hidWaitSince <= HID_WAIT_TICKS;
        }
        if (!mod.getSlotHandler().canDoSlotAction()) return true;
        _hidWaitSince = -1;
        Debug.logInternal("brew: " + inv.getItem(mv[0]).getCount() + "x " + adris.altoclef.util.helpers.ItemHelper.stripItemName(inv.getItem(mv[0]).getItem())
                + " swapped from bag slot " + mv[0] + " to hotbar slot " + mv[1] + ", where the stand's screen sees it");
        mod.getSlotHandler().clickSlot(new adris.altoclef.util.slots.PlayerSlot(mv[0]), mv[1], ContainerInput.SWAP);
        return true;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        // a fight or a bite took over: the stand brews on without us, the screen is no place to fight from
        if (mod.getPlayer() != null && mod.getPlayer().containerMenu instanceof BrewingStandMenu) {
            StorageHelper.closeScreen();
        }
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof BrewFireResistanceTask task && task._count == _count && java.util.Objects.equals(task._home, _home);
    }

    @Override
    protected String toHudString() {
        return "Brewing fire resistance";
    }

    @Override
    protected String toDebugStringName() {
        return "Brew " + _count + " fire resistance" + (_home == null ? "" : " at home");
    }

    private class BrewInStand extends DoStuffInContainerTask {

        private final TimerGame _moveTimer = new TimerGame(0);
        // an ingredient that sits in its slot with nothing brewing: it fits no bottle (or the fuel is out), so it comes back out
        private int _idleSince = -1;

        BrewInStand() {
            super(Blocks.BREWING_STAND, new ItemTarget("brewing_stand"));
        }

        @Override
        protected BlockPos pinnedStation(AltoClef mod) {
            BlockPos pending = pendingStand();
            if (pending != null) return pending;
            return _home != null ? _home : _boxStand;
        }

        // at home the base's stand or none: a stand of its own would want a blaze rod, which is the nether's
        @Override
        protected boolean canMakeNew(AltoClef mod) {
            return _home == null;
        }

        @Override
        protected boolean isSubTaskEqual(DoStuffInContainerTask other) {
            return true;
        }

        @Override
        protected boolean isContainerOpen(AltoClef mod) {
            return mod.getPlayer().containerMenu instanceof BrewingStandMenu;
        }

        @Override
        protected String toHudString() {
            return BrewFireResistanceTask.this.toHudString();
        }

        // it costs a blaze rod: one nobody else placed is worth a longer walk than a table
        @Override
        protected double worldReach() {
            return 48;
        }

        @Override
        protected Task containerSubTask(AltoClef mod) {
            if (!(mod.getPlayer().containerMenu instanceof BrewingStandMenu menu)) return null;
            // a move under way is seen through every tick: handed back only now and then, it lost its cursor stack to the tidy
            // up below and started over, forever. the fuel is in once the stand has burnt it (it takes the powder the next tick)
            if (_move != null) {
                boolean fuelled = _moveIsFuel && (menu.getFuel() > 0 || !StorageHelper.getItemStackInSlot(BrewingStandSlot.FUEL).isEmpty());
                if (!fuelled && !_move.isFinished(mod) && _moveTicks++ < MOVE_TICKS) return _move;
                _move = null;
                _moveTimer.reset();
            }
            _moveTimer.setInterval(Baritone.settings().altoContainerItemMoveDelay.value);
            if (!_moveTimer.elapsed() || !mod.getSlotHandler().canDoSlotAction()) return null;

            // whatever a move left on the cursor goes back to the bag
            ItemStack cursor = StorageHelper.getItemStackInCursorSlot();
            if (!cursor.isEmpty()) {
                Optional<Slot> to = mod.getItemStorage().getSlotThatCanFitInPlayerInventory(cursor, false);
                if (to.isPresent()) {
                    click(mod, to.get(), ContainerInput.PICKUP);
                    return null;
                }
            }

            ItemStack[] bottles = {
                    StorageHelper.getItemStackInSlot(BrewingStandSlot.LEFT_POTION),
                    StorageHelper.getItemStackInSlot(BrewingStandSlot.MIDDLE_POTION),
                    StorageHelper.getItemStackInSlot(BrewingStandSlot.RIGHT_POTION)};
            ItemStack ingredient = StorageHelper.getItemStackInSlot(BrewingStandSlot.INGREDIENT);
            ItemStack fuelStack = StorageHelper.getItemStackInSlot(BrewingStandSlot.FUEL);
            int water = 0, awkward = 0, fire = 0, longFire = 0, ours = 0;
            for (ItemStack b : bottles) {
                if (PotionHelper.is(b, Potions.WATER)) water++;
                else if (PotionHelper.is(b, Potions.AWKWARD)) awkward++;
                else if (PotionHelper.is(b, Potions.FIRE_RESISTANCE)) fire++;
                else if (PotionHelper.is(b, Potions.LONG_FIRE_RESISTANCE)) longFire++;
                else continue;
                ours++;
            }
            int fuel = menu.getFuel();
            int brewing = menu.getBrewingTicks();
            BlockPos at = getTargetContainerPosition();
            // (at home, before anything of ours goes in) bottles, an ingredient or a brew under way that are not ours: the stand
            // is in use, and nothing of it is taken or added to. read for HOME_SETTLE_TICKS first: a fresh screen shows the
            // stand's slots empty for a tick or more before its contents come
            if (_home != null && !_homeChecked) {
                boolean anyBottle = !bottles[0].isEmpty() || !bottles[1].isEmpty() || !bottles[2].isEmpty();
                if (!pending() && (anyBottle || !ingredient.isEmpty() || brewing > 0)) {
                    StorageHelper.closeScreen();
                    return homeShort("the stand is in use");
                }
                if (++_homeSettle < HOME_SETTLE_TICKS) {
                    setDebugState("Reading the stand");
                    return null;
                }
                _homeChecked = true;
                if (!mod.getItemStorage().hasItem(Items.BLAZE_POWDER)) {
                    Debug.logInternal("brew at home: no blaze powder in the bag, the stand has fuel for " + fuel + " brews (home_stand_fuel)");
                }
            }
            if (ours > 0 && at != null) {
                _stand = at;
                _standDim = WorldHelper.getCurrentDimension();
            }
            // (the bottles as they will be once the ingredient in its slot has brewed: BrewRules.after)
            BrewRules.Ingredient inSlot = ingredient.is(Items.NETHER_WART) ? BrewRules.Ingredient.WART
                    : ingredient.is(Items.MAGMA_CREAM) ? BrewRules.Ingredient.CREAM
                    : ingredient.is(Items.REDSTONE) ? BrewRules.Ingredient.REDSTONE : null;
            _standStage = BrewRules.after(BrewRules.stage(water, awkward, fire, longFire), inSlot);
            _standFuel = fuel + (fuelStack.is(Items.BLAZE_POWDER) ? BrewRules.BREWS_PER_POWDER * fuelStack.getCount() : 0);

            // (Tuning brew_once, a fix, on: the batch's potions are out of the stand, so the brew is done, before the fuel and
            // the bottles. with the last one taken out the stand was empty, the bottle step put the bag's spare water bottle in
            // for a second batch, and the brew was given up for no cream with its potions in the bag: 117 of the 149 "given up,
            // no magma cream" on 11 Nov 2026, the box opened before the drink, E1111-1500.2)
            if (_takenOut && ours == 0 && adris.altoclef.util.helpers.Tuning.get("brew_once", 1) > 0) {
                Debug.logInternal("brew: done, " + fireRes(mod) + " fire resistance in the bag");
                forget("brewed");
                _done = true;
                StorageHelper.closeScreen();
                return null;
            }

            // the fuel: one powder is twenty brews
            if (fuel <= 0 && fuelStack.isEmpty()) {
                if (mod.getItemStorage().hasItem(Items.BLAZE_POWDER)) {
                    setDebugState("Fuelling the stand");
                    return move(new MoveItemToSlotFromInventoryTask(new ItemTarget(Items.BLAZE_POWDER, 1), BrewingStandSlot.FUEL), true);
                }
                setDebugState("No blaze powder for the stand");
                StorageHelper.closeScreen();
                return null;
            }
            if (brewing > 0) {
                _idleSince = -1;
                setDebugState("Brewing, " + (brewing + 19) / 20 + " s");
                return null;
            }
            // the bottles: water first, then awkward, into the empty places, as many as the batch. a shift click, which the stand
            // sends to the first free bottle place: a bottle on the cursor is one of the task's own potions to ResourceTask, which
            // put it back in the bag before the second click could set it down
            // (and only into a stand with nothing brewed in it: taking the finished ones out one by one left a place free, and
            // the bag's other water bottles went in for a second batch)
            if (!ingredientIn(ingredient) && ours < _count && awkward + fire + longFire == 0 && emptyBottleSlot(bottles) != null) {
                Slot from = bagBottle(mod);
                if (from != null) {
                    setDebugState("Putting a bottle in");
                    click(mod, from, ContainerInput.QUICK_MOVE);
                    return null;
                }
            }
            if (ingredientIn(ingredient)) {
                // put in a moment ago and the stand has not started yet, or it fits nothing: give it two seconds
                int now = WorldHelper.getTicks();
                if (_idleSince < 0) _idleSince = now;
                if (now - _idleSince < BrewRules.IDLE_INGREDIENT_TICKS) {
                    setDebugState("Waiting for the stand to start");
                    return null;
                }
                _idleSince = -1;
                setDebugState("Taking back an ingredient that brews nothing");
                click(mod, BrewingStandSlot.INGREDIENT, ContainerInput.QUICK_MOVE);
                return null;
            }
            _idleSince = -1;
            BrewRules.Ingredient step = BrewRules.next(water, awkward, fire, mod.getItemStorage().hasItem(Items.REDSTONE));
            if (step != null) {
                Item next = switch (step) {
                    case WART -> Items.NETHER_WART;
                    case CREAM -> Items.MAGMA_CREAM;
                    case REDSTONE -> Items.REDSTONE;
                };
                if (mod.getItemStorage().hasItem(next)) {
                    // (the stand's stage as it will be with this in its slot: the screen shut a tick after the wart went in, by
                    // a bite, and the stage read before the click still wanted a wart. the brew walked for the fortress's wart
                    // from inside its shut box, no path, seven minutes, piece2in-1 run 8. a click that failed is read again
                    // from the slots at the next visit)
                    _standStage = BrewRules.after(BrewRules.stage(water, awkward, fire, longFire), step);
                    setDebugState("Adding " + next.getDescriptionId());
                    return move(new MoveItemToSlotFromInventoryTask(new ItemTarget(next, 1), BrewingStandSlot.INGREDIENT), false);
                }
                // the outer task fetches it (the wart, the cream). the bottles wait in the stand. at home the cream is crafted
                // now, from the bag's slime ball (base_cream_home)
                if (_home != null && next == Items.MAGMA_CREAM && !_creamAsked) {
                    _creamAsked = true;
                    Debug.logInternal("brew at home: the stand asks for the magma cream");
                }
                setDebugState("Missing " + next.getDescriptionId());
                StorageHelper.closeScreen();
                return null;
            }
            // brewed as far as it goes: the potions into the bag
            for (Slot s : new Slot[]{BrewingStandSlot.LEFT_POTION, BrewingStandSlot.MIDDLE_POTION, BrewingStandSlot.RIGHT_POTION}) {
                ItemStack b = StorageHelper.getItemStackInSlot(s);
                if (PotionHelper.is(b, Potions.FIRE_RESISTANCE) || PotionHelper.is(b, Potions.LONG_FIRE_RESISTANCE)) {
                    // (Tuning brew_take_room, a fix of 11 Dec 2026, on) a potion does not stack, so with the bag's 36 slots full
                    // the take-out's click moves nothing: a slot is made free first (the bag's garbage thrown). The buddy
                    // stood 6.5 minutes 'Taking the potions' with the bag 36/36 and gave the brew up with a potion left in the
                    // stand (cascade realfort-t2b r19, 11 Dec)
                    if (adris.altoclef.util.helpers.Tuning.get("brew_take_room", 0) > 0 && !mod.getItemStorage().hasEmptyInventorySlot()) {
                        if (!_roomSaid) {
                            _roomSaid = true;
                            Debug.logInternal("brew: the bag is full, a slot made free before the potions are taken (brew_take_room)");
                        }
                        setDebugState("Making room for the potions");
                        return _room;
                    }
                    setDebugState("Taking the potions");
                    _takenOut = true;
                    click(mod, s, ContainerInput.QUICK_MOVE);
                    return null;
                }
            }
            Debug.logInternal("brew: done, " + fireRes(mod) + " fire resistance in the bag");
            forget("brewed");
            _done = true;
            StorageHelper.closeScreen();
            return null;
        }

        private Task _move;
        private boolean _moveIsFuel;
        private int _moveTicks;
        // a move that has not landed in this long is let go and looked at again
        private static final int MOVE_TICKS = 100;

        private Task move(Task move, boolean fuel) {
            _move = move;
            _moveIsFuel = fuel;
            _moveTicks = 0;
            return move;
        }

        private void click(AltoClef mod, Slot slot, ContainerInput type) {
            mod.getSlotHandler().clickSlot(slot, 0, type);
            _moveTimer.reset();
        }

        private boolean ingredientIn(ItemStack ingredient) {
            return !ingredient.isEmpty();
        }

        private Slot emptyBottleSlot(ItemStack[] bottles) {
            Slot[] slots = {BrewingStandSlot.LEFT_POTION, BrewingStandSlot.MIDDLE_POTION, BrewingStandSlot.RIGHT_POTION};
            for (int i = 0; i < 3; i++) if (bottles[i].isEmpty()) return slots[i];
            return null;
        }

        // a bag slot with a water bottle, else one with an awkward potion
        private Slot bagBottle(AltoClef mod) {
            List<Slot> slots = mod.getItemStorage().getSlotsWithItemPlayerInventory(false, Items.POTION);
            for (Slot s : slots) if (PotionHelper.is(StorageHelper.getItemStackInSlot(s), Potions.WATER)) return s;
            for (Slot s : slots) if (PotionHelper.is(StorageHelper.getItemStackInSlot(s), Potions.AWKWARD)) return s;
            return null;
        }
    }
}
