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
    void tonicCanGrowVolumeAndLengthIndependently() {
        var hair = new Hair();
        int length = hair.length(crown);
        for (int i = 0; i < Hair.MAX_VOLUME; i++)
            assertTrue(hair.apply(Hair.Stroke.GROW, crown, Hair.GROW_VOLUME));

        assertEquals(length, hair.length(crown));
        assertEquals(Hair.MAX_VOLUME, hair.volume(crown));
        assertFalse(hair.apply(Hair.Stroke.GROW, crown, Hair.GROW_VOLUME));
        assertTrue(hair.same(Hair.load(hair.save())));
        assertTrue(hair.apply(Hair.Stroke.SHEAR, crown, Hair.TRIM_SURFACE));
        assertEquals(length, hair.length(crown));
        assertEquals(Hair.MAX_VOLUME - 1, hair.volume(crown));
        assertTrue(hair.apply(Hair.Stroke.GROW, crown, 0));
        assertEquals(length + 1, hair.length(crown));
        assertEquals(Hair.MAX_VOLUME - 1, hair.volume(crown));
    }

    @Test
    void clippedOrShavedVolumeDoesNotSurviveTheCut() {
        var hair = new Hair();
        int cheek = Hair.id(Hair.FRONT, 2, 5);
        assertFalse(hair.apply(Hair.Stroke.GROW, cheek, Hair.GROW_VOLUME));
        assertTrue(hair.apply(Hair.Stroke.RAZOR, crown, 0));
        assertTrue(hair.apply(Hair.Stroke.GROW, crown, Hair.GROW_VOLUME));
        assertEquals(1, hair.length(crown));
        assertEquals(1, hair.volume(crown));
        assertTrue(hair.apply(Hair.Stroke.CLIP, crown, 0));
        assertEquals(1, hair.length(crown));
        assertEquals(0, hair.volume(crown));
        assertTrue(hair.apply(Hair.Stroke.SHEAR, crown, Hair.TRIM_SURFACE));
        assertEquals(0, hair.length(crown));
        assertEquals(0, hair.volume(crown));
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
    void mirroredBlendReadsBothCentreLocksBeforeShorteningEither() {
        Hair hair = new Hair();
        int left = Hair.id(Hair.TOP, 3, 4), right = Hair.id(Hair.TOP, 4, 4);
        hair.apply(Hair.Stroke.CLIP, left - 1, 2);
        hair.apply(Hair.Stroke.GROW, right, 0);
        Hair reversed = hair.copy();

        assertTrue(hair.applyMirrored(Hair.Stroke.BLEND, left, 0));
        assertTrue(reversed.applyMirrored(Hair.Stroke.BLEND, right, 0));
        assertEquals(4, hair.length(left));
        assertEquals(6, hair.length(right));
        assertTrue(hair.same(reversed));
    }

    @Test
    void mirroredDetailFlipsSubpixelsAcrossTheHeadAndKeepsTheHairLength() {
        Hair hair = new Hair();
        int sample = Hair.detailId(Hair.RIGHT, 5, 6);
        int opposite = Hair.detailId(Hair.LEFT, 26, 6);
        int cell = Hair.detailCell(sample), other = Hair.detailCell(opposite);
        int originalLength = hair.length(cell);
        assertTrue(hair.applyMirrored(Hair.Stroke.DETAIL, sample, 1));
        assertEquals(Hair.detailBit(sample), hair.lines(cell));
        assertEquals(Hair.detailBit(opposite), hair.lines(other));
        assertEquals(originalLength, hair.length(cell));
        assertEquals(originalLength, hair.length(other));
        assertFalse(hair.applyMirrored(Hair.Stroke.DETAIL, opposite, 1));
        assertFalse(hair.applyMirrored(Hair.Stroke.DETAIL, Hair.COUNT * 16, 1));
    }

    @Test
    void styledLocksMirrorAndSurviveTrimsUntilTheyBecomeTooShort() {
        var hair = new Hair();
        int locs = Hair.Form.LOCS.value(3);
        int opposite = Hair.mirrorCell(crown), nearby = crown + 1;
        assertTrue(hair.applyMirrored(Hair.Stroke.STYLE, crown, locs));
        assertEquals(locs, hair.form(crown));
        assertEquals(locs, hair.form(opposite));
        assertEquals(0, hair.form(nearby));
        var styled = hair.copy();

        assertTrue(hair.apply(Hair.Stroke.SHEAR, crown, Hair.TRIM_ONE));
        assertEquals(locs, hair.form(crown));
        assertTrue(hair.apply(Hair.Stroke.CLIP, crown, 0));
        assertEquals(0, hair.form(crown));
        assertFalse(hair.apply(Hair.Stroke.STYLE, crown, locs));
        assertTrue(hair.apply(Hair.Stroke.STYLE, opposite, Hair.Form.LOOSE.value(0)));
        assertEquals(0, hair.form(opposite));
        assertEquals(locs, styled.form(crown));
        assertTrue(styled.same(Hair.load(styled.save())));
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
    void aStencilCannotWrapAroundAnEdgeAndShavingBareSkinHasNoEffect() {
        Hair hair = new Hair();
        int eye = Hair.id(Hair.FRONT, 3, 4);
        assertFalse(hair.apply(Hair.Stroke.RAZOR, eye, 0));
        hair.apply(Hair.Stroke.STENCIL, Hair.id(Hair.TOP, 0, 2), 0);
        assertEquals(5, hair.length(Hair.id(Hair.TOP, 7, 2)));
        for (int i = 0; i < Hair.MAX + 2; i++) hair.apply(Hair.Stroke.GROW, crown, 0);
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

    @Test
    void facialHairStartsBareThenGrowsTakesDyeAndShavesClean() {
        for (int i = 0; i < Hair.COUNT; i++) {
            if (Hair.hasDefaultHair(i)) continue;
            Hair h = new Hair();
            assertEquals(0, h.length(i));
            for (int n = 1; n <= Hair.MAX; n++) {
                assertTrue(h.apply(Hair.Stroke.GROW, i, 0));
                assertEquals(n, h.length(i));
            }
            assertFalse(h.apply(Hair.Stroke.GROW, i, 0));
            assertTrue(h.apply(Hair.Stroke.CLIP, i, 2));
            assertTrue(h.apply(Hair.Stroke.DYE, i, 8));
            int line = Hair.detailId(Hair.face(i), 4 * Hair.col(i), 4 * Hair.row(i));
            assertTrue(h.apply(Hair.Stroke.DETAIL, line, 1));
            assertTrue(h.same(Hair.load(h.save())));
            assertTrue(h.apply(Hair.Stroke.RAZOR, i, 0));
            assertEquals(0, h.length(i));
        }
    }

    @Test
    void fiveSurfaceSaveRetainsItsCutDyesAndDesignsWithABareChin() {
        var h = new Hair();
        h.apply(Hair.Stroke.RAZOR, crown, 0);
        int lock = crown + 1;
        h.apply(Hair.Stroke.DYE, lock, 8);
        h.apply(Hair.Stroke.TIPS, lock, 7);
        h.apply(Hair.Stroke.DETAIL, Hair.detailId(Hair.TOP, 20, 16), 1);
        var legacy = h.save();
        for (var key : new String[] {"Length", "Base", "Tips"})
            legacy.putByteArray(key, java.util.Arrays.copyOf(legacy.getByteArray(key), 320));
        legacy.putIntArray("Lines", java.util.Arrays.copyOf(legacy.getIntArray("Lines"), 320));
        assertTrue(h.same(Hair.load(legacy)));
    }

    @Test
    void toolFootprintsGrowConcentricallyAndStayOnTheSelectedFace() {
        int center = Hair.id(Hair.TOP, 4, 4);
        for (int radius = 0; radius < 3; radius++) {
            var ids = new java.util.HashSet<Integer>();
            Hair.forEachLock(center, radius, ids::add);
            assertEquals(new int[] {1, 5, 13}[radius], ids.size());
            int corner = Hair.id(Hair.FRONT, 0, 7);
            Hair.forEachLock(corner, radius, i -> assertEquals(Hair.FRONT, Hair.face(i)));
        }
        Hair h = new Hair();
        h.apply(Hair.Stroke.GROW, center, 0);
        Hair.forEachLock(center, 1, id -> h.apply(Hair.Stroke.SHEAR, id, Hair.TRIM_ONE));
        assertEquals(5, h.length(center));
        assertEquals(4, h.length(center + 1));
    }
}
