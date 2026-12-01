package pt.realmbarber.client;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;

import pt.realmbarber.Hair;

class HairSurfaceTest {
    @Test
    void crosshairCanSelectEachBareCellIncludingTheUnderside() {
        Hair h = new Hair();
        for (int i = 0; i < Hair.COUNT; i++) h.apply(Hair.Stroke.RAZOR, i, 0);
        var surface = HairSurface.of(h, -1);
        for (int i = 0; i < Hair.COUNT; i++) {
            int f = Hair.face(i);
            var normal = HairSurface.NORMAL[f];
            var point = HairSurface.scalp(f, Hair.col(i) + .43, Hair.row(i) + .55);
            var hit = surface.pick(point.add(normal.scale(16)), normal.scale(-1));
            assertNotNull(hit);
            assertEquals(i, hit.cell());
            assertEquals(i, Hair.detailCell(hit.fine()));
        }
    }

    @Test
    void crownVolumeRaisesTheSurfaceWithoutExtendingHairBelowTheHead() {
        var hair = new Hair();
        var eye = new Vec3(.5, -24, .5);
        var down = new Vec3(0, 1, 0);
        var surface = HairSurface.of(hair, -1);
        var before = surface.pick(eye, down);
        assertNotNull(before);
        double lowest = surface.lowestTip;
        int crown = before.cell();
        Hair.forEachLock(crown, 2, i -> {
            for (int n = 0; n < Hair.MAX_VOLUME; n++)
                hair.apply(Hair.Stroke.GROW, i, Hair.GROW_VOLUME);
        });
        var raised = HairSurface.of(hair, -1);
        var after = raised.pick(eye, down);
        assertNotNull(after);
        assertFalse(after.hanging());
        assertTrue(after.distance() < before.distance() - 2);
        assertEquals(lowest, raised.lowestTip);
        assertTrue(raised.highestExtent > 8);
    }

    @Test
    void trimmerClosesTheGrooveAndJoinsCutsAcrossTheCrown() {
        var hair = new Hair();
        int crown = Hair.detailId(Hair.TOP, 13, 31);
        int forehead = Hair.detailId(Hair.FRONT, 13, 0);
        int original = renderedQuads(hair);

        assertTrue(hair.apply(Hair.Stroke.DETAIL, crown, 1));
        int singleCut = renderedQuads(hair);
        // Replace the old scalp quad and four flyaway quads with 16 patches and four walls.
        assertEquals(original - 5 + 16 + 4, singleCut);

        assertTrue(hair.apply(Hair.Stroke.DETAIL, forehead, 1));
        // Each cut keeps three walls because the two recessed patches meet along the fourth edge.
        assertEquals(original - 10 + 32 + 6, renderedQuads(Hair.load(hair.save())));
    }

    private static int renderedQuads(Hair hair) {
        var vertices = new AtomicInteger();
        var sink =
                (VertexConsumer)
                        Proxy.newProxyInstance(
                                VertexConsumer.class.getClassLoader(),
                                new Class<?>[] {VertexConsumer.class},
                                (proxy, method, args) -> {
                                    if (method.getName().equals("addVertex")) vertices.incrementAndGet();
                                    return proxy;
                                });
        HairSurface.of(hair, -1).emit(new PoseStack().last(), sink, 0);
        assertEquals(0, vertices.get() % 4);
        return vertices.get() / 4;
    }

    @Test
    void aLongBeardCanBeCutAtTheFeetButNeverBelowThem() {
        Hair h = new Hair();
        int cell = Hair.id(Hair.FRONT, 4, 6);
        for (int n = 0; n < Hair.MAX + 10; n++) h.apply(Hair.Stroke.GROW, cell, 0);
        assertEquals(Hair.MAX, h.length(cell));
        assertEquals(Hair.MAX, Hair.load(h.save()).length(cell));
        var mesh = HairSurface.of(h, -1);
        assertEquals(28, mesh.lowestTip, 1e-6);
        Vec3 dir = new Vec3(0, 0, -1);
        var hit = mesh.pick(new Vec3(.55, 27.75, 32), dir);
        assertNotNull(hit);
        assertEquals(cell, hit.cell());
        assertNull(mesh.pick(new Vec3(.55, 28.05, 32), dir));
        assertTrue(h.apply(Hair.Stroke.SHEAR, hit.cell(), Hair.MAX - 1));
        assertNull(HairSurface.of(h, -1).pick(new Vec3(.55, 27.75, 32), dir));
    }

    @Test
    void crosshairFollowsTheSwingingTipWithoutMovingItBelowTheFeet() {
        var hair = new Hair();
        int cell = Hair.id(Hair.FRONT, 4, 6);
        for (int n = 0; n < Hair.MAX; n++) hair.apply(Hair.Stroke.GROW, cell, 0);
        var mesh = HairSurface.of(hair, -1);
        var sway = new HairMotion.Sway(new Vec3(3, 0, 0), 0, 0);
        var fall = HairSurface.Fall.STANDING;
        var forward = new Vec3(0, 0, -1);
        var originalTip = new Vec3(.55, 27.75, 32);
        var swungTip = originalTip.add(3, 0, 0);

        assertNotNull(mesh.pick(originalTip, forward));
        assertNull(mesh.pick(originalTip, forward, fall, sway));
        var hit = mesh.pick(swungTip, forward, fall, sway);
        assertNotNull(hit);
        assertEquals(cell, hit.cell());
        assertNull(mesh.pick(swungTip.add(0, .30, 0), forward, fall, sway));
    }

    @Test
    void lookingDownAndCrouchingUseTheActualWorldFootPlane() {
        var pose = new PoseStack();
        double cameraY = 81.6, feetY = 80;
        pose.translate(.2, -.24, .4);
        pose.mulPose(Axis.XP.rotationDegrees(51));
        pose.scale(.0625f, -.0625f, .0625f);
        var fall = HairSurface.Fall.atWorldFloor(pose, cameraY, feetY);
        for (var point :
                java.util.List.of(new Vec3(4, -4, 3), new Vec3(-4, 4, 3), new Vec3(0, 0, -4))) {
            for (double extension : new double[] {.1, .8, 1}) {
                var tip = fall.drop(point, extension);
                var world = pose.last().pose().transformPosition(tip.toVector3f());
                assertTrue(cameraY + world.y >= feetY - 1e-5);
                if (extension == 1) assertEquals(feetY, cameraY + world.y, 1e-5);
            }
        }
    }
}
