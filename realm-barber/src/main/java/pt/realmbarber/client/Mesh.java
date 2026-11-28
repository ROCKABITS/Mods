package pt.realmbarber.client;

import com.mojang.blaze3d.vertex.*;

import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import pt.realmbarber.*;

final class Mesh {
    static final ResourceLocation FIBRE = RealmBarber.id("textures/entity/hair.png");
    static final ResourceLocation CURL = RealmBarber.id("textures/entity/curls.png"),
            WAVE = RealmBarber.id("textures/entity/waves.png");
    static final ResourceLocation DUMMY = RealmBarber.id("textures/block/training_face.png");
    static final ResourceLocation CLOTH = RealmBarber.id("textures/entity/cape.png");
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

    private static final Vec3[] ROOTS = new Vec3[Hair.COUNT];

    static {
        for (int i = 0; i < ROOTS.length; i++) ROOTS[i] = makeRoot(i);
    }

    static Vec3 root(int i) {
        return ROOTS[i];
    }

    private static Vec3 makeRoot(int i) {
        double u = Hair.col(i) - 3.5, v = Hair.row(i) - 3.5;
        return switch (Hair.face(i)) {
            case Hair.FRONT -> new Vec3(u, v, 4.015);
            case Hair.RIGHT -> new Vec3(4.015, v, -u);
            case Hair.BACK -> new Vec3(-u, v, -4.015);
            case Hair.LEFT -> new Vec3(-4.015, v, u);
            default -> new Vec3(u, -4.015, v);
        };
    }

    static final Vec3[] N = {
        new Vec3(0, 0, 1),
        new Vec3(1, 0, 0),
        new Vec3(0, 0, -1),
        new Vec3(-1, 0, 0),
        new Vec3(0, -1, 0)
    };

    // Adjacent planes share a beveled corner where both locks still exist. When either
    // lock is shaved the overlap disappears, including in the picking geometry.
    private record Edge(Vec3 outward, int other) {}

    private static final Edge[][] EDGES = new Edge[Hair.COUNT][];

    static {
        Vec3[] tangent = {
            new Vec3(1, 0, 0),
            new Vec3(0, 0, -1),
            new Vec3(-1, 0, 0),
            new Vec3(0, 0, 1),
            new Vec3(1, 0, 0)
        };
        for (int i = 0; i < Hair.COUNT; i++) {
            int f = Hair.face(i), c = Hair.col(i), r = Hair.row(i);
            var edges = new java.util.ArrayList<Edge>(2);
            Vec3 down = f == Hair.TOP ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
            if (c == 0 || c == 7) addEdge(edges, i, tangent[f].scale(c == 0 ? -1 : 1));
            if (r == 0 || r == 7) addEdge(edges, i, down.scale(r == 0 ? -1 : 1));
            EDGES[i] = edges.toArray(Edge[]::new);
        }
    }

    private static void addEdge(java.util.List<Edge> edges, int i, Vec3 outward) {
        int best = -1;
        double distance = Double.MAX_VALUE;
        for (int j = 0; j < Hair.COUNT; j++) {
            if (N[Hair.face(j)].dot(outward) < .9) continue;
            double d = root(i).distanceToSqr(root(j));
            if (d < distance) {
                distance = d;
                best = j;
            }
        }
        if (best >= 0) edges.add(new Edge(outward, best));
    }

    private static final java.util.Map<Hair, Geometry> GEOMETRY = new java.util.WeakHashMap<>();

    private static final class Geometry {
        final Box[] body = new Box[Hair.COUNT], tips = new Box[Hair.COUNT];
        final int[] state = new int[Hair.COUNT];
    }

    static Box strand(Hair hair, int i, boolean tip, double lift) {
        if (lift != 0) return makeStrand(hair, i, tip, lift);
        Geometry g = GEOMETRY.computeIfAbsent(hair, k -> new Geometry());
        int state = 1 + hair.length(i) + 8 * hair.texture;
        for (var edge : EDGES[i]) state = state * 9 + hair.length(edge.other);
        if (g.state[i] != state) {
            g.body[i] = makeStrand(hair, i, false, 0);
            g.tips[i] = makeStrand(hair, i, true, 0);
            g.state[i] = state;
        }
        return tip ? g.tips[i] : g.body[i];
    }

    private static Box makeStrand(Hair hair, int i, boolean tip, double lift) {
        int f = Hair.face(i), length = hair.length(i);
        Vec3 root = root(i);
        double noise = ((i * 37 + i / 8 * 19) % 13) / 12.0;
        double u = (Hair.col(i) - 3.5) / 3.5, v = (Hair.row(i) - 3.5) / 3.5;
        double crown = f == Hair.TOP ? 1.12 - .32 * (u * u + v * v) : 1.0 - .055 * Hair.row(i);
        double height =
                length == 0
                        ? .045
                        : .12
                                + length * (f == Hair.TOP ? .39 : .27) * crown
                                + noise * (hair.texture == 1 ? .39 : .17)
                                + lift;
        double thickness = tip ? (hair.texture == 1 ? .76 : .91) : 1.015;
        double start = tip ? height * .68 : 0, end = tip ? height : height * .73;
        Vec3 centre = root.add(N[f].scale((start + end) / 2));
        if (tip && length > 1) {
            double bend =
                    switch (hair.texture) {
                        case 1 -> (noise - .5) * .58;
                        case 2 -> Math.sin(Hair.row(i) * 1.4) * .27;
                        default -> -.14;
                    };
            centre =
                    centre.add(
                            f == Hair.RIGHT || f == Hair.LEFT ? 0 : bend,
                            f != Hair.TOP ? .12 : 0,
                            f == Hair.RIGHT || f == Hair.LEFT ? bend : 0);
        }
        double w = f == Hair.RIGHT || f == Hair.LEFT ? end - start : thickness,
                h = f == Hair.TOP ? end - start : thickness,
                d = f == Hair.FRONT || f == Hair.BACK ? end - start : thickness;
        for (var edge : EDGES[i]) {
            if (length == 0) break;
            double spread = Math.min(1.10, hair.length(edge.other) * .22) * (tip ? .42 : 1);
            var delta = edge.outward.scale(spread);
            centre = centre.add(delta.scale(.5));
            w += Math.abs(delta.x);
            h += Math.abs(delta.y);
            d += Math.abs(delta.z);
        }
        return box(centre.x - w / 2, centre.y - h / 2, centre.z - d / 2, w, h, d);
    }

    static void hair(
            PoseStack ps, MultiBufferSource out, Hair hair, int lifted, double lift, int light) {
        var buf =
                buffer(
                        out,
                        switch (hair.texture) {
                            case 1 -> CURL;
                            case 2 -> WAVE;
                            default -> FIBRE;
                        });
        for (int i = 0; i < Hair.COUNT; i++)
            if (Hair.active(i) && hair.length(i) > 0) {
                double tone = .90 + ((i * 31 + i / 8 * 13) % 17) * .014;
                cuboid(
                        ps,
                        buf,
                        strand(hair, i, false, i == lifted ? lift : 0),
                        FIBRE_UV,
                        16,
                        shade(hair.colour(i), tone),
                        light);
                cuboid(
                        ps,
                        buf,
                        strand(hair, i, true, i == lifted ? lift : 0),
                        FIBRE_UV,
                        16,
                        shade(hair.tipColour(i), tone * 1.09),
                        light);
            }
    }

    static void cloth(PoseStack ps, MultiBufferSource buf, Box b, int rgb) {
        cuboid(ps, buffer(buf, CLOTH), b, FIBRE_UV, 16, rgb, FULL);
    }
}
