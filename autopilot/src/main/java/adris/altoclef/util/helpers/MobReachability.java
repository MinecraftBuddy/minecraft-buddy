package adris.altoclef.util.helpers;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.util.helpers.MobReachRules.Terrain;
import adris.altoclef.util.helpers.MobReachRules.Verdict;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.entity.monster.illager.SpellcasterIllager;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.Direction;

// "is this angry mob actually a problem, or is it screaming at us from the wrong side of a wall". the client has no mob
// navigation (the server runs the ai) so this is geometry plus watching whether it ever gets closer. EntityTracker owns
// one and wipes it with the world.
public class MobReachability {

    // a verdict sticks for this long. the isAggressive flag lags and so does everything else, flip flopping every tick
    // would make the bot dance between fighting and ignoring
    private static final int HOLD_TICKS = 10;
    private static final int SIGHT_HOLD_TICKS = 5;
    private static final int PRUNE_EVERY = 100;
    private static final int FORGET_AFTER = 200;

    private record Cached(long tick, Verdict verdict) {
    }

    private record Sight(long tick, boolean sees) {
    }

    private final HashMap<Integer, Cached> _verdicts = new HashMap<>();
    private final HashMap<Integer, Sight> _sight = new HashMap<>();
    // (lit_keeps_reach) the last tick each creeper's fuse was burning
    private final HashMap<Integer, Long> _lit = new HashMap<>();
    private final MobReachRules.StallTracker _stall = new MobReachRules.StallTracker();
    // the defense chain says so every tick: we are running, so a mob that keeps pace is not stuck (MobReachRules.FLEEING_STALL_RANGE)
    private volatile boolean _fleeing;
    // one line per mob per reason in the log, not one per tick
    private final Set<Long> _logged = new HashSet<>();

    // the player is the same player for every mob, so the enclosure answer lives for the tick
    private long _enclosedTick = Long.MIN_VALUE;
    private long _enclosedPos;
    private boolean _enclosed;
    private long _lastPrune;

    // can it walk up and hit us. this is the one that decides whether we are allowed to go chase it
    public boolean canWalkToPlayer(AltoClef mod, Mob mob) {
        if (mob instanceof Creeper creeper && (creeper.getSwellDir() > 0 || creeper.isIgnited() || creeper.getSwelling(1) > 0.001)) {
            _lit.put(mob.getId(), mod.getWorld().getGameTime());
        }
        if (isUngated(mob)) return true;
        LocalPlayer player = mod.getPlayer();
        // hitting what is adjacent is always fine, no matter how weird the rest of the geometry is. needs a clear swing
        // though, a zombie on the far side of a wall is "in reach" but we cannot hit it and the chase walks us out
        if (mod.getControllerExtras().inRange(mob) && LookHelper.cleanLineOfSight(player, mob.getEyePosition(), 8)) {
            _verdicts.put(mob.getId(), new Cached(mod.getWorld().getGameTime(), Verdict.REACHABLE));
            return true;
        }
        long now = mod.getWorld().getGameTime();
        // (Tuning hit_keeps_reach, a fix of 21 Nov 2026, on) a melee mob that hit us a moment ago can reach us, whatever the stall
        // clock says: a hoglin's throw keeps the gap from closing, and one read "it can't reach us (stalled)" right after a 4.8
        // hit, the stance stayed calm, and three hoglins took the buddy from 20 to 0 (heel-120 r2)
        if (Tuning.get("hit_keeps_reach", 0) > 0
                && MobReachRules.hitKeeps(isRanged(mob), mod.getEntityTracker().getProvocations().sinceHit(mob.getId(), now))) {
            _verdicts.put(mob.getId(), new Cached(now, Verdict.REACHABLE));
            return true;
        }
        // (Tuning lit_keeps_reach, a fix of 17 Dec 2026, on) the same for a creeper that lit a moment ago: one stepped away from
        // read "it can't reach us (stalled)" 5 s later at 6.5 blocks, the cover's creeper veto no longer saw it, a pillbox was
        // begun beside it and its blast killed the buddy from 20 hp (realfort-nachtbed.A r46)
        Long lit = mob instanceof Creeper ? _lit.get(mob.getId()) : null;
        if (lit != null && Tuning.get("lit_keeps_reach", 0) > 0 && MobReachRules.litKeeps(now - lit)) {
            _verdicts.put(mob.getId(), new Cached(now, Verdict.REACHABLE));
            return true;
        }
        Cached cached = _verdicts.get(mob.getId());
        // (a stalled verdict from when it was further out does not outlive it walking up to us)
        if (cached != null && now >= cached.tick && now - cached.tick < HOLD_TICKS
                && MobReachRules.verdictHolds(cached.verdict, mob.distanceTo(player), _fleeing, stepsFor(mob, player))) {
            return cached.verdict.reachable();
        }
        Verdict verdict = evaluate(mod, mob, now);
        _verdicts.put(mob.getId(), new Cached(now, verdict));
        if (!verdict.reachable()) noteIgnored(mob, verdict);
        prune(now);
        return verdict.reachable();
    }

    // can it hurt us at all. ranged mobs with a clear shot count even if they can never walk to us, we just do not chase them
    public boolean canHarmPlayer(AltoClef mod, Mob mob) {
        if (canWalkToPlayer(mod, mob)) return true;
        return isRanged(mob) && seesPlayer(mod, mob);
    }

    // the shadow danger meter's question, with no side effects (no verdict, stall sample, sight or log line is made here, so
    // asking changes nothing anyone else reads): the last verdict while it is fresh, else the plain geometry (a mob far above
    // or below within a few blocks sideways has no way)
    public boolean wayFor(Mob mob, LocalPlayer player, long now) {
        if (isUngated(mob)) return true;
        Cached cached = _verdicts.get(mob.getId());
        if (cached != null && now >= cached.tick && now - cached.tick < FORGET_AFTER) return cached.verdict.reachable();
        if (mob instanceof Spider) return true;
        return !MobReachRules.isVerticallyOut(mob.getX() - player.getX(), mob.getY() - player.getY(), mob.getZ() - player.getZ(), gapFor(mob));
    }

    private static double gapFor(Mob mob) {
        return MobReachRules.verticalGap(mob instanceof net.minecraft.world.entity.monster.cubemob.MagmaCube,
                Tuning.get("cube_vertical_reach", 0) > 0);
    }

    public void setFleeing(boolean fleeing) {
        _fleeing = fleeing;
    }

    public void reset() {
        _fleeing = false;
        _verdicts.clear();
        _sight.clear();
        _lit.clear();
        _stall.clear();
        _logged.clear();
        _enclosedTick = Long.MIN_VALUE;
        _smallTick = Long.MIN_VALUE;
    }

    private Verdict evaluate(AltoClef mod, Mob mob, long now) {
        LocalPlayer player = mod.getPlayer();
        if (MobReachRules.smallOn()) {
            // (enclosed_small) a small mob's own enclosure, and none against a mob that touches the buddy
            boolean touches = MobReachRules.touches(mob.getX() - player.getX(), mob.getY() - player.getY(), mob.getZ() - player.getZ());
            if (!touches && (MobReachRules.fitsLowGap(mob.getBbHeight(), mob.getBbWidth()) ? isEnclosedSmall(mod, now) : isEnclosed(mod, now)))
                return Verdict.ENCLOSED;
        } else if (isEnclosed(mod, now)) return Verdict.ENCLOSED;
        // spiders go up walls, everything else has to walk
        if (!(mob instanceof Spider) && MobReachRules.isVerticallyOut(mob.getX() - player.getX(), mob.getY() - player.getY(), mob.getZ() - player.getZ(), gapFor(mob))) {
            return Verdict.VERTICAL_GAP;
        }
        if (_stall.update(mob.getId(), mob.distanceTo(player), now, _fleeing, stepsFor(mob, player))
                && !cubeReachesRim(mod, mob, now)) return Verdict.STALLED;
        return Verdict.REACHABLE;
    }

    // (Tuning cube_stalled_rim, a fix of 29 Nov 2026, on) a magma cube is never stalled under or beside a rim stand within its
    // jump (CubeReach.stalledReaches): a cube that comes no closer is waiting to jump, not stuck. a size-2 cube in the lava
    // three below a cobblestone stand over the deltas' sea read "it can't reach us (stalled)", jumped, and knocked the buddy
    // into the lava (CubeReach). the rule: never stand where a hit can throw the buddy into lava
    private long _rimTick = Long.MIN_VALUE;
    private long _rimPos;
    private boolean _rim;

    private boolean cubeReachesRim(AltoClef mod, Mob mob, long now) {
        if (!(mob instanceof net.minecraft.world.entity.monster.cubemob.MagmaCube cube) || !CubeReach.stalledRimOn()) return false;
        LocalPlayer player = mod.getPlayer();
        double side = Math.hypot(cube.getX() - player.getX(), cube.getZ() - player.getZ());
        double below = player.getY() - cube.getY();
        if (!CubeReach.stalledReaches(cube.getSize(), side, below)) return false;
        // the rim, once a tick and spot: a knock from the feet ends in lava or a fall (RimRetreat.unsafeHere)
        BlockPos at = player.blockPosition();
        if (now != _rimTick || at.asLong() != _rimPos) {
            _rim = RimRetreat.unsafeHere(mod);
            _rimTick = now;
            _rimPos = at.asLong();
        }
        if (!_rim) return false;
        if (_logged.add(((long) mob.getId() << 3) | 7)) {
            Debug.logInternal(String.format(java.util.Locale.ROOT, "Not ignoring magma_cube #%d (size %d), %.1f below and %.1f beside a rim stand: in its jump's reach (cube_stalled_rim)",
                    mob.getId(), cube.getSize(), below, side));
        }
        return true;
    }

    private long _smallTick = Long.MIN_VALUE;
    private long _smallPos;
    private boolean _small;

    private boolean isEnclosedSmall(AltoClef mod, long now) {
        BlockPos at = mod.getPlayer().blockPosition();
        if (now != _smallTick || at.asLong() != _smallPos) {
            _small = MobReachRules.isEnclosedSmall(terrain(mod.getWorld()), at.getX(), at.getY(), at.getZ());
            _smallTick = now;
            _smallPos = at.asLong();
        }
        return _small;
    }

    private boolean isEnclosed(AltoClef mod, long now) {
        BlockPos at = mod.getPlayer().blockPosition();
        if (now != _enclosedTick || at.asLong() != _enclosedPos) {
            _enclosed = MobReachRules.isEnclosed(terrain(mod.getWorld()), at.getX(), at.getY(), at.getZ());
            _enclosedTick = now;
            _enclosedPos = at.asLong();
        }
        return _enclosed;
    }

    public boolean seesPlayer(AltoClef mod, Mob mob) {
        long now = mod.getWorld().getGameTime();
        Sight sight = _sight.get(mob.getId());
        if (sight == null || now < sight.tick || now - sight.tick >= SIGHT_HOLD_TICKS) {
            sight = new Sight(now, LookHelper.seesPlayer(mob, mod.getPlayer(), 20));
            _sight.put(mob.getId(), sight);
        }
        return sight.sees;
    }

    private void noteIgnored(Mob mob, Verdict verdict) {
        // a shooter that "can't reach us" still hurts from where it stands, so the line would be a lie about it
        if (isRanged(mob)) return;
        if (_logged.add(((long) mob.getId() << 3) | verdict.ordinal())) {
            Debug.logInternal("Ignoring " + shortName(mob) + " #" + mob.getId() + ", it can't reach us (" + verdict.name().toLowerCase() + ")");
        }
    }

    // entity.minecraft.zombie -> zombie
    public static String shortName(Mob mob) {
        String id = mob.getType().getDescriptionId();
        return id.substring(id.lastIndexOf('.') + 1);
    }

    // ids of mobs we have not asked about in a while go away, the world reuses ids and dead mobs never come back
    private void prune(long now) {
        if (now - _lastPrune < PRUNE_EVERY) return;
        _lastPrune = now;
        _verdicts.values().removeIf(c -> now - c.tick > FORGET_AFTER);
        _sight.values().removeIf(s -> now - s.tick > FORGET_AFTER);
        _lit.values().removeIf(t -> now < t || now - t > MobReachRules.LIT_KEEPS_TICKS);
        _stall.prune(now);
        // the log set has no timestamps, so it just goes when it gets silly
        if (_logged.size() > 512) _logged.clear();
    }

    // the creeper the stall rule leaves alone: the ones CreeperStep would step from, so the two rules agree. an unlit one needs
    // the same height and a clear line, one behind a wall can be ignored like any other stuck mob
    private static boolean stepsFor(Mob mob, LocalPlayer player) {
        if (!(mob instanceof Creeper creeper)) return false;
        boolean lit = creeper.getSwellDir() > 0 || creeper.isIgnited();
        // (Tuning creeper_near_kept, a fix of 19 Nov 2026, on) one within CreeperStep.SAFE counts whatever the line: a creeper
        // round a corner in a cave five blocks off was "stalled" a second before it lit, and after the step's sprint ended
        // at 4.9 blocks the defence let go and the wander walked back to it (read of the heel deaths, 19 Nov 2026)
        if (Tuning.get("creeper_near_kept", 0) > 0 && creeper.distanceTo(player) <= CreeperStep.SAFE) return true;
        return lit || CreeperStep.inView(creeper.getY() - player.getY(), creeper.hasLineOfSight(player));
    }

    // things that fly, teleport, burrow or are already on our face. the gate would only ever be wrong about them
    public static boolean isUngated(Mob mob) {
        if (mob instanceof Ghast || mob instanceof Phantom || mob instanceof Blaze || mob instanceof Vex || mob instanceof Enderman
                || mob instanceof EnderDragon || mob instanceof WitherBoss || mob instanceof Warden
                || mob instanceof Shulker || mob instanceof Guardian || mob instanceof Bee) {
            return true;
        }
        // a lit fuse is about to be a hole in the ground, not a mob that is stuck. we walk past it either way
        if (mob instanceof Creeper creeper && creeper.getSwelling(1) > 0.001) return true;
        // jockeys and anything else riding something go wherever the ride goes
        return mob.isPassenger();
    }

    public static boolean isRanged(Mob mob) {
        // drowned only shoot if they found a trident, piglins only if they hold a crossbow. otherwise they are melee
        if (mob instanceof Piglin) return mob.isHolding(Items.CROSSBOW);
        if (mob instanceof Drowned) return mob.isHolding(Items.TRIDENT);
        // (the witch is a RangedAttackMob already and the breeze is not: it shoots wind charges from across the room)
        // (Tuning guardian_run, a fix of 19 Nov 2026, on) a guardian's beam is no projectile and the class no RangedAttackMob, so
        // the defence took one 9 to 16 blocks off as an unreachable melee mob: five beams in 10 s with no reaction, dead
        if (mob instanceof Guardian && Tuning.get("guardian_run", 0) > 0) return true;
        return mob instanceof RangedAttackMob || mob instanceof CrossbowAttackMob || mob instanceof SpellcasterIllager
                || mob instanceof Witch || mob instanceof Breeze;
    }

    private static Terrain terrain(Level level) {
        return new Terrain() {
            @Override
            public boolean wall(int x, int y, int z) {
                BlockPos pos = new BlockPos(x, y, z);
                BlockState state = level.getBlockState(pos);
                if (passable(state)) return false;
                VoxelShape shape = state.getCollisionShape(level, pos);
                return !shape.isEmpty() && shape.max(Direction.Axis.Y) > MobReachRules.STEP_HEIGHT;
            }

            @Override
            public boolean solid(int x, int y, int z) {
                BlockPos pos = new BlockPos(x, y, z);
                BlockState state = level.getBlockState(pos);
                return !passable(state) && !state.getCollisionShape(level, pos).isEmpty();
            }
        };
    }

    // zombies break wooden doors and open the rest, so a closed one is not a wall to them. iron stays shut. water and
    // lava have no collision so they already read as open
    private static boolean passable(BlockState state) {
        if (state.is(Blocks.IRON_DOOR) || state.is(Blocks.IRON_TRAPDOOR)) return false;
        return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock
                || state.getBlock() instanceof FenceGateBlock;
    }
}
