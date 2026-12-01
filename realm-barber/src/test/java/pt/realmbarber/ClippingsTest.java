package pt.realmbarber;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ClippingsTest {
    @Test
    void onlyRemovedHairCreatesClippingsWithItsPreviousColour() {
        var hair = new Hair();
        int lock = Hair.id(Hair.TOP, 4, 4);
        hair.apply(Hair.Stroke.TIPS, lock, 3);
        var cut = hair.copy();
        cut.apply(Hair.Stroke.SHEAR, lock, Hair.TRIM_ONE);
        assertEquals(List.of(Hair.COLOURS[3]), hair.removedBy(cut));
        assertTrue(hair.removedBy(hair.copy()).isEmpty());
        var raised = hair.copy();
        raised.apply(Hair.Stroke.GROW, lock, Hair.GROW_VOLUME);
        assertTrue(hair.removedBy(raised).isEmpty());
        assertEquals(1, raised.removedBy(hair).size());
    }

    @Test
    void capeAndFloorPersistAndCanBeCleanedIndependently() {
        var cuttings = new Clippings();
        var colours = List.of(0x432811, 0x542522, 0xcbb144);
        assertTrue(cuttings.add(colours, true));
        assertEquals(colours.subList(0, 2), cuttings.cape());
        assertEquals(colours.subList(2, 3), cuttings.floor());

        var reloaded = new Clippings();
        reloaded.load(cuttings.save());
        assertEquals(cuttings.cape(), reloaded.cape());
        assertEquals(cuttings.floor(), reloaded.floor());
        assertTrue(reloaded.sweep());
        assertFalse(reloaded.cape().isEmpty());
        assertTrue(reloaded.shake());
        assertTrue(reloaded.cape().isEmpty());
        assertEquals(colours.subList(0, 2), reloaded.floor());
        assertTrue(reloaded.sweep());
        assertTrue(reloaded.save().isEmpty());
    }

    @Test
    void repeatedCutsKeepEachStationWithinItsStorageLimit() {
        var cuttings = new Clippings();
        for (int i = 0; i < 10; i++) cuttings.add(java.util.Collections.nCopies(40, 0x333333), true);
        assertTrue(cuttings.floor().size() <= 48);
        assertTrue(cuttings.cape().size() <= 22);
        assertFalse(cuttings.add(List.of(0x000000), true));
    }

    @Test
    void oddUnitsGoToTheLead() {
        assertEquals(2, new HaircutPrice(false, 5).assistantShare());
        assertEquals(625, new HaircutPrice(true, 1251).assistantShare());
        assertEquals(0, new HaircutPrice(false, 1).assistantShare());
    }
}
