package pt.realmbarber.client;

import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.client.event.RenderHandEvent;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import pt.realmbarber.*;

/** Draw the actual vanilla skin arm and sleeve, then seat the tool handle in its palm. */
final class Hands {
    static final String[] PARTS = {"shear_thumb", "shear_finger", "shear_pivot"};

    static void draw(RenderHandEvent e, WorldCut visit) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || player.isInvisible()) return;
        boolean main = e.getHand() == InteractionHand.MAIN_HAND;
        String name = Tools.held(player.getItemInHand(e.getHand()));
        if (!main && !name.equals("barber_comb")) return;
        if (name.isEmpty() || name.startsWith("clipper_guard") || name.equals("hand_mirror"))
            return;
        e.setCanceled(true);
        boolean right = (player.getMainArm() == HumanoidArm.RIGHT) == main;
        int sign = right ? 1 : -1;
        // One native model unit is 1/16 block, as in PlayerRenderer's first-person pass.
        var rotation =
                new Quaternionf()
                        .rotateZ((float) Math.toRadians(sign * (main ? 39 : 16)))
                        .rotateX((float) Math.toRadians(-29))
                        .rotateY((float) Math.toRadians(165));
        float tipY =
                switch (name) {
                    case "hair_clipper" ->
                            visit.guard == 0
                                    ? 13.9f
                                    : 14.38f + .924f * (1.15f + .86f * visit.guard);
                    case "barber_comb" -> 8.7f;
                    case "growth_tonic" -> 10.8f;
                    case "barber_shears" -> 13.2f;
                    case "tint_brush" -> 14.7f;
                    default -> 13.6f;
                };
        float tipX =
                switch (name) {
                    case "folding_razor" -> 10.2f;
                    case "growth_tonic" -> 6.4f;
                    case "barber_comb" -> 9.4f;
                    default -> 8;
                };
        var tip =
                rotation.transform(new Vector3f(tipX / 16f - .5f, tipY / 16f - .28f, 0).mul(.49f));
        boolean aiming = main && visit.target() != null;
        float gx = aiming ? -tip.x : sign * (main ? .35f : .49f);
        float gy = aiming ? -tip.y - .035f : main ? -.32f : -.36f;
        float gz = main ? -.81f : -.78f;
        var p = e.getPoseStack();
        p.pushPose();
        p.translate(gx, gy, gz);
        var forward = new Vector3f(-sign * .40f, .36f, -.66f).normalize();
        p.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), forward));
        p.translate(sign * .37, -.73, 0);
        var r = (PlayerRenderer) mc.getEntityRenderDispatcher().getRenderer(player);
        if (right) r.renderRightHand(p, e.getMultiBufferSource(), e.getPackedLight(), player);
        else r.renderLeftHand(p, e.getMultiBufferSource(), e.getPackedLight(), player);
        p.popPose();
        p.pushPose();
        p.translate(gx, gy + .035, gz - .045);
        p.mulPose(rotation);
        p.scale(.49f, .49f, .49f);
        p.translate(-.5, -.28, -.5);
        var model =
                mc.getItemRenderer()
                        .getModel(player.getItemInHand(e.getHand()), mc.level, player, 0);
        if (name.equals("hair_clipper") && visit.guard > 0)
            model =
                    mc.getModelManager()
                            .getModel(BarberClient.model("hair_clipper_guard_" + visit.guard));
        var buf =
                e.getMultiBufferSource()
                        .getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
        if (name.equals("barber_shears")) {
            float closed =
                    mc.options.keyAttack.isDown()
                            ? (float)
                                    (.5
                                            + .5
                                                    * Math.cos(
                                                            (player.tickCount + e.getPartialTick())
                                                                    * 1.1))
                            : 0;
            for (int i = 0; i < 3; i++) {
                p.pushPose();
                p.translate(.5, .4825, .5);
                p.mulPose(Axis.ZP.rotationDegrees((i == 0 ? -1 : i == 1 ? 1 : 0) * 22.5f * closed));
                p.translate(-.5, -.4825, -.5);
                mc.getItemRenderer()
                        .renderModelLists(
                                mc.getModelManager().getModel(BarberClient.model(PARTS[i])),
                                ItemStack.EMPTY,
                                e.getPackedLight(),
                                OverlayTexture.NO_OVERLAY,
                                p,
                                buf);
                p.popPose();
            }
        } else
            mc.getItemRenderer()
                    .renderModelLists(
                            model,
                            player.getItemInHand(e.getHand()),
                            e.getPackedLight(),
                            OverlayTexture.NO_OVERLAY,
                            p,
                            buf);
        p.popPose();
    }
}
