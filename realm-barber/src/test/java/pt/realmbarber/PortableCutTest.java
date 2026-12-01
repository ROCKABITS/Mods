package pt.realmbarber;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Random;
import java.util.UUID;
import java.util.zip.DeflaterOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class PortableCutTest {
    @Test
    void preservesNamedStyleAcrossLibrariesWithoutTheOriginWorld() {
        var owner = UUID.randomUUID();
        var target = UUID.randomUUID();
        var source = new CutLibrary();
        var hair = HairPreset.LONG_CURLS.create();
        hair.apply(Hair.Stroke.GROW, Hair.id(Hair.BOTTOM, 3, 5), 0);
        hair.apply(Hair.Stroke.DYE, Hair.id(Hair.TOP, 3, 3), 9);
        hair.apply(Hair.Stroke.TIPS, Hair.id(Hair.TOP, 3, 3), 3);
        hair.apply(Hair.Stroke.DETAIL, Hair.detailId(Hair.TOP, 13, 14), 3);
        var original = source.save(owner, "Degradé de João ✂", hair);
        assertNotNull(original);
        String code = PortableCut.encode(original.name(), original.hair());
        assertTrue(code.startsWith("RB1-"));
        assertTrue(source.remove(owner, original));

        var destination = new CutLibrary();
        assertNull(destination.resolve(target, original.key()));
        var preview = destination.resolve(target, code);
        assertNotNull(preview);
        assertEquals(original.name(), preview.name());
        assertTrue(preview.hair().same(hair));
        assertTrue(destination.list(target).isEmpty());

        var imported = destination.save(target, preview.name(), preview.hair());
        assertEquals(imported.key(), destination.resolve(target, code).key());
        assertEquals(imported, destination.resolve(target, imported.key().toUpperCase(java.util.Locale.ROOT)));
    }

    @Test
    void worstCaseCodeFitsTheNetworkAndRestoresEverySample() {
        var tag = new Hair().save();
        var lengths = new byte[Hair.COUNT];
        var base = new byte[Hair.COUNT];
        var tips = new byte[Hair.COUNT];
        var lines = new int[Hair.COUNT];
        var forms = new byte[Hair.COUNT];
        var random = new Random(91);
        for (int i = 0; i < Hair.COUNT; i++) {
            lengths[i] = (byte) random.nextInt(Hair.MAX + 1);
            base[i] = (byte) random.nextInt(Hair.COLOURS.length);
            tips[i] = (byte) random.nextInt(Hair.COLOURS.length);
            lines[i] = random.nextInt(0x10000);
            forms[i] = (byte) random.nextInt(Hair.Form.MAX_VALUE + 1);
        }
        tag.putByteArray("Length", lengths);
        tag.putByteArray("Base", base);
        tag.putByteArray("Tips", tips);
        tag.putIntArray("Lines", lines);
        tag.putByteArray("Forms", forms);
        tag.putInt("Texture", Hair.Texture.COILY.ordinal());
        var hair = Hair.load(tag);
        String name = "名".repeat(32);
        var code = PortableCut.encode(name, hair);
        assertTrue(code.startsWith("RB2-"));
        assertTrue(code.length() <= PortableCut.MAX_CODE_LENGTH);
        var decoded = PortableCut.decode(code);
        assertNotNull(decoded);
        assertEquals(name, decoded.name());
        assertTrue(hair.same(decoded.hair()));
    }

    @Test
    void rejectsUnknownVersionsIncompleteAndOversizedCodes() throws IOException {
        var code = PortableCut.encode("Cut", new Hair());
        assertNull(PortableCut.decode("RB2-" + code.substring(4)));
        assertNull(PortableCut.decode(code.substring(0, code.length() - 3)));
        assertNull(PortableCut.decode(code + "AAAA"));
        assertNull(PortableCut.decode("RB1-" + "A".repeat(PortableCut.MAX_CODE_LENGTH)));

        var compressed = new ByteArrayOutputStream();
        try (var stream = new DeflaterOutputStream(compressed)) {
            stream.write(new byte[64 * 1024]);
        }
        assertNull(PortableCut.decode("RB1-" + Base64.getUrlEncoder().encodeToString(compressed.toByteArray())));
    }

    @Test
    void raisedVolumeAndBraidsShareTheSamePortableByteWithoutLosingEither() {
        var hair = HairPreset.LONG_CURLS.create();
        int crown = Hair.id(Hair.TOP, 4, 4);
        assertTrue(hair.apply(Hair.Stroke.STYLE, crown, Hair.Form.BRAIDS.value(3)));
        for (int i = 0; i < Hair.MAX_VOLUME; i++)
            assertTrue(hair.apply(Hair.Stroke.GROW, crown, Hair.GROW_VOLUME));
        var code = PortableCut.encode("Raised braids", hair);
        assertTrue(code.startsWith("RB3-"));
        assertTrue(code.length() <= PortableCut.MAX_CODE_LENGTH);
        assertNull(PortableCut.decode("RB2-" + code.substring(4)));
        var decoded = PortableCut.decode(code);
        assertNotNull(decoded);
        assertTrue(hair.same(decoded.hair()));
    }
}
