package pt.realmbarber.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Client-side inertia, sampled once per entity tick and interpolated for rendering. */
final class HairMotion {
    record Sway(Vec3 travel, double yaw, double pitch) {
        static final Sway STILL = new Sway(Vec3.ZERO, 0, 0);

        Vec3 offset(Vec3 rim, Vec3 outward, Vec3 down, double reach, double shortDrop,
                    int thickness) {
            if (this == STILL) return Vec3.ZERO;
            Vec3 turn = new Vec3(rim.z * yaw, -rim.z * pitch,
                    -rim.x * yaw + (rim.y + 4 + 8 * reach) * pitch);
            Vec3 force = travel.add(turn);
            // Sway along the floor so the longest styles cannot swing through it.
            force = force.subtract(down.scale(force.dot(down)));
            Vec3 horizontalOutward = outward.subtract(down.scale(outward.dot(down))).normalize();
            double inward = Math.min(0, force.dot(horizontalOutward));
            force = force.subtract(horizontalOutward.scale(inward * .6));
            double response = thickness == 0 ? 1 : 1.17 - .19 * (thickness - 1);
            double freeLength = Math.min(1, .12 + .88 * reach + .08 * shortDrop);
            double strength = force.length();
            if (strength < 1e-6) return Vec3.ZERO;
            return force.scale(freeLength * response * (strength > 4 ? 4 / strength : 1));
        }
    }

    private static final class Spring {
        private Vec3 previous = Vec3.ZERO, value = Vec3.ZERO, velocity = Vec3.ZERO;

        void advance(Vec3 target) {
            previous = value;
            velocity = velocity.scale(.42).add(target.subtract(value).scale(.46));
            value = value.add(velocity);
            if (target.lengthSqr() == 0 && value.lengthSqr() + velocity.lengthSqr() < 1e-6) {
                previous = value = velocity = Vec3.ZERO;
            }
        }

        void reset() {
            previous = value = velocity = Vec3.ZERO;
        }

        Vec3 at(float partialTick) {
            return previous.lerp(value, partialTick);
        }
    }

    private final Spring travel = new Spring(), turn = new Spring();
    private Vec3 lastPosition;
    private int lastTick;
    private float lastYaw, lastPitch;

    void sample(int tick, Vec3 position, float yaw, float pitch) {
        if (lastPosition != null && tick == lastTick) return;
        int elapsed = tick - lastTick;
        if (lastPosition == null || elapsed <= 0 || elapsed > 4
                || position.distanceToSqr(lastPosition) > 4) {
            travel.reset();
            turn.reset();
        } else {
            Vec3 step = position.subtract(lastPosition).scale(1.0 / elapsed);
            travel.advance(new Vec3(-10 * step.x, 0, -10 * step.z));
            double yawRate = Mth.wrapDegrees(yaw - lastYaw) / elapsed;
            double pitchRate = (pitch - lastPitch) / elapsed;
            turn.advance(new Vec3(.016 * Math.clamp(yawRate, -45, 45),
                    .016 * Math.clamp(pitchRate, -35, 35), 0));
        }
        lastTick = tick;
        lastPosition = position;
        lastYaw = yaw;
        lastPitch = pitch;
    }

    Sway sway(PoseStack pose, float partialTick, float stride, float walkAmount) {
        Vec3 lag = travel.at(partialTick), rotation = turn.at(partialTick);
        double speed = lag.length();
        if (speed < 1e-3 && rotation.lengthSqr() < 1e-6) return Sway.STILL;
        var m = pose.last().pose();
        double scale = Math.sqrt(m.m00() * m.m00() + m.m01() * m.m01() + m.m02() * m.m02());
        if (scale < 1e-7) return Sway.STILL;
        Vec3 local = new Vec3(lag.x * m.m00() + lag.z * m.m02(),
                lag.x * m.m10() + lag.z * m.m12(), lag.x * m.m20() + lag.z * m.m22())
                .scale(1 / scale);
        double step = Math.min(1, speed / 2) * Math.clamp(walkAmount, 0, 1);
        local = local.add(.55 * step * Math.sin(stride * .67), 0,
                .2 * step * Math.cos(stride * 1.34));
        return new Sway(local, rotation.x, rotation.y);
    }
}
