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
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.level.block.state.BlockState;

// the game's side of PiglinPack: the zombified piglins about, once a tick for whoever asks first (the danger meter or the fight's brain)
public final class PiglinPackWatch {

    // ZombifiedPiglin's own name for the speed it gains while angry
    private static final Identifier ATTACKING = Identifier.withDefaultNamespace("attacking");
    // looked at a little past PiglinPack.RANGE, so one that walks in has its second behind it
    private static final double LOOK = 24;

    private static final PiglinPack watch = new PiglinPack();
    private static ClientLevel level;
    private static long at = Long.MIN_VALUE;
    private static double cx, cz;

    private PiglinPackWatch() {
    }

    private static void look(ClientLevel world, LocalPlayer player) {
        long now = world.getGameTime();
        if (world == level && now == at) return;
        if (world != level) watch.clear();
        level = world;
        at = now;
        List<PiglinPack.Seen> seen = new ArrayList<>();
        for (Entity e : world.entitiesForRendering()) {
            if (!(e instanceof ZombifiedPiglin z) || !z.isAlive()) continue;
            double distance = z.distanceTo(player);
            if (distance > LOOK) continue;
            seen.add(new PiglinPack.Seen(z.getId(), z.getX(), z.getY(), z.getZ(), distance, angry(z)));
        }
        watch.tick(now, seen, player.getX(), player.getY(), player.getZ());
        int n = 0;
        cx = cz = 0;
        for (PiglinPack.Seen s : seen) {
            if (!watch.after().contains(s.id())) continue;
            cx += s.x();
            cz += s.z();
            n++;
        }
        if (n > 0) {
            cx /= n;
            cz /= n;
        }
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

    // what the fight's machine is told this tick, whatever the switches say
    public static PiglinPack.Facts facts(ClientLevel world, LocalPlayer player) {
        look(world, player);
        if (watch.after().isEmpty()) return PiglinPack.Facts.NONE;
        boolean pack = watch.isPack();
        boolean way = pack && FleeWay.find((x, y, z) -> cell(world, x, y, z), player.getX(), player.getBlockY(), player.getZ(), cx, cz)
                .best().blocks() >= PiglinPack.WAY;
        return new PiglinPack.Facts(pack ? Set.copyOf(watch.after()) : Set.of(), watch.nearest(), way);
    }

    public static int count() {
        return watch.after().size();
    }

    private static FleeWay.Cell cell(ClientLevel world, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!world.hasChunkAt(pos)) return FleeWay.Cell.UNLOADED;
        BlockState state = world.getBlockState(pos);
        if (state.getFluidState().is(FluidTags.LAVA)) return FleeWay.Cell.LAVA;
        if (!state.getCollisionShape(world, pos).isEmpty()) return FleeWay.Cell.SOLID;
        if (state.getFluidState().is(FluidTags.WATER)) return FleeWay.Cell.WATER;
        return FleeWay.Cell.OPEN;
    }
}
