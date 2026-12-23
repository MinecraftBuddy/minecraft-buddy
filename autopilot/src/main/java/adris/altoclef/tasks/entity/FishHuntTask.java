package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.movement.GetToXZTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.CreeperBowHunt;
import adris.altoclef.util.helpers.CreeperTurn;
import adris.altoclef.util.helpers.FishSwim;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.api.utils.Dimension;
import baritone.api.utils.Rotation;
import baritone.api.utils.input.Input;
import baritone.behavior.look.CombatAimMath;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.fish.Cod;
import net.minecraft.world.entity.animal.fish.Salmon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

// (Tuning fish_swim, off; FishSwim has the numbers and why) the hunt for salmon and cod as a player does it: under water with the
// sprint key, the head on the fish, one hit, through the drop, up for air, and along to other water when this one is empty. by
// day in open water only; KillAndLootTask has its walk for the rest. with a trident about it leaves the water for other water
public class FishHuntTask extends Task {

    private static final Set<ResourceKey<Biome>> SALMON = Set.of(Biomes.RIVER, Biomes.FROZEN_RIVER, Biomes.COLD_OCEAN,
            Biomes.DEEP_COLD_OCEAN, Biomes.FROZEN_OCEAN, Biomes.DEEP_FROZEN_OCEAN);
    private static final Set<ResourceKey<Biome>> COD = Set.of(Biomes.OCEAN, Biomes.DEEP_OCEAN, Biomes.COLD_OCEAN,
            Biomes.DEEP_COLD_OCEAN, Biomes.LUKEWARM_OCEAN, Biomes.DEEP_LUKEWARM_OCEAN);

    private final Class<?> _kind;
    private final ItemTarget[] _wanted;
    private final FishSwim.Tally _tally = new FishSwim.Tally();
    private final List<int[]> _hunted = new ArrayList<>();
    private FishSwim.Chase _chase;
    // the fish swung at last, and when: gone within a second of it is a catch
    private Entity _swungAt;
    private long _swungTick;
    private boolean _rising;
    private boolean _begun;
    private Entity _target;
    // the water gone to and by when, its walk, and the fish it is about when one was in sight there (-1 for none)
    private int[] _hop;
    private long _hopUntil;
    private int _hopFish = -1;
    private Task _hopWalk;
    // the walk off the shore, made anew each 3 s as the fish moves
    private Task _shoreWalk;
    private long _shoreAt;
    private boolean _keysHeld;
    // last seated in a boat: from the boat's top it goes straight at the fish, with no walk made for it
    private long _seatedAt = Long.MIN_VALUE / 2;
    // the land gone to from the drowned, picked anew each LEAVE_TICKS, and the places they were at: x, z, the tick
    private BlockPos _away;
    private Task _awayWalk;
    private long _awayAt;
    private final List<long[]> _shunned = new ArrayList<>();
    private long _tookAt = Long.MIN_VALUE / 2;
    private long _soughtAt = Long.MIN_VALUE / 2;

    public FishHuntTask(Class<?> kind, ItemTarget[] wanted) {
        _kind = kind;
        _wanted = wanted;
    }

    public static boolean hunts(Class<?> kind) {
        return kind == Salmon.class || kind == Cod.class;
    }

    // asked each tick by the hunt above: this swim has something to do now. the target and the hop are picked here
    public boolean takes(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        ClientLevel world = mod.getWorld();
        if (player == null || world == null || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD
                || player.isPassenger() && !(player.getVehicle() instanceof AbstractBoat)) return false;
        long now = world.getGameTime();
        double range = FishSwim.drownedRange(player.isInWater() && _hop == null);
        List<Drowned> drowned = world.getEntitiesOfClass(Drowned.class, player.getBoundingBox().inflate(range), Entity::isAlive);
        int tridents = (int) drowned.stream().filter(d -> d.getMainHandItem().is(Items.TRIDENT)).count();
        _rising = player.isInWater() && FishSwim.rising(_rising, player.getAirSupply());
        if (FishSwim.unsafe(drowned.size(), tridents)) {
            if (_away == null) {
                log(drowned.size() + " drowned within " + (int) range + ", " + tridents + " with a trident: out of this water");
            }
            leave(player, world, drowned, now);
            return took(_away != null || player.isUnderWater(), now);
        }
        if (_away != null) {
            _away = null;
            _awayWalk = null;
            _tally.left();
        }
        boolean stop = CreeperBowHunt.dark(world.getOverworldClockTime());
        if (stop && !(_rising || player.isUnderWater())) return took(false, now);
        pick(mod, player, world, now, stop);
        if (_target != null) {
            _tally.saw(now);
            _hop = null;
            _begun = true;
            return took(true, now);
        }
        if (_rising || player.isUnderWater()) return took(true, now);
        // till the first water is reached: a fish in sight, else the nearest water of the kind's in view. with neither the wander of
        // the hunt above looks on
        if (!_begun) {
            if (_hop == null && !far(player, world, now) && now - _soughtAt >= FishSwim.SEEK_TICKS) {
                _soughtAt = now;
                seek(player, world, now);
            }
            return took(_hop != null, now);
        }
        if (_hop == null && !far(player, world, now) && _tally.moveOn(now)) hop(player, world, now);
        return took(_hop != null || !_tally.moveOn(now), now);
    }

    private boolean took(boolean yes, long now) {
        if (yes) _tookAt = now;
        return yes;
    }

    // the drops are this swim's and not the walk's pickup while it is at work: the pickup's path begins at no head under water
    public boolean holds(AltoClef mod) {
        return mod.getWorld() != null && mod.getPlayer() != null && mod.getWorld().getGameTime() - _tookAt <= 5
                && (mod.getPlayer().isUnderWater() || _target != null || _away != null);
    }

    // the land (or water further off, with no land near) to go to from these drowned, and their places shunned for a while
    private void leave(LocalPlayer player, ClientLevel world, List<Drowned> drowned, long now) {
        _target = null;
        _chase = null;
        _hop = null;
        _shunned.removeIf(s -> now - s[2] > FishSwim.SHUN_TICKS);
        for (Drowned d : drowned) {
            if (_shunned.stream().noneMatch(s -> Math.hypot(s[0] - d.getX(), s[1] - d.getZ()) < 8)) {
                _shunned.add(new long[]{d.getBlockX(), d.getBlockZ(), now});
            }
        }
        if (_away != null && now - _awayAt < FishSwim.LEAVE_TICKS) return;
        _awayAt = now;
        List<double[]> at = drowned.stream().map(d -> new double[]{d.getX(), d.getZ()}).toList();
        BlockPos best = null;
        double bestCost = Double.MAX_VALUE;
        for (int far = 0; far <= FishSwim.LEAVE_FAR; far += 4) {
            for (int i = 0; i < (far == 0 ? 1 : 24); i++) {
                double a = Math.PI * 2 * i / 24;
                int x = player.getBlockX() + (int) Math.round(Math.cos(a) * far), z = player.getBlockZ() + (int) Math.round(Math.sin(a) * far);
                double cost = FishSwim.leaveCost(player.getX(), player.getZ(), x, z, at);
                if (cost >= bestCost || !world.hasChunk(x >> 4, z >> 4)) continue;
                if (!land(world, x, z)) cost += FishSwim.LEAVE_WET;
                if (cost < bestCost) {
                    bestCost = cost;
                    best = new BlockPos(x, 0, z);
                }
            }
        }
        if (best == null || _away != null && _away.distSqr(best) < 36) return;
        _away = best;
        _awayWalk = new GetToXZTask(best.getX(), best.getZ());
    }

    private static boolean land(ClientLevel world, int x, int z) {
        BlockPos top = new BlockPos(x, world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
        return world.getFluidState(top).isEmpty() && world.getBlockState(top).isSolid();
    }

    private boolean shunned(double x, double z, long now) {
        return _shunned.stream().anyMatch(s -> now - s[2] <= FishSwim.SHUN_TICKS && Math.hypot(s[0] - x, s[1] - z) < FishSwim.SHUN);
    }

    // (fish_shun_walk) a fish in water left for its drowned: the walk after the fish leaves it alone as well
    public boolean shuns(Entity fish) {
        return adris.altoclef.util.helpers.Tuning.get("fish_shun_walk", 0) > 0 && fish.level() != null
                && shunned(fish.getX(), fish.getZ(), fish.level().getGameTime());
    }

    private void pick(AltoClef mod, LocalPlayer player, ClientLevel world, long now, boolean stop) {
        if (_swungAt != null && (_swungAt.isRemoved() || !_swungAt.isAlive())) {
            if (now - _swungTick <= 20) {
                log(String.format(Locale.ROOT, "a %s caught after %.1f s", name(), _chase == null ? 0 : _chase.ticks(now) / 20.0));
                _tally.caught();
            }
            _swungAt = null;
            _chase = null;
        }
        _target = null;
        if (stop) return;
        double best = Double.MAX_VALUE;
        for (ItemEntity drop : world.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(FishSwim.DROP_RANGE),
                d -> d.isAlive() && d.isInWater() && Arrays.stream(_wanted).anyMatch(w -> w.matches(d.getItem().getItem())))) {
            double d = player.distanceTo(drop);
            if (d < best && !_tally.skips(drop.getId(), now) && open(world, drop.blockPosition()) && clear(world, player, drop)) {
                best = d;
                _target = drop;
            }
        }
        if (_target == null) {
            // (the one chased stays the one, a nearer one swimming by is no reason to turn)
            for (Entity fish : world.getEntities(player, player.getBoundingBox().inflate(FishSwim.RANGE), e -> e.getClass() == _kind && e.isAlive())) {
                double d = _chase != null && _chase.id == fish.getId() ? 0 : player.distanceTo(fish);
                if (d < best && d <= FishSwim.RANGE && fish.isInWater() && !shunned(fish.getX(), fish.getZ(), now) && !_tally.skips(fish.getId(), now) && open(world, fish.blockPosition())
                        && clear(world, player, fish)) {
                    best = d;
                    _target = fish;
                }
            }
        }
        if (_target == null) return;
        if (_chase == null || _chase.id != _target.getId()) _chase = new FishSwim.Chase(_target.getId(), player.distanceTo(_target), now);
        // (a breath is no miss: the clock of the chase waits for it)
        if (_rising) {
            _chase = null;
        } else if (_chase.lost(player.distanceTo(_target), now)) {
            _tally.missed(_target.getId(), now);
            log(String.format(Locale.ROOT, "let go of a %s %.1f blocks off after %.1f s", _target instanceof ItemEntity ? "drop" : name(),
                    player.distanceTo(_target), _chase.ticks(now) / 20.0));
            _chase = null;
            _target = null;
        }
    }

    // water up to the open air over this cell, no deeper than DEPTH
    private static boolean open(ClientLevel world, BlockPos at) {
        for (int i = 0; i <= FishSwim.DEPTH; i++) {
            BlockPos cell = at.above(i);
            if (!world.getFluidState(cell).is(FluidTags.WATER)) return world.getBlockState(cell).isAir() && world.canSeeSky(cell);
        }
        return false;
    }

    private static boolean clear(ClientLevel world, LocalPlayer player, Entity to) {
        return world.clip(new ClipContext(player.getEyePosition(), to.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    // a fish past RANGE with open water over it: over to it first
    private boolean far(LocalPlayer player, ClientLevel world, long now) {
        Entity best = null;
        for (Entity fish : world.getEntities(player, player.getBoundingBox().inflate(FishSwim.APPROACH), e -> e.getClass() == _kind && e.isAlive())) {
            if (fish.isInWater() && !_tally.skips(fish.getId(), now) && player.distanceTo(fish) > FishSwim.RANGE
                    && !shunned(fish.getX(), fish.getZ(), now) && open(world, fish.blockPosition())
                    && (best == null || player.distanceTo(fish) < player.distanceTo(best))) best = fish;
        }
        if (best == null) return false;
        go(best.getBlockX(), best.getBlockZ(), best.getId(), now);
        return true;
    }

    // the nearest water of the kind's in the loaded chunks, a column each. cod live in the sea alone, and an order of them wandered
    // the land round the base for five minutes (realfort-vis-proef run 2)
    private void seek(LocalPlayer player, ClientLevel world, long now) {
        int cx = player.getBlockX() >> 4, cz = player.getBlockZ() >> 4;
        int[] best = null;
        double bestAway = Double.MAX_VALUE;
        for (int dx = -FishSwim.SEEK_CHUNKS; dx <= FishSwim.SEEK_CHUNKS; dx++) {
            for (int dz = -FishSwim.SEEK_CHUNKS; dz <= FishSwim.SEEK_CHUNKS; dz++) {
                int x = (cx + dx) * 16 + 8, z = (cz + dz) * 16 + 8;
                double away = Math.hypot(x - player.getX(), z - player.getZ());
                if (away < bestAway && !shunned(x, z, now) && water(world, x, z)) {
                    best = new int[]{x, z};
                    bestAway = away;
                }
            }
        }
        if (best == null) return;
        log(String.format(Locale.ROOT, "to the nearest %s water at %d %d, %.0f blocks off", name(), best[0], best[1], bestAway));
        go(best[0], best[1], -1, now);
    }

    // a column of the kind's water, three deep or more, under open sky
    private boolean water(ClientLevel world, int x, int z) {
        if (!world.hasChunk(x >> 4, z >> 4)) return false;
        BlockPos top = new BlockPos(x, world.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
        return world.getFluidState(top).is(FluidTags.WATER) && world.getFluidState(top.below(2)).is(FluidTags.WATER)
                && world.getBiome(top).unwrapKey().filter((_kind == Salmon.class ? SALMON : COD)::contains).isPresent();
    }

    private void go(int x, int z, int fish, long now) {
        _hop = new int[]{x, z};
        _hopUntil = now + FishSwim.walkTicks(Math.hypot(x - Minecraft.getInstance().player.getX(), z - Minecraft.getInstance().player.getZ()));
        _hopFish = fish;
        _hopWalk = new GetToXZTask(x, z);
    }

    // other water of the kind's 48 to 64 off, away from what was hunted
    private void hop(LocalPlayer player, ClientLevel world, long now) {
        int[] here = {player.getBlockX(), player.getBlockZ()};
        _hunted.add(here);
        if (_hunted.size() > 12) _hunted.remove(0);
        List<int[]> waters = new ArrayList<>();
        for (int far = FishSwim.HOP_NEAR; far <= FishSwim.HOP_FAR; far += 8) {
            for (int i = 0; i < 24; i++) {
                double a = Math.PI * 2 * i / 24;
                int x = here[0] + (int) Math.round(Math.cos(a) * far), z = here[1] + (int) Math.round(Math.sin(a) * far);
                if (!shunned(x, z, now) && water(world, x, z)) waters.add(new int[]{x, z});
            }
        }
        int[] next = FishSwim.next(waters, _hunted);
        _tally.arrived(now);
        if (next == null) {
            log("no other " + name() + " water within " + FishSwim.HOP_FAR + ", the search on foot");
            _begun = false;
            return;
        }
        log("on to other water at " + next[0] + " " + next[1]);
        go(next[0], next[1], -1, now);
    }

    @Override
    protected void onStart(AltoClef mod) {
    }

    @Override
    protected Task onTick(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        long now = mod.getWorld().getGameTime();
        if (_rising || _target == null && player.isUnderWater()) {
            setDebugState("Up for air");
            stopWalk(mod);
            keys(mod, false, false);
            key(mod, Input.JUMP, true);
            return null;
        }
        if (_away != null) {
            release(mod);
            setDebugState("Away from the drowned");
            return _awayWalk;
        }
        // the walk over took a boat: out of it at the water gone to, or with a fish near. seated, the swim did nothing and the walk
        // after the fish went round it for minutes with no path (realfort-vis2-proef run 6)
        if (player.isPassenger() && (_target != null || _hop == null || there(player))) {
            setDebugState("Out of the boat");
            stopWalk(mod);
            keys(mod, false, false);
            key(mod, Input.SNEAK, true);
            _seatedAt = now;
            return null;
        }
        if (_target == null) {
            release(mod);
            if (_hop == null) {
                setDebugState("Looking for a fish in this water");
                stopWalk(mod);
                // (afloat while it looks)
                if (player.isInWater()) key(mod, Input.JUMP, true);
                return null;
            }
            boolean there = there(player);
            if (there || now > _hopUntil) {
                _begun |= there;
                // (a fish not swum at from there, or not reached, is let alone for a while)
                if (_hopFish >= 0) _tally.missed(_hopFish, now);
                else _tally.arrived(now);
                _hop = null;
                return null;
            }
            setDebugState(_hopFish >= 0 ? "Over to a " + name() : "On to other water");
            return _hopWalk;
        }
        boolean drop = _target instanceof ItemEntity;
        if (!player.isInWater() && now - _seatedAt > 60) {
            // the shore: the walk goes into the water by itself, over the fish
            release(mod);
            setDebugState("Into the water for a " + name());
            BlockPos at = _target.blockPosition();
            if (_shoreWalk == null || now - _shoreAt > 60) {
                _shoreWalk = new GetToXZTask(at.getX(), at.getZ());
                _shoreAt = now;
            }
            return _shoreWalk;
        }
        stopWalk(mod);
        if (!drop && player.distanceTo(_target) <= 8) AbstractKillEntityTask.equipWeapon(mod);
        swim(mod, player, _target.getBoundingBox().getCenter());
        setDebugState(drop ? "Swimming through a drop" : "Swimming at a " + name());
        // (the sword at CHARGE: a full one also ends the sprint, and with it the swim)
        if (!drop && player.getAttackStrengthScale(0.5f) >= FishSwim.CHARGE && mod.getControllerExtras().attack(_target)) {
            _swungAt = _target;
            _swungTick = now;
        }
        return null;
    }

    private boolean there(LocalPlayer player) {
        return _hop != null && Math.hypot(player.getX() - _hop[0], player.getZ() - _hop[1]) <= 6;
    }

    // the head toward the point like a hand on a mouse, the sprint key once the eyes are under (no sprint begins in water with
    // them out): the swim then goes where the head points, down and up too
    private void swim(AltoClef mod, LocalPlayer player, Vec3 to) {
        Vec3 eye = player.getEyePosition();
        double dx = to.x - eye.x, dy = to.y - eye.y, dz = to.z - eye.z, flat = Math.hypot(dx, dz);
        float heading = flat < 0.2 ? player.getYRot() : (float) Math.toDegrees(Math.atan2(-dx, dz));
        float down = (float) Math.max(-85, Math.min(85, -Math.toDegrees(Math.atan2(dy, flat))));
        float quantum = CombatAimMath.mouseQuantum(Minecraft.getInstance().options.sensitivity().get());
        float cap = CreeperTurn.cap(mod.getWorld().getGameTime() - mod.getControllerExtras().lastSwingTick());
        float yaw = CreeperTurn.step(player.getYRot(), heading, cap, quantum);
        float pitch = CreeperTurn.step(player.getXRot(), down, cap, quantum);
        LookHelper.lookAt(mod, new Rotation(yaw, pitch));
        boolean facing = Math.abs(CombatAimMath.wrap(heading - yaw)) < 60;
        boolean under = player.isUnderWater();
        // at the surface with the target lower: sink till the eyes are under
        boolean sink = !under && dy < -0.5;
        key(mod, Input.SNEAK, sink);
        key(mod, Input.JUMP, !under && dy > 0.3);
        keys(mod, facing, facing && !sink);
    }

    private void keys(AltoClef mod, boolean forward, boolean sprint) {
        key(mod, Input.MOVE_FORWARD, forward);
        key(mod, Input.SPRINT, sprint);
        if (!forward) key(mod, Input.SNEAK, false);
    }

    private void key(AltoClef mod, Input input, boolean down) {
        if (down) {
            _keysHeld = true;
            mod.getInputControls().hold(input);
        } else {
            mod.getInputControls().release(input);
        }
    }

    // (once: the walk's own keys are Baritone's)
    private void release(AltoClef mod) {
        if (!_keysHeld) return;
        _keysHeld = false;
        for (Input input : new Input[]{Input.MOVE_FORWARD, Input.SPRINT, Input.SNEAK, Input.JUMP}) mod.getInputControls().release(input);
    }

    private static void stopWalk(AltoClef mod) {
        if (mod.getClientBaritone().getPathingBehavior().isPathing()) mod.getClientBaritone().getCustomGoalProcess().onLostControl();
    }

    private static void log(String line) {
        Debug.logInternal(FishSwim.SWITCH + ": " + line);
    }

    private String name() {
        return _kind.getSimpleName().toLowerCase(Locale.ROOT);
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        release(mod);
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof FishHuntTask t && t._kind == _kind;
    }

    @Override
    protected String toHudString() {
        return "Swimming after " + name();
    }

    @Override
    protected String toDebugString() {
        return "Hunt " + name() + " by swimming";
    }
}
