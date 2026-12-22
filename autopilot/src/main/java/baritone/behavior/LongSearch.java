/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package baritone.behavior;

import java.util.Objects;

// (Tuning home_climb_long, a fix of 22 Dec 2026, on) one long search for a goal whose standing search was cut off by the clock with
// ways left to try. a buddy on its way home stood 10 minutes on a pillar under a trial chamber's roof, 102 searches of 2 s from the
// same block: the way out led away from the bed first, and only the two searches that got over 4 s found it (realfort-mobs20 r48).
// one from each start in AGAIN ticks: after a long one that found nothing the walk's own stall goes on as before. pure, start and
// goal are whatever says "the same"
final class LongSearch {
    static final long MS = 10000;
    static final long FRESH = 1200;
    static final long AGAIN = 6000;

    private Object cutStart;
    private Object cutGoal;
    private long cutAt = Long.MIN_VALUE / 2;
    private Object longStart;
    private Object longGoal;
    private long longAt = Long.MIN_VALUE / 2;

    // a standing search from start to goal found nothing and was cut off by the clock
    synchronized void cut(Object start, Object goal, long now) {
        cutStart = start;
        cutGoal = goal;
        cutAt = now;
    }

    // whether the search about to start is the long one; true counts it as had
    synchronized boolean take(Object start, Object goal, long now) {
        if (!same(cutStart, cutGoal, start, goal) || now < cutAt || now - cutAt > FRESH) return false;
        if (same(longStart, longGoal, start, goal) && now >= longAt && now - longAt < AGAIN) return false;
        longStart = start;
        longGoal = goal;
        longAt = now;
        return true;
    }

    private static boolean same(Object start, Object goal, Object s, Object g) {
        return start != null && Objects.equals(start, s) && Objects.equals(goal, g);
    }
}
