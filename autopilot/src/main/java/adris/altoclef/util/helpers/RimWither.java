package adris.altoclef.util.helpers;

// (Tuning rim_wither_run, off: a test of 19 Dec 2026) the run's rim guard and a wither skeleton. The guard (CombatRules.rimRunFoe,
// RimHold) was made for cubes and piglins whose shove ends in the lava: the shield up on that one foe, the path paused, no
// swing, for 60 ticks. A wither skeleton that had landed a blow got it too, and a run from two or three of them stood still
// while the others came round the shield: in 85 recorded runs the ones that ended caught spent 53% of their time under 3 blocks
// a second, the others 18%. A wither skeleton walks 4 blocks a second, a sprint is 5.6, so a run that goes on gets away.
// With the key on the run goes on, but for a blow whose own knock line leaves the rim with nobody behind the shield: of 79
// first blows on a rim 12 ended in lava, a fall or worse. Then the shield is up for that one blow (WitherTurnHold: till its
// swing, 25 ticks at most) and the run goes on, with no second stand for REST ticks.
public final class RimWither {
    // after a stand the run has this long to get out of reach before the next one
    public static final int REST = 40;

    private RimWither() {
    }

    public static boolean on() {
        return Tuning.get("rim_wither_run", 0) > 0;
    }

    // why the run does not stand for this wither skeleton, null when it does. distance: centre to centre on the flat; dy: how high
    // over us; knockOver: the line from it through us leaves the rim (LavaShore.backUnsafe); behind: another melee foe in reach
    // behind the shield's line; sinceStand: ticks since the last stand ended
    public static String whyNot(double distance, double dy, float hp, boolean shield, boolean knockOver, boolean behind, long sinceStand) {
        if (distance > WitherTurnHold.REACH) return "out of reach";
        if (Math.abs(dy) > WitherTurnHold.FLOOR) return "not on our floor";
        if (!shield) return "no shield";
        if (!knockOver) return "its knock stays on the floor";
        if (behind) return "another one behind";
        if (hp <= WitherTurnHold.MIN_HP) return "hp " + Math.round(hp);
        if (sinceStand < REST) return "stood just now";
        return null;
    }
}
