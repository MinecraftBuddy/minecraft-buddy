package adris.altoclef.util.helpers;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

// (Tuning zp_pack_seen and zp_pack_run, fixes of 26 Dec 2026, on) an angry pack of zombified piglins on its way to the buddy.
// a ghast's ball that bursts beside one of them turns the whole pack on the player, and it comes in from 16 to 40 blocks off;
// each was calm to the buddy until its first blow (NeutralMobs), and then an adult counted as too fast to run from
// (CombatRules.FAST_MOB_SPEED is its very speed, 3.45 blocks a second), so the buddy stood and fought five of them down to
// 4.6 hp and ran then. a sprint does 5.6.
//
// who is angry: the speed modifier the game gives an angry adult, which the client is told of (its aggressive flag flickers,
// and a baby never gets the modifier). who is after US and not a skeleton: it came CLOSING blocks nearer by its own feet within
// WINDOW ticks, from within RANGE; that holds for as long as its modifier does.
//
// zp_pack_seen: such a one is after the buddy for the danger meter and for "the run is clear". never a reason to swing: a blow
// on a pack that hunts something else turns it on the buddy, so the foe list and the kill aura do not hear of it.
// zp_pack_run: with PACK or more of them and a way out the buddy wins (PackWayOut), the adults are no corner fight:
// the crowd's run starts at any hp. on a narrow stand the fight stays. pure: the game's side is PiglinPackWatch
public final class PiglinPack {

    public static final String SEEN = "zp_pack_seen";
    public static final String RUN = "zp_pack_run";
    public static final double RANGE = 16;
    public static final int PACK = 3;
    public static final double CLOSING = PackRunEarly.CLOSING;
    // a way out reaches this far (CombatCommit.RUN_CLEAR, where a run can be over)
    public static final int WAY = 12;
    // (lines only) an episode's hp is counted for this long after the pack was first seen (it takes up to half of that to arrive)
    static final long EPISODE = 800;

    // one zombified piglin this tick; angry: it has the attacking speed modifier
    public record Seen(int id, double x, double y, double z, double distance, boolean angry) {
    }

    // what the machine is told: the angry adults after the buddy while they are a pack (else empty), how far off the nearest one after the
    // buddy is (infinity for none, also for a single one), and whether there is a way out from the pack
    public record Facts(Set<Integer> pack, double nearest, PackWayOut.Answer way) {
        public static final Facts NONE = new Facts(Set.of(), Double.POSITIVE_INFINITY, PackWayOut.Answer.SHUT);
    }

    private final PackRunEarly.Track track = new PackRunEarly.Track();
    private final Set<Integer> after = new HashSet<>();
    private double nearest = Double.POSITIVE_INFINITY;

    // the zombified piglins about, and where the buddy stands
    public void tick(long now, List<Seen> seen, double px, double py, double pz) {
        Set<Integer> angry = new HashSet<>();
        nearest = Double.POSITIVE_INFINITY;
        for (Seen s : seen) {
            if (!s.angry()) continue;
            angry.add(s.id());
            track.note(s.id(), now, s.x(), s.y(), s.z());
            if (!after.contains(s.id()) && s.distance() <= RANGE
                    && PackRunEarly.closing(track.then(s.id(), now), s.x(), s.y(), s.z(), px, py, pz) >= CLOSING) {
                after.add(s.id());
            }
            if (after.contains(s.id())) nearest = Math.min(nearest, s.distance());
        }
        track.prune(now);
        after.retainAll(angry);
    }

    public Set<Integer> after() {
        return after;
    }

    public double nearest() {
        return nearest;
    }

    public boolean isPack() {
        return after.size() >= PACK;
    }

    public void clear() {
        track.clear();
        after.clear();
        nearest = Double.POSITIVE_INFINITY;
    }

    // (lines only) one pack from its first sight on: what it cost in EPISODE ticks and when the run came, one line for a script
    public static final class Episode {
        private long since = -1;
        private double from;
        private int size;
        private double hp;
        private double hpAtStart;
        private double lost;
        private int blows;
        private int blowsBeforeRun;
        private long firstBlow = -1;
        private long ran = -1;
        private double ranHp;
        private PackWayOut.Answer way;
        private PackWayOut.Answer ranWay;
        // the pack of the last episode has to be gone before another one starts
        private boolean told;

        public String tick(long now, boolean pack, int count, double nearest, PackWayOut.Answer open, double health, boolean running) {
            if (since < 0) {
                if (!pack) {
                    if (count == 0) told = false;
                    return null;
                }
                if (told) return null;
                since = now;
                from = nearest;
                size = count;
                hp = hpAtStart = health;
                lost = 0;
                blows = blowsBeforeRun = 0;
                firstBlow = ran = -1;
                way = open;
                told = true;
                return String.format(Locale.ROOT, "piglin pack: %d angry zombified piglins after the buddy, nearest %.1f, way out %s, hp %.1f", count,
                        nearest, open.word(), health);
            }
            size = Math.max(size, count);
            // (regeneration between two blows is not taken off: what the pack took)
            if (health < hp - 0.01) {
                lost += hp - health;
                blows++;
                if (firstBlow < 0) firstBlow = now;
                if (ran < 0) blowsBeforeRun++;
            }
            hp = health;
            if (running && ran < 0) {
                ran = now;
                ranHp = health;
                ranWay = open;
            }
            if (health > 0 && now >= since && now - since < EPISODE) return null;
            String line = String.format(Locale.ROOT, "piglin pack over: %s after %.1f s, %d at most from %.1f, way %s, hp %.1f to %.1f, lost %.1f in %d, "
                            + "first after %s, run after %s", health <= 0 ? "dead" : "alive", Math.max(0, now - since) / 20.0, size, from, way.word(),
                    hpAtStart, health, lost, blows, firstBlow < 0 ? "none" : String.format(Locale.ROOT, "%.1f s", (firstBlow - since) / 20.0),
                    ran < 0 ? "none" : String.format(Locale.ROOT, "%.1f s at %.1f hp, %d before it, way %s", (ran - since) / 20.0, ranHp, blowsBeforeRun, ranWay.word()));
            since = -1;
            return line;
        }
    }
}
