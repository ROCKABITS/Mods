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
            case STYLE -> "barber_comb";
        };
    }

    public static boolean has(Player p, String name) {
        return has(p, RealmBarber.TOOLS.get(name).get());
    }

    public static boolean has(Player p, Item item) {
        for (var stack : p.getInventory().items) if (stack.is(item)) return true;
        return p.getOffhandItem().is(item);
    }

    public static ItemStack clipper(Player p) {
        var item = RealmBarber.TOOLS.get("hair_clipper").get();
        if (p.getMainHandItem().is(item)) return p.getMainHandItem();
        if (p.getOffhandItem().is(item)) return p.getOffhandItem();
        for (var stack : p.getInventory().items) if (stack.is(item)) return stack;
        return ItemStack.EMPTY;
    }

    public static int fitted(ItemStack stack) {
        var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        return data == null ? 0 : Math.clamp(data.copyTag().getInt("BarberGuard"), 0, 3);
    }

    public static String held(ItemStack stack) {
        if (stack.isEmpty()) return "";
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id.getNamespace().equals(RealmBarber.ID) ? id.getPath() : "";
    }

    public static boolean allowed(Player p, Hair.Stroke mode, int value) {
        if (!has(p, item(mode))) return false;
        return switch (mode) {
            case CLIP ->
                    value >= 0
                            && value <= 3
                            && (value == 0
                                    || fitted(clipper(p)) == value
                                    || has(p, "clipper_guard_" + value));
            case DYE, TIPS -> value >= 1 && value <= 16;
            case DETAIL -> value >= 1 && value <= 3;
            case STENCIL -> has(p, Items.CREEPER_BANNER_PATTERN);
            case SHEAR -> value >= 0 && value <= Hair.TRIM_SURFACE;
            case STYLE -> value >= 0 && value <= Hair.Form.MAX_VALUE;
            case GROW -> value == 0 || value == Hair.GROW_VOLUME;
            default -> true;
        };
    }
}
