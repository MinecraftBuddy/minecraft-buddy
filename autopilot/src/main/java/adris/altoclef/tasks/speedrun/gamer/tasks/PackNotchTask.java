package adris.altoclef.tasks.speedrun.gamer.tasks;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasks.entity.AbstractKillEntityTask;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasks.resources.BlazePillboxTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.PackNotch;
import adris.altoclef.util.helpers.PiglinPackWatch;
import adris.altoclef.util.helpers.WitherGapRules;
import adris.altoclef.util.helpers.WitherGapRules.Cell;
import baritone.behavior.CombatAim;
import java.util.Locale;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// (Tuning zp_pack_notch) the slot in the rock (PackNotch): dug, walked into, its sill put, and the swing over the sill at whatever of the pack stands
// before it; shut with a second block to eat and heal. it never decides when it is over: CombatCommit does, by facts()
public final class PackNotchTask extends Task {
    private static final double SWING_LOOK = 4.5;
    private static final Item[] PICKAXES = {Items.NETHERITE_PICKAXE, Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE};

    private final WitherGapRules.Plan plan;
    private final BlockPos cell;
    private final BlockPos sill;
    private final BlockPos gap;
    private Task walk;
    private Task dig;
    private BlockPos digging;
    private Task place;
    private BlockPos placing;
    private boolean dug;
    private boolean ready;
    private boolean shut;
    private String failed;
    private long startedAt = Long.MIN_VALUE;
    private long insideAt = Long.MIN_VALUE;
    private long shutAt;
    private long hitAt;
    private float hp;
    private int swings;
    private int blows;
    private float lost;

    public PackNotchTask(WitherGapRules.Plan plan) {
        this.plan = plan;
        this.cell = new BlockPos(plan.x(), plan.y(), plan.z());
        int[] c = plan.fill().get(0);
        this.sill = new BlockPos(c[0], c[1], c[2]);
        this.gap = sill.above();
    }

    public PackNotch.Facts facts(long now, int near) {
        return new PackNotch.Facts(failed, ready, shut, now - hitAt, near);
    }

    // behind the sill: no melee of an adult reaches in, the meal is safe
    public boolean safe() {
        return ready && failed == null;
    }

    public String tally() {
        return String.format(Locale.ROOT, "%d swings, %d blows taken in it, %.1f hp", swings, blows, lost);
    }

    private Task fail(String reason) {
        failed = reason;
        return null;
    }

    @Override
    protected void onStart(AltoClef mod) {
        if (startedAt != Long.MIN_VALUE) return;
        startedAt = mod.getWorld().getGameTime();
        hp = mod.getPlayer().getHealth();
    }

    @Override
    protected Task onTick(AltoClef mod) {
        if (failed != null) return null;
        LocalPlayer player = mod.getPlayer();
        Level level = mod.getWorld();
        long now = level.getGameTime();
        boolean struck = player.getHealth() < hp - 0.01;
        float was = hp;
        hp = player.getHealth();
        boolean theirs = struck && player.getLastDamageSource() != null && player.getLastDamageSource().getEntity() instanceof ZombifiedPiglin;
        if (theirs && !ready) return fail("struck before the sill was in");
        if (theirs) {
            blows++;
            lost += was - hp;
            if (player.getLastDamageSource().getEntity() instanceof LivingEntity by) {
                Debug.logInternal(String.format(Locale.ROOT, "combat: notch: a blow of %.1f in it, from %s%s with %s at %.1f, sill %s", was - hp, by.isBaby() ? "a baby " : "",
                        by.getType().toShortString(), by.getMainHandItem().getItem(), by.distanceTo(player), full(level, sill) ? "in" : "gone"));
            }
        }
        if (!dug) {
            for (int[] c : plan.dig()) {
                BlockPos p = new BlockPos(c[0], c[1], c[2]);
                Cell k = WitherGapTask.cellOf(level, p);
                if (k == Cell.OPEN) continue;
                if (k != Cell.DIG) return fail("the block to dig is " + k.name().toLowerCase(Locale.ROOT) + " now");
                setDebugState("Digging a slot against the piglin pack");
                return dig(mod, p);
            }
            dug = true;
        }
        if (!player.blockPosition().equals(cell) || !player.onGround()) {
            // (once behind the sill nothing but a push or a broken wall moves the feet)
            if (ready) return fail("out of the slot");
            setDebugState("Into the slot");
            if (walk == null || walk.stopped()) walk = new GetToBlockTask(cell);
            return walk;
        }
        if (insideAt == Long.MIN_VALUE) insideAt = now;
        if (!full(level, sill)) {
            if (mobIn(level, player, sill)) return fail("one in the mouth before the sill");
            if (now - insideAt > PackNotch.SILL && !ready) return fail("the sill not in after " + PackNotch.SILL / 20 + " s");
            setDebugState("The sill of the slot");
            // (the walk ends at the cell's edge, the body half over the mouth, and the game puts no block in a body: 40 clicks and no sill in the first
            // four slots, realfort-nis-proef r4)
            if (BlazePillboxTask.centreIn(mod, cell, BlazePillboxTask.HIDE_SLACK)) return null;
            return put(mod, sill);
        }
        if (!ready) {
            ready = true;
            hitAt = now;
            Debug.logInternal(String.format(Locale.ROOT, "combat: notch: behind the sill after %.1f s, nearest %.1f, hp %.1f", (now - startedAt) / 20.0,
                    PiglinPackWatch.nearest(), hp));
        }
        boolean want = PackNotch.shut(shut, hp, now - shutAt);
        if (want != shut) {
            shut = want;
            shutAt = now;
            hitAt = now;
            Debug.logInternal(String.format(Locale.ROOT, "combat: notch: the gap %s at %.1f hp", shut ? "shut to heal" : "opened again", hp));
        }
        boolean closed = full(level, gap);
        if (shut && !closed && !mobIn(level, player, gap)) {
            setDebugState("Shutting the slot to heal");
            return put(mod, gap);
        }
        if (shut && closed) {
            setDebugState("Healing in the slot");
            return null;
        }
        if (!shut && closed) {
            setDebugState("Opening the slot");
            hitAt = now;
            return dig(mod, gap);
        }
        setDebugState("Fighting the piglin pack over the sill");
        // (nearer the mouth a blow over the sill reaches)
        BlazePillboxTask.centreIn(mod, cell, BlazePillboxTask.HIDE_SLACK);
        swing(mod, player, now);
        return null;
    }

    private static boolean full(Level level, BlockPos p) {
        return WitherGapRules.full(WitherGapTask.cellOf(level, p));
    }

    private static boolean mobIn(Level level, LocalPlayer player, BlockPos p) {
        return !level.getEntitiesOfClass(LivingEntity.class, new AABB(p), e -> e != player && e.isAlive()).isEmpty();
    }

    private Task put(AltoClef mod, BlockPos p) {
        if (place == null || !p.equals(placing) || place.stopped()) {
            place = BlazePillboxTask.click(mod, p, false);
            placing = p;
        }
        return place;
    }

    private Task dig(AltoClef mod, BlockPos p) {
        if (!mod.getPlayer().getMainHandItem().is(ItemTags.PICKAXES)) {
            for (Item pick : PICKAXES) {
                if (!mod.getItemStorage().hasItem(pick)) continue;
                mod.getSlotHandler().forceEquipItem(pick);
                return null;
            }
            return fail("no pickaxe to dig with");
        }
        if (dig == null || !p.equals(digging) || dig.stopped()) {
            dig = new DestroyBlockTask(p);
            digging = p;
        }
        return dig;
    }

    // the nearest of them in reach with a clear ray from the eye; with none, the head toward the nearest one
    private void swing(AltoClef mod, LocalPlayer player, long now) {
        if (mod.getFoodChain().isTryingToEat()) return;
        Mob best = null;
        Vec3 bestPoint = null;
        double bestDist = Double.POSITIVE_INFINITY;
        Mob face = null;
        double faceDist = Double.POSITIVE_INFINITY;
        for (ZombifiedPiglin z : player.level().getEntitiesOfClass(ZombifiedPiglin.class, player.getBoundingBox().inflate(PackNotch.OTHERS), ZombifiedPiglin::isAlive)) {
            if (!PiglinPackWatch.after(mod.getWorld(), player, z)) continue;
            double dist = z.distanceTo(player);
            if (dist < faceDist) {
                face = z;
                faceDist = dist;
            }
            if (dist > SWING_LOOK || dist >= bestDist) continue;
            Vec3 point = PerchTask.reachablePoint(player, z);
            if (point == null) continue;
            best = z;
            bestPoint = point;
            bestDist = dist;
        }
        if (best == null) {
            if (face != null) mod.getControllerExtras().aimAt(face, CombatAim.Priority.KILL_TASK);
            return;
        }
        mod.getControllerExtras().aimAt(best, CombatAim.Priority.KILL_TASK, bestPoint);
        if (AbstractKillEntityTask.equipWeapon(mod, false, best)) return;
        boolean swung = mod.getControllerExtras().swordInHand()
                ? (mod.getControllerExtras().attackReady() || mod.getControllerExtras().wantsCritTick()) && mod.getControllerExtras().melee(best)
                : mod.getControllerExtras().attackReady() && mod.getControllerExtras().attack(best);
        if (swung) {
            swings++;
            hitAt = now;
        }
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        // the walk, the dig and the click stop themselves
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return false;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other == this;
    }

    @Override
    protected String toDebugString() {
        return "Slot at " + plan.at() + ", " + tally() + (failed != null ? ", given up: " + failed : "");
    }
}
