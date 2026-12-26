package adris.altoclef.util.helpers;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.util.helpers.DangerMeter.Hazard;
import adris.altoclef.util.helpers.DangerMeter.Level;
import adris.altoclef.util.helpers.DangerMeter.Reading;
import baritone.api.utils.Dimension;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;

// the buddy's fork: the danger meter in shadow (phase 1). every EVERY ticks in the nether and the overworld it reads the meter
// from what the client sees and logs it: a line when its level changes, one at every hit taken, one at death, and one when a
// stretch in cover or flee ends. it steers nothing by default: everything it asks the game is a read (MobReachability.wayFor
// makes no verdict, LookHelper.seesPlayer is a plain ray), and only the forced drills' chain (DangerForceChain, tuning key
// danger_force, off by default) reads its level and threats. off with the tuning key danger_shadow=0
public final class DangerShadow {
    private static final int EVERY = 5;
    // mobs within this; a shooter within its range up to SHOOTER_RANGE
    private static final double MOB_RANGE = 16;
    private static final double SHOOTER_RANGE = 48;
    // the hazard scan: PUSH_RANGE round the feet, a floor below to -1, two above; an edge's drop looked for this far down,
    // and the scan done again at least this often (lava flows, fire spreads)
    private static final int SCAN = 3;
    private static final int DROP_DEPTH = 24;
    private static final int MIN_DROP = 5;
    private static final int RESCAN_TICKS = 40;
    // a mob that was after us and is gone within this distance counts as a kill
    private static final double KILL_GONE = 6;

    private static final DangerMeter.Track track = new DangerMeter.Track();
    // (S137 step 3, Tuning risk_flee_goal, on under risk_flee) the level the runs go by: the meter's with the task's goal
    // weighed in. the mobs the running task took out of mob defense to fight on its own terms (the rods task's blazes) are its
    // goal: they count in the race as the next one of them, not as all (DangerMeter.read with goal). the meter's own level,
    // its lines and its readers stay as they are in both arms; this one has its own line, "danger goal:"
    private static final DangerMeter.Track goalTrack = new DangerMeter.Track();
    // the last sample's reading with the goal weighed in (the meter's own where no mob is the task's), and how many of the
    // task's own it counted
    private static Reading goalReading;
    private static int goalOwn;

    private static boolean goalOn() {
        return Tuning.get("risk_flee", 0) >= 1 && Tuning.get("risk_flee_goal", 1) > 0;
    }
    private static final DangerMeter.Patience patience = new DangerMeter.Patience();
    private static Reading last = DangerMeter.none(20);
    // the mobs of the last reading by entity, with what each adds to T and push: only while danger_force is on (the forced
    // drills), empty otherwise
    private static List<DangerForce.Threat> threats = List.of();
    private static long tick;
    private static boolean wasDead;
    private static int errors;
    private static final int MAX_ERRORS = 50;

    // hits: the client gets a new damage source object with every hit; the damage is the hp lost round it
    private static DamageSource lastSource;
    private static float hp1;
    private static float hp2;
    private static String pendingKind;
    private static float pendingBefore;
    private static float pendingLow;
    private static long pendingAt;

    // (S137 step 2, the mob field) the mobs that wanted us lately: the tick each last did, and how much. one that loses sight
    // of us for a moment stays in the field with that want for risk_mob_linger seconds (LINGER): it is still about to come
    // back, and a field that drops it and takes it back each second had the walk replan away from it and back (RiskWatch's
    // more and less, the smoke of steering 153: 16 replans in 26 s beside a wither skeleton)
    private record Wanted(long tick, double want) {
    }

    static final double LINGER = 3;
    private static Map<Integer, Wanted> wanted = new HashMap<>();

    // (S137, the repair after smoke9, Tuning risk_blaze_bite, on under risk_flee) the blazes in their bite: the tick each was
    // last within its reach with a line to us (DangerMeter.bites). its row in the meter and the field chases (MobThreat.biting),
    // and during the meter's run it is a melee foe (CombatBrain). smoke9: 29 blaze bites, 88.7 hp, the meter calm beside a
    // blaze 2.0 to 2.1 off that bit again within 2 s, r4's death
    private static Map<Integer, Long> bitAt = new HashMap<>();
    private static volatile java.util.Set<Integer> biting = java.util.Set.of();

    static boolean biteOn() {
        return Tuning.get("risk_flee", 0) >= 1 && Tuning.get("risk_blaze_bite", 1) > 0;
    }

    // (Tuning drowned_trident, a fix of 8 Dec 2026, on) the threat row's kind of a mob (MobThreat): the entity type's path, a
    // piglin with a crossbow "piglin_crossbow", and a drowned with a trident in hand "drowned_trident" while it may throw: by
    // night, at a buddy in water, or once it is aggressive (the flag its attack goals set, which the client sees). By day a
    // drowned takes as its target only a player in water (Drowned.okTarget) and keeps one it has while it sees it; a drowned
    // by day that has none stays a zombie, as before
    public static String kindOf(Mob mob, LocalPlayer player) {
        if (mob instanceof Piglin p && p.isHolding(s -> s.getItem() instanceof CrossbowItem)) return "piglin_crossbow";
        String kind = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
        if (mob instanceof Drowned d && drownedTridentOn() && d.getMainHandItem().is(Items.TRIDENT)
                && (d.isAggressive() || player.isInWater() || !d.level().isBrightOutside())) return "drowned_trident";
        return kind;
    }

    static boolean drownedTridentOn() {
        return Tuning.get("drowned_trident", 0) > 0;
    }

    // the ids of the blazes in their bite at the last reading; empty with the key off or the meter not reading
    public static java.util.Set<Integer> biting() {
        return biteOn() && reading ? biting : java.util.Set.of();
    }

    // progress: mobs that were after us at the last sample (id to distance), and the rods we held
    private static Map<Integer, Double> after = new HashMap<>();
    private static int lastRods = -1;

    // the hazard cache, per block position
    private record Spot(String kind, int x, int y, int z, double fall) {
    }

    private static List<Spot> spots = List.of();
    private static long spotsAt = Long.MIN_VALUE;
    private static long spotsTick = Long.MIN_VALUE / 4;

    private DangerShadow() {
    }

    // the meter's level now: calm while the meter is off (danger_shadow=0, or off after its errors)
    public static Level level() {
        return on() ? track.level() : Level.CALM;
    }

    // (S137 step 3) the level for a chain the meter steers (risk_flee): null where the meter does not read (off, after its
    // errors, the End, dead), so the chain keeps its own rules there
    public static Level steering() {
        return on() && reading ? (goalOn() ? goalTrack.level() : track.level()) : null;
    }

    // the meter read the world at its last tick: alive, in the nether or the overworld
    private static boolean reading;

    // (S137, decision 7 e) the last-ditch rule, whatever the goal: hp less the loss within the horizon is at the margin
    // (the margin as the flee level holds it). asked where the meter is at flee. (the repair after smoke6, under
    // risk_flee_burn: the hp is less the burn still to come)
    public static boolean lastDitch() {
        return lastDitch(-1);
    }

    // (the repair after smoke6, Tuning risk_ditch_piece, on under risk_flee) in a fight in hand: its target's share of the
    // loss counts only up to its time to kill (DangerMeter.ditchLoss)
    public static boolean lastDitch(int fightTarget) {
        double loss = last.loss();
        if (fightTarget >= 0 && Tuning.get("risk_flee", 0) >= 1 && Tuning.get("risk_ditch_piece", 1) > 0) {
            Double share = shares.get(fightTarget);
            if (share != null) loss = DangerMeter.ditchLoss(loss, share, killSeconds(fightTarget));
        }
        return last.left() - loss <= DangerMeter.MARGIN * (1 + DangerMeter.BAND);
    }

    // (the repair after smoke6) each mob's share of the last reading's T, by entity (hp per 3 s)
    private static Map<Integer, Double> shares = Map.of();

    // (the repair after smoke6, Tuning risk_flee_burn, on under risk_flee) the burn still to come: the clock, and whether the
    // meter counts it. the client knows only the on-fire flag (BurnClock)
    private static final BurnClock burnClock = new BurnClock();
    private static boolean litByFireball;
    private static boolean burnFireRes;

    static boolean burnOn() {
        return Tuning.get("risk_flee", 0) >= 1 && Tuning.get("risk_flee_burn", 1) > 0;
    }

    // (the repair after smoke7, Tuning risk_far_push, on under risk_flee) the pushers past 3 blocks: a shooter that sees the
    // buddy from where it is, a melee mob on its way (DangerMeter.farPushRisk)
    static boolean farPushOn() {
        return Tuning.get("risk_flee", 0) >= 1 && Tuning.get("risk_far_push", 1) > 0;
    }

    // (Tuning witch_no_melee, on under risk_flee) the poison still to come counts with the burn: hp already spent
    private static double poisonLeft;

    static boolean poisonOn() {
        return Tuning.get("risk_flee", 0) >= 1 && Tuning.get("witch_no_melee", 0) > 0;
    }

    // the hp the burn still takes, 0 with the key off, not burning or under fire resistance; and the poison's still to take
    // (BurnClock.poisonHp, witch_no_melee)
    public static double burnHp() {
        if (!on()) return 0;
        return (burnOn() ? BurnClock.hp(burnClock.ticks(), burnFireRes) : 0) + (poisonOn() ? poisonLeft : 0);
    }

    // (a record, 14 Nov 2026) the burn the reading counts: burnHp(), and the poison still to take with risk_flee off too, so the
    // meter's lines under a witch's poison stop reading calm (test heel: 9 of 14 witch deaths at "level calm"). burnHp(), which
    // the decisions read, keeps its rule; with risk_flee off nothing reads the reading for a decision (the runs, the blaze
    // fight's way back, the route and the mob field's pricing all ask risk_flee first), the forced drills' danger_force aside
    private static double readingBurn() {
        return burnHp() + (on() && !poisonOn() ? poisonLeft : 0);
    }

    // (S137, one system) the hp the next piece needs (DangerMeter.need), the most the runs' reading asked while its level
    // was last at flee: what the way back after a flee waits for (the blaze fight's heal wait). 0 before any flee
    private static double need;
    private static boolean wasFlee;

    public static double needHp() {
        return on() ? need : 0;
    }

    // (the memory, RiskField) a remembered mob that is not loaded and whose last place is within this of the buddy is gone:
    // dead or despawned in view. farther off it only went out of the client's sight
    private static final double GONE_RANGE = 32;
    // the mob behind the last hit, till the next reading remembers it
    private static int hitBy = -1;
    // the mobs that counted in the last reading's T, by entity: what a route given up now is given up for (the memory)
    private static java.util.Set<Integer> counted = java.util.Set.of();

    public static java.util.Set<Integer> counted() {
        return counted;
    }

    // (decision 10, a fight on the way is the piece in hand) the seconds to kill each mob of the last reading, by entity: its
    // hp over our damage a second plus the walk to it (DangerMeter.killTime, by the weapon a fight takes)
    private static Map<Integer, Double> killSeconds = Map.of();

    // NaN where the last reading did not have that mob
    public static double killSeconds(int id) {
        Double k = killSeconds.get(id);
        return k == null ? Double.NaN : k;
    }

    // the last reading (the risk for a line)
    public static Reading last() {
        return last;
    }

    // the mobs of the last reading with their shares (danger_force on only)
    public static List<DangerForce.Threat> threats() {
        return on() ? threats : List.of();
    }

    // the forced drills' look at the last reading (danger_force on only, null otherwise): our damage a second with the weapon
    // the fight would use and the bow's, the foes counted with their want ("blaze 10.2 w1, ..."), and the "full" risk, every
    // hostile in sight or after us counted at want 1 (the review of (b2): the meter's own reading counts a mob that only sees
    // us at half, and only inside its horizon, so its first reading not calm says little of the crowd the buddy faces)
    public record Detail(double dps, double bowDps, int foes, String counted, double fullRisk, double fullT) {
    }

    private static Detail detail;

    public static Detail detail() {
        return on() ? detail : null;
    }

    // a full bow's damage a second as the forced fight shoots it: an arrow of 6 at full draw (9 on a crit) about every
    // 1.25 s, two in three landing on a mob that moves (a guess to size from the drills' hit lines)
    public static final double BOW_DPS = 4.0;

    private static boolean on() {
        return errors < MAX_ERRORS && Tuning.get("danger_shadow", 1) > 0;
    }

    public static void tick(AltoClef mod) {
        if (errors >= MAX_ERRORS) return;
        try {
            if (Tuning.get("danger_shadow", 1) <= 0) return;
            tickInner(mod);
        } catch (RuntimeException e) {
            // a shadow has no business taking the tick down: that sample is skipped (an entity list changed under us, say), the
            // first error is logged, and after MAX_ERRORS the meter stays off for this game
            errors++;
            if (errors == 1 || errors == MAX_ERRORS) {
                Debug.logInternal("danger meter error " + errors + (errors == MAX_ERRORS ? ", off from now" : "") + ": " + e);
            }
        }
    }

    private static void tickInner(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        ClientLevel level = mod.getWorld();
        if (player == null || level == null) {
            lastSource = null;
            pendingKind = null;
            RiskField.clear(0);
            RiskField.alert(false);
            RiskField.taskWalk(false);
            TaskGoal.clear();
            reading = false;
            return;
        }
        tick++;
        float hp = player.getHealth() + player.getAbsorptionAmount();
        Dimension dim = WorldHelper.getCurrentDimension();
        boolean watched = dim == Dimension.NETHER || dim == Dimension.OVERWORLD;
        boolean dead = player.isDeadOrDying();

        if (watched && !wasDead) {
            noteHit(player, hp);
        } else {
            lastSource = player.getLastDamageSource();
            pendingKind = null;
        }
        if (dead && !wasDead && watched) {
            // the killing blow's line first, then the meter as it stood
            flushHit(Math.min(hp, pendingLow));
            Debug.logInternal(DangerMeter.deathLine(track.level(), last) + at());
            DangerMeter.Patience.Ended ended = patience.end(tick);
            if (ended != null) Debug.logInternal(DangerMeter.patienceLine(ended));
        }
        if (dead && !wasDead) {
            track.reset(tick);
            goalTrack.reset(tick);
            last = DangerMeter.none(0);
            threats = List.of();
            detail = null;
            after = new HashMap<>();
            lastRods = -1;
            wanted = new HashMap<>();
            bitAt = new HashMap<>();
            biting = java.util.Set.of();
            need = 0;
            wasFlee = false;
            shares = Map.of();
            burnClock.reset();
        }
        wasDead = dead;
        // (the burn still to come: every tick, the flag and what lit the buddy this tick)
        if (!dead && watched) {
            burnFireRes = player.hasEffect(MobEffects.FIRE_RESISTANCE);
            int lit = player.isInLava() ? BurnClock.LAVA_TICKS : inFire(level, player) ? BurnClock.FIRE_TICKS : 0;
            if (litByFireball) lit = Math.max(lit, BurnClock.FIREBALL_TICKS);
            burnClock.step(player.isOnFire(), lit, player.getAttributeValue(Attributes.BURNING_TIME));
            MobEffectInstance poison = player.getEffect(MobEffects.POISON);
            poisonLeft = poison == null ? 0 : BurnClock.poisonHp(poison.getDuration(), poison.getAmplifier(), player.getHealth());
        } else {
            burnClock.reset();
            poisonLeft = 0;
        }
        litByFireball = false;
        hp2 = dead ? 0 : hp1;
        hp1 = dead ? 0 : hp;
        if (dead || !watched) {
            RiskField.clear(level.getGameTime());
            RiskField.alert(false);
            hitBy = -1;
        }
        reading = watched && !dead;
        // (S137, a place goal by a safer route: where the task's own walk is headed, read while the task has the wheel)
        boolean taskHasWheel = !dead && mod.getTaskRunner().getCurrentTaskChain() == mod.getUserTaskChain();
        RiskField.taskWalk(taskHasWheel);
        if (dead) {
            TaskGoal.clear();
        } else {
            TaskGoal.note(level.getGameTime(), level, taskHasWheel, mod.getClientBaritone().getPathingBehavior().getGoal());
        }
        if (dead) return;
        if (!watched) {
            last = DangerMeter.none(hp);
            threats = List.of();
            detail = null;
            return;
        }

        if (tick % EVERY != 0) return;
        Reading reading = read(mod, player, level, hp);
        last = reading;
        if (track.step(tick, reading)) Debug.logInternal(DangerMeter.levelLine(track.level(), reading));
        // (risk_flee_goal) the level with the goal weighed in follows the meter's wherever no mob is the task's own: said only
        // where it counts one, or stands apart from the meter's
        Reading goal = goalReading != null ? goalReading : reading;
        if (goalTrack.step(tick, goal) && goalOn() && (goalOwn > 0 || goalTrack.level() != track.level())) {
            Debug.logInternal(DangerMeter.goalLine(goalTrack.level(), goal, track.level(), reading, goalOwn) + at());
        }
        // (risk_flee_route: over calm, the walk's searches price the mob field)
        Level runs = goalOn() ? goalTrack.level() : track.level();
        RiskField.alert(runs != Level.CALM);
        // (one system: what the way back after this flee waits for)
        if (runs == Level.FLEE) {
            double asked = DangerMeter.need(goalOn() ? goal : reading);
            need = wasFlee ? Math.max(need, asked) : asked;
        }
        wasFlee = runs == Level.FLEE;
        boolean progress = progress(level, player);
        DangerMeter.Patience.Ended ended = patience.step(tick, track.level(), reading.t(), hp, progress);
        if (ended != null) Debug.logInternal(DangerMeter.patienceLine(ended));
    }

    // a full swing a second with this in the main hand: its attack damage (the bare hand's 1 plus what it adds) times its
    // swings a second (the bare hand's 4 plus what it adds)
    static double weaponDps(net.minecraft.world.item.Item item) {
        return ItemHelper.getAttackDamage(item) * ItemHelper.getAttackSpeed(item);
    }

    // ---- hits

    private static void noteHit(LocalPlayer player, float hp) {
        if (pendingKind != null) {
            pendingLow = Math.min(pendingLow, hp);
            // the health packet and the damage event can come a tick apart: the line goes a tick after the event
            if (tick > pendingAt) flushHit(pendingLow);
        }
        DamageSource source = player.getLastDamageSource();
        if (source != null && source != lastSource) {
            if (pendingKind != null) flushHit(pendingLow);
            pendingKind = kindOf(source);
            // (the memory: the mob behind a hit is one a route is given up for)
            if (source.getEntity() instanceof Mob) hitBy = source.getEntity().getId();
            // (the burn: a blaze's small fireball lights the buddy for 5 s; a ghast's large one does not)
            if (source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball) litByFireball = true;
            pendingBefore = Math.max(hp1, hp2);
            pendingLow = hp;
            pendingAt = tick;
        }
        lastSource = source;
    }

    // (the buddy's fork, steering 142: where a hit or the death was, for weighing risk in the path search later; the readers
    // (racerule.py, situation.py, drillrun.py) stop at risk's number, so the place goes after it. no behaviour change)
    private static String at() {
        var p = net.minecraft.client.Minecraft.getInstance().player;
        if (p == null) return "";
        return ", at " + p.getBlockX() + "," + p.getBlockY() + "," + p.getBlockZ();
    }

    private static void flushHit(float low) {
        if (pendingKind == null) return;
        Debug.logInternal(DangerMeter.hitLine(Math.max(0, pendingBefore - low), pendingKind, track.level(), last) + at());
        pendingKind = null;
    }

    // the mob behind it (the shooter of an arrow), else the thing that touched us, else the kind of damage (lava, inFire, fall)
    private static String kindOf(DamageSource source) {
        Entity who = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
        if (who != null) return BuiltInRegistries.ENTITY_TYPE.getKey(who.getType()).getPath();
        return source.getMsgId();
    }

    // ---- the reading

    private static Reading read(AltoClef mod, LocalPlayer player, ClientLevel level, float hp) {
        boolean fireRes = player.hasEffect(MobEffects.FIRE_RESISTANCE);
        MobEffectInstance resistance = player.getEffect(MobEffects.RESISTANCE);
        // our damage a second: by the weapon a fight takes (or what is in the hand, where that hits harder), from the item's own
        // numbers. the client never hears of the attack damage a held item adds (the attribute is not synced; its attack speed
        // is), so the player's attribute said 1 a swing whatever the weapon: a sword read 1.6 a second where it does 9.6, and K
        // for one wither skeleton came to 13 to 17 s. measured 11 Nov 2026 over two days of drills: a fight begun on one in the
        // way is won 91 times in 100, one hit lost, while the meter read flee at 20 hp with risk 2.6 to 3.4
        double dps = weaponDps(player.getMainHandItem().getItem());
        net.minecraft.world.item.Item weapon = adris.altoclef.tasks.entity.AbstractKillEntityTask.bestWeapon(mod);
        if (weapon != null) dps = Math.max(dps, weaponDps(weapon));
        // (the forced drills: and the bow for a flyer out of reach)
        boolean forced = DangerForce.mode(Tuning.get("danger_force", 0)) != DangerForce.OFF;
        double bowDps = forced && adris.altoclef.tasks.entity.ForcedBowTask.canShoot(mod) ? BOW_DPS : 0;
        DangerMeter.Us us = new DangerMeter.Us(hp, dps, player.getArmorValue(), player.getAttributeValue(Attributes.ARMOR_TOUGHNESS),
                level.getDifficulty().getId(), resistance == null ? 0 : resistance.getAmplifier() + 1, fireRes, bowDps, readingBurn());
        // (and the full count: every hostile in sight or after us at want 1)
        List<DangerMeter.Mob> full = forced ? new ArrayList<>() : null;

        long now = level.getGameTime();
        MobReachability reach = mod.getEntityTracker().getMobReachability();
        List<DangerMeter.Mob> mobs = new ArrayList<>();
        // (each mob's entity, for the forced drills' threats)
        List<Mob> bodies = new ArrayList<>();
        Map<Integer, Double> afterNow = new HashMap<>();
        java.util.Set<Integer> inT = new java.util.HashSet<>();
        Map<Integer, Double> kills = new HashMap<>();
        Map<Integer, Double> share = new HashMap<>();
        // (S137 step 2: the mobs that want us, where they are, for the path search's mob field; and the ones that did lately)
        List<RiskField.Source> field = new ArrayList<>();
        // (risk_flee_goal) the task's own mobs that count in T, and whether the switch reads them at all
        boolean goalOn = goalOn();
        int own = 0;
        long linger = Math.round(Tuning.get("risk_mob_linger", LINGER) * 20);
        if (level != lingerLevel) {
            wanted = new HashMap<>();
            bitAt = new HashMap<>();
            lingerLevel = level;
        }
        wanted.values().removeIf(w -> now - w.tick() > linger || now < w.tick());
        bitAt.values().removeIf(at -> now - at > DangerMeter.BITE_KEEP || now < at);
        boolean biteOn = biteOn();
        java.util.Set<Integer> bitingNow = new java.util.HashSet<>();
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof Mob mob) || !mob.isAlive()) continue;
            double distance = mob.distanceTo(player);
            if (distance > SHOOTER_RANGE) continue;
            String kind = kindOf(mob, player);
            int size = mob instanceof AbstractCubeMob cube ? cube.getSize() : 1;
            MobThreat row = MobThreat.forMeter(kind, size);
            boolean shooter = row != null && row.shot() > 0;
            if (distance > MOB_RANGE && !(shooter && distance <= Math.min(row.range(), SHOOTER_RANGE))) continue;

            boolean hostileKind = mob instanceof Enemy;
            // (zp_pack_seen) an angry zombified piglin on its way counts before its first blow
            boolean afterUs = EntityHelper.isAngryAtPlayer(mod, mob) || PiglinPackWatch.after(level, player, mob);
            boolean calm = !afterUs && (mob instanceof Enderman || EntityHelper.isCalmNeutral(mod, mob));
            // only a pusher counts from a body that wants nothing: skip the rest of a calm one beyond the push range
            if (!afterUs && (calm || !hostileKind) && distance > DangerMeter.PUSH_RANGE) continue;
            double notice = row != null ? row.follow() : MOB_RANGE;
            boolean needSight = (shooter && distance <= row.range()) || (!afterUs && hostileKind && !calm && distance <= notice);
            boolean sees = needSight && LookHelper.seesPlayer(mob, player, Math.max(MOB_RANGE, Math.min(SHOOTER_RANGE, distance + 1)));
            // (risk_blaze_bite) a blaze in its bite follows us: its row chases (BlazeAttackGoal bites only with a line to us)
            if (biteOn && row != null && row.holds() && DangerMeter.bites(bitAt, mob.getId(), distance <= row.reach() && sees, now)) {
                row = MobThreat.biting(row);
                bitingNow.add(mob.getId());
                if (!biting.contains(mob.getId())) {
                    Debug.logInternal(String.format(java.util.Locale.ROOT, "risk: %s #%d in its bite %.1f off: it follows, priced as a chaser",
                            kind, mob.getId(), distance));
                }
            }
            double want = DangerMeter.wantsToHurt(afterUs, hostileKind, calm, sees, distance, notice);
            boolean way = row != null && row.flies() || reach.wayFor(mob, player, now);
            // (a paused task's exclusions count too: the rods task is paused exactly while a run has the wheel)
            boolean mine = goalOn && mod.getBehaviour().shouldExcludeFromMobDefense(mob);
            DangerMeter.Mob counted = new DangerMeter.Mob(kind, row, mob.getX() - player.getX(), mob.getY() - player.getY(), mob.getZ() - player.getZ(),
                    want, way, sees, mob.getHealth(), mine);
            mobs.add(counted);
            double hp3 = DangerMeter.damage3(counted, us, counted.distance());
            boolean hurts = hp3 > 0;
            if (hurts) share.put(mob.getId(), hp3);
            kills.put(mob.getId(), DangerMeter.killTime(counted, us, counted.distance(),
                    mob.getHealth() > 0 ? mob.getHealth() : row != null ? row.hp() : 20));
            if (hurts) inT.add(mob.getId());
            if (mine && hurts) own++;
            bodies.add(mob);
            if (full != null && (afterUs || (hostileKind && !calm))) {
                boolean seen = afterUs || (needSight ? sees
                        : LookHelper.seesPlayer(mob, player, Math.max(MOB_RANGE, Math.min(SHOOTER_RANGE, distance + 1))));
                if (seen) {
                    full.add(new DangerMeter.Mob(kind, row, mob.getX() - player.getX(), mob.getY() - player.getY(), mob.getZ() - player.getZ(),
                            1, way, needSight ? sees : seen, mob.getHealth()));
                }
            }
            if (want > 0) afterNow.put(mob.getId(), distance);
            if (want > 0 && row != null) {
                field.add(new RiskField.Source(mob.getId(), row, mob.getX(), mob.getY(), mob.getZ(), want, DangerMeter.scale(row, us), way));
                wanted.put(mob.getId(), new Wanted(now, want));
            } else if (row != null && wanted.get(mob.getId()) != null) {
                field.add(new RiskField.Source(mob.getId(), row, mob.getX(), mob.getY(), mob.getZ(), wanted.get(mob.getId()).want(),
                        DangerMeter.scale(row, us), way));
            }
        }
        pendingAfter = afterNow;
        biting = java.util.Set.copyOf(bitingNow);
        DangerShadow.counted = inT;
        killSeconds = kills;
        shares = share;
        // (the memory: a remembered mob out of the live field is where it is now while the client has it; dead, or gone
        // while the buddy is near its place, it is forgotten)
        java.util.Set<Integer> live = new java.util.HashSet<>();
        for (RiskField.Source s : field) live.add(s.id());
        for (RiskField.Source kept : RiskField.remembered()) {
            if (live.contains(kept.id())) continue;
            Entity e = level.getEntity(kept.id());
            if (e instanceof Mob mob && mob.isAlive()) {
                RiskField.moved(kept.id(), mob.getX(), mob.getY(), mob.getZ());
            } else if (e != null || player.distanceToSqr(kept.x(), kept.y(), kept.z()) <= GONE_RANGE * GONE_RANGE) {
                RiskField.forget(kept.id());
            }
        }
        RiskField.offer(now, level, fireRes, field);
        if (hitBy >= 0) {
            if (RiskField.remember(hitBy, now)) Debug.logInternal("risk memory: 1 more kept (a hit)");
            hitBy = -1;
        }
        List<Hazard> hazards = hazards(level, player);
        threats = forced ? threats(us, mobs, bodies, hazards) : List.of();
        // (the repair after smoke7, Tuning risk_far_push, on under risk_flee: a push off a rim from past 3 blocks counts)
        boolean far = farPushOn();
        Reading reading = DangerMeter.read(us, mobs, hazards, false, far);
        goalOwn = own;
        goalReading = reading;
        if (own > 0) {
            // (the next piece of the job, by the weapon the fight would take as every mob is now)
            goalReading = DangerMeter.read(us, mobs, hazards, true, far);
        }
        if (forced) {
            Reading all = DangerMeter.read(us, full, hazards);
            StringBuilder counted = new StringBuilder();
            int n = 0;
            for (DangerMeter.Mob m : mobs) {
                if (DangerMeter.damage3(m, us, m.distance()) <= 0) continue;
                n++;
                if (counted.length() > 0) counted.append(", ");
                counted.append(m.kind()).append(' ').append(DangerMeter.num(m.distance())).append(" w").append(m.want() == 1 ? "1" : DangerMeter.num(m.want()));
            }
            detail = new Detail(dps, bowDps, n, counted.toString(), all.risk(), all.t());
        } else {
            detail = null;
        }
        return reading;
    }

    // each mob's share as DangerMeter.read counts it (T, and push before read's cap at our hp), with its entity
    private static List<DangerForce.Threat> threats(DangerMeter.Us us, List<DangerMeter.Mob> mobs, List<Mob> bodies, List<Hazard> hazards) {
        List<DangerForce.Threat> out = new ArrayList<>();
        for (int i = 0; i < mobs.size(); i++) {
            DangerMeter.Mob m = mobs.get(i);
            double distance = m.distance();
            double t = DangerMeter.damage3(m, us, distance);
            double push = DangerMeter.pushRisk(m, us, distance, hazards);
            if (t <= 0 && push <= 0) continue;
            Mob body = bodies.get(i);
            out.add(new DangerForce.Threat(body.getId(), m.kind(), body.getX(), body.getY(), body.getZ(), t, push));
        }
        return out;
    }

    // ---- progress: a kill or a rod since the last sample (hp and T are the meter's own)

    private static Map<Integer, Double> pendingAfter = new HashMap<>();
    // the world the lingering mobs are of
    private static Object lingerLevel;

    private static boolean progress(ClientLevel level, LocalPlayer player) {
        boolean kill = false;
        for (Map.Entry<Integer, Double> was : after.entrySet()) {
            if (pendingAfter.containsKey(was.getKey())) continue;
            Entity e = level.getEntity(was.getKey());
            if ((e instanceof LivingEntity living && living.isDeadOrDying()) || (e == null && was.getValue() <= KILL_GONE)) {
                kill = true;
                break;
            }
        }
        after = pendingAfter;
        int rods = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.BLAZE_ROD)) rods += stack.getCount();
        }
        boolean rod = lastRods >= 0 && rods > lastRods;
        lastRods = rods;
        return kill || rod;
    }

    // a fire or soul fire block in the buddy's box: the server lights the buddy for 8 s while in one
    private static boolean inFire(ClientLevel level, LocalPlayer player) {
        net.minecraft.world.phys.AABB box = player.getBoundingBox().deflate(1.0E-3);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            if (level.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.BaseFireBlock) return true;
        }
        return false;
    }

    // ---- hazards: a block scan round the feet, cached per block position

    private static List<Hazard> hazards(ClientLevel level, LocalPlayer player) {
        BlockPos feet = player.blockPosition();
        if (feet.asLong() != spotsAt || tick - spotsTick >= RESCAN_TICKS) {
            spots = scan(level, feet);
            spotsAt = feet.asLong();
            spotsTick = tick;
        }
        List<Hazard> out = new ArrayList<>(spots.size());
        for (Spot s : spots) {
            out.add(new Hazard(s.kind(), s.x() + 0.5 - player.getX(), s.y() + 0.5 - player.getY(), s.z() + 0.5 - player.getZ(), s.fall()));
        }
        return out;
    }

    private static List<Spot> scan(ClientLevel level, BlockPos feet) {
        List<Spot> out = new ArrayList<>();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -SCAN; dx <= SCAN; dx++) {
            for (int dz = -SCAN; dz <= SCAN; dz++) {
                if (dx * dx + dz * dz > (SCAN + 0.5) * (SCAN + 0.5)) continue;
                int x = feet.getX() + dx;
                int z = feet.getZ() + dz;
                for (int dy = -1; dy <= 2; dy++) {
                    String kind = hazardKind(level.getBlockState(at.set(x, feet.getY() + dy, z)));
                    // (a server's anti-xray sends magma for blocks hidden in the rock: one counts only with an open face)
                    if ("magma_block".equals(kind) && !openFace(level, x, feet.getY() + dy, z)) continue;
                    if (kind != null) out.add(new Spot(kind, x, feet.getY() + dy, z, 0));
                }
                if (dx == 0 && dz == 0) continue;
                double fall = drop(level, at, x, feet.getY(), z);
                if (fall != 0) out.add(new Spot("drop", x, feet.getY(), z, fall));
            }
        }
        return out;
    }

    // an open cell at our feet with nothing under it: the blocks down to the first floor (MIN_DROP and up), LAVA_DROP when lava
    // comes first, LETHAL_DROP when nothing comes within DROP_DEPTH; 0 for no edge (a floor near, or water to land in)
    private static double drop(ClientLevel level, BlockPos.MutableBlockPos at, int x, int y, int z) {
        if (!open(level, at.set(x, y, z)) || !open(level, at.set(x, y - 1, z))) return 0;
        for (int depth = 2; depth <= DROP_DEPTH; depth++) {
            BlockState state = level.getBlockState(at.set(x, y - depth, z));
            if (state.getFluidState().is(FluidTags.LAVA)) return DangerMeter.LAVA_DROP;
            if (state.getFluidState().is(FluidTags.WATER)) return 0;
            if (!state.getCollisionShape(level, at).isEmpty()) {
                int fallen = depth - 1;
                return fallen >= MIN_DROP ? fallen : 0;
            }
        }
        return DangerMeter.LETHAL_DROP;
    }

    // air or a fluid on one of the six faces of x y z
    private static boolean openFace(ClientLevel level, int x, int y, int z) {
        BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
        for (int[] d : FACES) {
            BlockState state = level.getBlockState(n.set(x + d[0], y + d[1], z + d[2]));
            if (state.isAir() || !state.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    private static final int[][] FACES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private static boolean open(ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && !state.getFluidState().is(FluidTags.LAVA);
    }

    private static String hazardKind(BlockState state) {
        if (state.getFluidState().is(FluidTags.LAVA)) return "lava";
        if (state.is(Blocks.MAGMA_BLOCK)) return "magma_block";
        if (state.is(Blocks.FIRE)) return "fire";
        if (state.is(Blocks.SOUL_FIRE)) return "soul_fire";
        if (state.is(Blocks.CAMPFIRE)) return state.getValue(CampfireBlock.LIT) ? "campfire" : null;
        if (state.is(Blocks.SOUL_CAMPFIRE)) return state.getValue(CampfireBlock.LIT) ? "soul_campfire" : null;
        if (state.is(Blocks.WITHER_ROSE)) return "wither_rose";
        if (state.is(Blocks.CACTUS)) return "cactus";
        if (state.is(Blocks.SWEET_BERRY_BUSH)) return "sweet_berry_bush";
        if (state.is(Blocks.POWDER_SNOW)) return "powder_snow";
        return null;
    }
}
