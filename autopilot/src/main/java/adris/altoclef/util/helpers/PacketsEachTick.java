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
//
// (Tuning ticks_apart, on; 17 Dec 2026) that holds only with time between the two ticks: the second ran some milliseconds after
// the first, and a motion the server sent later than that still came with the next frame, after both (a third of the knocks of
// the smoke realfort-pakket-proef, one of them flagged). With fewer than twenty frames a second the second tick of a frame
// waits until it is due, some 45 ms after the first, time the frame limit would have waited out at the frame's end. The ticks,
// and the moves and clicks they send, are then as far apart as a player's.
public final class PacketsEachTick {
    public static final String SWITCH = "packets_each_tick";
    public static final String APART = "ticks_apart";

    // frames a second from which each tick has a frame of its own: no wait there, a player would see it as a stutter
    static final int OWN_FRAME_FPS = 20;
    // the part of a tick's time the second one waits: short of the whole, so the frame ends in time for the next
    static final double PART = 0.9;
    // a frame that began more ticks than this after the one before catches up, without a wait
    static final double CATCH_UP_TICKS = 2.8;

    private static boolean taking;
    private static long frameAt;
    private static long frameGap = Long.MAX_VALUE;
    private static long firstTickAt;
    private static int ticks;

    private PacketsEachTick() {
    }

    /** (MixinMinecraft, the main thread) at the start of each frame */
    public static void frame() {
        long now = System.nanoTime();
        frameGap = now - frameAt;
        frameAt = now;
        ticks = 0;
    }

    /** (MixinMinecraft, the main thread) ahead of each client tick of a frame */
    public static void beforeTick(Minecraft mc) {
        if (++ticks == 1) {
            firstTickAt = System.nanoTime();
        } else if (ticks == 2 && mc.level != null && Tuning.get(APART, 0) > 0) {
            double perTick = mc.level.tickRateManager().millisecondsPerTick();
            long wait = waitMillis(mc.gameRenderer.gameRenderState().framerateLimit, frameGap / 1e6, (System.nanoTime() - firstTickAt) / 1e6, perTick);
            if (wait > 0) {
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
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

    // milliseconds the second tick of a frame still waits: fps the frame limit, gap since the frame before and sinceFirst since
    // this frame's first tick began in milliseconds, perTick a tick's
    static long waitMillis(int fps, double gap, double sinceFirst, double perTick) {
        if (fps >= OWN_FRAME_FPS || gap > CATCH_UP_TICKS * perTick) {
            return 0;
        }
        return Math.max(0, Math.round(PART * perTick - sinceFirst));
    }

    /** whether the packet being handled now came in after the frame's own packets: without this it waited for the next frame */
    public static boolean taking() {
        return taking;
    }
}
