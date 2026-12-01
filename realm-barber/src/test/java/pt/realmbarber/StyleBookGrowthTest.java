package pt.realmbarber;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class StyleBookGrowthTest {
    private static final long DAY = 24_000;
    private static final int CROWN = Hair.id(Hair.TOP, 4, 4);

    @Test
    void growsOnTheWorldClockAndKeepsTheSavedCutForRestoration() {
        var book = new StyleBook();
        var player = UUID.randomUUID();
        var hair = new Hair();
        hair.apply(Hair.Stroke.RAZOR, CROWN, 0);
        var saved = book.library.save(player, "Original", hair);
        assertNotNull(saved);
        long start = 6_000;
        book.equip(player, saved.hair(), start);

        assertFalse(book.grow(player, start + DAY - 1));
        assertTrue(book.grow(player, start + DAY));
        assertEquals(1, book.worn(player).length(CROWN));
        assertFalse(book.grow(player, start + DAY));
        assertEquals(0, saved.hair().length(CROWN));

        var reloaded = StyleBook.load(book.save(new CompoundTag(), null), null);
        assertTrue(reloaded.grow(player, start + 3 * DAY + 600));
        assertEquals(3, reloaded.worn(player).length(CROWN));
        assertFalse(reloaded.grow(player, start + 4 * DAY - 1));
        assertTrue(reloaded.grow(player, start + 4 * DAY));

        var stored = reloaded.library.find(saved.key());
        assertNotNull(stored);
        reloaded.equip(player, stored.hair(), start + 4 * DAY);
        assertEquals(0, reloaded.worn(player).length(CROWN));
        assertFalse(reloaded.grow(player, start + 5 * DAY - 1));
    }

    @Test
    void oldWorldsStartTimingOnFirstUpdateAndHandleClockRewinds() {
        var player = UUID.randomUUID();
        var original = new Hair();
        var oldCut = original.save();
        oldCut.putUUID("Id", player);
        var cuts = new ListTag();
        cuts.add(oldCut);
        var data = new CompoundTag();
        data.put("Clients", cuts);
        var book = StyleBook.load(data, null);

        assertFalse(book.grow(player, 300 * DAY));
        assertTrue(book.worn(player).same(original));
        assertFalse(book.grow(player, DAY));
        assertTrue(book.worn(player).same(original));
        assertTrue(book.grow(player, 2 * DAY));
        assertEquals(original.length(CROWN) + 1, book.worn(player).length(CROWN));
    }

    @Test
    void preservesStyleAndPigmentAndDoesNotGrowHairOnUnusedFacialCells() {
        var hair = new Hair();
        int detail = Hair.detailId(Hair.TOP, 17, 17);
        int cheek = Hair.id(Hair.FRONT, 2, 5);
        int beard = Hair.id(Hair.FRONT, 4, 6);
        hair.apply(Hair.Stroke.STYLE, CROWN, Hair.Form.LOCS.value(3));
        hair.apply(Hair.Stroke.DYE, CROWN, 5);
        hair.apply(Hair.Stroke.TIPS, CROWN, 4);
        hair.apply(Hair.Stroke.DETAIL, detail, 1);
        hair.apply(Hair.Stroke.GROW, beard, 0);

        assertTrue(hair.growNaturally(1));
        assertEquals(6, hair.length(CROWN));
        assertEquals(0, hair.lines(CROWN));
        assertEquals(Hair.Form.LOCS.value(3), hair.form(CROWN));
        assertEquals(Hair.COLOURS[5], hair.colour(CROWN));
        assertEquals(Hair.COLOURS[4], hair.tipColour(CROWN));
        assertEquals(0, hair.length(cheek));
        assertEquals(2, hair.length(beard));

        assertTrue(hair.growNaturally(Integer.MAX_VALUE));
        assertTrue(hair.length(CROWN) < Hair.MAX);
        assertEquals(Hair.CROP, hair.length(beard));
        assertFalse(hair.growNaturally(1));
    }
}
