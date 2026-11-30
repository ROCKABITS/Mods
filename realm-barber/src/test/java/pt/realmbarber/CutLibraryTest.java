package pt.realmbarber;

import org.junit.jupiter.api.Test;

import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CutLibraryTest {
    @Test
    void sharesAnIndependentSnapshotAndReloadsBothCollections() {
        var owner = UUID.randomUUID();
        var friend = UUID.randomUUID();
        var library = new CutLibrary();
        var draft = HairPreset.FADE.create();
        var expected = draft.copy();
        var cut = library.save(owner, "Degradé", draft);
        assertNotNull(cut);
        int spot = Hair.id(Hair.TOP, 4, 4);
        draft.apply(Hair.Stroke.RAZOR, spot, 0);
        cut.hair().apply(Hair.Stroke.RAZOR, spot, 0);

        var shared = library.find(" " + cut.key().toUpperCase(java.util.Locale.ROOT) + " ");
        assertNotNull(shared);
        assertTrue(shared.hair().same(expected));
        assertTrue(library.collect(friend, shared));
        assertTrue(library.collect(friend, shared));
        assertEquals(1, library.list(friend).size());

        var tag = new CompoundTag();
        library.save(tag);
        var reloaded = new CutLibrary();
        reloaded.load(tag);
        var saved = reloaded.find(cut.key());
        assertEquals("Degradé", saved.name());
        assertTrue(saved.hair().same(expected));
        assertTrue(reloaded.contains(owner, saved));
        assertTrue(reloaded.contains(friend, saved));
        assertTrue(reloaded.remove(owner, saved));
        assertNotNull(reloaded.find(cut.key()));
        assertTrue(reloaded.remove(friend, saved));
        assertNull(reloaded.find(cut.key()));
    }

    @Test
    void fullCollectionCannotImportOrSaveNewCutsUntilASlotIsFreed() {
        var owner = UUID.randomUUID();
        var friend = UUID.randomUUID();
        var library = new CutLibrary();
        var hair = new Hair();
        var shared = library.save(friend, "Shared", hair);
        for (int i = 0; i < CutLibrary.CAPACITY; i++)
            assertNotNull(library.save(owner, "Cut " + i, hair));

        assertFalse(library.collect(owner, shared));
        assertNull(library.save(owner, "Over the limit", hair));
        assertTrue(library.remove(owner, library.list(owner).getFirst()));
        assertTrue(library.collect(owner, shared));
        assertEquals(CutLibrary.CAPACITY, library.list(owner).size());
        assertNull(library.save(friend, "  ", hair));
    }

    @Test
    void presetsHaveIndependentShapesWithinTheSupportedHairLengths() {
        assertTrue(HairPreset.CLASSIC.create().same(new Hair()));
        for (var preset : HairPreset.values()) {
            var first = preset.create();
            var second = HairPreset.find(preset.id());
            assertTrue(first.same(second));
            for (int cell = 0; cell < Hair.COUNT; cell++) {
                assertTrue(first.length(cell) >= 0 && first.length(cell) <= Hair.MAX);
                if (!Hair.hasDefaultHair(cell)) assertEquals(0, first.length(cell));
            }
            first.apply(Hair.Stroke.RAZOR, Hair.id(Hair.TOP, 4, 4), 0);
            assertFalse(first.same(second));
        }
    }
}
