/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package baritone.behavior;

import baritone.Baritone;
import baritone.altoclef.AltoClefSettings;
import baritone.behavior.trip.WhatIfContext;
import baritone.api.behavior.IPathingBehavior;
import baritone.api.event.events.*;
import baritone.api.pathing.calc.IPath;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalXZ;
import baritone.api.process.PathingCommand;
import baritone.api.utils.BetterBlockPos;
import baritone.api.utils.Helper;
import baritone.api.utils.PathCalculationResult;
import baritone.api.utils.interfaces.IGoalRenderPos;
import baritone.pathing.calc.AStarPathFinder;
import baritone.pathing.calc.AbstractNodeCostSearch;
import baritone.pathing.movement.CalculationContext;
import baritone.pathing.movement.CliffAvoidance;
import baritone.pathing.movement.Movement;
import baritone.pathing.movement.MovementHelper;
import baritone.pathing.movement.RiskCost;
import baritone.pathing.path.RiskWatch;
import baritone.pathing.movement.FailedMoves;
import baritone.pathing.movement.SwimStalls;
import baritone.pathing.movement.FlowEscape;
import baritone.utils.BlockStateInterface;
import baritone.pathing.path.PathExecutor;
import baritone.pathing.path.SprintTelemetry;
import baritone.pathing.sim.AscendHop;
import baritone.utils.ExperimentalMovement;
import baritone.utils.PathRenderer;
import baritone.utils.PathingCommandContext;
import baritone.utils.pathing.Favoring;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.LinkedBlockingQueue;

public final class PathingBehavior extends Behavior implements IPathingBehavior, Helper {

    private PathExecutor current;
    private PathExecutor next;
    private Movement lastTicked;

    private Goal goal;
    // (run_next_fresh) the ticks a run's planned next path was there to check, for the check's pace
    private int runNextTicks, runNextQuietUntil;
    private CalculationContext context;
    // the context came from a PathingCommandContext, so it carries settings of its own and we don't rebuild it
    private boolean customContext;

    /*eta*/
    private int ticksElapsedSoFar;
    private BetterBlockPos startPosition;

    private boolean safeToCancel;
    private boolean pauseRequestedLastTick;
    // a handover that landed mid-step, waiting for the executor to reach a safe tick (see DeferredCancel)
    private final DeferredCancel deferredCancel = new DeferredCancel();
    private boolean unpausedLastTick;
    private boolean pausedThisTick;
    private boolean cancelRequested;
    private boolean calcFailedLastTick;
    // calcFailedLastTick is one tick wide and which thread sees it first is luck. this just goes up (written under pathPlanLock)
    private volatile int calcFailures;
    // the ones of those that ran out of nodes to look at (a timed out search is a failure too, it just proves nothing)
    private volatile int calcExhausted;
    // (S137, the repair after smoke6) the ones of those where the task's walk was searched twice, priced by the mob field and
    // again without the price, and neither found a way: the price was no reason, there is none from here. a task that gives a
    // target up on the second miss counts such a failure as both. and the start and goal of the last one, whose next search
    // within NO_WAY_TICKS goes unpriced at once
    private volatile int calcNoWay;
    private volatile BetterBlockPos noWayStart;
    private volatile Goal noWayGoal;
    private volatile long noWayAt = Long.MIN_VALUE / 2;
    static final long NO_WAY_TICKS = 200;
    // (S137, the repair after smoke7; Tuning risk_goal_once, on under risk_flee) the goals given up from a block: a round from it
    // found no way (the unpriced search after a priced one, or a search the mob field did not price), and the same goal is not
    // searched again from there within NO_WAY_TICKS, it fails at once (GivenUpGoals)
    // (the repair after smoke9) by the goal's text: a goal built anew per request is the same goal (GoalFollowEntity's equals
    // has where its mob stood; smoke8 searched composite and follow goals again 2 to 5 s after their give-up)
    private final GivenUpGoals<BetterBlockPos, String> givenUp = new GivenUpGoals<>(NO_WAY_TICKS);

    static boolean goalOnce() {
        return adris.altoclef.util.helpers.Tuning.get("risk_flee", 0) >= 1 && adris.altoclef.util.helpers.Tuning.get("risk_goal_once", 1) > 0;
    }

    // (S137, the repair after smoke8; Tuning risk_goal_spot, on under risk_flee) the failed searches by the spot they started
    // from (SpotFails), and the way the buddy came (Trail): a spot that SPOT_GOALS goals failed from within SPOT_TICKS is left
    // back along the trail. and a round counts as "no way" for a goal only when its search ran out of nodes after more than
    // TRIVIAL_MS: a timed out one is "not yet" (smoke8 r3's 2 s time-outs gave the spawner up), one exhausted at once is no
    // search (r3: the spawner given up on an exhausted ms 1 one block from where a 46-block path was found that second)
    static final double SPOT_RANGE = 2.5;
    static final long SPOT_TICKS = 1200;
    static final int SPOT_GOALS = 3;
    static final long TRIVIAL_MS = 2;
    private final SpotFails spotFails = new SpotFails(SPOT_RANGE, SPOT_TICKS);
    private final Trail trail = new Trail();

    static boolean spotOn() {
        return adris.altoclef.util.helpers.Tuning.get("risk_flee", 0) >= 1 && adris.altoclef.util.helpers.Tuning.get("risk_goal_spot", 1) > 0;
    }

    // (S137, the repair after smoke9; Tuning risk_goal_rounds, on under risk_flee) a goal that failed this many rounds from one
    // spot (SpotFails' range and window), whatever kind of failure, is given up from where the last began: smoke9 failed 320
    // searches, 312 of them 2 s time-outs, so the give-up above (an exhausted search only) never fired, and r2's corner failed
    // 31 times in 6.4 minutes from one patch. one time-out alone gives nothing up (smoke8 r3: a 132-block way 4 s after one)
    static final int GOAL_ROUNDS = 2;

    static int goalRounds() {
        return adris.altoclef.util.helpers.Tuning.get("risk_flee", 0) >= 1
                ? (int) Math.round(adris.altoclef.util.helpers.Tuning.get("risk_goal_rounds", GOAL_ROUNDS)) : 0;
    }

    // (S137, the repair after smoke9; Tuning risk_trap_back, on under risk_flee) the spot a walk back left (LeftSpot): a way to
    // its goal that leads back into it is refused for SPOT_TICKS and the goal given up from where that search began
    private final LeftSpot leftSpot = new LeftSpot(SPOT_RANGE, SPOT_TICKS);

    static boolean trapBackOn() {
        return adris.altoclef.util.helpers.Tuning.get("risk_flee", 0) >= 1 && adris.altoclef.util.helpers.Tuning.get("risk_trap_back", 1) > 0;
    }

    // the key a goal is given up and counted by: its text
    static String goalKey(Goal goal) {
        return goal == null ? null : goal.toString();
    }

    // a walk back leaves the spot the buddy stands on, every goal failed from around it, this one too
    public void leavingSpot(Goal goal) {
        BetterBlockPos feet = ctx.playerFeet();
        if (goal == null || feet == null || !trapBackOn()) return;
        leftSpot.left(goalKey(goal), feet.x, feet.y, feet.z, tickCount);
    }

    // this behaviour's own tick count: the clock of the trail's points and the give-ups
    public long ticks() {
        return tickCount;
    }

    // the goals that failed from around the buddy's feet within SPOT_TICKS, 0 with the key off
    public int failedGoalsHere() {
        if (!spotOn()) return 0;
        BetterBlockPos feet = ctx.playerFeet();
        return feet == null ? 0 : spotFails.goals(feet.x, feet.y, feet.z, tickCount);
    }

    // every goal fails from around here: SPOT_GOALS of them within SPOT_TICKS
    public boolean trappedHere() {
        return failedGoalsHere() >= SPOT_GOALS;
    }

    // the newest block of the way the buddy came at least min from its feet, no older than maxAge ticks; null for none
    public Trail.Point trailBack(double min, long maxAge) {
        BetterBlockPos feet = ctx.playerFeet();
        return feet == null ? null : trail.back(feet.x, feet.y, feet.z, min, maxAge, tickCount);
    }

    // the same, the newest such block that fit takes (Trail.backFit)
    public Trail.Point trailBackFit(double min, long maxAge, java.util.function.Predicate<Trail.Point> fit) {
        BetterBlockPos feet = ctx.playerFeet();
        return feet == null ? null : trail.backFit(feet.x, feet.y, feet.z, min, maxAge, tickCount, fit);
    }

    // the way back along the trail to the newest such block that fit takes, newest first (Trail.wayBackFit); null for none
    public java.util.List<int[]> trailWayBackFit(double min, long maxAge, java.util.function.Predicate<Trail.Point> fit) {
        BetterBlockPos feet = ctx.playerFeet();
        return feet == null ? null : trail.wayBackFit(feet.x, feet.y, feet.z, min, maxAge, tickCount, fit);
    }

    // (the buddy's fork, Tuning station_no_step_ban, a fix of 14 Nov 2026, on) the last search that ended "couldn't get more than 0.0
    // blocks": its start, its goal's text and when; noStepHere asks whether that was this goal from the block the buddy stands on
    private volatile BetterBlockPos noStepStart;
    private volatile String noStepGoal;
    private volatile long noStepAt = Long.MIN_VALUE / 2;
    static final long NO_STEP_TICKS = 100;

    public boolean noStepHere(Goal goal) {
        BetterBlockPos feet = ctx.playerFeet();
        return goal != null && feet != null && noStepFresh(noStepStart, noStepGoal, noStepAt, feet, goalKey(goal), tickCount);
    }

    // a no-step search of this goal from these feet within NO_STEP_TICKS
    static <P> boolean noStepFresh(P start, String goal, long at, P feet, String want, long now) {
        return start != null && start.equals(feet) && want != null && want.equals(goal) && now >= at && now - at <= NO_STEP_TICKS;
    }

    // (Tuning home_climb_long) the long search after one cut off by the clock, and the one under way
    private final LongSearch longSearch = new LongSearch();
    private volatile AbstractNodeCostSearch longUnderWay;

    // a long search runs: standing still is no stall meanwhile
    public boolean longSearchUnderWay() {
        AbstractNodeCostSearch search = longUnderWay;
        return search != null && search == inProgress;
    }

    // (the repair after smoke7) this goal was given up from the block the buddy stands on: a request for it fails at once. a task
    // that walks there takes that as its stall, now rather than after its stuck checks
    public boolean givenUpHere(Goal goal) {
        return goal != null && !(goal instanceof adris.altoclef.util.baritone.GoalFlee) && goalOnce()
                && givenUp.holds(new BetterBlockPos(ctx.playerFeet()), goalKey(goal), tickCount);
    }

    private volatile AbstractNodeCostSearch inProgress;
    private final Object pathCalcLock = new Object();

    private final Object pathPlanLock = new Object();

    private boolean lastAutoJump;

    private BetterBlockPos expectedSegmentStart;

    private final LinkedBlockingQueue<PathEvent> toDispatch = new LinkedBlockingQueue<>();

    // the path a movement task's handover just cancelled, in case the next task asks for the same goal. any other cancel
    // throws it away
    private final PathKeep<PathExecutor> keep = new PathKeep<>();
    // our own tick count for the park's age, ticksElapsedSoFar gets reset by the eta
    private long tickCount;

    private final SwimStalls swimStalls = new SwimStalls();
    private final FailedMoves failedMoves = new FailedMoves();

    // the cancel-and-ask-again-every-tick guard (SearchHold). everything that touches it holds pathCalcLock
    private final SearchHold hold = new SearchHold();

    // what makes two searches the same one for SearchHold
    private record SearchKey(BetterBlockPos start, Goal goal) {
    }

    private final SprintTelemetry sprintTelemetry;

    public PathingBehavior(Baritone baritone) {
        super(baritone);
        this.sprintTelemetry = new SprintTelemetry(baritone);
    }

    // the movements and the executor report what they decided to it, it does nothing with the setting off
    public SprintTelemetry sprintTelemetry() {
        return sprintTelemetry;
    }

    // the brake plan a hop up a step is following, shared by the ascend and the traverse that skips into it (see AscendHop.Brakes)
    private final AscendHop.Brakes ascendBrakes = new AscendHop.Brakes();

    public AscendHop.Brakes ascendBrakes() {
        return ascendBrakes;
    }

    public SwimStalls swimStalls() {
        return swimStalls;
    }

    public FailedMoves failedMoves() {
        return failedMoves;
    }

    private void queuePathEvent(PathEvent event) {
        toDispatch.add(event);
    }

    private void dispatchEvents() {
        ArrayList<PathEvent> curr = new ArrayList<>();
        toDispatch.drainTo(curr);
        calcFailedLastTick = curr.contains(PathEvent.CALC_FAILED);
        for (PathEvent event : curr) {
            baritone.getGameEventHandler().onPathEvent(event);
        }
    }

    @Override
    public void onTick(TickEvent event) {
        tickCount++;
        dispatchEvents();
        if (event.getType() == TickEvent.Type.OUT) {
            secretInternalSegmentCancel();
            // left the world: nothing is coming to ask for that search again, and no tickPath is going to settle it
            cancelSearchNow();
            baritone.getPathingControlManager().cancelEverything();
            return;
        }

        expectedSegmentStart = pathStart();
        // (the repair after smoke8, risk_goal_spot) the way the buddy came, the feet on the ground
        if (ctx.player() != null && ctx.player().onGround() && ctx.playerFeet() != null) {
            BetterBlockPos feet = ctx.playerFeet();
            trail.note(feet.x, feet.y, feet.z, tickCount);
        }
        boolean telemetry = ExperimentalMovement.sprintTelemetry();
        if (telemetry) {
            sprintTelemetry.begin(current != null);
        } else {
            sprintTelemetry.off();
        }
        baritone.getPathingControlManager().preTick();
        PathExecutor ticked = current;
        tickPath();
        if (telemetry) {
            // an executor that finished or cancelled this tick is gone from `current`, its last word on sprint still counts
            sprintTelemetry.end(current != null ? current : ticked, pausedThisTick);
        }
        ticksElapsedSoFar++;
        dispatchEvents();
    }

    @Override
    public void onPlayerSprintState(SprintStateEvent event) {
        if (baritone.getInputOverrideHandler().settleActive()) {
            // the gated executor's last answer is stale, and a sprint on a ledge is the opposite of settling
            event.setState(false);
        } else if (isPathing()) {
            event.setState(current.isSprinting());
        }
    }

    private void tickPath() {
        // before the pause return below, or a stop during a pause would leave the held search running until the pause ends
        settleHeldCancel();
        // before the pause too, a pause is a safe tick as well and the old path has nothing left to say
        settleDeferredCancel();
        pausedThisTick = false;
        if (pauseRequestedLastTick && safeToCancel) {
            pauseRequestedLastTick = false;
            if (unpausedLastTick) {
                baritone.getInputOverrideHandler().clearAllKeys();
                baritone.getInputOverrideHandler().getBlockBreakHelper().stopBreakingBlock();
            }
            unpausedLastTick = false;
            pausedThisTick = true;
            return;
        }
        unpausedLastTick = true;
        if (cancelRequested) {
            cancelRequested = false;
            baritone.getInputOverrideHandler().clearAllKeys();
        }
        synchronized (pathPlanLock) {
            synchronized (pathCalcLock) {
                if (inProgress != null) {
                    // we are calculating
                    // are we calculating the right thing though? 🤔
                    BetterBlockPos calcFrom = inProgress.getStart();
                    Optional<IPath> currentBest = inProgress.bestPathSoFar();
                    if ((current == null || !current.getPath().getDest().equals(calcFrom)) // if current ends in inProgress's start, then we're ok
                            && !calcFrom.equals(ctx.playerFeet()) && !calcFrom.equals(expectedSegmentStart) // if current starts in our playerFeet or pathStart, then we're ok
                            && (!currentBest.isPresent() || (!currentBest.get().positions().contains(ctx.playerFeet()) && !currentBest.get().positions().contains(expectedSegmentStart))) // if
                    ) {
                        // when it was *just* started, currentBest will be empty so we need to also check calcFrom since that's always present
                        inProgress.cancel(); // cancellation doesn't dispatch any events
                        hold.dropped(); // we moved, nobody gets to hold on to this one
                    }
                }
            }
            if (current == null) {
                return;
            }
            // (Tuning run_next_fresh, 13 Dec 2026, on) a run's planned-ahead path checked against the chasers where they stand now:
            // a cell of its first twelve within three of one discards it, and the plan ahead runs again (RunKeepAhead.stale)
            if (next != null && goal instanceof adris.altoclef.util.baritone.GoalCommittedRun run && run.chase() != null
                    && adris.altoclef.util.helpers.RunKeepAhead.nextFreshOn() && ++runNextTicks % adris.altoclef.util.helpers.RunKeepAhead.NEXT_EVERY == 0
                    && runNextTicks >= runNextQuietUntil) {
                runNextCheck(run, "");
            }
            if (baritone.getInputOverrideHandler().settleActive()) {
                // the edge settle has the wheel (EdgeSettle). no movement runs, old or new, the cancels above still land.
                // not a pause: pausedThisTick would make isPathing false and the processes would read a stall
                baritone.getInputOverrideHandler().clearAllKeys();
                safeToCancel = true;
                return;
            }
            safeToCancel = current.onTick();
            if (current.failed() || current.finished()) {
                boolean hanging = current.bailedOverDrop();
                current = null;
                // the segment it was waiting on is gone, and the next path to show up is not the one to cancel
                deferredCancel.clear();
                if (goal == null || goal.isInGoal(ctx.playerFeet())) {
                    logDebug("All done. At " + goal);
                    queuePathEvent(PathEvent.AT_GOAL);
                    next = null;
                    if (Baritone.settings().disconnectOnArrival.value) {
                        if (ctx.world() instanceof ClientLevel clientLevel) {
                            clientLevel.disconnect(Component.literal("[Baritone] Arrived at goal!"));
                        }
                    }
                    return;
                }
                if (next != null && hanging) {
                    // the bridge just gave up with us hanging off the edge on sneak. a next path taking over this same tick
                    // presses its keys, EdgeSettle reads that as steering and never walks us back. a replan instead: it waits
                    // while the settle has the wheel (settleActive above)
                    logDebug("Discarding next path, the bridge gave up over a drop");
                    queuePathEvent(PathEvent.DISCARD_NEXT);
                    next = null;
                }
                if (next != null && !next.getPath().positions().contains(ctx.playerFeet()) && !next.getPath().positions().contains(expectedSegmentStart)) { // can contain either one
                    // if the current path failed, we may not actually be on the next one, so make sure
                    logDebug("Discarding next path as it does not contain current position");
                    // for example if we had a nicely planned ahead path that starts where current ends
                    // that's all fine and good
                    // but if we fail in the middle of current
                    // we're nowhere close to our planned ahead path
                    // so need to discard it sadly.
                    queuePathEvent(PathEvent.DISCARD_NEXT);
                    next = null;
                }
                if (next != null) {
                    logDebug("Continuing on to planned next path");
                    queuePathEvent(PathEvent.CONTINUING_ONTO_PLANNED_NEXT);
                    current = next;
                    next = null;
                    current.onTick(); // don't waste a tick doing nothing, get started right away
                    return;
                }
                // at this point, current just ended, but we aren't in the goal and have no plan for the future
                synchronized (pathCalcLock) {
                    if (inProgress != null) {
                        // we are standing here now, so the plan ahead stops getting its long timeouts
                        inProgress.somebodyIsWaiting();
                        queuePathEvent(PathEvent.PATH_FINISHED_NEXT_STILL_CALCULATING);
                        return;
                    }
                    // we aren't calculating
                    queuePathEvent(PathEvent.CALC_STARTED);
                    if (hanging && !customContext) {
                        // this tick's context snapshotted the failed moves before the bail recorded the bridge, and the
                        // replan would happily pick the same bridge again. a fresh one has it priced in
                        context = contextFor(goal);
                    }
                    findPathInNewThread(expectedSegmentStart, true, context);
                }
                return;
            }
            // at this point, we know current is in progress
            // (Tuning run_next_splice, 16 Dec 2026, on) the planned next path checked once more right before an early splice,
            // from the cell the splice jumps to (RunKeepAhead.spliceOn)
            if (safeToCancel && next != null && goal instanceof adris.altoclef.util.baritone.GoalCommittedRun spliceRun
                    && spliceRun.chase() != null && adris.altoclef.util.helpers.RunKeepAhead.spliceOn()
                    && runNextTicks >= runNextQuietUntil && next.getPath().positions().contains(ctx.playerFeet())) {
                runNextCheck(spliceRun, " before the splice");
            }
            if (safeToCancel && next != null && next.snipsnapifpossible()) {
                // a movement just ended; jump directly onto the next path
                logDebug("Splicing into planned next path early...");
                queuePathEvent(PathEvent.SPLICING_ONTO_NEXT_EARLY);
                current = next;
                next = null;
                current.onTick();
                return;
            }
            if (Baritone.settings().splicePath.value) {
                current = current.trySplice(next);
            }
            if (next != null && current.getPath().getDest().equals(next.getPath().getDest())) {
                next = null;
            }
            synchronized (pathCalcLock) {
                if (inProgress != null) {
                    // if we aren't calculating right now
                    return;
                }
                if (next != null) {
                    // and we have no plan for what to do next
                    return;
                }
                if (goal == null || goal.isInGoal(current.getPath().getDest())) {
                    // and this path doesn't get us all the way there
                    return;
                }
                if (ticksRemainingInSegment(false).get() < Baritone.settings().planningTickLookahead.value) {
                    // and this path has 7.5 seconds or less left
                    // don't include the current movement so a very long last movement (e.g. descend) doesn't trip it up
                    // if we actually included current, it wouldn't start planning ahead until the last movement was done, if the last movement took more than 7.5 seconds on its own
                    logDebug("Path almost over. Planning ahead...");
                    queuePathEvent(PathEvent.NEXT_SEGMENT_CALC_STARTED);
                    findPathInNewThread(current.getPath().getDest(), false, context);
                }
            }
        }
    }

    @Override
    public void onPlayerUpdate(PlayerUpdateEvent event) {
        if (current != null) {
            switch (event.getState()) {
                case PRE:
                    lastAutoJump = ctx.minecraft().options.autoJump().get();
                    ctx.minecraft().options.autoJump().set(false);
                    break;
                case POST:
                    ctx.minecraft().options.autoJump().set(lastAutoJump);
                    break;
                default:
                    break;
            }
        }
    }

    // (Tuning run_next_fresh, run_next_splice) the run's planned next path against the chasers where they stand now: a cell of the
    // twelve from where the buddy joins it (its start, or with run_next_splice the feet's cell on it) within three of one
    // discards it, and the plan ahead runs again (RunKeepAhead.stale)
    private void runNextCheck(adris.altoclef.util.baritone.GoalCommittedRun run, String when) {
        java.util.List<BetterBlockPos> cells = next.getPath().positions();
        int from = adris.altoclef.util.helpers.RunKeepAhead.spliceOn() ? Math.max(0, cells.indexOf(ctx.playerFeet())) : 0;
        int n = Math.min(from + adris.altoclef.util.helpers.RunKeepAhead.NEXT_CELLS, cells.size());
        int[] xs = new int[n], ys = new int[n], zs = new int[n];
        for (int k = 0; k < n; k++) {
            xs[k] = cells.get(k).x;
            ys[k] = cells.get(k).y;
            zs[k] = cells.get(k).z;
        }
        int at = adris.altoclef.util.helpers.RunKeepAhead.stale(run.chase(), xs, ys, zs, from);
        if (at < 0) return;
        adris.altoclef.Debug.logInternal("combat: the run's planned next path passes a chaser at its cell " + at + " ("
                + cells.get(at).x + " " + cells.get(at).y + " " + cells.get(at).z + ")" + (from > 0 ? ", joined at its cell " + from : "")
                + when + ": discarded, planned again (run_next_fresh)");
        queuePathEvent(PathEvent.DISCARD_NEXT);
        next = null;
        // (the next plan gets two seconds before it is checked again, so a run is never left with none at its leg's end)
        runNextQuietUntil = runNextTicks + adris.altoclef.util.helpers.RunKeepAhead.NEXT_QUIET;
    }

    public void secretInternalSetGoal(Goal goal) {
        this.goal = goal;
    }

    // (Tuning dig_down_unpaused, a fault fix of 28 Dec 2026, on) a dig straight down is planned as if the hands were free: planned
    // while a shield or a bite held them it may break nothing, so the way "down" went round through a cave or was not there. over
    // 535 covers dug in a fight none of the 65 with such a path was ever in the ground, 417 of the other 470 were (cascade, mobs41
    // run 44: walked off by a witch's potions). the break itself still waits for the hands
    private CalculationContext contextFor(Goal goal) {
        if (goal instanceof adris.altoclef.util.baritone.GoalColumnDown
                && adris.altoclef.util.helpers.Tuning.get("dig_down_unpaused", 0) > 0
                && AltoClefSettings.getInstance().isInteractionPaused()) {
            if (inProgress == null && current == null) {
                adris.altoclef.Debug.logInternal("search: a dig straight down planned with the hands paused, as if they were free (dig_down_unpaused)");
            }
            return WhatIfContext.unpaused(() -> new CalculationContext(baritone, true));
        }
        return new CalculationContext(baritone, true);
    }

    public boolean secretInternalSetGoalAndPath(PathingCommand command) {
        secretInternalSetGoal(command.goal);
        if (command instanceof PathingCommandContext) {
            context = ((PathingCommandContext) command).desiredCalcContext;
            customContext = true;
        } else {
            context = contextFor(command.goal);
            customContext = false;
        }
        if (goal == null) {
            return false;
        }
        if (goal.isInGoal(ctx.playerFeet())) {
            return false;
        }
        synchronized (pathPlanLock) {
            if (current != null) {
                if (goal.equals(current.getPath().getGoal())) {
                    // the next task walks to the very same place, the path we were waiting to drop is the right one
                    deferredCancel.clear();
                }
                return false;
            }
            synchronized (pathCalcLock) {
                if (inProgress != null) {
                    if (!hold.isPending()) {
                        return false;
                    }
                    // a cancel was held back (SearchHold). asked for the very same thing again, that search just carries on.
                    // an ask with its own calc context wants its own search, that is a change
                    if (!(command instanceof PathingCommandContext) && hold.resume(new SearchKey(expectedSegmentStart, goal))) {
                        return true;
                    }
                    inProgress.cancel();
                    inProgress = null;
                    hold.dropped();
                }
                if (unpark()) {
                    return true;
                }
                queuePathEvent(PathEvent.CALC_STARTED);
                findPathInNewThread(expectedSegmentStart, true, context);
                return true;
            }
        }
    }

    // the parked path back as current, when PathKeep says it is still ours. the park is used up either way. the keys and the
    // block breaking that the cancel let go of come back on the executor's next tick, same as coming back from a pause
    private boolean unpark() {
        BetterBlockPos feet = ctx.playerFeet();
        PathExecutor back = keep.take(Baritone.settings().keepPathOnSameGoal.value, tickCount, ctx.world(), ctx.player(),
                p -> !p.failed() && !p.finished() && goal.equals(p.getPath().getGoal()), p -> p.getPath().positions().contains(feet));
        if (back == null) {
            return false;
        }
        logDebug("Same goal as the path a handover just cancelled, carrying on with it");
        current = back;
        next = null;
        return true;
    }

    @Override
    public Goal getGoal() {
        return goal;
    }

    @Override
    public boolean isPathing() {
        return hasPath() && !pausedThisTick;
    }

    @Override
    public PathExecutor getCurrent() {
        return current;
    }

    // the falltrace takes this once a client tick. a movement that failed and got cancelled, or finished and handed the
    // same tick to the next one, is gone from the path by the time anyone looks, so the executor drops it here instead
    public void noteTicked(Movement movement) {
        lastTicked = movement;
    }

    // null when no movement ran since the last take
    public Movement takeTicked() {
        Movement movement = lastTicked;
        lastTicked = null;
        return movement;
    }

    @Override
    public PathExecutor getNext() {
        return next;
    }

    @Override
    public Optional<AbstractNodeCostSearch> getInProgress() {
        // a search whose cancel is being held (SearchHold) is cancelled as far as everybody else can tell
        synchronized (pathCalcLock) {
            return hold.isPending() ? Optional.empty() : Optional.ofNullable(inProgress);
        }
    }

    // cancel with no holding back, for when nobody can be coming to ask for it again
    private void cancelSearchNow() {
        synchronized (pathPlanLock) {
            synchronized (pathCalcLock) {
                if (inProgress != null) {
                    inProgress.cancel();
                }
                hold.dropped();
            }
        }
    }

    // a cancel that got held back for a tick and nobody asked for the same thing again goes through now
    private void settleHeldCancel() {
        synchronized (pathCalcLock) {
            if (inProgress != null && hold.expired(tickCount)) {
                inProgress.cancel();
                hold.dropped();
            }
        }
    }

    // a handover that had to wait: every tick until the executor is on a safe one, nothing planned for the old goal gets
    // to splice in, then the segment goes the way forceCancel's does (without cancelEverything, the new task owns the
    // processes by now)
    private void settleDeferredCancel() {
        if (!deferredCancel.pending()) {
            return;
        }
        synchronized (pathPlanLock) {
            if (current == null) {
                deferredCancel.clear();
                return;
            }
            next = null;
            if (deferredCancel.fire(safeToCancel)) {
                dropSegmentAndSearch();
            }
        }
    }

    private void dropSegmentAndSearch() {
        secretInternalSegmentCancel();
        synchronized (pathCalcLock) {
            // a search that was held back stays in the slot, the next ask or the next tickPath settles it
            if (!hold.isPending()) {
                inProgress = null;
            }
        }
    }

    // the one place the search in the slot gets cancelled from the outside. caller holds pathPlanLock. a cancel that
    // SearchHold holds back leaves it running (and in the slot) for the next ask to pick up
    private void cancelSearch() {
        synchronized (pathCalcLock) {
            if (inProgress != null && hold.cancel(tickCount) == SearchHold.Verdict.CANCEL) {
                inProgress.cancel();
            }
        }
    }

    public boolean isSafeToCancel() {
        if (current == null) {
            return !baritone.getElytraProcess().isActive() || baritone.getElytraProcess().isSafeToCancel();
        }
        return safeToCancel;
    }

    // asked from inside preTick (a process's onTick) this is still last tick's answer, tickPath resets it after. so it says
    // whether the pause really landed last tick, which a process that wants to click needs: the tick the pause lands is
    // the tick clearAllKeys eats every key we just pressed
    public boolean pausedLastTick() {
        return pausedThisTick;
    }

    public void requestPause() {
        pauseRequestedLastTick = true;
        pausedBy = PAUSE_CALLER.walk(frames -> frames.skip(1).findFirst()
                .map(f -> f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1) + "." + f.getMethodName()).orElse(null));
    }

    // who asked for a pause last, for the stand line. paused=true alone never said whose fault the standing around was
    private static final StackWalker PAUSE_CALLER = StackWalker.getInstance();
    private String pausedBy;

    public String pausedBy() {
        return pausedBy;
    }

    public boolean cancelSegmentIfSafe() {
        if (isSafeToCancel()) {
            secretInternalSegmentCancel();
            return true;
        }
        return false;
    }

    @Override
    public boolean cancelEverything() {
        // the user's cancel (and everything else that comes through here) is never a handover
        dropPark();
        boolean doIt = isSafeToCancel();
        if (doIt) {
            secretInternalSegmentCancel();
        }
        baritone.getPathingControlManager().cancelEverything(); // regardless of if we can stop the current segment, we can still stop the processes
        return doIt;
    }

    // the processes go now, and a segment that is mid step goes on the first safe tick (see DeferredCancel). unlike handoverCancel
    // nothing is parked for a later task. NOT exposed on public api
    public void cancelWhenSafe() {
        cancelEverything();
        synchronized (pathPlanLock) {
            if (current != null && !isSafeToCancel()) {
                deferredCancel.request();
                next = null;
            }
        }
    }

    public boolean calcFailedLastTick() { // NOT exposed on public api
        return calcFailedLastTick;
    }

    static boolean pausedSearchNoMiss() {
        return adris.altoclef.util.helpers.Tuning.get("paused_search_no_miss", 0) > 0;
    }

    // how many searches that started from a standstill came back with nothing. NOT exposed on public api
    public int calcFailures() {
        return calcFailures;
    }

    // how many of calcFailures searched everything there was to search before giving up. read calcFailures first, then this.
    // NOT exposed on public api
    public int calcExhausted() {
        return calcExhausted;
    }

    // (S137, the repair after smoke6) failures that were no way at all: the priced search and the unpriced one after it
    public int calcNoWay() {
        return calcNoWay;
    }

    public void softCancelIfSafe() {
        synchronized (pathPlanLock) {
            keep.drop();
            cancelSearch(); // only cancel ours
            if (!isSafeToCancel()) {
                return;
            }
            current = null;
            next = null;
        }
        cancelRequested = true;
        // do everything BUT clear keys
    }

    // just cancel the current path
    public void secretInternalSegmentCancel() {
        queuePathEvent(PathEvent.CANCELED);
        synchronized (pathPlanLock) {
            keep.drop();
            deferredCancel.clear();
            cancelSearch();
            if (current != null) {
                current = null;
                next = null;
                baritone.getInputOverrideHandler().clearAllKeys();
                baritone.getInputOverrideHandler().getBlockBreakHelper().stopBreakingBlock();
            }
        }
    }

    @Override
    public void forceCancel() { // exposed on public api because :sob:
        cancelEverything();
        dropSegmentAndSearch();
    }

    // forceCancel for an alto movement task starting or stopping, the one cancel that parks the path (PathKeep). a stop and
    // the next task's start are two cancels in the same tick, so the second one (with nothing left to park) keeps the
    // first one's park. NOT exposed on public api
    public void handoverCancel() {
        if (current != null && !isSafeToCancel()) {
            // mid-step, letting go of every key here is how you walk off a ledge. the processes go now, the path goes on
            // the first safe tick. a plain cancelEverything is not enough: current would drive the whole old path
            cancelEverything();
            synchronized (pathPlanLock) {
                deferredCancel.request();
                next = null;
            }
            return;
        }
        PathExecutor running = current;
        PathKeep.Park<PathExecutor> before = keep.peek();
        forceCancel();
        if (!Baritone.settings().keepPathOnSameGoal.value || ctx.player() == null) {
            return;
        }
        synchronized (pathPlanLock) {
            keep.handover(before, running, tickCount, ctx.world(), ctx.player());
        }
    }

    // a stop that is nobody's handover (the user stopping the task) says so, so the stop's own handoverCancel can't leave a
    // path lying around for the next half second. NOT exposed on public api
    public void dropPark() {
        synchronized (pathPlanLock) {
            keep.drop();
        }
    }

    public CalculationContext secretInternalGetCalculationContext() {
        return context;
    }

    public Optional<Double> estimatedTicksToGoal() {
        BetterBlockPos currentPos = ctx.playerFeet();
        if (goal == null || currentPos == null || startPosition == null) {
            return Optional.empty();
        }
        if (goal.isInGoal(ctx.playerFeet())) {
            resetEstimatedTicksToGoal();
            return Optional.of(0.0);
        }
        if (ticksElapsedSoFar == 0) {
            return Optional.empty();
        }
        double current = goal.heuristic(currentPos.x, currentPos.y, currentPos.z);
        double start = goal.heuristic(startPosition.x, startPosition.y, startPosition.z);
        if (current == start) {// can't check above because current and start can be equal even if currentPos and startPosition are not
            return Optional.empty();
        }
        double eta = Math.abs(current - goal.heuristic()) * ticksElapsedSoFar / Math.abs(start - current);
        return Optional.of(eta);
    }

    private void resetEstimatedTicksToGoal() {
        resetEstimatedTicksToGoal(expectedSegmentStart);
    }

    private void resetEstimatedTicksToGoal(BlockPos start) {
        resetEstimatedTicksToGoal(new BetterBlockPos(start));
    }

    private void resetEstimatedTicksToGoal(BetterBlockPos start) {
        ticksElapsedSoFar = 0;
        startPosition = start;
    }

    /**
     * See issue #209
     *
     * @return The starting {@link BlockPos} for a new path
     */
    public BetterBlockPos pathStart() { // TODO move to a helper or util class
        BetterBlockPos feet = ctx.playerFeet();
        if (!MovementHelper.canWalkOn(ctx, feet.below())) {
            // the lip search runs whether or not onGround says so. onGround blinks on a lip, and every blink used to flip the
            // start between the lip and the block under us, a block lower, which plans a whole different path from a spot
            // we aren't standing at
            // but only at rest height. a bot hanging off a lip sits exactly on the block line, one walking off a ledge or at
            // the top of a jump is a bit off it and still right next to the block it left, which isn't a start. and not going
            // up: the third tick of a jump is +1.0013, right on the next line, the famous number that gets you onto a block.
            // and not falling fast either, a fall past a ledge crosses block lines too. a perch has one tick of gravity, -0.08
            BetterBlockPos support = ctx.player().onGround() || perched(feet) ? lipSupport(feet) : null;
            if (support != null) {
                return support;
            }
            // nothing to be hanging off of, so we're in the middle of a jump
            if (midJump(ctx.player().onGround(), ctx.player().onClimbable(), MovementHelper.canWalkOn(ctx, feet.below().below()))) {
                //logDebug("Faking path start assuming player is midair and falling");
                return feet.below();
            }
        }
        return feet;
    }

    // a ladder or a vine isn't a jump, same exclusion as perched. sneaking on one right above something we can't walk on reads
    // as off the ground forever, and the guess would start every path inside that block, where the first move can never finish
    static boolean midJump(boolean onGround, boolean onClimbable, boolean solidTwoBelow) {
        return !onGround && !onClimbable && solidTwoBelow;
    }

    // off the ground but sitting still on a block line, which is what hanging off a lip looks like. so does hanging on a
    // ladder or a vine with air under it, hovering in creative flight and bobbing in water, and for those the lip search
    // finds some open cell next to us and the start flips between it and our feet every tick
    private boolean perched(BetterBlockPos feet) {
        double vy = ctx.player().getDeltaMovement().y;
        if (Math.abs(ctx.player().position().y - feet.y) >= 0.01 || vy > 0 || vy <= -0.1) {
            return false;
        }
        return !ctx.player().onClimbable() && !ctx.player().getAbilities().flying && !ctx.player().isInWater();
    }

    // the block we're sneaking (or just standing) off the edge of, if there's a plausible one
    private BetterBlockPos lipSupport(BetterBlockPos feet) {
        double playerX = ctx.player().position().x;
        double playerZ = ctx.player().position().z;
        ArrayList<BetterBlockPos> closest = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                closest.add(new BetterBlockPos(feet.x + dx, feet.y, feet.z + dz));
            }
        }
        closest.sort(Comparator.comparingDouble(pos -> ((pos.x + 0.5D) - playerX) * ((pos.x + 0.5D) - playerX) + ((pos.z + 0.5D) - playerZ) * ((pos.z + 0.5D) - playerZ)));
        for (int i = 0; i < 4; i++) {
            BetterBlockPos possibleSupport = closest.get(i);
            double xDist = Math.abs((possibleSupport.x + 0.5D) - playerX);
            double zDist = Math.abs((possibleSupport.z + 0.5D) - playerZ);
            if (xDist > 0.8 && zDist > 0.8) {
                // can't possibly be sneaking off of this one, we're too far away
                continue;
            }
            if (MovementHelper.canWalkOn(ctx, possibleSupport.below()) && MovementHelper.canWalkThrough(ctx, possibleSupport) && MovementHelper.canWalkThrough(ctx, possibleSupport.above())) {
                // this is plausible
                //logDebug("Faking path start assuming player is standing off the edge of a block");
                return possibleSupport;
            }
        }
        return null;
    }

    /**
     * In a new thread, pathfind to target blockpos
     *
     * @param start
     * @param talkAboutIt
     */
    private void findPathInNewThread(final BlockPos start, final boolean talkAboutIt, CalculationContext context) {
        // this must be called with synchronization on pathCalcLock!
        // actually, we can check this, muahaha
        if (!Thread.holdsLock(pathCalcLock)) {
            throw new IllegalStateException("Must be called with synchronization on pathCalcLock");
            // why do it this way? it's already indented so much that putting the whole thing in a synchronized(pathCalcLock) was just too much lol
        }
        if (inProgress != null) {
            throw new IllegalStateException("Already doing it"); // should have been checked by caller
        }
        if (!context.safeForThreadedUse) {
            throw new IllegalStateException("Improper context thread safety level");
        }
        Goal goal = this.goal;
        if (goal == null) {
            logDebug("no goal"); // TODO should this be an exception too? definitely should be checked by caller
            return;
        }
        // (S137, the repair after smoke7, risk_goal_once: a goal given up from this block a moment ago is not searched again from
        // here; it fails at once, as a search with no way would. the no-way count first: a task reads the failures first)
        if (current == null && !(goal instanceof adris.altoclef.util.baritone.GoalFlee) && goalOnce()
                && givenUp.holds(new BetterBlockPos(start), goalKey(goal), tickCount)) {
            long ago = givenUp.sayOnce(new BetterBlockPos(start), goalKey(goal), tickCount);
            if (ago >= 0) {
                adris.altoclef.Debug.logInternal("search: no way from " + start.getX() + "," + start.getY() + "," + start.getZ() + " to " + goal
                        + String.format(java.util.Locale.ROOT, " %.1f s ago, given up here for %d s, not searched again", ago / 20.0, NO_WAY_TICKS / 20));
            }
            calcNoWay++;
            calcFailures++;
            queuePathEvent(PathEvent.CALC_FAILED);
            return;
        }
        // (Tuning flow_escape, look 135) a search from the feet in a current may walk through the water around, see FlowEscape
        if (FlowEscape.on() && ctx.world() != null) {
            BlockStateInterface fbsi = new BlockStateInterface(ctx);
            if (FlowEscape.inCurrent(fbsi, start.getX(), start.getY(), start.getZ())) {
                long now = ctx.world().getGameTime();
                if (FlowEscape.note(start.getX(), start.getY(), start.getZ(), now)) {
                    adris.altoclef.Debug.logInternal("search: from " + start.getX() + "," + start.getY() + "," + start.getZ()
                            + " in a current: the water within " + FlowEscape.RANGE + " is walked through for "
                            + FlowEscape.HOLD_TICKS / 20 + " s (flow_escape)");
                }
                context.flowEscape = FlowEscape.current(now);
            }
        }
        long primaryTimeout;
        long failureTimeout;
        if (current == null) {
            primaryTimeout = adris.altoclef.util.helpers.WallScale.ms(Baritone.settings().primaryTimeoutMS.value);
            failureTimeout = adris.altoclef.util.helpers.WallScale.ms(Baritone.settings().failureTimeoutMS.value);
        } else {
            primaryTimeout = adris.altoclef.util.helpers.WallScale.ms(Baritone.settings().planAheadPrimaryTimeoutMS.value);
            failureTimeout = adris.altoclef.util.helpers.WallScale.ms(Baritone.settings().planAheadFailureTimeoutMS.value);
        }
        boolean longer = current == null && goal instanceof adris.altoclef.util.baritone.LongSearchGoal
                && adris.altoclef.util.helpers.Tuning.get("home_climb_long", 0) > 0 && longSearch.take(new BetterBlockPos(start), goalKey(goal), tickCount);
        if (longer) {
            failureTimeout = Math.max(failureTimeout, adris.altoclef.util.helpers.WallScale.ms(LongSearch.MS));
            adris.altoclef.Debug.logInternal("search: cut off from " + start.getX() + "," + start.getY() + "," + start.getZ() + " to " + goal
                    + ", once for up to " + LongSearch.MS / 1000 + " s (home_climb_long)");
        }
        final long failureLimit = failureTimeout;
        AbstractNodeCostSearch pathfinder = createPathfinder(start, goal, current == null ? null : current.getPath(), context);
        // (the buddy's fork, S137 step 2: a search that plans ahead starts where the walk will be when the path ends, so the mob
        // field prices its nodes that much later)
        pathfinder.riskOffset = current == null ? 0 : ticksRemainingInSegment(true).orElse(0.0);
        if (!Objects.equals(pathfinder.getGoal(), goal)) { // will return the exact same object if simplification didn't happen
            logDebug("Simplifying " + goal.getClass() + " to GoalXZ due to distance");
        }
        // (S137, risk_flee_route, a fix) a task walk priced by the mob field that finds no path is searched again at once
        // without the mobs' price: the price chooses between ways, it is never a reason for none. smoke5 of S137 step 3: 43
        // searches without a path, all priced, 0 of 329 unpriced, and two stalls of 48 and 92 s, the second into the death.
        // made here, on the game thread (its favoring reads the world's mobs), and run only if the priced one fails
        AbstractNodeCostSearch plain = null;
        if (!(goal instanceof adris.altoclef.util.baritone.GoalFlee) && adris.altoclef.util.helpers.Tuning.get("risk_mobs", 0) < 1
                && RiskCost.route(adris.altoclef.util.helpers.RiskField.current())) {
            // (the repair after smoke6: from where both searches to this goal found no way a moment ago, the unpriced one
            // alone. smoke6: a buddy in a pocket searched 14 times in 28 s for blazes it could not reach, each miss twice)
            if (tickCount - noWayAt <= NO_WAY_TICKS && tickCount >= noWayAt && new BetterBlockPos(start).equals(noWayStart)
                    && goal.equals(noWayGoal)) {
                pathfinder.plain = true;
            } else {
                plain = createPathfinder(start, goal, current == null ? null : current.getPath(), context);
                plain.riskOffset = pathfinder.riskOffset;
                plain.plain = true;
            }
        }
        final AbstractNodeCostSearch unpriced = plain;
        inProgress = pathfinder;
        longUnderWay = longer ? pathfinder : null;
        hold.started(new SearchKey(new BetterBlockPos(start), goal), tickCount);
        Baritone.getExecutor().execute(() -> {
            try {
                runSearch(pathfinder, unpriced, start, goal, talkAboutIt, primaryTimeout, failureLimit);
            } finally {
                // only clear our own slot: a forceCancel plus a fresh search can have replaced us while we were still running
                // (and the finally means a throwing calc can't leave inProgress stuck either)
                synchronized (pathCalcLock) {
                    if (inProgress == pathfinder) {
                        inProgress = null;
                        hold.ended();
                    }
                }
            }
        });
    }

    // (a count of this client's searches, for the line's id; no memory of the world)
    private final java.util.concurrent.atomic.AtomicLong searches = new java.util.concurrent.atomic.AtomicLong();

    private void logSearch(BlockPos start, Goal goal, PathCalculationResult r, AbstractNodeCostSearch pf, boolean ahead, long ms) {
        try {
            var path = r.getPath();
            String end = path.map(p -> p.getDest().getX() + "," + p.getDest().getY() + "," + p.getDest().getZ()).orElse("-");
            adris.altoclef.Debug.logInternal("search: #" + searches.incrementAndGet() + " from " + start.getX() + "," + start.getY() + ","
                    + start.getZ() + " goal " + (goal == null ? "none" : goal.getClass().getSimpleName()) + " to " + end + " result "
                    + r.getType() + " ms " + ms + " nodes " + path.map(p -> p.getNumNodesConsidered()).orElse(-1) + " len "
                    + path.map(p -> p.length()).orElse(0) + " " + (ahead ? "ahead" : "standstill") + (pf.exhausted() ? " exhausted" : "")
                    // (the search again without the mobs' price, after a priced one found no path)
                    + (pf.plain ? " unpriced after no path" : "")
                    + path.map(p -> placesOf(p, pf.context(), pf.risk())).orElse(""));
        } catch (RuntimeException ignored) {
            // (a log line never takes a search down)
        }
    }

    // (wither_run_turn) the hp the last search with mobs about expects its path to cost, and when it was done (epoch millis)
    public record MobCost(double hp, long at) {
    }

    private static volatile MobCost mobCost;

    // null for none since this moment
    public static MobCost mobCostSince(long millis) {
        MobCost cost = mobCost;
        return cost != null && cost.at() >= millis ? cost : null;
    }

    // (the buddy's fork, S137: the path's nodes by kind of place (adris.altoclef.util.helpers.PlaceWord) and the place cost the
    // search charged the moves into them (RiskCost.penalty, in ticks; the table and lambda after it under risk_table 1), so a
    // path's predicted risk can be set against the hp it cost. on the search's thread, once it is done; nothing on the line
    // when it fails)
    private static String placesOf(IPath path, CalculationContext context, RiskCost.Search searched) {
        try {
            var cells = CliffAvoidance.of(context.bsi);
            var risk = searched != null ? searched : RiskCost.start(context);
            java.util.Map<String, Integer> count = new java.util.TreeMap<>();
            java.util.List<BetterBlockPos> at = path.positions();
            for (BetterBlockPos p : at) {
                boolean fort = CliffAvoidance.onFortressBricks(context.get(p.x, p.y - 1, p.z));
                count.merge(adris.altoclef.util.helpers.PlaceWord.of(cells, fort, p.x, p.y, p.z), 1, Integer::sum);
            }
            double penalty = 0;
            // (S137 step 2: and the hp the mob field expects the path to cost, each node at the tick the walk gets there)
            double mobHp = 0;
            double arrival = 0;
            var moves = path.movements();
            for (int i = 0; i < moves.size() && i + 1 < at.size(); i++) {
                BetterBlockPos p = at.get(i + 1);
                double cost = moves.get(i).getCost();
                arrival += cost;
                penalty += RiskCost.penalty(context, risk, p.x, p.y, p.z, cost);
                mobHp += RiskCost.mobHp(risk, p.x, p.y, p.z, cost, arrival);
            }
            StringBuilder line = new StringBuilder(" places");
            count.forEach((word, n) -> line.append(' ').append(word).append(' ').append(n));
            line.append(" penalty ").append(Math.round(penalty)).append(RiskCost.describe(risk));
            // (trample_cost) the crops the path means to land on, so one trampled can be told from one it fell on by mistake
            for (int i = 1; i < at.size(); i++) {
                BetterBlockPos p = at.get(i);
                if (p.y < at.get(i - 1).y && context.trample(context.get(p.x, p.y - 1, p.z)) > 0) {
                    line.append(" tramples ").append(p.x).append(',').append(p.y - 1).append(',').append(p.z);
                }
            }
            if (risk.mobs != null) {
                // mobs: the field's mobs this search saw, the path's expected hp from them, and under risk_mobs the
                // lambda and the sight lines the search cast
                line.append(String.format(java.util.Locale.ROOT, " mobs %d hp %.1f", risk.mobs.size(), mobHp));
                mobCost = new MobCost(mobHp, System.currentTimeMillis());
                if (risk.mobsPriced) {
                    line.append(String.format(java.util.Locale.ROOT, " priced lambda %.0f rays %d", risk.mobLambda, risk.mobs.rays));
                }
            }
            return line.toString();
        } catch (RuntimeException e) {
            return "";
        }
    }

    private void runSearch(AbstractNodeCostSearch pathfinder, AbstractNodeCostSearch unpriced, BlockPos start, Goal goal, boolean talkAboutIt,
                           long primaryTimeout, long failureTimeout) {
        if (talkAboutIt) {
            logDebug("Starting to search for path from " + start + " to " + goal);
        }

        // (the buddy's fork, steering 142: one line a search, whole (logInternal, not the folded debug), for weighing risk in the
        // search later: whether a path was being walked (plan ahead) or the buddy stood, the goal's kind, the result, the time,
        // the nodes, the path's length and end. no behaviour change. .private notes risk-routing-data.md, C)
        boolean ahead = current != null;
        long searchStart = System.nanoTime();
        PathCalculationResult calcResult = pathfinder.calculate(primaryTimeout, failureTimeout);
        long tookMs = (System.nanoTime() - searchStart) / 1_000_000L;
        logSearch(start, goal, calcResult, pathfinder, ahead, tookMs);
        // the search whose result is taken: the priced one, or the unpriced one after it found no path
        AbstractNodeCostSearch found = pathfinder;
        if (unpriced != null && calcResult.getType() == PathCalculationResult.Type.FAILURE && pathfinder.risk() != null
                && pathfinder.risk().routePriced) {
            boolean live;
            synchronized (pathPlanLock) {
                live = inProgress == pathfinder;
            }
            if (live) {
                long again = System.nanoTime();
                calcResult = unpriced.calculate(primaryTimeout, failureTimeout);
                tookMs = (System.nanoTime() - again) / 1_000_000L;
                logSearch(start, goal, calcResult, unpriced, ahead, tookMs);
                found = unpriced;
            }
        }
        final AbstractNodeCostSearch taken = found;
        final long takenMs = tookMs;
        synchronized (pathPlanLock) {
            if (inProgress != pathfinder) {
                // forceCancel nulled us (and maybe a newer search took the slot), so this result is stale
                return;
            }
            synchronized (pathCalcLock) {
                if (hold.isPending() && calcResult.getPath().isPresent()) {
                    // finished inside the tick its cancel was held back for, and nobody has asked for it again yet. a path
                    // nobody wants is not one to walk. (an empty result is still true, so that one gets reported below)
                    inProgress = null;
                    hold.ended();
                    return;
                }
            }
            Optional<PathExecutor> executor = calcResult.getPath().map(p -> new PathExecutor(PathingBehavior.this, p));
            // (S137 step 2: the mobs that steered this search, for the walk's check against the mob field)
            executor.ifPresent(e -> e.shapedBy(RiskCost.shaped(taken.risk(),
                    adris.altoclef.util.helpers.Tuning.get("risk_replan_less", RiskWatch.LESS))));
            // (risk_flee_route: a path whose search did not price the mobs was planned for no risk; under risk_mobs every
            // search prices what there is. the unpriced search after a priced one found no path is the only way there is:
            // its first check is its baseline, not a replan for more)
            executor.ifPresent(e -> e.planned(adris.altoclef.util.helpers.Tuning.get("risk_mobs", 0) >= 1
                    || (taken.risk() != null && taken.risk().mobsPriced) || taken == unpriced));
            if (current == null) {
                if (executor.isPresent()) {
                    if (executor.get().getPath().positions().contains(expectedSegmentStart)) {
                        // (the repair after smoke9, risk_trap_back) a way back into the spot a walk back left for this goal
                        long left = leftSpot.ago(tickCount);
                        if (trapBackOn() && !(goal instanceof adris.altoclef.util.baritone.GoalFlee)
                                && leftSpot.leadsBack(goalKey(goal), start.getX(), start.getY(), start.getZ(), executor.get().getPath().positions(), tickCount)) {
                            givenUp.note(new BetterBlockPos(start), goalKey(goal), tickCount);
                            adris.altoclef.Debug.logInternal(String.format(java.util.Locale.ROOT,
                                    "search: the way from %d,%d,%d to %s leads back to %s, left %.0f s ago with every goal failing there: given up from here for %d s",
                                    start.getX(), start.getY(), start.getZ(), goal, leftSpot.where(), left / 20.0, NO_WAY_TICKS / 20));
                            calcFailures++;
                            queuePathEvent(PathEvent.CALC_FAILED);
                        } else {
                            queuePathEvent(PathEvent.CALC_FINISHED_NOW_EXECUTING);
                            current = executor.get();
                            resetEstimatedTicksToGoal(start);
                        }
                    } else {
                        logDebug("Warning: discarding orphan path segment with incorrect start");
                    }
                } else {
                    if (calcResult.getType() != PathCalculationResult.Type.CANCELLATION && calcResult.getType() != PathCalculationResult.Type.EXCEPTION
                            && pausedSearchNoMiss() && context.handsPaused) {
                        // (Tuning paused_search_no_miss, a fix of 14 Dec 2026, on) a search made while the hands were paused (a drink, a
                        // bite) could break and place nothing: its empty answer is no failure, no way or given-up goal, only the event.
                        // a fire resistance drink cancelled a found path up to a blaze 12 above, the search under the drink found
                        // nothing and the blaze was banned as having no way (realfort-rand-proef r5, 13 Dec 2026)
                        adris.altoclef.Debug.logInternal("search: nothing found while the hands were paused (a bite or a drink), not counted as a miss (paused_search_no_miss)");
                        queuePathEvent(PathEvent.CALC_FAILED);
                    } else if (calcResult.getType() != PathCalculationResult.Type.CANCELLATION && calcResult.getType() != PathCalculationResult.Type.EXCEPTION) {
                        // don't dispatch CALC_FAILED on cancellation
                        // exhausted first: a reader that sees the failure count go up (it reads that one first) has to see this too
                        if (taken.exhausted()) {
                            calcExhausted++;
                        }
                        // (no way at all: the unpriced search after a priced one found none either, or the unpriced one alone
                        // from where both found none a moment ago)
                        // (the repair after smoke7, risk_goal_once: or a search the mob field did not price at all; smoke7 r2's
                        // camp walk failed 12 times so, with no field about to price it. the goal is given up from this block)
                        boolean once = goalOnce() && !(goal instanceof adris.altoclef.util.baritone.GoalFlee);
                        if (calcResult.getType() == PathCalculationResult.Type.FAILURE
                                && (taken.plain || once && (taken.risk() == null || !taken.risk().mobsPriced))) {
                            calcNoWay++;
                            noWayStart = new BetterBlockPos(start);
                            noWayGoal = goal;
                            noWayAt = tickCount;
                            // (the repair after smoke8, risk_goal_spot: only a search that ran out of nodes, and not at once)
                            if (once && (!spotOn() || (taken.exhausted() && takenMs > TRIVIAL_MS))) {
                                givenUp.note(new BetterBlockPos(start), goalKey(goal), tickCount);
                            }
                        }
                        if (calcResult.getType() == PathCalculationResult.Type.FAILURE && !taken.exhausted()
                                && goal instanceof adris.altoclef.util.baritone.LongSearchGoal) {
                            longSearch.cut(new BetterBlockPos(start), goalKey(goal), tickCount);
                        }
                        // (Tuning station_no_step_ban) a search that got not one node nearer its goal, by its start and goal
                        if (calcResult.getType() == PathCalculationResult.Type.FAILURE && taken.noStep()) {
                            noStepStart = new BetterBlockPos(start);
                            noStepGoal = goalKey(goal);
                            noStepAt = tickCount;
                        }
                        // (the repair after smoke8, risk_goal_spot) every failed search by its spot, whatever its kind
                        if (calcResult.getType() == PathCalculationResult.Type.FAILURE && spotOn()
                                && !(goal instanceof adris.altoclef.util.baritone.GoalFlee)) {
                            spotFails.note(start.getX(), start.getY(), start.getZ(), goalKey(goal), tickCount);
                            // (the repair after smoke9, risk_goal_rounds) the goal's failed rounds from around here
                            int rounds = goalRounds();
                            int failed = rounds > 0 && once ? spotFails.rounds(start.getX(), start.getY(), start.getZ(), goalKey(goal), tickCount) : 0;
                            if (rounds > 0 && failed >= rounds && !givenUp.holds(new BetterBlockPos(start), goalKey(goal), tickCount)) {
                                givenUp.note(new BetterBlockPos(start), goalKey(goal), tickCount);
                                adris.altoclef.Debug.logInternal(String.format(java.util.Locale.ROOT,
                                        "search: %d rounds to %s failed from around %d,%d,%d within %d s (this one %s): given up from here for %d s",
                                        failed, goal, start.getX(), start.getY(), start.getZ(), SPOT_TICKS / 20,
                                        taken.exhausted() ? "exhausted" : "timed out", NO_WAY_TICKS / 20));
                            }
                        }
                        calcFailures++;
                        queuePathEvent(PathEvent.CALC_FAILED);
                    }
                }
            } else {
                if (next == null) {
                    if (executor.isPresent()) {
                        if (executor.get().getPath().getSrc().equals(current.getPath().getDest())) {
                            queuePathEvent(PathEvent.NEXT_SEGMENT_CALC_FINISHED);
                            // a plan for the goal we are about to drop is not worth splicing into
                            if (!deferredCancel.pending()) {
                                next = executor.get();
                            }
                        } else {
                            logDebug("Warning: discarding orphan next segment with incorrect start");
                        }
                    } else {
                        queuePathEvent(PathEvent.NEXT_CALC_FAILED);
                    }
                } else {
                    //throw new IllegalStateException("I have no idea what to do with this path");
                    // no point in throwing an exception here, and it gets it stuck with inProgress being not null
                    logDirect("Warning: PathingBehavior illegal state! Discarding invalid path!");
                }
            }
            if (talkAboutIt && current != null && current.getPath() != null) {
                if (goal.isInGoal(current.getPath().getDest())) {
                    logDebug("Finished finding a path from " + start + " to " + goal + ". " + current.getPath().getNumNodesConsidered() + " nodes considered");
                } else {
                    logDebug("Found path segment from " + start + " towards " + goal + ". " + current.getPath().getNumNodesConsidered() + " nodes considered");
                }
            }
            // clear in here too so nobody sees the new path while the search still looks like it's running
            synchronized (pathCalcLock) {
                if (inProgress == pathfinder) {
                    inProgress = null;
                    hold.ended();
                }
            }
        }
    }

    private AbstractNodeCostSearch createPathfinder(BlockPos start, Goal goal, IPath previous, CalculationContext context) {
        Goal transformed = goal;
        if (Baritone.settings().simplifyUnloadedYCoord.value && goal instanceof IGoalRenderPos) {
            BlockPos pos = ((IGoalRenderPos) goal).getGoalPos();
            if (!context.bsi.worldContainsLoadedChunk(pos.getX(), pos.getZ())) {
                transformed = new GoalXZ(pos.getX(), pos.getZ());
            }
        }
        Favoring favoring = new Favoring(context.getBaritone().getPlayerContext(), previous, context);
        // (zp_pack_price) round an angry pack, not through it. a committed run has its own price for them
        if (!(goal instanceof adris.altoclef.util.baritone.GoalCommittedRun)) {
            java.util.List<double[]> pack = adris.altoclef.util.helpers.PiglinPackWatch.priced();
            if (!pack.isEmpty()) favoring.crowd(pack, adris.altoclef.util.helpers.PiglinPackWatch.priceFactor(), adris.altoclef.util.helpers.PiglinPack.PRICE_RADIUS);
        }
        BetterBlockPos feet = ctx.playerFeet();
        var realStart = new BetterBlockPos(start);
        var sub = feet.subtract(realStart);
        if (feet.getY() == realStart.getY() && Math.abs(sub.getX()) <= 1 && Math.abs(sub.getZ()) <= 1) {
            realStart = feet;
        }
        return new AStarPathFinder(realStart, start.getX(), start.getY(), start.getZ(), transformed, favoring, context);

    }

    @Override
    public void onRenderPass(RenderEvent event) {
        PathRenderer.render(event, this);
    }
}
