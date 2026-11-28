package pt.realmbarber;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;

public final class Tools {
    public static String item(Hair.Stroke s) {
        return switch (s) {
            case CLIP, BLEND -> "hair_clipper";
            case SHEAR -> "barber_shears";
            case DETAIL, STENCIL -> "detail_trimmer";
            case RAZOR -> "folding_razor";
            case DYE, TIPS -> "tint_brush";
            case GROW -> "growth_tonic";
        };
    }

    public static boolean has(Player p, String name) {
        return has(p, RealmBarber.TOOLS.get(name).get());
    }

    public static boolean has(Player p, Item item) {
        if (p.isCreative()) return true;
        for (var stack : p.getInventory().items) if (stack.is(item)) return true;
        return p.getOffhandItem().is(item);
    }

    public static boolean allowed(Player p, Hair.Stroke mode, int value) {
        if (!has(p, item(mode))) return false;
        return switch (mode) {
            case CLIP ->
                    value >= 0 && value <= 3 && (value == 0 || has(p, "clipper_guard_" + value));
            case DYE, TIPS ->
                    value >= 1 && value <= 16 && has(p, DyeItem.byColor(DyeColor.byId(value - 1)));
            case STENCIL -> has(p, Items.CREEPER_BANNER_PATTERN);
            case SHEAR -> value >= 0 && value <= Hair.MAX;
            default -> true;
        };
    }
}
