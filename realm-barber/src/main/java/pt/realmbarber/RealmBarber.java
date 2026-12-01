package pt.realmbarber;

import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.*;

import java.util.LinkedHashMap;
import java.util.Map;

@Mod(RealmBarber.ID)
public final class RealmBarber {
    public static final String ID = "realmbarber";

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, ID);
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    private static final DeferredRegister<net.minecraft.sounds.SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, ID);
    public static final DeferredHolder<net.minecraft.sounds.SoundEvent, net.minecraft.sounds.SoundEvent>
            CLIPPER_IDLE = sound("clipper_idle"),
            TRIMMER_IDLE = sound("trimmer_idle"),
            CLIPPER_SOUND = sound("clipper_pass"),
            TRIMMER_SOUND = sound("trimmer_pass"),
            SHEAR_SOUND = sound("shear_pass"),
            RAZOR_SOUND = sound("razor_pass");

    private static DeferredHolder<net.minecraft.sounds.SoundEvent, net.minecraft.sounds.SoundEvent> sound(
            String name) {
        return SOUNDS.register(name, () -> net.minecraft.sounds.SoundEvent.createVariableRangeEvent(id(name)));
    }

    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    public static final DeferredBlock<Station> HEAD =
            BLOCKS.register("training_head", () -> new Station(false, props()));
    public static final DeferredBlock<Station> CHAIR =
            BLOCKS.register("barber_chair", () -> new Station(true, props()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StationData>> STATION =
            TILES.register(
                    "station",
                    () ->
                            BlockEntityType.Builder.of(StationData::new, HEAD.get(), CHAIR.get())
                                    .build(null));
    public static final DeferredHolder<EntityType<?>, EntityType<BarberSeat>> SEAT =
            ENTITIES.register(
                    "seat",
                    () ->
                            EntityType.Builder.<BarberSeat>of(BarberSeat::new, MobCategory.MISC)
                                    .sized(.1f, .1f)
                                    .clientTrackingRange(8)
                                    .noSave()
                                    .noSummon()
                                    .build(ID + ":seat"));
    public static final Map<String, DeferredItem<Item>> TOOLS = new LinkedHashMap<>();

    static {
        ITEMS.registerSimpleBlockItem(HEAD);
        ITEMS.registerSimpleBlockItem(CHAIR);
        for (String name :
                new String[] {
                    "hair_clipper",
                    "detail_trimmer",
                    "barber_comb",
                    "barber_shears",
                    "folding_razor",
                    "tint_brush",
                    "growth_tonic",
                    "clipper_guard_1",
                    "clipper_guard_2",
                    "clipper_guard_3"
                })
            TOOLS.put(
                    name,
                    name.startsWith("clipper_guard_")
                            ? ITEMS.register(
                                    name,
                                    () ->
                                            new ClipperGuard(
                                                    name.charAt(name.length() - 1) - '0',
                                                    new Item.Properties().stacksTo(1)))
                            : ITEMS.registerSimpleItem(name, new Item.Properties().stacksTo(1)));
        TOOLS.put(
                "hand_mirror",
                ITEMS.register(
                        "hand_mirror", () -> new HandMirror(new Item.Properties().stacksTo(1))));
        TOOLS.put("barber_broom", ITEMS.register("barber_broom",
                () -> new BarberBroom(new Item.Properties().stacksTo(1))));
        TABS.register(
                "tools",
                () ->
                        CreativeModeTab.builder()
                                .title(Component.translatable("tab.realmbarber"))
                                .icon(() -> stack("hair_clipper"))
                                .displayItems(
                                        (p, out) -> {
                                            out.accept(CHAIR.get());
                                            out.accept(HEAD.get());
                                            TOOLS.values().forEach(t -> out.accept(t.get()));
                                        })
                                .build());
    }

    private static BlockBehaviour.Properties props() {
        return BlockBehaviour.Properties.of()
                .strength(2f)
                .noOcclusion()
                .pushReaction(PushReaction.BLOCK);
    }

    public static ItemStack stack(String id) {
        return new ItemStack(TOOLS.get(id).get());
    }

    public RealmBarber(IEventBus bus) {
        ITEMS.register(bus);
        BLOCKS.register(bus);
        ENTITIES.register(bus);
        TILES.register(bus);
        TABS.register(bus);
        SOUNDS.register(bus);
        bus.addListener(BarberNet::register);
        NeoForge.EVENT_BUS.register(Services.class);
        NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.RegisterCommandsEvent e) ->
                        e.getDispatcher()
                                .register(
                                        Commands.literal("barber")
                                                .then(
                                                        Commands.literal("kit")
                                                                .requires(s -> s.hasPermission(2))
                                                                .executes(
                                                                        c -> {
                                                                            var p =
                                                                                    c.getSource()
                                                                                            .getPlayerOrException();
                                                                            for (var tool :
                                                                                    TOOLS.values())
                                                                                give(
                                                                                        p,
                                                                                        new ItemStack(
                                                                                                tool
                                                                                                        .get()));
                                                                            give(
                                                                                    p,
                                                                                    new ItemStack(
                                                                                            CHAIR
                                                                                                    .get()));
                                                                            give(
                                                                                    p,
                                                                                    new ItemStack(
                                                                                            HEAD
                                                                                                    .get()));
                                                                            return 1;
                                                                        }))));
    }

    private static void give(net.minecraft.server.level.ServerPlayer p, ItemStack stack) {
        if (!p.addItem(stack)) p.drop(stack, false);
    }
}
