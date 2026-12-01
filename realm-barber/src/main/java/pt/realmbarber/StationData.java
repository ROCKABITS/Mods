package pt.realmbarber;

import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class StationData extends BlockEntity {
    public Hair hair = new Hair();
    public ResolvableProfile model;
    private final Clippings debris = new Clippings();
    private boolean debrisDirty;
    private int falling, fallingColour;
    private Vec3 fallingFrom;

    public StationData(BlockPos pos, BlockState state) {
        super(RealmBarber.STATION.get(), pos, state);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        tag.put("Style", hair.save());
        var cuttings = debris.save();
        if (!cuttings.isEmpty()) tag.put("Clippings", cuttings);
        if (model != null)
            tag.put(
                    "Model",
                    ResolvableProfile.CODEC.encodeStart(NbtOps.INSTANCE, model).getOrThrow());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        hair = Hair.load(tag.getCompound("Style"));
        debris.load(tag.getCompound("Clippings"));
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

    public List<Integer> floorCuttings() {
        return debris.floor();
    }

    public List<Integer> capeCuttings() {
        return debris.cape();
    }

    void cuttings(List<Integer> removed, ServerPlayer client) {
        if (removed.isEmpty()) return;
        if (debris.add(removed, client != null)) markCuttings();
        falling = Math.min(20, falling + removed.size() * 2);
        fallingColour = removed.getFirst();
        fallingFrom = client == null ? worldPosition.getCenter().add(0, .35, 0)
                : new Vec3(client.getX(), client.getEyeY(), client.getZ());
    }

    boolean shakeCape() {
        if (!debris.shake()) return false;
        falling = 15;
        fallingColour = debris.floor().isEmpty() ? Hair.COLOURS[0] : debris.floor().getLast();
        fallingFrom = worldPosition.getCenter().add(0, .70, 0);
        markCuttings();
        flushCuttings();
        return true;
    }

    boolean sweepFloor() {
        if (!debris.sweep()) return false;
        markCuttings();
        flushCuttings();
        return true;
    }

    private void markCuttings() {
        debrisDirty = true;
        setChanged();
    }

    void flushCuttings() {
        if (!(level instanceof ServerLevel world) || isRemoved()) return;
        if (debrisDirty) {
            debrisDirty = false;
            world.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
        if (falling == 0) return;
        int brightness = (fallingColour >> 16 & 255) + (fallingColour >> 8 & 255)
                + (fallingColour & 255);
        var wool = brightness < 130 ? Blocks.BLACK_WOOL
                : brightness > 520 ? Blocks.LIGHT_GRAY_WOOL : Blocks.BROWN_WOOL;
        world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, wool.defaultBlockState()),
                fallingFrom.x, fallingFrom.y, fallingFrom.z, falling, .26, .12, .26, .045);
        falling = 0;
    }
}
