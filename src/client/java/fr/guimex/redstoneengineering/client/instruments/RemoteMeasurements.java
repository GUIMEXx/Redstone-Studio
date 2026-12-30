package fr.guimex.redstoneengineering.client.instruments;

import java.util.Objects;
import fr.guimex.redstoneengineering.client.overlay.Overlay;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import fr.guimex.redstoneengineering.instruments.SignalTrace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.List;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Une seule sonde locale à la connexion. Aucun accès au serveur, aucune sauvegarde des points. */
public final class RemoteMeasurements {
    private static final SignalTrace history=new SignalTrace();
    private static @Nullable ClientLevel world;
    private static @Nullable BlockPos aim,point;
    private static boolean repeater;
    private static long revision, elapsed;
    private static int reading=SignalTrace.UNKNOWN;

    private RemoteMeasurements() {}

    public static void clear() {
        world=null;
        aim=point=null;
        reading=SignalTrace.UNKNOWN;
        repeater=false;
        elapsed=0;
        history.clear();
    }

    private static boolean allowed(Right right) {
        return Workbench.online() && Workbench.serverAllows(right) && Permissions.allowed(right);
    }

    private static boolean current() {
        var client=Minecraft.getInstance();
        var player=client.player;
        return world!=null && world==client.level && player!=null && player.isAlive() && !player.isSpectator()
                && revision==Permissions.measurementRevision() && allowed(Right.MEASURE);
    }

    public static boolean active() { return point!=null && current(); }

    public static int value() { return active()?reading:SignalTrace.UNKNOWN; }

    public static List<SignalTrace.Frame> trace() {
        return active() && allowed(Right.ADVANCED)?history.snapshot():List.of();
    }

    private record Sample(boolean diode,int level) {}

    /** Ne retenir que l'état répliqué du composant directement visible, jamais un signal voisin. */
    private static @Nullable Sample observe(@NonNull BlockPos pos) {
        var client=Minecraft.getInstance();
        var player=client.player;
        var level=client.level;
        if (!current() || level==null || player==null || !player.isWithinBlockInteractionRange(pos,0)
                || !level.getWorldBorder().isWithinBounds(pos)) return null;
        var from=player.getEyePosition();
        var to=new Vec3(pos.getX()+.5,pos.getY()+.025,pos.getZ()+.5);
        // Une portée modifiée ne doit pas transformer la vérification en parcours de chunks distants.
        double range=Math.min(6,player.blockInteractionRange());
        if (from.distanceToSqr(to)>range*range) return null;
        var eye=BlockPos.containing(from);
        for (int x=Math.min(eye.getX(),pos.getX())>>4;x<=(Math.max(eye.getX(),pos.getX())>>4);x++)
            for (int z=Math.min(eye.getZ(),pos.getZ())>>4;z<=(Math.max(eye.getZ(),pos.getZ())>>4);z++)
                if (!level.getChunkSource().hasChunk(x,z)) return null;
        var hit=level.clip(new ClipContext(from,to,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
        if (hit.getType()!=HitResult.Type.BLOCK || !hit.getBlockPos().equals(pos) || hit.isInside()) return null;
        var state=level.getBlockState(pos);
        if (state.is(Blocks.REDSTONE_WIRE)) return new Sample(false,state.getValue(BlockStateProperties.POWER));
        if (state.is(Blocks.REPEATER)) return new Sample(true,state.getValue(BlockStateProperties.POWERED)?15:0);
        return null;
    }

    static void tick(Minecraft client) {
        if (!current()) {
            if (world!=null) clear();
            var player=client.player;
            if (!allowed(Right.MEASURE) || client.level==null || player==null || !player.isAlive() || player.isSpectator()) return;
            world=client.level;
            revision=Permissions.measurementRevision();
        }
        if (client.gui.screen()==null)
            aim=client.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                    ? hit.getBlockPos().immutable():null;
        var target=point;
        if (target==null) return;
        var sample=observe(target);
        reading=sample==null || sample.diode()!=repeater?SignalTrace.UNKNOWN:sample.level();
        if (allowed(Right.ADVANCED)) history.add(new SignalTrace.Frame(++elapsed,System.nanoTime(),false,reading));
        else history.clear();
    }

    private static String refusal(Right right) {
        if (!Workbench.serverAllows(right)) return right==Right.MEASURE
                ? tr("Mesures bloquées · vérifie les droits du serveur","Measurements blocked · check server permissions")
                : tr("Tracé bloqué · vérifie les droits du serveur","Recording blocked · check server permissions");
        return right==Right.MEASURE ? tr("Mesures désactivées · active Mesures simples dans Droits",
                "Measurements off · enable Simple measurements in Rights")
                : tr("Tracé désactivé · active Enregistrements dans Droits","Recording off · enable Recording in Rights");
    }

    private static String guidance() {
        return tr("Poudre ou répéteur visible à proximité · ","Nearby visible dust or repeater · ")
                +Workbench.probeKey()+tr(" pour sonder"," to probe");
    }

    static String quick(String tool,boolean remove) {
        if (!allowed(Right.MEASURE)) return refusal(Right.MEASURE);
        if (!tool.equals("scope") && !tool.equals("inspect") && !tool.equals("meter"))
            return tr("Serveur · utilise la sonde avec ","Server · use probe with ")+Workbench.probeKey();
        var client=Minecraft.getInstance();
        if (client.gui.screen()!=null) return "";
        if (remove) return detach();
        if (!current() || !(client.hitResult instanceof BlockHitResult hit)
                || hit.getType()!=HitResult.Type.BLOCK) return guidance();
        return attach(hit.getBlockPos());
    }

    private static String detach() {
        clear();
        return tr("Sonde retirée","Probe removed");
    }

    private static String attach(@NonNull BlockPos pos) {
        if (java.util.Objects.equals(pos,point)) return detach();
        var sample=observe(pos);
        if (sample==null) return guidance();
        history.clear();
        elapsed=0;
        point=pos.immutable();
        repeater=sample.diode();
        reading=sample.level();
        if (Overlay.hidden()) return tr("Sonde posée · mesures masquées en jeu","Probe placed · readings hidden in game");
        return allowed(Right.ADVANCED)?tr("Courbe locale · Maj + ","Local graph · Shift + ")+Workbench.probeKey()
                +tr(" pour retirer"," to remove"):tr("Lecture instantanée · sans tracé","Live reading · no trace");
    }

    private static String label(boolean diode,int level) {
        if (level<0) return tr("? · cible indisponible","? · target unavailable");
        if (diode) return tr("Répéteur ","Repeater ")+(level==0?tr("éteint","off"):tr("allumé","on"));
        return tr("Poudre ","Dust ")+level+"/15";
    }

    private static String live() {
        if (!current()) return "?";
        if (active()) return label(repeater,reading);
        var target=aim;
        var sample=target==null?null:observe(target);
        return sample==null?"?":label(sample.diode(),sample.level());
    }

    public static void show(Panel p,boolean scope) {
        p.heading(tr("Monde · mesure sur ton écran","World · local reading"));
        if (!allowed(Right.MEASURE)) { p.text(refusal(Right.MEASURE)); return; }
        p.live(RemoteMeasurements::live);
        if (scope && allowed(Right.ADVANCED)) {
            p.custom(new Plot(p.contentWidth()));
            p.text(tr("Une colonne par tick sur ton écran. Les signaux courts peuvent manquer.",
                    "One column per client tick. Short pulses can be missed."));
        } else if (scope) p.text(refusal(Right.ADVANCED));
        p.text(tr("? · mesure inconnue · approche-toi et dégage la vue",
                "? · unknown reading · move closer and clear the sightline"));
        if (active()) {
            p.live(()->{
                var pos=point;
                return pos!=null && current()?pos.toShortString():"";
            });
            p.button(tr("Retirer la sonde","Remove probe"),()->{detach();p.refresh();});
        } else {
            p.text(guidance());
            p.button(tr("Suivre la cible","Track target"),()->{
                var target=aim;
                p.message(target==null?guidance():attach(target));
                p.refresh();
            });
        }
    }

    public static int height() { return allowed(Right.ADVANCED)?44:19; }

    /** Un trou interrompt le trait, y compris au retour d'une valeur identique. */
    public static void draw(GuiGraphicsExtractor g,int x,int y,int width) {
        if (!active()) return;
        var font=Minecraft.getInstance().font;
        String text=reading<0 ? tr("? · cible indisponible","? · target unavailable") : label(repeater,reading);
        if (font.width(text+" · client")<=width) text+=" · client";
        g.text(font,font.plainSubstrByWidth(Objects.requireNonNull(text),width),x,y,Industrial.COPPER,false);
        var data=trace();
        if (data.isEmpty()) return;
        int bottom=y+33;
        g.fill(x,y+12,x+width,bottom+1,0xFF141719);
        int start=Math.max(0,data.size()-width);
        int last=-1;
        for (int i=start;i<data.size();i++) {
            int left=x+width-data.size()+i;
            int value=data.get(i).level(0);
            if (value<0) {
                last=-1;
                g.fill(left,y+12,left+1,bottom+1,0x77524A49);
            } else {
                int current=bottom-20*value/15;
                if (last<0) last=current;
                g.fill(left,Math.min(last,current),left+1,Math.max(last,current)+1,0xFF75E2CA);
                last=current;
            }
        }
    }

    private static final class Plot extends AbstractWidget {
        Plot(int width) {
            super(0,0,width,44,Component.literal(tr("Courbe locale","Local graph")));
        }

        @Override protected void extractWidgetRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
            if (!active() || !allowed(Right.ADVANCED)) return;
            g.fill(getX(),getY(),getX()+getWidth(),getY()+getHeight(),0xFF141719);
            RemoteMeasurements.draw(g,getX()+4,getY()+4,getWidth()-8);
        }

        @Override protected void updateWidgetNarration(@NonNull NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }
}
