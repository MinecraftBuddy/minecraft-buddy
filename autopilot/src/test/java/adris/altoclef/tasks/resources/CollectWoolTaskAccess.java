package adris.altoclef.tasks.resources;

import net.minecraft.world.item.DyeColor;

// the catalogue's tests ask which wool is dyed
public class CollectWoolTaskAccess {
    public static boolean dyed(DyeColor colour) {
        return CollectWoolTask.dyeForWool(colour);
    }
}
