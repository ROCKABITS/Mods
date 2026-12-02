package pt.banksheists;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class Net {
    public record Action(UUID session,String verb,int index,int count,String text) implements CustomPacketPayload {
        static final Type<Action> TYPE=new Type<>(BanksHeists.id("action"));
        static final StreamCodec<RegistryFriendlyByteBuf,Action> CODEC=StreamCodec.of(
            (b,a)->{b.writeUUID(a.session);b.writeUtf(a.verb,24);b.writeInt(a.index);b.writeInt(a.count);b.writeUtf(a.text,80);},
            b->new Action(b.readUUID(),b.readUtf(24),b.readInt(),b.readInt(),b.readUtf(80)));
        @Override public Type<Action> type(){return TYPE;}
    }
    public record View(CompoundTag tag) implements CustomPacketPayload {
        static final Type<View> TYPE=new Type<>(BanksHeists.id("view"));
        static final StreamCodec<RegistryFriendlyByteBuf,View> CODEC=StreamCodec.of(
            (b,v)->b.writeNbt(v.tag),b->new View(b.readNbt()));
        @Override public Type<View> type(){return TYPE;}
    }
    static void register(RegisterPayloadHandlersEvent event) {
        var registrar=event.registrar("1");
        registrar.playToServer(Action.TYPE,Action.CODEC,(p,ctx)->{
            if(ctx.player() instanceof ServerPlayer player)Game.action(player,p);
        });
        registrar.playToClient(View.TYPE,View.CODEC,(p,ctx)->pt.banksheists.client.BankClient.receive(p.tag));
    }
    static void send(ServerPlayer p,CompoundTag t){if(p.connection!=null)PacketDistributor.sendToPlayer(p,new View(t));}
    public static void action(UUID id,String command,int slot,int amount,String text){
        PacketDistributor.sendToServer(new Action(id,command,slot,amount,text));
    }
}
