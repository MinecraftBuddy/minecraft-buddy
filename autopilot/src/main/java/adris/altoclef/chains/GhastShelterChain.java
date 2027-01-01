package adris.altoclef.chains;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasks.movement.IdleTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasksystem.TaskRunner;
import adris.altoclef.util.helpers.GhastCover;
import adris.altoclef.util.helpers.StandModel;
import adris.altoclef.util.helpers.StandPick;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.api.utils.Dimension;
import baritone.pathing.movement.CliffAvoidance;
import baritone.utils.BlockStateInterface;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.monster.Ghast;
import baritone.api.pathing.path.IPathExecutor;
import baritone.api.utils.BetterBlockPos;
import java.util.List;

// the buddy's fork: no crossing over the nether's lava sea, and no standing on a rim, in a ghast's sight. a ghast's ball
// knocked the buddy off its own bridge mid-crossing six times in ten runs of the lavasea2 drill at rate 100 and twice in
// three at 20 ticks a second, and 174 and 176 died the same way in the series. GhastCover only helps a wander with no
// path; while a path runs (the bridge being built) nothing looked at the ghast. here, exposed and seen, the wheel goes to
// the nearest cell a block shields from the ghast, and it stays there for a while after the ghast lost sight. a stall is
// what it costs, a death what it saves. 55: over the user task and the take along, under the fights and the creepers
public class GhastShelterChain extends SingleTaskChain {
    public static final float PRIORITY = 55;
    // a ghast shoots at 64: at 48 one standing off further shot the buddy off a rim at y 72 into the sea at 30 while the rule
    // saw nothing (attempt 231, 4 Nov 2026)
    static final double SIGHT = 64;
    // in cover this long after the ghast lost sight before the order goes on (it drifts off, or the punch gets it)
    static final int HOLD_TICKS = 200;
    // the walk to cover gets half a game minute, a stay at most two
    static final int WALK_TICKS = 600;
    static final int STAY_TICKS = 2400;
    // before a crossing: a ghast this close that sees the buddy or the crossing, and the path's next nodes over the sea. the
    // shelter that only answered a ghast already seeing the buddy on its bridge changed nothing in the drill (four passes in
    // ten, as without it): one ball in the first second is enough. so the crossing waits until no ghast is this close
    static final double NEAR = 64;
    // after a stay of STAY_TICKS or a walk of WALK_TICKS, this long with no shelter before it may take one again
    static final int REST_TICKS = 200;
    static final int LOOKAHEAD = 8;

    // (the buddy's fork, Tuning ghast_bridge, on by default, route jar 5: realfort-route-1 run 1 bridged over a drop of 36 blocks
    // to the ground in a ghast's sight. the crossing rule saw "none over the sea" (no lava under it); on the rim the cover two
    // blocks back was seen too, "no other cover, no shelter for 10 s", and in those 10 s the walk went back out on the
    // bridge; out there no cell within 8 was out of sight or off the drop, so the rule did nothing, silently, and a ball
    // knocked the buddy off: 20 damage, no clutch in the nether. with the switch: a path node over more than ghast_deep_drop
    // blocks of air (DEEP_DROP) counts as over the sea; seen in a cover that is solid ground with room (GhastCover.safeGround:
    // no drop within its MARGIN of 4) the buddy stays there until the ghast is out of sight for HOLD_TICKS; with no cover
    // out of sight, back to solid ground with room (GhastCover.ground: the last such cell stood on within GROUND_BACK, else
    // the nearest within GROUND_RADIUS), seen or not; a ghast seen in the last RECENT_TICKS counts as in sight on a rim; and
    // a rest after a stay holds off the crossing rule only, never the rim's)
    // a fall of more than 10 blocks: 7 damage or more, and a knock off a bridge seldom lands on its own floor (fall damage is
    // the fall less 3, armour points take none of it); lava under it at any depth counts too (CliffAvoidance.deepUnder)
    static final double DEEP_DROP = 10;
    static final int GROUND_RADIUS = 16;
    static final double GROUND_BACK = 32;
    // (Tuning ghast_shelter_trail64, a fix of 29 Nov 2026, on) with no ground within GROUND_BACK or GROUND_RADIUS, the last solid
    // ground with room is gone back to from as far as the rim's walk back reaches (RimRetreat.RANGE): on a bridge of the
    // buddy's own 40 to 52 blocks out over the sea the last such ground was past GROUND_BACK and none lay within GROUND_RADIUS,
    // so the shelter said "no cover from it and no solid ground with room within 16" and left the buddy on the bridge in the
    // ghast's line till a ball knocked the buddy off
    static final double GROUND_BACK_LONG = 64;

    // how far back the last solid ground with room is gone back to at most: GROUND_BACK_LONG with ghast_shelter_trail64, else
    // GROUND_BACK
    public static double groundBack(boolean trail64) {
        return trail64 ? GROUND_BACK_LONG : GROUND_BACK;
    }

    static boolean trail64On() {
        return adris.altoclef.util.helpers.Tuning.get("ghast_shelter_trail64", 0) > 0;
    }
    // the last solid ground with room is looked at this often (its check reads some 700 cells), and a failed search for one
    // not tried again for GROUND_RETRY
    static final int GROUND_EVERY = 10;
    static final int GROUND_RETRY = 20;
    // a ghast out of sight this long ago still counts on a rim: it bobs behind the terrain between its shots (3 s, a ghast
    // shoots about every 3 s while it sees its mark)
    static final int RECENT_TICKS = 60;
    private int[] _lastGround;
    private long _groundCheckedAt = Long.MIN_VALUE;
    private long _groundFailAt = Long.MIN_VALUE;
    private Ghast _seenGhast;
    private long _seenAt = Long.MIN_VALUE;
    private boolean _stayingSeen;
    // (ghast_stay_floor) a floor refused the stay under this cover: the walk back wants a floor that holds
    private boolean _floorRefused;
    // the cover a rest began at: during the rest the rim's trigger never takes it again (it would rest again at once)
    private BlockPos _restedFrom;
    // (Tuning ghast_wait_double, route jar 8, GhastCover.streak) the ghast that sent the buddy into this cover and the doublings
    // of its wait; the last release's ghast, tick, cover and doublings, kept through the reset
    private Ghast _coverGhast;
    private int _streak;
    private Ghast _releasedGhast;
    private long _releasedAt = Long.MIN_VALUE;
    private BlockPos _releasedCover;
    private int _releasedStreak;

    static boolean bridgeOn() {
        return adris.altoclef.util.helpers.Tuning.get("ghast_bridge", 0) > 0;
    }

    private BlockPos _cover;
    private Task _go;
    // standing in cover is a task too: a chain that wins with a finished one holds the wheel over nothing
    private final Task _stay = new IdleTask();
    private long _since = Long.MIN_VALUE;
    private long _walkSince = Long.MIN_VALUE;
    // (Tuning ghast_walk_stuck, a fix of 21 Nov 2026, on) the walk's nearest distance to its cover so far and when it was reached:
    // a walk that gets no WALK_GAIN closer in WALK_STUCK_TICKS is given up as one not reached in WALK_TICKS is. test heel
    // (heel-150-mc1 r4): a cover with no path held the buddy 20 s in the open beside a blaze spawner, Baritone's "No path found"
    // over and over, ten blazes' fire 20 hp to 1.6 while the ghast was 45 blocks off; the blaze run got the wheel at 1.6 hp
    private double _walkBest = Double.MAX_VALUE;
    private long _walkBestAt = Long.MIN_VALUE;
    static final int WALK_STUCK_TICKS = 100;
    static final double WALK_GAIN = 0.5;
    // (Tuning ghast_walk_path, a fix of 11 Dec 2026, on) the walk's path and the movement it was at, last tick: a movement done
    // on the same path counts as getting closer. by the straight line alone the walk was given up after 5 s while its path
    // first led away from the cover, and the blaze fight walked back onto the fortress rim, where a blocked fireball pushed
    // the buddy off, 24 blocks, dead from full health (look 256, fortress a2). a walk with no path, or one planned anew each
    // tick with no movement done, still gives up after WALK_STUCK_TICKS
    private Object _walkPath;
    private int _walkPos = -1;
    private boolean _walkLedAway;

    static boolean walkPathOn() {
        return adris.altoclef.util.helpers.Tuning.get("ghast_walk_path", 0) > 0;
    }

    // a movement done: the same path as last tick, further along it
    static boolean pathStep(boolean on, Object path, Object lastPath, int pos, int lastPos) {
        return on && path != null && path == lastPath && pos > lastPos;
    }
    private long _restUntil = Long.MIN_VALUE;
    private long _clearSince = Long.MIN_VALUE;
    // waiting before a crossing (any ghast near) rather than hiding from one that sees us
    private boolean _before;
    // the crossing's cells at the take: (Tuning ghast_before_sight, a fault fix of 1 Jan 2027, on) the shelter begins for a ghast with a line to
    // the buddy or to them, and waits for that line to go. it waited for no ghast within NEAR at all, one behind a wall too, up to STAY_TICKS
    private List<BlockPos> _ahead = List.of();
    // the cover is the blaze fight's corner: the walk is round by a standing pillbox's door (BoxWay), and the ghast's own cover
    // once that had its time
    private boolean _fightCorner;
    private final adris.altoclef.util.helpers.BoxWay _way = new adris.altoclef.util.helpers.BoxWay();
    // the cover from the model of where to stand (tuning stand_model), as far round as GhastCover looks
    static final int STAND_RADIUS = 8;
    private final StandPick _stand = new StandPick("ghast shelter");

    // (ghast_still_bow) the ghasts that never move, and the bout with the bow under way: its ghast, the stand, when its walk began, when the
    // buddy stood there (-1: not yet), the two tasks
    private final adris.altoclef.util.helpers.StillGhast _still = new adris.altoclef.util.helpers.StillGhast();
    private Ghast _bowGhast;
    private BlockPos _bowStand;
    private long _bowSince;
    private long _bowAt;
    private Task _bowWalk;
    private adris.altoclef.tasks.entity.ForcedBowTask _bow;

    // (ghast_stay_bow) the bow from a stay in a ghast's sight: the rules, and the bout's ghast and bow
    private final adris.altoclef.util.helpers.StayBow _stayBow = new adris.altoclef.util.helpers.StayBow();
    private Ghast _stayGhast;
    private adris.altoclef.tasks.entity.ForcedBowTask _stayShots;

    public GhastShelterChain(TaskRunner runner) {
        super(runner);
    }

    @Override
    public float getPriority(AltoClef mod) {
        var player = mod.getPlayer();
        var level = mod.getWorld();
        if (player == null || level == null || WorldHelper.getCurrentDimension() != Dimension.NETHER
                || mod.getUserTaskChain() == null || !mod.getUserTaskChain().isActive()) {
            reset();
            return Float.NEGATIVE_INFINITY;
        }
        long now = level.getGameTime();
        // (S137, the repair after smoke7, Tuning risk_flee_keep, on under risk_flee: a flee walking the path it found keeps the
        // wheel, the walk to cover or to the blaze fight's corner waits till it is over; the flee's goal is no rim and the mob
        // field prices the ghast in it. smoke7 r1: the run's flee taken over for the corner, round by the pillbox's door)
        if (adris.altoclef.tasks.movement.FleeTask.walking(now)) {
            if (_cover != null) {
                Debug.logInternal("ghast shelter: a flee walks the path it found, the walk to " + _cover.toShortString() + " dropped");
                reset();
            }
            return Float.NEGATIVE_INFINITY;
        }
        Ghast ghast = GhastCover.seeingGhast(mod, SIGHT);
        // (cream_no_deltas_bare) the edge settle walks on inland while a ghast has a line (EdgeSettle.inland)
        if (ghast != null) baritone.utils.EdgeSettle.ghastLine(now);
        boolean bridge = bridgeOn();
        if (bridge) {
            if (ghast != null) {
                _seenGhast = ghast;
                _seenAt = now;
            }
            noteGround(mod, now);
        }
        if (_bowGhast != null && bowBout(mod, now)) return PRIORITY;
        if (_cover != null) {
            if (now < _since || player.isInLava()) {
                reset();
                return Float.NEGATIVE_INFINITY;
            }
            if (now - _since > STAY_TICKS) {
                Debug.logInternal("ghast shelter: " + STAY_TICKS / 20 + " s in cover, the order goes on, no shelter for " + REST_TICKS / 20 + " s");
                rest(now);
                return Float.NEGATIVE_INFINITY;
            }
            boolean there = player.blockPosition().distSqr(_cover) <= 2;
            if (!there && (now < _walkSince || now - _walkSince > WALK_TICKS)) {
                Debug.logInternal("ghast shelter: the cover at " + _cover.toShortString() + " not reached in " + WALK_TICKS / 20 + " s, no shelter for " + REST_TICKS / 20 + " s");
                rest(now);
                return Float.NEGATIVE_INFINITY;
            }
            // (Tuning ghast_walk_stuck) a walk getting no closer is given up at once, not at the end of WALK_TICKS
            if (!there && adris.altoclef.util.helpers.Tuning.get("ghast_walk_stuck", 0) > 0) {
                double d = Math.sqrt(player.blockPosition().distSqr(_cover));
                // (Tuning ghast_walk_path) a movement of the walk's path done counts as getting closer: a path round a gap or
                // up from a rim first leads away from its cover
                IPathExecutor cur = mod.getClientBaritone().getPathingBehavior().getCurrent();
                Object path = cur == null ? null : cur.getPath();
                int pos = cur == null ? -1 : cur.getPosition();
                boolean step = pathStep(walkPathOn(), path, _walkPath, pos, _walkPos);
                _walkPath = path;
                _walkPos = pos;
                if (step && d > _walkBest - WALK_GAIN && !_walkLedAway) {
                    _walkLedAway = true;
                    Debug.logInternal(String.format(java.util.Locale.ROOT, "ghast shelter: the path to the cover at %s leads away first (%.1f off, the nearest %.1f), counted by its movements (ghast_walk_path)",
                            _cover.toShortString(), d, _walkBest));
                }
                if (_walkBestAt == Long.MIN_VALUE || now < _walkBestAt || d <= _walkBest - WALK_GAIN || step) {
                    _walkBest = Math.min(_walkBest, d);
                    _walkBestAt = now;
                } else if (now - _walkBestAt > WALK_STUCK_TICKS) {
                    Debug.logInternal(String.format(java.util.Locale.ROOT, "ghast shelter: the cover at %s no closer in %d s (%.1f off, the nearest %.1f), no shelter for %d s (ghast_walk_stuck)",
                            _cover.toShortString(), WALK_STUCK_TICKS / 20, d, _walkBest, REST_TICKS / 20));
                    rest(now);
                    return Float.NEGATIVE_INFINITY;
                }
            }
            if (_stayBow.under() && stayBout(mod, there, now)) return PRIORITY;
            if (there && ghast != null) {
                // (still in a ghast's sight there: from where it is now that cell is no cover, so the next one. the idle there held
                // the buddy in its sight up to STAY_TICKS)
                BlockPos other = coverFrom(mod, ghast, null);
                // (Tuning ghast_cover_near_stay, a fix of 13 Nov 2026, on: a cover within 3 blocks of the one held, or any once the
                // buddy stays seen, is no other cover. at a shadow's edge one ray a cell flips seen and hidden, and the buddy hopped
                // five covers 1-2 blocks apart in a second while a ghast circled, both its fireballs landing mid hop, look 73)
                boolean nearStay = adris.altoclef.util.helpers.Tuning.get("ghast_cover_near_stay", 1) > 0;
                // (13 Nov 2026, look 74: the held cover, not none: with none the buddy stayed seen one cell beside the cover it held
                // (there is within 2) and never stepped into it, the cell that may still hide it; five fireballs, 20 to 13.8 hp, while
                // the order waited 2 min 47 s. now a refused near cover is the held one, and the branch below walks into its cell)
                if (nearStay && other != null && (_stayingSeen || other.distSqr(_cover) <= 9)) other = _cover;
                // (the feet a block under the cover cell on soul sand or a slab are in it as well)
                boolean inCell = nearStay ? player.getBlockX() == _cover.getX() && player.getBlockZ() == _cover.getZ()
                        && Math.abs(player.getBlockY() - _cover.getY()) <= 1 : player.blockPosition().equals(_cover);
                if (other != null && !other.equals(_cover)) {
                    Debug.logInternal("ghast shelter: seen in cover at " + _cover.toShortString() + " by the ghast at " + ghast.blockPosition().toShortString()
                            + ", on to cover at " + other.toShortString());
                    walkTo(other, false, now);
                    setTask(_go);
                    return PRIORITY;
                }
                if (other == null || inCell) {
                    if (bridge) {
                        CliffAvoidance.Cells walk = GhastCover.walkCells(mod);
                        CliffAvoidance.Cells body = adris.altoclef.util.helpers.SafeStand.cells(level);
                        // (ghast_stay_floor) a stay seen only on a floor a ball does not break, judged again on the feet's
                        // cell each tick it lasts, on the ground (the feet's cell: the one above the block stood on, a soul
                        // sand floor's too)
                        boolean floorRule = GhastCover.stayFloorOn();
                        int fx = player.getBlockX(), fy = (int) Math.ceil(player.getY() - 0.01), fz = player.getBlockZ();
                        boolean holds = _stayingSeen
                                ? !floorRule || !player.onGround() || GhastCover.stayHolds(walk, body, GhastCover.resistUnder(level, fx, fy, fz), fx, fy, fz)
                                : GhastCover.safeGround(walk, body, _cover.getX(), _cover.getY(), _cover.getZ())
                                        && (!floorRule || GhastCover.floorHolds(level, body, _cover.getX(), _cover.getY(), _cover.getZ()));
                        if (!holds && floorRule && (_stayingSeen || GhastCover.safeGround(walk, body, _cover.getX(), _cover.getY(), _cover.getZ()))) {
                            int[] at = _stayingSeen ? new int[]{fx, fy, fz} : new int[]{_cover.getX(), _cover.getY(), _cover.getZ()};
                            Debug.logInternal("ghast shelter: " + (_stayingSeen ? "the stay at " : "no stay at ") + at[0] + ", " + at[1] + ", " + at[2]
                                    + ": the floor under it (" + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(new BlockPos(at[0], at[1] - 1, at[2])).getBlock()).getPath()
                                    + ") breaks in a ghast's blast or is gone, back to a floor that holds");
                            _stayingSeen = false;
                            _floorRefused = true;
                        }
                        if (holds) {
                            if (!_stayingSeen) {
                                _stayingSeen = true;
                                Debug.logInternal("ghast shelter: seen in cover at " + _cover.toShortString() + " by the ghast at " + ghast.blockPosition().toShortString()
                                        + ", no other cover; solid ground with room, the buddy stays till the ghast is out of sight for " + HOLD_TICKS / 20 + " s");
                            }
                            _clearSince = Long.MIN_VALUE;
                            if (stayBegins(mod, ghast, now) && stayBout(mod, true, now)) return PRIORITY;
                            setTask(_stay);
                            return PRIORITY;
                        }
                        BlockPos back = ground(mod, walk, now);
                        if (back != null && !back.equals(_cover)) {
                            Debug.logInternal("ghast shelter: seen in cover at " + _cover.toShortString() + ", no other cover and a drop by it, back to solid ground at " + back.toShortString());
                            walkTo(back, false, now);
                            setTask(_go);
                            return PRIORITY;
                        }
                    }
                    Debug.logInternal("ghast shelter: seen in cover at " + _cover.toShortString() + " and no other cover, no shelter for " + REST_TICKS / 20 + " s");
                    rest(now);
                    return Float.NEGATIVE_INFINITY;
                }
                // (beside the cell, seen: into the cell itself)
                _clearSince = Long.MIN_VALUE;
                setTask(_go);
                return PRIORITY;
            }
            if (there) {
                // (Tuning ghast_wait_double: the wait doubled for the same ghast again, and over once it is dead or far off)
                boolean dbl = GhastCover.doubleOn();
                long hold = dbl ? GhastCover.holdTicks(HOLD_TICKS, _streak) : HOLD_TICKS;
                boolean gone = dbl && _coverGhast != null && GhastCover.ghastGone(_coverGhast.isAlive() && !_coverGhast.isRemoved(), _coverGhast.distanceTo(player))
                        && (!_before || !crossingWaits(mod));
                if (gone) {
                    Debug.logInternal("ghast shelter: the ghast " + (_coverGhast.isAlive() && !_coverGhast.isRemoved() ? Math.round(_coverGhast.distanceTo(player)) + " off" : "dead")
                            + ", the " + (_before ? "crossing" : "order") + " goes on");
                    release(now);
                    return Float.NEGATIVE_INFINITY;
                }
                if (_before && crossingWaits(mod)) {
                    _clearSince = Long.MIN_VALUE;
                } else if (_clearSince == Long.MIN_VALUE) {
                    _clearSince = now;
                } else if (now - _clearSince >= hold) {
                    Ghast hidden = _before ? nearestGhast(mod, NEAR) : null;
                    Debug.logInternal(_before ? "ghast shelter: no ghast " + (hidden == null ? "near" : "with a line to the crossing") + " for " + hold / 20
                            + " game seconds, the crossing goes on" + (hidden == null ? "" : ", one " + Math.round(hidden.distanceTo(player)) + " off without one (ghast_before_sight)")
                            : "ghast shelter: out of its sight for " + hold / 20 + " game seconds, the order goes on");
                    release(now);
                    return Float.NEGATIVE_INFINITY;
                }
            }
            if (!there && _fightCorner) {
                Task way = _way.step(mod, _cover);
                if (way != null) {
                    setTask(way);
                    return PRIORITY;
                }
                Ghast g = ghast != null ? ghast : nearestGhast(mod, NEAR);
                BlockPos other = g == null ? null : coverFrom(mod, g, null);
                if (other == null) {
                    reset();
                    return Float.NEGATIVE_INFINITY;
                }
                Debug.logInternal("ghast shelter: the blaze fight's corner not reached, into cover at " + other.toShortString());
                walkTo(other, false, now);
                setTask(_go);
                return PRIORITY;
            }
            setTask(there ? _stay : _go);
            return PRIORITY;
        }
        // (after a stay or a walk that ran out its time, a while with no shelter: the trigger at once took the same cover again)
        // (ghast_bridge: the rest holds off the crossing rule only; on a rim in a ghast's sight the shelter is taken at once)
        boolean resting = _restUntil != Long.MIN_VALUE && now < _restUntil && now >= _restUntil - REST_TICKS;
        if (resting && !bridge) return Float.NEGATIVE_INFINITY;
        if (!player.onGround() || player.isInLava()) return Float.NEGATIVE_INFINITY;
        BlockPos feet = player.blockPosition();
        CliffAvoidance.Cells cells = CliffAvoidance.of(new BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
        Ghast threat = ghast;
        if (bridge && threat == null && _seenGhast != null && _seenGhast.isAlive() && now >= _seenAt && now - _seenAt <= RECENT_TICKS
                && _seenGhast.distanceTo(player) <= SIGHT) threat = _seenGhast;
        boolean exposed = threat != null && (CliffAvoidance.overSea(cells, feet.getX(), feet.getY(), feet.getZ())
                || CliffAvoidance.dropNear(cells, feet.getX(), feet.getY(), feet.getZ()));
        if (resting && !exposed) return Float.NEGATIVE_INFINITY;
        Ghast close = exposed ? threat : nearestGhast(mod, NEAR);
        // (before a crossing only for a ghast that sees us or the crossing: one with a wall between it and both shoots at
        // neither, and the wait for it held the order in cover up to STAY_TICKS)
        int deep = bridge ? (int) Math.round(adris.altoclef.util.helpers.Tuning.get("ghast_deep_drop", DEEP_DROP)) : 0;
        List<BlockPos> ahead = !exposed && close != null ? seaAhead(mod, cells, deep) : List.of();
        Ghast near = exposed ? threat : ahead.isEmpty() ? null : watching(mod, NEAR, ahead);
        boolean before = !exposed && near != null;
        if (!exposed && !before) {
            // (why not, once a few seconds while one is near: in sight, over the sea, a drop by us, the crossing in sight)
            if (close != null) say(now, "not exposed: " + (ghast == null ? "none in sight" : "in sight at " + Math.round(ghast.distanceTo(player)))
                    + ", over the sea " + CliffAvoidance.overSea(cells, feet.getX(), feet.getY(), feet.getZ())
                    + ", a drop by us " + CliffAvoidance.dropNear(cells, feet.getX(), feet.getY(), feet.getZ())
                    + (ahead.isEmpty() ? "" : ", a crossing ahead in no ghast's sight"));
            return Float.NEGATIVE_INFINITY;
        }
        // (the buddy's fork: in a blaze fight with its corner near, the corner is the cover from a ghast too: the cover picked for
        // the ghast alone stood by the spawner in the blazes' fire, blazeroom drill, corner15 run 3 and corner19 run 2, 4 Nov 2026.
        // only a corner the ghast has no line to: one it sees is no cover from it)
        BlockPos fight = adris.altoclef.util.helpers.BlazeShelter.fresh(now);
        boolean fightNear = fight != null && player.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(fight))
                <= adris.altoclef.util.helpers.BlazeShelter.RANGE;
        boolean fightCorner;
        BlockPos cover;
        if (StandPick.on()) {
            // (stand_model on: the corner is one cell among the rest, the model weighs the ghast's line to it with every other mob)
            cover = coverFrom(mod, near, fightNear ? fight : null);
            fightCorner = cover != null && cover.equals(fight);
        } else {
            fightCorner = fightNear && !GhastCover.seesCell(level, near.getEyePosition(), fight, player);
            cover = fightCorner ? fight : GhastCover.cover(mod, near);
        }
        // (ghast_bridge: no cell out of its sight, so back to solid ground with room, seen or not; before a crossing that is
        // where the crossing waits)
        boolean back = false;
        if (cover == null && bridge) {
            cover = ground(mod, cells, now);
            back = cover != null;
            // (perch_climb_on, 13 Dec 2026) on a narrow stand with the path's goal close above, the climb goes on: the way back
            // down to that ground is the longer time in the ghast's sight (PerchBall)
            if (back && exposed && perchClimb(mod, cells, feet, cover, now)) return Float.NEGATIVE_INFINITY;
            if (cover == null) say(now, "no cover from it and no solid ground with room within " + GROUND_RADIUS + " (nor the last stood on within "
                    + (int) groundBack(trail64On()) + " back)" + (exposed ? ", on a rim" : ", a crossing ahead"));
        }
        // (Tuning ghast_wait_double: the same ghast again within 30 s of a release: the wait doubled, and the cover of that
        // release taken again while the ghast cannot see it, GhastCover.streak)
        boolean dbl = GhastCover.doubleOn();
        int streak = dbl && _releasedAt != Long.MIN_VALUE ? GhastCover.streak(near == _releasedGhast, now - _releasedAt, _releasedStreak) : 0;
        if (streak > 0 && !fightCorner && _releasedCover != null && !_releasedCover.equals(cover)
                && player.blockPosition().distSqr(_releasedCover) <= (double) GROUND_RADIUS * GROUND_RADIUS
                && !GhastCover.seesCell(level, near.getEyePosition(), _releasedCover, player)) {
            cover = _releasedCover;
            back = false;
        }
        if (cover == null || resting && restRefuses(cover, _restedFrom, back && adris.altoclef.util.helpers.Tuning.get("ghast_rest_near", 0) > 0))
            return Float.NEGATIVE_INFINITY;
        _before = before;
        _ahead = ahead;
        _since = now;
        walkTo(cover, fightCorner, now);
        _coverGhast = near;
        _streak = streak;
        if (streak > 0) Debug.logInternal("ghast shelter: the same ghast again " + (now - _releasedAt) / 20 + " s after a release, the wait out of its sight "
                + GhastCover.holdTicks(HOLD_TICKS, streak) / 20 + " s" + (cover.equals(_releasedCover) ? ", the same cover" : ""));
        Debug.logInternal("ghast shelter: " + (before ? "a crossing over the sea" + (bridge ? " or a deep drop" : "") + " ahead in the sight of a ghast at "
                        : "on a rim or over the sea in the sight of a ghast at ")
                + near.blockPosition().toShortString() + (exposed && ghast == null ? " (seen " + (now - _seenAt) / 20.0 + " s ago)" : "")
                + (back ? ", no cover from it within " + GhastCover.RADIUS + ", back to solid ground at " : ", into cover at ") + cover.toShortString());
        if (adris.altoclef.util.helpers.StillGhast.on() && _still.take(near.getX(), near.getY(), near.getZ(), now) && bowBegins(mod, near, cover, now)
                && bowBout(mod, now)) return PRIORITY;
        setTask(_go);
        return PRIORITY;
    }

    /**
     * Whether a rest just begun refuses this cell: the cell it was given up from, and (Tuning ghast_rest_near, a fix of 19 Dec
     * 2026, on) ground to go back to within 3 blocks of it. Refused was the one cell alone: on a netherrack rim the ground one
     * block on was taken and given up again, the shelter and the order in turn every tick for five seconds in the ghast's sight
     * (realfort-dag1222-proef r3). A cover out of its sight that near still counts. Pure.
     */
    static boolean restRefuses(BlockPos cell, BlockPos restedFrom, boolean ground) {
        return restedFrom != null && (cell.equals(restedFrom) || ground && cell.distSqr(restedFrom) <= 9);
    }

    // (perch_climb_on) the feet on a narrow stand over the sea, the path's goal within PerchBall.CLIMB_SIDE sideways and
    // CLIMB_CAP up, and that climb shorter than the way down to ground
    private boolean perchClimb(AltoClef mod, CliffAvoidance.Cells cells, BlockPos feet, BlockPos ground, long now) {
        if (!adris.altoclef.util.helpers.PerchBall.climbOn()
                || !adris.altoclef.util.helpers.PerchBall.perch(cells, feet.getX(), feet.getY(), feet.getZ())) return false;
        baritone.api.pathing.goals.Goal goal = mod.getClientBaritone().getPathingBehavior().getGoal();
        if (goal == null) return false;
        int side = adris.altoclef.util.helpers.PerchBall.CLIMB_SIDE;
        int up = adris.altoclef.util.helpers.PerchBall.goalUp(dy -> {
            for (int dx = -side; dx <= side; dx++) {
                for (int dz = -side; dz <= side; dz++) {
                    if (goal.isInGoal(feet.getX() + dx, feet.getY() + dy, feet.getZ() + dz)) return true;
                }
            }
            return false;
        });
        if (!adris.altoclef.util.helpers.PerchBall.climbShorter(up, feet.getY(), ground.getY())) return false;
        say(now, "a narrow stand over the sea with the goal " + up + " up: the climb goes on, not " + (feet.getY() - ground.getY())
                + " down to the ground at " + ground.toShortString() + " (perch_climb_on)");
        return true;
    }

    // the cover from a ghast: with stand_model on the model's cell (StandModel: every mob about weighed, the ghast's push off a
    // rim among them, the blaze fight's corner as one more cell), else, or with none from it, GhastCover's nearest cell out of
    // the ghast's line
    private BlockPos coverFrom(AltoClef mod, Ghast ghast, BlockPos corner) {
        if (StandPick.on()) {
            BlockPos c = _stand.cell(mod, StandModel.Query.of().radius(STAND_RADIUS).hitBack(0).maxRate(StandModel.RUN_RATE),
                    corner == null ? List.of() : List.of(corner), null);
            if (c != null) return c;
        }
        return GhastCover.cover(mod, ghast);
    }

    // (ghast_still_bow) the third take from a ghast that stays put: the nearest cell to the cover with no drop by it, a floor a ball does not
    // break and the bow's line to the ghast. none, no bow, too hurt or too far: the shelter as it is, and not asked again for a far one only
    private boolean bowBegins(AltoClef mod, Ghast ghast, BlockPos cover, long now) {
        var player = mod.getPlayer();
        double off = ghast.distanceTo(player);
        if (off > adris.altoclef.util.helpers.StillGhast.RANGE || player.getHealth() < adris.altoclef.util.helpers.StillGhast.MIN_HP
                || !adris.altoclef.tasks.entity.ForcedBowTask.canShoot(mod)) return false;
        CliffAvoidance.Cells walk = GhastCover.walkCells(mod);
        CliffAvoidance.Cells body = adris.altoclef.util.helpers.SafeStand.cells(mod.getWorld());
        int r = adris.altoclef.util.helpers.StillGhast.STAND_RADIUS, up = adris.altoclef.util.helpers.StillGhast.STAND_UP;
        BlockPos best = null;
        for (BlockPos at : BlockPos.betweenClosed(cover.offset(-r, -up, -r), cover.offset(r, up, r))) {
            if (best != null && at.distSqr(cover) >= best.distSqr(cover)) continue;
            if (!GhastCover.safeGround(walk, body, at.getX(), at.getY(), at.getZ())
                    || !GhastCover.floorHolds(mod.getWorld(), body, at.getX(), at.getY(), at.getZ())) continue;
            if (!lineFromAll(mod, at, ghast)) continue;
            best = at.immutable();
        }
        String what = String.format(java.util.Locale.ROOT, "ghast shelter: take %d from a ghast that stays at %s, %.0f off: ", _still.takes(), ghast.blockPosition().toShortString(), off);
        if (best == null) {
            _still.tried(ghast.getX(), ghast.getY(), ghast.getZ());
            Debug.logInternal(what + "no safe ground with a line to it by the cover, no bow (ghast_still_bow)");
            return false;
        }
        Debug.logInternal(what + "the bow from " + best.toShortString() + " (ghast_still_bow)");
        _bowGhast = ghast;
        _bowStand = best;
        _bowSince = now;
        _bowAt = -1;
        _bowWalk = new GetToBlockTask(best);
        // (with the lead as well: a ghast taken as still that drifts after all was missed by half the arrows, drill stayghast30)
        _bow = new adris.altoclef.tasks.entity.ForcedBowTask(ghast).spareOthers().lead();
        return true;
    }

    // the bow's line from wherever in the cell the buddy comes to stand, its middle and near its four corners: with the middle alone a stand
    // by a wall had no line from where the walk ended, and the bout went by without an arrow (drill stillghast, 1 Jan 2027)
    private static boolean lineFromAll(AltoClef mod, BlockPos at, Ghast ghast) {
        for (double[] o : new double[][]{{0, 0}, {-0.45, -0.45}, {-0.45, 0.45}, {0.45, -0.45}, {0.45, 0.45}}) {
            if (!adris.altoclef.tasks.entity.ForcedBowTask.shotLine(mod,
                    new net.minecraft.world.phys.Vec3(at.getX() + 0.5 + o[0], at.getY() + 1.62, at.getZ() + 0.5 + o[1]), ghast, true)) return false;
        }
        return true;
    }

    // a tick of the bout: false once it is over, and the shelter goes on as before (the cover it was for is still set)
    private boolean bowBout(AltoClef mod, long now) {
        var player = mod.getPlayer();
        if (_bowAt < 0 && player.onGround() && player.blockPosition().equals(_bowStand)) _bowAt = now;
        boolean dead = !_bowGhast.isAlive();
        String over = player.isInLava() ? "in lava" : adris.altoclef.util.helpers.StillGhast.over(dead, _bow.shots(), _bowSince, _bowAt, now, player.getHealth());
        if (over == null) {
            setTask(_bowAt < 0 ? _bowWalk : _bow);
            return true;
        }
        Debug.logInternal(String.format(java.util.Locale.ROOT, "ghast shelter: the bow's bout over after %d s, %d arrows: %s (hp %.1f, ghast_still_bow)",
                (now - _bowSince) / 20, _bow.shots(), over, player.getHealth()));
        if (!dead) _still.tried(_bowGhast.getX(), _bowGhast.getY(), _bowGhast.getZ());
        _bowGhast = null;
        // (the walk to the cover and the stay begin their clocks now)
        if (_cover != null) {
            _since = now;
            walkTo(_cover, _fightCorner, now);
        }
        return false;
    }

    // (ghast_stay_bow) whether the bow begins at the ghast that sees this stay: long enough in its sight, near enough, fit, the shield in the
    // off hand for its balls, none of them on its way, arrows to spare, a line from this very cell and no zombified piglin by the line
    private boolean stayBegins(AltoClef mod, Ghast ghast, long now) {
        if (!adris.altoclef.util.helpers.StayBow.on() || !_stayBow.seen(ghast.getId(), now)) return false;
        var player = mod.getPlayer();
        double off = ghast.distanceTo(player);
        if (off > adris.altoclef.util.helpers.StayBow.RANGE || player.getHealth() < adris.altoclef.util.helpers.StayBow.MIN_HP || !player.onGround()
                || !player.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD) || !adris.altoclef.tasks.entity.ForcedBowTask.canShoot(mod)
                || mod.getItemStorage().getItemCount(net.minecraft.world.item.Items.ARROW) <= adris.altoclef.util.helpers.StayBow.ARROWS_KEPT
                || MobDefenseChain.ghastBallComing(mod)
                || !adris.altoclef.tasks.entity.ForcedBowTask.shotLine(mod, player.getEyePosition(), ghast, true) || piglinByLine(mod, ghast)) return false;
        _stayGhast = ghast;
        // (the kill ends the shelter at once: the ghast it is for is the one shot at)
        _coverGhast = ghast;
        _stayShots = new adris.altoclef.tasks.entity.ForcedBowTask(ghast).spareOthers().lead();
        _stayBow.begin(now, ghast.getHealth());
        Debug.logInternal(String.format(java.util.Locale.ROOT, "ghast shelter: the stay in the sight of a ghast at %s, %.0f off: the bow (ghast_stay_bow)",
                ghast.blockPosition().toShortString(), off));
        return true;
    }

    // a tick of that bout: false once it is over, and the stay goes on as before, its clock (STAY_TICKS) never stopped
    private boolean stayBout(AltoClef mod, boolean there, long now) {
        var player = mod.getPlayer();
        var level = mod.getWorld();
        boolean dead = !_stayGhast.isAlive();
        if (!dead && GhastCover.clear(level, _stayGhast.getEyePosition(), player.getEyePosition(), player)) _stayBow.seen(_stayGhast.getId(), now);
        int x = player.getBlockX(), y = (int) Math.ceil(player.getY() - 0.01), z = player.getBlockZ();
        boolean floor = !player.onGround() || GhastCover.stayHolds(GhastCover.walkCells(mod), adris.altoclef.util.helpers.SafeStand.cells(level),
                GhastCover.resistUnder(level, x, y, z), x, y, z);
        String over = _stayBow.over(dead, _stayShots.shots(), now, player.getHealth(), _stayGhast.distanceTo(player), floor);
        if (over == null && !there) over = "off the stand";
        if (over == null && piglinByLine(mod, _stayGhast)) over = "a zombified piglin by the line";
        if (over == null) {
            _clearSince = Long.MIN_VALUE;
            setTask(_stayShots);
            return true;
        }
        stayEnds(over, now);
        return false;
    }

    private void stayEnds(String why, long now) {
        long lasted = _stayBow.lasted(now);
        float lost = _stayBow.end(now, _stayShots.shots(), _stayGhast.isAlive() ? _stayGhast.getHealth() : 0);
        Debug.logInternal(String.format(java.util.Locale.ROOT, "ghast shelter: the bow from the stay over after %d s, %d arrows, %.0f hp off it: %s (ghast_stay_bow)",
                lasted / 20, _stayShots.shots(), lost, why));
        _stayGhast = null;
        _stayShots = null;
    }

    // a zombified piglin by the arrow's way to the ghast and on past it: an arrow that hits one brings its pack
    private static boolean piglinByLine(AltoClef mod, Ghast ghast) {
        var eye = mod.getPlayer().getEyePosition();
        var to = ghast.getBoundingBox().getCenter().subtract(eye);
        for (var zp : mod.getEntityTracker().getTrackedEntities(net.minecraft.world.entity.monster.zombie.ZombifiedPiglin.class)) {
            var c = zp.getBoundingBox().getCenter();
            if (zp.isAlive() && adris.altoclef.util.helpers.PunchLine.near(eye.x, eye.y, eye.z, to.x, to.y, to.z,
                    adris.altoclef.util.helpers.PunchLine.LENGTH, adris.altoclef.util.helpers.PunchLine.RADIUS, c.x, c.y, c.z)) return true;
        }
        return false;
    }

    // the walk to a cover cell, its own clock (WALK_TICKS); the stay's clock (STAY_TICKS) goes on
    private void walkTo(BlockPos cover, boolean fightCorner, long now) {
        _cover = cover;
        _stayingSeen = false;
        adris.altoclef.util.snapshot.Snapshots.chose(fightCorner ? "ghast.corner" : "ghast.cover", cover);
        _fightCorner = fightCorner;
        _way.reset();
        _go = new GetToBlockTask(cover);
        _walkSince = now;
        _walkBest = Double.MAX_VALUE;
        _walkBestAt = Long.MIN_VALUE;
        _walkPath = null;
        _walkPos = -1;
        _walkLedAway = false;
        _clearSince = Long.MIN_VALUE;
    }

    // (ghast_bridge) the last solid ground with room stood on, looked at every GROUND_EVERY ticks on the ground
    private void noteGround(AltoClef mod, long now) {
        if (_groundCheckedAt != Long.MIN_VALUE && now >= _groundCheckedAt && now - _groundCheckedAt < GROUND_EVERY) return;
        _groundCheckedAt = now;
        var player = mod.getPlayer();
        if (!player.onGround() || player.isInLava()) return;
        BlockPos f = player.blockPosition();
        if (GhastCover.safeGround(GhastCover.walkCells(mod), adris.altoclef.util.helpers.SafeStand.cells(mod.getWorld()), f.getX(), f.getY(), f.getZ())) {
            _lastGround = new int[]{f.getX(), f.getY(), f.getZ()};
        }
    }

    // (ghast_bridge) where to go back to with no cover out of the ghast's sight, GhastCover.ground (with none, the last ground
    // stood on within groundBack, ghast_shelter_trail64); a search that found none is not made again for GROUND_RETRY ticks
    private BlockPos ground(AltoClef mod, CliffAvoidance.Cells walk, long now) {
        if (_groundFailAt != Long.MIN_VALUE && now >= _groundFailAt && now - _groundFailAt < GROUND_RETRY) return null;
        BlockPos at = mod.getPlayer().blockPosition();
        CliffAvoidance.Cells body = adris.altoclef.util.helpers.SafeStand.cells(mod.getWorld());
        var level = mod.getWorld();
        // (ghast_stay_floor) after a floor refused the stay, back only to a floor that holds
        int[] c = _floorRefused
                ? GhastCover.ground(walk, body, at.getX(), at.getY(), at.getZ(), _lastGround, GROUND_BACK, GROUND_RADIUS, groundBack(trail64On()),
                        (x, y, z) -> GhastCover.floorHolds(level, body, x, y, z))
                : GhastCover.ground(walk, body, at.getX(), at.getY(), at.getZ(), _lastGround, GROUND_BACK, GROUND_RADIUS, groundBack(trail64On()));
        if (c == null) {
            _groundFailAt = now;
            return null;
        }
        return new BlockPos(c[0], c[1], c[2]);
    }

    // the shelter let go after its wait: the ghast, the tick, the cover and the doublings kept for the next one (ghast_wait_double)
    private void release(long now) {
        _releasedGhast = _coverGhast;
        _releasedAt = now;
        _releasedCover = _cover;
        _releasedStreak = _streak;
        reset();
    }

    private void rest(long now) {
        _restedFrom = _cover;
        reset();
        _restUntil = now + REST_TICKS;
    }

    // whether the shelter before a crossing still has a ghast to wait for
    private boolean crossingWaits(AltoClef mod) {
        return (adris.altoclef.util.helpers.Tuning.get("ghast_before_sight", 0) > 0 ? watching(mod, NEAR, _ahead) : nearestGhast(mod, NEAR)) != null;
    }

    // the nearest ghast within range with a line to our eyes or to a cell of the crossing ahead
    private static Ghast watching(AltoClef mod, double range, List<BlockPos> cells) {
        var player = mod.getPlayer();
        Ghast best = null;
        double bestD = range;
        for (Ghast g : mod.getEntityTracker().getTrackedEntities(Ghast.class)) {
            if (!g.isAlive()) continue;
            double d = g.distanceTo(player);
            if (d > bestD) continue;
            boolean sees = GhastCover.clear(mod.getWorld(), g.getEyePosition(), player.getEyePosition(), player);
            for (int i = 0; i < cells.size() && !sees; i++) sees = GhastCover.seesCell(mod.getWorld(), g.getEyePosition(), cells.get(i), player);
            if (!sees) continue;
            best = g;
            bestD = d;
        }
        return best;
    }

    private static Ghast nearestGhast(AltoClef mod, double range) {
        Ghast best = null;
        double bestD = range;
        for (Ghast g : mod.getEntityTracker().getTrackedEntities(Ghast.class)) {
            if (!g.isAlive()) continue;
            double d = g.distanceTo(mod.getPlayer());
            if (d <= bestD) {
                best = g;
                bestD = d;
            }
        }
        return best;
    }

    private static long _lastSaid = Long.MIN_VALUE;

    // the cells of the user task's path over the lava sea within its next few nodes; none with no path or none over the sea
    // (ghast_bridge: with deep above 0 a node over more than deep blocks of air counts too, CliffAvoidance.deepUnder)
    private static List<BlockPos> seaAhead(AltoClef mod, CliffAvoidance.Cells cells, int deep) {
        IPathExecutor current = mod.getClientBaritone().getPathingBehavior().getCurrent();
        long now = mod.getWorld().getGameTime();
        if (current == null) {
            say(now, "no path running");
            return List.of();
        }
        List<BetterBlockPos> positions = current.getPath().positions();
        int from = Math.max(0, current.getPosition());
        int seen = 0;
        List<BlockPos> sea = new java.util.ArrayList<>();
        for (int i = from; i < positions.size() && i <= from + LOOKAHEAD; i++) {
            BetterBlockPos p = positions.get(i);
            seen++;
            if (CliffAvoidance.overSea(cells, p.x, p.y, p.z) || deep > 0 && CliffAvoidance.deepUnder(cells, p.x, p.y, p.z, deep)) sea.add(new BlockPos(p.x, p.y, p.z));
        }
        // (why the crossing was never seen in the drill: what the path held, once a few seconds with a ghast near)
        if (sea.isEmpty()) say(now, "path ahead " + seen + " nodes, none over the sea" + (deep > 0 ? " or a deep drop" : "") + ", the last " + (positions.isEmpty() ? "-" : positions.get(positions.size() - 1).toString()));
        return sea;
    }

    private static void say(long now, String what) {
        if (_lastSaid != Long.MIN_VALUE && now >= _lastSaid && now - _lastSaid < 100) return;
        _lastSaid = now;
        Debug.logInternal("ghast shelter: a ghast near, " + what);
    }

    private void reset() {
        _stand.reset();
        _cover = null;
        _go = null;
        _since = Long.MIN_VALUE;
        _clearSince = Long.MIN_VALUE;
        _before = false;
        _ahead = List.of();
        _fightCorner = false;
        _stayingSeen = false;
        _floorRefused = false;
        _coverGhast = null;
        _streak = 0;
        _bowGhast = null;
        if (_stayBow.under()) {
            var level = net.minecraft.client.Minecraft.getInstance().level;
            stayEnds("the shelter is over", level == null ? 0 : level.getGameTime());
        }
    }

    // the ticks this chain has held the wheel, ever counting up: the blaze camp's give-up leaves them out (CampStallRules.shelterOff)
    private long _heldTicks;

    public long heldTicks() {
        return _heldTicks;
    }

    @Override
    protected void onTick(AltoClef mod) {
        _heldTicks++;
        super.onTick(mod);
    }

    @Override
    protected void onTaskFinish(AltoClef mod) {
        // at the cover cell the stay is getPriority's to end
    }

    @Override
    public boolean isActive() {
        return true;
    }

    @Override
    public String getName() {
        return "Ghast Shelter";
    }
}
