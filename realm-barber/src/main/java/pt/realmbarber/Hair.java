package pt.realmbarber;

import net.minecraft.nbt.CompoundTag;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

/**
 * Six 8 by 8 surfaces in head-local units. The same grid drives picking, cutting and every
 * renderer.
 */
public final class Hair {
    public static final int SIZE = 8, SIDE_CELLS = SIZE * SIZE, COUNT = 6 * SIDE_CELLS;
    public static final int CROP = 7, MAX = CROP + 24;
    private static final int NATURAL_SCALP_LIMIT = 16;
    public static final int MIN_STYLE_LENGTH = 3;
    public static final int MAX_VOLUME = 8, GROW_VOLUME = 1;
    // A relative trim lets one pass take one step from each lock, even at different lengths.
    public static final int TRIM_ONE = MAX + 1;
    public static final int TRIM_SURFACE = MAX + 2;

    public static boolean within(int center, int cell, int radius) {
        if (!active(center) || !active(cell) || face(center) != face(cell)) return false;
        int dx = col(cell) - col(center), dy = row(cell) - row(center);
        return dx * dx + dy * dy <= radius * radius;
    }

    public static void forEachLock(int center, int radius, java.util.function.IntConsumer action) {
        for (int y = Math.max(0, row(center) - radius); y <= Math.min(7, row(center) + radius); y++)
            for (int x = Math.max(0, col(center) - radius);
                    x <= Math.min(7, col(center) + radius);
                    x++) {
                int cell = id(face(center), x, y);
                if (within(center, cell, radius)) action.accept(cell);
            }
    }

    public static final int FRONT = 0, RIGHT = 1, BACK = 2, LEFT = 3, TOP = 4, BOTTOM = 5;
    private static final int OLD_COUNT = 5 * SIDE_CELLS;
    public static final int[] COLOURS = {
        0x4c3027, 0xf0e4d7, 0xd98847, 0xb659ae, 0x76b7db, 0xe5c358, 0x97b45b, 0xd87e9d, 0x5b565a,
        0xa7a29f, 0x3d9293, 0x8656aa, 0x4c609c, 0x805238, 0x5e7844, 0xb84848, 0x302b30
    };
    private final byte[] length, base, tips, forms, volume;
    // Four by four detail samples in each lock keep freehand lines finer than a skin pixel.
    public static final int DETAIL_SIZE = SIZE * 4;
    private final int[] lines;
    private int revision;
    public int texture;

    // Keep the original three IDs for saved cuts and portable codes.
    public enum Texture {
        STRAIGHT, CURLY, WAVY, COILY
    }

    public static final int TEXTURE_COUNT = Texture.values().length;

    public enum Form {
        LOOSE, LOCS, BRAIDS, TWISTS;

        private static final Form[] BY_ID = values();
        public static final int THICKNESSES = 3;
        public static final int MAX_VALUE = (BY_ID.length - 1) * THICKNESSES;

        public int value(int thickness) {
            return this == LOOSE ? 0 : (ordinal() - 1) * THICKNESSES + thickness;
        }

        public static Form fromValue(int value) {
            return value == 0 ? LOOSE : BY_ID[1 + (value - 1) / THICKNESSES];
        }

        public static int thickness(int value) {
            return value == 0 ? 0 : 1 + (value - 1) % THICKNESSES;
        }
    }

    public int form(int cell) {
        return forms[cell];
    }

    public int volume(int cell) {
        return volume[cell];
    }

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
        forms = new byte[COUNT];
        volume = new byte[COUNT];
        for (int i = 0; i < COUNT; i++)
            if (hasDefaultHair(i))
                length[i] = (byte) (face(i) == TOP ? 5 : Math.max(3, 6 - row(i) / 2));
    }

    private Hair(Hair h) {
        lines = h.lines.clone();
        length = h.length.clone();
        base = h.base.clone();
        tips = h.tips.clone();
        forms = h.forms.clone();
        volume = h.volume.clone();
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
        return i >= 0 && i < COUNT;
    }

    private static int mirrorFace(int face) {
        return switch (face) {
            case RIGHT -> LEFT;
            case LEFT -> RIGHT;
            default -> face;
        };
    }

    public static int mirrorCell(int cell) {
        int face = face(cell);
        return id(mirrorFace(face), SIZE - 1 - col(cell), row(cell));
    }

    public static int mirrorTarget(Stroke op, int target) {
        if (op != Stroke.DETAIL) return mirrorCell(target);
        int face = target / (DETAIL_SIZE * DETAIL_SIZE);
        return detailId(mirrorFace(face), DETAIL_SIZE - 1 - target % DETAIL_SIZE,
                target / DETAIL_SIZE % DETAIL_SIZE);
    }

    public static boolean hasDefaultHair(int i) {
        if (!active(i)) return false;
        int row = row(i), col = col(i);
        return switch (face(i)) {
            case TOP -> true;
            case FRONT -> row < 2 || row == 2 && (col == 0 || col == 7);
            case BACK -> row <= 6;
            case BOTTOM -> false;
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

    List<Integer> removedBy(Hair result) {
        List<Integer> colours = new ArrayList<>();
        for (int i = 0; i < COUNT && colours.size() < 12; i++) {
            if (length[i] > result.length[i] || volume[i] > result.volume[i])
                colours.add(tipColour(i));
            else if ((result.lines[i] & ~lines[i]) != 0) colours.add(colour(i));
        }
        return colours;
    }

    boolean growNaturally(int days) {
        if (days <= 0) return false;
        boolean changed = false;
        for (int i = 0; i < COUNT; i++) {
            int old = length[i];
            boolean scalp = hasDefaultHair(i);
            if (!scalp && old == 0) continue;
            int limit = scalp ? NATURAL_SCALP_LIMIT : CROP;
            int growth = Math.min(days, Math.max(0, limit - old));
            if (growth == 0 && lines[i] == 0) continue;
            length[i] = (byte) (old + growth);
            lines[i] = 0;
            changed = true;
        }
        if (changed) revision++;
        return changed;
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
        STENCIL,
        STYLE
    }

    public boolean applyMirrored(Stroke op, int target, int value) {
        int limit = op == Stroke.DETAIL ? COUNT * 16 : COUNT;
        if (target < 0 || target >= limit) return false;
        int other = mirrorTarget(op, target);
        if (op == Stroke.BLEND) {
            // Adjacent centre locks must both read the lengths before either is cut.
            int firstLength = blendedLength(target), otherLength = blendedLength(other);
            return cutLength(target, firstLength) | cutLength(other, otherLength);
        }
        return apply(op, target, value) | apply(op, other, value);
    }

    private int blendedLength(int i) {
        int old = length[i], lowest = old;
        for (int n : new int[] {i - 1, i + 1, i - SIZE, i + SIZE})
            if (active(n) && face(n) == face(i) && Math.abs(col(i) - col(n)) <= 1)
                lowest = Math.min(lowest, length[n]);
        return old - lowest >= 2 ? old - 1 : old;
    }

    private boolean cutLength(int i, int shorter) {
        int old = length[i];
        length[i] = (byte) shorter;
        if (shorter == 0 || shorter < old) tips[i] = 0;
        if (shorter == 0) {
            lines[i] = 0;
            volume[i] = 0;
        }
        if (shorter < MIN_STYLE_LENGTH) forms[i] = 0;
        if (old != shorter) revision++;
        return old != shorter;
    }

    private boolean cutVolume(int i, int shorter) {
        if (shorter >= volume[i]) return false;
        volume[i] = (byte) shorter;
        revision++;
        return true;
    }

    private boolean growVolume(int i) {
        if (!hasDefaultHair(i) || volume[i] == MAX_VOLUME && lines[i] == 0) return false;
        if (length[i] == 0) length[i] = 1;
        volume[i] = (byte) Math.min(MAX_VOLUME, volume[i] + 1);
        lines[i] = 0;
        revision++;
        return true;
    }

    public boolean apply(Stroke op, int i, int value) {
        if (op == Stroke.DETAIL) return draw(i, value);
        if (!active(i)) return false;
        int old = length[i];
        switch (op) {
            case CLIP -> {
                int cap = 1 + Math.clamp(value, 0, 3);
                int kept = Math.min(old, cap);
                return cutLength(i, kept) | cutVolume(i, cap - kept);
            }
            case BLEND -> {
                return cutLength(i, blendedLength(i));
            }
            case RAZOR -> {
                return cutLength(i, 0);
            }
            case SHEAR -> {
                if (value == TRIM_SURFACE && volume[i] > 0) return cutVolume(i, volume[i] - 1);
                return cutLength(i, value == TRIM_ONE || value == TRIM_SURFACE
                        ? Math.max(0, old - 1)
                        : Math.min(old, Math.clamp(value, 0, MAX)));
            }
            case GROW -> {
                if (value == GROW_VOLUME) return growVolume(i);
                if (lines[i] != 0) {
                    lines[i] = 0;
                } else if (old == MAX) return false;
                length[i] = (byte) Math.min(MAX, old + 1);
                revision++;
                return true;
            }
            case STYLE -> {
                if (old < MIN_STYLE_LENGTH || value < 0 || value > Form.MAX_VALUE
                        || forms[i] == value)
                    return false;
                forms[i] = (byte) value;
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
                int size =
                        switch (value) {
                            case 1 -> 3;
                            case 3 -> 7;
                            default -> 5;
                        };
                for (int y = 0; y < size; y++)
                    for (int x = 0; x < size; x++) {
                        int c = col(i) + x - size / 2, r = row(i) + y - size / 2;
                        if (c < 0
                                || c > 7
                                || r < 0
                                || r > 7
                                || (mask[Math.round(4f * y / (size - 1))]
                                                & (1 << Math.round(4f * x / (size - 1))))
                                        == 0) continue;
                        int target = id(face(i), c, r);
                        if (active(target) && length[target] != 0) {
                            length[target] = 0;
                            lines[target] = 0;
                            tips[target] = 0;
                            forms[target] = 0;
                            volume[target] = 0;
                            changed = true;
                        }
                    }
                if (changed) revision++;
                return changed;
            }
        }
        return false;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putByteArray("Length", length.clone());
        tag.putByteArray("Base", base.clone());
        tag.putByteArray("Tips", tips.clone());
        writeOptional(tag, "Forms", forms);
        writeOptional(tag, "Volume", volume);
        if (Arrays.stream(lines).anyMatch(bits -> bits != 0)) tag.putIntArray("Lines", lines);
        tag.putInt("Texture", texture);
        return tag;
    }

    public static Hair load(CompoundTag tag) {
        Hair h = new Hair();
        h.texture = Math.clamp(tag.getInt("Texture"), 0, TEXTURE_COUNT - 1);
        read(tag, "Length", h.length, MAX);
        read(tag, "Base", h.base, 16);
        read(tag, "Tips", h.tips, 16);
        read(tag, "Forms", h.forms, Form.MAX_VALUE);
        read(tag, "Volume", h.volume, MAX_VOLUME);
        for (int i = 0; i < COUNT; i++) {
            if (h.length[i] < MIN_STYLE_LENGTH) h.forms[i] = 0;
            if (h.length[i] == 0 || !hasDefaultHair(i)) h.volume[i] = 0;
        }
        int[] design = tag.getIntArray("Lines");
        if (supportedSize(design.length))
            for (int i = 0; i < design.length; i++) h.lines[i] = design[i] & 0xffff;
        return h;
    }

    private static void writeOptional(CompoundTag tag, String key, byte[] values) {
        for (byte value : values) {
            if (value == 0) continue;
            tag.putByteArray(key, values.clone());
            return;
        }
    }

    private static void read(CompoundTag tag, String key, byte[] out, int max) {
        byte[] a = tag.getByteArray(key);
        if (supportedSize(a.length))
            for (int i = 0; i < a.length; i++) out[i] = (byte) Math.clamp(a[i], 0, max);
    }

    // The underside was appended after the five surfaces used by existing saves.
    private static boolean supportedSize(int size) {
        return size == COUNT || size == OLD_COUNT;
    }

    public boolean same(Hair h) {
        return texture == h.texture
                && Arrays.equals(lines, h.lines)
                && Arrays.equals(length, h.length)
                && Arrays.equals(base, h.base)
                && Arrays.equals(tips, h.tips)
                && Arrays.equals(forms, h.forms)
                && Arrays.equals(volume, h.volume);
    }
}
