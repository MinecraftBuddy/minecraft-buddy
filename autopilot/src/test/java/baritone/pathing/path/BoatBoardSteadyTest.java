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

package baritone.pathing.path;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** (boat_board_steady) The board waits 3 s of steady client ticks after a freeze. */
public class BoatBoardSteadyTest {
    private static final long S = 1_000_000_000L;

    @Test
    public void waitsThreeSecondsAfterAFreeze() {
        long hitch = 100 * S;
        assertFalse(BoatTrip.steadySince(hitch, hitch));
        assertFalse(BoatTrip.steadySince(hitch + 2 * S, hitch));
        assertTrue(BoatTrip.steadySince(hitch + 3 * S, hitch));
        assertTrue(BoatTrip.steadySince(hitch + 60 * S, hitch));
    }

    @Test
    public void worksWithANegativeClock() {
        // System.nanoTime's origin is arbitrary: the difference counts, not the sign
        long hitch = -50 * S;
        assertFalse(BoatTrip.steadySince(hitch + S, hitch));
        assertTrue(BoatTrip.steadySince(hitch + 4 * S, hitch));
    }
}
