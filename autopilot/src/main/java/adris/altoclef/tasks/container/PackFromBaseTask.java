package adris.altoclef.tasks.container;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.InteractWithBlockTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.trackers.storage.ContainerCache;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.BasePack;
import adris.altoclef.util.helpers.Costly;
import adris.altoclef.util.helpers.StorageHelper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;

/**
 * The stocking pass of an order from a stocked base (steering 212): before the order's own task plans anything, every
 * container of the base is opened once, so the container memory knows all of them (it learns a container only from a
 * look while the task runner is up), and then the loadout is taken one line at a time: the next line the bag does not
 * meet, the best tier the base holds of it (BasePack.next), from the nearest chest with enough, the bag counted again
 * after each take. A look that does not come off twice passes that container over; a take that brings nothing for
 * twenty seconds ends and the next line goes on. Once the loadout is through, the lines asked after it (the brew at home's
 * makings while the bag holds no fire resistance, HomeBrew.makings) are taken the same way. Done when no line is left to take
 * from.
 * <p>
 * (Tuning base_pack_as_it_goes, on) The takes come as the looks go: once a container is looked into, the loadout's lines are
 * taken from it at once, the best tier it holds of each line not met, and of a line met by a worse piece the better one
 * (BasePack.next with upgrade); then the next container, the nearest first. A container whose walk gives up, or that has not
 * opened after fifteen seconds of its walk, is passed over for the rest of the pass, with a line in the log. After the last
 * container the takes go on from the containers' memory as before, for the later lines and what is still short.
 */
public class PackFromBaseTask extends Task {

    // twenty seconds of the game's clock with the chest open and the bag's count not rising end a take
    private static final long TAKE_STALL_TICKS = 20 * 20;
    // thirty seconds for a look with the chest open, twice, before the container is passed over
    private static final long LOOK_TICKS = 30 * 20;
    private static final int LOOK_TRIES = 2;
    // the walk to a chest (and any fight on it) runs off neither clock above; two game minutes in all end a look or a take,
    // so a chest that cannot be reached does not hold the pass up
    private static final long REACH_TICKS = 2 * 60 * 20;

    private final List<BlockPos> _containers;
    private final List<BasePack.Line> _lines;
    // what the buddy carries and wears now, by item id (asked again for each take)
    private final Supplier<ToIntFunction<String>> _bag;
    // the lines asked once the loadout is taken, from the bag as it is then; asked once, empty for none
    private final Supplier<List<BasePack.Line>> _more;
    private boolean _moreAsked;
    // the lines being taken: the loadout's, then the loadout's and the later ones
    private List<BasePack.Line> _active;
    // (base_portal_cast) the lines asked once every container has been looked into, from what the base's containers hold then
    // (by item id, what the pass took out of them already left out): a cast at home's lava buckets (HomePortal.packLines).
    // asked once, before the later lines, empty for none
    private Function<ToIntFunction<String>, List<BasePack.Line>> _afterLooks;
    private boolean _afterLooksAsked;
    private List<BasePack.Line> _lookedLines = List.of();
    private List<BasePack.Line> _moreLines = List.of();

    private final Set<BlockPos> _looked = new HashSet<>();
    private final Map<BlockPos, Integer> _lookFails = new HashMap<>();
    private final Set<String> _tried = new HashSet<>();
    private final Map<String, Integer> _took = new TreeMap<>();
    private List<String> _missing;
    // the containers read, and those passed over (two failed looks; as it goes, also a walk given up or no opening in time)
    private int _read;
    private final Set<BlockPos> _passed = new HashSet<>();

    private Look _look;
    private long _lookSince, _lookBegan;
    // as it goes: the look's ticks of walking so far, whether its container opened, and the walk's give-ups when it began
    private BasePack.WalkClock _lookRan = new BasePack.WalkClock();
    private boolean _lookOpened;
    private int _lookGiveUps;

    // as it goes: the container just looked into, taken from now, and the takes from it that brought nothing
    private BlockPos _here;
    private final Set<String> _triedHere = new HashSet<>();

    private PickupFromContainerTask _take;
    private BlockPos _takeFrom;
    private boolean _takeHere;
    private Item _takeItem;
    private String _takeId, _takeKey;
    private int _takeBefore, _takeMax;
    // (base_give_back) the bag by kind as the take began
    private Map<GiveBackTask.Kind, Integer> _takeBag = Map.of();
    private long _takeMovedAt, _takeBegan;
    private BasePack.WalkClock _takeRan = new BasePack.WalkClock();
    private boolean _takeOpened;
    private int _takeGiveUps;

    private boolean _done;
    // (pack_pass_again) the containers passed over were asked once more
    private boolean _askedAgain;

    public PackFromBaseTask(List<BlockPos> containers, List<BasePack.Line> lines, Supplier<ToIntFunction<String>> bag) {
        this(containers, lines, bag, List::of);
    }

    public PackFromBaseTask(List<BlockPos> containers, List<BasePack.Line> lines, Supplier<ToIntFunction<String>> bag,
                            Supplier<List<BasePack.Line>> more) {
        _containers = List.copyOf(containers);
        _lines = List.copyOf(lines);
        _active = _lines;
        _bag = bag;
        _more = more;
    }

    // (base_portal_cast) lines asked once every container has been looked into, from what the base's containers hold then
    public PackFromBaseTask afterLooks(Function<ToIntFunction<String>, List<BasePack.Line>> lines) {
        _afterLooks = lines;
        return this;
    }

    @Override
    protected void onStart(AltoClef mod) {
        // the loadout is never thrown for room or built with while the pass runs
        mod.getBehaviour().push();
        protect(mod, _active);
    }

    private static void protect(AltoClef mod, List<BasePack.Line> lines) {
        for (BasePack.Line l : lines)
            for (String id : l.any()) {
                Item item = item(id);
                if (item != null && !mod.getBehaviour().isProtected(item)) mod.getBehaviour().addProtectedItems(item);
            }
    }

    @Override
    protected Task onTick(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        boolean open = Minecraft.getInstance().player != null && Minecraft.getInstance().player.containerMenu instanceof ChestMenu;
        boolean asItGoes = BasePack.asItGoes();
        // the take under way: a line from the container just looked into, or (after the last look) from the nearest with enough
        if (_take != null) {
            int have = inBag(mod, _takeId, _takeItem);
            if (have > _takeMax || !open) {
                _takeMax = Math.max(_takeMax, have);
                _takeMovedAt = now;
            }
            if (open) _takeOpened = true;
            else _takeRan.tick(now, distance(mod, _takeFrom), BasePack.passAgain());
            boolean gaveUp = walkGaveUp(_takeFrom, _takeGiveUps);
            boolean passOver = asItGoes && BasePack.passOver(_takeRan.ran(), _takeOpened, gaveUp);
            if (!passOver && !_take.isFinished(mod) && now - _takeMovedAt <= TAKE_STALL_TICKS && now - _takeBegan <= REACH_TICKS) {
                setDebugState("Taking " + _takeId + " from the base");
                return _take;
            }
            noteTake(mod);
            if (have > _takeBefore) _took.merge(_takeId, have - _takeBefore, Integer::sum);
            // a take that brought nothing is not asked again; one that brought some is, while the chests hold more
            else if (_takeHere) _triedHere.add(_takeKey);
            else _tried.add(_takeKey);
            if (passOver) passOver(_takeFrom, gaveUp ? "the walk gave up" : "not open in " + BasePack.PASS_OVER_TICKS / 20 + " s");
            _take = null;
            closeContainer();
        }
        // first the look: every container once
        if (_look != null) {
            if (!open) _lookSince = now;
            if (open) _lookOpened = true;
            else _lookRan.tick(now, distance(mod, _look.pos()), BasePack.passAgain());
            if (_look.isFinished(mod)) {
                _looked.add(_look.pos());
                _read++;
                if (asItGoes) {
                    _here = _look.pos();
                    _triedHere.clear();
                }
                _look = null;
            } else if (asItGoes && BasePack.passOver(_lookRan.ran(), _lookOpened, walkGaveUp(_look.pos(), _lookGiveUps))) {
                _looked.add(_look.pos());
                passOver(_look.pos(), walkGaveUp(_look.pos(), _lookGiveUps) ? "the walk gave up" : "not open in " + BasePack.PASS_OVER_TICKS / 20 + " s");
                _look = null;
                closeContainer();
            } else if (now - _lookSince > LOOK_TICKS || now - _lookBegan > REACH_TICKS) {
                int fails = _lookFails.merge(_look.pos(), 1, Integer::sum);
                if (fails >= LOOK_TRIES) {
                    _looked.add(_look.pos());
                    _passed.add(_look.pos());
                }
                _look = null;
                closeContainer();
            } else {
                setDebugState("Looking into the base's containers");
                return _look;
            }
        }
        // as it goes: the loadout from the container just looked into, before the next look
        if (_here != null) {
            if (!_passed.contains(_here)) {
                BlockPos from = _here;
                BasePack.Take t = BasePack.next(_active, _bag.get(), id -> countIn(mod, from, id), _triedHere, freeSlots(mod), true);
                Item item = t == null ? null : item(t.id());
                if (item != null) {
                    startTake(mod, from, t, item, Math.min(t.count(), countIn(mod, from, t.id())), true, now);
                    return _take;
                }
            }
            _here = null;
        }
        if (dressFirst(mod)) {
            closeContainer();
            setDebugState("The armour on first, a monster near");
            return null;
        }
        BlockPos unlooked = nearest(mod, _containers.stream().filter(c -> !_looked.contains(c)).toList());
        // as it goes, before the next look: once the loadout is met, the later lines (asked once); and what the containers read
        // so far hold of a line still short (a take there that brought nothing, a later line)
        if (asItGoes && unlooked != null) {
            ToIntFunction<String> bag = _bag.get();
            if (!_moreAsked && BasePack.missing(_lines, bag).isEmpty()) askMore(mod);
            if (takeFromMemory(mod, bag, true, now)) return _take;
        }
        if (unlooked != null) {
            _look = new Look(unlooked);
            _lookSince = _lookBegan = now;
            _lookRan = new BasePack.WalkClock();
            _lookOpened = false;
            _lookGiveUps = InteractWithBlockTask.clicksGivenUp;
            setDebugState("Looking into the base's containers");
            return _look;
        }
        // every container looked into: the lines asked of what the base holds, once, before the later lines
        if (!_afterLooksAsked) askAfterLooks(mod);
        // then the take, one line at a time; the loadout through, the later lines once, from the bag as it is now
        ToIntFunction<String> bag = _bag.get();
        while (true) {
            if (takeFromMemory(mod, bag, false, now)) return _take;
            if (_moreAsked || !askMore(mod)) break;
        }
        if (asItGoes && askAgain(mod, bag)) return null;
        _missing = BasePack.missing(_active, bag);
        _done = true;
        setDebugState("Packed");
        return null;
    }

    // (Tuning pack_dress_first, a fix of 25 Dec 2026, on) with a monster near and armour in the bag for an empty slot, the next chest
    // waits till it is on (BasePack.dressFirst). the buddy's mod puts it on, with no screen open: the pass went from chest to chest
    // and left it no time, and a buddy died with the whole set in the bag 47 s after its order (realfort-mobs38 run 22)
    private int _dressTicks;

    private boolean dressFirst(AltoClef mod) {
        if (adris.altoclef.util.helpers.Tuning.get("pack_dress_first", 0) <= 0 || _dressTicks >= BasePack.DRESS_TICKS) return false;
        var p = mod.getPlayer();
        java.util.Set<net.minecraft.world.entity.EquipmentSlot> bare = new java.util.HashSet<>();
        for (int i = 0; i < 36; i++) {
            net.minecraft.world.item.ItemStack st = p.getInventory().getItem(i);
            var e = st.get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
            if (e != null && e.slot().getType() == net.minecraft.world.entity.EquipmentSlot.Type.HUMANOID_ARMOR && st.isDamageableItem()
                    && !st.is(net.minecraft.world.item.Items.ELYTRA) && p.getItemBySlot(e.slot()).isEmpty()) bare.add(e.slot());
        }
        boolean near = !bare.isEmpty() && !p.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                p.getBoundingBox().inflate(BasePack.DRESS_NEAR), m -> m.isAlive() && m instanceof net.minecraft.world.entity.monster.Enemy
                        && !(m instanceof net.minecraft.world.entity.NeutralMob)).isEmpty();
        if (!BasePack.dressFirst(near, bare.size(), _dressTicks)) return false;
        if (_dressTicks++ == 0) Debug.logInternal("base pack: a monster near and " + bare.size() + " pieces of armour in the bag: on first (pack_dress_first)");
        return true;
    }

    // the next line the bag does not meet, from the nearest container with enough by the container memory (read: only those
    // looked into in this pass); false with none left to take
    private boolean takeFromMemory(AltoClef mod, ToIntFunction<String> bag, boolean read, long now) {
        while (true) {
            BasePack.Take t = BasePack.next(_active, bag, id -> cached(mod, id, read), _tried, freeSlots(mod));
            if (t == null) return false;
            Item item = item(t.id());
            BlockPos from = item == null ? null : source(mod, t.id(), t.count(), read);
            if (from == null) {
                _tried.add(BasePack.key(t.line(), t.id()));
                continue;
            }
            startTake(mod, from, t, item, Math.min(t.count(), countIn(mod, from, t.id())), false, now);
            return true;
        }
    }

    // (base_give_back) what this take brought, by the container it came from
    private void noteTake(AltoClef mod) {
        if (mod.getPlayer() == null) return;
        Map<GiveBackTask.Kind, Integer> now = GiveBackTask.bag(mod.getPlayer());
        GiveBackTask.took(_takeFrom, _takeBag, now);
        _takeBag = now;
    }

    // the later lines, once: true when there are some, taken from now on with the loadout's
    private boolean askMore(AltoClef mod) {
        _moreAsked = true;
        List<BasePack.Line> more = _more.get();
        boolean any = more != null && !more.isEmpty();
        if (any) _moreLines = List.copyOf(more);
        // (pack_more_first) the lines of what the base holds were held back for these: they come in now, after them
        boolean held = moreFirst() && !_lookedLines.isEmpty();
        if (!any && !held) return false;
        activate(mod, any ? more : List.of());
        return true;
    }

    // (Tuning pack_more_first, a fix of 1 Dec 2026, on) the later lines (the brew's makings) are taken before the lines of what
    // the base holds (the lava buckets of a cast at home), which wait till the later lines are asked. ten lava buckets take
    // ten slots: with the armour and the shield still in the bag the wart and the blaze powder found no room, the brew at home
    // was skipped ("no nether wart"), and the route traded gold for fire resistance for 30 to 47 minutes, out of time in 11
    // of 24 runs of the portal variant lava (box 2, 1 Dec 2026). the buckets now take what room is left
    static boolean moreFirst() {
        return adris.altoclef.util.helpers.Tuning.get("pack_more_first", 0) > 0;
    }

    // the lines taken, in their order: the loadout's, the later ones, those of what the base holds (with pack_more_first
    // only once the later lines were asked; off: the loadout's, those of what the base holds, the later ones). pure
    static List<BasePack.Line> order(List<BasePack.Line> lines, List<BasePack.Line> looked, List<BasePack.Line> more,
                                     boolean moreFirst, boolean moreAsked) {
        List<BasePack.Line> all = new ArrayList<>(lines);
        if (!moreFirst) {
            all.addAll(looked);
            all.addAll(more);
        } else {
            all.addAll(more);
            if (moreAsked) all.addAll(looked);
        }
        return List.copyOf(all);
    }

    // (base_portal_cast) the lines of what the base holds, once every container has been looked into
    private void askAfterLooks(AltoClef mod) {
        _afterLooksAsked = true;
        if (_afterLooks == null) return;
        List<BasePack.Line> lines = _afterLooks.apply(id -> cached(mod, id, false));
        if (lines == null || lines.isEmpty()) return;
        _lookedLines = List.copyOf(lines);
        activate(mod, lines);
    }

    // the lines taken from now on: the loadout's, those of what the base holds, the later ones
    private void activate(AltoClef mod, List<BasePack.Line> added) {
        _active = order(_lines, _lookedLines, _moreLines, moreFirst(), _moreAsked);
        protect(mod, added);
    }

    private void startTake(AltoClef mod, BlockPos from, BasePack.Take t, Item item, int n, boolean here, long now) {
        _takeFrom = from;
        _takeHere = here;
        _takeItem = item;
        _takeId = t.id();
        _takeKey = BasePack.key(t.line(), t.id());
        _takeBefore = _takeMax = inBag(mod, t.id(), item);
        _takeBag = GiveBackTask.bag(mod.getPlayer());
        _takeMovedAt = _takeBegan = now;
        _takeRan = new BasePack.WalkClock();
        _takeOpened = false;
        _takeGiveUps = InteractWithBlockTask.clicksGivenUp;
        _take = new PickupFromContainerTask(from, new ItemTarget(item, _takeBefore + n));
        // a potion of a kind: only stacks of that kind are taken and counted (BasePack.kind); (the costly things) with a kind
        // switched off, only stacks that may come: a piece of that kind stays in the chest, also beside one that may come
        boolean costly = Costly.any();
        if (BasePack.kind(BasePack.plain(t.id()))) {
            String kind = BasePack.plain(t.id());
            if (costly) _take.only(stack -> kind.equals(adris.altoclef.util.helpers.PotionHelper.kindKey(stack)) && Costly.keeps(stack));
            else _take.only(stack -> kind.equals(adris.altoclef.util.helpers.PotionHelper.kindKey(stack)));
        } else if (costly) {
            _take.only(Costly.KEEPS);
        }
        _take.fromWhereAPlayerStands();
        setDebugState("Taking " + _takeId + " from the base");
    }

    // the walk to the container gave up since the mark was taken (InteractWithBlockTask's count of give-ups and the last one's block)
    private static boolean walkGaveUp(BlockPos pos, int mark) {
        return InteractWithBlockTask.clicksGivenUp != mark && pos.equals(InteractWithBlockTask.givenUpAt);
    }

    // (pack_pass_again) with a line still short, the containers passed over are looked into once more, the nearest ones: one never
    // opened, or one that held some of what is short when it was read. false when there are none
    private boolean askAgain(AltoClef mod, ToIntFunction<String> bag) {
        if (_askedAgain || !BasePack.passAgain() || _passed.isEmpty()) return false;
        _askedAgain = true;
        boolean missing = !BasePack.missing(_active, bag).isEmpty();
        List<BlockPos> again = new ArrayList<>();
        for (BlockPos c : _passed) {
            boolean read = mod.getItemStorage().getContainerAtPosition(c).isPresent();
            boolean some = read && BasePack.next(_active, bag, id -> countIn(mod, c, id), Set.of(), freeSlots(mod)) != null;
            if (BasePack.worthAgain(missing, read, some)) again.add(c);
        }
        if (again.isEmpty()) return false;
        again.sort(java.util.Comparator.comparingDouble(c -> distance(mod, c)));
        if (again.size() > BasePack.AGAIN_MAX) again = again.subList(0, BasePack.AGAIN_MAX);
        for (BlockPos c : again) {
            _passed.remove(c);
            _looked.remove(c);
            _lookFails.remove(c);
        }
        Debug.logInternal("base pack: " + again.size() + " of the containers passed over once more, "
                + BasePack.missing(_active, bag).size() + " lines short (" + BasePack.AGAIN + ")");
        return true;
    }

    private static double distance(AltoClef mod, BlockPos pos) {
        return Math.sqrt(pos.distToCenterSqr(mod.getPlayer().position()));
    }

    private void passOver(BlockPos pos, String why) {
        if (_passed.add(pos)) Debug.logInternal("base pack: passed over the container at " + pos.toShortString() + " for the rest of the pass, " + why);
    }

    // what one container holds of it (an item id, or a potion of a kind, BasePack.kind), by the container memory's last look
    private static int countIn(AltoClef mod, BlockPos c, String id) {
        String plain = BasePack.plain(id);
        if (BasePack.kind(plain)) return mod.getItemStorage().getContainerAtPosition(c).map(cc -> cc.getKindCount(plain)).orElse(0);
        Item item = item(id);
        if (item == null) return 0;
        return mod.getItemStorage().getContainerAtPosition(c).map(cc -> cc.getItemCount(item)).orElse(0);
    }

    // what the bag holds of it: the item, or a potion of a kind (BasePack.kind); (the costly things) with a kind switched off,
    // only the stacks that may come, as the take counts them (PickupFromContainerTask.only)
    private static int inBag(AltoClef mod, String id, Item item) {
        String plain = BasePack.plain(id);
        if (Costly.any()) return keptInBag(mod, plain, item);
        if (BasePack.kind(plain)) return adris.altoclef.util.helpers.PotionHelper.countKind(mod.getPlayer(), plain);
        return mod.getItemStorage().getItemCountInventoryOnly(item);
    }

    // the player's 36 slots and the offhand, the stacks of the item (or the potion kind) that may come
    private static int keptInBag(AltoClef mod, String plain, Item item) {
        var p = mod.getPlayer();
        boolean kind = BasePack.kind(plain);
        int n = 0;
        for (int i = 0; i <= 36; i++) {
            net.minecraft.world.item.ItemStack st = i < 36 ? p.getInventory().getItem(i) : p.getOffhandItem();
            if (st.isEmpty() || !Costly.keeps(st)) continue;
            if (kind ? plain.equals(adris.altoclef.util.helpers.PotionHelper.kindKey(st)) : st.getItem() == item) n += st.getCount();
        }
        return n;
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        // a take cut short (a fight, the night's hole): what came out of the chest was taken all the same
        if (_take != null) noteTake(mod);
        closeContainer();
        mod.getBehaviour().pop();
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return _done;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof PackFromBaseTask t && t._containers.equals(_containers) && t._lines.equals(_lines);
    }

    @Override
    protected String toDebugString() {
        return "Packing from the base: " + _containers.size() + " containers, " + _lines.size() + " lines";
    }

    @Override
    protected String toHudString() {
        return "Packing from the base";
    }

    /** Item id to how many the pass took of it. */
    public Map<String, Integer> took() {
        return _took;
    }

    /** The lines the bag did not meet at the end, null before the end. */
    public List<String> missing() {
        return _missing;
    }

    /** The lines of the loadout (and the later ones once asked), for a pass cut short. */
    public List<BasePack.Line> lines() {
        return _active;
    }

    /** The containers looked into, and those passed over (after two failed looks; as it goes, also a walk given up or no opening in time). */
    public int looked() {
        return _read;
    }

    public int skipped() {
        return _passed.size();
    }

    // what the base's own containers hold of it, by the container memory's last look
    private int cached(AltoClef mod, String id, boolean read) {
        if (item(id) == null) return 0;
        int n = 0;
        for (BlockPos c : _containers) if (takesFrom(c, read)) n += countIn(mod, c, id);
        return n;
    }

    // a container to take from: not passed over, and (read) looked into in this pass
    private boolean takesFrom(BlockPos c, boolean read) {
        return !_passed.contains(c) && (!read || _looked.contains(c));
    }

    // the nearest base container with enough of it; failing that, the one with the most
    private BlockPos source(AltoClef mod, String id, int want, boolean read) {
        List<BlockPos> enough = new ArrayList<>();
        BlockPos most = null;
        int mostN = 0;
        for (BlockPos c : _containers) {
            if (!takesFrom(c, read)) continue;
            int n = countIn(mod, c, id);
            if (n >= want) enough.add(c);
            if (n > mostN) {
                mostN = n;
                most = c;
            }
        }
        BlockPos near = nearest(mod, enough);
        return near != null ? near : most;
    }

    private static BlockPos nearest(AltoClef mod, List<BlockPos> of) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos c : of) {
            double d = c.distToCenterSqr(mod.getPlayer().position());
            if (d < bd) {
                bd = d;
                best = c;
            }
        }
        return best;
    }

    private static int freeSlots(AltoClef mod) {
        var inv = mod.getPlayer().getInventory();
        int n = 0;
        for (int i = 0; i < 36; i++) if (inv.getItem(i).isEmpty()) n++;
        return n;
    }

    // the item of an id; of a potion of a kind (BasePack.kind) the potion item
    static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(BasePack.kindItem(id))).orElse(null);
    }

    // a chest screen left open would be read as the next container's by its take (AbstractDoToStorageContainerTask goes by the
    // open screen's kind, not its place)
    static void closeContainer() {
        var p = Minecraft.getInstance().player;
        if (p != null && p.containerMenu != p.inventoryMenu) StorageHelper.closeScreen();
    }

    // a chest menu with its own slots on top of the 36 player ones: the contents have somewhere to land
    static boolean menuHasContainerSlots() {
        var p = Minecraft.getInstance().player;
        AbstractContainerMenu menu = p == null ? null : p.containerMenu;
        return menu instanceof ChestMenu && menu.slots.size() > 36;
    }

    /**
     * One look into a container: opened, held open until the contents have come (a fresh screen is empty for a tick or more,
     * EmptyWatch), so the container memory has read them, and closed again.
     */
    private static final class Look extends AbstractDoToStorageContainerTask {
        private final BlockPos _pos;
        private final EmptyWatch _settle = new EmptyWatch();
        private boolean _seen;

        Look(BlockPos pos) {
            _pos = pos;
            // opened from where a player stands, never from on top of it (base_open_any_side)
            fromWhereAPlayerStands();
        }

        BlockPos pos() {
            return _pos;
        }

        @Override
        protected Optional<BlockPos> getContainerTarget() {
            return Optional.of(_pos);
        }

        @Override
        protected Task onContainerOpenSubtask(AltoClef mod, ContainerCache containerCache) {
            setDebugState("Reading the container");
            if (!_seen && _settle.tick(menuHasContainerSlots(), false)) {
                _seen = true;
                StorageHelper.closeScreen();
            }
            return null;
        }

        @Override
        public boolean isFinished(AltoClef mod) {
            return _seen;
        }

        @Override
        protected boolean isEqual(Task other) {
            return other instanceof Look l && l._pos.equals(_pos);
        }

        @Override
        protected String toDebugString() {
            return "Looking into the container at " + _pos.toShortString();
        }

        @Override
        protected String toHudString() {
            return "Looking into a chest";
        }
    }
}
