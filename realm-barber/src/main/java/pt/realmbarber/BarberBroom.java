package pt.realmbarber;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

final class BarberBroom extends Item {
    BarberBroom(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var level = context.getLevel();
        BlockPos clicked = context.getClickedPos();
        StationData closest = null;
        double distance = 6;
        for (BlockPos pos : BlockPos.betweenClosed(clicked.offset(-2, -1, -2), clicked.offset(2, 1, 2))) {
            double next = pos.distSqr(clicked);
            if (next >= distance || !level.hasChunkAt(pos)
                    || !(level.getBlockEntity(pos) instanceof StationData station)
                    || station.floorCuttings().isEmpty()) continue;
            closest = station;
            distance = next;
        }
        if (closest == null) return InteractionResult.PASS;
        if (level instanceof ServerLevel && closest.sweepFloor()) {
            level.playSound(null, clicked, SoundEvents.WOOL_HIT, SoundSource.BLOCKS, .55f, .8f);
            if (context.getPlayer() != null)
                context.getPlayer().displayClientMessage(Component.translatable("barber.floor_swept"), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
