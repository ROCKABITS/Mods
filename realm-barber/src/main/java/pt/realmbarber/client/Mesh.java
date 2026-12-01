package pt.realmbarber.client;

import com.mojang.blaze3d.vertex.*;

import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

import pt.realmbarber.*;

final class Mesh {
    static final ResourceLocation FIBRE =
            ResourceLocation.fromNamespaceAndPath(RealmBarber.ID, "textures/entity/hair.png");
    static final ResourceLocation CURL =
            ResourceLocation.fromNamespaceAndPath(RealmBarber.ID, "textures/entity/curls.png"),
            WAVE = ResourceLocation.fromNamespaceAndPath(RealmBarber.ID, "textures/entity/waves.png");
    static final ResourceLocation DUMMY =
            ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png");
    static final ResourceLocation CLOTH =
            ResourceLocation.fromNamespaceAndPath(RealmBarber.ID, "textures/entity/cape.png");
    static final int FULL = LightTexture.FULL_BRIGHT;
    private static final int[][] SIDES = {
        {4, 5, 7, 6}, {1, 0, 2, 3}, {0, 4, 6, 2}, {5, 1, 3, 7}, {0, 1, 5, 4}, {6, 7, 3, 2}
    };
    private static final float[][] NORMAL = {
        {0, 0, 1}, {0, 0, -1}, {-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}
    };

    // GUI coordinates have Y increasing downward. Corners on each quad start at its upper left.
    record Box(double x, double y, double z, double X, double Y, double Z) {}

    static Box box(double x, double y, double z, double w, double h, double d) {
        return new Box(x, y, z, x + w, y + h, z + d);
    }

    static VertexConsumer buffer(MultiBufferSource buffers, ResourceLocation texture) {
        return buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
    }

    static int shade(int rgb, double k) {
        return ((int) Math.min(255, (rgb >> 16 & 255) * k) << 16)
                | ((int) Math.min(255, (rgb >> 8 & 255) * k) << 8)
                | (int) Math.min(255, (rgb & 255) * k);
    }

    // Each entry is u,v,width,height in 64ths of the skin or 16ths of an item-sized tile.
    static final int[][] HEAD_UV = {
        {8, 8, 8, 8}, {24, 8, 8, 8}, {0, 8, 8, 8}, {16, 8, 8, 8}, {8, 0, 8, 8}, {16, 0, 8, 8}
    };
    static final int[][] HAT_UV = {
        {40, 8, 8, 8}, {56, 8, 8, 8}, {32, 8, 8, 8}, {48, 8, 8, 8}, {40, 0, 8, 8}, {48, 0, 8, 8}
    };
    private static final int[][] FIBRE_UV = {
        {0, 0, 8, 8}, {8, 0, 8, 8}, {0, 8, 8, 8}, {8, 8, 8, 8}, {0, 0, 8, 8}, {8, 8, 8, 8}
    };

    static void cuboid(
            PoseStack ps,
            VertexConsumer vc,
            Box b,
            int[][] uv,
            int resolution,
            int rgb,
            int light) {
        var pose = ps.last();
        for (int f = 0; f < 6; f++) {
            int col =
                    shade(
                            rgb,
                            switch (f) {
                                case 4 -> 1.03;
                                case 5 -> .71;
                                case 2 -> .84;
                                case 3 -> .93;
                                case 1 -> .90;
                                default -> 1.;
                            });
            var rect = uv[f];
            for (int j = 0; j < 4; j++) {
                int v = SIDES[f][j];
                float x = (float) ((v & 1) == 0 ? b.x : b.X),
                        y = (float) ((v & 2) == 0 ? b.y : b.Y),
                        z = (float) ((v & 4) == 0 ? b.z : b.Z);
                float u = (float) (rect[0] + (j == 1 || j == 2 ? rect[2] : 0)) / resolution;
                float t = (float) (rect[1] + (j >= 2 ? rect[3] : 0)) / resolution;
                vc.addVertex(pose, x, y, z)
                        .setColor(0xff000000 | col)
                        .setUv(u, t)
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light)
                        .setNormal(pose, NORMAL[f][0], NORMAL[f][1], NORMAL[f][2]);
            }
        }
    }

    static void head(
            PoseStack ps, MultiBufferSource buf, ResourceLocation skin, boolean outer, int light) {
        var v = buffer(buf, skin);
        cuboid(ps, v, box(-4, -4, -4, 8, 8, 8), HEAD_UV, 64, 0xffffff, light);
        if (outer)
            cuboid(ps, v, box(-4.13, -4.13, -4.13, 8.26, 8.26, 8.26), HAT_UV, 64, 0xffffff, light);
    }

    static void hair(
            PoseStack ps, MultiBufferSource out, Hair hair, int lifted, double lift, int light) {
        HairSurface.of(hair, lifted).render(ps, out, light, HairSurface.Fall.STANDING);
    }

    private static int[][] limbUV(int u, int v) {
        return new int[][] {
            {u + 4, v + 4, 4, 12},
            {u + 12, v + 4, 4, 12},
            {u, v + 4, 4, 12},
            {u + 8, v + 4, 4, 12},
            {u + 4, v, 4, 4},
            {u + 8, v, 4, 4}
        };
    }

    private static final int[][] RIGHT_LEG = limbUV(0, 16), LEFT_LEG = limbUV(16, 48);

    /** A barber cape over the shoulders and lap leaves the feet visible on long cuts. */
    static void barberCape(PoseStack pose, MultiBufferSource buf, ResourceLocation skin) {
        var legs = buffer(buf, skin);
        cuboid(pose, legs, box(-4, 16, -2, 4, 12, 4), RIGHT_LEG, 64, 0xffffff, FULL);
        cuboid(pose, legs, box(0, 16, -2, 4, 12, 4), LEFT_LEG, 64, 0xffffff, FULL);
        cloth(pose, buf, box(-6, 4.6, -2.7, 12, 4.2, 5.4), 0x39635e);
        cloth(pose, buf, box(-5.6, 8.8, -2.8, 11.2, 9.2, 5.6), 0x345a56);
    }

    static void cloth(PoseStack ps, MultiBufferSource buf, Box b, int rgb) {
        cuboid(ps, buffer(buf, CLOTH), b, FIBRE_UV, 16, rgb, FULL);
    }

    static void cuttings(PoseStack p, MultiBufferSource buf, Box box, int colour, int light) {
        cuboid(p, buffer(buf, FIBRE), box, FIBRE_UV, 16, colour, light);
    }

    static void capeCuttings(PoseStack p, MultiBufferSource buf, java.util.List<Integer> colours,
                              double y, double edge, int light) {
        var random = net.minecraft.util.RandomSource.create(617);
        for (int colour : colours) {
            double x = random.nextDouble() * 7.8 - 3.9;
            double depth = random.nextDouble() * 3.25 - 1.65;
            cuttings(p, buf, box(x, y, depth, .27 + random.nextDouble() * .52, .07, .19),
                    colour, light);
            if (random.nextBoolean())
                cuttings(p, buf, box(x, y + random.nextDouble() * 4.5, edge, .37, .13, .07),
                        colour, light);
        }
    }
}
