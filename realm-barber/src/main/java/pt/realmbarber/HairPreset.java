package pt.realmbarber;

import java.util.Locale;

public enum HairPreset {
    CLASSIC,
    BUZZ,
    FADE,
    WAVY_BOB,
    LONG_CURLS;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public Hair create() {
        var original = new Hair();
        if (this == CLASSIC) return original;
        byte[] lengths = new byte[Hair.COUNT];
        for (int i = 0; i < lengths.length; i++) {
            if (!Hair.hasDefaultHair(i)) continue;
            int face = Hair.face(i);
            lengths[i] = (byte) switch (this) {
                case BUZZ -> 2;
                case FADE -> face == Hair.TOP ? 6 : Math.max(1, 4 - Hair.row(i) / 2);
                case WAVY_BOB -> face == Hair.FRONT ? 6 : face == Hair.TOP ? 8 : 13 - Hair.row(i) / 2;
                case LONG_CURLS -> face == Hair.FRONT ? 7 : face == Hair.TOP ? 13 : 25 - Hair.row(i) / 2;
                default -> throw new IllegalStateException();
            };
        }
        var tag = original.save();
        tag.putByteArray("Length", lengths);
        tag.putInt("Texture", this == LONG_CURLS ? 1 : this == WAVY_BOB ? 2 : 0);
        return Hair.load(tag);
    }

    static Hair find(String id) {
        for (HairPreset preset : values())
            if (preset.id().equals(id)) return preset.create();
        return null;
    }
}
