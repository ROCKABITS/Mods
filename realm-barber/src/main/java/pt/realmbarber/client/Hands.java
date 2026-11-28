package pt.realmbarber.client;

import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.item.ItemStack;

import pt.realmbarber.*;

/**
 * Screen-space contact and grip share a transform, so neither the blades nor the hands trail the
 * brush.
 */
final class Hands {
    static final String[] PARTS = {"shear_thumb", "shear_finger", "shear_pivot"};

    record Point(double x, double y) {}

    private static int[][] armUv(boolean left, boolean sleeve, boolean slim, boolean lower) {
        int u = left ? (sleeve ? 48 : 32) : 40,
                v = left ? 48 : (sleeve ? 32 : 16),
                w = slim ? 3 : 4,
                d = 4,
                cut = lower ? 6 : 0;
        return new int[][] {
            {u + d, v + d + cut, w, 6},
            {u + d + w + d, v + d + cut, w, 6},
            {u, v + d + cut, d, 6},
            {u + d + w, v + d + cut, d, 6},
            {u + d, v, w, d},
            {u + d + w, v, w, d}
        };
    }

    private static void arm(
            GuiGraphics g, Point shoulder, Point wrist, double scale, boolean left) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        double dx = wrist.x - shoulder.x,
                dy = wrist.y - shoulder.y,
                dist = Math.max(1, Math.hypot(dx, dy));
        // Two bones bend outward at the elbow. Both meet the same wrist point as the tool grip.
        double bend = Math.min(scale * 3.8, dist * .27) * (left ? -1 : 1);
        Point elbow =
                new Point(
                        (wrist.x + shoulder.x) * .5 - dy / dist * bend,
                        (wrist.y + shoulder.y) * .5 + dx / dist * bend);
        var skin = player.getSkin();
        bone(g, shoulder, elbow, scale, left, false, skin);
        bone(g, elbow, wrist, scale, left, true, skin);
    }

    private static void bone(
            GuiGraphics g,
            Point a,
            Point b,
            double scale,
            boolean left,
            boolean lower,
            PlayerSkin skin) {
        var p = g.pose();
        double dx = b.x - a.x, dy = b.y - a.y, len = Math.max(1, Math.hypot(dx, dy));
        boolean slim = skin.model() == PlayerSkin.Model.SLIM;
        double w = scale * (slim ? 1.10 : 1.35), d = w * .82;
        p.pushPose();
        p.translate(a.x, a.y, 296);
        p.mulPose(Axis.ZP.rotation((float) Math.atan2(-dx, dy)));
        p.mulPose(Axis.YP.rotationDegrees(left ? -29 : 29));
        var buf = Mesh.buffer(g.bufferSource(), skin.texture());
        // Place the hand end at the wrist; skin coordinates run from shoulder to fingers.
        Mesh.cuboid(
                p,
                buf,
                Mesh.box(-w / 2, 0, -d / 2, w, len + .16, d),
                armUv(left, false, slim, lower),
                64,
                0xffffff,
                Mesh.FULL);
        var part =
                left
                        ? net.minecraft.world.entity.player.PlayerModelPart.LEFT_SLEEVE
                        : net.minecraft.world.entity.player.PlayerModelPart.RIGHT_SLEEVE;
        if (Minecraft.getInstance().player.isModelPartShown(part))
            Mesh.cuboid(
                    p,
                    buf,
                    Mesh.box(-w * .54, -.1, -d * .55, w * 1.08, len + .2, d * 1.10),
                    armUv(left, true, slim, lower),
                    64,
                    0xffffff,
                    Mesh.FULL);
        p.popPose();
    }

    static void draw(
            GuiGraphics g,
            int width,
            int height,
            Point target,
            double scale,
            String name,
            int guard,
            boolean left,
            double closed) {
        var mc = Minecraft.getInstance();
        double contactX = 8, contactY = 13.9, gripY = 4.0, angle = left ? -46 : 36;
        switch (name) {
            case "hair_clipper" -> {
                if (guard > 0) contactY = 14.38 + .924 * (1.15 + guard * .86);
            }
            case "barber_comb" -> {
                contactX = 9.4;
                contactY = 8;
                gripY = 4.5;
                angle = left ? -63 : 60;
            }
            case "barber_shears" -> {
                contactY = 12.5;
                gripY = 3.8;
                angle = left ? -44 : 44;
            }
            case "folding_razor" -> {
                contactX = 10.2;
                contactY = 13.5;
            }
            case "growth_tonic" -> {
                contactX = 6.4;
                contactY = 10.8;
            }
        }
        // The detailed face of the models is north (-Z); the working tip is the local origin.
        double unit = scale * .38, rad = Math.toRadians(angle);
        double gx = -(8 - contactX) * unit, gy = -(gripY - contactY) * unit;
        double wristX = target.x + gx * Math.cos(rad) + gy * Math.sin(rad),
                wristY = target.y - gx * Math.sin(rad) + gy * Math.cos(rad);
        arm(
                g,
                new Point(left ? -scale * 1.5 : width + scale * 1.5, height + scale * 4),
                new Point(wristX, wristY),
                scale,
                left);
        var p = g.pose();
        p.pushPose();
        p.translate(target.x, target.y, 328);
        p.mulPose(Axis.ZP.rotationDegrees((float) -angle));
        p.scale((float) -unit, (float) -unit, (float) -unit);
        p.translate(-contactX, -contactY, -7.7);
        if (name.equals("barber_shears")) {
            for (int i = 0; i < PARTS.length; i++) {
                p.pushPose();
                p.translate(8, 7.72, 8);
                p.mulPose(
                        Axis.ZP.rotationDegrees(
                                (float) ((i == 0 ? -1 : i == 1 ? 1 : 0) * 22.5 * closed)));
                p.translate(-8, -7.72, -8);
                mesh(g, PARTS[i]);
                p.popPose();
            }
        } else if (name.equals("hair_clipper") && guard > 0) mesh(g, "hair_clipper_guard_" + guard);
        else {
            ItemStack item = RealmBarber.stack(name);
            p.scale(16, 16, 16);
            p.translate(.5, .5, .5);
            mc.getItemRenderer()
                    .renderStatic(
                            item,
                            net.minecraft.world.item.ItemDisplayContext.NONE,
                            Mesh.FULL,
                            OverlayTexture.NO_OVERLAY,
                            p,
                            g.bufferSource(),
                            mc.level,
                            0);
        }
        p.popPose();
        // The thumb closes over the grip, with the wrist and the far side of the hand behind it.
        p.pushPose();
        p.translate(wristX, wristY, 337);
        p.mulPose(Axis.ZP.rotationDegrees((float) (-angle + (left ? 14 : -10))));
        p.mulPose(Axis.YP.rotationDegrees(left ? -22 : 22));
        var skin = mc.player.getSkin();
        double palm = scale * .64;
        Mesh.cuboid(
                p,
                Mesh.buffer(g.bufferSource(), skin.texture()),
                Mesh.box(
                        left ? -palm * .66 : -palm * .34,
                        -palm * .28,
                        -palm * .20,
                        palm,
                        palm * .56,
                        palm * .51),
                armUv(left, false, skin.model() == PlayerSkin.Model.SLIM, true),
                64,
                0xffffff,
                Mesh.FULL);
        p.popPose();
    }

    private static void mesh(GuiGraphics g, String name) {
        var mc = Minecraft.getInstance();
        var p = g.pose();
        var model = mc.getModelManager().getModel(BarberClient.model(name));
        p.pushPose();
        p.scale(16, 16, 16);
        var buffer =
                g.bufferSource()
                        .getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
        mc.getItemRenderer()
                .renderModelLists(
                        model, ItemStack.EMPTY, Mesh.FULL, OverlayTexture.NO_OVERLAY, p, buffer);
        p.popPose();
    }
}
