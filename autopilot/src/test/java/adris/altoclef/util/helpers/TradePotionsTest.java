package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// Tuning route_trade_potions (his word, steering 182): the trade goes on past the first fire resistance potion to a second
public class TradePotionsTest {

    @Test
    public void twoPotionsByDefault() {
        assertEquals(2, RouteRules.tradePotions());
    }

    @Test
    public void oneIsNotEnoughTwoIs() {
        assertFalse(RouteRules.tradePotionsEnough(0, 2));
        assertFalse(RouteRules.tradePotionsEnough(1, 2));
        assertTrue(RouteRules.tradePotionsEnough(2, 2));
        assertTrue(RouteRules.tradePotionsEnough(3, 2));
    }

    // a count of 0 or less is the first potion, as before
    @Test
    public void underOneIsTheFirstPotion() {
        assertFalse(RouteRules.tradePotionsEnough(0, 0));
        assertTrue(RouteRules.tradePotionsEnough(1, 0));
    }

    // route_trade_rest_noball (off): past the potions only with no slime ball and no cream, and gold left
    @Test
    public void restOffByDefault() {
        assertFalse(RouteRules.tradeRestOn());
    }

    @Test
    public void restOnlyWithThePotionsNoBallNoCreamAndGold() {
        assertTrue(RouteRules.tradeRest(true, false, 34));
        assertFalse(RouteRules.tradeRest(false, false, 34));
        assertFalse(RouteRules.tradeRest(true, true, 34));
        assertFalse(RouteRules.tradeRest(true, false, 0));
    }

    // route_base_fire (steering 212): the bag's fire at the order's start skips the trade, the wart and the brew
    @Test
    public void baseFireOnByDefaultAt15Minutes() {
        assertEquals(900 * 20, RouteRules.baseFireTicks());
    }

    @Test
    public void baseFireDoneOnlyWhenTheStartCoversTheTarget() {
        assertTrue(RouteRules.baseFireDone(3 * 8 * 60 * 20, 900 * 20));
        assertFalse(RouteRules.baseFireDone(2 * 3 * 60 * 20, 900 * 20));
        assertFalse(RouteRules.baseFireDone(-1, 900 * 20));
        assertFalse(RouteRules.baseFireDone(3 * 8 * 60 * 20, 0));
    }
}
