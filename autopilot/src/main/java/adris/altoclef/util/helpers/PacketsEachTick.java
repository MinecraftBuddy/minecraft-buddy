package adris.altoclef.util.helpers;

import net.minecraft.client.Minecraft;

// (Tuning packets_each_tick, on; a fault fix of 17 Dec 2026, steering 243) the packets that wait are handled before every tick,
// not once a frame. The game empties its packet queue at the start of a frame and then runs the ticks that are due: one at
// twenty frames a second, so each tick follows the packets before it, but two in a row at ten frames (maxFps 10, the rig's and
// the buddy image's setting). An anti-cheat sends a ping just ahead of a knock's motion and takes the answer as "the motion is
// in". When the frame's queue ended between the two, the ping was answered and both ticks moved without the knock, which came
// only with the next frame: Vulcan's Velocity A (tick1 0, tick2 0), 95 flags in 1337 game hours since 10 Dec; by the knock
// probe 4 flags in 807 knocks whose motion came a frame after the hurt, none in 1338 others. Handled before each tick, the
// motion reaches the second tick at the latest, as it does at twenty frames.
public final class PacketsEachTick {
    public static final String SWITCH = "packets_each_tick";

    private static boolean taking;

    private PacketsEachTick() {
    }

    /** (MixinMinecraft, the main thread) ahead of each client tick of a frame */
    public static void beforeTick(Minecraft mc) {
        if (Tuning.get(SWITCH, 0) <= 0) {
            return;
        }
        taking = true;
        try {
            mc.packetProcessor().processQueuedPackets();
        } finally {
            taking = false;
        }
    }

    /** whether the packet being handled now came in after the frame's own packets: without this it waited for the next frame */
    public static boolean taking() {
        return taking;
    }
}
