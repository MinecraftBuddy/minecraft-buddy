package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.Task;
import java.util.Optional;
import java.util.Set;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;

public class ShearSheepTask extends AbstractDoToEntityTask {

    // the colours of sheep to shear
    private final Set<DyeColor> _colors;

    public ShearSheepTask(Set<DyeColor> colors) {
        super(0, -1, -1);
        _colors = colors;
    }

    @Override
    protected boolean isSubEqual(AbstractDoToEntityTask other) {
        return other instanceof ShearSheepTask task && task._colors.equals(_colors);
    }

    @Override
    protected Task onEntityInteract(AltoClef mod, Entity entity) {
        if (!mod.getItemStorage().hasItem(Items.SHEARS)) {
            Debug.logWarning("Failed to shear sheep because you have no shears.");
            return null;
        }
        if (mod.getSlotHandler().forceEquipItem(Items.SHEARS)) {
            mod.getController().interact(mod.getPlayer(), entity, new EntityHitResult(entity), InteractionHand.MAIN_HAND);
        }


        return null;
    }

    @Override
    protected Optional<Entity> getEntityTarget(AltoClef mod) {
        return mod.getEntityTracker().getClosestEntity(mod.getPlayer().position(), e -> readyToShear(e, _colors), Sheep.class);
    }

    // shared with CollectWoolTask, so it never picks us for a flock with nothing to shear and the two cannot drift apart
    // (21 Dec 2026, a fix) of the colours asked for alone: an order for one colour sheared any sheep in view
    public static boolean readyToShear(Entity entity, Set<DyeColor> colors) {
        return entity instanceof Sheep sheep && sheep.readyForShearing() && !sheep.isSheared() && colors.contains(sheep.getColor())
                && !kept(sheep);
    }

    // (24 Dec 2026, a fix, with the shears packed for an order of wool) a sheep somebody keeps, as every hunt leaves it alone
    // (PreyScan): the way to a penned one goes through its fence; nor one on the base's own ground
    public static boolean kept(Sheep sheep) {
        if (adris.altoclef.tasks.resources.PreyScan.keptAnimal(sheep)) return true;
        adris.altoclef.util.helpers.BaseGuard.Box base = adris.altoclef.util.helpers.BaseGuard.box();
        net.minecraft.core.BlockPos at = sheep.blockPosition();
        return base != null && (base.contains(at.getX(), at.getY(), at.getZ()) || base.inGrounds(at.getX(), at.getY(), at.getZ()));
    }

    @Override
    protected String toHudString() {
        return "Shearing a Sheep";
    }

    @Override
    protected String toDebugString() {
        return "Shearing Sheep";
    }
}
