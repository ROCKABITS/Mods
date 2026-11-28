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
    public int texture;

    public Hair() {
        length = new byte[COUNT];
        base = new byte[COUNT];
        tips = new byte[COUNT];
        for (int i = 0; i < COUNT; i++)
            if (active(i)) length[i] = (byte) (face(i) == TOP ? 5 : Math.max(1, 5 - row(i)));
    }

    private Hair(Hair h) {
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
        if (!active(i)) return false;
        int old = length[i];
        switch (op) {
            case CLIP -> length[i] = (byte) Math.min(old, Math.clamp(value, 0, 3) + 1);
            case BLEND -> {
                int lowest = old;
                for (int n : new int[] {i - 1, i + 1, i - 8, i + 8})
                    if (active(n) && face(n) == face(i) && Math.abs(col(i) - col(n)) <= 1)
                        lowest = Math.min(lowest, length[n]);
                length[i] = (byte) (old - lowest >= 2 ? old - 1 : old);
            }
            case DETAIL, RAZOR -> length[i] = 0;
            case SHEAR -> length[i] = (byte) Math.min(old, Math.clamp(value, 0, MAX));
            case GROW -> length[i] = (byte) Math.min(MAX, old + 1);
            case DYE, TIPS -> {
                if (value < 1 || value >= COLOURS.length || old == 0) return false;
                if (op == Stroke.TIPS) {
                    boolean changed = tips[i] != value;
                    tips[i] = (byte) value;
                    return changed;
                }
                boolean changed = base[i] != value || tips[i] != 0;
                base[i] = (byte) value;
                tips[i] = 0;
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
                            changed = true;
                        }
                    }
                return changed;
            }
        }
        if (length[i] == 0 || length[i] < old) tips[i] = 0;
        return old != length[i];
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putByteArray("Length", length.clone());
        tag.putByteArray("Base", base.clone());
        tag.putByteArray("Tips", tips.clone());
        tag.putInt("Texture", texture);
        return tag;
    }

    public static Hair load(CompoundTag tag) {
        Hair h = new Hair();
        h.texture = Math.clamp(tag.getInt("Texture"), 0, 2);
        read(tag, "Length", h.length, MAX);
        read(tag, "Base", h.base, 16);
        read(tag, "Tips", h.tips, 16);
        return h;
    }

    private static void read(CompoundTag tag, String key, byte[] out, int max) {
        byte[] a = tag.getByteArray(key);
        if (a.length == COUNT)
            for (int i = 0; i < COUNT; i++) out[i] = (byte) Math.clamp(a[i], 0, max);
    }

    public boolean same(Hair h) {
        return texture == h.texture
                && Arrays.equals(length, h.length)
                && Arrays.equals(base, h.base)
                && Arrays.equals(tips, h.tips);
    }
}
