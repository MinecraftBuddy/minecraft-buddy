package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Snowballs: a layer of snow or a block of it gives them to a shovel alone, and nothing at all to the bare hand. */
public class CollectSnowballTask extends MineAndCollectTask {

    public CollectSnowballTask(int count) {
        super(new ItemTarget(Items.SNOWBALL, count), new Block[]{Blocks.SNOW, Blocks.SNOW_BLOCK}, MiningRequirement.HAND);
    }

    static boolean hasShovel(AltoClef mod) {
        var inventory = mod.getPlayer().getInventory();
        for (int i = 0; i < 36; i++) {
            if (inventory.getItem(i).is(ItemTags.SHOVELS)) return true;
        }
        return false;
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        if (!hasShovel(mod)) {
            setDebugState("A shovel for the snow");
            return TaskCatalogue.getItemTask("wooden_shovel", 1);
        }
        return super.onResourceTick(mod);
    }
}
