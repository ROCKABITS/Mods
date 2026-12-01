package pt.realmbarber.client;

import com.mojang.blaze3d.vertex.*;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.AABB;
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
        new Vec3(0, -1, 0),
        new Vec3(0, 1, 0)
    };
    private static final Vec3[] RIGHT = {
        new Vec3(1, 0, 0),
        new Vec3(0, 0, -1),
        new Vec3(-1, 0, 0),
        new Vec3(0, 0, 1),
        new Vec3(1, 0, 0),
        new Vec3(1, 0, 0)
    };
    private static final Vec3 DOWN = new Vec3(0, 1, 0);
    private static final int[] CORNER_X = {0, 1, 1, 0}, CORNER_Y = {0, 0, 1, 1};
    private static final int DETAIL = Hair.DETAIL_SIZE / Hair.SIZE;
    private static final double STEP = 1.0 / DETAIL;
    private static final double MAX_TRIM_DEPTH = .26;
    private static final Map<Hair, HairSurface> cache = new WeakHashMap<>();
    private static final int[][] corner = new int[Hair.COUNT][4];
    private static final Vec3[][] scalpCorners = new Vec3[Hair.COUNT][4];
    private static final Border[][] borders = new Border[Hair.COUNT][4];
    private static final List<Vec3> roots = new ArrayList<>();
    private static final List<List<Integer>> touching = new ArrayList<>();
    private final Vec3[][] shell = new Vec3[Hair.COUNT][];
    private final List<Quad> quads = new ArrayList<>();
    private final List<Lock> longLocks = new ArrayList<>();
    private final List<Panel> panels = new ArrayList<>();
    private final List<DrapedSection> sections = new ArrayList<>();
    private Fall lastFall;
    double lowestTip = 4, highestExtent = 8;
    private int revision = -1, texture = -1, lifted = -2, oppositeLift = -1, liftRadius;

    static Vec3 scalp(int face, double x, double y) {
        Vec3 down =
                switch (face) {
                    case Hair.TOP -> NORMAL[Hair.FRONT];
                    case Hair.BOTTOM -> NORMAL[Hair.BACK];
                    default -> DOWN;
                };
        return NORMAL[face].scale(4).add(RIGHT[face].scale(x - 4)).add(down.scale(y - 4));
    }

    private record Border(int cell, int edge) {}

    static {
        Map<Vec3, Integer> indexes = new HashMap<>();
        for (int i = 0; i < corner.length; i++) {
            for (int j = 0; j < 4; j++) {
                Vec3 p =
                        scalp(
                                Hair.face(i),
                                Hair.col(i) + CORNER_X[j],
                                Hair.row(i) + CORNER_Y[j]);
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
                scalpCorners[i][j] = roots.get(ix);
            }
        }
        for (int cell = 0; cell < corner.length; cell++)
            for (int edge = 0; edge < 4; edge++) {
                int start = corner[cell][edge], end = corner[cell][(edge + 1) % 4];
                for (int adjacent : touching.get(end))
                    for (int other = 0; other < 4; other++)
                        if (corner[adjacent][other] == end
                                && corner[adjacent][(other + 1) % 4] == start)
                            borders[cell][edge] = new Border(adjacent, other);
            }
    }

    static HairSurface of(Hair hair, int lifted) {
        return of(hair, lifted, -1, 0);
    }

    static HairSurface of(Hair hair, int lifted, int oppositeLift, int radius) {
        HairSurface mesh = cache.computeIfAbsent(hair, k -> new HairSurface());
        if (mesh.revision != hair.revision()
                || mesh.texture != hair.texture
                || mesh.lifted != lifted
                || mesh.oppositeLift != oppositeLift
                || mesh.liftRadius != radius) {
            mesh.oppositeLift = oppositeLift;
            mesh.liftRadius = radius;
            mesh.build(hair, lifted);
        }
        return mesh;
    }

    private void build(Hair h, int raised) {
        revision = h.revision();
        texture = h.texture;
        lifted = raised;
        quads.clear();
        longLocks.clear();
        panels.clear();
        sections.clear();
        lastFall = null;
        lowestTip = 4;
        highestExtent = 8;
        Vec3[] points = new Vec3[roots.size()];
        Vec3[] trimmed = new Vec3[roots.size()];
        for (int k = 0; k < points.length; k++) {
            Vec3 p = roots.get(k);
            double lengths = 0, boosts = 0;
            int count = 0;
            boolean lift = false, facialHair = false;
            for (int i : touching.get(k)) {
                if (!Hair.hasDefaultHair(i)) {
                    if (h.length(i) == 0) continue;
                    facialHair = true;
                }
                lengths += Math.min(h.length(i), Hair.CROP);
                boosts += h.volume(i);
                count++;
                if (Hair.within(raised, i, liftRadius) || Hair.within(oppositeLift, i, liftRadius))
                    lift = true;
            }
            if (count == 0) {
                points[k] = trimmed[k] = p;
                continue;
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
            if (texture == Hair.Texture.COILY.ordinal()) {
                volume += sweep * (.56 + .10 * Math.cos(p.x * 2.4) * Math.sin(p.z * 2.4));
                sweep *= .3;
            }
            // Keep newly grown stubble visible above opaque pixels of the skin's outer layer.
            Vec3 surface = facialHair ? p.scale(1.1325) : p;
            points[k] =
                    surface.add(round.scale(volume + (lift ? .95 : 0)))
                            .add(-.65 * sweep, 0, .32 * sweep);
            if (boosts > 0) {
                var outward = new Vec3(.64 * round.x, Math.min(-.20, round.y), .64 * round.z);
                points[k] = points[k].add(outward.scale(.43 * boosts / count));
                highestExtent = Math.max(highestExtent, .4 - points[k].y);
            }
            // Leave a layer of hair under the line, following the same contour at the seams.
            double thickness = points[k].distanceTo(surface);
            double depth = Math.min(MAX_TRIM_DEPTH, thickness * .35);
            trimmed[k] = points[k].lerp(surface, depth / thickness);
        }
        for (int i = 0; i < Hair.COUNT; i++) {
            int f = Hair.face(i), x = Hair.col(i), y = Hair.row(i), len = h.length(i);
            int mask = h.lines(i);
            Vec3[] q = shell[i] = new Vec3[4];
            Vec3[] shortHair = len > 0 && mask != 0 ? new Vec3[4] : null;
            for (int j = 0; j < 4; j++) {
                int k = corner[i][j];
                q[j] = len > 0 ? points[k] : scalpCorners[i][j].add(NORMAL[f].scale(.025));
                if (shortHair != null) shortHair[j] = trimmed[k];
            }
            if (len == 0) continue;
            int body = h.colour(i), tip = h.tipColour(i);
            if (mask == 0) {
                addPatch(q, 0, 0, 1, 1, body, tip, x, y);
                for (int edge = 0; edge < 4; edge++)
                    if (!hasHair(h, borders[i][edge]))
                        addWall(q, scalpCorners[i], 0, 0, 1, edge, body, tip);
            } else {
                addTrimmedCell(h, i, mask, q, shortHair, body, tip);
            }
            if (h.form(i) != 0 && mask != 0xffff) {
                addStyledLock(i, len, h.form(i), at(q, .5, .5), body, tip);
                continue;
            }
            if (len > Hair.CROP && mask != 0xffff) {
                double reach = (len - Hair.CROP) / (double) (Hair.MAX - Hair.CROP);
                Vec3 start = at(q, .5, .55);
                // Crown locks part around the head; a beard falls in front of the chest.
                Vec3 outward =
                        switch (f) {
                            case Hair.TOP -> x < 4 ? NORMAL[Hair.LEFT] : NORMAL[Hair.RIGHT];
                            case Hair.BOTTOM -> NORMAL[Hair.FRONT];
                            default -> NORMAL[f];
                        };
                Vec3 across = DOWN.cross(outward).normalize();
                double distance = Math.max(.12, 5.35 - start.dot(outward));
                Vec3 rim = start.add(outward.scale(distance * Math.min(1, 6 * reach)));
                // Carry side locks outside the shoulder, where they remain visible on a worn style.
                if (Math.abs(outward.x) > .5 && Math.abs(rim.z) < 3.2)
                    rim =
                            rim.add(
                                    0,
                                    0,
                                    (Math.copySign(3.2, rim.z) - rim.z) * Math.min(1, 6 * reach));
                longLocks.add(new Lock(i, start, rim, across, reach, body, tip, 0, 0));
                lowestTip = Math.max(lowestTip, Fall.STANDING.drop(rim, reach).y);
            }
            if (len < 3 || mask != 0) continue;
            // Tapered locks sweep in the parting direction, turning down at the hairline.
            double noise = ((i * 47) % 23) / 22., phase = (x + .6 * y) * .8;
            double bend =
                    switch (texture) {
                        case 1 -> .17 * Math.sin(phase * 2);
                        case 2 -> .19 * Math.sin(phase);
                        case 3 -> .25 * Math.sin(phase * 3);
                        default -> -.05;
                    };
            for (int n = 0; n < 2; n++) {
                double u = .32 + n * .42, v = .29 + noise * .09;
                Vec3 a = at(q, u - .19, v), b = at(q, u + .18, v);
                Vec3 normal = NORMAL[f],
                        t = at(q, u + bend, v + .48).add(normal.scale(
                                texture == Hair.Texture.COILY.ordinal()
                                        ? .13 + noise * .13 : .058 + noise * .047));
                Vec3 end = at(q, u - .13 + bend, .90 + noise * .09).add(normal.scale(.024));
                Vec3 left = t.add(RIGHT[f].scale(-.12)), right = t.add(RIGHT[f].scale(.12));
                quad(a, b, right, left, body, tip, 0, 0, 1, .65);
                quad(left, right, end, end, tip, tip, 0, .65, 1, 1);
            }
        }
    }

    private void addStyledLock(int cell, int length, int form, Vec3 root, int body, int tips) {
        int face = Hair.face(cell), column = Hair.col(cell), row = Hair.row(cell);
        Vec3 outward = switch (face) {
            case Hair.TOP -> row <= 1 ? NORMAL[Hair.FRONT]
                    : row >= 6 ? NORMAL[Hair.BACK] : NORMAL[column < 4 ? Hair.LEFT : Hair.RIGHT];
            case Hair.BOTTOM -> NORMAL[Hair.FRONT];
            default -> NORMAL[face];
        };
        double reach = Math.max(0, length - Hair.CROP) / (double) (Hair.MAX - Hair.CROP);
        int shortLength = Math.min(Hair.CROP, length) - Hair.MIN_STYLE_LENGTH;
        double outwardDistance = .30 + .16 * shortLength;
        outwardDistance += Math.max(0, 5.35 - root.dot(outward)) * Math.min(.9, 3 * reach);
        Vec3 rim = root.add(outward.scale(outwardDistance)).add(NORMAL[face].scale(.12));
        double drop = .26 + .23 * shortLength;
        var lock = new Lock(cell, root, rim, DOWN.cross(outward).normalize(), reach,
                body, tips, form, drop);
        longLocks.add(lock);
        lowestTip = Math.max(lowestTip, styledTip(lock, Fall.STANDING).y + .34);
    }

    private static boolean hasHair(Hair hair, Border border) {
        return border != null && hair.length(border.cell) > 0;
    }

    private static boolean isTrimmed(int mask, int x, int y) {
        return (mask & (1 << (y * DETAIL + x))) != 0;
    }

    private void addTrimmedCell(
            Hair hair, int cell, int mask, Vec3[] full, Vec3[] trimmed, int body, int tip) {
        Vec3[] base = scalpCorners[cell];
        int stubble = Mesh.shade(body, .76);
        for (int y = 0; y < DETAIL; y++)
            for (int x = 0; x < DETAIL; x++) {
                boolean cut = isTrimmed(mask, x, y);
                Vec3[] patch = cut ? trimmed : full;
                double u = x * STEP, v = y * STEP;
                addPatch(patch, u, v, u + STEP, v + STEP,
                        cut ? stubble : body, cut ? stubble : tip, Hair.col(cell), Hair.row(cell));

                for (int edge = 0; edge < 4; edge++) {
                    int next = (edge + 1) % 4;
                    int dx = CORNER_X[next] - CORNER_X[edge], dy = CORNER_Y[next] - CORNER_Y[edge];
                    int nx = x + dy, ny = y - dx;
                    boolean adjacentCut;
                    if (nx >= 0 && nx < DETAIL && ny >= 0 && ny < DETAIL) {
                        adjacentCut = isTrimmed(mask, nx, ny);
                    } else {
                        Border border = borders[cell][edge];
                        if (!hasHair(hair, border)) {
                            addWall(patch, base, u, v, STEP, edge, cut ? stubble : body, tip);
                            continue;
                        }
                        // Adjacent cells traverse the shared edge in opposite directions.
                        int step = x * dx + y * dy + (dx < 0 || dy < 0 ? DETAIL - 1 : 0);
                        int at = DETAIL - 1 - step, from = border.edge, to = (from + 1) % 4;
                        int otherX = CORNER_X[from] * (DETAIL - 1 - at) + CORNER_X[to] * at;
                        int otherY = CORNER_Y[from] * (DETAIL - 1 - at) + CORNER_Y[to] * at;
                        adjacentCut = isTrimmed(hair.lines(border.cell), otherX, otherY);
                    }
                    if (cut && !adjacentCut)
                        addWall(full, trimmed, u, v, STEP, edge, body, stubble);
                }
            }
    }

    private void addWall(Vec3[] high, Vec3[] low, double u, double v, double size,
                         int edge, int body, int tip) {
        int next = (edge + 1) % 4;
        double startU = u + CORNER_X[edge] * size, startV = v + CORNER_Y[edge] * size;
        double endU = u + CORNER_X[next] * size, endV = v + CORNER_Y[next] * size;
        quad(at(high, startU, startV), at(high, endU, endV),
                at(low, endU, endV), at(low, startU, startV), body, tip, 0, 0, 1, 1);
    }

    /** Local plane of the feet. In the world its normal includes the head's pitch and roll. */
    record Fall(Vec3 down, double floor) {
        static final Fall STANDING = new Fall(DOWN, 28);

        static Fall atWorldFloor(PoseStack pose, double cameraY, double feetY) {
            var matrix = pose.last().pose();
            var worldY = new Vec3(matrix.m01(), matrix.m11(), matrix.m21());
            double scale = worldY.length();
            if (scale < 1e-7) return STANDING;
            return new Fall(worldY.scale(-1 / scale), (cameraY + matrix.m31() - feetY) / scale);
        }

        Vec3 drop(Vec3 anchor, double fraction) {
            return anchor.add(down.scale((floor - anchor.dot(down)) * fraction));
        }
    }

    private record Lock(int cell, Vec3 start, Vec3 rim, Vec3 across, double reach,
                        int body, int tip, int form, double shortDrop) {}

    private record Panel(int cell, Vec3[] corners, Quad quad) {}

    private record DrapedSection(int first, int end, AABB bounds, Lock lock) {
        Vec3 offset(Fall fall, HairMotion.Sway sway) {
            if (sway == HairMotion.Sway.STILL) return Vec3.ZERO;
            return sway.offset(lock.rim, lock.across.cross(DOWN), fall.down,
                    lock.reach, lock.shortDrop, Hair.Form.thickness(lock.form));
        }
    }

    boolean hasFallingHair() {
        return !longLocks.isEmpty();
    }

    private void drape(Fall fall) {
        if (longLocks.isEmpty() || fall.equals(lastFall)) return;
        panels.clear();
        sections.clear();
        lastFall = fall;
        for (var lock : longLocks) {
            int first = panels.size();
            Vec3 tip = lock.form == 0 ? fall.drop(lock.rim, lock.reach) : styledTip(lock, fall);
            if (lock.form == 0) drapeLoose(lock, fall);
            else drapeStyled(lock, tip);
            var bounds = new AABB(lock.start, tip).minmax(new AABB(lock.rim, lock.rim)).inflate(.65);
            sections.add(new DrapedSection(first, panels.size(), bounds, lock));
        }
    }

    private void drapeLoose(Lock lock, Fall fall) {
        Vec3 width = lock.across.scale(.51);
        Vec3 left = lock.start.subtract(width), right = lock.start.add(width);
        Vec3 edgeL = lock.rim.subtract(width), edgeR = lock.rim.add(width);
        addPanel(lock, left, right, edgeR, edgeL, 0, .15);
        // Project both edges separately; even a tilted head finishes at the feet.
        Vec3 tipL = fall.drop(lock.rim.subtract(width.scale(.50)), lock.reach);
        Vec3 tipR = fall.drop(lock.rim.add(width.scale(.50)), lock.reach);
        Vec3 midL = edgeL.lerp(tipL, .55), midR = edgeR.lerp(tipR, .55);
        addPanel(lock, edgeL, edgeR, midR, midL, .15, .65);
        addPanel(lock, midL, midR, tipR, tipL, .65, 1);
    }

    private static Vec3 styledTip(Lock lock, Fall fall) {
        return fall.drop(lock.rim, lock.reach).add(fall.down.scale(lock.shortDrop * (1 - lock.reach)));
    }

    private void drapeStyled(Lock lock, Vec3 tip) {
        Hair.Form form = Hair.Form.fromValue(lock.form);
        double radius = .11 + .086 * Hair.Form.thickness(lock.form);
        Vec3 end = tip.subtract(lock.start);
        Vec3 direction = end.normalize();
        Vec3 aligned = lock.across.subtract(direction.scale(lock.across.dot(direction))).normalize();
        Vec3 across = aligned.lengthSqr() < .5
                ? direction.cross(NORMAL[Hair.FRONT]).normalize() : aligned;
        Vec3 depth = direction.cross(across);
        if (form == Hair.Form.LOCS) {
            double phase = (lock.cell % 7) * .75;
            tube(lock, tip, across, depth, radius, 6, 6, t -> {
                double sway = Math.sin(2 * Math.PI * t + phase) * Math.sin(Math.PI * t);
                return across.scale(sway * .13);
            });
            return;
        }
        boolean braid = form == Hair.Form.BRAIDS;
        int strands = braid ? 3 : 2;
        int segments = Math.clamp(6 + (int) end.length(), 8, 15);
        double turns = segments / 7.5;
        for (int strand = 0; strand < strands; strand++) {
            double phase = (2 * Math.PI * strand) / strands;
            double strandRadius = radius * (braid ? .53 : .61);
            tube(lock, tip, across, depth, strandRadius, 4, segments, t -> {
                double angle = phase + 2 * Math.PI * turns * t;
                double wrap = Math.min(1, .2 + Math.min(t, 1 - t) * 7);
                double lateral = Math.cos(angle) * (braid ? .72 : .56);
                double layer = braid ? .5 * Math.sin(2 * angle) : .56 * Math.sin(angle);
                return across.scale(lateral * radius * wrap)
                        .add(depth.scale(layer * radius * wrap));
            });
        }
    }

    private void tube(Lock lock, Vec3 tip, Vec3 across, Vec3 depth, double radius,
                      int sides, int segments, java.util.function.DoubleFunction<Vec3> offset) {
        var directions = new Vec3[sides];
        for (int side = 0; side < sides; side++) {
            double angle = (2 * Math.PI * side) / sides;
            directions[side] = across.scale(Math.cos(angle)).add(depth.scale(Math.sin(angle)));
        }
        Vec3[] previous = null;
        for (int ring = 0; ring <= segments; ring++) {
            double t = (double) ring / segments;
            Vec3 centre = t < .24 ? lock.start.lerp(lock.rim, t / .24)
                    : lock.rim.lerp(tip, (t - .24) / .76);
            centre = centre.add(offset.apply(t));
            double taper = ring == 0 ? .50 : ring == segments ? .52 : ring == segments - 1 ? .86 : 1;
            var vertices = new Vec3[sides];
            for (int side = 0; side < sides; side++)
                vertices[side] = centre.add(directions[side].scale(radius * taper));
            if (previous != null) {
                for (int side = 0; side < sides; side++) {
                    int next = (side + 1) % sides;
                    addPanel(lock, previous[side], previous[next], vertices[next], vertices[side],
                            (double) (ring - 1) / segments, t);
                }
            }
            previous = vertices;
        }
        for (int i = 1; i < sides - 1; i++)
            addPanel(lock, previous[0], previous[i], previous[i + 1], previous[i + 1], 1, 1);
    }

    private void addPanel(Lock lock, Vec3 a, Vec3 b, Vec3 c, Vec3 d, double v, double end) {
        Vec3 n = b.subtract(a).cross(c.subtract(a));
        if (n.lengthSqr() < 1e-10) return;
        var q =
                new Quad(
                        a,
                        b,
                        c,
                        d,
                        n.normalize(),
                        v == 1 ? lock.tip : lock.body,
                        end == 1 ? lock.tip : lock.body,
                        0,
                        (float) v,
                        1,
                        (float) end);
        panels.add(new Panel(lock.cell, new Vec3[] {a, b, c, d}, q));
    }

    private static Vec3 at(Vec3[] q, double u, double v) {
        return q[0].lerp(q[1], u).lerp(q[3].lerp(q[2], u), v);
    }

    private void addPatch(
            Vec3[] q, double u, double v, double U, double V, int body, int tip, int x, int y) {
        quad(
                at(q, u, v),
                at(q, U, v),
                at(q, U, V),
                at(q, u, V),
                body,
                tip,
                (x + u) / 8.,
                (y + v) / 8.,
                (x + U) / 8.,
                (y + V) / 8.);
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

    void render(PoseStack p, MultiBufferSource out, int light, Fall fall) {
        render(p, out, light, fall, HairMotion.Sway.STILL);
    }

    void render(PoseStack p, MultiBufferSource out, int light, Fall fall, HairMotion.Sway sway) {
        drape(fall);
        var b =
                Mesh.buffer(
                        out,
                        switch (texture) {
                            case 1 -> Mesh.CURL;
                            case 2 -> Mesh.WAVE;
                            case 3 -> Mesh.CURL;
                            default -> Mesh.FIBRE;
                        });
        emit(p.last(), b, light, fall, sway);
    }

    void emit(PoseStack.Pose pose, VertexConsumer b, int light) {
        emit(pose, b, light, Fall.STANDING, HairMotion.Sway.STILL);
    }

    private void emit(PoseStack.Pose pose, VertexConsumer b, int light, Fall fall,
                      HairMotion.Sway sway) {
        for (Quad q : quads) draw(pose, b, q, light, Vec3.ZERO);
        for (var section : sections) {
            Vec3 offset = section.offset(fall, sway);
            for (int i = section.first; i < section.end; i++)
                draw(pose, b, panels.get(i).quad, light, offset);
        }
    }

    // Keep roots in place and let the free end take most of the movement.
    private static double bend(float along) {
        return along * along;
    }

    private static void draw(PoseStack.Pose pose, VertexConsumer b, Quad q, int light, Vec3 offset) {
        double near = bend(q.v), far = bend(q.V);
        vertex(pose, b, q.a, q.normal, q.u, q.v, q.root, light, offset, near);
        vertex(pose, b, q.b, q.normal, q.U, q.v, q.root, light, offset, near);
        vertex(pose, b, q.c, q.normal, q.U, q.V, q.tip, light, offset, far);
        vertex(pose, b, q.d, q.normal, q.u, q.V, q.tip, light, offset, far);
    }

    private static void vertex(
            PoseStack.Pose p,
            VertexConsumer b,
            Vec3 v,
            Vec3 n,
            float u,
            float t,
            int rgb,
            int light,
            Vec3 offset,
            double weight) {
        b.addVertex(p, (float) (v.x + offset.x * weight), (float) (v.y + offset.y * weight),
                        (float) (v.z + offset.z * weight))
                .setColor(0xff000000 | rgb)
                .setUv(u, t)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(p, (float) n.x, (float) n.y, (float) n.z);
    }

    record Hit(int cell, int fine, double distance, Vec3 point, boolean hanging) {}

    Hit pick(Vec3 eye, Vec3 dir) {
        return pick(eye, dir, Fall.STANDING);
    }

    Hit pick(Vec3 eye, Vec3 dir, Fall fall) {
        return pick(eye, dir, fall, HairMotion.Sway.STILL);
    }

    Hit pick(Vec3 eye, Vec3 dir, Fall fall, HairMotion.Sway sway) {
        drape(fall);
        double nearest = Double.POSITIVE_INFINITY;
        Vec3 end = eye.add(dir.scale(160));
        var skin = new AABB(-4, -4, -4, 4, 4, 4).clip(eye, end);
        if (skin.isPresent()) nearest = skin.get().distanceTo(eye) + .08;
        Hit result = null;
        for (int i = 0; i < Hair.COUNT; i++)
            if (shell[i] != null) {
                if (NORMAL[Hair.face(i)].dot(eye.subtract(shell[i][0])) < -1) continue;
                var h = intersect(i, shell[i], eye, dir, nearest, false);
                if (h != null) {
                    result = h;
                    nearest = h.distance;
                }
            }
        for (var section : sections) {
            Vec3 offset = section.offset(fall, sway);
            var bounds = offset == Vec3.ZERO ? section.bounds : section.bounds.expandTowards(offset);
            if (!bounds.contains(eye) && bounds.clip(eye, end).isEmpty()) continue;
            for (int i = section.first; i < section.end; i++) {
                var panel = panels.get(i);
                var h = intersect(panel.cell, movedCorners(panel, offset), eye, dir, nearest, true);
                if (h != null) {
                    result = h;
                    nearest = h.distance;
                }
            }
        }
        return result;
    }

    private static Vec3[] movedCorners(Panel panel, Vec3 offset) {
        if (offset == Vec3.ZERO) return panel.corners;
        Quad q = panel.quad;
        Vec3 near = offset.scale(bend(q.v)), far = offset.scale(bend(q.V));
        return new Vec3[] {q.a.add(near), q.b.add(near), q.c.add(far), q.d.add(far)};
    }

    private static Hit intersect(int i, Vec3[] q, Vec3 eye, Vec3 dir, double nearest, boolean hanging) {
        Hit result = null;
        for (int j = 0; j < 2; j++) {
            Vec3 a = q[0], ab = q[1 + j].subtract(a), ac = q[2 + j].subtract(a), p = dir.cross(ac);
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
            result = new Hit(i, Hair.detailId(Hair.face(i), x, y), t, eye.add(dir.scale(t)), hanging);
        }
        return result;
    }
}
