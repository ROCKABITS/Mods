package pt.realmbarber;

import net.minecraft.nbt.CompoundTag;

import java.util.Arrays;

/**
 * Five 8 by 8 surfaces in head-local units. The same grid drives picking, cutting and every
 * renderer.
 */
public final class Hair {
    public static final int SIZE = 8, COUNT = 5 * SIZE * SIZE, MAX = 7;
    public static final int FRONT = 0, RIGHT = 1, BACK = 2, LEFT = 3, TOP = 4;
    public static final int[] COLOURS = {
        0x4c3027, 0xf0e4d7, 0xd98847, 0xb659ae, 0x76b7db, 0xe5c358, 0x97b45b, 0xd87e9d, 0x5b565a,
        0xa7a29f, 0x3d9293, 0x8656aa, 0x4c609c, 0x805238, 0x5e7844, 0xb84848, 0x302b30
    };
    private final byte[] length, base, tips;
    // Four by four detail samples in each lock keep freehand lines finer than a skin pixel.
    public static final int DETAIL_SIZE = SIZE * 4;
    private final int[] lines;
    private int revision;
    public int texture;

    public int revision() {
        return revision;
    }

    public int lines(int cell) {
        return lines[cell];
    }

    public static int detailId(int face, int x, int y) {
        return face * DETAIL_SIZE * DETAIL_SIZE + y * DETAIL_SIZE + x;
    }

    public static int detailCell(int sample) {
        return id(sample / 1024, sample % 32 / 4, sample % 1024 / 32 / 4);
    }

    public static int detailBit(int sample) {
        return 1 << ((sample % 4) + 4 * (sample / 32 % 4));
    }

    private boolean draw(int sample, int width) {
        if (sample < 0 || sample >= COUNT * 16 || width < 1 || width > 3) return false;
        int x = sample % 32, y = sample % 1024 / 32;
        boolean changed = false;
        for (int dy = 1 - width; dy < width; dy++)
            for (int dx = 1 - width; dx < width; dx++) {
                if (dx * dx + dy * dy > (width - 1) * (width - 1)
                        || x + dx < 0
                        || x + dx >= 32
                        || y + dy < 0
                        || y + dy >= 32) continue;
                int at = detailId(sample / 1024, x + dx, y + dy),
                        cell = detailCell(at),
                        bit = detailBit(at);
                if (!active(cell) || length[cell] == 0 || (lines[cell] & bit) != 0) continue;
                lines[cell] |= bit;
                changed = true;
            }
        if (changed) revision++;
        return changed;
    }

    public Hair() {
        lines = new int[COUNT];
        length = new byte[COUNT];
        base = new byte[COUNT];
        tips = new byte[COUNT];
        for (int i = 0; i < COUNT; i++)
            if (active(i)) length[i] = (byte) (face(i) == TOP ? 5 : Math.max(3, 6 - row(i) / 2));
    }

    private Hair(Hair h) {
        lines = h.lines.clone();
        length = h.length.clone();
        base = h.base.clone();
        tips = h.tips.clone();
        texture = h.texture;
    }

    public Hair copy() {
        return new Hair(this);
    }

    public static int face(int i) {
        return i / 64;
    }

    public static int row(int i) {
        return i % 64 / 8;
    }

    public static int col(int i) {
        return i % 8;
    }

    public static int id(int f, int col, int row) {
        return f * 64 + row * 8 + col;
    }

    public static boolean active(int i) {
        if (i < 0 || i >= COUNT) return false;
        int row = row(i), col = col(i);
        return switch (face(i)) {
            case TOP -> true;
            case FRONT -> row < 2 || row == 2 && (col == 0 || col == 7);
            case BACK -> row <= 6;
            default -> row < 4 || row < 6 && (face(i) == RIGHT ? col < 2 : col > 5);
        };
    }

    public int length(int i) {
        return length[i];
    }

    public int colour(int i) {
        return COLOURS[base[i]];
    }

    public int tipColour(int i) {
        return tips[i] == 0 ? colour(i) : COLOURS[tips[i]];
    }

    public enum Stroke {
        CLIP,
        BLEND,
        DETAIL,
        SHEAR,
        RAZOR,
        DYE,
        TIPS,
        GROW,
        STENCIL
    }

    public boolean apply(Stroke op, int i, int value) {
        if (op == Stroke.DETAIL) return draw(i, value);
        if (!active(i)) return false;
        int old = length[i];
        switch (op) {
            case CLIP -> length[i] = (byte) Math.min(old, (1 + Math.clamp(value, 0, 3)));
            case BLEND -> {
                int lowest = old;
                for (int n : new int[] {i - 1, i + 1, i - 8, i + 8})
                    if (active(n) && face(n) == face(i) && Math.abs(col(i) - col(n)) <= 1)
                        lowest = Math.min(lowest, length[n]);
                length[i] = (byte) (old - lowest >= 2 ? old - 1 : old);
            }
            case RAZOR -> length[i] = 0;
            case SHEAR -> length[i] = (byte) Math.min(old, Math.clamp(value, 0, MAX));
            case GROW -> {
                if (lines[i] != 0) {
                    lines[i] = 0;
                } else if (old == MAX) return false;
                length[i] = (byte) Math.min(MAX, old + 1);
                revision++;
                return true;
            }
            case DYE, TIPS -> {
                if (value < 1 || value >= COLOURS.length || old == 0) return false;
                if (op == Stroke.TIPS) {
                    boolean changed = tips[i] != value;
                    tips[i] = (byte) value;
                    if (changed) revision++;
                    return changed;
                }
                boolean changed = base[i] != value || tips[i] != 0;
                base[i] = (byte) value;
                tips[i] = 0;
                if (changed) revision++;
                return changed;
            }
            case STENCIL -> {
                // A five-pixel creeper face projected onto a single side of the crop.
                int[] mask = {0b11011, 0b11011, 0b00100, 0b01110, 0b01010};
                boolean changed = false;
                for (int y = 0; y < 5; y++)
                    for (int x = 0; x < 5; x++) {
                        int c = col(i) + x - 2, r = row(i) + y - 2;
                        if (c < 0 || c > 7 || r < 0 || r > 7 || (mask[y] & (1 << x)) == 0) continue;
                        int target = id(face(i), c, r);
                        if (active(target) && length[target] != 0) {
                            length[target] = 0;
                            lines[target] = 0;
                            tips[target] = 0;
                            changed = true;
                        }
                    }
                if (changed) revision++;
                return changed;
            }
        }
        if (length[i] == 0 || length[i] < old) tips[i] = 0;
        if (length[i] == 0) lines[i] = 0;
        if (old != length[i]) revision++;
        return old != length[i];
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putByteArray("Length", length.clone());
        tag.putByteArray("Base", base.clone());
        tag.putByteArray("Tips", tips.clone());
        if (Arrays.stream(lines).anyMatch(bits -> bits != 0)) tag.putIntArray("Lines", lines);
        tag.putInt("Texture", texture);
        return tag;
    }

    public static Hair load(CompoundTag tag) {
        Hair h = new Hair();
        h.texture = Math.clamp(tag.getInt("Texture"), 0, 2);
        read(tag, "Length", h.length, MAX);
        read(tag, "Base", h.base, 16);
        read(tag, "Tips", h.tips, 16);
        int[] design = tag.getIntArray("Lines");
        if (design.length == COUNT) for (int i = 0; i < COUNT; i++) h.lines[i] = design[i] & 0xffff;
        return h;
    }

    private static void read(CompoundTag tag, String key, byte[] out, int max) {
        byte[] a = tag.getByteArray(key);
        if (a.length == COUNT)
            for (int i = 0; i < COUNT; i++) out[i] = (byte) Math.clamp(a[i], 0, max);
    }

    public boolean same(Hair h) {
        return texture == h.texture
                && Arrays.equals(lines, h.lines)
                && Arrays.equals(length, h.length)
                && Arrays.equals(base, h.base)
                && Arrays.equals(tips, h.tips);
    }
}
