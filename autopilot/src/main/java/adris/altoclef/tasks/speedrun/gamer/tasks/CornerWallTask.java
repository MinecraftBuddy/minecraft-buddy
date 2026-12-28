package adris.altoclef.tasks.speedrun.gamer.tasks;

import adris.altoclef.AltoClef;
import adris.altoclef.AltoSettings;
import adris.altoclef.Debug;
import adris.altoclef.tasks.movement.GetDownColumnTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.baritone.GoalColumnDown;
import adris.altoclef.util.helpers.CombatCommit;
import adris.altoclef.util.helpers.CornerWall;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.Tuning;
import baritone.api.utils.RayTraceUtils;
import baritone.api.utils.input.Input;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ConcurrentModificationException;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

// (the buddy's fork, Tuning unarmed_no_corner_fight, a fix of 13 Nov 2026) the wall of an unarmed run with no room
// (CombatCommit.wallInstead): a full block from the bag put between the buddy and the mob, at the head's height first, then at
// the feet's; or, with no cell between free (the mob stands in it), two down where the buddy stands and the cell over the head
// shut, as a player digs in. CornerWall has the rules, CombatCommit decides when and how long the run holds behind it; this
// clicks, digs and says how it stands. the click is MobDefenseChain.placeCell's
public final class CornerWallTask extends Task {
    private enum Stage {
        PICK, BLOCK, DIG, ROOF, BUILT, FAILED
    }

    // one cell's click gets this long (the block in hand, the look, the click, the block showing up) before the next is tried
    private static final long CELL_TICKS = 20;
    private static final long DIG_TICKS = 120;
    private static final long ROOF_TICKS = 40;
    // the block the dig just broke is on its way into the bag this long at most
    private static final long PICKUP_TICKS = 20;
    private static final double REACH = 4.5;
    // the top clicks the walls of the hole, then the cell over it; a cell beside the buddy its floor first (the top face one
    // block ahead is in plain view), then the sides, then the cell over it
    private static final Direction[] TOP_SUPPORT = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP};
    public static final Direction[] BESIDE_SUPPORT = {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP};

    private final int foeId;
    // (Tuning skel_cover) the dig alone, no block between: the skeleton cover's way down when no cell between takes a block
    // (SkelCoverTask). say starts each line this task writes after "combat: "
    private final boolean digOnly;
    // (mount_hole) this hole may go down in sand
    private final boolean sand;
    private final String say;
    // (Tuning creeper_no_heading_block) how deep the dig goes, and whether the top is shut after it: a creeper's wall digs one
    // down and leaves the top open (its fuse is a second and a half; two down and a roof take longer than that)
    private final int digDepth;
    private final boolean roofs;
    private Stage stage = Stage.PICK;
    private long stageSince = Long.MIN_VALUE;
    private String foeName = "mob";
    private final Set<BlockPos> cells = new LinkedHashSet<>();
    private final Set<BlockPos> skipped = new HashSet<>();
    private final Set<BlockPos> said = new HashSet<>();
    private BlockPos current;
    private long currentSince;
    private BlockPos column;
    private int floorY;
    private int depth;
    // the hole is shut over the head (a top went in, or it was shut already): SkelCoverTask's dig_first counts a hole without
    // one as no cover from a skeleton
    private boolean topShut;
    private final Object keys = new Object();

    public CornerWallTask(int foeId) {
        this(foeId, false, "cornered and unarmed: ", CornerWall.DEPTH, true, false);
    }

    private CornerWallTask(int foeId, boolean digOnly, String say, int digDepth, boolean roofs, boolean sand) {
        this.sand = sand;
        this.foeId = foeId;
        this.digOnly = digOnly;
        this.say = say;
        this.digDepth = digDepth;
        this.roofs = roofs;
    }

    // (the buddy's fork, Tuning creeper_no_heading_block, a fix of 13 Nov 2026) a creeper step with no safe heading: a block
    // from the bag in a cell beside the buddy toward the creeper (the head's height first, which takes its line and stops the
    // swell, then the feet's, which takes the blast's rays at its feet), else one down where the buddy stands (CreeperStepTask)
    // (Tuning creeper_hole_cap, a fix of 21 Nov 2026, on) the one-down hole gets its top shut over the head (the ROOF stage, as
    // digIn's): with it open, a creeper coming down from higher ground never came within 3 to light, walked on and dropped into
    // the column, and blew 0.7 and 0.6 off, 20 to 0 (heel-127-mc3 r2, heel-128-mc3 r3). capped, it cannot get in, and one on the
    // cap is 3 above the feet and never lights (SwellGoal: within 3, feet to feet)
    public static CornerWallTask creeper(int creeperId) {
        return new CornerWallTask(creeperId, false, "creeper with no way out: ", CREEPER_DEPTH,
                adris.altoclef.util.helpers.Tuning.get("creeper_hole_cap", 0) > 0, false);
    }

    public static final int CREEPER_DEPTH = 1;

    // two down where the buddy stands and the top shut, nothing else (SkelCoverTask)
    static CornerWallTask digIn(String say) {
        return digIn(say, false);
    }

    // sand: (mount_hole) in sand too, where its shaft stands
    static CornerWallTask digIn(String say, boolean sand) {
        return new CornerWallTask(-1, true, say, CornerWall.DEPTH, true, sand);
    }

    // built with the cell over the head shut (false while building, for a wall of blocks and for a hole left open)
    public boolean topShut() {
        return topShut;
    }

    // what CombatCommit.wallFacts hears: building until it is up or given up
    public CombatCommit.WallState state() {
        return switch (stage) {
            case BUILT -> CombatCommit.WallState.BUILT;
            case FAILED -> CombatCommit.WallState.FAILED;
            default -> CombatCommit.WallState.BUILDING;
        };
    }

    // a wall is to be had here: a full block in the bag, or ground under the buddy to dig two down
    public static boolean offered(AltoClef mod) {
        return offered(mod, CornerWall.DEPTH);
    }

    // the same for a dig of this depth (the creeper's is one)
    public static boolean offered(AltoClef mod, int depth) {
        LocalPlayer player = mod.getPlayer();
        if (player == null) return false;
        return wallItems(mod).length > 0 || (player.onGround() && diggable(mod, mod.getWorld(), player.blockPosition(), depth));
    }

    @Override
    protected void onStart(AltoClef mod) {
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        mod.getInputControls().releaseOwnedBy(keys);
    }

    @Override
    protected boolean isEqual(Task other) {
        return other == this;
    }

    @Override
    protected String toDebugString() {
        return (digOnly ? "Digging in (" : "Walling off a corner (") + stage + ")";
    }

    private void enter(Stage next, long now) {
        stage = next;
        stageSince = now;
        mod().getInputControls().releaseOwnedBy(keys);
    }

    private static AltoClef mod() {
        return AltoClef.getInstance();
    }

    private void fail(String why, long now) {
        Debug.logInternal("combat: " + say + (digOnly ? "no hole (" : "no wall (") + why + ")");
        enter(Stage.FAILED, now);
    }

    @Override
    protected Task onTick(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        Level level = mod.getWorld();
        long now = level.getGameTime();
        if (stageSince == Long.MIN_VALUE) stageSince = now;
        return switch (stage) {
            case PICK -> pick(mod, player, level, now);
            case BLOCK -> block(mod, player, level, now);
            case DIG -> dig(mod, player, level, now);
            case ROOF -> roof(mod, player, level, now);
            case BUILT -> {
                // (cover_in_column) a dug hole holds only with the feet in it: knocked out after it was built, it is no cover
                if (inColumnOn() && column != null && !inColumn(player)) {
                    fail("knocked out of the hole: the feet at " + player.blockPosition().toShortString() + ", the column at "
                            + column.getX() + " " + column.getZ(), now);
                }
                yield stand(mod);
            }
            case FAILED -> stand(mod);
        };
    }

    static boolean inColumnOn() {
        return adris.altoclef.util.helpers.Tuning.get("cover_in_column", 0) > 0;
    }

    // the feet in the dug column's cell (x and z), at whatever depth: no column dug is never in one
    private boolean inColumn(LocalPlayer player) {
        BlockPos feet = player.blockPosition();
        return column != null && feet.getX() == column.getX() && feet.getZ() == column.getZ();
    }

    // behind the wall (or given up, till the machine lets go): still, the path paused
    private Task stand(AltoClef mod) {
        mod.getInputControls().releaseOwnedBy(keys);
        mod.getClientBaritone().getPathingBehavior().requestPause();
        return null;
    }

    private Task pick(AltoClef mod, LocalPlayer player, Level level, long now) {
        // (in the air after a knock: the machine's WALL_BUILD_TICKS bounds the wait)
        if (!player.onGround()) return stand(mod);
        BlockPos feet = player.blockPosition();
        if (digOnly) {
            if (shut(level, feet)) {
                Debug.logInternal("combat: " + say + "shut in already at " + feet.toShortString());
                topShut = true;
                enter(Stage.BUILT, now);
            } else if (diggable(mod, level, feet, digDepth, sand)) {
                startDig(feet, now);
            } else {
                fail("no ground to dig at " + feet.toShortString(), now);
            }
            return null;
        }
        Entity foe = level.getEntity(foeId);
        if (!(foe instanceof LivingEntity alive) || !alive.isAlive()) foe = nearestMob(mod, player);
        if (foe != null) foeName = BuiltInRegistries.ENTITY_TYPE.getKey(foe.getType()).getPath();
        cells.clear();
        if (foe != null && wallItems(mod).length > 0) {
            for (int[] off : CornerWall.between(foe.getX() - player.getX(), foe.getZ() - player.getZ())) {
                BlockPos cell = feet.offset(off[0], off[1], off[2]);
                if (open(level, cell, player)) cells.add(cell);
            }
        }
        // (the head's cell over open ground has its face only once the feet's cell is placed: that one goes first then)
        boolean cellFree = false;
        for (BlockPos cell : cells) cellFree |= support(level, player, cell, BESIDE_SUPPORT) != null;
        boolean dig = diggable(mod, level, feet, digDepth);
        switch (CornerWall.pick(shut(level, feet), cellFree, dig)) {
            case BUILT -> {
                Debug.logInternal("combat: " + say + "shut in already at " + feet.toShortString());
                topShut = true;
                enter(Stage.BUILT, now);
            }
            case BLOCK -> enter(Stage.BLOCK, now);
            case DIG -> startDig(feet, now);
            case NONE -> fail("no free cell between us and the " + foeName + " and no ground to dig at " + feet.toShortString(), now);
        }
        return null;
    }

    private void startDig(BlockPos feet, long now) {
        column = feet;
        depth = digDepth;
        floorY = feet.getY() - depth;
        enter(Stage.DIG, now);
    }

    private Task block(AltoClef mod, LocalPlayer player, Level level, long now) {
        boolean any = false;
        BlockPos next = null;
        for (BlockPos cell : cells) {
            if (solid(level, cell)) {
                any = true;
                if (said.add(cell)) {
                    Debug.logInternal("combat: " + say + "a block put between us and the " + foeName + " at "
                            + cell.getX() + " " + cell.getY() + " " + cell.getZ());
                }
                continue;
            }
            if (next == null && !skipped.contains(cell) && open(level, cell, player) && support(level, player, cell, BESIDE_SUPPORT) != null) next = cell;
        }
        if (next == null) {
            if (any) {
                enter(Stage.BUILT, now);
            } else if (player.onGround() && diggable(mod, level, player.blockPosition(), digDepth)) {
                startDig(player.blockPosition(), now);
            } else {
                fail("no block went between us and the " + foeName, now);
            }
            return null;
        }
        if (!next.equals(current)) {
            current = next;
            currentSince = now;
        }
        if (now - currentSince > CELL_TICKS || !click(mod, player, level, next, BESIDE_SUPPORT)) {
            skipped.add(next);
            current = null;
        }
        return null;
    }

    private Task dig(AltoClef mod, LocalPlayer player, Level level, long now) {
        if (now - stageSince > DIG_TICKS) {
            fail("not " + depth + " down in " + DIG_TICKS / 20 + " s at " + column.toShortString(), now);
            return null;
        }
        if (player.onGround() && player.blockPosition().getY() <= floorY) {
            // (Tuning cover_in_column, a fix of 19 Nov 2026, on) deep enough counts only in the column: zombies' hits knocked the
            // buddy 7 blocks off to a lower cell, the cave roof over it read as the hole's top, and the cover stood there, no
            // swing, while two zombies hit nine times (heel-52-mc3, read of heel's zombie deaths)
            if (inColumnOn() && !inColumn(player)) {
                fail("knocked out of the hole: the feet at " + player.blockPosition().toShortString() + ", the column at "
                        + column.getX() + " " + column.getZ(), now);
                return null;
            }
            if (!roofs) {
                Debug.logInternal("combat: " + say + "dug down at " + column.getX() + " " + column.getY() + " " + column.getZ()
                        + " (" + depth + " deep, the top left open)");
                enter(Stage.BUILT, now);
                return null;
            }
            enter(Stage.ROOF, now);
            return null;
        }
        // (dig_down_unpaused) a path that goes round is no dig: none of those ever got the buddy into the ground, and it walked off
        // in the open for the six seconds
        var path = mod.getClientBaritone().getPathingBehavior().getPath();
        if (path.isPresent() && Tuning.get("dig_down_unpaused", 0) > 0 && path.get().getGoal() instanceof GoalColumnDown
                && CornerWall.goesRound(path.get().positions().size(), depth)) {
            fail("the way down goes round, " + path.get().positions().size() + " cells, at " + column.toShortString(), now);
            return null;
        }
        // straight down the column, never a side cell to dig from (ShelterTask's way)
        return new GetDownColumnTask(column.getX(), column.getZ(), floorY, false);
    }

    private Task roof(AltoClef mod, LocalPlayer player, Level level, long now) {
        // (cover_in_column) a knock out of the hole while the top goes on: the cover is not here
        if (inColumnOn() && !inColumn(player)) {
            fail("knocked out of the hole: the feet at " + player.blockPosition().toShortString() + ", the column at "
                    + column.getX() + " " + column.getZ(), now);
            return null;
        }
        // the cell over the top of the head, not feet + 2: standing on a slab the body reaches into that one
        BlockPos top = BlockPos.containing(player.getX(), player.getBoundingBox().maxY, player.getZ()).above();
        if (!level.getBlockState(top).canBeReplaced()) {
            built(level, top, now);
            return null;
        }
        // nothing for the top to go against (flat open ground): one more down, between the hole's walls, when the ground allows
        boolean against = false;
        for (Direction d : TOP_SUPPORT) {
            BlockPos n = top.relative(d);
            against |= level.getFluidState(n).isEmpty() && takesBlock(level, n, d.getOpposite());
        }
        if (!against) {
            BlockPos feet = player.blockPosition();
            if (depth < CornerWall.MAX_DEPTH && digCell(level, feet.below(), havePick(mod), sand) && floorHolds(level, feet.below(2))
                    && (!sand || sandStands(level, feet, 1))) {
                depth++;
                floorY--;
                enter(Stage.DIG, now);
                return null;
            }
            built(level, null, now);
            return null;
        }
        // the dug block on its way into the bag, or a mob dropped into the cell: a moment, then up without a top (two down is
        // out of a zombie's reach all the same)
        boolean mobIn = !level.getEntitiesOfClass(LivingEntity.class, new AABB(top), e -> e != player).isEmpty();
        if (wallItems(mod).length == 0 || mobIn) {
            if (now - stageSince > PICKUP_TICKS) built(level, null, now);
            return null;
        }
        if (now - stageSince > ROOF_TICKS || !click(mod, player, level, top, TOP_SUPPORT)) built(level, null, now);
        return null;
    }

    private void built(Level level, BlockPos top, long now) {
        topShut = top != null;
        int deep = column == null ? 0 : column.getY() - mod().getPlayer().blockPosition().getY();
        String what = top == null ? "no top: nothing to shut it with or against"
                : "the top shut with " + BuiltInRegistries.BLOCK.getKey(level.getBlockState(top).getBlock()).getPath();
        Debug.logInternal("combat: " + say + (digOnly ? "dug in at " : "dug down at ") + column.getX() + " " + column.getY() + " " + column.getZ()
                + " (" + deep + " deep, " + what + ")");
        enter(Stage.BUILT, now);
    }

    // ---- the click (MobDefenseChain.placeCell's): sneak, the block in hand, the look on a face beside the cell, our own ray
    // along that look, then the use. false: nothing to place or no face in sight to click

    private boolean click(AltoClef mod, LocalPlayer player, Level level, BlockPos cell, Direction[] order) {
        return click(mod, player, level, cell, order, keys);
    }

    // (SkelCoverTask's clicks too, and RimGuardTask's) keys: who holds the sneak, let go of by the caller
    public static boolean click(AltoClef mod, LocalPlayer player, Level level, BlockPos cell, Direction[] order, Object keys) {
        boolean blast = blastCell(mod, cell);
        Item[] blocks = blast ? wallItems(mod, cell) : wallItems(mod);
        if (blocks.length == 0) return false;
        Direction[] face = new Direction[1];
        BlockPos support = support(level, player, cell, order, face);
        if (support == null) return false;
        // sneak first: a crafting table or a furnace in the wall would eat the click as a use
        mod.getInputControls().hold(Input.SNEAK, keys);
        // (wall_blast_proof) over lava or a deep drop in the nether with a blast-proof block first, a held block a ball breaks is
        // swapped for it: any block of the list in hand counted, and the netherrack the bridge left in hand went on the drop
        // side. elsewhere any block of the list in hand will do, as before
        Item[] want = blast ? CornerWall.proofFirst(blocks, baritone.behavior.InventoryBehavior.wallProof(
                item -> mod.getItemStorage().getItemCount(item))) : blocks;
        if (!StorageHelper.isEquipped(mod, want)) {
            mod.getSlotHandler().forceEquipItem(want, true);
            return true;
        }
        Vec3 at = facePoint(level, support, face[0]);
        mod.getClientBaritone().getPathingBehavior().requestPause();
        LookHelper.lookAt(mod, at);
        // our own ray along the look we just set, the crosshair is a frame behind it
        HitResult hit = RayTraceUtils.rayTraceTowards(player, LookHelper.getLookRotation(player), REACH);
        if (!(hit instanceof BlockHitResult bhit)) return true;
        // (Tuning wall_through_grass, a fault fix of 23 Dec 2026, on) the look for a face sees through grass, the click does not: it
        // stops on the grass in the cell, and the wall waited a second for the ground behind it and gave the side up. a block
        // clicked on grass goes into the grass's own cell, which is the one wanted (or the one over it, a wall's next)
        if (!throughGrass(player, level, cell, bhit.getBlockPos()) && (!bhit.getBlockPos().equals(support) || bhit.getDirection() != face[0])) return true;
        InteractionResult result = Minecraft.getInstance().gameMode.useItemOn(player, InteractionHand.MAIN_HAND, bhit);
        if (result.consumesAction()) player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        return true;
    }

    // (wall_through_grass) the click landed on a plant in the cell, and the block goes in there
    public static boolean throughGrass(LocalPlayer player, Level level, BlockPos cell, BlockPos clicked) {
        return adris.altoclef.util.helpers.Tuning.get("wall_through_grass", 0) > 0
                && plantOf(cell, clicked) && soft(level, clicked) && open(level, clicked, player);
    }

    // (wall_through_grass) the click's block is in the cell to fill or right over it (tall grass is two high)
    static boolean plantOf(BlockPos cell, BlockPos clicked) {
        return clicked.equals(cell) || clicked.equals(cell.above());
    }

    // (wall_through_grass) a plant a block goes into: replaceable, nothing to bump into, and not empty
    private static boolean soft(Level level, BlockPos c) {
        BlockState s = level.getBlockState(c);
        return !s.isAir() && s.canBeReplaced() && s.getFluidState().isEmpty() && s.getCollisionShape(level, c).isEmpty();
    }

    // the middle of a support's face. the top of a dirt path, farmland, soul sand or mud lies a sixteenth or two under the block's
    // edge (lowTop), and a look at the edge itself passes over it
    static Vec3 facePoint(net.minecraft.world.level.BlockGetter level, BlockPos support, Direction face) {
        Vec3 at = Vec3.atCenterOf(support).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        double top = face == Direction.UP ? lowTop(level, support) : 0;
        return top > 0 ? new Vec3(at.x, support.getY() + top, at.z) : at;
    }

    // (Tuning wall_on_path, a fault fix of 24 Dec 2026, on) how high a floor block's top lies when it covers the whole cell but stays
    // a little under its edge, 0 for any other. a pillbox beside a village path stayed open on the path's two sides, 'no face in
    // sight', and a witch's potions came in there (realfort-mobs22 run 11)
    static double lowTop(net.minecraft.world.level.BlockGetter level, BlockPos n) {
        if (adris.altoclef.util.helpers.Tuning.get("wall_on_path", 1) <= 0) return 0;
        var shape = level.getBlockState(n).getCollisionShape(level, n);
        if (shape.isEmpty()) return 0;
        AABB b = shape.bounds();
        boolean whole = b.minX <= 0 && b.minZ <= 0 && b.maxX >= 1 && b.maxZ >= 1 && b.minY <= 0;
        // (one box only: a stair or a cauldron has the same bounds and a hole in the top)
        return whole && shape.toAabbs().size() == 1 && b.maxY >= 0.8 && b.maxY < 1 ? b.maxY : 0;
    }

    public static BlockPos support(Level level, LocalPlayer player, BlockPos cell, Direction[] order) {
        return support(level, player, cell, order, new Direction[1]);
    }

    // a face a block goes against. leaves are no sturdy face (nothing hangs on them), but a full block to click: a pillbox on a tree
    // had 'no face in sight' on all four sides and never began (wall_on_leaves, hekseten8-proef run 16)
    public static boolean takesBlock(net.minecraft.world.level.BlockGetter level, BlockPos n, Direction face) {
        BlockState s = level.getBlockState(n);
        return s.isFaceSturdy(level, n, face) || face == Direction.UP && lowTop(level, n) > 0
                || adris.altoclef.util.helpers.Tuning.get("wall_on_leaves", 1) > 0 && s.isCollisionShapeFullBlock(level, n);
    }

    // the first neighbour of the cell, in this order, with a sturdy dry face toward it in reach and in sight of the eye
    private static BlockPos support(Level level, LocalPlayer player, BlockPos cell, Direction[] order, Direction[] faceOut) {
        Vec3 eye = player.getEyePosition();
        for (Direction d : order) {
            BlockPos n = cell.relative(d);
            Direction face = d.getOpposite();
            if (!level.getFluidState(n).isEmpty() || !takesBlock(level, n, face)) continue;
            Vec3 at = facePoint(level, n, face);
            if (eye.distanceTo(at) > REACH) continue;
            BlockHitResult hit = level.clip(new ClipContext(eye, at.add(Vec3.atLowerCornerOf(d.getUnitVec3i()).scale(0.02)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(n) || hit.getDirection() != face) continue;
            faceOut[0] = face;
            return n;
        }
        return null;
    }

    // ---- the world's questions

    // a cell a block can still go in: replaceable, dry, and no body in it (ours included)
    static boolean open(Level level, BlockPos cell, LocalPlayer player) {
        return level.getBlockState(cell).canBeReplaced() && level.getFluidState(cell).isEmpty()
                && level.isUnobstructed(Blocks.STONE.defaultBlockState(), cell, CollisionContext.of(player));
    }

    static boolean solid(Level level, BlockPos c) {
        BlockState s = level.getBlockState(c);
        return s.isCollisionShapeFullBlock(level, c) && s.getFluidState().isEmpty();
    }

    // the buddy's two cells walled on every side and roofed
    static boolean shut(Level level, BlockPos feet) {
        if (!solid(level, feet.above(2))) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (!solid(level, feet.relative(d)) || !solid(level, feet.above().relative(d))) return false;
        }
        return true;
    }

    // two cells under the feet that come out with the tools at hand and stay put (no sand or gravel), no lava or water in or by
    // them or by the floor, and a floor under them that holds (air there is a cave or a drop)
    public static boolean diggable(AltoClef mod, Level level, BlockPos feet) {
        return diggable(mod, level, feet, CornerWall.DEPTH);
    }

    // the same for a dig of this depth: that many cells under the feet, the floor under the last
    public static boolean diggable(AltoClef mod, Level level, BlockPos feet, int depth) {
        return diggable(mod, level, feet, depth, false);
    }

    // sand: (mount_hole) sand counts as ground, with a block for the lid in the bag and the shaft's sand standing on something
    public static boolean diggable(AltoClef mod, Level level, BlockPos feet, int depth, boolean sand) {
        boolean pick = havePick(mod);
        for (int i = 1; i <= depth; i++) {
            if (!digCell(level, feet.below(i), pick, sand)) return false;
        }
        if (!floorHolds(level, feet.below(depth + 1))) return false;
        return !sand || sandStands(level, feet, depth) && wallItems(mod).length > 0;
    }

    // (mount_hole) the dig touches its floor and the four sides of the shaft: none of them is a falling block over an open cell, which
    // would drop at the touch and leave the shaft open or without a floor
    static boolean sandStands(net.minecraft.world.level.BlockGetter level, BlockPos feet, int depth) {
        if (loose(level, feet.below(depth + 1))) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int i = 1; i <= depth; i++) if (loose(level, feet.below(i).relative(d))) return false;
        }
        return true;
    }

    private static boolean loose(net.minecraft.world.level.BlockGetter level, BlockPos c) {
        return level.getBlockState(c).getBlock() instanceof Fallable
                && net.minecraft.world.level.block.FallingBlock.isFree(level.getBlockState(c.below()));
    }

    private static boolean floorHolds(Level level, BlockPos floor) {
        for (BlockPos c : new BlockPos[]{floor.above(2), floor.above(), floor}) {
            if (!level.getFluidState(c).isEmpty()) return false;
            for (Direction d : Direction.values()) {
                if (!level.getFluidState(c.relative(d)).isEmpty()) return false;
            }
        }
        return level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP);
    }

    // (cave_notch_cover) the notch in the nearest cave wall within CaveNotch.REACH of the feet, null with none (CaveNotch.pick)
    public static adris.altoclef.util.helpers.CaveNotch.Notch notch(AltoClef mod, Level level, BlockPos feet) {
        boolean pick = havePick(mod);
        java.util.Map<Long, adris.altoclef.util.helpers.CaveNotch.Kind> seen = new java.util.HashMap<>();
        return adris.altoclef.util.helpers.CaveNotch.pick((x, y, z) -> seen.computeIfAbsent(BlockPos.asLong(x, y, z),
                k -> notchKind(level, new BlockPos(x, y, z), pick)), feet.getX(), feet.getY(), feet.getZ());
    }

    // (cave_notch_cover) what a cell is to the notch: a cell that digs is digCell's (no ore, no sand or gravel, hardness 3 or
    // less, stone only with a pick in the bag)
    static adris.altoclef.util.helpers.CaveNotch.Kind notchKind(Level level, BlockPos c, boolean pick) {
        BlockState s = level.getBlockState(c);
        if (!s.getFluidState().isEmpty()) return adris.altoclef.util.helpers.CaveNotch.Kind.FLUID;
        if (s.getCollisionShape(level, c).isEmpty()) {
            boolean harm = s.getBlock() instanceof net.minecraft.world.level.block.BaseFireBlock || s.is(Blocks.COBWEB) || s.is(Blocks.POWDER_SNOW)
                    || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE);
            return harm ? adris.altoclef.util.helpers.CaveNotch.Kind.OTHER : adris.altoclef.util.helpers.CaveNotch.Kind.OPEN;
        }
        if (!s.isCollisionShapeFullBlock(level, c) || level.getBlockEntity(c) != null || s.is(Blocks.MAGMA_BLOCK)) {
            return adris.altoclef.util.helpers.CaveNotch.Kind.OTHER;
        }
        if (s.getBlock() instanceof Fallable) return adris.altoclef.util.helpers.CaveNotch.Kind.LOOSE;
        return digCell(level, c, pick) ? adris.altoclef.util.helpers.CaveNotch.Kind.DIG : adris.altoclef.util.helpers.CaveNotch.Kind.WALL;
    }

    private static boolean digCell(Level level, BlockPos c, boolean pick) {
        return digCell(level, c, pick, false);
    }

    private static boolean digCell(Level level, BlockPos c, boolean pick, boolean sand) {
        BlockState s = level.getBlockState(c);
        if (s.getBlock() instanceof Fallable && !(sand && s.is(BlockTags.SAND)) || level.getBlockEntity(c) != null || !s.isCollisionShapeFullBlock(level, c)) return false;
        return adris.altoclef.tasks.speedrun.gamer.NightShelter.diggable(s.is(BlockTags.MINEABLE_WITH_SHOVEL), s.is(BlockTags.BASE_STONE_OVERWORLD),
                s.getDestroySpeed(level, c), pick);
    }

    private static boolean havePick(AltoClef mod) {
        return mod.getItemStorage().hasItem(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.GOLDEN_PICKAXE, Items.COPPER_PICKAXE,
                Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE);
    }

    // the closest living hostile within four blocks, for a foe id that left the world
    private static Entity nearestMob(AltoClef mod, LocalPlayer player) {
        Entity best = null;
        double bestDist = 4;
        try {
            for (Entity entity : mod.getEntityTracker().getHostiles()) {
                if (!(entity instanceof Mob mob) || !mob.isAlive()) continue;
                double d = mob.distanceTo(player);
                if (d < bestDist) {
                    bestDist = d;
                    best = mob;
                }
            }
        } catch (ConcurrentModificationException ignored) {
            // the tracker rebuilds its lists on another thread sometimes: no foe this tick, the wall goes the way the ground allows
        }
        return best;
    }

    // the blocks a wall is made of, in the order they go: the throwaway list's that stay put while the bag holds any, then any
    // other full block the route can spare (CornerWall.spare: logs, planks, stone kinds)
    public static Item[] wallItems(AltoClef mod) {
        Set<Item> out = new LinkedHashSet<>();
        for (Item item : AltoSettings.getThrowawayItems(mod, true)) {
            if (item instanceof BlockItem block && !(block.getBlock() instanceof Fallable) && mod.getItemStorage().hasItem(item)) out.add(item);
        }
        if (!out.isEmpty()) return out.toArray(new Item[0]);
        LocalPlayer player = mod.getPlayer();
        if (player == null) return new Item[0];
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem item && spare(item.getBlock())) out.add(stack.getItem());
        }
        return out.toArray(new Item[0]);
    }

    // (Tuning wall_blast_proof, a fix of 13 Dec 2026, on) the blocks for the cell, in the nether with lava or a deep drop under it
    // the stones and every other block a ghast's ball cannot break first, as the bridge has them (InventoryBehavior.wallOrder,
    // nether_bridge_stone): the rim guard put netherrack on the drop side of a bridge tip over the lava sea with 10 blackstone
    // in the bag, a ball blew it from under the feet, and the knock off the edge was a fall of 28 blocks. elsewhere, or off:
    // wallItems as it is
    public static Item[] wallItems(AltoClef mod, BlockPos cell) {
        Item[] items = wallItems(mod);
        if (items.length < 2 || !blastCell(mod, cell)) return items;
        return baritone.behavior.InventoryBehavior.wallOrder(java.util.List.of(items), true, true,
                item -> mod.getItemStorage().getItemCount(item)).toArray(new Item[0]);
    }

    // (wall_blast_proof) the cell takes the bridge's order: the switch on, in the nether, lava or a deep drop under the cell (read
    // as the floor of feet one above it, as the bridge reads it: the open cells from under the cell down)
    static boolean blastCell(AltoClef mod, BlockPos cell) {
        if (cell == null || adris.altoclef.util.helpers.Tuning.get("wall_blast_proof", 0) <= 0) return false;
        Level level = mod.getWorld();
        if (level == null || !baritone.utils.ExperimentalMovement.inNether(level)) return false;
        baritone.pathing.movement.CliffAvoidance.Cells cells = baritone.pathing.movement.CliffAvoidance.of(
                new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
        return baritone.pathing.movement.CliffAvoidance.deepUnder(cells, cell.getX(), cell.getY() + 1, cell.getZ(),
                baritone.behavior.InventoryBehavior.blastDeepDrop());
    }

    private static boolean spare(Block block) {
        return CornerWall.spare(BuiltInRegistries.BLOCK.getKey(block).getPath(), block instanceof Fallable, block instanceof EntityBlock,
                block instanceof LeavesBlock, block.defaultBlockState().isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
    }
}
