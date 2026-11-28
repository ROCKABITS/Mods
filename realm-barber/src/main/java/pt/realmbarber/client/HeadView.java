package pt.realmbarber.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.world.phys.Vec3;

/** Camera for the client mirror and booking preview. */
final class HeadView {
    double cx, cy, scale, yaw, pitch = 12;

    private Vec3 toHead(Vec3 view) {
        return view.xRot((float) Math.toRadians(-pitch)).yRot((float) Math.toRadians(-yaw));
    }

    HairSurface.Hit pick(HairSurface surface, double x, double y) {
        Vec3 origin = toHead(new Vec3((x - cx) / scale, (y - cy) / scale, 32));
        return surface.pick(origin, toHead(new Vec3(0, 0, -1)));
    }

    void transform(PoseStack p) {
        p.translate(cx, cy, 80);
        p.scale((float) scale, (float) scale, (float) scale);
        p.mulPose(Axis.XP.rotationDegrees((float) -pitch));
        p.mulPose(Axis.YP.rotationDegrees((float) yaw));
    }
}
