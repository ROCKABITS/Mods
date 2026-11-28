package pt.realmbarber.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

/** Camera for the client mirror and booking preview. */
final class HeadView {
    double cx, cy, scale, yaw, pitch = 12;

    void transform(PoseStack p) {
        p.translate(cx, cy, 80);
        p.scale((float) scale, (float) scale, (float) scale);
        p.mulPose(Axis.XP.rotationDegrees((float) -pitch));
        p.mulPose(Axis.YP.rotationDegrees((float) yaw));
    }
}
