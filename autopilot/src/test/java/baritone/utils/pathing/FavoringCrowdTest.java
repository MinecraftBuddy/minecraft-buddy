package baritone.utils.pathing;

import static org.junit.Assert.assertEquals;

import baritone.api.utils.BetterBlockPos;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

// (zp_pack_price) one factor for the cells round a pack, however many of them there are
public class FavoringCrowdTest {

    @Test
    public void aCrowdIsPricedOnce() {
        Favoring f = Favoring.none();
        List<double[]> pack = new ArrayList<>();
        for (int i = 0; i < 22; i++) pack.add(new double[]{0.5 + i % 3, 64, -0.5});
        f.crowd(pack, 4, 6);
        assertEquals(4, f.calculate(BetterBlockPos.longHash(1, 64, -1)), 0);
        assertEquals(4, f.calculate(BetterBlockPos.longHash(1, 70, -1)), 0);
        assertEquals(1, f.calculate(BetterBlockPos.longHash(1, 71, -1)), 0);
        assertEquals(1, f.calculate(BetterBlockPos.longHash(12, 64, -1)), 0);
    }
}
