package pt.realmbarber.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;

import pt.realmbarber.*;

import java.util.*;

@EventBusSubscriber(modid = RealmBarber.ID, value = Dist.CLIENT)
public final class BarberClient {
    private static final Map<UUID, Hair> worn = new HashMap<>();
    private static final Map<AbstractClientPlayer, HairMotion> motion = new WeakHashMap<>();

    public static void receive(CompoundTag data) {
        var mc = Minecraft.getInstance();
        String mode = data.getString("Mode");
        if (mode.equals("library")) {
            if (mc.screen instanceof LibraryScreen screen && screen.token.equals(data.getUUID("Session")))
                screen.update(data);
            return;
        }
        if (mode.equals("style")) {
            UUID subject = data.getUUID("Subject");
            worn.put(subject, Hair.load(data.getCompound("Hair")));
            if (mc.player != null && subject.equals(mc.player.getUUID())
                    && mc.screen instanceof BarberScreen screen) screen.updateMirror(data);
            return;
        }
        if (mode.equals("models")) {
            mc.setScreen(new PracticeModels(data.getUUID("Session")));
            return;
        }
        if (mode.equals("close")
                && mc.screen instanceof PracticeModels selection
                && selection.token.equals(data.getUUID("Session"))) {
            mc.setScreen(null);
            return;
        }
        if (mode.equals("work")) {
            WorldCut.clear();
            WorldCut.active = new WorldCut(data);
            mc.setScreen(new CutScreen(WorldCut.active));
            return;
        }
        var edit = WorldCut.active;
        if (edit != null && edit.token.equals(data.getUUID("Session"))) {
            if (mode.equals("sync")) {
                edit.sync(data);
                return;
            }
            WorldCut.clear();
            if (mc.screen instanceof CutScreen || mc.screen instanceof LibraryScreen)
                mc.setScreen(null);
            if (mode.equals("close")) return;
        }
        if (mc.screen instanceof BarberScreen s && s.token.equals(data.getUUID("Session"))) {
            if (mode.equals("close")) {
                mc.setScreen(null);
                return;
            }
            s.update(data);
            return;
        }
        if (!Set.of("close", "sync", "payment_error").contains(mode))
            mc.setScreen(new BarberScreen(data));
    }

    @SubscribeEvent
    public static void vanillaHand(RenderHandEvent e) {
        if (WorldCut.active != null && Minecraft.getInstance().screen == null)
            Hands.draw(e, WorldCut.active);
        else if (Minecraft.getInstance().screen instanceof BarberScreen
                || Minecraft.getInstance().screen instanceof CutScreen
                || Minecraft.getInstance().screen instanceof LibraryScreen) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void vanillaHud(RenderGuiEvent.Pre e) {
        if (Minecraft.getInstance().screen instanceof BarberScreen
                || Minecraft.getInstance().screen instanceof CutScreen
                || Minecraft.getInstance().screen instanceof LibraryScreen) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void disconnected(ClientPlayerNetworkEvent.LoggingOut e) {
        worn.clear();
        motion.clear();
        WorldCut.clear();
    }

    @SubscribeEvent
    public static void sampleHairMotion(ClientTickEvent.Post e) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null) return;
        var visit = WorldCut.active;
        for (var player : level.players()) {
            UUID id = player.getUUID();
            if (!worn.containsKey(id) && (visit == null || !id.equals(visit.subject))) continue;
            var inertia = motion.computeIfAbsent(player, key -> new HairMotion());
            float yaw = player == mc.player ? player.getYRot() : player.getYHeadRot();
            inertia.sample(player.tickCount, player.position(), yaw, player.getXRot());
        }
    }

    public static ModelResourceLocation model(String name) {
        return ModelResourceLocation.standalone(RealmBarber.id("item/" + name));
    }

    @EventBusSubscriber(
            modid = RealmBarber.ID,
            value = Dist.CLIENT,
            bus = EventBusSubscriber.Bus.MOD)
    public static class Registration {
        @SubscribeEvent
        public static void layers(EntityRenderersEvent.AddLayers e) {
            for (var skin : e.getSkins()) {
                PlayerRenderer r = e.getSkin(skin);
                if (r != null) r.addLayer(new Worn(r));
            }
        }

        @SubscribeEvent
        public static void register(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(RealmBarber.SEAT.get(), NoopRenderer::new);
            e.registerBlockEntityRenderer(RealmBarber.STATION.get(), ctx -> new DummyRenderer());
        }

        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) {
            WorldCut.keys(e);
        }

        @SubscribeEvent
        public static void models(ModelEvent.RegisterAdditional e) {
            for (String name : Hands.PARTS) e.register(model(name));
            for (int i = 1; i <= 3; i++) e.register(model("hair_clipper_guard_" + i));
        }
    }

    private static class Worn
            extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        Worn(PlayerRenderer r) {
            super(r);
        }

        @Override
        public void render(
                PoseStack p,
                MultiBufferSource buf,
                int light,
                AbstractClientPlayer player,
                float walk,
                float amount,
                float partial,
                float age,
                float yaw,
                float pitch) {
            var visit = WorldCut.active;
            if (!player.isInvisible() && player.getVehicle() instanceof BarberSeat seat
                    && player.level().getBlockEntity(seat.anchor()) instanceof StationData station) {
                p.pushPose();
                getParentModel().body.translateAndRotate(p);
                p.scale(1 / 16f, 1 / 16f, 1 / 16f);
                Mesh.cloth(p, buf, Mesh.box(-4.45, -.12, -2.37, 8.90, 12.25, 4.74), 0x39635e);
                Mesh.capeCuttings(p, buf, station.capeCuttings(), -.20, -2.44, light);
                p.popPose();
            }
            boolean cutting = visit != null && player.getUUID().equals(visit.subject);
            Hair h = cutting ? visit.hair : worn.get(player.getUUID());
            if (h == null
                    || player.isInvisible()
                    || !player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) return;
            p.pushPose();
            getParentModel().head.translateAndRotate(p);
            p.translate(0, -.25, 0);
            p.scale(1 / 16f, 1 / 16f, -1 / 16f);
            var surface = cutting ? visit.surface() : HairSurface.of(h, -1);
            var mc = Minecraft.getInstance();
            boolean inventory = mc.screen instanceof InventoryScreen
                    || mc.screen instanceof CreativeModeInventoryScreen;
            var camera = mc.gameRenderer.getMainCamera();
            var fall = inventory ? HairSurface.Fall.STANDING : HairSurface.Fall.atWorldFloor(
                    p, camera.getPosition().y, player.getPosition(partial).y
                            + player.getBoundingBox().minY - player.getY());
            var sway = HairMotion.Sway.STILL;
            var inertia = motion.get(player);
            if (!inventory && surface.hasFallingHair() && inertia != null) {
                sway = inertia.sway(p, partial, walk, amount);
            }
            if (cutting) visit.capture(p, fall, sway);
            surface.render(p, buf, light, fall, sway);
            p.popPose();
        }
    }

    private static class DummyRenderer implements BlockEntityRenderer<StationData> {
        @Override
        public void render(
                StationData station,
                float partial,
                PoseStack p,
                MultiBufferSource buf,
                int light,
                int overlay) {
            drawFloor(station, p, buf, light);
            if (!station.getBlockState().is(RealmBarber.HEAD.get())) return;
            p.pushPose();
            p.translate(.5, .77, .5);
            p.mulPose(
                    Axis.YP.rotationDegrees(
                            -station.getBlockState()
                                    .getValue(BlockStateProperties.HORIZONTAL_FACING)
                                    .toYRot()));
            p.scale(1 / 16f, -1 / 16f, 1 / 16f);
            var skin = Mesh.DUMMY;
            if (station.model != null)
                skin =
                        Minecraft.getInstance()
                                .getSkinManager()
                                .getInsecureSkin(station.model.gameProfile())
                                .texture();
            Mesh.head(p, buf, skin, station.model != null, light);
            var visit = WorldCut.active;
            boolean cutting =
                    visit != null
                            && visit.subject == null
                            && visit.station.equals(station.getBlockPos());
            var fall = new HairSurface.Fall(new net.minecraft.world.phys.Vec3(0, 1, 0), .77 * 16);
            if (cutting) visit.capture(p, fall, HairMotion.Sway.STILL);
            (cutting ? visit.surface() : HairSurface.of(station.hair, -1))
                    .render(p, buf, light, fall);
            p.popPose();
        }

        private void drawFloor(StationData station, PoseStack p, MultiBufferSource buf, int light) {
            var level = station.getLevel();
            if (level == null || station.floorCuttings().isEmpty()) return;
            var random = RandomSource.create(station.getBlockPos().asLong());
            for (int colour : station.floorCuttings()) {
                double angle = random.nextDouble() * 2 * Math.PI;
                double radius = .64 + .86 * random.nextDouble();
                double x = .5 + radius * Math.cos(angle), z = .5 + radius * Math.sin(angle);
                double scale = .035 + random.nextDouble() * .070;
                var at = station.getBlockPos().offset((int) Math.floor(x), 0, (int) Math.floor(z));
                var under = at.below();
                if (!level.hasChunkAt(at)
                        || !level.getBlockState(under).isFaceSturdy(level, under, Direction.UP)
                        || !at.equals(station.getBlockPos())
                                && !level.getBlockState(at).getCollisionShape(level, at).isEmpty()) continue;
                p.pushPose();
                p.translate(x, .015, z);
                p.mulPose(Axis.YP.rotation((float) angle));
                Mesh.cuttings(p, buf, Mesh.box(-scale / 2, 0, -.013, scale, .014, .026),
                        colour, light);
                p.popPose();
            }
        }
    }
}
