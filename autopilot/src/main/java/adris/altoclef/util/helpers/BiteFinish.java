package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * (Tuning bite_finish, a fault fix of 23 Dec 2026, on; minecraft-critic changed it) A bite begun at low hp during or just after a
 * poison is finished when the blows it can still bring leave the buddy alive. A blow never interrupts an item in use in 26.3
 * (LivingEntity.hurtServer), the buddy's own release does: a run at 2.2 hp with 59 beef dropped its bites with a bare zombie 3
 * blocks off, one of them in the last tick or two, and died hungry; that zombie's blow through diamond is 0.7 hp.
 */
public final class BiteFinish {
    private BiteFinish() {
    }

    // the hp under which it counts, and the hp left over that the sum asks for; in the last ticks anything above nothing will do
    public static final float HP = 8;
    public static final double SPARE = 1;
    public static final int LAST_TICKS = 6;
    // the client's count goes to 0 and below while the server finishes the bite: held this long past it
    public static final int OVERTIME = 8;
    // centre to centre a blow lands from about here (Mob.isWithinMeleeAttackRange), and what a chaser gains a tick on a buddy chewing
    public static final double REACH = 1.43;
    public static final double WALKER_GAIN = 0.075;
    public static final double SPIDER_GAIN = 0.16;
    // (bite_baby) the pace goes with the square of the speed (Mob.setSpeed, LivingEntity.moveRelative): 0.345 gives 0.257 a tick, less
    // the buddy's 0.043
    public static final double BABY_GAIN = 0.22;
    // one mob's blows are 20 ticks apart, and within 10 ticks of a blow another as hard does nothing
    static final int MOB_COOLDOWN = 20;
    static final int HURT_COOLDOWN = 10;
    // the same line as before for everything the sum does not know (CombatCommit.POISON_BITE_ABORT)
    static final double OTHER_ABORT = 3;
    // how often a bite cut in the ticks after the poison starts those ticks again
    public static final int WINDOW_RESTARTS = 2;

    public static boolean on() {
        return Tuning.get("bite_finish", 0) > 0;
    }

    // known: a plain walker or spider, its blow after armour; else (a creeper, a baby, a heavy hitter) the old line holds for it
    public record Biter(boolean known, double distance, double horizontal, double gain, double blow) {
    }

    // the ticks until a mob this far off lands its first blow
    public static double arrival(double horizontal, double gain) {
        return Math.max(0, horizontal - REACH) / gain;
    }

    // the hp the blows of `left` more ticks can take, the hardest first
    static double blows(int left, List<Biter> biters) {
        if (left <= 0) return 0;
        List<Double> all = new ArrayList<>();
        for (Biter biter : biters) {
            if (!biter.known()) continue;
            double arrival = arrival(biter.horizontal(), biter.gain());
            if (arrival >= left) continue;
            int count = 1 + (int) Math.floor(Math.max(0, left - 1 - arrival) / MOB_COOLDOWN);
            for (int i = 0; i < count; i++) all.add(biter.blow());
        }
        all.sort(Comparator.reverseOrder());
        double sum = 0;
        for (int i = 0; i < Math.min(all.size(), 1 + (left - 1) / HURT_COOLDOWN); i++) sum += all.get(i);
        return sum;
    }

    // the poison's damage in the next `left` ticks, never below 1 hp (PoisonMobEffect: every 25 ticks of what is left, halved a level)
    static double poison(int left, int poisonTicks, int amplifier, double hp) {
        if (left <= 0 || poisonTicks <= 0 || hp <= 1) return 0;
        int every = Math.max(1, 25 >> Math.max(0, amplifier));
        int due = poisonTicks / every - Math.max(0, poisonTicks - left) / every;
        return Math.min(due, hp - 1);
    }

    // the hp at the end of the bite if all of it comes
    public static double after(double hp, int left, int poisonTicks, int amplifier, List<Biter> biters, double arrows) {
        return hp - poison(left, poisonTicks, amplifier, hp) - blows(left, biters) - (left > 0 ? arrows : 0);
    }

    // food: the bar, nutrition: what the bite adds. below a full bar after it there is no fast healing to wait for
    public static boolean keep(double hp, int food, int nutrition, int remaining, int poisonTicks, int amplifier, List<Biter> biters, double arrows) {
        if (hp <= 0 || hp >= HP || food + nutrition < 20 || remaining < -OVERTIME) return false;
        for (Biter biter : biters) {
            if (!biter.known() && biter.distance() < OTHER_ABORT) return false;
        }
        double after = after(hp, Math.max(0, remaining), poisonTicks, amplifier, biters, arrows);
        return remaining <= LAST_TICKS ? after > 0 : after >= SPARE;
    }

    /** The bite under way from tick to tick: its case held until it is swallowed or cut, and the window after a poison begun again by a cut. */
    public static final class Watch {
        private boolean _case;
        private int _food;
        private int _remaining;
        private long _cutAt = -1;
        private int _restarts;

        public void reset() {
            _case = false;
            _cutAt = -1;
            _restarts = 0;
        }

        // using: a bite of food in use right now. poisoned: a new poison has a window of its own. true on the tick a cut restarted it
        public boolean before(boolean using, int food, boolean poisoned, long now) {
            boolean restarted = false;
            if (_case && !using) {
                _case = false;
                if (food > _food || _remaining <= 0) {
                    _cutAt = -1;
                    _restarts = 0;
                } else if (!poisoned && _restarts < WINDOW_RESTARTS) {
                    _restarts++;
                    _cutAt = now;
                    restarted = true;
                }
            }
            if (poisoned) {
                _cutAt = -1;
                _restarts = 0;
            }
            return restarted;
        }

        // held: the poison's case holds this tick
        public void bite(boolean using, boolean held, int food, int remaining) {
            _case = using && (_case || held);
            _food = food;
            _remaining = remaining;
        }

        public boolean latched() {
            return _case;
        }

        // when the window after the poison counts from: the poison's end, or a later cut
        public long since(long poisonedAt) {
            return Math.max(poisonedAt, _cutAt);
        }
    }
}
