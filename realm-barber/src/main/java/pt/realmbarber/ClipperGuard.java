package pt.realmbarber;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

final class ClipperGuard extends Item {
    private final int size;

    ClipperGuard(int size, Properties properties) {
        super(properties);
        this.size = size;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        if (!level.isClientSide()) fit(p, size);
        return InteractionResultHolder.sidedSuccess(p.getItemInHand(hand), level.isClientSide());
    }

    static void fit(Player p, int size) {
        if (size < 0 || size > 3 || size > 0 && !Tools.has(p, "clipper_guard_" + size)) return;
        var machine = Tools.clipper(p);
        if (machine.isEmpty()) {
            p.displayClientMessage(Component.translatable("barber.need_clipper"), true);
            return;
        }
        CustomData.update(
                DataComponents.CUSTOM_DATA, machine, tag -> tag.putInt("BarberGuard", size));
        p.getInventory().setChanged();
        p.displayClientMessage(Component.translatable("barber.guard_set", size), true);
    }
}
