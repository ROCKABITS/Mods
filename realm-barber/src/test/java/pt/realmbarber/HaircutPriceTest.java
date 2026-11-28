package pt.realmbarber;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class HaircutPriceTest {
    @Test
    void euroQuotesPreserveCentsAndAcceptBothSeparators() {
        assertEquals(1250, HaircutPrice.parse(true, "12,50").amount());
        assertEquals(1, HaircutPrice.parse(true, "0.01").amount());
        assertEquals(0, HaircutPrice.parse(true, "0").amount());
        assertEquals(900000000000000000L, HaircutPrice.parse(true, "9000000000000000.00").amount());
        for (String bad : new String[] {"1.001", "-1", "1e4", "9000000000000000.01"})
            assertThrows(IllegalArgumentException.class, () -> HaircutPrice.parse(true, bad));
    }

    @Test
    void emeraldQuotesRequireWholeItemsWithinAStack() {
        assertEquals(64, HaircutPrice.parse(false, "64").amount());
        assertEquals(0, HaircutPrice.parse(false, "0").amount());
        for (String bad : new String[] {"65", "1.25", "-1", ""})
            assertThrows(IllegalArgumentException.class, () -> HaircutPrice.parse(false, bad));
    }
}
