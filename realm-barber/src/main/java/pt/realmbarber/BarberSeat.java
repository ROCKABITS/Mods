package pt.realmbarber;

import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class BarberSeat extends Entity {
    private static final EntityDataAccessor<BlockPos> ANCHOR =
            SynchedEntityData.defineId(BarberSeat.class, EntityDataSerializers.BLOCK_POS);

    public BarberSeat(EntityType<? extends BarberSeat> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(ANCHOR, BlockPos.ZERO);
    }

    public BlockPos anchor() {
        return entityData.get(ANCHOR);
    }

    public void place(BlockPos pos, Direction face) {
        entityData.set(ANCHOR, pos.immutable());
        setPos(pos.getX() + .5, pos.getY() + .45, pos.getZ() + .5);
        setYRot(face.toYRot());
    }

    @Override
    protected void positionRider(Entity rider, Entity.MoveFunction move) {
        move.accept(rider, getX(), getY(), getZ());
        rider.setYBodyRot(getYRot());
        rider.fallDistance = 0;
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity p) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            var a = anchor().relative(d);
            var v = Vec3.atBottomCenterOf(a);
            if (!level().getBlockState(a.below()).isAir()
                    && level().noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(v)))
                return v;
        }
        return super.getDismountLocationForPassenger(p);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide
                && (getPassengers().isEmpty()
                        || !level().getBlockState(anchor()).is(RealmBarber.CHAIR.get()))) discard();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {}
}
