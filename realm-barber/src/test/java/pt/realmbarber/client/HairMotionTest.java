package pt.realmbarber.client;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.Test;

class HairMotionTest {
    @Test
    void followsRunningAndTurnsAcrossTheYawBoundaryThenSettles() {
        var motion = new HairMotion();
        var pose = new PoseStack();
        motion.sample(1, Vec3.ZERO, 179, 0);
        assertSame(HairMotion.Sway.STILL, motion.sway(pose, 1, 0, 0));

        var position = new Vec3(.3, 0, 0);
        motion.sample(2, position, -179, 20);
        var swing = motion.sway(pose, 1, 0, 0);
        assertTrue(swing.travel().x < -.5);
        assertTrue(swing.yaw() > 0 && swing.yaw() < .05);
        assertTrue(swing.pitch() > .1);
        assertSame(HairMotion.Sway.STILL, motion.sway(pose, 0, 0, 0));
        motion.sample(2, position, -179, 20);
        assertEquals(swing, motion.sway(pose, 1, 0, 0));

        for (int tick = 3; tick <= 32; tick++) motion.sample(tick, position, -179, 20);
        assertSame(HairMotion.Sway.STILL, motion.sway(pose, 1, 0, 0));
        motion.sample(33, new Vec3(20, 0, 0), 50, 0);
        assertSame(HairMotion.Sway.STILL, motion.sway(pose, 1, 0, 0));
    }

    @Test
    void thinLocksSwingFartherAndTheMotionStaysParallelToTheFloor() {
        var sway = new HairMotion.Sway(new Vec3(2, 0, -3), .3, .18);
        var rim = new Vec3(3, -2, 5);
        var outward = new Vec3(0, 0, 1);
        var down = new Vec3(0, 1, 1).normalize();
        var thin = sway.offset(rim, outward, down, .7, .5, 1);
        var thick = sway.offset(rim, outward, down, .7, .5, 3);
        var shortLock = sway.offset(rim, outward, down, .1, .5, 1);
        assertTrue(thin.length() > thick.length());
        assertTrue(thin.length() > shortLock.length());
        assertEquals(0, thin.dot(down), 1e-10);
        assertEquals(0, thick.dot(down), 1e-10);
    }
}
