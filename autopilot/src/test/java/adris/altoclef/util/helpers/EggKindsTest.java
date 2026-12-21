package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.*;

public class EggKindsTest {

    private static final String[] WHITE = {"egg"};
    private static final String[] ANY = {"egg", "brown_egg", "blue_egg"};

    @Test
    public void eachVariantLaysItsOwnEgg() {
        assertEquals("egg", EggKinds.eggOf("temperate"));
        assertEquals("brown_egg", EggKinds.eggOf("warm"));
        assertEquals("blue_egg", EggKinds.eggOf("cold"));
        assertNull(EggKinds.eggOf("unknown"));
        assertNull(EggKinds.eggOf(null));
    }

    @Test
    public void aWhiteEggOrderPassesWarmAndColdChickensBy() {
        assertTrue(EggKinds.lays("temperate", WHITE));
        assertFalse(EggKinds.lays("warm", WHITE));
        assertFalse(EggKinds.lays("cold", WHITE));
    }

    @Test
    public void aRecipeThatTakesAnyEggTakesEveryChicken() {
        assertTrue(EggKinds.lays("temperate", ANY));
        assertTrue(EggKinds.lays("warm", ANY));
        assertTrue(EggKinds.lays("cold", ANY));
        assertFalse(EggKinds.lays("", ANY));
    }
}
