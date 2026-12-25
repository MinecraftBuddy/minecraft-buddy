package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.movement.GetToXZTask;
import adris.altoclef.tasks.movement.GetWithinRangeOfBlockTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.CreeperBowHunt;
import adris.altoclef.util.helpers.FishSwim;
import adris.altoclef.util.helpers.ShoreDash;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.api.utils.Dimension;
import baritone.api.utils.input.Input;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.fish.Cod;
import net.minecraft.world.entity.animal.fish.Salmon;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;

// (Tuning fish_swim, off; FishSwim has the numbers and why) the hunt for salmon and cod as a player does it: under water with the
// sprint key, the head on the fish, one hit, through the drop, up for air, and along to other water when this one is empty. by
// day in open water only; KillAndLootTask has its walk for the rest. with a trident about it leaves the water for other water
public class FishHuntTask extends Task {

    private static final Set<ResourceKey<Biome>> SALMON = Set.of(Biomes.RIVER, Biomes.FROZEN_RIVER, Biomes.COLD_OCEAN,
            Biomes.DEEP_COLD_OCEAN, Biomes.FROZEN_OCEAN, Biomes.DEEP_FROZEN_OCEAN);
    private static final Set<ResourceKey<Biome>> COD = Set.of(Biomes.OCEAN, Biomes.DEEP_OCEAN, Biomes.COLD_OCEAN,
            Biomes.DEEP_COLD_OCEAN, Biomes.LUKEWARM_OCEAN, Biomes.DEEP_LUKEWARM_OCEAN);
    private static final Set<ResourceKey<Biome>> SQUID = Set.of(Biomes.RIVER, Biomes.FROZEN_RIVER, Biomes.OCEAN, Biomes.DEEP_OCEAN,
            Biomes.COLD_OCEAN, Biomes.DEEP_COLD_OCEAN, Biomes.LUKEWARM_OCEAN, Biomes.DEEP_LUKEWARM_OCEAN, Biomes.WARM_OCEAN,
            Biomes.FROZEN_OCEAN, Biomes.DEEP_FROZEN_OCEAN);

    private final Class<?> _kind;
    private final ItemTarget[] _wanted;
    private final FishSwim.Tally _tally = new FishSwim.Tally();
    private final List<int[]> _hunted = new ArrayList<>();
    private FishSwim.Chase _chase;
    // the fish swung at last, and when: gone within a second of it is a catch
    private Entity _swungAt;
    private long _swungTick;
    // (squid_swim) the squid a blow hurt, -1 for none, and the swing that was counted
    private int _hurt = -1;
    private long _hurtSwing = Long.MIN_VALUE / 2;
    private boolean _rising;
    private boolean _begun;
    private Entity _target;
    // the water gone to and by when, its walk, and the fish it is about when one was in sight there (-1 for none)
    private int[] _hop;
    private long _hopUntil;
    private int _hopFish = -1;
    private Task _hopWalk;
    // (fish_hop_height) the height of that water's top, and whether the walk is the one up to it
    private int _hopTop;
    private boolean _hopUp;
    // the walk off the shore, made anew each 3 s as the fish moves
    private Task _shoreWalk;
    private long _shoreAt;
    private final HandSwim _hands = new HandSwim();
    // last seated in a boat: from the boat's top it goes straight at the fish, with no walk made for it
    private long _seatedAt = Long.MIN_VALUE / 2;
    // the land gone to from the drowned, picked anew each LEAVE_TICKS, and the places they were at: x, z, the tick
    private BlockPos _away;
    private Task _awayWalk;
    private long _awayAt;
    // (fish_leave_land) that is land with a clear way, kept till it is reached; the swim there by hand
    private boolean _awayLand;
    private final ShoreSwim _dash = new ShoreSwim(_hands, FishSwim.DASH, "fish_leave_land");
    private final List<long[]> _shunned = new ArrayList<>();
    private long _tookAt = Long.MIN_VALUE / 2;
    private long _soughtAt = Long.MIN_VALUE / 2;

    public FishHuntTask(Class<?> kind, ItemTarget[] wanted) {
        _kind = kind;
        _wanted = wanted;
    }

    public static boolean hunts(Class<?> kind) {
        return kind == Salmon.class || kind == Cod.class || kind == Squid.class && FishSwim.squid();
    }

    // asked each tick by the hunt above: this swim has something to do now. the target and the hop are picked here
    public boolean takes(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        ClientLevel world = mod.getWorld();
        if (player == null || world == null || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD
                || player.isPassenger() && !(player.getVehicle() instanceof AbstractBoat)) return false;
        long now = world.getGameTime();
        double range = FishSwim.drownedRange(player.isInWater() && (_hop == null || FishSwim.leaveLand()), _away != null);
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
            _awayLand = false;
            _dash.stop(mod);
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
        List<double[]> tridents = FishSwim.leaveLand() ? tridents(drowned) : List.of();
        if (_awayLand && now - _awayAt < FishSwim.LATCH_TICKS && Math.hypot(player.getX() - _away.getX(), player.getZ() - _away.getZ()) > 2
                && FishSwim.wayClear(player.getX(), player.getZ(), _away.getX(), _away.getZ(), tridents)) return;
        if (_away != null && !_awayLand && now - _awayAt < FishSwim.LEAVE_TICKS) return;
        _awayAt = now;
        List<double[]> at = drowned.stream().map(d -> new double[]{d.getX(), d.getZ()}).toList();
        BlockPos shore = tridents.isEmpty() ? null : clearLand(player, world, at, tridents);
        if (shore != null) {
            if (!_awayLand || _away.distSqr(shore) >= 36) {
                Debug.logInternal(String.format(Locale.ROOT, "fish_leave_land: to land at %d %d, %.0f blocks off (hp %.1f)", shore.getX(), shore.getZ(),
                        Math.hypot(shore.getX() - player.getX(), shore.getZ() - player.getZ()), player.getHealth()));
                _dash.fresh();
            }
            _away = shore;
            _awayLand = true;
            _awayWalk = new GetToXZTask(shore.getX(), shore.getZ());
            return;
        }
        if (_awayLand) {
            Debug.logInternal("fish_leave_land: no land with a clear way any more");
            _awayLand = false;
            _away = null;
        }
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

    private static List<double[]> tridents(List<Drowned> drowned) {
        return drowned.stream().filter(d -> d.getMainHandItem().is(Items.TRIDENT)).map(d -> new double[]{d.getX(), d.getZ()}).toList();
    }

    // the best land in the rings with a clear way past the tridents, no islet of a block or two; null for none
    private static BlockPos clearLand(LocalPlayer player, ClientLevel world, List<double[]> drowned, List<double[]> tridents) {
        BlockPos best = null;
        double bestCost = Double.MAX_VALUE;
        for (int far = 4; far <= FishSwim.LEAVE_FAR; far += 4) {
            for (int i = 0; i < 24; i++) {
                double a = Math.PI * 2 * i / 24;
                int x = player.getBlockX() + (int) Math.round(Math.cos(a) * far), z = player.getBlockZ() + (int) Math.round(Math.sin(a) * far);
                double cost = FishSwim.leaveCost(player.getX(), player.getZ(), x, z, drowned);
                if (cost >= bestCost || !world.hasChunk(x >> 4, z >> 4) || !land(world, x, z)
                        || !FishSwim.wayClear(player.getX(), player.getZ(), x, z, tridents) || !wide(world, x, z)) continue;
                bestCost = cost;
                best = new BlockPos(x, 0, z);
            }
        }
        return best;
    }

    // three of the four columns three blocks off are land too
    private static boolean wide(ClientLevel world, int x, int z) {
        int n = 0;
        for (int[] d : new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}}) if (world.hasChunk(x + d[0] >> 4, z + d[1] >> 4) && land(world, x + d[0], z + d[1])) n++;
        return n >= 3;
    }

    // (fish_leave_land) no way to other water leads past a trident drowned
    private static boolean wayClear(LocalPlayer player, ClientLevel world, int x, int z) {
        if (!FishSwim.leaveLand()) return true;
        return FishSwim.wayClear(player.getX(), player.getZ(), x, z,
                tridents(world.getEntitiesOfClass(Drowned.class, player.getBoundingBox().inflate(FishSwim.HOP_FAR), Entity::isAlive)));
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
            if (_swungAt.getId() == _hurt) _hurt = -1;
            _swungAt = null;
            _chase = null;
        }
        // (squid_swim) it bolts from the blow, so its chase begins anew, with more time
        if (_kind == Squid.class && _swungAt instanceof LivingEntity squid && squid.hurtTime > 0 && _swungTick != _hurtSwing && now - _swungTick <= 20) {
            _hurtSwing = _swungTick;
            _hurt = squid.getId();
            _chase = new FishSwim.Chase(_hurt, player.distanceTo(squid), now, true);
            log(String.format(Locale.ROOT, "a squid hit, %.1f hp left, %.1f blocks off", squid.getHealth(), player.distanceTo(squid)));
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
            for (Entity fish : world.getEntities(player, player.getBoundingBox().inflate(FishSwim.HURT_RANGE), this::ours)) {
                boolean hurt = fish.getId() == _hurt;
                double d = hurt ? -1 : _chase != null && _chase.id == fish.getId() ? 0 : player.distanceTo(fish);
                if (d < best && player.distanceTo(fish) <= (hurt ? FishSwim.HURT_RANGE : FishSwim.RANGE) && fish.isInWater() && !shunned(fish.getX(), fish.getZ(), now) && !_tally.skips(fish.getId(), now)
                        && open(world, fish.blockPosition(), FishSwim.depth(hurt, player.getAirSupply())) && clear(world, player, fish)) {
                    best = d;
                    _target = fish;
                }
            }
        }
        if (_target == null) return;
        if (_chase == null || _chase.id != _target.getId()) _chase = new FishSwim.Chase(_target.getId(), player.distanceTo(_target), now, _target.getId() == _hurt);
        // (a breath is no miss: the clock of the chase waits for it)
        if (_rising) {
            _chase = null;
        } else if (_chase.lost(player.distanceTo(_target), now)) {
            _tally.missed(_target.getId(), now);
            log(String.format(Locale.ROOT, "let go of a %s %.1f blocks off after %.1f s", _target instanceof ItemEntity ? "drop" : name(),
                    player.distanceTo(_target), _chase.ticks(now) / 20.0));
            if (_target.getId() == _hurt) _hurt = -1;
            _chase = null;
            _target = null;
        }
    }

    // a grown one of the kind (a baby drops nothing)
    private boolean ours(Entity e) {
        return e.getClass() == _kind && e.isAlive() && !(e instanceof LivingEntity mob && mob.isBaby());
    }

    private static boolean open(ClientLevel world, BlockPos at) {
        return open(world, at, FishSwim.DEPTH);
    }

    // water up to the open air over this cell, no deeper than this
    private static boolean open(ClientLevel world, BlockPos at, int depth) {
        for (int i = 0; i <= depth; i++) {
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
        for (Entity fish : world.getEntities(player, player.getBoundingBox().inflate(FishSwim.APPROACH), this::ours)) {
            if (fish.isInWater() && !_tally.skips(fish.getId(), now) && player.distanceTo(fish) > FishSwim.RANGE
                    && !shunned(fish.getX(), fish.getZ(), now) && open(world, fish.blockPosition())
                    && wayClear(player, world, fish.getBlockX(), fish.getBlockZ())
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
                && world.getBiome(top).unwrapKey().filter((_kind == Salmon.class ? SALMON : _kind == Squid.class ? SQUID : COD)::contains).isPresent();
    }

    private void go(int x, int z, int fish, long now) {
        _hop = new int[]{x, z};
        LocalPlayer player = Minecraft.getInstance().player;
        _hopTop = player.level().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
        _hopUntil = now + FishSwim.walkTicks(Math.hypot(x - player.getX(), z - player.getZ())) + FishSwim.climbTicks(player.getBlockY(), _hopTop);
        _hopFish = fish;
        _hopWalk = new GetToXZTask(x, z);
        _hopUp = false;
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
                if (!shunned(x, z, now) && water(world, x, z) && wayClear(player, world, x, z)) waters.add(new int[]{x, z});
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
        // (the dash minds the air itself, ShoreDash.AIR)
        ShoreDash.Do was = _dash.doing();
        ShoreDash.Do dash = _dash.decide(mod, player, _awayLand ? _away : null);
        if (dash != ShoreDash.Do.NONE) {
            setDebugState("Away from the drowned, under water");
            if (was == ShoreDash.Do.NONE) stopWalk(mod);
            // (a shield up ends the sprint, and with it the swim)
            adris.altoclef.util.helpers.RunWet.dash(now);
            _dash.steer(mod, player);
            return null;
        }
        if (_rising || _target == null && player.isUnderWater()) {
            setDebugState("Up for air");
            stopWalk(mod);
            _hands.keys(mod, false, false);
            _hands.key(mod, Input.JUMP, true);
            return null;
        }
        if (_away != null) {
            _hands.release(mod);
            setDebugState("Away from the drowned");
            return _awayWalk;
        }
        // the walk over took a boat: out of it at the water gone to, or with a fish near. seated, the swim did nothing and the walk
        // after the fish went round it for minutes with no path (realfort-vis2-proef run 6)
        if (player.isPassenger() && (_target != null || _hop == null || there(player))) {
            setDebugState("Out of the boat");
            stopWalk(mod);
            _hands.keys(mod, false, false);
            _hands.key(mod, Input.SNEAK, true);
            _seatedAt = now;
            return null;
        }
        if (_target == null) {
            _hands.release(mod);
            if (_hop == null) {
                setDebugState("Looking for a fish in this water");
                stopWalk(mod);
                // (afloat while it looks)
                if (player.isInWater()) _hands.key(mod, Input.JUMP, true);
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
            // (fish_hop_height) from under the ground up to the water itself: the walk by x and z alone came out in a cave below it
            if (!_hopUp && FishSwim.under(player.getBlockY(), _hopTop)) {
                _hopUp = true;
                _hopWalk = new GetWithinRangeOfBlockTask(new BlockPos(_hop[0], _hopTop, _hop[1]), 5);
                log("under the ground at y " + player.getBlockY() + ": up to the water at " + _hop[0] + " " + _hopTop + " " + _hop[1]);
            }
            setDebugState(_hopFish >= 0 ? "Over to a " + name() : "On to other water");
            return _hopWalk;
        }
        boolean drop = _target instanceof ItemEntity;
        if (!player.isInWater() && now - _seatedAt > 60) {
            // the shore: the walk goes into the water by itself, over the fish
            _hands.release(mod);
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
        _hands.swim(mod, player, _target.getBoundingBox().getCenter());
        setDebugState(drop ? "Swimming through a drop" : "Swimming at a " + name());
        // (the sword at CHARGE: a full one also ends the sprint, and with it the swim)
        if (!drop && player.getAttackStrengthScale(0.5f) >= (_kind == Squid.class ? FishSwim.CHARGE_SQUID : FishSwim.CHARGE) && mod.getControllerExtras().attack(_target)) {
            _swungAt = _target;
            _swungTick = now;
        }
        return null;
    }

    private boolean there(LocalPlayer player) {
        return _hop != null && Math.hypot(player.getX() - _hop[0], player.getZ() - _hop[1]) <= 6 && !FishSwim.under(player.getBlockY(), _hopTop);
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
        _dash.stop(mod);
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
