package pt.realmbarber.client;

import com.mojang.blaze3d.vertex.*;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

import pt.realmbarber.Hair;

import java.util.*;

/** Joined scalp patches with swept, overlapping tips. Cuts and hit tests share their surface. */
final class HairSurface {
    static final Vec3[] NORMAL = {
        new Vec3(0, 0, 1),
        new Vec3(1, 0, 0),
        new Vec3(0, 0, -1),
        new Vec3(-1, 0, 0),
        new Vec3(0, -1, 0)
    };
    private static final Vec3[] RIGHT = {
        new Vec3(1, 0, 0),
        new Vec3(0, 0, -1),
        new Vec3(-1, 0, 0),
        new Vec3(0, 0, 1),
        new Vec3(1, 0, 0)
    };
    private static final Vec3 DOWN = new Vec3(0, 1, 0);
    private static final Map<Hair, HairSurface> cache = new WeakHashMap<>();
    private static final int[][] corner = new int[Hair.COUNT][4];
    private static final List<Vec3> roots = new ArrayList<>();
    private static final List<List<Integer>> touching = new ArrayList<>();
    private final Vec3[][] shell = new Vec3[Hair.COUNT][];
    private final List<Quad> quads = new ArrayList<>();
    private int revision = -1, texture = -1, lifted = -2;

    static Vec3 scalp(int face, double x, double y) {
        return NORMAL[face]
                .scale(4)
                .add(RIGHT[face].scale(x - 4))
                .add((face == Hair.TOP ? NORMAL[0] : DOWN).scale(y - 4));
    }

    static {
        Map<Vec3, Integer> indexes = new HashMap<>();
        for (int i = 0; i < Hair.COUNT; i++)
            if (Hair.active(i)) {
                for (int j = 0; j < 4; j++) {
                    Vec3 p =
                            scalp(
                                    Hair.face(i),
                                    Hair.col(i) + (j == 1 || j == 2 ? 1 : 0),
                                    Hair.row(i) + (j >= 2 ? 1 : 0));
                    // Normalize signed zero before hashing vertices from opposite faces.
                    p = new Vec3(p.x + 0., p.y + 0., p.z + 0.);
                    Integer ix = indexes.get(p);
                    if (ix == null) {
                        ix = roots.size();
                        indexes.put(p, ix);
                        roots.add(p);
                        touching.add(new ArrayList<>(4));
                    }
                    touching.get(ix).add(i);
                    corner[i][j] = ix;
                }
            }
    }

    static HairSurface of(Hair hair, int lifted) {
        HairSurface mesh = cache.computeIfAbsent(hair, k -> new HairSurface());
        if (mesh.revision != hair.revision()
                || mesh.texture != hair.texture
                || mesh.lifted != lifted) mesh.build(hair, lifted);
        return mesh;
    }

    private void build(Hair h, int raised) {
        revision = h.revision();
        texture = h.texture;
        lifted = raised;
        quads.clear();
        Vec3[] points = new Vec3[roots.size()];
        for (int k = 0; k < points.length; k++) {
            Vec3 p = roots.get(k);
            double lengths = 0;
            int count = 0;
            boolean lift = false;
            for (int i : touching.get(k)) {
                lengths += h.length(i);
                count++;
                if (i == raised) lift = true;
            }
            double length = lengths / count;
            Vec3 round =
                    new Vec3(
                                    p.x - Math.clamp(p.x, -2.65, 2.65),
                                    p.y - Math.clamp(p.y, -2.65, 2.65),
                                    p.z - Math.clamp(p.z, -2.65, 2.65))
                            .normalize();
            double crown = Math.max(0, -round.y);
            double volume = .055 + (length / 7.) * (length / 7.) * (1.4 + 2.15 * crown);
            // A side part rises above the brow and flows back across the crown.
            double part = Math.exp(-Math.pow((p.x - 1.35) / .6, 2));
            volume +=
                    length
                            / 7.
                            * crown
                            * (.26 * Math.cos((p.x + 1.2) * .49) + .15 * p.z / 4. - .31 * part);
            double sweep = length / 7. * crown;
            points[k] =
                    p.add(round.scale(volume + (lift ? .95 : 0))).add(-.65 * sweep, 0, .32 * sweep);
        }
        for (int i = 0; i < Hair.COUNT; i++)
            if (Hair.active(i)) {
                int f = Hair.face(i), x = Hair.col(i), y = Hair.row(i), len = h.length(i);
                Vec3[] q = shell[i] = new Vec3[4];
                for (int j = 0; j < 4; j++) {
                    int k = corner[i][j];
                    q[j] = len > 0 ? points[k] : roots.get(k).add(NORMAL[f].scale(.025));
                }
                if (len == 0) continue;
                int body = h.colour(i), tip = h.tipColour(i);
                // A single continuous textured sheet remains underneath the swept locks.
                int mask = h.lines(i);
                if (mask == 0) addPatch(q, 0, 0, 1, 1, body, tip, x, y);
                else
                    for (int sy = 0; sy < 4; sy++)
                        for (int sx = 0; sx < 4; sx++) {
                            double u = sx * .25, v = sy * .25;
                            if ((mask & (1 << (sy * 4 + sx))) == 0)
                                addPatch(q, u, v, u + .25, v + .25, body, tip, x, y);
                            else {
                                // Stubble lies close to the skin, with the original outline open
                                // above it.
                                Vec3[] shortHair = new Vec3[4];
                                for (int k = 0; k < 4; k++)
                                    shortHair[k] =
                                            roots.get(corner[i][k]).add(NORMAL[f].scale(.04));
                                addPatch(
                                        shortHair,
                                        u,
                                        v,
                                        u + .25,
                                        v + .25,
                                        Mesh.shade(body, .76),
                                        body,
                                        x,
                                        y);
                            }
                        }
                for (int edge = 0; edge < 4; edge++) {
                    int a = corner[i][edge], b = corner[i][(edge + 1) % 4];
                    boolean border = true;
                    for (int adjacent : touching.get(a))
                        if (adjacent != i
                                && h.length(adjacent) > 0
                                && touching.get(b).contains(adjacent)) {
                            border = false;
                            break;
                        }
                    if (border)
                        quad(
                                q[edge],
                                q[(edge + 1) % 4],
                                roots.get(b),
                                roots.get(a),
                                body,
                                tip,
                                0,
                                0,
                                1,
                                1);
                }
                if (len < 3 || mask != 0) continue;
                // Tapered locks sweep in the parting direction, turning down at the hairline.
                double noise = ((i * 47) % 23) / 22., phase = (x + .6 * y) * .8;
                double bend =
                        switch (texture) {
                            case 1 -> .17 * Math.sin(phase * 2);
                            case 2 -> .19 * Math.sin(phase);
                            default -> -.05;
                        };
                for (int n = 0; n < 2; n++) {
                    double u = .32 + n * .42, v = .29 + noise * .09;
                    Vec3 a = at(q, u - .19, v), b = at(q, u + .18, v);
                    Vec3 normal = NORMAL[f],
                            t = at(q, u + bend, v + .48).add(normal.scale(.058 + noise * .047));
                    Vec3 end = at(q, u - .13 + bend, .90 + noise * .09).add(normal.scale(.024));
                    Vec3 left = t.add(RIGHT[f].scale(-.12)), right = t.add(RIGHT[f].scale(.12));
                    quad(a, b, right, left, body, tip, 0, 0, 1, .65);
                    quad(left, right, end, end, tip, tip, 0, .65, 1, 1);
                }
            }
    }

    private static Vec3 at(Vec3[] q, double u, double v) {
        return q[0].lerp(q[1], u).lerp(q[3].lerp(q[2], u), v);
    }

    private void addPatch(
            Vec3[] q, double u, double v, double U, double V, int body, int tip, int x, int y) {
        quad(
                at(q, u, v), at(q, U, v), at(q, U, V), at(q, u, V), body, tip, (x + u) / 8.,
                (y + v) / 8., (x + U) / 8., (y + V) / 8.);
    }

    private record Quad(
            Vec3 a,
            Vec3 b,
            Vec3 c,
            Vec3 d,
            Vec3 normal,
            int root,
            int tip,
            float u,
            float v,
            float U,
            float V) {}

    private void quad(
            Vec3 a,
            Vec3 b,
            Vec3 c,
            Vec3 d,
            int root,
            int tip,
            double u,
            double v,
            double U,
            double V) {
        Vec3 n = b.subtract(a).cross(c.subtract(a)).normalize();
        // The face definitions wind outwards in the local Y-down coordinate system.
        quads.add(new Quad(a, b, c, d, n, root, tip, (float) u, (float) v, (float) U, (float) V));
    }

    void render(PoseStack p, MultiBufferSource out, int light) {
        var b =
                Mesh.buffer(
                        out,
                        switch (texture) {
                            case 1 -> Mesh.CURL;
                            case 2 -> Mesh.WAVE;
                            default -> Mesh.FIBRE;
                        });
        var pose = p.last();
        for (Quad q : quads) {
            vertex(pose, b, q.a, q.normal, q.u, q.v, q.root, light);
            vertex(pose, b, q.b, q.normal, q.U, q.v, q.root, light);
            vertex(pose, b, q.c, q.normal, q.U, q.V, q.tip, light);
            vertex(pose, b, q.d, q.normal, q.u, q.V, q.tip, light);
        }
    }

    private static void vertex(
            PoseStack.Pose p,
            VertexConsumer b,
            Vec3 v,
            Vec3 n,
            float u,
            float t,
            int rgb,
            int light) {
        b.addVertex(p, (float) v.x, (float) v.y, (float) v.z)
                .setColor(0xff000000 | rgb)
                .setUv(u, t)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(p, (float) n.x, (float) n.y, (float) n.z);
    }

    record Hit(int cell, int fine, double distance, Vec3 point) {}

    Hit pick(Vec3 eye, Vec3 dir) {
        double nearest = Double.POSITIVE_INFINITY;
        var skin =
                new net.minecraft.world.phys.AABB(-4, -4, -4, 4, 4, 4)
                        .clip(eye, eye.add(dir.scale(160)));
        if (skin.isPresent()) nearest = skin.get().distanceTo(eye) + .08;
        Hit result = null;
        for (int i = 0; i < Hair.COUNT; i++)
            if (shell[i] != null) {
                if (NORMAL[Hair.face(i)].dot(eye.subtract(shell[i][0])) < -1) continue;
                Vec3[] q = shell[i];
                for (int j = 0; j < 2; j++) {
                    Vec3 a = q[0],
                            ab = q[1 + j].subtract(a),
                            ac = q[2 + j].subtract(a),
                            p = dir.cross(ac);
                    double det = ab.dot(p);
                    if (Math.abs(det) < 1e-8) continue;
                    Vec3 delta = eye.subtract(a);
                    double u = delta.dot(p) / det;
                    if (u < 0 || u > 1) continue;
                    Vec3 cross = delta.cross(ab);
                    double v = dir.dot(cross) / det;
                    if (v < 0 || u + v > 1) continue;
                    double t = ac.dot(cross) / det;
                    if (t < 0 || t >= nearest) continue;
                    nearest = t;
                    int x = Hair.col(i) * 4 + Math.clamp((int) (4 * (j == 0 ? u + v : u)), 0, 3);
                    int y = Hair.row(i) * 4 + Math.clamp((int) (4 * (j == 0 ? v : u + v)), 0, 3);
                    result =
                            new Hit(i, Hair.detailId(Hair.face(i), x, y), t, eye.add(dir.scale(t)));
                }
            }
        return result;
    }
}
