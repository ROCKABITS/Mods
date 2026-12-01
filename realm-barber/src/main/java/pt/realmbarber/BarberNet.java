package pt.realmbarber;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

public final class BarberNet {
    public record Action(UUID session, String action, int value, int[] cells, String note)
            implements CustomPacketPayload {
        static final Type<Action> TYPE = new Type<>(RealmBarber.id("action"));
        static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC =
                StreamCodec.of(
                        (b, a) -> {
                            b.writeUUID(a.session);
                            b.writeUtf(a.action, 20);
                            b.writeInt(a.value);
                            b.writeVarIntArray(a.cells);
                            b.writeUtf(a.note, noteLength(a.action));
                        },
                        b -> {
                            UUID session = b.readUUID();
                            String action = b.readUtf(20);
                            return new Action(session, action, b.readInt(), b.readVarIntArray(32),
                                    b.readUtf(noteLength(action)));
                        });

        private static int noteLength(String action) {
            return switch (action) {
                case "lib_lookup", "lib_import", "lib_apply" -> PortableCut.MAX_CODE_LENGTH;
                default -> 96;
            };
        }

        @Override
        public Type<Action> type() {
            return TYPE;
        }
    }

    public record View(CompoundTag data) implements CustomPacketPayload {
        static final Type<View> TYPE = new Type<>(RealmBarber.id("view"));
        static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC =
                StreamCodec.of((b, v) -> b.writeNbt(v.data), b -> new View(b.readNbt()));

        @Override
        public Type<View> type() {
            return TYPE;
        }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        var reg = event.registrar("10");
        reg.playToServer(
                Action.TYPE,
                Action.CODEC,
                (a, c) ->
                        c.enqueueWork(
                                () -> {
                                    if (c.player() instanceof ServerPlayer sp) Services.act(sp, a);
                                }));
        reg.playToClient(
                View.TYPE,
                View.CODEC,
                (v, c) -> c.enqueueWork(() -> pt.realmbarber.client.BarberClient.receive(v.data)));
    }

    public static void send(UUID token, String action, int value, int[] cells, String note) {
        PacketDistributor.sendToServer(new Action(token, action, value, cells, note));
    }

    static void send(ServerPlayer p, CompoundTag tag) {
        if (p != null && p.connection != null) PacketDistributor.sendToPlayer(p, new View(tag));
    }
}
