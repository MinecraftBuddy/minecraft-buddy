package baritone.pathing.path;

import org.junit.Test;

import static org.junit.Assert.*;

// (boat_stay_limit) paths that end on the water at one place over and over
public class BoatStaysTest {

    @Test
    public void outAfterTenSecondsAtOnePlace() {
        BoatTrip.Stays s = new BoatTrip.Stays();
        for (int t = 0; t < BoatTrip.Stays.LIMIT; t += 10) assertFalse(s.over(100 + t % 20 / 10.0, 5, t));
        assertTrue(s.over(100, 5, BoatTrip.Stays.LIMIT));
        // it counts from the start again
        assertFalse(s.over(100, 5, BoatTrip.Stays.LIMIT + 10));
    }

    @Test
    public void aTripThatGoesOnNeverCounts() {
        BoatTrip.Stays s = new BoatTrip.Stays();
        for (int t = 0; t < 2000; t += 40) assertFalse(s.over(t / 4.0, 0, t));
    }

    @Test
    public void aLongTimeBetweenStartsAgain() {
        BoatTrip.Stays s = new BoatTrip.Stays();
        for (int t = 0; t < 4000; t += BoatTrip.Stays.GAP + 1) assertFalse(s.over(0, 0, t));
    }
}
