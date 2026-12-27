package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// (Tuning creeper_bow_hunt, on) the creeper hunt of an order whose item drops from creepers (gunpowder, and the gunpowder of
// tnt), with the bow. the sword hunt never landed: CreeperStep steps from an unlit creeper in view within 4, and the sword
// reaches 3 from the eye to the box (about 3.3 centre to centre), so the chase and the step took turns. a smoke from a stocked
// base (29 Nov 2026, full diamond, sword, shield, bow and 64 arrows): gunpowder x8 lit 27 creepers, killed none, six blasts in
// 3.5 minutes and a death; tnt flew 64 times in 15 minutes for no kill. the game: a creeper lights with the player within 3
// (centre to centre), stands and keeps counting while the player is within 7 with a line, and drops nothing when it blows; a
// bow at full draw does 6 to 10, so about three arrows; a creeper walks from 16 to 3 in about 4.7 s.
//
// so: the bow from SHOOT_MIN to SHOOT_MAX with a clear line, standing, the creeper let walk in. nearer than SHOOT_MIN with no
// draw under way, a step back to BACK_TO (the step's own walk) before the next draw. a creeper lit or with charge in its fuse
// is not shot, and within 7 of one with a line the buddy leaves (the step's walk again). a creeper out of bow range is walked
// up to, to APPROACH, and no such walk comes within PATH_CLEAR of any creeper. CreeperStep's own step at 4 stays as it was.
// the rules here are pure; CreeperBowHuntTask plays them, and ORDER, the order's tally, gives the order up alive after BLASTS
// blasts that hurt or DRY_TICKS of the hunt without a gunpowder (the buddy's Obtain reports it)
public final class CreeperBowHunt {
    public static final String SWITCH = "creeper_bow_hunt";

    // a draw begins at a creeper this far or further: one walking in covers about 2.8 blocks in a full draw (20 ticks), so a draw
    // begun at 6 is loosed by about 3.2 at worst. a draw under way is loosed down to CreeperStep.TRIGGER, where the step takes over
    public static final double SHOOT_MIN = 6;
    // and this far at most: about where a creeper takes the player as its target, and an arrow's drop there is under a block
    public static final double SHOOT_MAX = 16;
    // the step back from an unlit creeper nearer than SHOOT_MIN goes to here (the step's SAFE), and for this long at most
    public static final double BACK_TO = CreeperStep.SAFE;
    public static final long BACK_MAX_TICKS = 60;
    // a creeper beyond this is walked up to, the walk ends this far from it
    public static final double APPROACH = 12;
    // ... and only one about the buddy's own level: one deep in a cave under the ground is not dug down to
    public static final double APPROACH_DY = 6;
    // no walk comes within this of any creeper: the path's next PATH_LOOKAHEAD nodes are looked at every tick
    public static final double PATH_CLEAR = 5;
    public static final int PATH_LOOKAHEAD = 12;
    // a walk stopped by a creeper by its path is tried again after this long; a creeper within APPROACH that shows no line for
    // LINE_WAIT_TICKS, or whose walk stays blocked for that long, is set aside from the walk for ASIDE_TICKS (a shot at it still goes)
    public static final long RETRY_TICKS = 100;
    public static final long LINE_WAIT_TICKS = 200;
    public static final long ASIDE_TICKS = 1200;
    // only creepers within this are looked at for a shot, a step or a wait
    public static final double SCAN = 24;
    // an engaged creeper with no line for this long, or farther than LOST_RANGE, is lost
    public static final long LOST_TICKS = 200;
    public static final double LOST_RANGE = 32;
    // a creeper gone from the world this near the buddy with charge in its fuse blew up
    public static final double BLOWN_RANGE = 12;
    // the give-up: this many creeper blasts that hurt the buddy, or this long hunting without a gunpowder (10 game minutes)
    public static final int BLASTS = 2;
    public static final long DRY_TICKS = 12_000;
    // the hunt counts as under way for this long after its task last ticked: a step or a run from a creeper, a fight, a meal or
    // a pickup in between is the hunt's time too (and a blast in it the hunt's blast), a night shut in or another part of the
    // order is not
    public static final long HUNT_GAP = 600;
    // a blast's hp lost is read over this many ticks after its hit (the health comes in its own packet)
    public static final long BLAST_READ_TICKS = 10;
    // a give-up nobody took this long (a #get with no buddy to end the order) stops the order's task itself. its reason stays
    // for whoever ends the order later: the buddy's chain may be held longer than this (a run from a creeper, a menu), and with
    // the reason taken here the buddy never ended the order, set the task again and stood idle by it for 28 minutes (29 Nov 2026)
    public static final long GIVE_UP_UNTAKEN_TICKS = 40;
    // the most arrows that leave the bag in one tick by the bow
    static final int ARROWS_A_TICK = 2;

    // the order's tally, begun anew at every order's start (RunMemory.orderStart)
    public static final Tally ORDER = new Tally();

    private CreeperBowHunt() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // (creeper_hunt_giveup, on) the sword's chase of creepers keeps the order's tally and its give-up too
    public static final String GIVE_UP_SWITCH = "creeper_hunt_giveup";

    public static boolean giveUpOn() {
        return Tuning.get(GIVE_UP_SWITCH, 0) > 0;
    }

    // the tally is kept (its blasts, its clock, its give-up) when either hunt may run
    public static boolean tallied() {
        return on() || giveUpOn();
    }

    // an order starts: its hunt starts from nothing
    public static void orderStart() {
        ORDER.reset();
    }

    // one creeper as the hunt sees it this tick. lit = swelling up or flint-and-steeled; fusing = charge in the fuse, lit or
    // deflating; line = a clear line from the eye to its middle; approachable = one the walk may go to (reachable, about the
    // buddy's level, not set aside)
    public record Seen(int id, double distance, boolean lit, boolean fusing, boolean line, boolean approachable) {
    }

    public enum Act { LEAVE, BACK_OFF, SHOOT, APPROACH, WAIT, NONE }

    public record Plan(Act act, int id) {
    }

    // not to be shot: lit, or charge left in the fuse (CreeperStep.fuseOut's test). such a one is left to drain
    public static boolean skip(Seen s) {
        return s.lit() || s.fusing();
    }

    // a draw may begin at it: not skipped, a line, within SHOOT_MIN to SHOOT_MAX
    public static boolean shootable(Seen s) {
        return !skip(s) && s.line() && s.distance() >= SHOOT_MIN && s.distance() <= SHOOT_MAX;
    }

    // the draw under way at it may be loosed: not skipped, a line, and outside the step's trigger
    public static boolean finishable(Seen s) {
        return s.line() && inReach(s);
    }

    // a draw may begin at it, the cornered one (its step back ran out of time) down to the step's trigger
    static boolean shootable(Seen s, int cornered) {
        return s.id() == cornered ? finishable(s) : shootable(s);
    }

    // not skipped, outside the step's trigger and within SHOOT_MAX, line or not
    private static boolean inReach(Seen s) {
        return !skip(s) && s.distance() > CreeperStep.TRIGGER && s.distance() <= SHOOT_MAX;
    }

    // the tick's plan. target = the creeper the bow was on (-1 none), drawing = a draw under way, grace = the target had a line a
    // moment ago (a short loss of it keeps the bow on it: ForcedBowTask holds the draw and begins none without the line), backing
    // = the creeper a step back is under way from (-1 none), cornered = one whose step back ran out of time (-1 none): no new
    // step back from it, and a draw at it may begin down to the step's trigger
    public static Plan plan(List<Seen> seen, int target, boolean drawing, boolean grace, int backing, int cornered) {
        return plan(seen, target, drawing, grace, backing, cornered, false);
    }

    // (Tuning creeper_bow_keep, a fix of 8 Dec 2026, on) the creeper the bow is on stays the bow's out to SHOOT_KEEP, past the
    // SHOOT_MAX a draw may begin at: one standing about 16 off flipped the plan between the bow and the walk to APPROACH within
    // a second, the draw cut and begun again each time (45 flips in one lane's log of a night's gunpowder orders, mobs3)
    public static final double SHOOT_KEEP = 18;

    public static boolean keepOn() {
        return Tuning.get("creeper_bow_keep", 0) > 0;
    }

    // the bow's own creeper within SHOOT_KEEP: not skipped, a line or a short loss of it, past `min`
    static boolean kept(Seen s, boolean keep, boolean grace, double min) {
        return keep && !skip(s) && (s.line() || grace) && s.distance() > min && s.distance() <= SHOOT_KEEP;
    }

    public static Plan plan(List<Seen> seen, int target, boolean drawing, boolean grace, int backing, int cornered, boolean keep) {
        // 1. out of a lit creeper's 7 (or one with charge whose line is on us): it blows, and drops nothing
        Seen leave = null;
        for (Seen s : seen) {
            if (skip(s) && s.distance() <= CreeperStep.SWELL_STOP && (s.line() || s.lit()) && closer(s, leave)) leave = s;
        }
        if (leave != null) return new Plan(Act.LEAVE, leave.id());
        // 2. the draw under way is loosed while its creeper may still be shot
        Seen held = find(seen, target);
        if (drawing && held != null && (finishable(held) || grace && inReach(held) || kept(held, keep, grace, CreeperStep.TRIGGER))) {
            return new Plan(Act.SHOOT, held.id());
        }
        // 3. a step back under way goes on to BACK_TO; a new one from the nearest unlit creeper in view inside SHOOT_MIN
        Seen back = find(seen, backing);
        if (back != null && !skip(back) && back.distance() < BACK_TO) return new Plan(Act.BACK_OFF, back.id());
        Seen near = null;
        for (Seen s : seen) {
            if (!skip(s) && s.line() && s.distance() < SHOOT_MIN && s.id() != cornered && closer(s, near)) near = s;
        }
        if (near != null) return new Plan(Act.BACK_OFF, near.id());
        // 4. the bow: at the one it was on while it may be shot, else the nearest that may (the nearest walks in first)
        if (held != null && (shootable(held, cornered) || grace && !skip(held) && held.distance() >= SHOOT_MIN && held.distance() <= SHOOT_MAX
                || kept(held, keep, grace, SHOOT_MIN - 1e-9))) {
            return new Plan(Act.SHOOT, held.id());
        }
        Seen shot = null;
        for (Seen s : seen) {
            if (shootable(s, cornered) && closer(s, shot)) shot = s;
        }
        if (shot != null) return new Plan(Act.SHOOT, shot.id());
        // 5. the nearest one the walk may go to: walked up to from beyond APPROACH, waited for (to walk in, or into view) within
        Seen go = null;
        for (Seen s : seen) {
            if (!skip(s) && s.approachable() && closer(s, go)) go = s;
        }
        if (go == null) return new Plan(Act.NONE, -1);
        return new Plan(go.distance() > APPROACH ? Act.APPROACH : Act.WAIT, go.id());
    }

    // a node of the walk's path ({x, y, z} block corners, the walker in the middle) within PATH_CLEAR of a creeper ({x, y, z}):
    // the index of that creeper, -1 for none
    public static int pathNear(List<int[]> nodes, List<double[]> creepers) {
        return pathNear(nodes, creepers, null);
    }

    // (Tuning creeper_way_out, a fault fix of 24 Dec 2026, on) a walk that comes no nearer to a creeper than the buddy stands now
    // does not pass it: with a creeper within PATH_CLEAR behind rock the node the buddy stood on stopped every walk, those away
    // from it too, and one hunt stood by such a creeper for six minutes until its order gave up
    public static final double WAY_NEARER = 0.5;

    public static boolean wayOutOn() {
        return Tuning.get("creeper_way_out", 0) > 0;
    }

    // `me` = the buddy's feet for creeper_way_out, null without it
    public static int pathNear(List<int[]> nodes, List<double[]> creepers, double[] me) {
        for (int[] n : nodes) {
            double nx = n[0] + 0.5, ny = n[1], nz = n[2] + 0.5;
            for (int i = 0; i < creepers.size(); i++) {
                double[] c = creepers.get(i);
                double dx = nx - c[0], dy = ny - c[1], dz = nz - c[2];
                double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (d > PATH_CLEAR) continue;
                if (me != null) {
                    double mx = me[0] - c[0], my = me[1] - c[1], mz = me[2] - c[2];
                    if (d > Math.sqrt(mx * mx + my * my + mz * mz) - WAY_NEARER) continue;
                }
                return i;
            }
        }
        return -1;
    }

    // why the order gives up, or null: BLASTS blasts that hurt, or DRY_TICKS of the hunt without a gunpowder
    public static String giveUpWhy(int blasts, long dryTicks) {
        return giveUpWhy(blasts, dryTicks, false);
    }

    // (Tuning creeper_dry_engaged, a fix of 30 Nov 2026, on) the dry clock waits while a creeper is engaged, up to DRY_GRACE_TICKS
    // more: a give-up came one second after the hunt engaged a creeper (box 2, the kruit2 smoke, run 2)
    public static final long DRY_GRACE_TICKS = 2400;

    // (Tuning creeper_dry_kill, a fix of 1 Dec 2026, on) the dry clock counts from the last gunpowder or the last kill: a tnt order
    // gave up with 8 of its 10 gunpowder 655 blocks from the base while creepers still fell, five of eleven kills with no drop
    // (box 1, draw run 91)
    public static boolean dryKillOn() {
        return Tuning.get("creeper_dry_kill", 0) > 0;
    }

    public static boolean dryEngagedOn() {
        return Tuning.get("creeper_dry_engaged", 0) > 0;
    }

    public static String giveUpWhy(int blasts, long dryTicks, boolean engagedNow) {
        if (blasts >= BLASTS) return blasts + " creeper blasts hurt the buddy";
        if (engagedNow && dryTicks < DRY_TICKS + DRY_GRACE_TICKS) return null;
        if (dryTicks >= DRY_TICKS) return dryTicks / 1200 + " game minutes of the creeper hunt without a gunpowder";
        return null;
    }

    // (Tuning creeper_dry_dusk, a fix of 17 Dec 2026, on) the dry give-up waits for the dark when it is near: creepers come out on
    // the surface at nightfall, and the order gave up minutes before it or just after. Of 148 hunts where the night stays, 9 of
    // the 19 give-ups fell from five minutes before dusk on with less than five dark minutes in them, and 19 of the 25 hunts
    // that walked into the dusk dry had gunpowder within ten minutes, 15 of them within three
    public static final String DUSK_SWITCH = "creeper_dry_dusk";
    // the clock of the day at nightfall and at first light, and how long before nightfall the wait may begin (five minutes)
    public static final long NIGHTFALL = 13_000;
    public static final long FIRST_LIGHT = 23_000;
    public static final long DUSK_NEAR = 6_000;
    // dry minutes in the dark that are enough to give up on (five), and the dry clock's end whatever the hour (twenty minutes)
    public static final long DARK_ENOUGH = 6_000;
    public static final long DRY_MOST = 24_000;

    public static boolean duskOn() {
        return Tuning.get(DUSK_SWITCH, 0) > 0;
    }

    public static boolean dark(long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        return t >= NIGHTFALL && t < FIRST_LIGHT;
    }

    // whether a hunt that is dry this long, this much of it in the dark, goes on for the night
    public static boolean waitsForDark(long dryTicks, long darkTicks, long dayTime) {
        if (dryTicks >= DRY_MOST || darkTicks >= DARK_ENOUGH) return false;
        long t = Math.floorMod(dayTime, 24000L);
        return t >= NIGHTFALL - DUSK_NEAR && t < FIRST_LIGHT;
    }

    // (Tuning creeper_day_below, off: test kruitdag, the critic's way of 30 Nov 2026) by day the walk goes to a creeper the client
    // tracks at any height when a path reaches it, not only within APPROACH_DY. nothing spawns on the surface by day (block light 0
    // and a dark sky needed) and on the rig the night ends in seconds once one trainee sleeps, but the cave cap stays full and the
    // tracker sees those creepers through the rock: the hunt passed them over and wandered the empty surface, 7 of 7 orders given
    // up after 10 dry minutes (box 2, the kruit3 smoke). the walk still ends APPROACH off, and one with no line there is set aside
    // after LINE_WAIT_TICKS as now
    public static boolean dayBelowOn() {
        return Tuning.get("creeper_day_below", 0) > 0;
    }

    // day by the clock of the day (0 is sunrise; the sky darkens from about 12,500), the height limit of the walk by day and night
    public static boolean day(long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        return t < 12500;
    }

    public static double approachDy(boolean dayBelow, boolean day, boolean walkedTo) {
        if (dayBelow && day) return Double.MAX_VALUE;
        return walkedTo ? APPROACH_DY_KEEP : APPROACH_DY;
    }

    // (Tuning creeper_drop_fetch, a fix of 30 Nov 2026, on) gunpowder lying within DROP_FETCH (WalkCost.estimate: across plus 4 a
    // block of height) is fetched by the hunt itself when no creeper is to be shot or stepped from. ResourceTask's own pickup walks
    // only to a drop within 32 by that measure, and a creeper shot 13 blocks off and a few blocks lower left its 2 gunpowder lying
    // while the hunt went on (box 2, the kruit3 smoke: 2 lying at 2 s and still at 15 s, the buddy 53 blocks off by then). a drop
    // fetched for DROP_FETCH_TICKS with no gunpowder gained is left (set aside by its entity)
    public static final double DROP_FETCH = 64;
    public static final long DROP_FETCH_TICKS = 600;

    public static boolean dropFetchOn() {
        return Tuning.get("creeper_drop_fetch", 0) > 0;
    }

    public static boolean dropWorthFetch(double dx, double dy, double dz) {
        return WalkCost.estimate(dx, dy, dz) <= DROP_FETCH;
    }

    // (Tuning creeper_approach_watch, a fix of 30 Nov 2026, on) a walk up to a creeper that comes no closer than its best by
    // a block in APPROACH_STALL_TICKS, counted from its first tick and through the ticks the plan looked elsewhere, sets the
    // creeper aside: the plan flipped between the walk and the search every one or two seconds for 7.5 of the 10 dry minutes
    // with the buddy standing still (box 2, the kruit2 smoke run 1; box 2 t2 the same, 152 path searches). the creeper walked
    // to also keeps APPROACH_DY_KEEP of height while it is the one walked to
    public static final long APPROACH_STALL_TICKS = 300;
    public static final double APPROACH_DY_KEEP = APPROACH_DY + 2;

    public static boolean approachWatchOn() {
        return Tuning.get("creeper_approach_watch", 0) > 0;
    }

    // (Tuning creeper_approach_anchor, a fix of 7 Dec 2026, on) the height of the creeper walked to is measured from where its walk
    // began, not from the buddy's feet: a creeper on a slope 8 below sat at APPROACH_DY_KEEP, each step of the walk lifted the buddy
    // a block over it, the search stepped back down, and walk and search flipped every 1 to 3 s; the search's wander then led 50
    // blocks away from a creeper 27 off, and five creepers were set aside in nine minutes with no walk closer than 29 blocks
    // (cascade, mobs1 run 14, a gunpowder order given up after 10 dry minutes). The band stays as deep as at the walk's start
    public static boolean approachAnchorOn() {
        return Tuning.get("creeper_approach_anchor", 0) > 0;
    }

    // (Tuning creeper_bow_line, a fix of 7 Dec 2026, on) the hunt's line to a creeper is the bow's own (ForcedBowTask.shotLine: the
    // middle and the aim point clear, no other body on the way), for the plan and for an engaged creeper's lost rule. With the
    // middle alone the plan chose the bow at a creeper in a cave whose aim point the roof blocked, the bow stood on "no line", and
    // the engaged creeper was never lost: 7.8 game minutes with no arrow loosed until the dry give-up (cascade, mobs2 run 66)
    public static boolean bowLineOn() {
        return Tuning.get("creeper_bow_line", 0) > 0;
    }

    // (Tuning creeper_aside_grow, a fix of 7 Dec 2026, on) a creeper set aside again is set aside twice as long as the time before,
    // up to ASIDE_GROW_MAX times ASIDE_TICKS: a cave group of six with no line from within APPROACH came back to the walk every
    // minute, 21 set-asides and no shot in the last 10 game minutes before the dry give-up (cascade, mobs2 run 76)
    public static final int ASIDE_GROW_MAX = 8;

    public static boolean asideGrowOn() {
        return Tuning.get("creeper_aside_grow", 0) > 0;
    }

    // how long a creeper set aside for the `times`-th time (from 1) stays aside: ASIDE_TICKS, doubled each time with grow
    public static long asideTicks(boolean grow, int times) {
        if (!grow || times <= 1) return ASIDE_TICKS;
        return ASIDE_TICKS * Math.min(ASIDE_GROW_MAX, 1L << Math.min(times - 1, 10));
    }

    // (Tuning creeper_line_seek, on since its A/B block was confirmed, 8 Dec 2026) a creeper the hunt would walk up to or wait for with no line from
    // where the buddy stands gets a stand cell with the bow's line instead: a cell CELL_MIN to CELL_MAX off it at the buddy's own
    // height, walked to; with no such cell it is set aside at once. The game: a creeper takes a player as its target only with
    // sight (its target goal must see, within 16), and with no line it only strolls, so one inside APPROACH with no line never
    // comes to the buddy and the LINE_WAIT_TICKS stand was dead time. The cascade rig's logs of 5-8 Dec: 666 set-asides "no line
    // to it in 10 s within 12 blocks" against 557 kills, gunpowder 8 of 15 orders home; in run 86's last 10 minutes three
    // creepers were walked to the 12-block ring (one through 45 blocks of stone), stood 10 s with no line each and set aside, no
    // arrow. A creeper below the band (down to BELOW_MAX under the buddy) is sought the same way from the buddy's height (the
    // ledge over a cave mouth: it walks to the cliff foot and cannot come within 3 to light), never walked down to
    public static boolean lineSeekOn() {
        return Tuning.get("creeper_line_seek", 1) > 0;
    }

    // the stand cells: CELL_MIN to CELL_MAX from the creeper (3D, the cell's feet to the creeper's, as Seen.distance), CELL_CLEAR
    // from every other creeper, feet within CELL_BAND of the band's height, no drop of CELL_EDGE_DROP or more beside them (a blast's
    // push or a step back off a cliff)
    public static final double CELL_MIN = 9;
    public static final double CELL_MAX = 14;
    public static final double CELL_CLEAR = 9;
    public static final int CELL_BAND = 2;
    public static final int CELL_EDGE_DROP = 4;
    // the eye over the feet of a player standing
    public static final double EYE = 1.62;
    // a creeper this far under the buddy at most is sought from the buddy's height (the game's target range)
    public static final double BELOW_MAX = 16;
    // one search of a creeper's cells serves this long (a new one only once the buddy, the creeper or the band moved)
    public static final long CELL_SEARCH_TICKS = 20;
    // the most cells in one walk's goal (the farthest from the creeper first)
    public static final int GOAL_CELLS = 32;
    // a seek's clock keeps running through plans of another kind this short that loose no arrow (a line that flickers on the walk
    // holds the bow for ForcedBowTask's grace), and a seek ends after this long whatever else
    public static final long SEEK_GAP = 60;
    public static final long SEEK_MAX_TICKS = 900;

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    // a block as the cell search sees it: OPEN room for the body (no collision, no fluid, nothing that hurts or holds), FLOOR a top
    // to stand on, WALL any other collision, HAZARD a fluid or a block that hurts or holds (fire, magma, cobweb, powder snow, ...)
    public enum Kind { OPEN, FLOOR, WALL, HAZARD }

    public interface Grid {
        Kind at(int x, int y, int z);
    }

    // the bow's line to the creeper from the eye of a buddy standing in cell x, y, z (feet)
    public interface LineFrom {
        boolean clear(int x, int y, int z);
    }

    // a stand cell (feet block), its distance from the creeper and from the buddy (feet to feet)
    public record Cell(int x, int y, int z, double fromCreeper, double fromBuddy) {
        public boolean is(int px, int py, int pz) {
            return x == px && y == py && z == pz;
        }
    }

    // a floor below, room for the body in the feet and head blocks
    public static boolean standable(Grid g, int x, int y, int z) {
        return g.at(x, y - 1, z) == Kind.FLOOR && g.at(x, y, z) == Kind.OPEN && g.at(x, y + 1, z) == Kind.OPEN;
    }

    // how far the floor of column x, z lies under the floor of a cell with its feet at y: 0 for a wall beside or a floor level with
    // it, CELL_EDGE_DROP for that far or more (a fluid is no floor)
    static int drop(Grid g, int x, int y, int z) {
        Kind feet = g.at(x, y, z);
        if (feet == Kind.FLOOR || feet == Kind.WALL) return 0;
        for (int k = 0; k < CELL_EDGE_DROP; k++) {
            Kind below = g.at(x, y - 1 - k, z);
            if (below == Kind.FLOOR || below == Kind.WALL) return k;
        }
        return CELL_EDGE_DROP;
    }

    // an edge cell: on one of its four sides a drop of CELL_EDGE_DROP or more
    public static boolean edge(Grid g, int x, int y, int z) {
        for (int[] s : SIDES) {
            if (drop(g, x + s[0], y, z + s[1]) >= CELL_EDGE_DROP) return true;
        }
        return false;
    }

    // a cell in a 1-wide passage: the two cells of an opposite pair (east and west, or north and south) both blocked at foot or
    // head height. a creeper coming down it leaves no step aside
    public static boolean narrow(Grid g, int x, int y, int z) {
        return blocked(g, x + 1, y, z) && blocked(g, x - 1, y, z) || blocked(g, x, y, z + 1) && blocked(g, x, y, z - 1);
    }

    private static boolean blocked(Grid g, int x, int y, int z) {
        return g.at(x, y, z) != Kind.OPEN || g.at(x, y + 1, z) != Kind.OPEN;
    }

    // the stand cells with the bow's line to a creeper at cx, cy, cz (feet), around it in its ring and in the band's five layers
    // (bandY +- CELL_BAND), away from the others ({x, y, z} feet); the floor checks come before the line, which costs the most.
    // ordered by CELL_ORDER: the farthest whole block from the creeper first, then the nearest to the buddy (bx, by, bz, feet)
    public static List<Cell> lineCells(Grid g, LineFrom line, double cx, double cy, double cz, List<double[]> others, int bandY,
                                       double bx, double by, double bz) {
        List<Cell> out = new ArrayList<>();
        int r = (int) Math.ceil(CELL_MAX);
        int x0 = (int) Math.floor(cx), z0 = (int) Math.floor(cz);
        for (int y = bandY - CELL_BAND; y <= bandY + CELL_BAND; y++) {
            for (int x = x0 - r; x <= x0 + r; x++) {
                for (int z = z0 - r; z <= z0 + r; z++) {
                    double d = dist(x + 0.5, y, z + 0.5, cx, cy, cz);
                    if (d < CELL_MIN || d > CELL_MAX || nearOther(x + 0.5, y, z + 0.5, others)) continue;
                    if (!standable(g, x, y, z) || edge(g, x, y, z) || narrow(g, x, y, z)) continue;
                    if (!line.clear(x, y, z)) continue;
                    out.add(new Cell(x, y, z, d, dist(x + 0.5, y, z + 0.5, bx, by, bz)));
                }
            }
        }
        out.sort(CELL_ORDER);
        return out;
    }

    // farthest from the creeper by whole blocks first (more arrows before it walks in from there), the nearest to the buddy next
    public static final Comparator<Cell> CELL_ORDER = Comparator.comparingInt((Cell c) -> -(int) Math.floor(c.fromCreeper()))
            .thenComparingDouble(Cell::fromBuddy);

    // the one cell to pick when one must be: the first by CELL_ORDER
    public static Cell farthest(List<Cell> cells) {
        Cell best = null;
        for (Cell c : cells) {
            if (best == null || CELL_ORDER.compare(c, best) < 0) best = c;
        }
        return best;
    }

    // how far the buddy's feet (bx, by, bz) are from a cell's
    public static double toCell(Cell c, double bx, double by, double bz) {
        return dist(c.x() + 0.5, c.y(), c.z() + 0.5, bx, by, bz);
    }

    // the cell nearest the buddy's feet now, null for none
    public static Cell nearest(List<Cell> cells, double bx, double by, double bz) {
        Cell best = null;
        double bestD = Double.MAX_VALUE;
        for (Cell c : cells) {
            double d = toCell(c, bx, by, bz);
            if (d < bestD) {
                best = c;
                bestD = d;
            }
        }
        return best;
    }

    // the walk's goal out of the cells (in CELL_ORDER): the ones whose straight way from the buddy (bx, bz) keeps PATH_CLEAR off the
    // creeper (cx, cz) across the ground, all when none does (the walk's own path watch stops what passes it), GOAL_CELLS at most
    public static List<Cell> goalCells(List<Cell> cells, double bx, double bz, double cx, double cz) {
        List<Cell> clear = new ArrayList<>();
        for (Cell c : cells) {
            if (segmentDistance(bx, bz, c.x() + 0.5, c.z() + 0.5, cx, cz) >= PATH_CLEAR) clear.add(c);
        }
        List<Cell> from = clear.isEmpty() ? cells : clear;
        return new ArrayList<>(from.subList(0, Math.min(GOAL_CELLS, from.size())));
    }

    // the distance across the ground from point p to the segment a-b
    static double segmentDistance(double ax, double az, double bx, double bz, double px, double pz) {
        double dx = bx - ax, dz = bz - az;
        double len = dx * dx + dz * dz;
        double t = len <= 1e-9 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (pz - az) * dz) / len));
        double qx = ax + t * dx - px, qz = az + t * dz - pz;
        return Math.sqrt(qx * qx + qz * qz);
    }

    private static boolean nearOther(double x, double y, double z, List<double[]> others) {
        for (double[] o : others) {
            if (dist(x, y, z, o[0], o[1], o[2]) < CELL_CLEAR) return true;
        }
        return false;
    }

    private static double dist(double ax, double ay, double az, double bx, double by, double bz) {
        double dx = ax - bx, dy = ay - by, dz = az - bz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // where a creeper lies against the walk's height band (refY +- dyMax): IN it (walked up to or waited for as before), BELOW it
    // and no deeper than BELOW_MAX under the buddy's feet (with creeper_line_seek sought from the buddy's height, never walked
    // down to), OUT (above the band, or deeper)
    public enum Band { IN, BELOW, OUT }

    public static Band band(double creeperY, double refY, double dyMax, double playerY) {
        double dy = creeperY - refY;
        if (Math.abs(dy) <= dyMax) return Band.IN;
        if (dy < 0 && playerY - creeperY <= BELOW_MAX) return Band.BELOW;
        return Band.OUT;
    }

    // (creeper_line_seek) the clock of the walk to one creeper's line cells. begun at the seek's first tick, and begun again for
    // another creeper, after an arrow, or after a gap of more than SEEK_GAP: a short plan of another kind that looses no arrow
    // keeps it running, so a line that flickers on the walk (the bow held a moment) does not start a fresh wait each time. the
    // seek ends LINE_WAIT_TICKS after the buddy first stood in a cell, SEEK_MAX_TICKS after its start, or once the way to the
    // nearest cell gained no block in APPROACH_STALL_TICKS
    public static final class SeekClock {
        private int _id = -1;
        private long _since;
        private long _last = Long.MIN_VALUE;
        private int _arrows;
        private long _atCell = Long.MIN_VALUE;
        private double _best = Double.NaN;
        private long _bestAt;

        // a tick of the seek of creeper id, with the arrows the order has loosed so far; true when the clock began anew
        public boolean tick(int id, long now, int arrowsUsed) {
            boolean fresh = id != _id || arrowsUsed != _arrows || GameClock.since(_last, now) > SEEK_GAP;
            if (fresh) {
                _id = id;
                _since = now;
                _arrows = arrowsUsed;
                _atCell = Long.MIN_VALUE;
                _best = Double.NaN;
                _bestAt = now;
            }
            _last = now;
            return fresh;
        }

        public int id() {
            return _id;
        }

        // the seek of creeper id is under way: its clock ran within SEEK_GAP
        public boolean live(int id, long now) {
            return id == _id && GameClock.since(_last, now) <= SEEK_GAP;
        }

        public void reset() {
            _id = -1;
        }

        // the buddy stands in a cell: the first such tick starts the wait at the cell
        public void atCell(long now) {
            if (_atCell == Long.MIN_VALUE) _atCell = now;
        }

        public boolean arrived() {
            return _atCell != Long.MIN_VALUE;
        }

        // the way to the nearest cell now (blocks), on a tick off the cells: whether it gained no block for APPROACH_STALL_TICKS
        public boolean stalled(double toCell, long now) {
            if (Double.isNaN(_best) || toCell <= _best - 1) {
                _best = toCell;
                _bestAt = now;
                return false;
            }
            return GameClock.since(_bestAt, now) >= APPROACH_STALL_TICKS;
        }

        public double best() {
            return _best;
        }

        // a walk to other cells (the creeper strolled): the way's best is measured anew, the seek's own time runs on
        public void newWay(long now) {
            _best = Double.NaN;
            _bestAt = now;
        }

        // why the seek ends now by its time, null while it goes on
        public String over(long now) {
            if (arrived() && GameClock.since(_atCell, now) >= LINE_WAIT_TICKS) {
                return "no line to it in " + LINE_WAIT_TICKS / 20 + " s at a cell with the bow's line";
            }
            if (GameClock.since(_since, now) >= SEEK_MAX_TICKS) {
                return "no cell with the bow's line reached in " + SEEK_MAX_TICKS / 20 + " s";
            }
            return null;
        }
    }

    // the height a creeper's band is measured from: the walk's start for the creeper walked to (once known), the buddy's feet else
    public static double approachRefY(boolean anchor, boolean walkedTo, double fromY, double playerY) {
        return anchor && walkedTo && !Double.isNaN(fromY) ? fromY : playerY;
    }

    // (Tuning creeper_seek_anchor, a fix of 27 Dec 2026, on) the walk to a cell with the bow's line holds its creeper's height band from where that walk
    // began, as creeper_approach_anchor does for the walk up to one. a step up on the way took the creeper out of the band, the next one 60
    // off was sought, that way stepped down again: 81 turns in 69 s, and each turn began the seek's clocks anew (cascade, mobs40 run 61)
    public static boolean seekAnchorOn() {
        return Tuning.get("creeper_seek_anchor", 0) > 0;
    }

    // whether the walk to a creeper has stalled: no gain of a block on best since `since`, for APPROACH_STALL_TICKS
    public static boolean approachStalled(double best, double now, long since, long tick) {
        return now > best - 1 && GameClock.since(since, tick) >= APPROACH_STALL_TICKS;
    }

    // how an engaged creeper's part ended
    public enum End {
        SHOT("shot dead"), STRUCK("killed by a blow"), DIED("died"), BLOWN("blown"), LOST("lost");

        public final String text;

        End(String text) {
            this.text = text;
        }
    }

    // dead in the world: by the last hit on it, an arrow, a player's blow, or something else
    public static End dead(boolean byArrow, boolean byBlow) {
        return byArrow ? End.SHOT : byBlow ? End.STRUCK : End.DIED;
    }

    // gone from the world alive: with charge in its fuse and near, it blew; else it left the client's view (lost)
    public static End gone(boolean fusing, double distance) {
        return fusing && distance <= BLOWN_RANGE ? End.BLOWN : End.LOST;
    }

    // still in the world, but out of the hunt: no line for LOST_TICKS, or past LOST_RANGE
    public static boolean lost(long unseenTicks, double distance) {
        return unseenTicks >= LOST_TICKS || distance > LOST_RANGE;
    }

    // a line of the game log, in the combat lines' way: a prefix, the dimension in brackets
    public static String line(String dimension, String text) {
        return "creeper hunt: [" + dimension + "] " + text;
    }

    public static String num(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static boolean closer(Seen s, Seen best) {
        return best == null || s.distance() < best.distance();
    }

    private static Seen find(List<Seen> seen, int id) {
        if (id < 0) return null;
        for (Seen s : seen) if (s.id() == id) return s;
        return null;
    }

    // one creeper the bow was put on: when and how far, the arrows that left the bag at it, and how it was last seen
    public static final class Engagement {
        public final int id;
        public final long since;
        public final double from;
        public int arrows;
        public double distance;
        public boolean fusing;
        public long seenAt;

        Engagement(int id, long now, double distance) {
            this.id = id;
            this.since = now;
            this.from = distance;
            this.distance = distance;
            this.seenAt = now;
        }
    }

    // the order's tally: when the hunt began and last ran, the game time hunted without a gunpowder, the blasts that hurt, the
    // creepers engaged and how each ended, the arrows, and the give-up. MC-free; CreeperBowHuntTask.watch feeds it every tick
    public static final class Tally {
        private long _since = -1;
        private long _lastHunt = Long.MIN_VALUE;
        private long _lastWatch = Long.MIN_VALUE;
        private long _dry;
        // (creeper_dry_dusk) the part of it in the dark, and whether the wait for the dark was said
        private long _dryDark;
        private boolean _waits;
        private int _gunpowder = -1;
        private int _arrows = -1;
        private int _blasts;
        private double _hpLost;
        private int _arrowsUsed;
        private final Map<End, Integer> _ends = new LinkedHashMap<>();
        private final Map<Integer, Engagement> _engaged = new LinkedHashMap<>();
        private int _target = -1;
        private String _giveUp;
        private boolean _gaveUp;
        private long _giveUpAt;
        // the order's task stopped for a give-up nobody took (once an order)
        private boolean _stopped;
        // the last damage source seen on the buddy (by identity: each hit is a new one), the health a tick ago, and a blast
        // being read: its tick and the health before it, the lowest since
        private Object _lastSource;
        private double _health = -1;
        private long _blastAt = Long.MIN_VALUE;
        private double _blastBefore, _blastLow;

        public void reset() {
            _since = -1;
            _lastHunt = Long.MIN_VALUE;
            _lastWatch = Long.MIN_VALUE;
            dryAgain();
            _gunpowder = -1;
            _arrows = -1;
            _blasts = 0;
            _hpLost = 0;
            _arrowsUsed = 0;
            _ends.clear();
            _engaged.clear();
            _target = -1;
            _giveUp = null;
            _gaveUp = false;
            _giveUpAt = 0;
            _stopped = false;
            _lastSource = null;
            _health = -1;
            _blastAt = Long.MIN_VALUE;
        }

        // the hunt's task ticked; true on the first tick of this order's hunt
        public boolean hunted(long now) {
            _lastHunt = now;
            if (_since >= 0) return false;
            _since = now;
            return true;
        }

        public boolean begun() {
            return _since >= 0;
        }

        // the hunt under way: its task ticked within HUNT_GAP
        public boolean live(long now) {
            return _lastHunt != Long.MIN_VALUE && GameClock.since(_lastHunt, now) <= HUNT_GAP;
        }

        // one watch tick: the clock without a gunpowder runs while the hunt is under way (a gap between two watches counts up to
        // HUNT_GAP)
        public void watched(long now) {
            watched(now, false);
        }

        public void watched(long now, boolean dark) {
            if (live(now) && _lastWatch != Long.MIN_VALUE) {
                long step = Math.min(GameClock.since(_lastWatch, now), HUNT_GAP);
                _dry += step;
                if (dark) _dryDark += step;
            }
            _lastWatch = now;
        }

        private void dryAgain() {
            _dry = 0;
            _dryDark = 0;
            _waits = false;
        }

        public long dry() {
            return _dry;
        }

        // the gunpowder in the bag now: what it rose by (0 for none, and on the first look); a rise starts the clock again
        public int gunpowder(int count) {
            int before = _gunpowder;
            _gunpowder = count;
            if (before < 0 || count <= before) return 0;
            dryAgain();
            return count - before;
        }

        // the arrows in the bag now: what left it since the last look goes on the creeper the bow is on. a rise (arrows picked up)
        // counts for nothing, and so does a drop of more than ARROWS_A_TICK at once: a bow looses one, more is a stack thrown or
        // stored
        public int arrows(int count) {
            int before = _arrows;
            _arrows = count;
            if (before < 0 || count >= before || before - count > ARROWS_A_TICK) return 0;
            int used = before - count;
            _arrowsUsed += used;
            Engagement e = _engaged.get(_target);
            if (e != null) e.arrows += used;
            return used;
        }

        // the bow is on this creeper now; true when it is new to the hunt (engaged)
        public boolean target(int id, long now, double distance) {
            _target = id;
            if (_engaged.containsKey(id)) return false;
            _engaged.put(id, new Engagement(id, now, distance));
            return true;
        }

        public int target() {
            return _target;
        }

        public List<Engagement> engaged() {
            return new ArrayList<>(_engaged.values());
        }

        // an engaged creeper's part is over: counted, and out of the book
        public Engagement end(int id, End how) {
            Engagement e = _engaged.remove(id);
            if (e == null) return null;
            _ends.merge(how, 1, Integer::sum);
            if (_target == id) _target = -1;
            // (Tuning creeper_dry_kill) a kill starts the dry clock again: a creeper drops 0 to 2, so a kill with none is luck,
            // not a hunt that has stopped working
            if (dryKillOn() && (how == End.SHOT || how == End.STRUCK)) dryAgain();
            return e;
        }

        public int ends(End how) {
            return _ends.getOrDefault(how, 0);
        }

        // a hit on the buddy, by its source (identity) and whether it is a blast; health = health and absorption now. a new
        // blast is read for BLAST_READ_TICKS: the hp it took is the drop from the tick before it to the lowest since. returns
        // the hp of a blast whose reading ended this tick (0 for a blast that took nothing), -1 for none
        public double hit(long now, Object source, boolean blast, double health) {
            double out = -1;
            if (_blastAt != Long.MIN_VALUE) {
                _blastLow = Math.min(_blastLow, health);
                if (GameClock.since(_blastAt, now) >= BLAST_READ_TICKS || health <= 0) {
                    out = Math.max(0, _blastBefore - _blastLow);
                    _blastAt = Long.MIN_VALUE;
                    if (out > 0) {
                        _blasts++;
                        _hpLost += out;
                    }
                }
            }
            if (source != null && source != _lastSource && blast && _blastAt == Long.MIN_VALUE) {
                _blastAt = now;
                _blastBefore = _health < 0 ? health : Math.max(_health, health);
                _blastLow = health;
            }
            _lastSource = source;
            _health = health;
            return out;
        }

        public int blasts() {
            return _blasts;
        }

        public double hpLost() {
            return _hpLost;
        }

        public int arrowsUsed() {
            return _arrowsUsed;
        }

        // the give-up, once an order: its reason the first time a count reaches its limit, null otherwise
        public String check(long now) {
            return check(now, -1);
        }

        // dayTime the clock of the day, -1 for a give-up that does not wait for the dark (creeper_dry_dusk)
        public String check(long now, long dayTime) {
            if (_gaveUp) return null;
            String why = giveUpWhy(_blasts, _dry, dryEngagedOn() && !_engaged.isEmpty());
            if (why == null) return null;
            if (dayTime >= 0 && _blasts < BLASTS && waitsForDark(_dry, _dryDark, dayTime)) {
                _waits = true;
                return null;
            }
            _gaveUp = true;
            _giveUp = why;
            _giveUpAt = now;
            return why;
        }

        public boolean gaveUp() {
            return _gaveUp;
        }

        // a dry give-up waits for the dark now
        public boolean waits() {
            return _waits;
        }

        // the reason for whoever ends the order (the buddy's Obtain), once; null when there is none waiting. only the one who
        // ends the order takes it: the task's own stop (untaken) leaves it
        public String take() {
            String why = _giveUp;
            _giveUp = null;
            return why;
        }

        // a give-up nobody took within GIVE_UP_UNTAKEN_TICKS, true once: the order's task stops then, and the reason stays
        // for take
        public boolean untaken(long now) {
            if (_stopped || _giveUp == null || GameClock.since(_giveUpAt, now) < GIVE_UP_UNTAKEN_TICKS) return false;
            _stopped = true;
            return true;
        }

        // the counts, for the end of each line
        public String totals() {
            return "shot " + ends(End.SHOT) + ", struck " + ends(End.STRUCK) + ", died " + ends(End.DIED) + ", blown " + ends(End.BLOWN)
                    + ", lost " + ends(End.LOST) + ", arrows " + _arrowsUsed + ", blasts " + _blasts + ", " + num(_hpLost) + " hp lost, "
                    + num(_dry / 1200.0) + " game minutes without gunpowder";
        }
    }
}
