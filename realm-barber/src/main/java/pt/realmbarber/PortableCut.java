package pt.realmbarber;

import net.minecraft.nbt.CompoundTag;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.zip.DataFormatException;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;

public final class PortableCut {
    private static final String LEGACY_PREFIX = "RB1-", STYLED_PREFIX = "RB2-";
    private static final int CELLS = Hair.COUNT;
    // RB2 adds one form byte for each cell.
    private static final int MAX_DATA = 2 + 32 * 3 + 1 + CELLS * 6;
    public static final int MAX_CODE_LENGTH = 3300;

    private PortableCut() {}

    record Decoded(String name, Hair hair) {}

    public static String encode(String name, Hair hair) {
        var tag = hair.save();
        int[] lines = tag.getIntArray("Lines");
        byte[] forms = tag.getByteArray("Forms");
        int texture = tag.getInt("Texture");
        boolean styled = forms.length != 0 || texture == Hair.Texture.COILY.ordinal();
        var compressed = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(new DeflaterOutputStream(compressed))) {
            out.writeUTF(name);
            out.writeByte(texture);
            out.write(tag.getByteArray("Length"));
            out.write(tag.getByteArray("Base"));
            out.write(tag.getByteArray("Tips"));
            for (int i = 0; i < CELLS; i++) out.writeShort(lines.length == 0 ? 0 : lines[i]);
            if (styled) out.write(forms.length == 0 ? new byte[CELLS] : forms);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
        return (styled ? STYLED_PREFIX : LEGACY_PREFIX)
                + Base64.getUrlEncoder().withoutPadding().encodeToString(compressed.toByteArray());
    }

    static Decoded decode(String code) {
        boolean styled = code.startsWith(STYLED_PREFIX);
        if ((!styled && !code.startsWith(LEGACY_PREFIX)) || code.length() > MAX_CODE_LENGTH)
            return null;
        var inflater = new Inflater();
        try {
            inflater.setInput(Base64.getUrlDecoder().decode(code.substring(LEGACY_PREFIX.length())));
            byte[] raw = new byte[MAX_DATA + 1];
            int length = inflater.inflate(raw);
            if (!inflater.finished() || inflater.getRemaining() != 0 || length > MAX_DATA)
                return null;

            try (var in = new DataInputStream(new ByteArrayInputStream(raw, 0, length))) {
                String name = in.readUTF().strip();
                int texture = in.readUnsignedByte();
                if (!CutLibrary.validName(name) || texture >= (styled ? Hair.TEXTURE_COUNT : 3))
                    return null;
                byte[] lengths = readCells(in, Hair.MAX);
                byte[] base = readCells(in, Hair.COLOURS.length - 1);
                byte[] tips = readCells(in, Hair.COLOURS.length - 1);
                int[] lines = new int[CELLS];
                for (int i = 0; i < CELLS; i++) lines[i] = in.readUnsignedShort();
                byte[] forms = styled ? readCells(in, Hair.Form.MAX_VALUE) : new byte[0];
                if (in.read() != -1) return null;

                var tag = new CompoundTag();
                tag.putByteArray("Length", lengths);
                tag.putByteArray("Base", base);
                tag.putByteArray("Tips", tips);
                if (styled) tag.putByteArray("Forms", forms);
                tag.putIntArray("Lines", lines);
                tag.putInt("Texture", texture);
                return new Decoded(name, Hair.load(tag));
            }
        } catch (DataFormatException | IOException | IllegalArgumentException invalid) {
            return null;
        } finally {
            inflater.end();
        }
    }

    private static byte[] readCells(DataInputStream in, int max) throws IOException {
        byte[] cells = new byte[CELLS];
        in.readFully(cells);
        for (byte cell : cells)
            if (cell < 0 || cell > max) throw new IOException("Invalid hair cell");
        return cells;
    }
}
