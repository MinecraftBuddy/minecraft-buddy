package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.level.block.state.BlockState;

// the game's side of PiglinPack: the zombified piglins about, once a tick for whoever asks first (the danger meter or the fight's brain)
public final class PiglinPackWatch {

    // ZombifiedPiglin's own name for the speed it gains while angry
    private static final Identifier ATTACKING = Identifier.withDefaultNamespace("attacking");
    // looked at past PiglinPack.RANGE, so one that walks in has its second behind it, and one known is not forgotten while it is angry
    private static final double LOOK = PiglinPack.KEEP;

    private static final PiglinPack watch = new PiglinPack();
    private static ClientLevel level;
    private static long at = Long.MIN_VALUE;
    // where the ones after the buddy stand, {x, z}
    private static List<double[]> pack = List.of();
    // and the ones of a pack themselves, for a run to steer clear of
    private static List<Mob> packMobs = List.of();
    private static final PiglinPack.Stand stand = new PiglinPack.Stand();
    // the way out as last looked for: the flood is not done every tick
    private static PackWayOut.Answer way = PackWayOut.Answer.SHUT;
    private static long wayAt = Long.MIN_VALUE;
    private static final int WAY_EVERY = 4;
    // the calm ones about when it was looked for, and the way out with them as part of the pack
    private static int calm;
    private static PackWayOut.Answer wayPastCalm = PackWayOut.Answer.SHUT;

    // the feet of a known pack, near or not, {x, y, z}: replaced whole, a search may be set up between two ticks
    private static volatile List<double[]> knownFeet = List.of();
    private static List<PiglinPack.Seen> seenNow = List.of();
    private static long pricedNoted = Long.MIN_VALUE;
    private static volatile long refusedAt = Long.MIN_VALUE;
    // the last tick the buddy was led back over its trail from a pack (PackAway)
    private static long walkAt = Long.MIN_VALUE;

    private PiglinPackWatch() {
    }

    private static void look(ClientLevel world, LocalPlayer player) {
        long now = world.getGameTime();
        if (world == level && now == at) return;
        if (world != level) {
            watch.clear();
            stand.clear();
            wayAt = Long.MIN_VALUE;
            walkAt = Long.MIN_VALUE;
            seenNow = List.of();
            pricedNoted = Long.MIN_VALUE;
            refusedAt = Long.MIN_VALUE;
            knownFeet = List.of();
        }
        level = world;
        at = now;
        List<PiglinPack.Seen> seen = new ArrayList<>();
        List<Mob> mobs = new ArrayList<>();
        for (Entity e : world.entitiesForRendering()) {
            if (!(e instanceof ZombifiedPiglin z) || !z.isAlive()) continue;
            double distance = z.distanceTo(player);
            if (distance > LOOK) continue;
            mobs.add(z);
            seen.add(new PiglinPack.Seen(z.getId(), z.getX(), z.getY(), z.getZ(), distance, angry(z)));
        }
        seenNow = seen;
        watch.tick(now, seen, player.getX(), player.getY(), player.getZ());
        List<double[]> about = new ArrayList<>();
        for (PiglinPack.Seen s : seen) {
            if (watch.after().contains(s.id())) about.add(new double[]{s.x(), s.z()});
        }
        pack = about;
        knownFeet = watch.known() < PiglinPack.PACK ? List.of()
                : seen.stream().filter(s -> watch.knows(s.id())).map(s -> new double[]{s.x(), s.y(), s.z()}).toList();
        packMobs = watch.isPack() ? mobs.stream().filter(m -> watch.after().contains(m.getId())).toList() : List.of();
    }

    private static boolean angry(ZombifiedPiglin z) {
        AttributeInstance speed = z.getAttribute(Attributes.MOVEMENT_SPEED);
        return speed != null && speed.hasModifier(ATTACKING);
    }

    // (zp_pack_seen) this one is angry and on its way to the buddy
    public static boolean after(ClientLevel world, LocalPlayer player, Entity mob) {
        if (!(mob instanceof ZombifiedPiglin) || Tuning.get(PiglinPack.SEEN, 0) <= 0) return false;
        look(world, player);
        return watch.after().contains(mob.getId());
    }

    // (zp_pack_seen) the pack on its way, none under three: no foes before their first blow, but no run goes through them
    public static List<Mob> pack(ClientLevel world, LocalPlayer player) {
        if (Tuning.get(PiglinPack.SEEN, 0) <= 0) return List.of();
        look(world, player);
        return packMobs;
    }

    // (zp_pack_blade) the target and this one are angry zombified piglins both, or a pack is on the buddy (then a calm one among them is no
    // reason either: proef5 run 4 had the pickaxe back for its last six seconds): one fight, so no bystander that keeps the sword down.
    // counted as calm till their own first blow, they had the buddy swing a pickaxe through 30 of 32 frames of its last fight
    // whatever the target is, one after the buddy is none either: with a blaze for a target two of them at 0.8 kept the pickaxe out for
    // six seconds, 20 to 12 hp (proef6 run 5)
    public static boolean oneFight(Entity target, Entity mob) {
        if (Tuning.get(PiglinPack.BLADE, 0) <= 0) return false;
        // (a calm piglin, neutral for the gold the buddy wears, is no reason either with a pack within PiglinPack.BLADE_NEAR: sixteen seconds of
        // pickaxe, 5 hp a hit and no sweep, among four to six of them, realfort-onthouden-proef r19, 27 Dec 2026)
        if (mob instanceof net.minecraft.world.entity.monster.piglin.Piglin) return PiglinPack.bladeAmong(watch.isPack(), watch.nearest());
        if (!(mob instanceof ZombifiedPiglin m)) return false;
        if (watch.after().contains(m.getId()) && angry(m)) return true;
        return target instanceof ZombifiedPiglin t && (watch.isPack() || angry(t) && angry(m));
    }

    // (zp_pack_stand) the feet stay where they are in this fight
    public static boolean standFast(ClientLevel world, LocalPlayer player, Entity target) {
        if (!(target instanceof ZombifiedPiglin) || Tuning.get(PiglinPack.STAND, 0) <= 0) return false;
        look(world, player);
        return stand.hold(at, watch.isPack(), watch.nearest(), walls(world, player));
    }

    private static int walls(ClientLevel world, LocalPlayer player) {
        int n = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                int x = player.getBlockX() + dx, z = player.getBlockZ() + dz;
                if (cell(world, x, player.getBlockY(), z) == FleeWay.Cell.SOLID || cell(world, x, player.getBlockY() + 1, z) == FleeWay.Cell.SOLID) n++;
            }
        }
        return n;
    }

    // what the fight's machine is told this tick, whatever the switches say
    public static PiglinPack.Facts facts(ClientLevel world, LocalPlayer player) {
        look(world, player);
        if (watch.after().isEmpty()) return PiglinPack.Facts.NONE;
        if (!watch.isPack()) return new PiglinPack.Facts(Set.of(), watch.nearest(), PackWayOut.Answer.SHUT, watch.nearestId());
        // (standing on nothing yet, in a jump or thrown: the answer from the ground stays)
        if (wayAt == Long.MIN_VALUE || at < wayAt || at - wayAt >= WAY_EVERY && player.onGround()) {
            wayAt = at;
            FleeWay.Cells cells = (x, y, z) -> cell(world, x, y, z);
            way = PackWayOut.find(cells, player.getBlockX(), player.getBlockY(), player.getBlockZ(), pack);
            List<double[]> all = new ArrayList<>(pack);
            for (PiglinPack.Seen s : seenNow) {
                if (!watch.after().contains(s.id()) && Math.abs(s.y() - player.getY()) <= PiglinPack.CALLED_DY) all.add(new double[]{s.x(), s.z()});
            }
            calm = all.size() - pack.size();
            wayPastCalm = calm == 0 || way != PackWayOut.Answer.OPEN ? way
                    : PackWayOut.find(cells, player.getBlockX(), player.getBlockY(), player.getBlockZ(), all);
            if (Tuning.get(PiglinPack.OTHERS, 0) > 0) way = wayPastCalm;
        }
        return new PiglinPack.Facts(Set.copyOf(watch.after()), watch.nearest(), way, watch.nearestId());
    }

    // (zp_pack_away) a pack known after the buddy is still angry within PiglinPack.KEEP, near or not
    public static boolean packKnown(ClientLevel world, LocalPlayer player) {
        look(world, player);
        return watch.known() >= PiglinPack.PACK;
    }

    // (zp_pack_price) where the known pack stands, for the price of a path; none with the switch off or not looked at for a second
    public static List<double[]> priced() {
        List<double[]> feet = knownFeet;
        ClientLevel world = net.minecraft.client.Minecraft.getInstance().level;
        if (feet.isEmpty() || world == null || world != level || Tuning.get(PiglinPack.PRICE, 0) <= 0) return List.of();
        long now = world.getGameTime();
        if (now < at || now - at > 20) return List.of();
        if (pricedNoted == Long.MIN_VALUE || now - pricedNoted >= 200) {
            pricedNoted = now;
            adris.altoclef.Debug.logInternal("pack price: a path is priced round " + feet.size() + " angry zombified piglins (zp_pack_price)");
        }
        return feet;
    }

    // where the known pack stands, whatever the switches say
    public static List<double[]> knownFeet() {
        return knownFeet;
    }

    // (zp_pack_no_descent) a way down to them was refused just now
    public static void refused(ClientLevel world) {
        refusedAt = world.getGameTime();
    }

    public static double priceFactor() {
        long since = refusedAt;
        return since != Long.MIN_VALUE && at >= since && at - since <= PiglinPack.REFUSED_TICKS ? PiglinPack.REFUSED_FACTOR : PiglinPack.PRICE_FACTOR;
    }

    // (zp_pack_guard, zp_pack_next) a pack for the guard: three, or what is left of three
    public static boolean guarded(ClientLevel world, LocalPlayer player) {
        look(world, player);
        return watch.guarded(Tuning.get(PiglinPack.NEXT, 0) > 0);
    }

    // (zp_pack_next) the one to fight on with, -1 for none
    public static int next(ClientLevel world, LocalPlayer player) {
        look(world, player);
        return watch.next(seenNow, id -> world.getEntity(id) instanceof Mob m && m.isAlive() && m.hasLineOfSight(player));
    }

    public static void walked(ClientLevel world) {
        walkAt = world.getGameTime();
    }

    // (zp_pack_away) a walk back over the trail is under way
    public static boolean walking(ClientLevel world) {
        long now = world.getGameTime();
        return walkAt != Long.MIN_VALUE && now >= walkAt && now - walkAt <= 2;
    }

    // (zp_pack_trail_clear) the feet of those in view that are not after the buddy, at a height the pack's call reaches
    public static List<double[]> others(LocalPlayer player) {
        List<double[]> feet = new ArrayList<>();
        for (PiglinPack.Seen s : seenNow) {
            if (!watch.after().contains(s.id()) && Math.abs(s.y() - player.getY()) <= PiglinPack.CALLED_DY) feet.add(new double[]{s.x(), s.y(), s.z()});
        }
        return feet;
    }

    // (for the pack's first line) how many calm ones are about, and the way out that wins from them too
    public static String calmLine() {
        return calm + " calm about, way past them " + wayPastCalm.word();
    }

    // the ones after the buddy, none under a pack, and how much nearer the nearest came
    public static int packCount() {
        return watch.isPack() ? watch.after().size() : 0;
    }

    public static double closing() {
        return watch.nearestClosing();
    }

    public static int count() {
        return watch.after().size();
    }

    public static double nearest() {
        return watch.nearest();
    }

    // (zp_pack_pillar) every one after the buddy, a pack or not
    public static List<Mob> afterMobs(ClientLevel world, LocalPlayer player) {
        look(world, player);
        List<Mob> out = new ArrayList<>();
        for (int id : watch.after()) if (world.getEntity(id) instanceof Mob m && m.isAlive()) out.add(m);
        return out;
    }

    // (zp_pack_notch) how many are after the buddy this near
    public static int within(ClientLevel world, LocalPlayer player) {
        look(world, player);
        int n = 0;
        for (PiglinPack.Seen s : seenNow) if (s.distance() <= PackNotch.STAY && watch.after().contains(s.id())) n++;
        return n;
    }

    private static FleeWay.Cell cell(ClientLevel world, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!world.hasChunkAt(pos)) return FleeWay.Cell.UNLOADED;
        BlockState state = world.getBlockState(pos);
        if (state.getFluidState().is(FluidTags.LAVA)) return FleeWay.Cell.LAVA;
        // (a way out through a fire is none: UNLOADED is where the flood stops)
        if (state.getBlock() instanceof net.minecraft.world.level.block.BaseFireBlock) return FleeWay.Cell.UNLOADED;
        if (!state.getCollisionShape(world, pos).isEmpty()) return FleeWay.Cell.SOLID;
        if (state.getFluidState().is(FluidTags.WATER)) return FleeWay.Cell.WATER;
        return FleeWay.Cell.OPEN;
    }
}
