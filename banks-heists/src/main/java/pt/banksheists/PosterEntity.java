package pt.banksheists;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.nbt.*;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class PosterEntity extends BlockEntity {
    private UUID caseId;
    public record Notice(UUID subject, String name, int stars, long reward, String hunter, boolean closed, ResolvableProfile portrait) {}
    private Notice notice;
    private boolean checked;
    public Notice notice() { return notice; }

    PosterEntity(BlockPos pos, BlockState state) { super(BanksHeists.POSTER_ENTITY.get(),pos,state); }

    static ItemStack print(UUID id) {
        ItemStack sheet = BanksHeists.POSTER_ITEM.toStack();
        CompoundTag tag = new CompoundTag();
        tag.putUUID("case",id);
        sheet.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
        return sheet;
    }

    static void tick(Level level, BlockPos pos, BlockState state, PosterEntity poster) {
        if(poster.caseId==null || (poster.checked && (level.getGameTime()+pos.asLong())%20!=0))return;
        var c=HeistData.get(level.getServer()).cases.get(poster.caseId);
        poster.checked=true;
        Notice next=null;
        if(c!=null && c.status!=HeistData.Status.HIDDEN){
            boolean captured=!c.capturedBy.isEmpty();
            next=new Notice(c.thief,c.initial==5||captured?c.name:"Unknown suspect",
                c.active()&&!captured?c.stars():c.initial,c.rewardLimit(),c.capturedBy,!c.active()||captured,c.portrait);
        }
        if(!Objects.equals(next,poster.notice)){
            poster.notice=next;
            level.sendBlockUpdated(pos,state,state,2);
        }
    }

    static Tag encodeProfile(ResolvableProfile profile) {
        return ResolvableProfile.CODEC.encodeStart(NbtOps.INSTANCE,profile).getOrThrow();
    }
    static ResolvableProfile readProfile(CompoundTag t) {
        return t.contains("portrait")?ResolvableProfile.CODEC.parse(NbtOps.INSTANCE,t.get("portrait")).result().orElse(null):null;
    }

    // The case is authoritative. Wall blocks and dropped items persist only their case reference.
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider lookup) {
        super.saveAdditional(tag,lookup);
        if(caseId!=null)tag.putUUID("case",caseId);
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider lookup) {
        super.loadAdditional(tag,lookup);
        checked=false;
        caseId=tag.hasUUID("case")?tag.getUUID("case"):null;
        notice=tag.hasUUID("subject")?new Notice(tag.getUUID("subject"),tag.getString("name"),tag.getInt("stars"),
            tag.getLong("reward"),tag.getString("hunter"),tag.getBoolean("closed"),readProfile(tag)):null;
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        CompoundTag t=saveWithoutMetadata(lookup);
        if(notice!=null){
            t.putUUID("subject",notice.subject);t.putString("name",notice.name);t.putInt("stars",notice.stars);
            t.putLong("reward",notice.reward);t.putString("hunter",notice.hunter);t.putBoolean("closed",notice.closed);
            if(notice.portrait!=null)t.put("portrait",encodeProfile(notice.portrait));
        }
        return t;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override protected void collectImplicitComponents(DataComponentMap.Builder out){
        super.collectImplicitComponents(out);
        if(caseId!=null){CompoundTag t=new CompoundTag();t.putUUID("case",caseId);out.set(DataComponents.CUSTOM_DATA,CustomData.of(t));}
    }
    @Override protected void applyImplicitComponents(DataComponentInput in){
        super.applyImplicitComponents(in);
        var data=in.get(DataComponents.CUSTOM_DATA);
        if(data!=null){var t=data.copyTag();caseId=t.hasUUID("case")?t.getUUID("case"):null;notice=null;checked=false;}
    }
}
