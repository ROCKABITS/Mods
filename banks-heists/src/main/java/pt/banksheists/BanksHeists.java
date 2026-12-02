package pt.banksheists;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

@Mod(BanksHeists.ID)
public final class BanksHeists {
    public static final String ID = "banksheists";
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    public static final DeferredBlock<WantedPosterBlock> POSTER = BLOCKS.register("wanted_poster",
        () -> new WantedPosterBlock(BlockBehaviour.Properties.of().instabreak().noCollission().noOcclusion().sound(SoundType.WOOL)));
    static final DeferredItem<BlockItem> POSTER_ITEM = ITEMS.registerSimpleBlockItem(POSTER);
    private static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> ENTITIES =
        DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE,ID);
    public static final java.util.function.Supplier<net.minecraft.world.level.block.entity.BlockEntityType<PosterEntity>> POSTER_ENTITY =
        ENTITIES.register("wanted_poster", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(PosterEntity::new, POSTER.get()).build(null));
    static final DeferredBlock<Station> VAULT = BLOCKS.register("personal_vault", () -> new Station(Kind.VAULT));
    static final DeferredBlock<Station> COUNTER = BLOCKS.register("bank_counter", () -> new Station(Kind.COUNTER));
    static final DeferredBlock<Station> TREASURY = BLOCKS.register("treasury_door", () -> new Station(Kind.TREASURY));
    static final DeferredBlock<Station> INTAKE = BLOCKS.register("prison_intake", () -> new Station(Kind.INTAKE));
    static final DeferredBlock<Block> WALL = BLOCKS.registerSimpleBlock("reinforced_wall", BlockBehaviour.Properties.of().strength(-1,3600000));
    static final DeferredBlock<Block> CORE = BLOCKS.registerSimpleBlock("treasury_core", BlockBehaviour.Properties.of().strength(-1,3600000));
    static final DeferredItem<BlockItem> VAULT_ITEM = ITEMS.registerSimpleBlockItem(VAULT);
    static final DeferredItem<BlockItem> COUNTER_ITEM = ITEMS.registerSimpleBlockItem(COUNTER);
    static final DeferredItem<BlockItem> TREASURY_ITEM = ITEMS.registerSimpleBlockItem(TREASURY);
    static final DeferredItem<BlockItem> INTAKE_ITEM = ITEMS.registerSimpleBlockItem(INTAKE);
    static final DeferredItem<BlockItem> WALL_ITEM = ITEMS.registerSimpleBlockItem(WALL);
    static final DeferredItem<BlockItem> CORE_ITEM = ITEMS.registerSimpleBlockItem(CORE);
    public static final DeferredItem<LootBag> BAG = ITEMS.register("loot_bag", () -> new LootBag(new Item.Properties().stacksTo(1)));
    static final DeferredItem<Item> CUFFS = ITEMS.registerSimpleItem("handcuffs",new Item.Properties().stacksTo(1));

    public BanksHeists(IEventBus mod) {
        BLOCKS.register(mod); ITEMS.register(mod); ENTITIES.register(mod);
        mod.addListener(Net::register);
        mod.addListener(this::tab);
        NeoForge.EVENT_BUS.addListener(Game::tick);
        NeoForge.EVENT_BUS.addListener(Game::login);
        NeoForge.EVENT_BUS.addListener(Game::logout);
        NeoForge.EVENT_BUS.addListener(Game::death);
        NeoForge.EVENT_BUS.addListener(Game::combat);
        NeoForge.EVENT_BUS.addListener(Game::board);
        NeoForge.EVENT_BUS.addListener(Game::cuff);
        NeoForge.EVENT_BUS.addListener(Game::commands);
    }

    private void tab(BuildCreativeModeTabContentsEvent event) {
        if(event.getTabKey().equals(CreativeModeTabs.FUNCTIONAL_BLOCKS)) {
            event.accept(VAULT_ITEM);event.accept(COUNTER_ITEM);event.accept(TREASURY_ITEM);
            event.accept(INTAKE_ITEM);event.accept(WALL_ITEM);event.accept(CORE_ITEM);event.accept(CUFFS);
        }
    }

    public static ResourceLocation id(String key) { return ResourceLocation.fromNamespaceAndPath(ID,key); }

    enum Kind { VAULT, COUNTER, TREASURY, INTAKE }

    static final class Station extends HorizontalDirectionalBlock {
        static final BooleanProperty OPEN = BooleanProperty.create("open");
        static final MapCodec<Station> CODEC = simpleCodec(p -> new Station(Kind.VAULT,p));
        final Kind kind;
        Station(Kind kind) { this(kind, Properties.of().strength(-1,3600000).noOcclusion()); }
        Station(Kind kind, Properties properties) {
            super(properties);
            this.kind=kind;
            registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH).setValue(OPEN,false));
        }
        @Override public MapCodec<Station> codec() { return CODEC; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(FACING,OPEN);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
            return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());
        }
        @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext ctx) {
            return kind==Kind.VAULT ? box(1,0,1,15,16,15) : super.getShape(state,level,pos,ctx);
        }
        @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack) {
            if(kind==Kind.VAULT && placer instanceof ServerPlayer p) Game.create(p,pos);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player who,BlockHitResult hit) {
            if(who instanceof ServerPlayer player) Game.open(player,pos,kind);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        @Override protected void tick(BlockState state,net.minecraft.server.level.ServerLevel level,BlockPos pos,net.minecraft.util.RandomSource random) {
            if(state.getValue(OPEN))level.setBlock(pos,state.setValue(OPEN,false),3);
        }
    }

    static ItemStack bag(java.util.UUID id) {
        ItemStack stack = BAG.toStack();
        CompoundTag t=new CompoundTag();t.putUUID("case",id);
        stack.set(DataComponents.CUSTOM_DATA,CustomData.of(t));
        stack.set(DataComponents.ITEM_NAME,Component.literal("Sealed Loot Bag"));
        return stack;
    }
    static java.util.UUID bagId(ItemStack s) {
        if(!s.is(BAG.get()))return null;
        CompoundTag t=s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        return t.hasUUID("case")?t.getUUID("case"):null;
    }

    static final class LootBag extends Item {
        LootBag(Properties properties){super(properties);}
        @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
            ItemStack stack=player.getItemInHand(hand);
            if(player instanceof ServerPlayer p)Game.openBag(p,stack);
            return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
        }
        @Override public void onDestroyed(ItemEntity entity) {
            if(entity.level() instanceof net.minecraft.server.level.ServerLevel level)
                Game.destroyBag(level.getServer(),bagId(entity.getItem()));
        }
    }
}
