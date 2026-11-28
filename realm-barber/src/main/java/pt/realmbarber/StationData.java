package pt.realmbarber;

import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class StationData extends BlockEntity {
    public Hair hair = new Hair();
    public ResolvableProfile model;

    public StationData(BlockPos pos, BlockState state) {
        super(RealmBarber.STATION.get(), pos, state);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        tag.put("Style", hair.save());
        if (model != null)
            tag.put(
                    "Model",
                    ResolvableProfile.CODEC.encodeStart(NbtOps.INSTANCE, model).getOrThrow());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        hair = Hair.load(tag.getCompound("Style"));
        model =
                tag.contains("Model")
                        ? ResolvableProfile.CODEC
                                .parse(NbtOps.INSTANCE, tag.get("Model"))
                                .result()
                                .orElse(null)
                        : null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        return saveWithoutMetadata(lookup);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder b) {
        super.collectImplicitComponents(b);
        if (getBlockState().is(RealmBarber.HEAD.get()))
            b.set(DataComponents.CUSTOM_DATA, CustomData.of(hair.save()));
        if (model != null) b.set(DataComponents.PROFILE, model);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        model = input.get(DataComponents.PROFILE);
        var c = input.get(DataComponents.CUSTOM_DATA);
        if (c != null) hair = Hair.load(c.copyTag());
    }

    public void chooseModel(ResolvableProfile profile) {
        model = profile;
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    public void finish(Hair result) {
        hair = result.copy();
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }
}
