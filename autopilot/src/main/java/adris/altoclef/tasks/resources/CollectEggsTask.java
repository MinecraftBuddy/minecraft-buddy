package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.entity.DoToClosestEntityTask;
import adris.altoclef.tasks.movement.DefaultGoToDimensionTask;
import adris.altoclef.tasks.movement.GetToEntityTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import baritone.api.utils.Dimension;
import adris.altoclef.util.helpers.EggKinds;
import adris.altoclef.util.helpers.WorldHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.Arrays;

/**
 * Waits by chickens for their eggs. In 26.3 a chicken's variant decides the egg it lays (the loot table
 * gameplay/chicken_lay): temperate lays egg, warm (desert, savanna, jungle, badlands) brown_egg, cold (snowy biomes)
 * blue_egg, and a baby lays none. The wait is by an adult chicken that lays one of the eggs asked for: an order of egg
 * passes warm and cold chickens by and goes on looking. A recipe that takes #minecraft:eggs (cake, pumpkin pie) asks for all
 * three (the catalogue's "eggs"), so any adult chicken will do. (21 Dec 2026: a pumpkin pie order stood 20 minutes by three
 * savanna chickens whose brown eggs the old task did not take.)
 */
public class CollectEggsTask extends ResourceTask {

    public static final Item[] ALL_EGGS = new Item[]{Items.EGG, Items.BROWN_EGG, Items.BLUE_EGG};

    private final int _count;
    private final Item[] _eggs;

    private final DoToClosestEntityTask _waitNearChickens;

    private AltoClef _mod;

    public CollectEggsTask(int targetCount) {
        this(new Item[]{Items.EGG}, targetCount);
    }

    public CollectEggsTask(Item[] eggs, int targetCount) {
        super(new ItemTarget(eggs, targetCount));
        _count = targetCount;
        _eggs = eggs;
        _waitNearChickens = new DoToClosestEntityTask(chicken -> new GetToEntityTask(chicken, 5), this::laysOneAskedFor, Chicken.class);
    }

    private boolean laysOneAskedFor(Entity e) {
        if (!(e instanceof Chicken chicken) || chicken.isBaby()) return false;
        String path = chicken.getVariant().unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        String[] ids = Arrays.stream(_eggs).map(i -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i).getPath())
                .toArray(String[]::new);
        return EggKinds.lays(path, ids);
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        _mod = mod;
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        // Wrong dimension check.
        if (_waitNearChickens.wasWandering() && WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) {
            setDebugState("Going to right dimension.");
            return new DefaultGoToDimensionTask(Dimension.OVERWORLD);
        }
        // Just wait around chickens.
        setDebugState("Waiting around chickens. Yes.");
        return _waitNearChickens;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {

    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CollectEggsTask t && Arrays.equals(t._eggs, _eggs);
    }

    @Override
    protected String toHudString() {
        return "Waiting for Chicken eggs";
    }

    @Override
    protected String toDebugStringName() {
        return "Collecting " + _count + " eggs.";
    }
}
