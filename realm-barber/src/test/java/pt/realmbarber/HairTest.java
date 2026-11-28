package pt.realmbarber;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class HairTest {
    final int crown = Hair.id(Hair.TOP, 4, 4);

    @Test
    void guardsStopAtTheirLengthAndOnlyAffectTheContact() {
        Hair hair = new Hair();
        int next = hair.length(crown + 1);
        assertTrue(hair.apply(Hair.Stroke.CLIP, crown, 1));
        assertEquals(2, hair.length(crown));
        assertFalse(hair.apply(Hair.Stroke.CLIP, crown, 1));
        assertFalse(hair.apply(Hair.Stroke.CLIP, crown, 3));
        assertEquals(next, hair.length(crown + 1));
    }

    @Test
    void blendingOnlySoftensStepsAndDoesNotWrapRows() {
        Hair hair = new Hair();
        int end = Hair.id(Hair.TOP, 7, 3);
        hair.apply(Hair.Stroke.RAZOR, end + 1, 0);
        assertFalse(hair.apply(Hair.Stroke.BLEND, end, 0));
        hair.apply(Hair.Stroke.RAZOR, end - 1, 0);
        assertTrue(hair.apply(Hair.Stroke.BLEND, end, 0));
        assertEquals(4, hair.length(end));
    }

    @Test
    void pigmentFollowsItsLockAndATrimRemovesTheDyedEnds() {
        Hair hair = new Hair();
        hair.apply(Hair.Stroke.DYE, crown, 4);
        hair.apply(Hair.Stroke.TIPS, crown, 15);
        assertNotEquals(hair.colour(crown), hair.tipColour(crown));
        Hair snapshot = hair.copy();
        hair.apply(Hair.Stroke.SHEAR, crown, 2);
        assertEquals(hair.colour(crown), hair.tipColour(crown));
        assertFalse(hair.same(snapshot));
        assertTrue(snapshot.same(Hair.load(snapshot.save())));
    }

    @Test
    void aStencilCannotWrapAroundAnEdgeOrCutTheFace() {
        Hair hair = new Hair();
        int eye = Hair.id(Hair.FRONT, 3, 4);
        assertFalse(hair.apply(Hair.Stroke.RAZOR, eye, 0));
        hair.apply(Hair.Stroke.STENCIL, Hair.id(Hair.TOP, 0, 2), 0);
        assertEquals(5, hair.length(Hair.id(Hair.TOP, 7, 2)));
        for (int i = 0; i < 12; i++) hair.apply(Hair.Stroke.GROW, crown, 0);
        assertEquals(Hair.MAX, hair.length(crown));
    }

    @Test
    void trimmerWidthCarvesIndependentSubpixelsAndSurvivesReload() {
        int x = 17, y = 17, sample = Hair.detailId(Hair.TOP, x, y), cell = Hair.detailCell(sample);
        Hair narrow = new Hair(), wide = new Hair();
        int length = narrow.length(cell);
        assertTrue(narrow.apply(Hair.Stroke.DETAIL, sample, 1));
        assertEquals(1, Integer.bitCount(narrow.lines(cell)));
        assertEquals(length, narrow.length(cell));
        wide.apply(Hair.Stroke.DETAIL, sample, 3);
        assertTrue(Integer.bitCount(wide.lines(cell)) > 1);
        assertTrue(wide.same(Hair.load(wide.save())));
        assertFalse(wide.apply(Hair.Stroke.DETAIL, sample, 3));
        assertTrue(wide.apply(Hair.Stroke.RAZOR, cell, 0));
        assertEquals(0, wide.length(cell));
        assertEquals(0, wide.lines(cell));
        assertTrue(narrow.apply(Hair.Stroke.GROW, cell, 0));
        assertEquals(0, narrow.lines(cell));
    }
}
