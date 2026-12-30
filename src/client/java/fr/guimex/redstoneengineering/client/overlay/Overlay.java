package fr.guimex.redstoneengineering.client.overlay;

import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.instruments.RemoteMeasurements;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.workbench.HudLayout.Box;
import fr.guimex.redstoneengineering.workbench.HudLayout;
import fr.guimex.redstoneengineering.workbench.Notebook;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Widgets de jeu. Le rendu ne modifie ni l'état du monde ni celui des sondes. */
public final class Overlay {
    private static final Notebook layout = new Notebook(FabricLoader.getInstance().getConfigDir().resolve("re-overlay.json"));
    private static final Map<String,Supplier<String>> lines = new LinkedHashMap<>();
    private static final Set<String> enabled = new LinkedHashSet<>(layout.list("widgets"));
    private static String priority = "";
    private static List<String> waiting = List.of();
    private static boolean visible = !layout.get("show","1").equals("0");
    private static boolean focus = layout.get("focus","0").equals("1");
    private static String editing="scope";
    private static boolean saved=true;
    private static int drawn;
    private static Box reserved, wrench;

    public static void reserveWrench(int x, int y, int w, int h) {
        wrench = new Box(x-4, y-4, w+8, h+8);
    }

    /** Exclut la zone réellement occupée par AutoDust pour cette image, animation comprise. */
    public static void reserve(int x,int y,int width,int height) {
        reserved=new Box(x-8,y-4,width+16,height+8);
    }
    private static final String[] TOOLS={"scope","meter","inspect","bus","frequency","analysis","diag","perf"};

    private Overlay() {}

    /** Enregistre les outils une seule fois depuis le client Fabric. */
    public static void register() {
        for (String id:TOOLS) line(id,()->InstrumentTools.info(id));
        HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("redstoneengineering","overlay"),
                (g, _) -> draw(g));
    }

    /** Ajoute une ligne disponible depuis les réglages. Une valeur vide la masque. */
    public static void line(String id, Supplier<String> value) {
        if (id!=null && id.matches("[a-zA-Z0-9._-]{1,48}") && value!=null) lines.put(id,value);
    }

    private static void store(String key,String value) {
        if (!layout.put(key,value)) saved=false;
    }

    private static int option(String key,int def,int max) {
        try { return Math.clamp(Integer.parseInt(layout.get(key,"")),0,max); }
        catch (NumberFormatException ignored) { return def; }
    }

    public static boolean hidden() { return !visible; }
    public static boolean enabled(String id) { return enabled.contains(id); }
    public static boolean active(String id) { return visible && enabled(id); }
    public static int drawnCount() { return drawn; }

    public static void toggle() {
        visible=!visible;
        store("show",visible?"1":"0");
        notice(visible?tr("Mesures affichées","Readouts shown"):tr("Mesures masquées · repères 3D conservés","Readouts hidden · 3D markers stay visible"));
    }

    public static boolean enable(String id,boolean yes) {
        if (!lines.containsKey(id)) return false;
        if (yes) priority=id;
        else if (id.equals(priority)) priority="";
        if (yes && !visible) { visible=true; store("show","1"); }
        if (yes ? enabled.add(id) : enabled.remove(id)) store("widgets",String.join("\n",enabled));
        if (!yes && waiting.contains(id)) waiting=waiting.stream().filter(other -> !other.equals(id)).toList();
        return true;
    }

    private static void notice(String text) {
        var client=Minecraft.getInstance();
        if (client.player!=null && !text.isBlank()) client.gui.hud.setOverlayMessage(Component.literal(text),false);
    }

    public static void action(String tool, boolean secondary) {
        notice(InstrumentTools.quick(tool,secondary));
    }

    public static @NonNull String title(String id) {
        return switch (id) {
            case "scope" -> tr("Oscilloscope","Scope");
            case "meter" -> tr("Voltmètre","Meter");
            case "inspect" -> tr("Inspecteur","Inspector");
            case "bus" -> "Bus";
            case "frequency" -> tr("Fréquence","Frequency");
            case "analysis" -> tr("Analyseur","Analyzer");
            case "diag" -> tr("Diagnostic","Diagnostics");
            case "perf" -> tr("Performances","Performance");
            case "guide" -> tr("Guidage","Guide");
            case "academy" -> tr("Académie","Academy");
            case "build" -> tr("Construction","Builder");
            case "cpu" -> "CPU";
            default -> id;
        };
    }

    private static int corner(String id) { return option(id+".corner",0,3); }
    private static int format(String id) { return option(id+".format",1,2); }
    private static int opacity(String id) { return 40+option(id+".opacity",50,60); }

    /** Panneau des widgets et mini-plan des quatre coins. */
    public static void settings(Panel p) {
        int tab=p.tabs(tr("Outils","Tools"),tr("Position","Position"),tr("Aspect","Style"));
        if (!saved || layout.readOnly()) p.text(tr("Affichage non enregistré. Vérifie le fichier des instruments.","Display not saved. Check the instrument settings file."));
        if (tab==0) {
            p.toggle("HUD  ·  "+enabled.stream().filter(lines::containsKey).count()+"/"+lines.size(),visible,()->{toggle();p.refresh();});
            p.text(tr("S’adapte à la place disponible · les mesures vides sont masquées",
                    "Layout fits the available space. Empty readings stay hidden."));
            p.toggle(tr("Garder deux mesures à l’écran","Keep two readings on screen"), focus, () -> {
                focus=!focus;
                store("focus",focus?"1":"0");
                p.refresh();
            });
            if (focus) p.text(tr("Désactive ce mode pour afficher toutes les mesures · le guidage reste visible",
                    "Turn this off to see other readings. Guidance stays visible."));
            if (!waiting.isEmpty()) p.heading(tr("En attente · ","Waiting · ")+waiting.size());
            for (String id : waiting) {
                p.button(tr("Voir en priorité · ","Show first · ")+title(id), () -> {
                    enable(id, true);
                    Minecraft.getInstance().gui.setScreen(null);
                });
            }
            for (String id:lines.keySet()) {
                p.toggle(title(id),enabled.contains(id),()->{
                    editing=id;
                    enable(id,!enabled.contains(id)); p.refresh();
                });
            }
            p.button(tr("Tout retirer","Clear widgets"),()->{ RemoteMeasurements.clear();enabled.clear();priority="";waiting=List.of();store("widgets","");p.refresh(); });
            return;
        }
        var ids=new ArrayList<>(lines.keySet());
        p.heading(title(editing)+(enabled.contains(editing)?" ✓":""));
        p.pair("◀",()->cycle(p,ids,-1),"▶",()->cycle(p,ids,1));
        p.toggle(tr("En jeu","In game"),enabled.contains(editing),()->{
            enable(editing,!enabled.contains(editing)); p.refresh();
        });
        if (tab==1) {
            p.custom(new MapWidget(p.contentWidth()));
            p.text(tr("Glisse vers un coin. Laisse libres le centre et la barre rapide.",
                    "Drag to a corner. Keep the centre and hotbar clear."));
            p.pair(tr("Monter","Raise"),()->prioritize(p,true),tr("Descendre","Lower"),()->prioritize(p,false));
        } else {
            String[] formats={tr("Minimal","Minimal"),tr("Compact","Compact"),tr("Détaillé","Detailed")};
            p.button(formats[format(editing)],()->{
                store(editing+".format",""+((format(editing)+1)%3));p.refresh();
            });
            p.heading(tr("Opacité ","Opacity ")+opacity(editing)+" %");
            p.pair("− 10 %",()->alpha(p,-10),"+ 10 %",()->alpha(p,10));
            p.button(tr("Réinitialiser cet outil","Reset this tool"),()->{
                store(editing+".format","1");store(editing+".corner","0");
                store(editing+".opacity","50");p.refresh();
            });
        }
    }

    private static void cycle(Panel p,List<String> ids,int delta) {
        editing=ids.get(Math.floorMod(ids.indexOf(editing)+delta,ids.size()));
        p.refresh();
    }

    private static void prioritize(Panel p,boolean up) {
        var order=new ArrayList<>(enabled);
        int i=order.indexOf(editing);
        if (i<0) return;
        java.util.Collections.swap(order,i,Math.clamp(i+(up?-1:1),0,order.size()-1));
        enabled.clear();
        enabled.addAll(order);
        priority="";
        store("widgets",String.join("\n",enabled));
        p.refresh();
    }

    private static void alpha(Panel p,int step) {
        store(editing+".opacity",""+Math.clamp(opacity(editing)-40+step,0,60));
        p.refresh();
    }

    private static final class MapWidget extends AbstractWidget {
        private int anchor=corner(editing);
        MapWidget(int width) { super(0,0,width,86,Component.literal(title(editing))); }
        @Override public void onClick(@NonNull MouseButtonEvent e,boolean twice) { move(e); }
        @Override protected void onDrag(@NonNull MouseButtonEvent e,double dx,double dy) { move(e); }
        @Override public void onRelease(@NonNull MouseButtonEvent e) { store(editing+".corner",""+anchor); }
        private void move(MouseButtonEvent e) {
            anchor=(e.x()>=getX()+getWidth()/2.0?1:0)+(e.y()>=getY()+43?2:0);
        }
        @Override protected void extractWidgetRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
            int x=getX(),y=getY(),w=getWidth();
            g.fill(x,y,x+w,y+86,0xFF15191C);
            g.fill(x+w/2-26,y+78,x+w/2+26,y+83,Industrial.EDGE);
            g.text(Minecraft.getInstance().font,"+",x+w/2-3,y+38,Industrial.TEXT,false);
            for (int i=0;i<4;i++) {
                int left=x+((i&1)==0?5:w-74), top=y+(i<2?5:58);
                g.outline(left,top,69,18,i==anchor?Industrial.COPPER:Industrial.EDGE);
                if (i==anchor) g.text(Minecraft.getInstance().font,
                        Minecraft.getInstance().font.plainSubstrByWidth(title(editing),63),left+3,top+5,Industrial.COPPER,false);
            }
        }
        @Override protected void updateWidgetNarration(@NonNull NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }

    private static void draw(GuiGraphicsExtractor g) {
        drawn=0;
        var tool = wrench;
        wrench = null;
        var dust=reserved;
        reserved=null;
        var c=Minecraft.getInstance();
        var player=c.player;
        boolean remote=RemoteMeasurements.active();
        if (c.level==null || player==null || enabled.isEmpty() && !remote) { waiting=List.of(); return; }
        if (!visible || c.gui.hud.isHidden() || c.gui.screen()!=null) return;
        boolean toast=!player.getActiveEffects().isEmpty()
                || c.gui.toastManager().getToast(RecipeToast.class, Toast.NO_TOKEN)!=null;
        var obstacles = new ArrayList<Box>(2);
        if (dust!=null) obstacles.add(dust);
        if (tool!=null) obstacles.add(tool);
        var cards = new ArrayList<HudLayout.Card>();
        var values = new LinkedHashMap<String,String>();
        // Une sonde distante emprunte la place de l'oscilloscope sans changer les réglages solo.
        if (remote) {
            cards.add(new HudLayout.Card("scope",corner("scope"),format("scope"),(_,_)->RemoteMeasurements.height()));
            values.put("scope","");
        }
        var snapshot = !remote && enabled.contains("scope") ? InstrumentTools.scopeView() : null;
        for (String id : enabled) {
            var supplier = lines.get(id);
            if (supplier == null) continue;
            if (id.equals("scope")) {
                if (snapshot == null) continue;
                cards.add(new HudLayout.Card(id,corner(id),format(id),
                        (mode,width) -> TraceGraph.height(snapshot,mode,width-9)+6));
                values.put(id,"");
            } else {
                String value = supplier.get();
                if (value == null || value.isBlank()) continue;
                int modeWanted = format(id);
                if (id.equals("guide") && modeWanted==1 && c.font.width(value)>115) modeWanted=2;
                cards.add(new HudLayout.Card(id,corner(id),modeWanted,
                        (mode,_) -> mode==0 ? 18 : mode==1 ? 26 : 42));
                values.put(id,value);
            }
        }
        String first=remote?"scope":priority;
        var displayed = focus ? HudLayout.focus(cards,first) : cards;
        int folded = cards.size()-displayed.size();
        if (folded>0) displayed.add(new HudLayout.Card("+",0,0,(_,_)->18));
        var placements = HudLayout.fit(g.guiWidth(),g.guiHeight(),toast,obstacles,displayed,first);
        for (var placement : placements) {
            String id = placement.id();
            var box = placement.box();
            int x=box.x(), y=box.y(), width=box.width(), height=box.height(), mode=placement.format();
            if (id.equals("+")) {
                Industrial.frame(g,x,y,width,height,90);
                String hint="+"+folded+" · "+Workbench.menuKey()+" → HUD";
                if (c.font.width(hint)>width-12) hint="+"+folded+" → HUD";
                g.text(c.font,hint,x+6,y+5,Industrial.COPPER,false);
                continue;
            }
            String value=Objects.requireNonNull(values.remove(id));
            int opacity=opacity(id);
            Industrial.frame(g,x,y,width,height,opacity);
            g.fill(x,y+1,x+2,y+height-1,Industrial.COPPER);
            if (id.equals("scope") && remote) RemoteMeasurements.draw(g,x+5,y+4,width-9);
            else if (id.equals("scope")) TraceGraph.draw(g,snapshot,x+5,y+3,width-9,mode);
            else {
                if (mode>0) g.text(c.font,title(id),x+6,y+4,Industrial.COPPER,false);
                var parts=c.font.split(Component.literal(value),width-11);
                for (int i=0;i<Math.min(parts.size(),mode==2?2:1);i++) {
                    g.text(c.font,Objects.requireNonNull(parts.get(i)),x+6,y+(mode==0?5:14)+11*i,Industrial.TEXT,false);
                }
            }
            drawn++;
        }
        waiting = List.copyOf(values.keySet());
    }
}
