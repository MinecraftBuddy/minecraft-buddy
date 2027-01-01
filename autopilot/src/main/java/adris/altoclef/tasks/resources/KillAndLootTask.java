package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.entity.KillEntitiesTask;
import adris.altoclef.tasks.movement.TimeoutWanderTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.ui.HudText;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.DropExpect;
import adris.altoclef.util.helpers.DropWatch;
import adris.altoclef.util.helpers.WorldHelper;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.Optional;

public class KillAndLootTask extends ResourceTask {

    private final Class<?> _toKill;

    private final KillEntitiesTask _killTask;
    // -1 = any of the class. otherwise this one animal, and part of isEqual so a new target is a new task (the runner
    // keeps the old object when they compare equal, and the old one would still be chasing the wrong pig)
    private final int _onlyId;

    // the kill we are watching for (see DropExpect). the mob we last saw alive and close, and where it died once it did
    private static final double WATCH_RANGE = 8;
    private static final double DROP_RADIUS = 10;
    // a drop lying around its death spot counts as "still collecting" for this long, then it is the plan's problem
    private static final int COLLECT_TICKS = 100;
    private final DropExpect _expect = new DropExpect();
    private Entity _watched;
    private Vec3 _diedAt;
    private int _diedTick;
    // (hunt_under_sea) when its line was last said
    private static final int SEA_SAID_TICKS = 600;
    private int _seaSaid = -SEA_SAID_TICKS;

    public KillAndLootTask(Class<?> toKill, Predicate<Entity> shouldKill, ItemTarget... itemTargets) {
        super(itemTargets.clone());
        _toKill = toKill;
        _onlyId = -1;
        _killTask = new KillEntitiesTask(shouldKill.and(KillAndLootTask::givesLoot), _toKill);
    }

    // shouldKill is also asked about the one we are already chasing, so a target that wanders somewhere bad is dropped
    public KillAndLootTask(Class<?> toKill, Predicate<Entity> shouldKill, boolean dropWhenFalse, ItemTarget... itemTargets) {
        super(itemTargets.clone());
        _toKill = toKill;
        _onlyId = -1;
        Predicate<Entity> kill = shouldKill.and(KillAndLootTask::givesLoot);
        _killTask = dropWhenFalse ? new KillEntitiesTask(kill, kill, _toKill) : new KillEntitiesTask(kill, _toKill);
    }

    // picking and keeping can differ (a looser line for the one we are already on, so a target on the edge does not flip)
    public KillAndLootTask(Class<?> toKill, Predicate<Entity> shouldKill, Predicate<Entity> keepChasing, ItemTarget... itemTargets) {
        super(itemTargets.clone());
        _toKill = toKill;
        _onlyId = -1;
        _killTask = new KillEntitiesTask(shouldKill.and(KillAndLootTask::givesLoot), keepChasing, _toKill);
    }

    // this animal and no other
    public KillAndLootTask(Entity target, ItemTarget... itemTargets) {
        super(itemTargets.clone());
        _toKill = target.getClass();
        _onlyId = target.getId();
        int id = _onlyId;
        _killTask = new KillEntitiesTask(entity -> entity.getId() == id, _toKill);
    }

    public KillAndLootTask(Class<?> toKill, ItemTarget... itemTargets) {
        super(itemTargets.clone());
        _toKill = toKill;
        _onlyId = -1;
        _killTask = adris.altoclef.tasks.entity.FishHuntTask.hunts(_toKill) ? new KillEntitiesTask(this::fishAllowed, this::fishAllowed, _toKill)
                : new KillEntitiesTask(KillAndLootTask::givesLoot, _toKill);
    }

    // (Tuning loot_no_baby, a fault fix of 29 Dec 2026, on) a young animal drops nothing (LivingEntity.shouldDropLoot), and in a fresh
    // group of rabbits all but the first are young: an order for 16 hides had 2 after twelve kills (realfort-herkans5 run 8). Slimes
    // and magma cubes are of this class too but never young; a baby zombie does drop and is not of it
    static boolean givesLoot(Entity entity) {
        // (hunt_under_sea) nor one in a cave under the sea bed, which no way leads to
        return !adris.altoclef.util.helpers.UnderSea.skips(entity, net.minecraft.client.Minecraft.getInstance().player) && dropsSomething(entity);
    }

    private static boolean dropsSomething(Entity entity) {
        return !youngWithoutLoot(entity instanceof net.minecraft.world.entity.AgeableMob,
                entity instanceof net.minecraft.world.entity.LivingEntity living && living.isBaby(),
                adris.altoclef.util.helpers.Tuning.get("loot_no_baby", 0) > 0);
    }

    static boolean youngWithoutLoot(boolean ageable, boolean baby, boolean on) {
        return on && ageable && baby;
    }

    // one of the kind in sight counts as found: a given animal always, else one that drops something
    private boolean huntable(Entity entity) {
        return _onlyId >= 0 || givesLoot(entity);
    }

    // the id of the one the kill walk is after right now, -1 for none. a dead or unloaded one is none: the kill walk only lets
    // go of it on its own tick, and with nothing left to kill we wander instead of ticking it, so the corpse stays "pursued"
    public int pursuingId() {
        Entity target = _killTask.pursuing();
        return pursuedId(target != null, target != null && target.isAlive(), target == null ? -1 : target.getId());
    }

    static int pursuedId(boolean exists, boolean alive, int id) {
        return exists && alive ? id : -1;
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return _fishHunt != null && _fishHunt.holds(mod);
    }

    // (Tuning fish_swim, off) the swim after salmon and cod of this hunt, made at its first use
    private adris.altoclef.tasks.entity.FishHuntTask _fishHunt;

    // (fish_shun_walk, a fault fix of 23 Dec 2026, on) the walk goes to no fish the swim left for a drowned's trident: from the bank,
    // the drowned 14 off, it went back to the same salmon every few seconds, twelve tridents in three minutes (realfort-drietand.B
    // run 1)
    private boolean fishAllowed(Entity fish) {
        return _fishHunt == null || !_fishHunt.shuns(fish);
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        _expect.clear();
        _watched = null;
        _diedAt = null;
    }

    // the mob we are after dying near us is the cue to stand still for its loot. ResourceTask picks a drop up before this
    // runs, so all this decides is what we do in the gap before the item exists: used to be the wander below, and the
    // plan above switching to the next cow / a carrot, with the beef still on its way
    private void noteDeath(AltoClef mod) {
        Entity mob = _watched;
        if (mob != null && !mob.isAlive()) {
            _watched = null;
            _diedAt = mob.position();
            _diedTick = WorldHelper.getTicks();
            _expect.expectKill(_diedTick);
        }
        if (_watched == null) {
            Entity next = null;
            if (_onlyId >= 0) {
                next = mod.getWorld().getEntity(_onlyId);
            } else {
                Optional<Entity> closest = mod.getEntityTracker().getClosestEntity(KillAndLootTask::givesLoot, _toKill);
                next = closest.orElse(null);
            }
            if (next != null && next.isAlive() && next.distanceTo(mod.getPlayer()) <= WATCH_RANGE) {
                _watched = next;
            }
        } else if (_watched.distanceTo(mod.getPlayer()) > WATCH_RANGE) {
            // wandered off. a mob that vanishes out there is not a kill of ours
            _watched = null;
        }
    }

    // the plan above asks this before it throws the hunt away for "the animal died": the loot of the kill is the job now
    public boolean awaitingDrop(AltoClef mod) {
        noteDeath(mod);
        if (_expect.isLive(WorldHelper.getTicks())) {
            return true;
        }
        return _diedAt != null && WorldHelper.getTicks() - _diedTick < COLLECT_TICKS && !isFinished(mod)
                && DropWatch.seen(mod, _diedAt, DROP_RADIUS, _itemTargets);
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        noteDeath(mod);
        if (_expect.isLive() && _expect.hold(WorldHelper.getTicks(), DropWatch.anyNear(mod, _diedAt, DROP_RADIUS))) {
            setDebugState("Waiting for the loot to show up");
            return null;
        }
        boolean chase = mod.getEntityTracker().entityFound(this::huntable, _toKill) && slimeChaseWanted(mod);
        if (!chase && _onlyId < 0 && WorldHelper.getTicks() - _seaSaid >= SEA_SAID_TICKS
                && mod.getEntityTracker().entityFound(KillAndLootTask::dropsSomething, _toKill)) {
            _seaSaid = WorldHelper.getTicks();
            adris.altoclef.Debug.logInternal("hunt: each " + _toKill.getSimpleName() + " in view is in a cave under the sea bed, the search goes on (hunt_under_sea)");
        }
        slimeDryTick(mod, chase);
        if (mobSearchTick(mod, chase)) {
            setDebugState("Given up: no " + adris.altoclef.util.helpers.MobSearch.kindName(_toKill) + " in sight, the order ends");
            return null;
        }
        if (_onlyId < 0 && adris.altoclef.tasks.entity.FishHuntTask.hunts(_toKill) && adris.altoclef.util.helpers.FishSwim.on()) {
            if (_fishHunt == null) _fishHunt = new adris.altoclef.tasks.entity.FishHuntTask(_toKill, _itemTargets);
            if (_fishHunt.takes(mod)) {
                setDebugState("Hunting " + _toKill.getSimpleName() + " by swimming");
                return _fishHunt;
            }
        }
        if (chase && _fishHunt != null && !mod.getEntityTracker().entityFound(this::fishAllowed, _toKill)) chase = false;
        if (!chase) {
            if (isInWrongDimension(mod)) {
                setDebugState("Going to correct dimension.");
                return getToCorrectDimensionTask(mod);
            }
            // (Tuning slime_post, off: test slijmpost) first a post by a slime chunk seen earlier in the run, see SlimePost
            Task post = slimePost(mod);
            if (post != null) {
                setDebugState(post instanceof adris.altoclef.tasks.movement.IdleTask
                        ? "Standing at the slime post for a slime within " + (int) adris.altoclef.util.helpers.Tuning.get("slime_chase_near", 0)
                        : "Going to the slime post by a slime seen earlier");
                return post;
            }
            Task dig = slimeDig(mod);
            if (dig != null) {
                setDebugState("Searching for slimes below y 40: a branch mine at y " + slimeDigHeight(slimeDigOwnOn(), adris.altoclef.util.helpers.Tuning.get("gold_mine_y", SLIME_DIG_Y)));
                return dig;
            }
            setDebugState("Searching for mob...");
            // (fish_swim) cod with no sea in view: the wander's rings and the flight's line are for the sea's shore (BiomeWant.FISH)
            // (surface_wander) and on the surface: under a mountain the flight to the shore waited for open sky until the time was up,
            // four fish orders from one base on a frozen sea without a cod (realfort-oeverdraai-proef run 2)
            if (_toKill == net.minecraft.world.entity.animal.fish.Cod.class && mod.getWorld() != null) {
                adris.altoclef.util.helpers.BiomeWant.wander(new String[]{"cod"}, mod.getWorld().getGameTime());
                adris.altoclef.util.helpers.SurfaceWant.wanderFish("cod", mod.getWorld().getGameTime());
            }
            if (_onlyId < 0 && mod.getWorld() != null)
                adris.altoclef.util.helpers.SurfaceWant.wanderAnimal(_toKill, mod.getWorld().getGameTime());
            if (mod.getWorld() != null) adris.altoclef.util.helpers.WardenSpot.wander("mob", mod.getWorld().getGameTime());
            return new TimeoutWanderTask();
        }
        // We found the mob!
        // (Tuning creeper_bow_hunt, on) a creeper's drop with a bow and arrows in the bag: the bow hunt, not the sword's chase,
        // which CreeperStep's step from 4 never lets reach the sword's 3 (CreeperBowHunt). no bow or no arrows: the chase as before
        if (bowHuntWanted(_toKill == net.minecraft.world.entity.monster.Creeper.class, _onlyId, adris.altoclef.util.helpers.CreeperBowHunt.on(),
                adris.altoclef.tasks.entity.ForcedBowTask.canShoot(mod))) {
            if (_bowHunt == null) _bowHunt = new adris.altoclef.tasks.entity.CreeperBowHuntTask();
            return _bowHunt;
        }
        // (creeper_hunt_giveup, on) the sword's chase of any creeper keeps the order's tally: its blasts and its minutes without
        // a gunpowder give the order up alive, as the bow hunt's do (CreeperBowHuntTask.watch counts them)
        if (_toKill == net.minecraft.world.entity.monster.Creeper.class && _onlyId < 0 && adris.altoclef.util.helpers.CreeperBowHunt.giveUpOn()
                && mod.getWorld() != null) {
            adris.altoclef.util.helpers.CreeperBowHunt.Tally tally = adris.altoclef.util.helpers.CreeperBowHunt.ORDER;
            if (tally.hunted(mod.getWorld().getGameTime())) {
                adris.altoclef.Debug.logInternal(adris.altoclef.util.helpers.CreeperBowHunt.line(
                        WorldHelper.getCurrentDimension().name().toLowerCase(java.util.Locale.ROOT), "begins with the sword: "
                        + mod.getItemStorage().getItemCount(net.minecraft.world.item.Items.GUNPOWDER) + " gunpowder ("
                        + adris.altoclef.util.helpers.CreeperBowHunt.GIVE_UP_SWITCH + ")"));
            }
            if (tally.gaveUp()) {
                setDebugState("Given up: the order ends");
                return null;
            }
        }
        // the hunt says so itself: without it the label of the last pickup or loot wait stood through the chases after it, and
        // the live watch read a run chasing squids as one waiting for loot (wide3 r52)
        setDebugState("Hunting " + _toKill.getSimpleName());
        return _killTask;
    }

    // (creeper_bow_hunt) the hunt of this task, made at its first use
    private adris.altoclef.tasks.entity.CreeperBowHuntTask _bowHunt;

    // (creeper_bow_hunt) the bow hunt for a hunt of any creeper (not one given animal), with the switch on and a bow and arrows
    static boolean bowHuntWanted(boolean creepers, int onlyId, boolean on, boolean canShoot) {
        return creepers && onlyId < 0 && on && canShoot;
    }

    // (slime_hunt_giveup) a tick of the overworld's slime hunt on the order's dry clock (SlimeHunt): a slime the chase holds, or a
    // ball gained, starts it again. The buddy reads the clock and gives a slime ball order up at its limit
    private void slimeDryTick(AltoClef mod, boolean chase) {
        if (_toKill != net.minecraft.world.entity.monster.cubemob.Slime.class || _onlyId >= 0 || mod.getWorld() == null
                || WorldHelper.getCurrentDimension() != baritone.api.utils.Dimension.OVERWORLD) {
            return;
        }
        long dry = adris.altoclef.util.helpers.SlimeHunt.ORDER.dry();
        if (adris.altoclef.util.helpers.SlimeHunt.ORDER.tick(mod.getWorld().getGameTime(), chase,
                mod.getItemStorage().getItemCount(net.minecraft.world.item.Items.SLIME_BALL))) {
            adris.altoclef.Debug.logInternal("slime hunt: " + adris.altoclef.util.helpers.SlimeHunt.giveUpWhy(
                    adris.altoclef.util.helpers.SlimeHunt.ORDER.dry()) + " (" + adris.altoclef.util.helpers.SlimeHunt.SWITCH + ")");
        } else if (dry >= 1200 && adris.altoclef.util.helpers.SlimeHunt.ORDER.dry() == 0) {
            adris.altoclef.Debug.logInternal("slime hunt: the dry clock starts again after " + dry / 20 + " s ("
                    + adris.altoclef.util.helpers.SlimeHunt.SWITCH + ")");
        }
    }

    // (mob_search_giveup, on) a tick of the animal search on the order's dry clock (MobSearch): one of the kind in sight starts it
    // again. True once the clock stands at its limit: the search stops there, and the buddy reads the clock and gives the order up
    private boolean mobSearchTick(AltoClef mod, boolean seen) {
        if (mod.getWorld() == null || !adris.altoclef.util.helpers.MobSearch.on()
                || !adris.altoclef.util.helpers.MobSearch.counts(_toKill, _onlyId,
                        WorldHelper.getCurrentDimension() == baritone.api.utils.Dimension.OVERWORLD)) {
            return false;
        }
        adris.altoclef.util.helpers.MobSearch.Order search = adris.altoclef.util.helpers.MobSearch.ORDER;
        String kind = adris.altoclef.util.helpers.MobSearch.kindName(_toKill);
        long limit = adris.altoclef.util.helpers.MobSearch.limitTicks();
        long said = search.tick(mod.getWorld().getGameTime(), seen, kind, limit);
        if (said >= 0) {
            adris.altoclef.Debug.logInternal("mob search: a " + kind + " in sight after " + said / 20 + " s of the search ("
                    + adris.altoclef.util.helpers.MobSearch.SWITCH + ")");
        } else if (said == -2) {
            adris.altoclef.Debug.logInternal("mob search: " + adris.altoclef.util.helpers.MobSearch.giveUpWhy(search.dry(), limit, kind)
                    + " (" + adris.altoclef.util.helpers.MobSearch.SWITCH + ")");
        }
        return !seen && search.dry() >= limit;
    }

    // slimes of the overworld live in slime chunks below y 40 (a swamp's at night never came: 243 of 270 slimes seen in the
    // overworld runs were in a slime chunk, none in a swamp, 12 Nov 2026), and the buddy has no seed to know the chunks. the
    // wander above walked the ground for up to a kilometre and spent 0-10% of its time below y 40 (bal2: the ball in 13 of
    // 30, 8 stalls at 40 min, 9 deaths to the night's mobs). so down a staircase and a branch mine at the gold phase's height
    // (Tuning gold_mine_y; 8, above the deep dark, without it), as the gold phase does: the tunnel crosses chunk after chunk
    // under y 40, and its gold is kit
    static final int SLIME_DIG_Y = 8;

    private Task slimeDig(AltoClef mod) {
        if (!slimeDigWanted(_toKill, adris.altoclef.util.helpers.Tuning.get("slime_dig", 0) > 0,
                baritone.Baritone.settings().legitMine.value,
                WorldHelper.getCurrentDimension() == baritone.api.utils.Dimension.OVERWORLD)) {
            return null;
        }
        // (slime_dig_keep, a fix of 18 Nov 2026, on) one mine for the whole hunt, not a new one after each chase: an
        // unreachable slime flipped the chase and the mine about once a second, and each new mine forgot the tunnel it was
        // in (BranchMineTask's _tunnelUntil) and began "a new mine" in the same cave, 23-46 starts a minute (look 118). a
        // stopped task starts again with its own state (Task.tick calls onStart anew)
        if (_slimeMine != null && slimeDigKeepOn()) {
            return _slimeMine;
        }
        // (built here, not as a static field: the blocks need the game's registries, which a unit test of this class has not)
        // (at the gold phase's own height, Tuning gold_mine_y, since 12 Nov 2026: the gold and the slime ball are fetched in
        // one stretch under the ground at the end of M3, so the slime dig goes on in the gold mine's level instead of
        // climbing to 8 for a mine of its own; the gold mine's sculk guards hold there as well)
        _slimeMine = new adris.altoclef.tasks.movement.BranchMineTask(new net.minecraft.world.level.block.Block[]{
                net.minecraft.world.level.block.Blocks.GOLD_ORE, net.minecraft.world.level.block.Blocks.DEEPSLATE_GOLD_ORE},
                slimeDigHeight(slimeDigOwnOn(), adris.altoclef.util.helpers.Tuning.get("gold_mine_y", SLIME_DIG_Y)), true);
        return _slimeMine;
    }

    // (slime_dig_keep) the hunt's one mine, made at its first dig
    private adris.altoclef.tasks.movement.BranchMineTask _slimeMine;

    // (Tuning slime_post, off) the post of this hunt (null till chosen), its walk, when it was chosen and reached (-1 not yet),
    // and done once given up or used up: then the mine as before
    private int[] _post;
    private Task _postWalk;
    private final Task _postStand = new adris.altoclef.tasks.movement.IdleTask();
    private int _postBegun, _postAt = -1;
    private boolean _postDone;

    private Task slimePost(AltoClef mod) {
        if (_postDone || !adris.altoclef.util.helpers.SlimePost.on() || _toKill != net.minecraft.world.entity.monster.cubemob.Slime.class
                || _onlyId >= 0 || WorldHelper.getCurrentDimension() != baritone.api.utils.Dimension.OVERWORLD) {
            return null;
        }
        var me = mod.getPlayer();
        int now = WorldHelper.getTicks();
        if (_post == null) {
            int[] seen = adris.altoclef.util.helpers.SlimePost.nearest(me.getX(), me.getZ());
            if (seen == null) {
                _postDone = true;
                adris.altoclef.Debug.logInternal("slime post: no slime seen below y " + adris.altoclef.util.helpers.SlimePost.BELOW_Y
                        + " within " + (int) adris.altoclef.util.helpers.SlimePost.REACH + " earlier in the run, the mine (slime_post)");
                return null;
            }
            _post = adris.altoclef.util.helpers.SlimePost.post(seen, me.getX(), me.getZ());
            _postWalk = new adris.altoclef.tasks.movement.GetToBlockTask(new net.minecraft.core.BlockPos(_post[0], _post[1], _post[2]), false);
            _postBegun = now;
            adris.altoclef.Debug.logInternal("slime post: a slime was seen at " + seen[0] + " " + seen[1] + " " + seen[2] + ", the post at "
                    + _post[0] + " " + _post[1] + " " + _post[2] + " (slime_post)");
        }
        boolean there = Math.hypot(me.getX() - (_post[0] + 0.5), me.getZ() - (_post[2] + 0.5)) <= 1.5 && Math.abs(me.getY() - _post[1]) <= 1.5;
        if (there && _postAt < 0) {
            _postAt = now;
            adris.altoclef.Debug.logInternal("slime post: at the post after " + (now - _postBegun) / 20 + " s, standing at most "
                    + adris.altoclef.util.helpers.SlimePost.STAND_TICKS / 1200 + " min (slime_post)");
        }
        if (_postAt < 0 && now - _postBegun > adris.altoclef.util.helpers.SlimePost.WALK_TICKS) {
            _postDone = true;
            adris.altoclef.Debug.logInternal("slime post: not reached in " + adris.altoclef.util.helpers.SlimePost.WALK_TICKS / 1200 + " min, the mine (slime_post)");
            return null;
        }
        if (_postAt >= 0 && now - _postAt > adris.altoclef.util.helpers.SlimePost.STAND_TICKS) {
            _postDone = true;
            adris.altoclef.Debug.logInternal("slime post: " + adris.altoclef.util.helpers.SlimePost.STAND_TICKS / 1200 + " min at the post with no slime in chase range, the mine (slime_post)");
            return null;
        }
        // (once reached, a step off it by a fight or a hop is walked back)
        return there ? _postStand : _postWalk;
    }

    // (Tuning slime_chase_near, a fix of 20 Nov 2026, on at 48 blocks) with the slime mine as the other choice, the chase takes
    // the wheel for a slime within that many blocks, keeps it while one is within a third more, and for CHASE_HOLD_TICKS after
    // the last such sight; a farther one, or only a banned one, leaves the mine digging. the client lists slimes out to about
    // 120 blocks, and one hopping across that edge flipped the chase and the mine every 1 to 4 s for minutes with the buddy
    // never closing in (heel, 19-20 Nov: 6 of 12 slime stalls; a lava ban left the chase wandering till the slime left the list)
    static final int CHASE_HOLD_TICKS = 100;
    private boolean _chasing;
    private int _chaseSeenTick = Integer.MIN_VALUE / 2;

    private boolean slimeChaseWanted(AltoClef mod) {
        double near = adris.altoclef.util.helpers.Tuning.get("slime_chase_near", 0);
        if (near <= 0 || _toKill != net.minecraft.world.entity.monster.cubemob.Slime.class || _onlyId >= 0
                || WorldHelper.getCurrentDimension() != baritone.api.utils.Dimension.OVERWORLD || slimeDig(mod) == null) {
            return true;
        }
        // (the closest one not banned: a slime banned for lava by it is none here)
        Optional<Entity> closest = mod.getEntityTracker().getClosestEntity(_toKill);
        double dist = closest.map(e -> slimeChaseFlatOn() ? chaseDistance(e.getX() - mod.getPlayer().getX(), e.getY() - mod.getPlayer().getY(),
                e.getZ() - mod.getPlayer().getZ(), chaseDy(slimeChaseDeepOn(), e.getY())) : (double) e.distanceTo(mod.getPlayer())).orElse(Double.MAX_VALUE);
        double dy = closest.map(e -> e.getY() - mod.getPlayer().getY()).orElse(0.0);
        int now = WorldHelper.getTicks();
        boolean was = _chasing;
        _chasing = slimeChase(was, dist, near, now, _chaseSeenTick);
        if (dist <= (was ? near * 4 / 3 : near)) _chaseSeenTick = now;
        if (_chasing != was) {
            adris.altoclef.Debug.logInternal(_chasing
                    ? String.format(java.util.Locale.ROOT, "slime hunt: a slime %.0f blocks off, %.0f up, the chase%s", dist, dy,
                            Math.abs(dy) > CHASE_DY ? " (slime_chase_deep)" : "")
                    : "slime hunt: no slime within " + (int) (near * 4 / 3) + " blocks for " + CHASE_HOLD_TICKS / 20 + " s, the mine again");
        }
        return _chasing;
    }

    // (Tuning slime_chase_flat, a fix of 20 Nov 2026, on) the chase's distance is the one across, with a slime more than
    // CHASE_DY above or below out of it: the server sends a slime to the client by the distance across (ChunkMap's tracking),
    // so the slimes the mine sees are mostly far above or below, and one 45 across and 35 above (58 in 3D) was left to the
    // mine (heel-82-mc1)
    static final double CHASE_DY = 40;

    static boolean slimeChaseFlatOn() {
        return adris.altoclef.util.helpers.Tuning.get("slime_chase_flat", 0) > 0;
    }

    static double chaseDistance(double dx, double dy, double dz) {
        return chaseDistance(dx, dy, dz, CHASE_DY);
    }

    static double chaseDistance(double dx, double dy, double dz, double maxDy) {
        return Math.abs(dy) > maxDy ? Double.MAX_VALUE : Math.sqrt(dx * dx + dz * dz);
    }

    // (Tuning slime_chase_deep, off: test the critic's step of 30 Nov 2026 21:40) a slime below SLIME_CHUNK_Y is chased up to
    // CHASE_DY_DEEP above or below, not CHASE_DY: two read stalls left a slime 48 and 50 above the tunnel alone, and a slime
    // within 32 of a player never despawns (Mob.checkDespawn resets noActionTime), so the chase only has to get within 32;
    // a big slime is about 9 balls, the whole order. a swamp's slime on the surface (y 51-69, at night) stays at CHASE_DY
    static final double CHASE_DY_DEEP = 64;
    static final double SLIME_CHUNK_Y = 40;

    static boolean slimeChaseDeepOn() {
        return adris.altoclef.util.helpers.Tuning.get("slime_chase_deep", 0) > 0;
    }

    static double chaseDy(boolean deep, double slimeY) {
        return deep && slimeY < SLIME_CHUNK_Y ? CHASE_DY_DEEP : CHASE_DY;
    }

    // (slime_chase_near) the chase wanted now: a slime within near, or within a third more while chasing, or the chase began
    // and the last such sight is under CHASE_HOLD_TICKS old
    static boolean slimeChase(boolean chasing, double dist, double near, int now, int seenTick) {
        if (dist <= (chasing ? near * 4 / 3 : near)) return true;
        return chasing && now - seenTick < CHASE_HOLD_TICKS && now >= seenTick;
    }

    static boolean slimeDigKeepOn() {
        return adris.altoclef.util.helpers.Tuning.get("slime_dig_keep", 0) > 0;
    }

    // the slime dig's height: the gold mine's, rounded to a block
    static int slimeDigY(double goldMineY) {
        return (int) Math.round(goldMineY);
    }

    // (Tuning slime_dig_own, off: test slijmhoogte, the critic's simpler way of 30 Nov 2026) the slime dig at SLIME_OWN_Y, not
    // at the gold mine's -17. the gold and the slime ball were fetched in one stretch in the bare start (12 Nov); from a stocked
    // base that reason is gone. at 10 the rock is stone (half the digging time of deepslate) and the chase's 40 blocks up and
    // down (CHASE_DY) reach from -30 to 50, where the band's dry caves are: a stalled order saw a slime at y 33, 50 above its
    // tunnel at -17, and passed it over. a 1x2 tunnel spawns no slime at all (the spawn needs a free 2.08 x 2.08 box), so the
    // dig is for finding caves and sightings, not for slimes in the tunnel
    static final int SLIME_OWN_Y = 10;

    static boolean slimeDigOwnOn() {
        return adris.altoclef.util.helpers.Tuning.get("slime_dig_own", 0) > 0;
    }

    static int slimeDigHeight(boolean own, double goldMineY) {
        return own ? SLIME_OWN_Y : slimeDigY(goldMineY);
    }

    // the branch mine with ores hidden from the client (legitMine), as the gold phase's; with them shown it would be x-ray
    static boolean slimeDigWanted(Class<?> toKill, boolean on, boolean legitMine, boolean overworld) {
        return on && legitMine && overworld && toKill == net.minecraft.world.entity.monster.cubemob.Slime.class;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {

    }

    // the kill is not done until its loot is: no finishing in the gap between the mob dying and the drop showing up
    @Override
    public boolean isFinished(AltoClef mod) {
        return super.isFinished(mod) && !_expect.isLive(WorldHelper.getTicks());
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        if (other instanceof KillAndLootTask task) {
            return task._toKill.equals(_toKill) && task._onlyId == _onlyId;
        }
        return false;
    }

    @Override
    protected String toHudString() {
        return "Hunting " + HudText.plural(HudText.entityClass(_toKill)) + " for " + HudText.some(_itemTargets);
    }

    @Override
    protected String toDebugStringName() {
        return "Collect items from " + _toKill.toGenericString();
    }
}
