package pt.realmbarber.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.world.phys.Vec3;

import pt.realmbarber.Hair;

/**
 * Orthographic camera and its inverse. Picking intersects the very cuboids used to render each
 * lock.
 */
final class HeadView {
    double cx, cy, scale, yaw, pitch = 12;

    void transform(PoseStack p) {
        p.translate(cx, cy, 80);
        p.scale((float) scale, (float) scale, (float) scale);
        p.mulPose(Axis.XP.rotationDegrees((float) -pitch));
        p.mulPose(Axis.YP.rotationDegrees((float) yaw));
    }

    private Vec3 view(Vec3 p) {
        return p.yRot((float) Math.toRadians(yaw)).xRot((float) Math.toRadians(pitch));
    }

    // Vec3.xRot uses the opposite sign to the right-handed X rotation in PoseStack.
    private Vec3 inverse(Vec3 p) {
        return p.xRot((float) Math.toRadians(-pitch)).yRot((float) Math.toRadians(-yaw));
    }

    Vec3 project(Vec3 p) {
        var q = view(p);
        return new Vec3(cx + q.x * scale, cy + q.y * scale, q.z);
    }

    record Hit(int cell, Vec3 point) {}

    Hit pick(Hair hair, double x, double y, int lifted, double lift) {
        Vec3 origin = inverse(new Vec3((x - cx) / scale, (y - cy) / scale, 30)),
                ray = inverse(new Vec3(0, 0, -1));
        double best = intersect(origin, ray, Mesh.box(-4, -4, -4, 8, 8, 8));
        int id = -1;
        for (int i = 0; i < Hair.COUNT; i++)
            if (Hair.active(i)) {
                for (int k = 0; k < (hair.length(i) > 0 ? 2 : 1); k++) {
                    double t =
                            intersect(
                                    origin,
                                    ray,
                                    Mesh.strand(hair, i, k == 1, i == lifted ? lift : 0));
                    if (t < best) {
                        best = t;
                        id = i;
                    }
                }
            }
        return new Hit(id, id < 0 ? Vec3.ZERO : origin.add(ray.scale(best)));
    }

    private static double intersect(Vec3 o, Vec3 r, Mesh.Box b) {
        double near = 0, far = 100;
        for (int axis = 0; axis < 3; axis++) {
            double v = axis == 0 ? o.x : axis == 1 ? o.y : o.z,
                    d = axis == 0 ? r.x : axis == 1 ? r.y : r.z;
            double lo = axis == 0 ? b.x() : axis == 1 ? b.y() : b.z(),
                    hi = axis == 0 ? b.X() : axis == 1 ? b.Y() : b.Z();
            if (Math.abs(d) < 1e-7) {
                if (v < lo || v > hi) return Double.POSITIVE_INFINITY;
                continue;
            }
            double a = (lo - v) / d, c = (hi - v) / d;
            near = Math.max(near, Math.min(a, c));
            far = Math.min(far, Math.max(a, c));
            if (near > far) return Double.POSITIVE_INFINITY;
        }
        return near;
    }
}
