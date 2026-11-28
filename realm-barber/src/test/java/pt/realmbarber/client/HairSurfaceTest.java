package pt.realmbarber.client;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.Test;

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
