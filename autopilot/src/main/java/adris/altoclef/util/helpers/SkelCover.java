package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// (the buddy's fork, Tuning skel_cover and skel_close_rule, fixes of 13 Nov 2026, on) the overworld's skeletons, the rules with
// no minecraft in them: SkelCoverTask asks the world and places or digs, CombatBrain holds the cover (Hold), CombatCommit asks
// the close rule before a walk up to one. test heel's first 18 runs: skeletons killed 5, each time with 44 to 400 cobblestone
// in the bag. the buddy stood in a skeleton's line after a run ended clear, while healing or with nothing running, and walked
// up to skeletons hurt, without armour or with others in sight. the nether keeps its own rules: nothing here is asked there
public final class SkelCover {
    private SkelCover() {
    }

    // under this hp a skeleton with a line on the buddy is met from cover; the hold lets go at it too
    public static final float HP_LINE = 18;
    // a skeleton this close with a line counts (its bow reaches 15 and it walks in)
    public static final double RANGE = 16;
    // a walk up to a skeleton only from this hp
    public static final float CLOSE_HP = 16;
    // out of cover once no skeleton of the kinds is within LEAVE_RANGE for LEAVE_TICKS (5 s)
    public static final double LEAVE_RANGE = 20;
    public static final long LEAVE_TICKS = 100;
    // no hp back for this long (a meal under way counts as progress): regen is not happening, out of cover (60 s), and no
    // cover again for RETRY_STALL_TICKS (30 s); a cover that could not be had is not tried again for RETRY_FAILED_TICKS (10 s)
    public static final long STALL_TICKS = 1200;
    public static final long RETRY_STALL_TICKS = 600;
    public static final long RETRY_FAILED_TICKS = 200;
    // (cover_ground_retry) the rest after a cover that failed for being off the ground, how often in RETRY_FAILED_TICKS, its words
    public static final long GROUND_RETRY_TICKS = 10;
    public static final int GROUND_TRIES = 2;
    public static final String OFF_GROUND = "off the ground";
    // (box_strike_cell) a pillbox given up that a mob in a side's cell had kept open: the same short rest, once in RETRY_FAILED_TICKS
    public static final String MOB_IN_SIDE = "a mob kept a side open";

    public static boolean coverOn() {
        return Tuning.get("skel_cover", 0) > 0;
    }

    // the arrow shield stays down while a block of the cover goes in (its click), and with cover_dig_no_shield (a fault fix of
    // 13 Dec 2026, on) while the cover's hole is dug: a raised shield is an item in use, and a player using an item breaks no
    // block, so the shield's stand held the dig still. realfort-mobs11 r62 dug at a witch's cover for 6 s with skeletons
    // drawing at 7.5-15 and the shield toggling up, broke no block ("no hole (not 2 down in 6 s)"), and took three harming
    // splashes and six zombie bites there; the shield does nothing against a witch, and the arrows did about 1 each
    public static boolean coverKeepsShieldDown(boolean placing, boolean digging, boolean digKey) {
        return placing || (digKey && digging);
    }

    public static boolean digNoShieldOn() {
        return Tuning.get("cover_dig_no_shield", 0) > 0;
    }

    // (fixes of 14 Nov 2026, test heel's 23 skeleton deaths since the cover: SkelCoverTask, the Hold below, CombatCommit, CombatBrain)
    // dig_first: two down with the top shut wherever the ground digs, a pillbox from the bag where it does not, a hole with no top
    // failed, an arrow in cover the next block or the dig at once
    public static boolean digFirstOn() {
        return Tuning.get("skel_cover_dig_first", 0) > 0;
    }

    // hold: out of cover at full hp, or at the hp line once no skeleton has had a line for LINE_GONE_TICKS; the stall waits for
    // no line and no skeleton within RANGE
    public static boolean holdOn() {
        return Tuning.get("skel_cover_hold", 0) > 0;
    }

    // (cover_night_hold) at night the far exit waits for full hp (Hold.nightFacts)
    public static boolean nightHoldOn() {
        return Tuning.get("cover_night_hold", 0) > 0;
    }

    // (Tuning night_hole_bedless, off; an A/B's B arm turns it on) a cover taken on the surface at night is held until dawn
    // (Hold.nightHoleFacts): the hp exits, the far exit and the stall's exits wait for the day, and only the cover's own
    // give-up (an arrow in the shut hole and the like) or a run or a fight taking over (hurt in there by what got in) lets go
    // before it. the cover let go at 18 hp after 5 s with no line in the dark ("out of cover: hp 18.3, no line for 5 s"), and
    // the buddy with no armour was shot or swarmed out there ("RUN from 3 zombies, 2 skeletons (hp 4)"): about 51 of 132
    // deaths before the iron tools in whole runs were on the surface at night with no shelter
    public static boolean nightHoleOn() {
        return Tuning.get("night_hole_bedless", 0) > 0;
    }

    // (Tuning cover_low_dig, a fix of 14 Nov 2026, on) at LOW_DIG_HP or less the cover's give-up for an arrow in the shut hole,
    // arrows in the finished pillbox or a pillbox with no block in digs two down where the buddy stands and shuts the top, once a
    // cover, in place of the give-up and the run after it: since heel-17 the cover gave up in 4 of 23 runs (1 of 48 before) and
    // the buddy ran in the open at 6 to 7 hp and died
    public static final float LOW_DIG_HP = 8;

    public static boolean lowDigOn() {
        return Tuning.get("cover_low_dig", 0) > 0;
    }

    // whether such a give-up digs in instead: the key on, not tried yet in this cover, at LOW_DIG_HP or less, on the ground, and
    // the ground under the feet digs two down
    public static boolean lowDig(boolean on, boolean tried, float hp, boolean onGround, boolean diggable) {
        return on && !tried && hp <= LOW_DIG_HP && onGround && diggable;
    }

    // wet_fail: off the ground OFF_GROUND_TICKS in the cover task (in water) is a cover that failed, and none is offered in water
    public static boolean wetFailOn() {
        return Tuning.get("skel_cover_wet_fail", 0) > 0;
    }

    // over_runs: the dug-in cover takes the place of the low hp, crowd and unarmed runs with melee mobs about too, and a run
    // under the hp line that takes an arrow ends by digging in (CombatCommit.coverOverRun)
    public static boolean overRunsOn() {
        return Tuning.get("skel_cover_over_runs", 0) > 0;
    }

    // (pillbox_top_support, a fix of 14 Nov 2026, on: SkelCoverTask) the pillbox's top on flat bare ground: a block on a wall
    // cell's top first, clicked at the top of a jump, then the top against its side; the body to the cell's middle before a side
    public static boolean topSupportOn() {
        return Tuning.get("pillbox_top_support", 0) > 0;
    }

    // (pillbox_hold_melee, a fix of 14 Nov 2026, on: CombatCommit, CombatBrain) inside a shut cover a melee mob at the walls is no
    // reason to leave it; the aura swings at one that hits in reach with a line
    public static boolean holdMeleeOn() {
        return Tuning.get("pillbox_hold_melee", 0) > 0;
    }

    // (Tuning shut_in_meal, a fix of 19 Dec 2026, on: CombatBrain) shut in, a melee mob outside with no line to the buddy (asked by
    // the caller) is no reason to put off a meal. a creeper is one: its blast opens the walls
    public static boolean mealWalled(boolean shutIn, boolean melee, boolean creeper) {
        return shutIn && melee && !creeper && Tuning.get("shut_in_meal", 0) > 0;
    }

    // (pillbox_top_support) the body this far off the cell's middle at most on each axis before a side goes in: half the body
    // (0.3) and this stay inside the cell, so no side cell has the body in it
    public static final double CENTRE_SLACK = 0.15;
    // (pillbox_top_support) the eye this far over the wall's top before the click on it (the face is in sight from above only)
    public static final double OVER_TOP = 0.1;
    // (pillbox_top_support) jumps for the top's support at one pillbox, then no top as before
    public static final int TOP_JUMPS = 3;

    // (pillbox_top_support) which side of the pillbox (in boxSides' order) takes the top's support, -1 for none: the first whose
    // cell at the eye's height is up and whose cell over it is free for a block. topFaced: the top has a face to go against
    // already (no support wanted then)
    public static int topSupportSide(boolean topFaced, boolean[] wallUp, boolean[] overFree) {
        if (topFaced) return -1;
        for (int i = 0; i < wallUp.length && i < overFree.length; i++) {
            if (wallUp[i] && overFree[i]) return i;
        }
        return -1;
    }

    /**
     * The pillbox with its rounds spent, a side open and no ground to dig: stand on in it (true), or give it up (false; pure).
     * No cover where a shot came in, where a skeleton has a line into the open side or (pillbox_line_give_up, with the skeleton's)
     * a witch has.
     */
    public static boolean standsInOpenBox(boolean arrow, boolean witchLine, boolean skeletonLine, boolean lineGiveUp) {
        return !arrow && !skeletonLine && !(witchLine && lineGiveUp);
    }

    // (pillbox_top_support) the body off the cell's middle more than the slack on an axis: x and z the feet, cellX and cellZ the
    // cell's corner
    public static boolean offCentre(double x, double z, int cellX, int cellZ, double slack) {
        return Math.abs(x - (cellX + 0.5)) > slack || Math.abs(z - (cellZ + 0.5)) > slack;
    }

    // (pillbox_top_support) the eye over the wall's top (at wallTopY) enough to click its top face
    public static boolean eyeOverTop(double eyeY, int wallTopY) {
        return eyeY >= wallTopY + OVER_TOP;
    }

    // (skel_cover_hold) the hp the cover lets go at whatever a skeleton does (a player's full bar)
    public static final float FULL_HP = 20;
    // (skel_cover_hold) a line gone this long (5 s) is gone: the hp line and the stall may let go then
    public static final long LINE_GONE_TICKS = 100;
    // (skel_cover_hold) the stall stays this much longer at most while a skeleton is about (4 minutes)
    public static final long STALL_CAP_TICKS = 4800;
    // (cover_exit_near) how long a due hp exit waits on a skeleton within RANGE at most
    public static final long NEAR_HOLD_TICKS = 800;
    // (skel_cover_wet_fail) off the ground this long in the cover task (1 s): in water, the cover cannot be had
    public static final long OFF_GROUND_TICKS = 20;
    // (skel_cover_over_runs) a creeper within this is the run's, never the hole's
    public static final double CREEPER_RANGE = 6;

    public static boolean closeOn() {
        return Tuning.get("skel_close_rule", 0) > 0;
    }

    public static float hpLine() {
        return (float) Tuning.get("skel_cover_hp", HP_LINE);
    }

    public static double range() {
        return Tuning.get("skel_cover_range", RANGE);
    }

    public static float closeHp() {
        return (float) Tuning.get("skel_close_hp", CLOSE_HP);
    }

    // the kinds that shoot arrows from where they stand: the skeleton, the stray, the bogged and the parched. not the wither
    // skeleton (a melee mob), not the blaze
    public static boolean kind(String entityType) {
        return switch (entityType) {
            case "skeleton", "stray", "bogged", "parched" -> true;
            default -> false;
        };
    }

    // the cover is wanted: the overworld, alive and under the hp line, and at least one skeleton with a line within range
    public static boolean wanted(boolean overworld, float hp, int lines, float hpLine) {
        return overworld && hp > 0 && hp < hpLine && lines > 0;
    }

    // why the buddy does not walk up to the skeleton, null when it may: hp at closeHp or more, a sword, at least one armour piece
    // worn and no other skeleton with a line within range (by sight, hit yet or not)
    public static String closeRefusal(float hp, boolean sword, int armour, int otherLines, float closeHp, double range) {
        if (hp < closeHp) return String.format(Locale.ROOT, "hp %.1f, under %.0f", hp, closeHp);
        if (!sword) return "no sword";
        if (armour <= 0) return "no armour on";
        if (otherLines > 0) return otherLines + (otherLines == 1 ? " more skeleton" : " more skeletons") + " with a line within " + Math.round(range);
        return null;
    }

    // (skel_cover_dig_first) how the cover goes up where the buddy stands
    public enum Way {
        // the buddy's two cells walled on the four sides and roofed already
        SHUT,
        // two down and the top shut with the dug block
        DIG,
        // a pillbox from the bag: a block at the eye's height on the four sides and the top where it has a face to go against
        BOX,
        // no block and no ground to dig
        NONE
    }

    // shut: walled and roofed already; walled: the four cells at the eye's height are solid (a hole or a nook: the top alone is
    // missing, and the bag has it); diggable: two down come out with the tools at hand and the floor holds; blocks: a full block
    // in the bag
    public static Way way(boolean shut, boolean walled, boolean diggable, boolean blocks) {
        if (shut) return Way.SHUT;
        if (walled && blocks) return Way.BOX;
        if (diggable) return Way.DIG;
        if (blocks) return Way.BOX;
        return Way.NONE;
    }

    // (skel_cover_dig_first) the pillbox's four cells at the eye's height, as {x, z} offsets from the feet, in the order they go
    // up: the side toward the skeleton dx/dz off (skeleton minus buddy) on the axis it is most along, the other axis's side
    // toward it, that axis's side away, the side away
    public static List<int[]> boxSides(double dx, double dz) {
        boolean xMain = Math.abs(dx) >= Math.abs(dz);
        int sx = dx >= 0 ? 1 : -1;
        int sz = dz >= 0 ? 1 : -1;
        int[] main = xMain ? new int[]{sx, 0} : new int[]{0, sz};
        int[] other = xMain ? new int[]{0, sz} : new int[]{sx, 0};
        return List.of(main, other, new int[]{-other[0], -other[1]}, new int[]{-main[0], -main[1]});
    }

    // (skel_cover_dig_first) a hole is cover from a skeleton only with its top shut: one standing over the rim shoots straight
    // down into it (test heel: dug three deep, no top, shot in the hole)
    public static boolean holeHolds(boolean digFirst, boolean topShut) {
        return !digFirst || topShut;
    }

    // (skel_cover_wet_fail) off the ground since offSince (-1: on it) for OFF_GROUND_TICKS: the cover cannot be had here
    public static boolean offGroundFailed(long offSince, long now) {
        return offSince >= 0 && now >= offSince && now - offSince >= OFF_GROUND_TICKS;
    }

    // the block cells the line from (x0, y0, z0) to (x1, y1, z1) passes through, in order, as {x, y, z}, the cell it starts in
    // left out, up to maxDist along the line: the cells a block can take the line away in (the skeleton's sight is the ray from
    // its eye to ours, LivingEntity.hasLineOfSight)
    public static List<int[]> rayCells(double x0, double y0, double z0, double x1, double y1, double z1, double maxDist) {
        List<int[]> out = new ArrayList<>();
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1e-9) return out;
        dx /= length;
        dy /= length;
        dz /= length;
        double limit = Math.min(length, maxDist);
        int x = (int) Math.floor(x0), y = (int) Math.floor(y0), z = (int) Math.floor(z0);
        int sx = dx > 0 ? 1 : dx < 0 ? -1 : 0;
        int sy = dy > 0 ? 1 : dy < 0 ? -1 : 0;
        int sz = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        double tx = boundary(x0, x, sx, dx), ty = boundary(y0, y, sy, dy), tz = boundary(z0, z, sz, dz);
        double ux = sx == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dx);
        double uy = sy == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dy);
        double uz = sz == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dz);
        for (int i = 0; i < 64; i++) {
            double t;
            if (tx <= ty && tx <= tz) {
                t = tx;
                x += sx;
                tx += ux;
            } else if (ty <= tz) {
                t = ty;
                y += sy;
                ty += uy;
            } else {
                t = tz;
                z += sz;
                tz += uz;
            }
            // (a face at the limit itself is the far side of the last cell, not a cell of its own)
            if (t >= limit) break;
            out.add(new int[]{x, y, z});
        }
        return out;
    }

    // how far along the line the first cell face on this axis is
    private static double boundary(double start, int cell, int step, double dir) {
        if (step == 0) return Double.POSITIVE_INFINITY;
        double next = step > 0 ? cell + 1 : cell;
        return (next - start) / dir;
    }

    // the cover as it holds, once a tick (CombatBrain): taken when it is wanted and on offer (a full block in the bag, or ground
    // to dig), left when the hp is back to the line, when no skeleton of the kinds is within LEAVE_RANGE for LEAVE_TICKS, when
    // regen does not happen (STALL_TICKS), or when the cover task could not get it up. what it said goes out through takeNote.
    // (skel_cover_hold, holdRules) the hp exit is full hp, or the hp line once no skeleton has had a line for LINE_GONE_TICKS: test
    // heel's buddy let go at 18 in a skeleton's line five times; and the stall leaves only once no skeleton has had a line for
    // LINE_GONE_TICKS and none is within RANGE, STALL_CAP_TICKS later at most: four held unhit with no food and walked out of
    // the cover into the line after the stall's minute
    // (witch_cover, a fix of 14 Nov 2026, on: WitchRules) a witch's hit, or the poison with a witch within 16, takes the cover too
    // (witchFacts); a witch's line counts as a skeleton's for the hold, the hp exits wait for the poison to be over and no witch's
    // line for LINE_GONE_TICKS, and the far exit for no witch within LEAVE_RANGE and no poison either
    public static final class Hold {
        private boolean on;
        private long gainAt;
        private float lastHp;
        private long farSince = -1;
        // (cover_exit_near) since when an hp exit was due with a skeleton within RANGE, and whether that was said
        private long nearSince = -1;
        private boolean nearSaid;
        private long lineAt;
        private boolean stallSaid;
        private boolean holdRules;
        private long blockedUntil = Long.MIN_VALUE / 2;
        private long blockedFrom = Long.MIN_VALUE / 2;
        private String note;
        // (witch_cover) the witches' side, handed in before each step: the key, a witch wants the cover this tick, the poison on,
        // the witches with a line within range and the nearest of them, the nearest witch seen or not; when a witch last had a
        // line, and whether this stretch in cover was taken for a witch
        private boolean witchOn;
        private boolean witchWanted;
        private boolean poisoned;
        private int witchLines;
        private double witchLineDist = Double.POSITIVE_INFINITY;
        private double witchNearest = Double.POSITIVE_INFINITY;
        private long witchLineAt = Long.MIN_VALUE / 2;
        // (witch_strike) when a witch's cover was last left because the hp was back
        private long witchOutAt = Long.MIN_VALUE / 2;
        private boolean witch;
        // (mounted_no_run, MountRules) the mounts' side, handed in before each step: the key, a mounted melee mob wants the cover
        // this tick, the nearest mounted melee mob (infinity for none); when one was last within RANGE, and whether this stretch
        // in cover was taken for one
        private boolean mountOn;
        private boolean mountWanted;
        private double mountNearest = Double.POSITIVE_INFINITY;
        private long mountAt = Long.MIN_VALUE / 2;
        private boolean mount;
        // (Tuning cover_night_hold, a fix of 14 Nov 2026, on) at night the far exit waits for full hp, handed in before each step;
        // and whether that was said this stretch
        private boolean nightHold;
        private boolean nightSaid;
        // (Tuning night_hole_bedless, off) the key and the night by the clock, and the buddy on the surface, before each step; the
        // surface as it was when the cover was taken (the hole is under it after); whether the hold till dawn was said this stretch
        private boolean dawnKey;
        private boolean surfaceNow;
        private boolean surfaceTaken;
        private boolean dawnSaid;

        public boolean on() {
            return on;
        }

        // (cover_night_hold) the key and the night (the game's isBrightOutside false), before each step
        public void nightFacts(boolean on, boolean night) {
            nightHold = on && night;
        }

        // (night_hole_bedless) the key, the night by the clock (NightShelter.dark: the time of day, a storm by day is no night) and
        // the buddy on the surface (as close to the open sky as the night hole asks), before each step
        public void nightHoleFacts(boolean on, boolean night, boolean surface) {
            dawnKey = on && night;
            surfaceNow = surface;
        }

        // (night_hole_bedless) a cover taken on the surface held till dawn: on, the key on, night now and the surface when taken
        public boolean tillDawn() {
            return on && dawnKey && surfaceTaken;
        }

        // (skel_cover_hold) the key, handed in before each step; off in a bare hold
        public void holdRules(boolean on) {
            holdRules = on;
        }

        public String takeNote() {
            String said = note;
            note = null;
            return said;
        }

        // (witch_cover) the witches' facts, handed in before each step; all off in a bare hold
        static boolean holdWantedOn() {
            return Tuning.get("witch_cover_hold_wanted", 0) > 0;
        }

        static boolean exitNearOn() {
            return Tuning.get("cover_exit_near", 0) > 0;
        }

        public void witchFacts(boolean on, boolean wanted, boolean poisoned, int lines, double lineDist, double nearest) {
            witchOn = on;
            witchWanted = on && wanted;
            this.poisoned = on && poisoned;
            witchLines = on ? lines : 0;
            witchLineDist = lineDist;
            witchNearest = on ? nearest : Double.POSITIVE_INFINITY;
        }

        // (witch_cover) this stretch in cover was taken for a witch (its lines say "witch cover")
        public boolean witch() {
            return on && witch;
        }

        // (mounted_no_run) the mounts' facts, handed in before each step; all off in a bare hold
        public void mountFacts(boolean on, boolean wanted, double nearest) {
            mountOn = on;
            mountWanted = on && wanted;
            mountNearest = on ? nearest : Double.POSITIVE_INFINITY;
        }

        // (mounted_no_run) this stretch in cover was taken for a mounted mob, with no skeleton's line and no witch (its lines say
        // "mount cover")
        public boolean mount() {
            return on && mount;
        }

        private String name() {
            return witch ? "witch cover" : mount ? "mount cover" : "skeleton cover";
        }

        // a stall or a cover that could not be had waits its retry (a clock that went back, a new world, lets it go)
        private boolean blocked(long now) {
            return now >= blockedFrom && now < blockedUntil;
        }

        // the cover takes the buddy this tick: in it already, or wanted with cover on offer and no retry to wait for
        public boolean takes(long now, boolean wanted, boolean offered) {
            return on || (wanted && offered && !blocked(now));
        }

        // with nothing committed (no run, no fight). lines and lineDist: the skeletons with a line within range and the nearest
        // of them; nearest: the nearest skeleton of the kinds, seen or not (infinity for none); eating: a meal is under way;
        // failed: why the cover task gave up, null while it has not
        public void step(long now, boolean wanted, boolean offered, float hp, float hpLine, int lines, double lineDist,
                         double nearest, boolean eating, String failed) {
            step(now, wanted, offered, hp, hpLine, lines, lineDist, nearest, eating, failed, true, false);
        }

        // hasFood: food in the bag (the stall's note); meleeNear: (skel_cover_over_runs) a melee mob close to the dug-in cover,
        // which keeps it as a skeleton within LEAVE_RANGE does (false with the key off)
        public void step(long now, boolean wanted, boolean offered, float hp, float hpLine, int lines, double lineDist,
                         double nearest, boolean eating, String failed, boolean hasFood, boolean meleeNear) {
            if (!on) {
                if (!wanted || !offered || blocked(now)) return;
                on = true;
                gainAt = now;
                lastHp = hp;
                farSince = -1;
                nearSince = -1;
                nearSaid = false;
                nightSaid = false;
                surfaceTaken = surfaceNow;
                dawnSaid = false;
                lineAt = now;
                stallSaid = false;
                witch = witchWanted;
                witchLineAt = witchLines > 0 ? now : Long.MIN_VALUE / 2;
                mount = mountWanted && !witch && lines == 0;
                mountAt = mountNearest <= RANGE ? now : Long.MIN_VALUE / 2;
                if (mount) {
                    note = String.format(Locale.ROOT, "mount cover: a mounted mob within %.1f at %.1f hp, taking cover", mountNearest, hp);
                } else if (witch) {
                    String within = Double.isInfinite(witchLineDist) ? "" : String.format(Locale.ROOT, " within %.1f", witchLineDist);
                    note = String.format(Locale.ROOT, "witch cover: %d %s with a line%s at %.1f hp%s%s, taking cover", witchLines,
                            witchLines == 1 ? "witch" : "witches", within, hp, poisoned ? ", poisoned" : "",
                            lines > 0 ? ", " + lines + (lines == 1 ? " skeleton" : " skeletons") + " with a line" : "");
                } else {
                    note = String.format(Locale.ROOT, "skeleton cover: %d %s with a line within %.1f at %.1f hp, taking cover", lines,
                            lines == 1 ? "skeleton" : "skeletons", lineDist, hp);
                }
                return;
            }
            if (hp > lastHp || eating || now < gainAt) gainAt = now;
            lastHp = hp;
            if (lines > 0 || now < lineAt) lineAt = now;
            boolean lineGone = now - lineAt >= LINE_GONE_TICKS;
            // (witch_cover) a witch's line counts as a skeleton's for the hold, and the hp exits wait for the poison to be over
            // and no witch's line for LINE_GONE_TICKS: the poison takes about 1 hp a 1.25 s whatever the hp says now
            if (witchOn && (witchLines > 0 || now < witchLineAt)) witchLineAt = now;
            boolean witchLineGone = !witchOn || now - witchLineAt >= LINE_GONE_TICKS;
            // (Tuning witch_cover_hold_wanted, a fix of 19 Nov 2026, on) and the reason the cover was wanted for (a witch within
            // RANGE that hit lately, or the poison) over: taken for a witch with no line, the 5 s of no line held already on the
            // next step, the cover was left at full hp and taken again on the tick after, 57 times in 5 s (heel-55-mc3, live watch)
            boolean witchClear = witchLineGone && !poisoned && !(holdWantedOn() && witchWanted);
            // (mounted_no_run) and no mounted melee mob within RANGE for LINE_GONE_TICKS: it rides up in a second
            if (mountOn && (mountNearest <= RANGE || now < mountAt)) mountAt = now;
            witchClear &= !mountOn || now - mountAt >= LINE_GONE_TICKS;
            if (holdRules) {
                // (Tuning cover_exit_near, off) neither hp exit while a skeleton kind stands within RANGE (its follow range) by
                // where it stands, as the stall's exit asks, for at most NEAR_HOLD_TICKS past the moment the hp exit was due:
                // two down with the top shut there is never a line, so the hp line let the buddy out at 19 hp beside two
                // skeletons 1.4 to 4 blocks off (heel-248-mc3 r2), and the cave drill's box was left 2 s after it shut, at 20 hp
                // with three skeletons and a zombie 2 to 7 blocks off; both died on the rim. the cap keeps a skeleton behind
                // rock from holding the box for the stall's 5 minutes (the critic, 23 Nov 2026)
                boolean hpDue = witchClear && (hp >= FULL_HP || (hp >= hpLine && lineGone));
                boolean nearHold = false;
                if (hpDue && exitNearOn() && nearest <= RANGE) {
                    if (nearSince < 0 || now < nearSince) nearSince = now;
                    nearHold = now - nearSince < NEAR_HOLD_TICKS;
                    if (nearHold && !nearSaid) {
                        nearSaid = true;
                        note = String.format(Locale.ROOT, "%s: hp %.1f, but a skeleton %.1f off: the cover held up to %d s more (cover_exit_near)",
                                name(), hp, nearest, NEAR_HOLD_TICKS / 20);
                    }
                } else if (!hpDue) {
                    nearSince = -1;
                }
                if (hp >= FULL_HP && witchClear && !nearHold) {
                    hpAway(now, String.format(Locale.ROOT, "hp %.1f", hp) + witchSaid(), hp, failed);
                    return;
                }
                if (hp >= hpLine && lineGone && witchClear && !nearHold) {
                    hpAway(now, String.format(Locale.ROOT, "hp %.1f, no line for %d s", hp, LINE_GONE_TICKS / 20) + witchSaid(), hp, failed);
                    return;
                }
            } else if (hp >= hpLine && witchClear) {
                hpAway(now, String.format(Locale.ROOT, "hp %.1f", hp) + witchSaid(), hp, failed);
                return;
            }
            if (failed != null) {
                leave(now, "no cover here (" + failed + ")", failRetry(now, failed));
                return;
            }
            // (witch_cover: no witch within LEAVE_RANGE either, and the poison over) (mounted_no_run: nor a mounted mob)
            double near = Math.min(nearest, Math.min(witchNearest, mountNearest));
            // (cover_night_hold) at night the far exit stays shut until the hp is full: the cover gave way after a give-up or a
            // far exit and the buddy ran at 6 to 7 hp in the dark and died (test heel, early deaths since heel-17)
            if (near > LEAVE_RANGE && !meleeNear && !poisoned && nightHold && hp < FULL_HP) {
                farSince = -1;
                if (!nightSaid) {
                    nightSaid = true;
                    note = String.format(Locale.ROOT, "%s: no skeleton within %d, but night at %.1f hp: the far exit stays shut until the hp is full (cover_night_hold)",
                            name(), Math.round(LEAVE_RANGE), hp);
                }
            } else if (near > LEAVE_RANGE && !meleeNear && !poisoned) {
                if (farSince < 0 || now < farSince) farSince = now;
                if (now - farSince >= LEAVE_TICKS) {
                    away(now, "no skeleton " + (witchOn ? "or witch " : "") + (mountOn ? "or mounted mob " : "") + "within " + Math.round(LEAVE_RANGE) + " for " + LEAVE_TICKS / 20 + " s", 0, hp, null);
                    return;
                }
            } else {
                farSince = -1;
            }
            if (now - gainAt < STALL_TICKS) return;
            String stall = "no hp back in " + STALL_TICKS / 20 + " s" + (hasFood ? "" : ", no food");
            if (!holdRules) {
                away(now, "no hp back in " + STALL_TICKS / 20 + " s", RETRY_STALL_TICKS, hp, null);
                return;
            }
            // (skel_cover_hold) out only into no line: none for LINE_GONE_TICKS and no skeleton within RANGE to step into
            // (witch_cover: nor a witch's)
            if (lineGone && witchLineGone && near > RANGE) {
                away(now, stall + ", no skeleton " + (witchOn ? "or witch " : "") + (mountOn ? "or mounted mob " : "") + "within " + Math.round(RANGE), RETRY_STALL_TICKS, hp, null);
                return;
            }
            if (now - gainAt >= STALL_TICKS + STALL_CAP_TICKS) {
                away(now, stall + ", a skeleton about for " + (STALL_TICKS + STALL_CAP_TICKS) / 1200 + " min", RETRY_STALL_TICKS, hp, null);
                return;
            }
            if (!stallSaid) {
                stallSaid = true;
                note = name() + ": " + stall + ", staying while a " + (witch ? "witch or skeleton" : mount ? "mounted mob or skeleton" : "skeleton") + " is within "
                        + Math.round(RANGE) + (lineGone && witchLineGone ? "" : " with a line");
            }
        }

        // (flee_arrow_dig, CombatCommit.arrowDug) a run ended for a skeleton's arrow where the ground digs: the cover is taken
        // now, wanted this tick or not (the skeleton out of sight a moment) and whatever retry a cover before it waits for; with
        // dig first its way is the dug-in hole. its exits are the step's, as for any cover
        public void force(long now, float hp) {
            if (on) return;
            on = true;
            gainAt = now;
            lastHp = hp;
            farSince = -1;
            nightSaid = false;
            surfaceTaken = surfaceNow;
            dawnSaid = false;
            lineAt = now;
            stallSaid = false;
            witch = false;
            witchLineAt = Long.MIN_VALUE / 2;
            mount = false;
            mountAt = Long.MIN_VALUE / 2;
            note = String.format(Locale.ROOT, "skeleton cover: an arrow in the run at %.1f hp, taking cover where the buddy stands (flee_arrow_dig)", hp);
        }

        // a run or a fight took the wheel: out of cover, the next stretch with nothing committed asks again
        public void interrupt(long now, String why) {
            if (on) leave(now, why, 0);
        }

        public void reset() {
            on = false;
            witch = false;
            witchOutAt = Long.MIN_VALUE / 2;
            mount = false;
            mountAt = Long.MIN_VALUE / 2;
            witchLineAt = Long.MIN_VALUE / 2;
            farSince = -1;
            blockedUntil = Long.MIN_VALUE / 2;
            blockedFrom = Long.MIN_VALUE / 2;
            surfaceTaken = false;
            dawnSaid = false;
            note = null;
        }

        // (witch_cover) what a witch's cover adds to an hp exit's words (mounted_no_run: a mount's cover the same)
        private String witchSaid() {
            if (mount) return ", no mounted mob within " + Math.round(RANGE) + " for " + LINE_GONE_TICKS / 20 + " s";
            return witch ? ", no poison, no witch's line for " + LINE_GONE_TICKS / 20 + " s" : "";
        }

        // an exit the buddy takes of its own (the hp back, no skeleton near, the stall): (night_hole_bedless) a cover taken on the
        // surface stays shut till dawn instead, said once a stretch; a cover task that gave up (failed) goes as its give-up
        private void away(long now, String why, long retry, float hp, String failed) {
            if (!tillDawn()) {
                leave(now, why, retry);
            } else if (failed != null) {
                leave(now, "no cover here (" + failed + ")", failRetry(now, failed));
            } else if (!dawnSaid) {
                dawnSaid = true;
                note = String.format(Locale.ROOT, "%s: %s, but night on the surface at %.1f hp: the cover is held until dawn (night_hole_bedless)",
                        name(), why, hp);
            }
        }

        // an exit with the hp back; a witch's cover notes it (not where the night keeps the cover shut)
        private void hpAway(long now, String why, float hp, String failed) {
            boolean from = witch;
            away(now, why, 0, hp, failed);
            if (from && !on) witchOutAt = now;
        }

        // (witch_strike) the tick a witch's cover was last left with the hp back, far in the past for never
        public long witchOutAt() {
            return witchOutAt;
        }

        // (Tuning cover_ground_retry; E1223-0750.1) off the ground for a second (a knock, the edge of water) says nothing about the
        // ground a step further, and was the first cause of a cover that failed, 26 of about 90. the 10 s rest after it left the
        // buddy in a witch's line with poison to come, in a run or a strike (realfort-hap-proef r9). so it rests half a second,
        // GROUND_TRIES times in RETRY_FAILED_TICKS; in water no cover is offered, whatever this clock says
        private long groundFrom = Long.MIN_VALUE / 2;
        private int groundTries;
        private long soonUntil = Long.MIN_VALUE / 2;

        private long mobFrom = Long.MIN_VALUE / 2;

        private long failRetry(long now, String failed) {
            if (failed.startsWith(MOB_IN_SIDE) && (now < mobFrom || now - mobFrom > RETRY_FAILED_TICKS)) {
                mobFrom = now;
                soonUntil = now + GROUND_RETRY_TICKS;
                return GROUND_RETRY_TICKS;
            }
            if (!failed.startsWith(OFF_GROUND) || Tuning.get("cover_ground_retry", 0) <= 0) return RETRY_FAILED_TICKS;
            if (now < groundFrom || now - groundFrom > RETRY_FAILED_TICKS) {
                groundFrom = now;
                groundTries = 0;
            }
            if (++groundTries > GROUND_TRIES) return RETRY_FAILED_TICKS;
            soonUntil = now + GROUND_RETRY_TICKS;
            return GROUND_RETRY_TICKS;
        }

        // the short rest is under way: the cover may be asked again within half a second
        public boolean soon(long now) {
            return !on && blocked(now) && now < soonUntil;
        }

        private void leave(long now, String why, long retry) {
            String name = name();
            on = false;
            witch = false;
            mount = false;
            farSince = -1;
            if (retry > 0) {
                blockedFrom = now;
                blockedUntil = now + retry;
            }
            note = name + ": out of cover: " + why;
        }
    }
}
