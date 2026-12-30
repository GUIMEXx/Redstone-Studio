package fr.guimex.redstoneengineering.client.builder;

import fr.guimex.redstoneengineering.builder.BuilderServer.Ghost;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;

import java.util.List;

/** Repères locaux remis au moteur de rendu par tick, avec test normal de profondeur. */
final class BuilderPreview {
    private static final int COPPER = 0xFFFFBA64, MINT = 0xFF52E7D1, RED = 0xFFFF685C;

    private BuilderPreview() {}

    static void draw(Minecraft client, BlockPos a, BlockPos b, List<@NonNull Ghost> ghosts) {
        var server = client.getSingleplayerServer();
        var player = client.player;
        if ((a == null && ghosts.isEmpty()) || player == null || client.level == null
                || Workbench.hidden() || server == null
                || server.isPublished() || !Permissions.allowed(Permissions.Right.MEASURE)) return;
        try (var _ = client.collectPerTickGizmos()) {
            var eye = player.getEyePosition();
            if (a != null && eye.distanceToSqr(Vec3.atCenterOf(a)) <= 4096) {
                marker(a, "A", COPPER, eye);
                if (b != null && !a.equals(b) && a.distManhattan(b) <= 64)
                    Gizmos.cuboid(AABB.encapsulatingFullBlocks(a, b).inflate(.006), GizmoStyle.strokeAndFill(MINT, 1.5f, 0x1252E7D1));
            }
            if (b != null && !java.util.Objects.equals(b, a) && eye.distanceToSqr(Vec3.atCenterOf(b)) <= 4096) marker(b, "B", MINT, eye);
            for (var ghost : ghosts) {
                var cell = ghost.pos();
                if (eye.distanceToSqr(Vec3.atCenterOf(cell)) > 4096) continue;
                int color = ghost.remove() ? RED : ghost.tint()!=0 ? ghost.tint() : MINT;
                double height = ghost.low() ? .135 : .95;
                Gizmos.cuboid(new AABB(.045,.018,.045,.955,height,.955).move(cell),
                        GizmoStyle.strokeAndFill(color, 2f, (color & 0xFFFFFF) | 0x55000000));
                var facing = ghost.output();
                if (facing != null) {
                    var center = Vec3.atBottomCenterOf(cell).add(0, height + .075, 0);
                    var tip = new Vec3(.36 * facing.getStepX(), 0, .36 * facing.getStepZ());
                    Gizmos.arrow(center.subtract(tip), center.add(tip), COPPER, 3f);
                    if (ghost.delay()>0 && eye.distanceToSqr(center)<144) {
                        Gizmos.billboardText(ghost.delay()+" RT", center.add(0,.23,0),
                                TextGizmo.Style.forColorAndCentered(COPPER).withScale(TextGizmo.Style.DEFAULT_SCALE*.75f));
                    }
                }
            }
        }
    }

    private static void marker(@NonNull BlockPos pos, @NonNull String label, int color, Vec3 eye) {
        Gizmos.cuboid(new AABB(pos).inflate(.012), GizmoStyle.strokeAndFill(color, 2f, (color & 0xFFFFFF) | 0x24000000));
        var anchor = Vec3.atCenterOf(pos).add(0, .90, 0);
        float distance = (float) eye.distanceTo(anchor);
        if (distance < .5f) return;
        float scale = TextGizmo.Style.DEFAULT_SCALE * Math.min(1f, distance / 2.5f);
        Gizmos.billboardText(label, anchor, TextGizmo.Style.forColorAndCentered(color).withScale(scale));
    }
}
