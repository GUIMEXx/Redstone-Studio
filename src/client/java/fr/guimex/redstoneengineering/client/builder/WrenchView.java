package fr.guimex.redstoneengineering.client.builder;

import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.client.lab.RomWrench;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.wrench.WrenchServer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;

import static fr.guimex.redstoneengineering.client.builder.Wrench.*;
import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Les volumes proviennent de la forme vanilla du bloc prévu. Une flèche matérialise son axe. */
final class WrenchView {
    private WrenchView() {}

    static void register() {
        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("redstoneengineering", "wrench"), (g, _) -> draw(g));
    }

    /** Repère centré sur l’impact réel, y compris sur une dalle ou une face inférieure. */
    static @NonNull AABB hitFace(Vec3 hit,net.minecraft.core.Direction side) {
        double x=side.getStepX()==0?.115:.008;
        double y=side.getStepY()==0?.115:.008;
        double z=side.getStepZ()==0?.115:.008;
        return new AABB(hit.x-x,hit.y-y,hit.z-z,hit.x+x,hit.y+y,hit.z+z);
    }

    static void preview(Minecraft c, WrenchServer.Action action, boolean tune) {
        var level = c.level;
        if (c.player == null || level == null) return;
        var pos = tune ? action.hit().getBlockPos() : WrenchServer.target(c.player, action);
        var state = tune ? WrenchServer.adjustment(c.player, action) : WrenchServer.preview(c.player, action);
        if (state == null) return;
        try (var _ = c.collectPerTickGizmos()) {
            if (!tune) Gizmos.cuboid(hitFace(action.hit().getLocation(),action.hit().getDirection()),
                    GizmoStyle.strokeAndFill(Industrial.COPPER,2f,0x88FFAB64));
            var shape = state.getShape(level, pos);
            var style = GizmoStyle.strokeAndFill(0xFF76E2CF, 1.5f, 0x5576E2CF);
            if (shape.isEmpty()) Gizmos.cuboid(new AABB(pos), style);
            else for (var box : shape.toAabbs()) Gizmos.cuboid(box.move(pos).inflate(.006), style);
            var face = direction(state);
            if (face == null) return;
            var center = Vec3.atCenterOf(pos);
            if (face.getAxis().isHorizontal()) center = Vec3.atBottomCenterOf(pos).add(0,
                    (shape.isEmpty() ? 1 : shape.bounds().maxY) + .09, 0);
            var axis = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ()).scale(.43);
            Gizmos.arrow(center.subtract(axis), center.add(axis), Industrial.COPPER, 3f);
        }
    }

    private static String label(Item item) {
        if (item == Items.REPEATER) return tr("Répéteur", "Repeater");
        if (item == Items.COMPARATOR) return tr("Comparateur", "Comparator");
        if (item == Items.REDSTONE_TORCH) return tr("Torche", "Torch");
        if (item == Items.REDSTONE_LAMP) return tr("Lampe", "Lamp");
        if (item == Items.OAK_PRESSURE_PLATE) return tr("Plaque en chêne", "Oak plate");
        if (item == Items.STONE_PRESSURE_PLATE) return tr("Plaque en pierre", "Stone plate");
        return item.getDefaultInstance().getHoverName().getString();
    }

    private static String detail(Item item) {
        if (item == Items.REPEATER) return " · " + DiodeControls.delay + " RT";
        if (item == Items.COMPARATOR) return DiodeControls.subtract ? " · −" : " · ≥";
        return "";
    }

    private static void draw(GuiGraphicsExtractor g) {
        var c = Minecraft.getInstance();
        if (!hud || c.gui.hud.isHidden() || c.gui.screen() != null || c.gui.overlay() != null || !equipped(c)) return;
        long age = System.nanoTime() - activity;
        boolean large = !compact && age < 2_500_000_000L;
        var f = c.font;
        if ((mode==Mode.ROUTE || mode==Mode.SELECT) && (!modeWheel || !large)) {
            var settings=BuilderTools.settings();
            int bits=BuilderTools.routeBits();
            var stack=settings.blockIcon();
            String title=mode.title()+" · "+bits+(bits==1?" bit":" bits")+"   "+BuilderTools.points();
            String controls=tr("Gauche A · Droit B · Maj + droit C","Left A · Right B · Shift + right C");
            int width=Math.min(g.guiWidth()-16,Math.max(f.width(title),settings.hints?f.width(controls):150)+16);
            int height=settings.hints?51:38;
            int left=8,top=g.guiHeight()-height-48;
            fr.guimex.redstoneengineering.client.overlay.Overlay.reserveWrench(left,top,width,height);
            Industrial.frame(g,left,top,width,height,92);
            g.text(f,title,left+7,top+6,Industrial.COPPER,false);
            g.item(stack,left+6,top+17);
            g.text(f,f.plainSubstrByWidth(stack.getHoverName().getString(),width-34),left+27,top+21,Industrial.TEXT,false);
            if (settings.hints) g.text(f,controls,left+7,top+37,Industrial.DIM,false);
            return;
        }
        Item item = switch (mode) {
            case BUILD -> part(0);
            case TUNE -> sampleItem(target(c));
            case SELECT -> Items.SPYGLASS;
            case COPY -> Items.PAPER;
            case ROUTE -> Items.REDSTONE;
            case ROM -> Items.WRITABLE_BOOK;
        };
        @NonNull String caption = switch (mode) {
            case BUILD -> label(item) + detail(item);
            case SELECT -> (BuilderTools.blockSelection() ? tr("Bloc", "Block")
                    : tr("Dessus", "Top")) + " · " + BuilderTools.selectionSummary();
            case TUNE -> {
                var state = target(c);
                if (state == null || (!directional(item) && detail(item).isEmpty()))
                    yield tr("Vise un répéteur, comparateur ou piston", "Aim at a repeater, comparator or piston");
                yield label(item) + detail(item);
            }
            case COPY -> "#" + BuilderTools.templateSlot() + " · " + BuilderTools.rotation() + "° "
                    + (BuilderTools.mirrored() ? "↔ " : "") + BuilderTools.templateName();
            case ROUTE -> (BuilderTools.routeBits()==1 ? tr("Trajet", "Path") : "Bus " + BuilderTools.routeBits() + " bits") + " · "+BuilderTools.routeLabel();
            case ROM -> RomWrench.caption();
        };
        if ((mode == Mode.BUILD || mode == Mode.TUNE) && DiodeControls.locked && !detail(item).isEmpty())
            caption += " · " + fr.guimex.redstoneengineering.builder.BuilderServer.direction(DiodeControls.output, tr("fr","en").equals("fr"));
        if (directional(item) && Wrench.orientation() != null) {
            var dir = Wrench.orientation();
            caption += " · " + switch (dir) {
                case UP -> tr("haut", "up");
                case DOWN -> tr("bas", "down");
                default -> fr.guimex.redstoneengineering.builder.BuilderServer.direction(dir, tr("fr","en").equals("fr"));
            };
        }
        if (!large && (mode == Mode.TUNE || modeWheel && age < 2_500_000_000L)) caption = mode.title() + " · " + caption;
        int w = Math.min(g.guiWidth()-16, large ? 214 : Math.clamp(f.width(caption)+32, 90, mode==Mode.SELECT ? 214 : 196));
        boolean small = g.guiHeight() < 270;
        int h = large ? small ? 32 : 41 : 23;
        int x = (g.guiWidth()-w)/2, y = g.guiHeight()-80-h;
        int row = y+h-20;
        int header = y + (small ? 3 : 8);
        fr.guimex.redstoneengineering.client.overlay.Overlay.reserveWrench(x,y,w,h);
        Industrial.frame(g,x,y,w,h,92);
        if (!small) Industrial.stripes(g,x,y,w,Industrial.INNER);
        int gutter = 5;
        if (large) {
            String hint = mode.title() + " · " + switch (mode) {
                case BUILD -> tr("Clic droit pour poser", "Right click to place");
                case SELECT -> tr("Clic gauche · A   Clic droit · B", "Left-click · A   Right-click · B");
                case TUNE -> tr("Molette · clic droit pour valider", "Scroll · right-click to apply");
                case COPY -> tr("Clic gauche · tourner   Clic droit · aperçu", "Left · rotate   Right · preview");
                case ROUTE -> tr("Clic gauche · A   Clic droit · aperçu", "Left · A   Right · preview");
                case ROM -> tr("Clic gauche · lire   Clic droit · éditer", "Left · read   Right · edit");
            };
            String menu=Workbench.wrenchKey()+tr(" · Palette"," · Palette");
            if (!modeWheel) hint=menu+"   "+hint;
            if ((mode==Mode.SELECT || mode==Mode.ROUTE) && !modeWheel)
                hint=tr("Gauche A · Droit B · Maj + droit C","Left A · Right B · Shift + right C");
            g.centeredText(f, modeWheel ? mode.title() : f.width(hint)>w-10 ? menu+"   "+mode.title() : hint, x+w/2, header, Industrial.COPPER);
            if (modeWheel) {
                for (int d : new int[]{-1,1}) {
                    String name = mode.next(d).title();
                    g.text(f,name,d<0?x+7:x+w-7-f.width(name),header,Industrial.DIM,false);
                }
            } else if (mode == Mode.BUILD && Wrench.wheel.size()>1) {
                g.item(part(-1).getDefaultInstance(), x+7,row+2);
                g.item(part(1).getDefaultInstance(), x+w-23,row+2);
                gutter=26;
            }
        }
        if (f.width(caption) > w-2*gutter-21) caption=f.plainSubstrByWidth(caption,w-2*gutter-30)+"…";
        int start=x+(w-f.width(caption)-21)/2;
        if (Industrial.motion && age < 160_000_000L)
            start += Math.round(4 * (1 - age / 160_000_000f));
        if (item != Items.AIR) g.item(item.getDefaultInstance(),start,row+2);
        g.text(f,caption,start+21,row+6,Industrial.TEXT,false);
    }
}
