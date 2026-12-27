package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.movement.CreeperStepTask;
import adris.altoclef.tasks.movement.CustomBaritoneGoalTask;
import adris.altoclef.tasks.movement.GetToEntityTask;
import adris.altoclef.tasks.movement.TimeoutWanderTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.CreeperBowHunt;
import adris.altoclef.util.helpers.CreeperBowHunt.Act;
import adris.altoclef.util.helpers.CreeperBowHunt.Cell;
import adris.altoclef.util.helpers.CreeperBowHunt.End;
import adris.altoclef.util.helpers.CreeperBowHunt.Engagement;
import adris.altoclef.util.helpers.CreeperBowHunt.Plan;
import adris.altoclef.util.helpers.CreeperBowHunt.Seen;
import adris.altoclef.util.helpers.CreeperBowHunt.Tally;
import adris.altoclef.util.helpers.GameClock;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalComposite;
import baritone.api.pathing.path.IPathExecutor;
import baritone.api.utils.BetterBlockPos;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

// (Tuning creeper_bow_hunt, on) the creeper hunt with the bow, played tick by tick from CreeperBowHunt.plan: out of a lit
// creeper's 7 and a step back from one nearer than 6 by the step's own walk (CreeperStepTask), the bow (ForcedBowTask: turned by
// the combat aim a few degrees a tick, drawn and let go at the start of the tick, never through a block, and here never through
// another body), a walk up to one out of bow range that stops before its path comes within 5 of any creeper, and a stand while
// one within 12 comes into view. KillAndLootTask hands a creeper's drop to it with a bow and arrows in the bag. watch, every
// client tick, keeps the order's tally (CreeperBowHunt.ORDER) and writes a line per creeper engaged and how it ended
public class CreeperBowHuntTask extends Task {
    private ForcedBowTask _bow;
    private CreeperStepTask _step;
    private int _stepFrom = -1;
    private GetToEntityTask _walk;
    private int _walkTo = -1;
    private final TimeoutWanderTask _wander = new TimeoutWanderTask();
    // the step back under way (-1 none) and since when; one that ran out of time leaves the creeper "cornered": no new step back
    // from it for BACK_MAX_TICKS, and a draw at it may begin down to the step's trigger
    private int _backing = -1;
    private long _backSince;
    private int _cornered = -1;
    private long _corneredUntil;
    // the last tick the bow's creeper had a line, for a short loss of it (the draw is held, ForcedBowTask)
    private long _targetLineAt = Long.MIN_VALUE;
    // a creeper within APPROACH with no line, waited for since; a walk stopped by a creeper by its path, for whom, since, and when
    // the next walk may begin; creepers set aside from the walk: id -> until
    private int _waitFor = -1;
    private long _waitSince;
    private int _blockedFor = -1;
    private long _blockedSince;
    private long _walkAgainAt = Long.MIN_VALUE;
    private final Map<Integer, Long> _aside = new HashMap<>();
    // the lines said once per creeper (a leave, a step back, a blocked walk)
    private int _saidLeave = -1, _saidBack = -1, _saidBlocked = -1;

    // a draw under way at a creeper whose line was lost this short a while ago is held, not thrown away
    static final long LINE_GRACE = 30;

    @Override
    protected void onStart(AltoClef mod) {
        _backing = -1;
        _waitFor = -1;
        _blockedFor = -1;
        _walkAgainAt = Long.MIN_VALUE;
    }

    @Override
    protected Task onTick(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        if (player == null || mod.getWorld() == null) return null;
        long now = mod.getWorld().getGameTime();
        Tally tally = CreeperBowHunt.ORDER;
        if (tally.hunted(now)) {
            log(String.format(Locale.ROOT, "begins with the bow: %d arrows, %d gunpowder (%s)", arrows(mod),
                    mod.getItemStorage().getItemCount(Items.GUNPOWDER), CreeperBowHunt.SWITCH));
        }
        if (tally.gaveUp()) {
            setDebugState("Given up: the order ends");
            return null;
        }
        Vec3 eye = player.getEyePosition();
        List<Seen> seen = new ArrayList<>();
        Map<Integer, Creeper> byId = new HashMap<>();
        boolean drainingNear = false;
        boolean seekOn = CreeperBowHunt.lineSeekOn();
        List<Creeper> belowNow = new ArrayList<>();
        try {
            for (Creeper c : mod.getEntityTracker().getTrackedEntities(Creeper.class)) {
                if (!c.isAlive()) continue;
                double d = c.distanceTo(player);
                boolean lit = lit(c);
                boolean fusing = lit || c.getSwelling(1) > 0.001f;
                boolean line = d <= CreeperBowHunt.SCAN && line(mod, eye, c);
                boolean walkedTo = CreeperBowHunt.approachWatchOn() && c.getId() == _approachFor;
                // (creeper_seek_anchor) the one whose line cell is walked to is held as the one walked up to is
                boolean sought = seekOn && CreeperBowHunt.seekAnchorOn() && _seek.live(c.getId(), now);
                double dyMax = CreeperBowHunt.approachDy(CreeperBowHunt.dayBelowOn(), CreeperBowHunt.day(mod.getWorld().getOverworldClockTime()),
                        walkedTo || sought);
                double refY = sought ? _seekBandY : CreeperBowHunt.approachRefY(CreeperBowHunt.approachAnchorOn(), walkedTo, _approachFromY, player.getY());
                boolean approachable = Math.abs(c.getY() - refY) <= dyMax && !aside(c.getId(), now)
                        && mod.getEntityTracker().isEntityReachable(c);
                // (creeper_line_seek) one below the band, BELOW_MAX under the buddy at most: sought from the buddy's height when a
                // cell there has the line (looked up once every creeper is known, below)
                if (seekOn && !approachable && !fusing && d <= CreeperBowHunt.LOST_RANGE && !aside(c.getId(), now)
                        && CreeperBowHunt.band(c.getY(), refY, dyMax, player.getY()) == CreeperBowHunt.Band.BELOW) {
                    belowNow.add(c);
                }
                seen.add(new Seen(c.getId(), d, lit, fusing, line, approachable));
                byId.put(c.getId(), c);
                drainingNear |= fusing && d <= CreeperBowHunt.SCAN;
            }
        } catch (ConcurrentModificationException | ArrayIndexOutOfBoundsException | NullPointerException e) {
            // the tracker rebuilds its lists on another thread now and then: a tick of standing, the next one looks again
            return null;
        }
        _creepers.clear();
        for (Creeper c : byId.values()) _creepers.put(c.getId(), c.position());
        _below.clear();
        for (Creeper c : belowNow) {
            if (lineCells(mod, player, c, now).isEmpty()) continue;
            _below.add(c.getId());
            for (int i = 0; i < seen.size(); i++) {
                Seen s = seen.get(i);
                if (s.id() == c.getId()) seen.set(i, new Seen(s.id(), s.distance(), s.lit(), s.fusing(), s.line(), true));
            }
        }
        int target = tally.target();
        Creeper held = byId.get(target);
        if (held != null && seenLine(seen, target)) _targetLineAt = now;
        boolean grace = held != null && GameClock.since(_targetLineAt, now) <= LINE_GRACE;
        boolean drawing = player.isUsingItem() && player.getUseItem().is(Items.BOW);
        if (_backing >= 0 && GameClock.since(_backSince, now) > CreeperBowHunt.BACK_MAX_TICKS) {
            _cornered = _backing;
            _corneredUntil = now + CreeperBowHunt.BACK_MAX_TICKS;
            log("creeper " + _backing + " still inside " + (int) CreeperBowHunt.BACK_TO + " after the step back, the bow from here");
            _backing = -1;
        }
        if (_cornered >= 0 && now >= _corneredUntil) _cornered = -1;
        Plan plan = CreeperBowHunt.plan(seen, target, drawing, grace, _backing, _cornered, CreeperBowHunt.keepOn());
        if (plan.act() != Act.WAIT) _waitFor = -1;
        if (plan.act() != Act.BACK_OFF) _backing = -1;
        // (creeper_line_seek: the walk to a line cell in place of the wait is watched for a blocked path as the walk up to one is)
        if (plan.act() != Act.APPROACH && !(seekOn && plan.act() == Act.WAIT)) _blockedFor = -1;
        // (creeper_drop_fetch) gunpowder lying within reach is fetched before a walk, a wait or the search
        if ((plan.act() == Act.APPROACH || plan.act() == Act.WAIT || plan.act() == Act.NONE) && !drainingNear && CreeperBowHunt.dropFetchOn()) {
            Task fetch = dropFetch(mod, player, now);
            if (fetch != null) return fetch;
        }
        switch (plan.act()) {
            case LEAVE: {
                if (_saidLeave != plan.id()) {
                    _saidLeave = plan.id();
                    log("creeper " + plan.id() + (lit(byId.get(plan.id())) ? " lit" : " with charge in its fuse") + " at "
                            + CreeperBowHunt.num(distance(seen, plan.id())) + " blocks, out of its " + (int) adris.altoclef.util.helpers.CreeperStep.SWELL_STOP);
                }
                setDebugState("Out of a lit creeper's reach");
                return step(plan.id());
            }
            case BACK_OFF: {
                if (_backing != plan.id()) {
                    _backing = plan.id();
                    _backSince = now;
                    if (_saidBack != plan.id()) {
                        _saidBack = plan.id();
                        log("creeper " + plan.id() + " at " + CreeperBowHunt.num(distance(seen, plan.id())) + " blocks, a step back to "
                                + (int) CreeperBowHunt.BACK_TO + " before the next draw");
                    }
                }
                setDebugState("A step back from a creeper");
                return step(plan.id());
            }
            case SHOOT: {
                Creeper c = byId.get(plan.id());
                if (tally.target(plan.id(), now, distance(seen, plan.id()))) {
                    log("creeper " + plan.id() + " engaged at " + CreeperBowHunt.num(distance(seen, plan.id())) + " blocks");
                }
                if (plan.id() != target) _targetLineAt = now;
                if (_bow == null) {
                    _bow = new ForcedBowTask(c).spareOthers();
                } else if (_bow.target() != c) {
                    _bow.retarget(c);
                }
                // (Tuning bow_draw_stall) the bow will not draw: this creeper aside, a new bow (and key) for the next
                if (_bow.drawStalled(now)) {
                    setAside(mod, plan.id(), now, "the bow did not draw in " + ForcedBowTask.DRAW_STALL_TICKS / 20 + " s");
                    _bow = null;
                    return null;
                }
                // (no distance in the state: it changes every tick, and the repeat watch counts each text apart)
                setDebugState("The bow at a creeper");
                return _bow;
            }
            case APPROACH: {
                Creeper c = byId.get(plan.id());
                // (creeper_line_seek) with no line from here the walk goes to a cell with the line, not up to the creeper; one below
                // the band is never walked up to. one beyond the ring with no cell at our height yet is walked up to as before, so the
                // switch never drops a creeper the walk would reach on uneven ground: within APPROACH the cells are asked again (WAIT)
                if (seekOn && (_below.contains(plan.id()) || !seenLine(seen, plan.id()))
                        && (_below.contains(plan.id()) || _seek.live(plan.id(), now) || !lineCells(mod, player, c, now).isEmpty())) {
                    return seek(mod, player, c, plan.id(), now);
                }
                if (now < _walkAgainAt) {
                    setDebugState("Waiting: a creeper by the way");
                    return null;
                }
                if (approachStalled(mod, plan.id(), distance(seen, plan.id()), now, player.getY())) return null;
                if (_walk == null || _walkTo != plan.id()) {
                    _walk = new GetToEntityTask(c, CreeperBowHunt.APPROACH);
                    _walkTo = plan.id();
                }
                if (walkBlocked(mod, plan.id(), now, _walk)) return null;
                setDebugState("Walking up to a creeper, to " + (int) CreeperBowHunt.APPROACH + " blocks");
                return _walk;
            }
            case WAIT: {
                // (creeper_line_seek) a creeper with no line never comes: a cell with the line is walked to instead of the stand
                if (seekOn) return seek(mod, player, byId.get(plan.id()), plan.id(), now);
                if (_waitFor != plan.id()) {
                    _waitFor = plan.id();
                    _waitSince = now;
                    startLog(mod, plan.id(), now);
                } else if (GameClock.since(_waitSince, now) >= CreeperBowHunt.LINE_WAIT_TICKS) {
                    setAside(mod, plan.id(), now, "no line to it in " + CreeperBowHunt.LINE_WAIT_TICKS / 20 + " s within "
                            + (int) CreeperBowHunt.APPROACH + " blocks");
                    _waitFor = -1;
                }
                mod.getSlotHandler().forceEquipItem(Items.BOW);
                setDebugState("Waiting for a creeper to walk into view");
                return null;
            }
            default: {
                // none to shoot, step from or walk to: one draining its fuse near is waited out, else the search goes on
                if (drainingNear) {
                    setDebugState("Waiting for a creeper's fuse to drain");
                    return null;
                }
                if (now < _walkAgainAt) {
                    setDebugState("Waiting: a creeper by the way");
                    return null;
                }
                _walkTo = -1;
                if (walkBlocked(mod, -1, now, _wander)) return null;
                setDebugState("Searching for a creeper to shoot");
                return _wander;
            }
        }
    }

    // the walk's path comes within PATH_CLEAR of a creeper: stopped (its task's stop lets go of the path at the next safe
    // step, a node or so; the look runs PATH_LOOKAHEAD nodes ahead), and asked again after RETRY_TICKS. the creeper walked to
    // is set aside once its walks stayed blocked for LINE_WAIT_TICKS. only the walk's own path is read: the one baritone has
    // while another task held the feet last tick (a step back's) is not this walk's
    private boolean walkBlocked(AltoClef mod, int to, long now, Task walk) {
        if (subTask() != walk || !walk.isActive()) return false;
        List<int[]> nodes = pathAhead(mod);
        if (nodes.isEmpty()) return false;
        List<double[]> at = new ArrayList<>();
        List<Integer> ids = new ArrayList<>();
        LocalPlayer player = mod.getPlayer();
        try {
            for (Creeper c : mod.getEntityTracker().getTrackedEntities(Creeper.class)) {
                if (!c.isAlive() || c.distanceTo(player) > CreeperBowHunt.SCAN) continue;
                at.add(new double[]{c.getX(), c.getY(), c.getZ()});
                ids.add(c.getId());
            }
        } catch (ConcurrentModificationException | ArrayIndexOutOfBoundsException | NullPointerException e) {
            return true;
        }
        int i = CreeperBowHunt.pathNear(nodes, at,
                CreeperBowHunt.wayOutOn() ? new double[]{player.getX(), player.getY(), player.getZ()} : null);
        if (i < 0) {
            if (_blockedFor == to) _blockedFor = -1;
            return false;
        }
        _walkAgainAt = now + CreeperBowHunt.RETRY_TICKS;
        if (_saidBlocked != ids.get(i)) {
            _saidBlocked = ids.get(i);
            log("the walk passes within " + (int) CreeperBowHunt.PATH_CLEAR + " of creeper " + ids.get(i) + ", waiting "
                    + CreeperBowHunt.RETRY_TICKS / 20 + " s");
        }
        if (to >= 0) {
            if (_blockedFor != to) {
                _blockedFor = to;
                _blockedSince = now;
            } else if (GameClock.since(_blockedSince, now) >= CreeperBowHunt.LINE_WAIT_TICKS) {
                setAside(mod, to, now, "every walk to it passed a creeper for " + CreeperBowHunt.LINE_WAIT_TICKS / 20 + " s");
                _blockedFor = -1;
            }
        }
        setDebugState("Waiting: a creeper by the way");
        return true;
    }

    private Task step(int id) {
        if (_step == null || _stepFrom != id) {
            _step = new CreeperStepTask(id);
            _stepFrom = id;
        }
        return _step;
    }

    // (creeper_drop_fetch) the drop being fetched, since when, the bag's gunpowder then, and the drops left as out of reach
    private adris.altoclef.tasks.movement.PickupDroppedItemTask _fetch;
    private int _fetchFor = -1;
    private long _fetchSince;
    private int _fetchHad;
    private final java.util.Set<Integer> _fetchLeft = new java.util.HashSet<>();

    private Task dropFetch(AltoClef mod, LocalPlayer player, long now) {
        int have = mod.getItemStorage().getItemCount(Items.GUNPOWDER);
        java.util.Optional<net.minecraft.world.entity.item.ItemEntity> drop = mod.getEntityTracker().getClosestItemDrop(player.position(),
                e -> !_fetchLeft.contains(e.getId()), Items.GUNPOWDER);
        if (drop.isEmpty()) {
            _fetchFor = -1;
            return null;
        }
        net.minecraft.world.entity.item.ItemEntity d = drop.get();
        if (!CreeperBowHunt.dropWorthFetch(d.getX() - player.getX(), d.getY() - player.getY(), d.getZ() - player.getZ())) return null;
        if (_fetchFor != d.getId()) {
            _fetchFor = d.getId();
            _fetchSince = now;
            _fetchHad = have;
            _fetch = new adris.altoclef.tasks.movement.PickupDroppedItemTask(Items.GUNPOWDER, have + d.getItem().getCount(), true);
            log("gunpowder lying " + CreeperBowHunt.num(player.distanceTo(d)) + " blocks off, fetched (" + d.getItem().getCount() + ")");
        } else if (have > _fetchHad) {
            _fetchSince = now;
            _fetchHad = have;
        } else if (GameClock.since(_fetchSince, now) >= CreeperBowHunt.DROP_FETCH_TICKS) {
            _fetchLeft.add(d.getId());
            log("gunpowder at " + CreeperBowHunt.num(player.distanceTo(d)) + " blocks not reached in " + CreeperBowHunt.DROP_FETCH_TICKS / 20 + " s, left");
            _fetchFor = -1;
            return null;
        }
        setDebugState("Picking up gunpowder " + CreeperBowHunt.num(player.distanceTo(d)) + " blocks off");
        return _fetch;
    }

    // (creeper_approach_watch) the creeper walked up to, since when, and the closest the walk got: kept through the ticks the
    // plan looked elsewhere, so a walk that flips with the search still counts its time
    private int _approachFor = -1;
    private long _approachSince;
    private double _approachBest;
    // (creeper_approach_anchor) the buddy's height when the walk to _approachFor began
    private double _approachFromY = Double.NaN;

    private boolean approachStalled(AltoClef mod, int id, double d, long now, double y) {
        if (!CreeperBowHunt.approachWatchOn()) return false;
        if (_approachFor != id) {
            _approachFor = id;
            _approachSince = now;
            _approachBest = d;
            _approachFromY = y;
            return false;
        }
        if (d <= _approachBest - 1) {
            _approachBest = d;
            _approachSince = now;
            return false;
        }
        if (!CreeperBowHunt.approachStalled(_approachBest, d, _approachSince, now)) return false;
        setAside(mod, id, now, "the walk to it came no closer than " + CreeperBowHunt.num(_approachBest) + " blocks in "
                + CreeperBowHunt.APPROACH_STALL_TICKS / 20 + " s");
        _approachFor = -1;
        return true;
    }

    private boolean aside(int id, long now) {
        Long until = _aside.get(id);
        if (until == null) return false;
        if (now < until) return true;
        _aside.remove(id);
        return false;
    }

    private void setAside(AltoClef mod, int id, long now, String why) {
        int times = _asideTimes.merge(id, 1, Integer::sum);
        long ticks = CreeperBowHunt.asideTicks(CreeperBowHunt.asideGrowOn(), times);
        _aside.put(id, now + ticks);
        log("creeper " + id + " set aside from the walk for " + ticks / 1200 + " game minute" + (ticks == 1200 ? "" : "s")
                + (times > 1 ? " (time " + times + ")" : "") + ": " + why);
        lineLog(mod, id, now);
    }

    // (creeper_line_seek) the seek's clock, the height its band was taken at, its walk and for whom; the creepers below the band
    // sought this tick; every creeper's feet this tick (for the cells' room from the others); the last cell search per creeper
    private final CreeperBowHunt.SeekClock _seek = new CreeperBowHunt.SeekClock();
    private int _seekBandY;
    private CellWalk _seekWalk;
    private int _seekWalkFor = -1;
    private final Set<Integer> _below = new java.util.HashSet<>();
    private final Map<Integer, Vec3> _creepers = new HashMap<>();
    private final Map<Integer, CellSearch> _cells = new HashMap<>();

    private record CellSearch(long at, int bandY, BlockPos me, BlockPos it, List<Cell> cells) {
    }

    // (creeper_line_seek) in place of the wait, and before the walk up to a creeper with no line from where the buddy stands: the
    // walk to a cell with the bow's line to it, or a set-aside at once when no cell has it. at a cell the bow is held until the
    // plan shoots, for LINE_WAIT_TICKS at most; the walk's path keeps PATH_CLEAR off every creeper (walkBlocked) and a walk that
    // gains no block on its nearest cell in APPROACH_STALL_TICKS is given up. null stands this tick
    private Task seek(AltoClef mod, LocalPlayer player, Creeper c, int id, long now) {
        if (_seek.tick(id, now, CreeperBowHunt.ORDER.arrowsUsed())) {
            // the band stays at the height the seek began at: a step up or down on the way does not move the cells
            _seekBandY = player.blockPosition().getY();
            startLog(mod, id, now);
        }
        List<Cell> cells = lineCells(mod, player, c, now);
        if (cells.isEmpty()) {
            setAside(mod, id, now, "no cell with the bow's line " + (int) CreeperBowHunt.CELL_MIN + "-" + (int) CreeperBowHunt.CELL_MAX
                    + " off at our height");
            _seek.reset();
            return null;
        }
        String over = _seek.over(now);
        if (over != null) {
            setAside(mod, id, now, over);
            _seek.reset();
            return null;
        }
        BlockPos feet = player.blockPosition();
        if (holds(cells, feet)) {
            _seek.atCell(now);
            mod.getSlotHandler().forceEquipItem(Items.BOW);
            setDebugState("At a cell with the bow's line, waiting for the line");
            return null;
        }
        if (now < _walkAgainAt) {
            setDebugState("Waiting: a creeper by the way");
            return null;
        }
        // the walk is kept while one of its cells still has the line; it is made again from the cells for another creeper, or
        // when it stands the buddy in a cell that has lost the line
        if (_seekWalk == null || _seekWalkFor != id || !_seekWalk.overlaps(cells) || holds(_seekWalk._cells, feet)) {
            _seekWalk = new CellWalk(CreeperBowHunt.goalCells(cells, player.getX(), player.getZ(), c.getX(), c.getZ()));
            _seekWalkFor = id;
            _seek.newWay(now);
        }
        Cell near = CreeperBowHunt.nearest(_seekWalk._cells, player.getX(), player.getY(), player.getZ());
        if (_seek.stalled(CreeperBowHunt.toCell(near, player.getX(), player.getY(), player.getZ()), now)) {
            setAside(mod, id, now, "the walk to a cell with the bow's line came no closer than " + CreeperBowHunt.num(_seek.best())
                    + " blocks in " + CreeperBowHunt.APPROACH_STALL_TICKS / 20 + " s");
            _seek.reset();
            return null;
        }
        if (walkBlocked(mod, id, now, _seekWalk)) return null;
        setDebugState("Walking to a cell with the bow's line to a creeper");
        return _seekWalk;
    }

    private static boolean holds(List<Cell> cells, BlockPos p) {
        for (Cell c : cells) {
            if (c.is(p.getX(), p.getY(), p.getZ())) return true;
        }
        return false;
    }

    // the band's height for a creeper's cells: where the seek of it began while that seek is under way, the buddy's feet else
    private int bandFor(int id, LocalPlayer player, long now) {
        return _seek.live(id, now) ? _seekBandY : player.blockPosition().getY();
    }

    // (creeper_line_seek) the stand cells with the bow's line to creeper c (CreeperBowHunt.lineCells). one search serves
    // CELL_SEARCH_TICKS, and longer while neither the buddy, the creeper nor the band moved a block
    private List<Cell> lineCells(AltoClef mod, LocalPlayer player, Creeper c, long now) {
        int bandY = bandFor(c.getId(), player, now);
        BlockPos me = player.blockPosition(), it = c.blockPosition();
        CellSearch had = _cells.get(c.getId());
        if (had != null && (GameClock.since(had.at(), now) < CreeperBowHunt.CELL_SEARCH_TICKS
                || had.bandY() == bandY && had.me().equals(me) && had.it().equals(it))) {
            return had.cells();
        }
        if (_cells.size() > 64) _cells.values().removeIf(s -> GameClock.since(s.at(), now) > 1200);
        Level level = mod.getWorld();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        CreeperBowHunt.Grid grid = (x, y, z) -> kind(level, at.set(x, y, z));
        List<double[]> others = new ArrayList<>();
        for (Map.Entry<Integer, Vec3> e : _creepers.entrySet()) {
            if (e.getKey().intValue() != c.getId()) others.add(new double[]{e.getValue().x, e.getValue().y, e.getValue().z});
        }
        CreeperBowHunt.LineFrom line = (x, y, z) -> {
            try {
                return ForcedBowTask.shotLine(mod, new Vec3(x + 0.5, y + CreeperBowHunt.EYE, z + 0.5), c, true);
            } catch (ConcurrentModificationException | ArrayIndexOutOfBoundsException | NullPointerException e) {
                // (the entity lists change on the packet thread now and then: that cell counts as no line until the next search)
                return false;
            }
        };
        List<Cell> cells = CreeperBowHunt.lineCells(grid, line, c.getX(), c.getY(), c.getZ(), others, bandY, player.getX(), player.getY(),
                player.getZ());
        _cells.put(c.getId(), new CellSearch(now, bandY, me, it, cells));
        return cells;
    }

    // a block as the cell search sees it
    private static CreeperBowHunt.Kind kind(Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        Block b = s.getBlock();
        if (!s.getFluidState().isEmpty() || b instanceof BaseFireBlock || b instanceof CampfireBlock || b == Blocks.MAGMA_BLOCK
                || b == Blocks.COBWEB || b == Blocks.POWDER_SNOW || b == Blocks.SWEET_BERRY_BUSH || b == Blocks.WITHER_ROSE
                || b == Blocks.CACTUS || b == Blocks.POINTED_DRIPSTONE) {
            return CreeperBowHunt.Kind.HAZARD;
        }
        if (s.getCollisionShape(level, pos).isEmpty()) return CreeperBowHunt.Kind.OPEN;
        return s.isFaceSturdy(level, pos, Direction.UP) ? CreeperBowHunt.Kind.FLOOR : CreeperBowHunt.Kind.WALL;
    }

    // (creeper_line_seek's log line, in both arms, so the A/B block can be read) at each set-aside and each start of a wait (with
    // the switch, of a seek): the creeper's line cells and the nearest, whether it sees the buddy by the game's own test (its eye to
    // the buddy's: a creeper takes a target only with sight), and the bow's line from where the buddy stands. with the switch off
    // the search only feeds this line
    private void lineLog(AltoClef mod, int id, long now) {
        LocalPlayer player = mod.getPlayer();
        if (player == null || !(mod.getWorld().getEntity(id) instanceof Creeper c)) return;
        try {
            List<Cell> cells = lineCells(mod, player, c, now);
            Cell near = CreeperBowHunt.nearest(cells, player.getX(), player.getY(), player.getZ());
            log("creeper " + id + ": line cells " + cells.size()
                    + (near == null ? "" : " (nearest at " + CreeperBowHunt.num(CreeperBowHunt.toCell(near, player.getX(), player.getY(), player.getZ())) + " blocks)")
                    + ", vanilla eye line " + (c.hasLineOfSight(player) ? "clear" : "blocked")
                    + ", bow line " + (ForcedBowTask.shotLine(mod, player.getEyePosition(), c, true) ? "clear" : "blocked"));
        } catch (ConcurrentModificationException | ArrayIndexOutOfBoundsException | NullPointerException e) {
            // (the entity lists change on the packet thread now and then: the line is left out, the hunt goes on)
        }
    }

    // the line at the start of a wait or a seek, once a CELL_SEARCH_TICKS per creeper: a plan that flips between two creepers
    // every tick would write it every tick
    private final Map<Integer, Long> _startLogAt = new HashMap<>();

    private void startLog(AltoClef mod, int id, long now) {
        Long at = _startLogAt.get(id);
        if (at != null && GameClock.since(at, now) < CreeperBowHunt.CELL_SEARCH_TICKS) return;
        if (_startLogAt.size() > 64) _startLogAt.values().removeIf(t -> GameClock.since(t, now) > 1200);
        _startLogAt.put(id, now);
        lineLog(mod, id, now);
    }

    // (creeper_line_seek) the walk to any of a few cells with the bow's line to a creeper: baritone's path ends in whichever it
    // reaches first. no wander of its own: a walk that gets nowhere is the seek's to give up
    static final class CellWalk extends CustomBaritoneGoalTask {
        private final List<Cell> _cells;
        private final Set<Long> _at = new java.util.HashSet<>();

        CellWalk(List<Cell> cells) {
            super(false);
            _cells = cells;
            for (Cell c : cells) _at.add(BlockPos.asLong(c.x(), c.y(), c.z()));
        }

        // one of its cells is still among these
        boolean overlaps(List<Cell> cells) {
            for (Cell c : cells) {
                if (_at.contains(BlockPos.asLong(c.x(), c.y(), c.z()))) return true;
            }
            return false;
        }

        @Override
        protected Goal newGoal(AltoClef mod) {
            Goal[] goals = new Goal[_cells.size()];
            for (int i = 0; i < goals.length; i++) goals[i] = new GoalBlock(_cells.get(i).x(), _cells.get(i).y(), _cells.get(i).z());
            return new GoalComposite(goals);
        }

        // only itself: a new walk always takes over, so the path watch (walkBlocked) reads the walk that runs
        @Override
        protected boolean isEqual(Task other) {
            return other == this;
        }

        @Override
        protected String toDebugString() {
            return "Walking to a cell with the bow's line";
        }
    }

    // the line to a creeper: the bow's own with creeper_bow_line (the hunt's bow spares other bodies), its middle alone else
    private static boolean line(AltoClef mod, Vec3 eye, Creeper c) {
        return CreeperBowHunt.bowLineOn() ? ForcedBowTask.shotLine(mod, eye, c, true) : ForcedBowTask.clear(mod, eye, c.getBoundingBox().getCenter());
    }

    // (creeper_aside_grow) how often each creeper was set aside in this hunt
    private final Map<Integer, Integer> _asideTimes = new HashMap<>();

    // the path's next nodes from where the walker is, as {x, y, z}
    private static List<int[]> pathAhead(AltoClef mod) {
        List<int[]> nodes = new ArrayList<>();
        IPathExecutor current = mod.getClientBaritone().getPathingBehavior().getCurrent();
        if (current == null) return nodes;
        List<BetterBlockPos> positions = current.getPath().positions();
        int from = Math.max(0, current.getPosition());
        for (int i = from; i < positions.size() && i <= from + CreeperBowHunt.PATH_LOOKAHEAD; i++) {
            BetterBlockPos p = positions.get(i);
            nodes.add(new int[]{p.x, p.y, p.z});
        }
        return nodes;
    }

    private static boolean seenLine(List<Seen> seen, int id) {
        for (Seen s : seen) if (s.id() == id) return s.line();
        return false;
    }

    private static double distance(List<Seen> seen, int id) {
        for (Seen s : seen) if (s.id() == id) return s.distance();
        return -1;
    }

    private static boolean lit(Creeper c) {
        return c != null && (c.getSwellDir() > 0 || c.isIgnited());
    }

    private static int arrows(AltoClef mod) {
        return mod.getItemStorage().getItemCount(Items.ARROW, Items.SPECTRAL_ARROW, Items.TIPPED_ARROW);
    }

    private static void log(String text) {
        Debug.logInternal(CreeperBowHunt.line(WorldHelper.getCurrentDimension().name().toLowerCase(Locale.ROOT), text));
    }

    // every client tick, whoever has the wheel (AltoClef.onClientTick), once this order's hunt has begun: the clock without a
    // gunpowder, the arrows that left the bag, a blast on the buddy and the hp it took, how each engaged creeper ended, and the
    // give-up. a give-up nobody takes (a #get with no buddy to end the order) stops the order's task here, once; its reason
    // stays for the buddy, whose chain ends the order once it has the wheel again (a run from a creeper can hold the wheel longer)
    public static void watch(AltoClef mod) {
        Tally t = CreeperBowHunt.ORDER;
        if (!t.begun() || !CreeperBowHunt.tallied()) return;
        LocalPlayer player = mod.getPlayer();
        if (player == null || mod.getWorld() == null) return;
        long now = mod.getWorld().getGameTime();
        long dayTime = mod.getWorld().getOverworldClockTime();
        t.watched(now, CreeperBowHunt.dark(dayTime));
        int gunpowder = mod.getItemStorage().getItemCount(Items.GUNPOWDER);
        int gained = t.gunpowder(gunpowder);
        if (gained > 0) log("gunpowder " + gunpowder + " (+" + gained + ")");
        t.arrows(arrows(mod));
        DamageSource source = player.getLastDamageSource();
        boolean blast = source != null && source.is(DamageTypeTags.IS_EXPLOSION) && t.live(now);
        double hp = t.hit(now, source, blast, player.getHealth() + player.getAbsorptionAmount());
        if (hp > 0) {
            log("a blast hurt the buddy: " + CreeperBowHunt.num(hp) + " hp, blast " + t.blasts() + " of " + CreeperBowHunt.BLASTS);
        } else if (hp == 0) {
            log("a blast, no hp lost");
        }
        Vec3 eye = player.getEyePosition();
        for (Engagement e : t.engaged()) {
            Entity ent = mod.getWorld().getEntity(e.id);
            End how = null;
            String where;
            if (ent instanceof Creeper c && !c.isRemoved()) {
                if (c.isDeadOrDying()) {
                    DamageSource s = c.getLastDamageSource();
                    boolean ours = s != null && s.getEntity() == player;
                    how = CreeperBowHunt.dead(ours && s.is(DamageTypes.ARROW), ours && s.is(DamageTypes.PLAYER_ATTACK));
                    where = " at " + CreeperBowHunt.num(c.distanceTo(player)) + " blocks";
                    DROPS.add(new DropCheck(e.id, c.position(), now));
                } else {
                    e.distance = c.distanceTo(player);
                    e.fusing = lit(c) || c.getSwelling(1) > 0.001f;
                    if (e.distance <= CreeperBowHunt.SCAN && line(mod, eye, c)) e.seenAt = now;
                    long unseen = GameClock.since(e.seenAt, now);
                    if (CreeperBowHunt.lost(unseen, e.distance)) how = End.LOST;
                    where = e.distance > CreeperBowHunt.LOST_RANGE ? " past " + (int) CreeperBowHunt.LOST_RANGE + " blocks"
                            : ": no line for " + unseen / 20 + " s, " + CreeperBowHunt.num(e.distance) + " blocks off";
                }
            } else {
                how = CreeperBowHunt.gone(e.fusing, e.distance);
                where = how == End.BLOWN ? " at " + CreeperBowHunt.num(e.distance) + " blocks" : ": gone from view at "
                        + CreeperBowHunt.num(e.distance) + " blocks";
            }
            if (how == null) continue;
            t.end(e.id, how);
            log(String.format(Locale.ROOT, "creeper %d %s%s, %d arrow%s, %d s since it was engaged at %s blocks (%s)", e.id, how.text, where,
                    e.arrows, e.arrows == 1 ? "" : "s", GameClock.since(e.since, now) / 20, CreeperBowHunt.num(e.from), t.totals()));
        }
        dropChecks(mod, now);
        boolean waited = t.waits();
        String why = t.check(now, CreeperBowHunt.duskOn() ? Math.floorMod(dayTime, 24000L) : -1);
        if (!waited && t.waits()) log("no gunpowder in " + CreeperBowHunt.DRY_TICKS / 1200 + " game minutes, the night is near or just fell: the hunt goes on (creeper_dry_dusk)");
        if (why != null) log("gives up: " + why + " (" + t.totals() + ")");
        if (t.untaken(now)) {
            log("nobody ended the order for the give-up yet: its task stops, the reason waits for whoever ends the order");
            mod.getUserTaskChain().cancel(mod);
        }
    }

    // (a log line, no behaviour) the gunpowder a dead creeper left: 2 s after its death the gunpowder lying within DROP_R of the
    // spot, again at 15 s. a hunt of 8 bow kills got 3 gunpowder and no line showed whether the drops lay there unpicked
    // (box 2, 30 Nov): this says whether the pickup is what fails
    private static final double DROP_R = 3;
    private static final List<DropCheck> DROPS = new ArrayList<>();

    private static final class DropCheck {
        final int id;
        final Vec3 at;
        final long died;
        int stage;

        DropCheck(int id, Vec3 at, long died) {
            this.id = id;
            this.at = at;
            this.died = died;
        }
    }

    private static void dropChecks(AltoClef mod, long now) {
        if (DROPS.isEmpty()) return;
        LocalPlayer player = mod.getPlayer();
        for (java.util.Iterator<DropCheck> it = DROPS.iterator(); it.hasNext(); ) {
            DropCheck d = it.next();
            long age = GameClock.since(d.died, now);
            if (age < 0 || age > 20 * 60) {
                it.remove();
                continue;
            }
            if (!(d.stage == 0 && age >= 40) && !(d.stage == 1 && age >= 300)) continue;
            int lying = 0;
            for (net.minecraft.world.entity.item.ItemEntity ie : mod.getWorld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(d.at, d.at).inflate(DROP_R), ie -> ie.getItem().is(Items.GUNPOWDER))) {
                lying += ie.getItem().getCount();
            }
            log(String.format(Locale.ROOT, "creeper %d's drop, %d s after its death: %d gunpowder within %d blocks of the spot, %s blocks from the buddy; %d in the bag",
                    d.id, age / 20, lying, (int) DROP_R, CreeperBowHunt.num(player.position().distanceTo(d.at)), mod.getItemStorage().getItemCount(Items.GUNPOWDER)));
            d.stage++;
            if (d.stage >= 2) it.remove();
        }
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof CreeperBowHuntTask;
    }

    @Override
    protected String toDebugString() {
        return "Hunting creepers with the bow";
    }

    @Override
    protected String toHudString() {
        return "Hunting creepers with the bow";
    }
}
