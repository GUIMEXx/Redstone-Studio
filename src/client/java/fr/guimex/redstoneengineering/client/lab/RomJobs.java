package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.builder.RomWriter;
import fr.guimex.redstoneengineering.lab.Assembler;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.builder.RomWriter.View;
import fr.guimex.redstoneengineering.builder.RomWriter.History;
import fr.guimex.redstoneengineering.builder.RomWriter.Phase;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.gizmos.TextGizmo;
import java.util.List;
import java.util.Comparator;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import java.util.Objects;
import java.util.function.Consumer;
import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Le serveur fournit les relevés. Le client ne transmet jamais une liste de positions à modifier. */
public final class RomJobs {
    private static volatile String problem="";
    private static volatile Assembler.Image targetWord;
    private static Screen walking;
    private RomJobs() {}

    public static View view() {
        var v=RomWriter.view(RomGuide.access());
        String issue=problem;
        if (!Permissions.allowed(Permissions.Right.BULK)) return v.problem("rights");
        return issue.isEmpty()?v:v.problem(issue);
    }

    private static void send(Consumer<@NonNull RomWriter> command) {
        send(command,null);
    }

    private static void send(Consumer<@NonNull RomWriter> command,@Nullable Consumer<String> done) {
        submit((writer,reply)->{
            command.accept(writer);
            reply.accept("");
        },done);
    }

    private static void submit(java.util.function.BiConsumer<@NonNull RomWriter,Consumer<String>> command,
                               @Nullable Consumer<String> done) {
        problem="";
        var access=RomGuide.access();
        if (access==null) {
            problem="rights";
            if (done!=null) done.accept(problem);
            return;
        }
        var client=Minecraft.getInstance();
        Consumer<String> reply=result->client.execute(()->{
            if (RomGuide.access()!=access) return;
            if (done!=null) done.accept(result);
            else problem=result;
        });
        access.server().execute(() -> {
            try { command.accept(RomWriter.session(access),reply); }
            catch (IllegalArgumentException ex) { reply.accept(String.valueOf(ex.getMessage())); }
        });
    }

    public static @Nullable History history() {
        var access=RomGuide.access();
        return access==null || !Permissions.allowed(Permissions.Right.BULK) ? null : RomWriter.history(access);
    }

    static void inspectHistory(Consumer<String> done) { submit((w,reply)->w.browse(false,true,reply),done); }
    static void historyPrevious(Consumer<String> done) { submit((w,reply)->w.browse(true,true,reply),done); }
    static void shelve(long token,Consumer<String> done) {
        send(w -> w.shelve(token),done);
    }

    public static void prepare() {
        var original=Programs.image();
        if (original==null) { problem="missing"; return; }
        try {
            var memory=RomGuide.memory();
            long revision=RomGuide.revision();
            var image=RomFill.image(memory,original);
            send(w -> w.prepareConnected(memory,image,0,false,() -> Programs.image()==original && RomGuide.revision()==revision));
        } catch (IllegalArgumentException e) { problem=String.valueOf(e.getMessage()); }
    }

    /** Cliché indépendant du programme complet. Aucune option de remplissage ne s'applique ici. */
    public static void prepareAt(Assembler.Image image,int address) {
        try {
            var memory=RomGuide.memory();
            long revision=RomGuide.revision();
            targetWord=image;
            send(w -> w.prepareConnected(memory,image,address,true,() -> RomGuide.revision()==revision && targetWord==image));
        } catch (IllegalArgumentException e) { problem=String.valueOf(e.getMessage()); }
    }

    static void invalidatePreview(Assembler.Image image) {
        if (image==null || image!=targetWord) return;
        var phase=view().phase();
        if (phase==Phase.SCAN || phase==Phase.PREVIEW) targetWord=null;
    }

    public static void cancel() { send(RomWriter::cancel); }
    public static void confirm(long token) { send(w -> w.confirm(token)); }
    public static void previous() { submit((w,reply)->w.browse(true,false,reply),null); }
    public static void undo(View shown) { send(w->w.undo(shown)); }
    public static void resume(View shown) { send(w->w.resume(shown)); }

    static void leave() { walking=null; targetWord=null; problem=""; }
    public static void walk() {
        var c=Minecraft.getInstance();
        if (c.gui.screen() instanceof RomScreen screen) walking=new RomWriteScreen(screen);
        else walking=c.gui.screen();
        c.gui.setScreen(null);
    }

    public static boolean returnFromWalk() {
        if (walking==null || RomGuide.access()==null) return false;
        var screen=walking;
        walking=null;
        Minecraft.getInstance().gui.setScreen(screen);
        return true;
    }

    private static String label(Phase phase) {
        return switch(phase) {
            case SCAN -> tr("Lecture seule","Read only");
            case RESTORE_PREVIEW -> tr("Aperçu de restauration","Restore preview");
            case PREVIEW -> tr("Aperçu prêt","Preview ready");
            case WRITE -> tr("Écriture","Writing");
            case RESTORE -> tr("Restauration","Restoring");
            case VERIFY -> tr("Vérification","Checking");
            case DONE -> tr("Écrit et vérifié","Written and checked");
            case RESTORED -> tr("Restauré","Restored");
            case STOPPED -> tr("Suspendu","Paused");
            default -> "ROM";
        };
    }

    private static final int MAX_GHOSTS=256;
    private static final int ADD=0xFF61FFD2, REPLACE=0xFFFFB75D, REMOVE=0xFFFF606D;
    private static List<RomWriter.Row> ghosts=List.of();
    private static BlockPos cameraCell;
    private static long previewToken;

    // Conserver les changements les plus proches, même si les adresses sont inversées.
    private static void project(View plan,@NonNull Vec3 eye) {
        var cell=BlockPos.containing(eye);
        if (previewToken!=plan.token() || !java.util.Objects.equals(cell,cameraCell)) {
            cameraCell=cell;
            previewToken=plan.token();
            Comparator<RomWriter.Row> byDistance=Comparator.comparingDouble(row->row.pos().distToCenterSqr(eye));
            var nearest=new PriorityQueue<RomWriter.Row>(MAX_GHOSTS,byDistance.reversed());
            for (var row:plan.rows()) {
                if (row.before().equals(row.after()) || row.pos().distToCenterSqr(eye)>160*160) continue;
                if (nearest.size()==MAX_GHOSTS) {
                    if (byDistance.compare(row,nearest.element())>=0) continue;
                    nearest.remove();
                }
                nearest.add(row);
            }
            ghosts=nearest.stream().sorted(byDistance).toList();
        }
        for (var row:ghosts) {
            var p=Objects.requireNonNull(row.pos());
            var state=row.projected();
            int color=state.isAir()?REMOVE:"minecraft:air".equals(row.before())?ADD:REPLACE;
            var center=Vec3.atCenterOf(p);
            var style=GizmoStyle.strokeAndFill(color,2,(color&0xFFFFFF)|0x55000000);
            if (row==ghosts.getFirst()) {
                String label="@"+row.address()+" · b"+(plan.width()-1-row.bit());
                Gizmos.billboardText(label,center.add(0,.82,0),TextGizmo.Style.forColorAndCentered(color)).setAlwaysOnTop();
            }
            if (state.isAir()) {
                Gizmos.cuboid(new AABB(p).inflate(.02),GizmoStyle.stroke(REMOVE,2)).setAlwaysOnTop();
                for(int sign:new int[]{-1,1})
                    Gizmos.line(center.add(-.5,-.5,sign*.5),center.add(.5,.5,-sign*.5),REMOVE,3).setAlwaysOnTop();
            } else if (state.is(Blocks.REDSTONE_TORCH) || state.is(Blocks.REDSTONE_WALL_TORCH)) {
                boolean wall=state.is(Blocks.REDSTONE_WALL_TORCH);
                var foot=wall ? center.add(Vec3.atLowerCornerOf(state.getValue(BlockStateProperties.HORIZONTAL_FACING)
                        .getOpposite().getUnitVec3i()).scale(.46)).add(0,-.24,0) : center.add(0,-.49,0);
                var tip=center.add(0,wall?.26:.13,0);
                Gizmos.line(foot,tip,color,5).setAlwaysOnTop();
                Gizmos.cuboid(AABB.ofSize(tip,.22,.21,.22),style).setAlwaysOnTop();
            } else if (state.is(Blocks.REPEATER) || state.is(Blocks.COMPARATOR)) {
                var out=Vec3.atLowerCornerOf(state.getValue(RepeaterBlock.FACING).getOpposite().getUnitVec3i());
                var base=center.add(0,-.43,0);
                Gizmos.cuboid(AABB.ofSize(base,.98,.14,.98),style).setAlwaysOnTop();
                var side=new Vec3(out.z,0,-out.x);
                for (int j=0;j<(state.is(Blocks.REPEATER)?2:3);j++) {
                    double along=j==0?.31:state.is(Blocks.REPEATER)?.0625-state.getValue(RepeaterBlock.DELAY)*.125:-.25;
                    var tip=base.add(out.scale(along)).add(0,.20,0);
                    if (j>0 && state.is(Blocks.COMPARATOR)) tip=tip.add(side.scale(j==1?.2:-.2));
                    Gizmos.cuboid(AABB.ofSize(tip,.13,.28,.13),GizmoStyle.strokeAndFill(color,1,0xCCFF6464)).setAlwaysOnTop();
                }
                Gizmos.arrow(center.subtract(out.scale(.44)),center.add(out.scale(.44)),color,3f).setAlwaysOnTop();
            } else Gizmos.cuboid(new AABB(p).inflate(.015),style).setAlwaysOnTop();
        }
    }

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            if (walking==null || c.gui.screen()!=null || c.gui.hud.isHidden()) {
                cameraCell=null;
                ghosts=List.of();
                return;
            }
            var snapshot=view();
            var player=c.player;
            if ((snapshot.phase()==Phase.PREVIEW || snapshot.phase()==Phase.RESTORE_PREVIEW) && player!=null) {
                try (var _ = c.collectPerTickGizmos()) { project(snapshot,player.getEyePosition()); }
                return;
            }
            var diagnostic=snapshot.diagnostic();
            var target=diagnostic==null?snapshot.next():diagnostic.cell();
            if (target!=null) try (var _ = c.collectPerTickGizmos()) {
                Gizmos.cuboid(new AABB(target).inflate(.02),GizmoStyle.strokeAndFill(0xFFFFBD68,2,0x33FFBD68));
            }
        });
        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("redstoneengineering","rom_progress"),(g,_) -> {
            var c=Minecraft.getInstance();
            var player=c.player;
            if (walking==null || c.gui.screen()!=null || player==null) return;
            var v=view();
            String title=label(v.phase())+" · "+v.done()+"/"+v.total()+" · F7";
            String detail=v.name();
            if (v.phase()==Phase.PREVIEW || v.phase()==Phase.RESTORE_PREVIEW) {
                title=label(v.phase())+" · "+ghosts.size()+"/"+v.changes()+" · "+RomOverlay.returnKey();
                detail=tr("Vert + poser   Orange ↔ remplacer   Rouge × retirer",
                        "Green + place   Orange ↔ replace   Red × remove");
            }
            var pos=v.next();
            var diagnostic=v.diagnostic();
            if (diagnostic!=null) {
                detail=diagnostic.cell().toShortString()+" · "+RomWriteScreen.readings(diagnostic);
            } else if (pos!=null && !v.issue().isEmpty() && v.phase()!=Phase.PREVIEW && v.phase()!=Phase.RESTORE_PREVIEW) {
                int distance=(int)Math.ceil(player.position().distanceTo(Vec3.atCenterOf(pos)));
                detail=(v.issue().equals("blocked") ? tr("Change d’angle","Move into view") : tr("Vérifie la zone","Check area"))
                        +" · "+distance+" m · "+pos.toShortString();
            }
            int width=g.guiWidth();
            g.fill(0,0,width,26,0xDB14191C);
            g.centeredText(c.font,Objects.requireNonNull(title),width/2,3,0xFFFFBD68);
            g.centeredText(c.font,c.font.plainSubstrByWidth(Objects.requireNonNull(detail),width-8),width/2,15,0xFFFFFFFF);
        });
    }
}
