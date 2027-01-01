package adris.altoclef.tasks.speedrun.gamer.tasks;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.CaveNotch;
import adris.altoclef.util.helpers.CombatCommit;
import adris.altoclef.util.helpers.SkelCover;
import adris.altoclef.util.helpers.StorageHelper;
import baritone.api.utils.input.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.skeleton.Bogged;
import net.minecraft.world.entity.monster.skeleton.Parched;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.monster.skeleton.Stray;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.ConcurrentModificationException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

// (the buddy's fork, Tuning skel_cover, a fix of 13 Nov 2026, on) the buddy under the hp line in a skeleton's line in the
// overworld takes cover where it stands: a full block from the bag (the throwaway kinds first, CornerWallTask.wallItems) in a
// cell on the line from the buddy's eye to the skeleton's, the head's height first and the feet's under it when the head's has
// no face yet; with no such cell, two down where the buddy stands and the top shut (CornerWallTask.digIn). then it stands
// there: the meal and the regen do the rest. SkelCover.Hold in CombatBrain says when the cover is on and when it ends; the click
// is CornerWallTask's (MobDefenseChain.placeCell's).
// (Tuning skel_cover_dig_first, a fix of 14 Nov 2026, on) test heel's skeletons walked round the one block to 1-3 m, then "no
// cell on the line ... no ground to dig" in 11 of 23 deaths, and a hole with no top was stood in and shot into: the cover digs in
// first, two down with the top shut by the dug block, wherever the ground comes out with the tools at hand; where it does not,
// a pillbox from the bag (the four cells at the eye's height, the side toward the skeleton first, and the top where it has a
// face to go against), whatever line there is; a hole with no top is a cover that failed; an arrow that lands in cover places
// the next block or digs at once, and one in the finished cover with nothing more to put up is a cover that failed.
// (Tuning skel_cover_wet_fail, a fix of 14 Nov 2026, on) off the ground a second (in water) is a cover that failed: the task
// stood 36 s in water under six arrows
// (Tuning witch_cover, a fix of 14 Nov 2026, on) a witch's hit, or the poison with a witch within 16, takes the same cover (the
// brain's _coverDig digs first for it): the witch throws only with a line, and a shut top stops an arcing splash
// (Tuning mounted_no_run, a fix of 14 Nov 2026, on) a melee mob on a mount about with no sword or axe at hand, or under the fight's
// hp, takes it too (dug in first): two down with the top shut, or a shut pillbox, keeps its spear off
// (Tuning pillbox_top_support, a fix of 14 Nov 2026, on) on flat bare ground the pillbox's top had no face to go against: the cell
// over the head touches the four walls at the eye's height only at their edges, and a wall's top face is in sight only with the eye
// over it. test heel: "1 of 5 cells shut, no top", knocked off the spot by the next arrow, "no block of the pillbox went in", runs
// of 16 and 44 blocks, 7 arrows, dead. so a block goes on a wall cell's top first, clicked at the top of a jump, and the top
// against its side; and before a side goes in the buddy steps to the cell's middle (sneaking), so the body stands in no side cell:
// off the middle after a knock, the cells toward the skeleton had the body in them and were never shut
// (Tuning cave_notch_cover, off: an A/B's B arm, test grotdek) where the floor will not dig (a cave's: air under it, fluid near,
// ores, gravel) and no nook stands to top off, a cell 1 wide and 2 high dug into the nearest cave wall within 3 (CaveNotch), stepped
// into, and its opening shut with a block at the head's height, the feet's too when needed, instead of the pillbox; out by the
// cover's exits as the dug-in hole. a notch given up (not in it in time, knocked out, the opening will not shut) leaves the pillbox
// where the buddy stands, as without the key
public final class SkelCoverTask extends Task {

    // the skeletons about as one tick's look: lines, the ones with a line to the buddy within range, nearest first; lineDist the
    // nearest of those; nearest the nearest of the kinds, seen or not; kinds and lineIds their entity ids.
    // (witch_cover) the witches the same way, looked at only with the key on: witchLines, witchLineDist, witchNearest, witchIds,
    // witchLineIds
    public record Seen(List<Mob> lines, double lineDist, double nearest, Set<Integer> kinds, Set<Integer> lineIds,
                       List<Mob> witchLines, double witchLineDist, double witchNearest, Set<Integer> witchIds, Set<Integer> witchLineIds) {
        public static final Seen NONE = new Seen(List.of(), Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Set.of(), Set.of());

        public Seen(List<Mob> lines, double lineDist, double nearest, Set<Integer> kinds, Set<Integer> lineIds) {
            this(lines, lineDist, nearest, kinds, lineIds, List.of(), Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Set.of(), Set.of());
        }
    }

    // the tracker files an entity under its own class (MobDefenseChain.drawingShooter), so each kind is asked by name
    private static final List<Class<? extends Mob>> KINDS = List.of(Skeleton.class, Stray.class, Bogged.class, Parched.class);
    // the kinds looked at this far out (the hold's leave range, and a little for one walking in)
    private static final double LOOK_RANGE = SkelCover.LEAVE_RANGE + 4;

    // the skeletons of the kinds about, and which of them have a line to the buddy within range (their eye to ours, as their
    // bow goal asks it)
    public static Seen scan(AltoClef mod, LocalPlayer player, double range) {
        return scan(mod, player, range, false);
    }

    // witches: (witch_cover) the witches too, the same way (a witch throws only with a line, RangedAttackGoal)
    public static Seen scan(AltoClef mod, LocalPlayer player, double range, boolean witches) {
        List<Mob> lines = new ArrayList<>();
        Set<Integer> kinds = new HashSet<>();
        Set<Integer> lineIds = new HashSet<>();
        double nearest = Double.POSITIVE_INFINITY;
        List<Mob> witchLines = new ArrayList<>();
        Set<Integer> witchIds = new HashSet<>();
        Set<Integer> witchLineIds = new HashSet<>();
        double witchNearest = Double.POSITIVE_INFINITY;
        try {
            for (Class<? extends Mob> kind : KINDS) {
                for (Mob mob : mod.getEntityTracker().getTrackedEntities(kind)) {
                    if (!mob.isAlive()) continue;
                    double d = mob.distanceTo(player);
                    if (d > LOOK_RANGE) continue;
                    kinds.add(mob.getId());
                    nearest = Math.min(nearest, d);
                    if (d <= range && mob.hasLineOfSight(player)) {
                        lines.add(mob);
                        lineIds.add(mob.getId());
                    }
                }
            }
            if (witches) {
                for (Witch mob : mod.getEntityTracker().getTrackedEntities(Witch.class)) {
                    if (!mob.isAlive()) continue;
                    double d = mob.distanceTo(player);
                    if (d > LOOK_RANGE) continue;
                    witchIds.add(mob.getId());
                    witchNearest = Math.min(witchNearest, d);
                    if (d <= range && mob.hasLineOfSight(player)) {
                        witchLines.add(mob);
                        witchLineIds.add(mob.getId());
                    }
                }
            }
        } catch (ConcurrentModificationException ignored) {
            // the tracker rebuilds its lists on another thread sometimes: what was seen so far, the next tick has the rest
        }
        if (kinds.isEmpty() && witchIds.isEmpty()) return Seen.NONE;
        lines.sort(Comparator.comparingDouble(m -> m.distanceTo(player)));
        witchLines.sort(Comparator.comparingDouble(m -> m.distanceTo(player)));
        double lineDist = lines.isEmpty() ? Double.POSITIVE_INFINITY : lines.get(0).distanceTo(player);
        double witchLineDist = witchLines.isEmpty() ? Double.POSITIVE_INFINITY : witchLines.get(0).distanceTo(player);
        return new Seen(lines, lineDist, nearest, kinds, lineIds, witchLines, witchLineDist, witchNearest, witchIds, witchLineIds);
    }

    // one cell's click gets this long (the block in hand, the look, the click) before the next is tried
    private static final long CELL_TICKS = 20;
    // a cell on the line this far from the eye at most (a block's face needs to be in reach to click on)
    private static final double LINE_REACH = 3.5;
    // blocks one cover puts up at most: a skeleton that keeps walking round is the dig's then
    private static final int MAX_BLOCKS = 10;

    // (skel_cover_dig_first) an arrow counts this long after it landed (one that came mid meal or mid knock is old news by then)
    private static final long ARROW_TICKS = 40;
    // the dug-in hole's top settles this long before an arrow counts as one through it (the last one may have been on its way)
    private static final long SETTLE_TICKS = 10;
    // an arrow in the finished pillbox sends it round its cells again this many times, then the dig, then no cover
    private static final int BOX_ROUNDS = 2;
    // cells one pillbox clicks at most (the four sides, their feet's cells for a face, the top)
    private static final int BOX_MAX_CLICKS = 16;

    private final Supplier<Seen> seen;
    // (skel_cover_dig_first) dig first and build the pillbox: the key, or the over-runs cover with a melee mob near (the brain's)
    private final BooleanSupplier digFirst;
    // the game time of the last projectile that hit the buddy (CombatBrain.countShots)
    private final LongSupplier shotAt;
    // (witch_cover) this cover was taken for a witch: its lines say so and the pillbox turns its first side to the witch
    private final boolean witch;
    private final Object keys = new Object();
    private CornerWallTask dig;
    private long builtAt = -1;
    private String failed;
    // (cover_low_dig) a give-up at low hp dug in once in this cover
    private boolean lowDug;
    private boolean placing;
    private int clicks;
    private BlockPos current;
    private long currentSince;
    private BlockPos feetAt;
    private final Set<BlockPos> skipped = new HashSet<>();
    // the cells clicked, with the line's lead as it stood at the click (the block shows up a tick later, the line gone by then)
    private final Map<BlockPos, String> clicked = new LinkedHashMap<>();
    private final Set<BlockPos> said = new HashSet<>();
    private long shotHandled = Long.MIN_VALUE / 2;
    private long offSince = -1;
    // (skel_cover_dig_first) the pillbox: where it stands, its cells in order, the ones given up, how many clicks and rounds
    private boolean boxing;
    private boolean boxDone;
    private BlockPos boxFeet;
    private final List<BlockPos> boxCells = new ArrayList<>();
    private final Set<BlockPos> boxSkipped = new HashSet<>();
    private int boxClicks;
    private int boxRounds;
    // (pillbox_open_retry) when the box was last called done, and how often a side left open is tried again
    private long boxDoneAt;
    private static final long OPEN_RETRY_TICKS = 20;
    // (pillbox_no_block_give_up) the ticks spent building this box, its cells shut when it began, and how often the buddy was
    // knocked off its spot with no block in yet
    private int boxBuildTicks;
    private int boxShut0;
    private int boxKnocks;
    private static final long BOX_FIRST_BLOCK_TICKS = 60;
    private static final int BOX_KNOCKS = 2;
    private String boxLead = "skeleton cover: ";
    // (mounted_no_run) this cover was taken for a mounted mob: its lines say so
    private final boolean mount;
    // (pillbox_top_support) the cell on a wall's top the top goes against, clicked at the top of a jump: the cell, when the jump
    // began, the jumps at this pillbox; and the ticks spent stepping to the cell's middle
    private BlockPos jumpFor;
    private long jumpAt;
    private int topJumps;
    // (pillbox_break_torch) the break under way of what stands in a side's lower cell, and the ticks this box spent on such breaks
    private Task torchBreak;
    private BlockPos torchAt;
    private int torchTicks;
    private static final int TORCH_TICKS = 40;
    private int centreTicks;
    // (box_strike_cell) the mob struck out of a side's cell: its id while the sword is asked for (-1 for none), the ticks this box
    // spent on it, the ticks since the mob under way was begun, and the last punch
    private int strikeId = -1;
    private int struckId = -1;
    private int strikeTicks;
    private int strikeSince;
    private long punchAt = Long.MIN_VALUE / 2;
    static final int STRIKE_TICKS = 60;
    static final int PUNCH_TICKS = 12;
    private static final long PUNCH_GAP = 10;
    // (box_own_floor) the ticks this cover spent stepping onto the block that carries the body
    private int floorTicks;
    private static final int FLOOR_TICKS = 30;
    // a jump leaves the ground within this long of the press; back on the ground after it, the try is over
    private static final long JUMP_START_TICKS = 2;
    // the step to the middle gets this long at most at one pillbox
    private static final int CENTRE_TICKS = 20;
    // the support's click goes against the wall's top face, nothing else
    private static final Direction[] ON_TOP = {Direction.DOWN};

    // (cave_notch_cover) the notch in the cave wall: its plan and cell, the walk and dig into it, when it began, when the buddy
    // stood in it, when the head's height of its opening was shut, its line said, whether one was tried in this cover, an arrow
    // in it since, the cells given up and the ticks spent stepping to its middle
    private CaveNotch.Notch notch;
    private BlockPos notchCell;
    private Task notchIn;
    private long notchSince;
    private long notchInAt = -1;
    private long notchShutAt = -1;
    private boolean notchDone;
    private boolean notchTried;
    private boolean notchArrow;
    private String notchLead = "skeleton cover: ";
    private final Set<BlockPos> notchSkipped = new HashSet<>();
    private int notchCentreTicks;
    // the walk to the notch and the dig into it get this long (the dug-in hole's DIG_TICKS); the dug blocks this long to come
    // into the bag; a mob this near that fits a one-high cell wants the feet's cell shut too
    static final long NOTCH_TICKS = 120;
    private static final long NOTCH_PICKUP_TICKS = 20;
    private static final double SMALL_MOB_NEAR = 6;

    public SkelCoverTask(Supplier<Seen> seen) {
        this(seen, SkelCover::digFirstOn, () -> Long.MIN_VALUE / 2);
    }

    public SkelCoverTask(Supplier<Seen> seen, BooleanSupplier digFirst, LongSupplier shotAt) {
        this(seen, digFirst, shotAt, false);
    }

    public SkelCoverTask(Supplier<Seen> seen, BooleanSupplier digFirst, LongSupplier shotAt, boolean witch) {
        this(seen, digFirst, shotAt, witch, false);
    }

    public SkelCoverTask(Supplier<Seen> seen, BooleanSupplier digFirst, LongSupplier shotAt, boolean witch, boolean mount) {
        this.seen = seen;
        this.digFirst = digFirst;
        this.shotAt = shotAt;
        this.witch = witch;
        this.mount = mount && !witch;
    }

    // (pillbox_hold_melee) the buddy's cells shut in: the four at the eye's height and the one over the head solid (a shut pillbox,
    // or a hole dug in with its top), so a melee mob at the walls cannot reach in
    public static boolean shutIn(Level level, BlockPos feet) {
        return walled(level, feet) && CornerWallTask.solid(level, feet.above(2));
    }

    // (witch_reach_building) the pillbox's four walls stand and its top is still being put on, the jump for it included
    public boolean wallsUpTopToCome(Level level) {
        return failed == null && boxing && !boxDone && boxCells.size() == 5 && !sideOpen(level)
                && !CornerWallTask.solid(level, boxFeet.above(2));
    }

    // (mount_hole) the hole may go down in sand: a mounted mob is about (the brain's), asked as each dig begins
    private BooleanSupplier sand = () -> false;

    public SkelCoverTask inSand(BooleanSupplier sand) {
        this.sand = sand;
        return this;
    }

    // the four walls, one or two lower cells for a face, and the top with its support
    static final int BOX_BLOCKS = 8;

    public static boolean blocksForBox(AltoClef mod) {
        int n = 0;
        for (Item item : CornerWallTask.wallItems(mod)) n += mod.getItemStorage().getItemCount(item);
        return n >= BOX_BLOCKS;
    }

    // the pillbox is going up here, not done and not given up
    public boolean boxUnderWay() {
        return failed == null && boxing && !boxDone;
    }

    private boolean digs(AltoClef mod, Level level, BlockPos feet) {
        return CornerWallTask.diggable(mod, level, feet)
                || sand.getAsBoolean() && CornerWallTask.diggable(mod, level, feet, adris.altoclef.util.helpers.CornerWall.DEPTH, true);
    }

    // why the cover could not be had, null while it has not given up (SkelCover.Hold's failed)
    public String failed() {
        return failed;
    }

    // (skel_cover_over_runs) the buddy is digging in, or dug in, here: the cover against melee mobs too, whatever the ground under
    // the hole's floor would say
    public boolean digging() {
        if (failed == null && notch != null) return true;
        return failed == null && dig != null && dig.state() != CombatCommit.WallState.FAILED;
    }

    // a block is on its way in this tick: the arrow shield stays down, its use key and its look would take the click's
    public boolean placing() {
        return placing && failed == null && dig == null;
    }

    @Override
    protected void onStart(AltoClef mod) {
        // the arrows that sent the buddy into cover are not arrows in it
        shotHandled = shotAt.getAsLong();
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        mod.getInputControls().releaseOwnedBy(keys);
        placing = false;
        strikeId = -1;
    }

    // (box_strike_cell) the mob in the pillbox's side the sword is wanted for, -1 for none
    public int strikeId() {
        return failed == null && boxing ? strikeId : -1;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other == this;
    }

    @Override
    protected String toDebugString() {
        String from = witch ? "a witch" : mount ? "a mounted mob" : "skeletons";
        if (notch != null) return "Taking cover from " + from + " (" + (notchInAt < 0 ? "digging into the cave wall" : "in a notch") + ")";
        return dig != null ? "Taking cover from " + from + " (dug in)" : boxing ? "Taking cover from " + from + " (pillbox)" : "Taking cover from " + from;
    }

    @Override
    protected Task onTick(AltoClef mod) {
        placing = false;
        strikeId = -1;
        LocalPlayer player = mod.getPlayer();
        Level level = mod.getWorld();
        long now = level.getGameTime();
        if (failed != null) return stand(mod);
        // (skel_cover_wet_fail) off the ground a second, in water mostly: no cover to be had here, the run's rules again
        if (SkelCover.wetFailOn()) {
            if (player.onGround()) {
                offSince = -1;
            } else if (offSince < 0 || now < offSince) {
                offSince = now;
            }
            if (SkelCover.offGroundFailed(offSince, now)) {
                return fail(mod, "off the ground " + SkelCover.OFF_GROUND_TICKS / 20 + " s" + (player.isInWater() ? " (in water)" : "")
                        + " at " + player.blockPosition().toShortString());
            }
        }
        boolean first = digFirst.getAsBoolean();
        long shot = shotAt.getAsLong();
        // (skel_cover_dig_first) an arrow landed since the last one acted on, lately
        boolean arrow = first && shot > shotHandled && now >= shot && now - shot <= ARROW_TICKS;
        // (cave_notch_cover) on the way into the notch in the cave wall, or in it
        if (notch != null) return notchTick(mod, player, level, now, arrow, shot);
        if (dig != null) {
            CombatCommit.WallState state = dig.state();
            if (state == CombatCommit.WallState.FAILED) {
                // (cave_notch_cover: the ground that would not come out after all, a notch in the cave wall first, once a cover)
                if (first && CaveNotch.on() && !notchTried && player.onGround()
                        && startNotch(mod, player, level, seen.get(), player.blockPosition(), now)) {
                    dig = null;
                    return null;
                }
                // (dig_first: the ground that would not come out after all is the pillbox's, once)
                if (first && !boxing && boxFeet == null && CornerWallTask.wallItems(mod).length > 0 && player.onGround()) {
                    dig = null;
                    startBox(player, seen.get());
                    return null;
                }
                return fail(mod, "the dig failed");
            }
            if (state != CombatCommit.WallState.BUILT) return dig;
            if (builtAt < 0) builtAt = now;
            if (first && !SkelCover.holeHolds(true, dig.topShut())) return fail(mod, "dug in with no top, open to a skeleton over the rim");
            // (Tuning witch_side_wall, a fix of 19 Nov 2026, on) a witch with a line into the shut hole walls its open sides too, as
            // an arrow does: the hole dug at 0.9 hp had its east side open into a cave, and the witch, a block lower, threw
            // through it for 6 s until the last splash (heel-58-mc2)
            boolean witchLine = witchSideWallOn() && now > builtAt + SETTLE_TICKS && !seen.get().witchLines().isEmpty();
            // (Tuning witch_side_now, a fault fix of 17 Dec 2026, on) a witch's cover with its top shut and a side open at the eye's
            // height is walled at once, with no wait for the settle and the witch's line: realfort-trekzo3 r17 dug its second hole
            // beside the first one's column, the wall began 3 s later with the witch walked into that column, 4 of 5 cells went in,
            // and the witch threw harming through the fifth (dead). a throw needs a line on its tick, its splash none
            boolean sideNow = witch && witchSideNowOn() && player.onGround() && !shutIn(level, player.blockPosition());
            if (sideNow && witchSideWallOn() && !boxing && boxFeet == null) witchLine = true;
            if (witchLine && !(arrow && shot > builtAt + SETTLE_TICKS)) {
                if (!boxing && boxFeet == null && CornerWallTask.wallItems(mod).length > 0 && player.onGround()) {
                    Debug.logInternal("combat: skeleton cover: " + (sideNow ? "a witch's hole with its top shut and a side open at the eye's height"
                            : "a witch's line into the hole with its top shut") + ", its open sides walled at "
                            + player.blockPosition().toShortString() + (sideNow ? " (witch_side_now)" : " (witch_side_wall)"));
                    dig = null;
                    startBox(player, seen.get());
                    return null;
                }
                return stand(mod);
            }
            if (arrow && shot > builtAt + SETTLE_TICKS) {
                shotHandled = shot;
                // (Tuning cover_side_wall, a fix of 19 Nov 2026, on) an arrow in the shut hole came in at a side: the hole's open
                // side cells are walled from the bag, as the pillbox walls its own, once a cover. the hole was taken with its
                // top alone checked, and the give-up sent the buddy out into two skeletons (read of the heel deaths, run 3)
                if (adris.altoclef.util.helpers.Tuning.get("cover_side_wall", 0) > 0 && !boxing && boxFeet == null
                        && CornerWallTask.wallItems(mod).length > 0 && player.onGround()) {
                    Debug.logInternal("combat: skeleton cover: an arrow in the hole with its top shut, its open sides walled at "
                            + player.blockPosition().toShortString() + " (cover_side_wall)");
                    dig = null;
                    startBox(player, seen.get());
                    return null;
                }
                return failOrDig(mod, "an arrow in the hole with its top shut");
            }
            return stand(mod);
        }
        Seen s = seen.get();
        sayPlaced(level);
        if (boxing) return box(mod, player, level, now, s, arrow, shot);
        // in cover (no line left), in the air after a knock, or chewing: still, the meal is not the click's to break
        // (dig_first: the hole or the box goes up once taken, whatever the line does this tick: a skeleton steps behind a tree and
        // out again, and the cover in place of a run has zombies coming)
        if ((!first && s.lines().isEmpty()) || !player.onGround() || mod.getFoodChain().isTryingToEat()) return stand(mod);
        BlockPos feet = player.blockPosition();
        if (first) return takeCover(mod, player, level, s, feet, shot);
        if (!feet.equals(feetAt)) {
            // knocked to another cell: what was skipped from the old one may work from here
            feetAt = feet;
            skipped.clear();
            current = null;
        }
        Item[] blocks = CornerWallTask.wallItems(mod);
        BlockPos next = blocks.length > 0 && clicks < MAX_BLOCKS ? nextCell(level, player, s) : null;
        if (next == null) {
            // no block, no cell on the line a block can go into, or the blocks one cover may use spent: two down and the top shut
            if (digs(mod, level, feet)) {
                dig = CornerWallTask.digIn(lead(s, player), sand.getAsBoolean());
                mod.getClientBaritone().getPathingBehavior().cancelEverything();
                return dig;
            }
            failed = (blocks.length == 0 ? "no block" : clicks >= MAX_BLOCKS ? MAX_BLOCKS + " blocks up and still a line" : "no cell on the line for a block")
                    + " and no ground to dig at " + feet.toShortString();
            Debug.logInternal("combat: " + lead(s, player) + "no cover: " + failed);
            return stand(mod);
        }
        if (!next.equals(current)) {
            current = next;
            currentSince = now;
            clicks++;
        }
        placing = true;
        mod.getClientBaritone().getPathingBehavior().requestPause();
        if (now - currentSince > CELL_TICKS || !CornerWallTask.click(mod, player, level, next, CornerWallTask.BESIDE_SUPPORT, keys)) {
            skipped.add(next);
            current = null;
        } else {
            clicked.putIfAbsent(next, lead(s, player));
        }
        return null;
    }

    // still, the path paused
    private Task stand(AltoClef mod) {
        mod.getInputControls().releaseOwnedBy(keys);
        mod.getClientBaritone().getPathingBehavior().requestPause();
        return null;
    }

    // no cover here: SkelCover.Hold lets go, the run's rules again
    private Task fail(AltoClef mod, String why) {
        failed = why;
        Debug.logInternal("combat: " + (witch ? "witch" : mount ? "mount" : "skeleton") + " cover: no cover: " + why);
        return stand(mod);
    }

    // (cover_low_dig) at low hp the give-up digs two down where the buddy stands and shuts the top, once a cover; the cover stays
    // on, so the hold keeps the buddy in the hole until its exits (the hp, no skeleton about), and no run starts in the open
    private Task failOrDig(AltoClef mod, String why) {
        LocalPlayer player = mod.getPlayer();
        BlockPos feet = player.blockPosition();
        if (SkelCover.lowDig(SkelCover.lowDigOn(), lowDug, player.getHealth(), player.onGround(),
                SkelCover.lowDigOn() && digs(mod, mod.getWorld(), feet))) {
            lowDug = true;
            boxing = false;
            builtAt = -1;
            Debug.logInternal(String.format(Locale.ROOT, "combat: %s cover: %s at %.1f hp: two down and the top shut at %s instead of"
                    + " the give-up (cover_low_dig)", witch ? "witch" : mount ? "mount" : "skeleton", why, player.getHealth(), feet.toShortString()));
            dig = CornerWallTask.digIn(lead(seen.get(), player), sand.getAsBoolean());
            mod.getClientBaritone().getPathingBehavior().cancelEverything();
            return dig;
        }
        // (box_strike_cell) the box a mob kept open, its cell free again: the cover may be asked for once more soon (SkelCover.failRetry)
        if (strikeTicks > 0 && boxFeet != null && !anyInSide(mod, player, mod.getWorld())) why = SkelCover.MOB_IN_SIDE + ", now gone: " + why;
        return fail(mod, why);
    }

    private boolean anyInSide(AltoClef mod, LocalPlayer player, Level level) {
        for (int i = 0; i < 4 && i < boxCells.size(); i++) {
            if (inSide(mod, player, level, boxCells.get(i)) != null || inSide(mod, player, level, boxCells.get(i).below()) != null) return true;
        }
        return false;
    }

    // ---- (skel_cover_dig_first) dig first, else the pillbox

    private Task takeCover(AltoClef mod, LocalPlayer player, Level level, Seen s, BlockPos feet, long shot) {
        boolean blocks = CornerWallTask.wallItems(mod).length > 0;
        boolean walled = walled(level, feet);
        SkelCover.Way way = SkelCover.way(CornerWallTask.shut(level, feet), walled, digs(mod, level, feet), blocks);
        shotHandled = Math.max(shotHandled, shot);
        // (mount_hole) from a rider the box of blocks before the hole: with the spear on it the dig was knocked out of its column or not
        // down in 6 s each time it was tried, and the box stood shut within a second or two (the drill camel)
        if (sand.getAsBoolean() && way == SkelCover.Way.DIG && blocksForBox(mod)) {
            startBox(player, s);
            return null;
        }
        // (cave_notch_cover) the floor will not dig and no nook stands to top off: a notch in the nearest cave wall, not the
        // pillbox; with none, the way as before
        if (CaveNotch.on() && (way == SkelCover.Way.NONE || way == SkelCover.Way.BOX && !walled)
                && startNotch(mod, player, level, s, feet, level.getGameTime())) {
            return null;
        }
        switch (way) {
            case SHUT -> {
                return stand(mod);
            }
            case DIG -> {
                dig = CornerWallTask.digIn(lead(s, player), sand.getAsBoolean());
                mod.getClientBaritone().getPathingBehavior().cancelEverything();
                return dig;
            }
            case BOX -> {
                startBox(player, s);
                return null;
            }
            default -> {
                return fail(mod, "no block and no ground to dig at " + feet.toShortString());
            }
        }
    }

    // the four cells at the eye's height are solid: a hole, a nook or a box of an earlier round, the top is all it lacks
    private static boolean walled(Level level, BlockPos feet) {
        return wallsUp(level, feet) == 4;
    }

    // (cover_melee_hold) how many of the four cells at the eye's height around these feet are solid
    public static int wallsUp(Level level, BlockPos feet) {
        int up = 0;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            if (CornerWallTask.solid(level, feet.above().relative(d))) up++;
        }
        return up;
    }

    // (cover_melee_hold) the cell whose walls the hold asks: the feet's, or in the air over an open cell the one under them (the
    // pillbox's jump for its top's support lifts the feet a cell, and the walls would read as gone for that half second)
    public static BlockPos wallFeet(Level level, LocalPlayer player) {
        BlockPos feet = player.blockPosition();
        return !player.onGround() && !CornerWallTask.solid(level, feet.below()) ? feet.below() : feet;
    }

    // (cover_melee_hold) an adult zombie kind: a zombie, husk, drowned or zombie villager, not a zombified piglin (a knocker that
    // comes in packs), not a baby (one fits under a wall at the eye's height) and not riding (a rider's attack box takes its
    // mount's in). its attack box is its own box widened sideways only (Mob.getAttackBoundingBox), so it cannot reach a buddy
    // behind walls at the eye's height, top or not
    public static boolean adultZombie(net.minecraft.world.entity.Entity e) {
        return e instanceof Zombie z && !(e instanceof ZombifiedPiglin) && z.isAlive() && !z.isBaby() && !z.isPassenger();
    }

    private void startBox(LocalPlayer player, Seen s) {
        boxing = true;
        boxDone = false;
        boxBuildTicks = 0;
        boxFeet = player.blockPosition();
        boxCells.clear();
        boxSkipped.clear();
        current = null;
        jumpFor = null;
        topJumps = 0;
        torchBreak = null;
        torchAt = null;
        torchTicks = 0;
        centreTicks = 0;
        struckId = -1;
        strikeTicks = 0;
        strikeSince = 0;
        // (witch_cover: the witch's side first in a witch's cover)
        List<Mob> first = witch && !s.witchLines().isEmpty() ? s.witchLines() : s.lines();
        Mob toward = first.isEmpty() ? null : first.get(0);
        double dx = toward == null ? 1 : toward.getX() - player.getX();
        double dz = toward == null ? 0 : toward.getZ() - player.getZ();
        for (int[] side : SkelCover.boxSides(dx, dz)) boxCells.add(boxFeet.offset(side[0], 1, side[1]));
        boxCells.add(boxFeet.above(2));
        boxShut0 = shutCells(player.level());
        boxLead = lead(s, player);
        Debug.logInternal("combat: " + boxLead + "a pillbox at " + boxFeet.toShortString() + " (no ground to dig here)");
    }

    private Task box(AltoClef mod, LocalPlayer player, Level level, long now, Seen s, boolean arrow, long shot) {
        boolean topKey = SkelCover.topSupportOn();
        // (pillbox_top_support) in the air on the jump for the top's support: the click on the wall's top while the eye is over it
        if (jumpFor != null && !player.onGround() && !mod.getFoodChain().isTryingToEat()) {
            BlockPos at = player.blockPosition();
            if (at.getX() == boxFeet.getX() && at.getZ() == boxFeet.getZ() && at.getY() >= boxFeet.getY() && at.getY() <= boxFeet.getY() + 1) {
                return jumpClick(mod, player, level);
            }
        }
        if (!player.onGround() || mod.getFoodChain().isTryingToEat()) return stand(mod);
        // (Tuning box_own_floor, a fault fix of 1 Jan 2027, on) the feet's cell over air, the body held up by the edge of the block
        // beside it: the sneaking step to the cell's middle stops at that edge, and the body stays in that side's cell, where no block
        // goes. seven of the nine boxes of four days with the body in a side stood so, every round of them. the box goes up on the
        // block that carries the body
        if (ownFloorOn() && !boxDone && floorTicks < FLOOR_TICKS) {
            BlockPos on = carrier(level, player, boxFeet);
            if (on != null) {
                if (floorTicks++ == 0) Debug.logInternal("combat: " + boxLead + "box_own_floor: no floor under " + boxFeet.toShortString()
                        + ", the pillbox at " + on.toShortString() + " instead");
                if (player.blockPosition().equals(on)) {
                    startBox(player, s);
                } else {
                    mod.getInputControls().releaseOwnedBy(keys);
                    mod.getClientBaritone().getPathingBehavior().requestPause();
                    centreOn(mod, player, on);
                }
                return null;
            }
        }
        if (!player.blockPosition().equals(boxFeet)) {
            // (Tuning pillbox_no_block_give_up, a fix of 20 Nov 2026, on) knocked off the spot again with no cell shut: the box cannot
            // go up here. three skeletons 1.3 to 2.1 off knocked the buddy off its cell with each arrow, the box began three times
            // with no block in and the buddy died in 6 s (heel-110-mc2)
            if (noBlockGiveUpOn() && shutCells(level) <= boxShut0 && ++boxKnocks >= BOX_KNOCKS) {
                boxing = false;
                return failOrDig(mod, "knocked off the pillbox's spot " + boxKnocks + " times with no block in, at " + boxFeet.toShortString());
            }
            // knocked off the spot: a new look from where the buddy is now
            boxing = false;
            boxFeet = null;
            current = null;
            jumpFor = null;
            return stand(mod);
        }
        // (pillbox_top_support) on the ground with a jump begun: the first ticks are the jump's own (it leaves the ground a tick
        // after the press), after them the try is over, landed with the support in or not
        if (jumpFor != null) {
            if (!CornerWallTask.solid(level, jumpFor) && now >= jumpAt && now - jumpAt <= JUMP_START_TICKS) {
                placing = true;
                mod.getClientBaritone().getPathingBehavior().requestPause();
                return null;
            }
            jumpFor = null;
        }
        // (pillbox_no_block_give_up) no cell shut after BOX_FIRST_BLOCK_TICKS of building (on the ground, on the spot, not eating):
        // a box goes up in about a second, so a mob in its cells or a click the server refuses holds the buddy still under the
        // arrows. two skeletons 0.5 and 1.5 off, one in the box's own cell, put six arrows in over 9 s while not one block went
        // in (heel-114)
        if (noBlockGiveUpOn() && !boxDone && ++boxBuildTicks >= BOX_FIRST_BLOCK_TICKS && shutCells(level) <= boxShut0) {
            boxing = false;
            return failOrDig(mod, "no block of the pillbox went in within " + BOX_FIRST_BLOCK_TICKS / 20 + " s at " + boxFeet.toShortString());
        }
        if (boxDone) {
            // (Tuning pillbox_open_retry, a fix of 19 Nov 2026, on) a side left open is tried again every OPEN_RETRY_TICKS, not
            // only after an arrow: a witch's splash is no arrow, and the buddy stood 31 s in a box with its east side open, poisoned,
            // until two harming splashes came through it (heel-58-mc2). with the rounds spent and a witch's line in, the dig
            boolean open = pillboxOpenRetryOn() && sideOpen(level);
            boolean retry = open && (now < boxDoneAt || now - boxDoneAt >= OPEN_RETRY_TICKS);
            if (!arrow && !retry) return stand(mod);
            boolean witchIn = open && !s.witchLines().isEmpty();
            // (Tuning pillbox_line_give_up, a fix of 20 Nov 2026, on) with the rounds spent, a skeleton with a line into the open
            // side is the witch's case too: the box is no cover from it. the box stood '4 of 5 cells shut' with its south side
            // open to a skeleton 14 off and a block lower, and the buddy stood 26 s in that line at 1.5 hp until the next arrow
            // (heel-101). the dig if the ground digs, else the give-up: the run's rules again
            boolean skelIn = lineGiveUpOn() && open && !s.lines().isEmpty();
            if (!arrow && boxRounds >= BOX_ROUNDS && !witchIn && !skelIn) {
                boxDoneAt = now;
                return stand(mod);
            }
            // an arrow in the finished box: the cells given up once more, then the dig, then no cover
            if (arrow) shotHandled = shot;
            if (boxRounds >= BOX_ROUNDS) {
                String why = arrow ? "arrows in the pillbox at " : witchIn ? "a witch's line into the open pillbox at "
                        : "a skeleton's line into the open pillbox at ";
                if (digs(mod, level, boxFeet)) {
                    if (!arrow) Debug.logInternal("combat: " + boxLead + why + boxFeet.toShortString() + ", digging in ("
                            + (witchIn ? "pillbox_open_retry" : "pillbox_line_give_up") + ")");
                    boxing = false;
                    dig = CornerWallTask.digIn(lead(s, player), sand.getAsBoolean());
                    mod.getClientBaritone().getPathingBehavior().cancelEverything();
                    return dig;
                }
                // (19 Dec 2026) the witch's line too: the give-up, not a stand in the open side. the ground at 101254 25 -9784 did
                // not dig, the box stood '4 of 5 cells shut' with the witch 7 off, and the buddy stood 4 s in it from 13 hp to 5
                if (SkelCover.standsInOpenBox(arrow, witchIn, skelIn, lineGiveUpOn())) {
                    boxDoneAt = now;
                    return stand(mod);
                }
                return failOrDig(mod, why + boxFeet.toShortString() + ", nothing more to put up");
            }
            boxRounds++;
            boxDone = false;
            boxSkipped.clear();
            current = null;
        }
        if (arrow) shotHandled = shot;
        boolean blocks = CornerWallTask.wallItems(mod).length > 0;
        // (pillbox_top_support) to the cell's middle first while a side is still open, so the body stands in none of them
        if (topKey && blocks && centreTicks < CENTRE_TICKS && sideOpen(level)
                && SkelCover.offCentre(player.getX(), player.getZ(), boxFeet.getX(), boxFeet.getZ(), SkelCover.CENTRE_SLACK)) {
            centreTicks++;
            mod.getInputControls().releaseOwnedBy(keys);
            mod.getClientBaritone().getPathingBehavior().requestPause();
            centre(mod, player);
            return null;
        }
        BlockPos next = blocks && boxClicks < BOX_MAX_CLICKS ? nextBoxCell(level, player) : null;
        // (Tuning box_strike_cell, a fault fix of 1 Jan 2027, on) a side whose cell only a mob keeps open: the mob is struck out of it.
        // the box waited a second a round for it to leave, and its blows, or a witch's splash past it, came in through that side: two
        // deaths in '4 of 5 cells shut'
        if (next == null && blocks && boxClicks < BOX_MAX_CLICKS && strikeCellOn() && strikeTicks < STRIKE_TICKS
                && strikeOut(mod, player, level, now)) return null;
        // (Tuning pillbox_break_torch, a fault fix of 23 Dec 2026, on) a side still open over a torch: nothing can be clicked against a
        // torch and no block goes into its cell, so the side stayed open through every round, three boxes of the last four that did.
        // the other sides first, then the torch is broken (one hit) and the side is built from its cell
        if (next == null && blocks && boxClicks < BOX_MAX_CLICKS && breakTorchOn() && torchTicks < TORCH_TICKS) {
            BlockPos torch = torchCell(mod, level);
            if (torch != null) {
                torchTicks++;
                if (!torch.equals(torchAt)) {
                    torchAt = torch;
                    torchBreak = new adris.altoclef.tasks.construction.DestroyBlockTask(torch);
                    Debug.logInternal("combat: " + boxLead + "pillbox_break_torch: "
                            + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(torch).getBlock()).getPath()
                            + " at " + torch.toShortString() + " keeps a side open, breaking it");
                }
                mod.getInputControls().releaseOwnedBy(keys);
                return torchBreak;
            }
        }
        // (pillbox_top_support) the sides done as far as they go and the top with nothing to go against: a block on a wall's top
        if (next == null && topKey && blocks && topJumps < SkelCover.TOP_JUMPS && !CornerWallTask.solid(level, boxFeet.above(2))) {
            BlockPos support = topSupportCell(level, player);
            if (support != null) return jumpForSupport(mod, now, support);
        }
        if (next == null) {
            boxDone = true;
            boxDoneAt = now;
            int up = 0;
            for (BlockPos cell : boxCells) if (CornerWallTask.solid(level, cell)) up++;
            Debug.logInternal("combat: " + boxLead + "pillbox up at " + boxFeet.toShortString() + ": " + up + " of " + boxCells.size()
                    + " cells shut" + (CornerWallTask.solid(level, boxFeet.above(2)) ? ""
                    : ", no top (nothing to put it against" + (topJumps > 0 ? ", " + topJumps + (topJumps == 1 ? " jump" : " jumps") + " for a support" : "") + ")")
                    + openWhy(level, player) + feetWhy(level, player));
            if (up == 0) return failOrDig(mod, "no block of the pillbox went in at " + boxFeet.toShortString());
            return stand(mod);
        }
        if (!next.equals(current)) {
            current = next;
            currentSince = now;
            boxClicks++;
        }
        placing = true;
        mod.getClientBaritone().getPathingBehavior().requestPause();
        if (now - currentSince > CELL_TICKS || !CornerWallTask.click(mod, player, level, next, CornerWallTask.BESIDE_SUPPORT, keys)) {
            boxSkipped.add(next);
            current = null;
        } else {
            clicked.putIfAbsent(next, boxLead);
        }
        return null;
    }

    // the pillbox's next cell: in order, the first not shut that a block can go into with a face beside it; a side cell with no
    // face yet gets the cell under it first (its top face is the one the side needs over open ground)
    private BlockPos nextBoxCell(Level level, LocalPlayer player) {
        // (Tuning cover_melee_hold, 24 Nov 2026, off) an adult zombie kind within ZOMBIE_SIDE_NEAR: its side first, so the open
        // side the hold lets one zombie stand at is the one shut next
        BlockPos toward = CombatCommit.coverMeleeHoldOn() ? zombieSideCell(level, player) : null;
        if (toward != null) return toward;
        for (BlockPos cell : boxCells) {
            if (feetTooOn() && witch && cell.getY() == boxFeet.getY() + 1 && feetOpen(level, cell.below())) {
                BlockPos feet = cell.below();
                int at = feetFirst(boxUsable(level, player, feet), ledgeFillOn() && !CornerWallTask.solid(level, feet.below())
                        && boxUsable(level, player, feet.below()));
                if (at > 0) return at == 1 ? feet : feet.below();
            }
            if (CornerWallTask.solid(level, cell)) continue;
            if (boxUsable(level, player, cell)) return cell;
            BlockPos below = cell.below();
            if (cell.getY() == boxFeet.getY() + 1 && boxUsable(level, player, below)) return below;
            // (Tuning pillbox_ledge_fill, a fault fix of 23 Dec 2026, on) a side over a step down has no face there either: the cell one
            // lower first, on the ground of the step, which the eye over the cell's middle still sees past the edge. four of the first
            // six boxes that said why stood open over such a side (openWhy: 'no face in sight; under it no face in sight')
            if (ledgeFillOn() && cell.getY() == boxFeet.getY() + 1 && !CornerWallTask.solid(level, below)
                    && boxUsable(level, player, below.below())) return below.below();
            // (Tuning pillbox_corner_face, a fix of 20 Nov 2026, on) a side over a drop has no face under it either: a corner beside
            // it, against the side wall already up, gives it one. the box stood '4 of 5 cells shut' with its side toward a
            // skeleton a block lower open through both retry rounds (heel-101, heel-110-mc2)
            if (cornerFaceOn() && cell.getY() == boxFeet.getY() + 1) {
                int sx = cell.getX() - boxFeet.getX(), sz = cell.getZ() - boxFeet.getZ();
                for (int k = -1; k <= 1; k += 2) {
                    BlockPos corner = cell.offset(sz * k, 0, sx * k);
                    if (boxUsable(level, player, corner)) return corner;
                }
            }
        }
        return null;
    }

    // (cover_melee_hold) how near an adult zombie kind turns the pillbox's next cell toward it
    static final double ZOMBIE_SIDE_NEAR = 6;

    // (cover_melee_hold) of the side cells not shut that a block can go into, the one whose side from the buddy lies nearest the
    // direction of the nearest adult zombie kind within ZOMBIE_SIDE_NEAR; null with none about or no such cell (the order as
    // before then)
    private BlockPos zombieSideCell(Level level, LocalPlayer player) {
        Zombie near = null;
        double nearest = ZOMBIE_SIDE_NEAR;
        for (Zombie z : level.getEntitiesOfClass(Zombie.class, player.getBoundingBox().inflate(ZOMBIE_SIDE_NEAR), SkelCoverTask::adultZombie)) {
            double d = z.distanceTo(player);
            if (d <= nearest) {
                nearest = d;
                near = z;
            }
        }
        if (near == null) return null;
        double dx = near.getX() - player.getX(), dz = near.getZ() - player.getZ();
        if (dx * dx + dz * dz < 1e-6) return null;
        BlockPos best = null;
        double bestDot = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < 4 && i < boxCells.size(); i++) {
            BlockPos cell = boxCells.get(i);
            if (CornerWallTask.solid(level, cell) || !boxUsable(level, player, cell)) continue;
            double dot = (cell.getX() - boxFeet.getX()) * dx + (cell.getZ() - boxFeet.getZ()) * dz;
            if (dot > bestDot) {
                bestDot = dot;
                best = cell;
            }
        }
        return best;
    }

    static boolean strikeCellOn() {
        return adris.altoclef.util.helpers.Tuning.get("box_strike_cell", 0) > 0;
    }

    static boolean ownFloorOn() {
        return adris.altoclef.util.helpers.Tuning.get("box_own_floor", 0) > 0;
    }

    // (box_own_floor) the cell over the block that carries the body, when that is not the feet's own cell and there is room to stand
    // in it; null with a floor under the feet's cell
    private static BlockPos carrier(Level level, LocalPlayer player, BlockPos feet) {
        if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                || !level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty()) return null;
        BlockPos on = player.getOnPos().above(), at = player.blockPosition();
        if (on.equals(feet) || !at.equals(feet) && !at.equals(on) || on.getY() != feet.getY() || on.distManhattan(feet) > 2) return null;
        return CornerWallTask.takesBlock(level, on.below(), Direction.UP)
                && level.getBlockState(on).getCollisionShape(level, on).isEmpty()
                && level.getBlockState(on.above()).getCollisionShape(level, on.above()).isEmpty() ? on : null;
    }

    // (box_strike_cell) one tick of it: the first side a mob alone keeps open, a punch at the mob with the wall's block in hand (the
    // knock is the same whatever is held, and the block goes in as soon as the cell is free), the sword once that did not do. true
    // while there is such a side
    private boolean strikeOut(AltoClef mod, LocalPlayer player, Level level, long now) {
        Mob mob = null;
        for (int i = 0; i < 4 && i < boxCells.size() && mob == null; i++) {
            BlockPos cell = boxCells.get(i);
            if (!CornerWallTask.solid(level, cell)) mob = inSide(mod, player, level, cell);
            if (mob == null && (!CornerWallTask.solid(level, cell) || witch && feetTooOn())) mob = inSide(mod, player, level, cell.below());
        }
        if (mob == null) return false;
        if (mob.getId() != struckId) {
            struckId = mob.getId();
            strikeSince = 0;
            Debug.logInternal("combat: " + boxLead + "box_strike_cell: "
                    + net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath() + " #" + struckId
                    + " keeps a side open, striking it out");
        }
        strikeTicks++;
        strikeSince++;
        mod.getInputControls().releaseOwnedBy(keys);
        mod.getClientBaritone().getPathingBehavior().requestPause();
        // (totem_hand) the next blow kills: the shield stays up for it
        if (adris.altoclef.control.TotemHand.holdsThrough()) return true;
        if (wantsSword(strikeSince, player.hasEffect(net.minecraft.world.effect.MobEffects.WEAKNESS))) {
            strikeId = mob.getId();
            return true;
        }
        placing = true;
        var extras = mod.getControllerExtras();
        extras.aimAtOverPath(mob);
        if (!player.isUsingItem() && (now < punchAt || now - punchAt >= PUNCH_GAP) && extras.onTarget(mob) && extras.attack(mob)) punchAt = now;
        return true;
    }

    // a punch does no damage under Weakness, and so no knock; and one that left the cell taken for so long will not do
    static boolean wantsSword(int ticks, boolean weak) {
        return weak || ticks > PUNCH_TICKS;
    }

    // the mob to strike in this cell, a mount for its rider; null when a block goes in as it is, when something else keeps it out
    // too, or when one in it is better left
    private Mob inSide(AltoClef mod, LocalPlayer player, Level level, BlockPos cell) {
        if (!level.getBlockState(cell).canBeReplaced() || !level.getFluidState(cell).isEmpty()
                || CornerWallTask.support(level, player, cell, CornerWallTask.BESIDE_SUPPORT) == null) return null;
        AABB box = new AABB(cell);
        if (player.getBoundingBox().intersects(box)) return null;
        Mob out = null;
        for (net.minecraft.world.entity.Entity e : level.getEntities(player, box)) {
            if (!e.blocksBuilding) continue;
            if (!(e.getRootVehicle() instanceof Mob root) || !root.isAlive()) return null;
            boolean enemy = false;
            for (net.minecraft.world.entity.Entity part : (Iterable<net.minecraft.world.entity.Entity>) root.getSelfAndPassengers()::iterator) {
                if (part instanceof net.minecraft.world.entity.player.Player || leave(part)
                        || part instanceof Mob m && adris.altoclef.util.helpers.EntityHelper.isCalmNeutral(mod, m)) return null;
                enemy |= part instanceof net.minecraft.world.entity.monster.Enemy;
            }
            if (!enemy) return null;
            if (out == null) out = root;
        }
        return out;
    }

    // never struck for a wall: a punch lights no creeper but keeps it near, and wakes an enderman or a warden
    private static boolean leave(net.minecraft.world.entity.Entity e) {
        return leave(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath());
    }

    static boolean leave(String type) {
        return type.equals("creeper") || type.equals("enderman") || type.equals("warden");
    }

    static boolean ledgeFillOn() {
        return adris.altoclef.util.helpers.Tuning.get("pillbox_ledge_fill", 0) > 0;
    }

    static boolean breakTorchOn() {
        return adris.altoclef.util.helpers.Tuning.get("pillbox_break_torch", 0) > 0;
    }

    // (pillbox_break_torch) the cell of a side still open, at the eye's height or under it, with a torch or the like in it that may
    // be broken; null for none
    private BlockPos torchCell(AltoClef mod, Level level) {
        for (int i = 0; i < 4 && i < boxCells.size(); i++) {
            BlockPos cell = boxCells.get(i);
            if (CornerWallTask.solid(level, cell) && !(witch && feetTooOn())) continue;
            for (BlockPos c : new BlockPos[] {cell, cell.below()}) {
                if (inTheWay(level, c) && !mod.getExtraBaritoneSettings().shouldAvoidBreaking(c)) return c;
            }
        }
        return null;
    }

    // one hit breaks it, nothing stands on it and no block can be placed into it: a torch, a flower, a sapling. no crop of a
    // farm and nothing that gives a signal
    static boolean inTheWay(Level level, BlockPos c) {
        return inTheWay(level.getBlockState(c), level.getBlockState(c).getCollisionShape(level, c).isEmpty(),
                level.getBlockState(c).getDestroySpeed(level, c));
    }

    static boolean inTheWay(net.minecraft.world.level.block.state.BlockState state, boolean noBody, float hardness) {
        return !state.isAir() && !state.canBeReplaced() && state.getFluidState().isEmpty() && noBody && hardness == 0
                && !state.isSignalSource() && !(state.getBlock() instanceof net.minecraft.world.level.block.CropBlock);
    }

    static boolean cornerFaceOn() {
        return adris.altoclef.util.helpers.Tuning.get("pillbox_corner_face", 0) > 0;
    }

    // (23 Dec 2026, log only) why each side at the eye's height stayed open, "" with all four shut: half the boxes of three days had
    // one to three sides open (92 of 184 shut), most often the last in the order, and no line said what kept the block out
    private String openWhy(Level level, LocalPlayer player) {
        StringBuilder why = new StringBuilder();
        for (int i = 0; i < 4 && i < boxCells.size(); i++) {
            BlockPos cell = boxCells.get(i);
            if (CornerWallTask.solid(level, cell)) continue;
            why.append(why.isEmpty() ? "; open: " : ", ").append("side ").append(i + 1).append(' ')
                    .append(Direction.getApproximateNearest(cell.getX() - boxFeet.getX(), 0, cell.getZ() - boxFeet.getZ()).getName())
                    .append(" (").append(cellWhy(level, player, cell)).append("; under it ").append(cellWhy(level, player, cell.below())).append(", ground ").append(drop(level, cell.below())).append(" down)");
        }
        if (why.isEmpty()) return "";
        return why + String.format(Locale.ROOT, "; the body at %.2f %.2f in the cell, %d ticks to its middle, %d clicks, round %d",
                player.getX() - boxFeet.getX(), player.getZ() - boxFeet.getZ(), centreTicks, boxClicks, boxRounds);
    }

    // how far under this cell the first block with a top to stand on is, 0 right under it; 9 for none within that
    private static int drop(Level level, BlockPos cell) {
        for (int down = 0; down < 9; down++) {
            BlockPos under = cell.below(down + 1);
            if (CornerWallTask.takesBlock(level, under, Direction.UP)) return down;
        }
        return 9;
    }

    private String cellWhy(Level level, LocalPlayer player, BlockPos cell) {
        if (CornerWallTask.solid(level, cell)) return "solid";
        String block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(cell).getBlock()).getPath();
        if (!level.getFluidState(cell).isEmpty() || !level.getBlockState(cell).canBeReplaced()) return block + " in it";
        AABB box = new AABB(cell);
        if (player.getBoundingBox().intersects(box)) return "the body in it";
        for (net.minecraft.world.entity.Entity e : level.getEntities(player, box)) {
            if (e.blocksBuilding) return "a " + net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath() + " in it";
        }
        if (boxSkipped.contains(cell)) return "its click failed";
        return CornerWallTask.support(level, player, cell, CornerWallTask.BESIDE_SUPPORT) == null ? "no face in sight" : "free";
    }

    private boolean boxUsable(Level level, LocalPlayer player, BlockPos cell) {
        return !boxSkipped.contains(cell) && CornerWallTask.open(level, cell, player)
                && CornerWallTask.support(level, player, cell, CornerWallTask.BESIDE_SUPPORT) != null;
    }

    // (pillbox_top_support) a sneaking step toward the cell's middle, by the keys relative to where the buddy looks (the
    // blaze pillbox's own way: sneaking keeps the feet on the block's edge, and the steps are short)
    private void centre(AltoClef mod, LocalPlayer player) {
        centreOn(mod, player, boxFeet);
    }

    // the same toward this cell's middle (cave_notch_cover: the notch's)
    private void centreOn(AltoClef mod, LocalPlayer player, BlockPos cell) {
        double dx = cell.getX() + 0.5 - player.getX(), dz = cell.getZ() + 0.5 - player.getZ();
        double yaw = Math.toRadians(player.getYRot());
        // (forward is (-sin, cos) of the yaw, left (cos, sin): facing south, +z, the left hand is east)
        double f = -dx * Math.sin(yaw) + dz * Math.cos(yaw), l = dx * Math.cos(yaw) + dz * Math.sin(yaw);
        double dead = SkelCover.CENTRE_SLACK / 3;
        var in = mod.getInputControls();
        in.tryPress(Input.SNEAK);
        if (f > dead) in.tryPress(Input.MOVE_FORWARD);
        else if (f < -dead) in.tryPress(Input.MOVE_BACK);
        if (l > dead) in.tryPress(Input.MOVE_LEFT);
        else if (l < -dead) in.tryPress(Input.MOVE_RIGHT);
    }

    // (pillbox_top_support) a side cell at the eye's height still open
    static boolean witchSideWallOn() {
        return adris.altoclef.util.helpers.Tuning.get("witch_side_wall", 0) > 0;
    }

    public static final String WITCH_SIDE_NOW = "witch_side_now";

    // (witch_side_now) a witch's shut hole with a side open at the eye's height walls it at once (witch_side_wall's box)
    static boolean witchSideNowOn() {
        return adris.altoclef.util.helpers.Tuning.get(WITCH_SIDE_NOW, 0) > 0;
    }

    static boolean noBlockGiveUpOn() {
        return adris.altoclef.util.helpers.Tuning.get("pillbox_no_block_give_up", 0) > 0;
    }

    static boolean lineGiveUpOn() {
        return adris.altoclef.util.helpers.Tuning.get("pillbox_line_give_up", 0) > 0;
    }

    // the box's cells shut now, walls and top
    private int shutCells(Level level) {
        int up = 0;
        for (BlockPos cell : boxCells) if (CornerWallTask.solid(level, cell)) up++;
        return up;
    }

    static boolean pillboxOpenRetryOn() {
        return adris.altoclef.util.helpers.Tuning.get("pillbox_open_retry", 0) > 0;
    }

    // (Tuning pillbox_feet_too, a fault fix of 23 Dec 2026, on) in a witch's cover the side at the feet's height goes in before the one
    // at the eye's, and an open one counts as an open side. with a face for the upper block beside it the lower cell was never
    // asked for: the box stood on a pillar, '5 of 5 cells shut', and a witch two blocks lower threw three bottles in at the feet
    // (hekseten6 r24). afterwards the wall over it hides its face from the eye, so it goes first
    static boolean feetTooOn() {
        return adris.altoclef.util.helpers.Tuning.get("pillbox_feet_too", 0) > 0;
    }

    // which cell a side open at the feet gets first: 1 the feet's own, 2 the one under it (a step down), 0 neither can be had
    static int feetFirst(boolean feetUsable, boolean underUsable) {
        return feetUsable ? 1 : underUsable ? 2 : 0;
    }

    // a bottle flies through this cell: nothing in it to stop one (a slab, a fence or a stair does well enough)
    private static boolean feetOpen(Level level, BlockPos cell) {
        return level.getBlockState(cell).getCollisionShape(level, cell).isEmpty();
    }

    private String feetWhy(Level level, LocalPlayer player) {
        if (!witch || !feetTooOn()) return "";
        StringBuilder why = new StringBuilder();
        for (int i = 0; i < 4 && i < boxCells.size(); i++) {
            BlockPos feet = boxCells.get(i).below();
            if (!feetOpen(level, feet)) continue;
            why.append(why.isEmpty() ? "; open at the feet: " : ", ")
                    .append(Direction.getApproximateNearest(feet.getX() - boxFeet.getX(), 0, feet.getZ() - boxFeet.getZ()).getName())
                    .append(" (").append(cellWhy(level, player, feet)).append(')');
        }
        return why.toString();
    }

    private boolean sideOpen(Level level) {
        for (int i = 0; i < 4 && i < boxCells.size(); i++) {
            if (!CornerWallTask.solid(level, boxCells.get(i))) return true;
            if (witch && feetTooOn() && feetOpen(level, boxCells.get(i).below())) return true;
        }
        return false;
    }

    // (pillbox_top_support) the cell on a wall's top the top can go against, the skeleton's side first (SkelCover.topSupportSide):
    // its wall at the eye's height up and the cell over it free for a block; null when the top has a face already or none will do
    private BlockPos topSupportCell(Level level, LocalPlayer player) {
        BlockPos top = boxFeet.above(2);
        boolean faced = CornerWallTask.support(level, player, top, CornerWallTask.BESIDE_SUPPORT) != null;
        int sides = Math.min(4, boxCells.size());
        boolean[] up = new boolean[sides];
        boolean[] free = new boolean[sides];
        for (int i = 0; i < sides; i++) {
            BlockPos wall = boxCells.get(i);
            up[i] = CornerWallTask.solid(level, wall);
            free[i] = !boxSkipped.contains(wall.above()) && CornerWallTask.open(level, wall.above(), player);
        }
        int side = SkelCover.topSupportSide(faced, up, free);
        return side < 0 ? null : boxCells.get(side).above();
    }

    // (pillbox_top_support) the jump for the top's support: the block in hand first, then the jump; the click comes in the air
    private Task jumpForSupport(AltoClef mod, long now, BlockPos support) {
        placing = true;
        mod.getClientBaritone().getPathingBehavior().requestPause();
        net.minecraft.world.item.Item[] blocks = CornerWallTask.wallItems(mod);
        if (!StorageHelper.isEquipped(mod, blocks)) {
            mod.getSlotHandler().forceEquipItem(blocks, true);
            return null;
        }
        if (topJumps == 0) {
            Debug.logInternal("combat: " + boxLead + "the pillbox's top has nothing to go against at " + boxFeet.above(2).toShortString()
                    + ": a block on the wall's top at " + support.toShortString() + " first, at the top of a jump");
        }
        topJumps++;
        jumpFor = support;
        jumpAt = now;
        mod.getInputControls().releaseOwnedBy(keys);
        mod.getInputControls().tryPress(Input.JUMP);
        return null;
    }

    // (pillbox_top_support) in the air: the click on the wall's top face once the eye is over it (the face is in sight from above
    // only, and the click is the plain one, our own ray along the look)
    private Task jumpClick(AltoClef mod, LocalPlayer player, Level level) {
        placing = true;
        mod.getClientBaritone().getPathingBehavior().requestPause();
        if (CornerWallTask.solid(level, jumpFor)) return null;
        if (SkelCover.eyeOverTop(player.getEyeY(), jumpFor.getY()) && CornerWallTask.open(level, jumpFor, player)
                && CornerWallTask.click(mod, player, level, jumpFor, ON_TOP, keys)) {
            clicked.putIfAbsent(jumpFor, boxLead);
        }
        return null;
    }

    // the first cell a block can go into, skeleton by skeleton nearest first: on the line from the buddy's eye to the
    // skeleton's eye, outside the buddy's own box, within LINE_REACH; each cell at the eye's height followed by the one under
    // it (its block is the face the head's one needs over open ground, and it stops a low arrow)
    private BlockPos nextCell(Level level, LocalPlayer player, Seen s) {
        Vec3 eye = player.getEyePosition();
        AABB body = player.getBoundingBox().inflate(0.01);
        int eyeY = (int) Math.floor(eye.y);
        for (Mob mob : s.lines()) {
            for (int[] c : SkelCover.rayCells(eye.x, eye.y, eye.z, mob.getX(), mob.getEyeY(), mob.getZ(), LINE_REACH)) {
                BlockPos cell = new BlockPos(c[0], c[1], c[2]);
                if (body.intersects(new AABB(cell))) continue;
                if (usable(level, player, cell)) return cell;
                if (cell.getY() == eyeY) {
                    BlockPos below = cell.below();
                    if (!body.intersects(new AABB(below)) && usable(level, player, below)) return below;
                }
            }
        }
        return null;
    }

    private boolean usable(Level level, LocalPlayer player, BlockPos cell) {
        return !skipped.contains(cell) && CornerWallTask.open(level, cell, player)
                && CornerWallTask.support(level, player, cell, CornerWallTask.BESIDE_SUPPORT) != null;
    }

    // a block of ours that showed up: its line, once
    private void sayPlaced(Level level) {
        for (Map.Entry<BlockPos, String> e : clicked.entrySet()) {
            BlockPos cell = e.getKey();
            if (!CornerWallTask.solid(level, cell) || !said.add(cell)) continue;
            Debug.logInternal("combat: " + e.getValue() + "a block at " + cell.getX() + " " + cell.getY() + " " + cell.getZ());
        }
    }

    // ---- (cave_notch_cover) the notch in the cave wall

    // the nearest notch from the feet (CornerWallTask.notch): taken, true; none, false (and said once a cover)
    private boolean startNotch(AltoClef mod, LocalPlayer player, Level level, Seen s, BlockPos feet, long now) {
        if (notchTried) return false;
        notchTried = true;
        String lead = lead(s, player);
        CaveNotch.Notch n = CornerWallTask.notch(mod, level, feet);
        if (n == null) {
            Debug.logInternal("combat: " + lead + "no notch in a cave wall within " + (int) CaveNotch.REACH + " of " + feet.toShortString()
                    + " (cave_notch_cover)");
            return false;
        }
        notch = n;
        notchCell = new BlockPos(n.x(), n.y(), n.z());
        notchIn = null;
        notchSince = now;
        notchInAt = -1;
        notchShutAt = -1;
        notchDone = false;
        notchArrow = false;
        notchSkipped.clear();
        notchCentreTicks = 0;
        current = null;
        notchLead = lead;
        int[] o = n.opening();
        Debug.logInternal(String.format(Locale.ROOT, "combat: %sno ground to dig at %s: a notch in the cave wall at %s, its opening at %s, %.1f off"
                        + " (cave_notch_cover)", lead, feet.toShortString(), notchCell.toShortString(), new BlockPos(o[0], o[1], o[2]).toShortString(),
                Math.sqrt(feet.distSqr(notchCell))));
        mod.getClientBaritone().getPathingBehavior().cancelEverything();
        return true;
    }

    // the walk and the dig into the notch, then its opening shut: the head's height first (its block takes the line to the eyes),
    // with the feet's cell under it first where the head's has no face yet; the feet's cell too when CaveNotch.feetToo says so;
    // then still, as in the dug-in hole
    private Task notchTick(AltoClef mod, LocalPlayer player, Level level, long now, boolean arrow, long shot) {
        BlockPos cell = notchCell;
        BlockPos feet = player.blockPosition();
        if (notchInAt < 0) {
            if (feet.equals(cell) && player.onGround()) {
                notchInAt = now;
                mod.getClientBaritone().getPathingBehavior().cancelEverything();
                Debug.logInternal(String.format(Locale.ROOT, "combat: %sin the notch at %s after %.1f s (cave_notch_cover)", notchLead,
                        cell.toShortString(), (now - notchSince) / 20.0));
            } else {
                if (now - notchSince > NOTCH_TICKS) {
                    return notchGiveUp(mod, player, "not in the notch at " + cell.toShortString() + " in " + NOTCH_TICKS / 20 + " s");
                }
                if (mod.getFoodChain().isTryingToEat()) return stand(mod);
                // (the shield's use key would stop the dig: down while the notch goes in, as while a block goes in)
                placing = true;
                if (notchIn == null) notchIn = new NotchIn(cell);
                return notchIn;
            }
        }
        if (!player.onGround() || mod.getFoodChain().isTryingToEat()) return stand(mod);
        if (!feet.equals(cell)) return notchGiveUp(mod, player, "knocked out of the notch at " + cell.toShortString());
        if (arrow) shotHandled = shot;
        List<BlockPos> heads = openSides(level, cell.above());
        List<BlockPos> lows = openSides(level, cell);
        BlockPos next = null;
        for (BlockPos h : heads) {
            if (notchUsable(level, player, h)) {
                next = h;
                break;
            }
            BlockPos below = h.below();
            if (lows.contains(below) && notchUsable(level, player, below)) {
                next = below;
                break;
            }
        }
        if (heads.isEmpty()) {
            if (notchShutAt < 0) {
                notchShutAt = now;
                Debug.logInternal("combat: " + notchLead + "the notch at " + cell.toShortString() + " shut at the head's height, "
                        + lows.size() + " open at the feet's (cave_notch_cover)");
            }
            boolean arrowIn = arrow && shot > notchShutAt + SETTLE_TICKS;
            if (arrowIn && lows.isEmpty()) {
                notch = null;
                notchIn = null;
                return failOrDig(mod, "an arrow in the shut notch at " + cell.toShortString());
            }
            notchArrow |= arrowIn;
            Seen s = seen.get();
            boolean settled = now - notchShutAt >= SETTLE_TICKS;
            boolean lineLeft = settled && (!s.lines().isEmpty() || !s.witchLines().isEmpty());
            if (!lows.isEmpty() && CaveNotch.feetToo(lineLeft, smallMobNear(level, player), notchArrow)) {
                for (BlockPos l : lows) {
                    if (notchUsable(level, player, l)) {
                        next = l;
                        break;
                    }
                }
            }
            if (next == null) {
                if (!notchDone) {
                    notchDone = true;
                    Debug.logInternal("combat: " + notchLead + "shut in the notch at " + cell.toShortString() + (lows.isEmpty() ? "" : ", "
                            + lows.size() + " open at the feet's height") + " (cave_notch_cover)");
                }
                return stand(mod);
            }
        }
        Item[] blocks = CornerWallTask.wallItems(mod);
        if (blocks.length == 0) {
            // (the two dug blocks on their way into the bag)
            if (now - notchInAt <= NOTCH_PICKUP_TICKS) return stand(mod);
            return notchGiveUp(mod, player, "no block to shut the notch at " + cell.toShortString() + " with");
        }
        if (next == null) return notchGiveUp(mod, player, "the opening of the notch at " + cell.toShortString() + " would not shut at the head's height");
        // (the body in the cell a block goes into: a step to the notch's middle first)
        if (player.getBoundingBox().intersects(new AABB(next)) && notchCentreTicks < CENTRE_TICKS) {
            notchCentreTicks++;
            mod.getInputControls().releaseOwnedBy(keys);
            mod.getClientBaritone().getPathingBehavior().requestPause();
            centreOn(mod, player, cell);
            return null;
        }
        if (!next.equals(current)) {
            current = next;
            currentSince = now;
        }
        placing = true;
        mod.getClientBaritone().getPathingBehavior().requestPause();
        if (now - currentSince > CELL_TICKS || !CornerWallTask.click(mod, player, level, next, CornerWallTask.BESIDE_SUPPORT, keys)) {
            notchSkipped.add(next);
            current = null;
        } else {
            clicked.putIfAbsent(next, notchLead);
        }
        return null;
    }

    // a notch given up: the pillbox where the buddy stands, as without the key, else the cover's give-up
    private Task notchGiveUp(AltoClef mod, LocalPlayer player, String why) {
        Debug.logInternal("combat: " + notchLead + "the notch given up: " + why + " (cave_notch_cover)");
        notch = null;
        notchIn = null;
        current = null;
        mod.getClientBaritone().getPathingBehavior().cancelEverything();
        if (player.onGround() && !boxing && CornerWallTask.wallItems(mod).length > 0) {
            startBox(player, seen.get());
            return null;
        }
        return failOrDig(mod, why);
    }

    // the cells beside this one, on the four sides, that are not solid
    private static List<BlockPos> openSides(Level level, BlockPos c) {
        List<BlockPos> out = new ArrayList<>();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (!CornerWallTask.solid(level, c.relative(d))) out.add(c.relative(d));
        }
        return out;
    }

    private boolean notchUsable(Level level, LocalPlayer player, BlockPos cell) {
        return !notchSkipped.contains(cell) && CornerWallTask.open(level, cell, player)
                && CornerWallTask.support(level, player, cell, CornerWallTask.BESIDE_SUPPORT) != null;
    }

    // a hostile small enough for a one-high cell (a baby zombie, a cave spider, a silverfish) within SMALL_MOB_NEAR
    private static boolean smallMobNear(Level level, LocalPlayer player) {
        return !level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(SMALL_MOB_NEAR),
                m -> m.isAlive() && m instanceof net.minecraft.world.entity.monster.Enemy && m.getBbHeight() < 1 && m.getBbWidth() < 1).isEmpty();
    }

    // (cave_notch_cover) the walk into the notch's cell: Baritone's goal there, which breaks its two cells on the way in from the
    // opening; never a wander (a wander under arrows walks off into the open)
    static final class NotchIn extends adris.altoclef.tasks.movement.CustomBaritoneGoalTask {
        private final BlockPos cell;

        NotchIn(BlockPos cell) {
            super(false);
            this.cell = cell;
        }

        @Override
        protected baritone.api.pathing.goals.Goal newGoal(AltoClef mod) {
            return new baritone.api.pathing.goals.GoalBlock(cell);
        }

        @Override
        protected boolean isEqual(Task other) {
            return other instanceof NotchIn n && n.cell.equals(cell);
        }

        @Override
        protected String toDebugString() {
            return "Digging into the cave wall at " + cell.toShortString();
        }
    }

    // "skeleton cover: 2 skeletons with a line within 11.5 at 5.0 hp, " ("witch cover: 1 witch with a line within 8.0 at 9.0 hp, ",
    // "mount cover: at 12.0 hp, ")
    private String lead(Seen s, LocalPlayer player) {
        if (mount) return String.format(Locale.ROOT, "mount cover: at %.1f hp, ", player.getHealth());
        if (witch) {
            int w = s.witchLines().size();
            String within = Double.isInfinite(s.witchLineDist()) ? "range" : String.format(Locale.ROOT, "%.1f", s.witchLineDist());
            return String.format(Locale.ROOT, "witch cover: %d %s with a line within %s at %.1f hp, ", w, w == 1 ? "witch" : "witches",
                    within, player.getHealth());
        }
        int n = s.lines().size();
        String within = Double.isInfinite(s.lineDist()) ? "range" : String.format(Locale.ROOT, "%.1f", s.lineDist());
        return String.format(Locale.ROOT, "skeleton cover: %d %s with a line within %s at %.1f hp, ", n, n == 1 ? "skeleton" : "skeletons",
                within, player.getHealth());
    }
}
