package fr.guimex.redstoneengineering.client.workbench;

import fr.guimex.redstoneengineering.client.overlay.Overlay;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.List;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Repères visuels locaux. Les étapes sont observées, aucune pose ni chargement de chunk. */
final class Guidance {
    private static final List<BlockPos> targets = new ArrayList<>();
    private static boolean lesson;
    private static @NonNull Direction output=Direction.EAST;
    private static @NonNull String status="";
    static String status() { return status; }
    private Guidance() {}

    static void register() {
        LocalPolicy.register();
        Overlay.line("guide",()->status);
        ClientTickEvents.END_CLIENT_TICK.register(Guidance::tick);
    }

    static void clear() {
        targets.clear();
        lesson=false;
        status="";
    }

    private static boolean allowed(Minecraft client) {
        var server=client.getSingleplayerServer();
        return server!=null && !server.isPublished() && Permissions.allowed(Right.MEASURE)
                && (!lesson || Permissions.allowed(Right.STUDY) && Workbench.hintsAllowed());
    }

    static void navigate(Panel p,List<BlockPos> points) {
        clear();
        if (points.isEmpty() || !allowed(Minecraft.getInstance())) {
            p.message(tr("Aucun point enregistré dans cette dimension","No points saved in this dimension"));
            return;
        }
        targets.addAll(points);
        Overlay.enable("guide",true);
        p.onClose();
    }

    static void lesson(Panel p) {
        if (!Workbench.hintsAllowed()) return;
        p.text(tr("Aligne trois blocs. Regarde du premier vers le dernier. Pose un fil, un répéteur et une lampe. Sur un répéteur neuf, deux clics droits donnent 3 RT (0,3 s).",
                "Line up three blocks. Look from the first to the last. Place dust, a repeater and a lamp. Right-click a fresh repeater twice for 3 RT (0.3 s)."));
        p.primary(tr("Guider la construction","Guide construction"),()->{
            var client=Minecraft.getInstance();
            var player=client.player;
            if (player==null || !Workbench.hintsAllowed() || !allowed(client) || !(client.hitResult instanceof BlockHitResult hit)
                    || hit.getType()!=HitResult.Type.BLOCK) {
                p.message(tr("Vise le support en solo privé","Aim at a support in private solo"));
                return;
            }
            clear();
            lesson=true;
            output=player.getDirection();
            for(int i=0;i<3;i++) targets.add(hit.getBlockPos().relative(output,i));
            Overlay.enable("guide",true);
            p.onClose();
        });
        if (lesson) {
            p.text(status);
            p.button(tr("Arrêter le guide","End guide"),()->{clear();p.refresh();});
        }
    }

    private static void tick(Minecraft client) {
        if (targets.isEmpty()) return;
        var level=client.level;
        var player=client.player;
        if (level==null || player==null || !allowed(client)) {clear();return;}
        if (Workbench.hidden() || client.gui.screen()!=null || !Overlay.enabled("guide")) return;
        var eye=player.getEyePosition();
        try (var _ = client.collectPerTickGizmos()) {
            if (!lesson) {
                var point=targets.getFirst();
                status=point.toShortString()+" · "+Math.round(eye.distanceTo(Vec3.atCenterOf(point)))+" m";
                for (int i=0;i<targets.size();i++) {
                    var pos=java.util.Objects.requireNonNull(targets.get(i));
                    if (eye.distanceToSqr(Vec3.atCenterOf(pos))<=4096)
                        draw(pos, i==0?0xFFFFB362:0xFF76DCCE, "#"+(i+1));
                }
                return;
            }
            for (int i=0;i<3;i++) {
                var pos=java.util.Objects.requireNonNull(targets.get(i));
                if (eye.distanceToSqr(Vec3.atCenterOf(pos))>4096 ||
                        !level.getChunkSource().hasChunk(pos.getX()>>4,pos.getZ()>>4)) {
                    status=tr("Approche-toi du support","Move closer to the support")+" · "+pos.toShortString();
                    return;
                }
                if (!level.getBlockState(pos).isFaceSturdy(level,pos,Direction.UP)) {
                    status=tr("Vise le dessus d’un bloc solide","Aim at the top of a solid block")+" "+(i+1)+"/3";
                    draw(pos,0xFFFFB362,status);
                    return;
                }
            }
            for (int i=0;i<3;i++) {
                var pos=targets.get(i).above();
                var state=level.getBlockState(pos);
                String correction=switch(i) {
                    case 0 -> state.is(Blocks.REDSTONE_WIRE)?"":tr("Poudre","Dust");
                    case 1 -> !state.is(Blocks.REPEATER)?tr("Répéteur","Repeater"):
                            state.getValue(DiodeBlock.FACING)==output?tr("Inverse le sens","Reverse direction"):
                            state.getValue(DiodeBlock.FACING)!=output.getOpposite()?tr("Sortie du côté de la flèche","The arrow points to the output"):
                            state.getValue(RepeaterBlock.DELAY)!=3?tr("Règle sur 3 RT (0,3 s)","Set the delay to 3 RT (0.3 s)"):"";
                    default -> state.is(Blocks.REDSTONE_LAMP)?"":tr("Lampe","Lamp");
                };
                if (!correction.isEmpty()) {
                    status=(i+1)+"/3 · "+correction;
                    if (i==1 && (!state.is(Blocks.REPEATER) || state.getValue(DiodeBlock.FACING)!=output.getOpposite())) {
                        var lamp = targets.getLast().above();
                        Gizmos.cuboid(new AABB(lamp).inflate(.006), GizmoStyle.stroke(0xFF76DCCE,2f));
                        var from = Vec3.atCenterOf(pos).add(0,.15,0);
                        var to = Vec3.atCenterOf(lamp).add(0,.15,0);
                        var direction = to.subtract(from);
                        var side = direction.cross(new Vec3(0,1,0)).scale(.26);
                        var fork = to.subtract(direction.scale(.38));
                        Gizmos.line(from,to,0xFFFF9700,6f);
                        Gizmos.line(fork.add(side),to,0xFFFF9700,6f);
                        Gizmos.line(fork.subtract(side),to,0xFFFF9700,6f);
                    }
                    draw(pos,state.isAir()?0xFF76DCCE:0xFFFFE367,status);
                    return;
                }
            }
            var lamp = targets.getLast().above();
            boolean lit = level.getBlockState(lamp).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT);
            status=lit ? tr("Lampe allumée","Lamp lit") : tr("Montage conforme","Layout correct");
            draw(lamp,0xFF76DCCE,status);
        }
    }

    private static void draw(@NonNull BlockPos pos,int color,@NonNull String text) {
        Gizmos.cuboid(new AABB(pos).inflate(.01),GizmoStyle.strokeAndFill(color,2f,(color&0xFFFFFF)|0x2A000000));
        var level = Minecraft.getInstance().level;
        int ink = lesson && level != null ? (level.isDarkOutside() ? 0xFFFFE6A7 : 0xFF182534) : color;
        // À courte distance le haut du bloc peut déjà toucher le bord de l’écran.
        var center = Vec3.atCenterOf(pos);
        var player = Minecraft.getInstance().player;
        double lift = .8;
        if (!lesson && player != null)
            lift = Math.clamp(player.getEyePosition().distanceTo(center) * .19, .35, .8);
        Gizmos.billboardText(text, center.add(0,lift,0),
                TextGizmo.Style.forColorAndCentered(ink).withScale(TextGizmo.Style.DEFAULT_SCALE * 1.15f));
    }
}
