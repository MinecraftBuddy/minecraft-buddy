package adris.altoclef.util.helpers;

// (Tuning corner_bite, a fix of 21 Dec 2026, on) a creeper held with the shield up (CreeperStep's CORNERED) while another mob in
// arm's reach bites: the shield faced the creeper and nothing hit back. in realfort-mobs19 run 17 the held creeper stood 2 blocks
// off behind a placed block and never lit in 37 s; the hold restarted at its 50-tick cap thirteen times, a zombie at 1 block bit
// from the side 36 times through full diamond, 19.3 to 0, and no swing went out after the hold began. so while the held creeper
// is unlit with little charge, a mob in reach that bit lately gets the hands (the aura's fight: its shield and its swing), and the
// creeper's shield comes back the tick it lights again. a relight from at most MAX_SWELL leaves 20 of its 30 fuse ticks, and the
// shield needs 5 to block, a few more for the turn
public final class CornerBite {
    // the swell (0 to 1) of the held creeper this or less: the fuse left on a relight is long enough to turn and raise the shield
    public static final float MAX_SWELL = 0.34f;
    // a bite this many ticks ago still counts: a zombie swings once in 20, and its hurt flash lasts 10
    public static final long BITE_TICKS = 30;

    private CornerBite() {
    }

    public static boolean on() {
        return Tuning.get("corner_bite", 1) > 0;
    }

    // the hands go to the biter: cornered behind the shield, the creeper unlit and low on charge, the biter in reach, and its bite
    // recent (sinceBite in game ticks, negative for none)
    public static boolean handsOn(boolean cornered, boolean creeperLit, float swell, boolean biterInReach, long sinceBite) {
        if (!cornered || creeperLit || swell > MAX_SWELL || !biterInReach) return false;
        return sinceBite >= 0 && sinceBite <= BITE_TICKS;
    }
}
