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
// the crowd's run starts at any hp. on a narrow stand the fight stays.
// zp_pack_guard: the shield is up and turned to the nearest of a pack before its first blow (Guard). pure: the game's side is PiglinPackWatch
public final class PiglinPack {

    public static final String SEEN = "zp_pack_seen";
    public static final String RUN = "zp_pack_run";
    public static final String GUARD = "zp_pack_guard";
    public static final String BLADE = "zp_pack_blade";
    public static final String STAND = "zp_pack_stand";
    public static final String EARLY = "zp_pack_early";
    // (off, for a trial, 27 Dec 2026) the way out from a pack wins from the calm ones about as well. an angry one that sees the buddy calls all of them
    // within 35 blocks and 10 of height (26.3 ZombifiedPiglin.alertOthers), and a run toward those had them come from ahead: after a run the pack grew by four
    // or more in 15 of 28, without one in 4 of 32
    public static final String OTHERS = "zp_pack_others";
    static final double CALLED_DY = 10;
    public static final String NO_PERCH = "zp_pack_no_perch";
    // (zp_pack_price) a path of any task costs this much more within this far of one of a known pack (once for all of them, Favoring.crowd)
    public static final String PRICE = "zp_pack_price";
    public static final double PRICE_FACTOR = 4;
    public static final int PRICE_RADIUS = 6;
    // for a while after a way down to them was refused (PackAway.refuse)
    public static final double REFUSED_FACTOR = 16;
    static final long REFUSED_TICKS = 300;
    // (zp_pack_no_perch) with one of a pack nearer than this no pillar is begun: it is there in a second, and three blocks take longer
    public static final double PERCH_CLEAR = 6;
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

    // nearestId: the nearest one after the buddy, -1 for none
    // what the machine is told: the angry adults after the buddy while they are a pack (else empty), how far off the nearest one after the
    // buddy is (infinity for none, also for a single one), and whether there is a way out from the pack
    public record Facts(Set<Integer> pack, double nearest, PackWayOut.Answer way, int nearestId) {
        public static final Facts NONE = new Facts(Set.of(), Double.POSITIVE_INFINITY, PackWayOut.Answer.SHUT, -1);
    }

    private final PackRunEarly.Track track = new PackRunEarly.Track();
    private final Set<Integer> after = new HashSet<>();
    // (zp_pack_away) those of after and the ones that were in it and are farther than NEAR now, out to KEEP, for as long as they are angry: five stood 21 to
    // 23 blocks off behind a wall, were forgotten past 24, and the buddy walked back to them, a pack again only at 4.5 blocks
    // (realfort-wegrennen-proef r9)
    static final double NEAR = 24;
    public static final double KEEP = 48;
    private final Set<Integer> known = new HashSet<>();
    private double nearest = Double.POSITIVE_INFINITY;
    private int nearestId = -1;
    private double nearestClosing;

    // the zombified piglins about, and where the buddy stands
    public void tick(long now, List<Seen> seen, double px, double py, double pz) {
        Set<Integer> angry = new HashSet<>();
        nearest = Double.POSITIVE_INFINITY;
        nearestId = -1;
        nearestClosing = 0;
        for (Seen s : seen) {
            if (!s.angry()) continue;
            angry.add(s.id());
            track.note(s.id(), now, s.x(), s.y(), s.z());
            if (s.distance() > NEAR) {
                after.remove(s.id());
                continue;
            }
            if (known.contains(s.id())) after.add(s.id());
            if (!after.contains(s.id()) && s.distance() <= RANGE
                    && PackRunEarly.closing(track.then(s.id(), now), s.x(), s.y(), s.z(), px, py, pz) >= CLOSING) {
                after.add(s.id());
            }
            if (after.contains(s.id()) && s.distance() < nearest) {
                nearest = s.distance();
                nearestId = s.id();
                nearestClosing = PackRunEarly.closing(track.then(s.id(), now), s.x(), s.y(), s.z(), px, py, pz);
            }
        }
        track.prune(now);
        after.retainAll(angry);
        known.addAll(after);
        known.retainAll(angry);
        wasPack = isPack() || wasPack && !after.isEmpty();
    }

    public Set<Integer> after() {
        return after;
    }

    // the angry ones it has known after the buddy, out to KEEP
    public int known() {
        return known.size();
    }

    public boolean knows(int id) {
        return known.contains(id);
    }

    public double nearest() {
        return nearest;
    }

    public int nearestId() {
        return nearestId;
    }

    // how many blocks nearer the nearest one came by its own feet within the track's window
    public double nearestClosing() {
        return nearestClosing;
    }

    // (zp_pack_blade) a pack this near is the fight, whoever else stands by
    static final double BLADE_NEAR = 4;

    public static boolean bladeAmong(boolean pack, double nearest) {
        return pack && nearest <= BLADE_NEAR;
    }

    // (Tuning zp_pack_run_wheel) whether the run from a pack keeps the wheel over the step out of a fire and the drink for a burn: out of lava, with more than
    // WHEEL_HP. on fire costs a hp a second, and the lead is what the run is for
    public static final String WHEEL = "zp_pack_run_wheel";
    static final double WHEEL_HP = 8;

    public static boolean runKeepsWheel(boolean on, boolean running, int pack, boolean inLava, double hp) {
        return on && running && pack >= PACK && !inLava && hp > WHEEL_HP;
    }

    // (zp_pack_next) a pack that was one keeps the guard for its last one or two, until none is after the buddy
    private boolean wasPack;

    public boolean guarded(boolean last) {
        return isPack() || last && wasPack && !after.isEmpty();
    }

    // (Tuning zp_pack_next) with one of them dead that the buddy fought, the next one: the nearest of those after the buddy within NEXT_RANGE with a line, -1
    // for none
    public static final String NEXT = "zp_pack_next";
    public static final double NEXT_RANGE = 3;

    public int next(List<Seen> seen, java.util.function.IntPredicate line) {
        int id = -1;
        double best = NEXT_RANGE;
        for (Seen s : seen) {
            if (!s.angry() || s.distance() > best || !after.contains(s.id()) || !line.test(s.id())) continue;
            best = s.distance();
            id = s.id();
        }
        return id;
    }

    public boolean isPack() {
        return after.size() >= PACK;
    }

    public void clear() {
        track.clear();
        after.clear();
        known.clear();
        wasPack = false;
        nearest = Double.POSITIVE_INFINITY;
        nearestId = -1;
        nearestClosing = 0;
    }

    // (zp_pack_early) one step of the machine with nothing committed: is it the run from the pack now, before its first blow. from EARLY_FAR on, the nearest
    // closing, the way out open for LOOKS ticks in a row (it is looked for every fourth), once in EARLY_REST. under EARLY_NEAR the turn costs the lead:
    // the shield (Guard) and the fight's own rules have it. pure
    public static final class Early {
        static final double EARLY_NEAR = 4;
        static final double EARLY_FAR = WAY;
        static final int LOOKS = 6;
        static final long EARLY_REST = 600;
        private long openSince = -1;
        private long ranAt = Long.MIN_VALUE;

        // pack: how many there is a way out from, 0 with none
        public boolean asks(long now, int pack, double nearest, double closing, boolean walking) {
            if (pack < PACK) {
                openSince = -1;
                return false;
            }
            if (openSince < 0 || now < openSince) openSince = now;
            if (walking || now - openSince < LOOKS || nearest < EARLY_NEAR || nearest > EARLY_FAR || closing < CLOSING) return false;
            return ranAt == Long.MIN_VALUE || now < ranAt || now - ranAt >= EARLY_REST;
        }

        public boolean ranLately(long now) {
            return ranAt != Long.MIN_VALUE && now >= ranAt && now - ranAt < EARLY_REST;
        }

        public void ran(long now) {
            ranAt = now;
        }

        public void clear() {
            openSince = -1;
            ranAt = Long.MIN_VALUE;
        }
    }

    // (zp_pack_stand) in a fight with one of a pack, with rock beside the buddy, the feet stay: no walk out to a target and no step back from one.
    // in its corner the buddy lost nothing for 5.5 s with four of them within two blocks, then walked out after its target and lost
    // 31.5 hp in ten seconds, most of it from behind (boosgroep-proef4 run 1, 26 Dec 2026)
    public static final class Stand {
        // walls: of the eight columns round the feet, those shut at the feet or the head
        static final int WALLS = 3;
        static final double NEAR = 4;
        // one this close is in the fight; none for ALONE ticks and the walk may go on (they cannot get here)
        static final double CONTACT = 2.5;
        static final long ALONE = 60;
        private long contactAt = Long.MIN_VALUE;

        public boolean hold(long now, boolean pack, double nearest, int walls) {
            if (now < contactAt) contactAt = Long.MIN_VALUE;
            if (pack && nearest <= CONTACT) contactAt = now;
            return pack && walls >= WALLS && nearest <= NEAR && contactAt != Long.MIN_VALUE && now - contactAt <= ALONE;
        }

        public void clear() {
            contactAt = Long.MIN_VALUE;
        }
    }

    // (zp_pack_guard) nothing committed and the nearest of a pack about to strike: the shield up and turned to it, standing, no swing, till a blow
    // lands on it or on the buddy (the fight or the run begins then) or HOLD ticks pass. without it the first blows of each round came in with
    // the shield down and the head 50 to 106 degrees off (six of seven in boosgroep-proef3 run 1, 16.8 hp, 26 Dec 2026): the pack is no foe before its first
    // blow, so nothing turned to it, and it is not swung at here either
    public static final class Guard {
        // a raise takes 5 ticks, an angry one does 0.17 blocks a tick and strikes from about 1.5
        static final double START = 4;
        static final double LEAVE = 6;
        static final long HOLD = 60;
        // with one within TOUCH the shield stays this long: let go at 0.9 after three seconds, two blows came in the next three (proef4 run 3)
        static final double TOUCH = 2.5;
        static final long HOLD_TOUCH = 200;
        // held in vain: not again for this long
        static final long REST = 100;
        private int holding = -1;
        private long since;
        private long restUntil = Long.MIN_VALUE;

        // open: nothing committed, a shield, a pack, on dry ground. hands back whom to hold it for, -1 for none
        public int step(long now, int nearestId, double nearest, boolean open) {
            boolean vain = now - since >= (nearest <= TOUCH ? HOLD_TOUCH : HOLD);
            if (holding >= 0 && (!open || nearestId < 0 || nearest > LEAVE || now < since || vain)) {
                if (open && vain) restUntil = now + REST;
                holding = -1;
                return -1;
            }
            if (holding < 0) {
                if (!open || nearestId < 0 || nearest > START || now < restUntil && restUntil - now <= REST) return -1;
                since = now;
            }
            holding = nearestId;
            return holding;
        }

        public int holding() {
            return holding;
        }

        public long held(long now) {
            return now - since;
        }

        public void reset() {
            holding = -1;
            restUntil = Long.MIN_VALUE;
        }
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
