package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.builder.RomGrid;
import fr.guimex.redstoneengineering.builder.RomMemory;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Repérage à partir de la grille et du dernier relevé. Aucun accès aux états de blocs. */
public final class RomOverlay {
    private static final int ONE=0xFF63F59A, ZERO=0xFFFFFFFF, UNKNOWN=0xFFFF6262;
    private static final int FOCUS=0xFFFFDB46, OUTPUT=0xFF56DDEA;
    private static final int RADIUS=32;
    private static @Nullable RomOverlay active;

    private final Screen parent;
    private final long revision;
    private final RomGrid grid;
    private final int address, selected;
    private final String bits, key;
    private final boolean air;
    private final BlockPos[] positions;
    private final Map<BlockPos,Integer> index=new HashMap<>();

    static void preview(RomAssistant screen,RomGrid grid,int address) {
        if (RomGuide.access()==null || !Permissions.allowed(Permissions.Right.MEASURE)) return;
        active=new RomOverlay(screen,grid,address,"?".repeat(grid.width()),0,true);
        Minecraft.getInstance().gui.setScreen(null);
    }

    private RomOverlay(Screen parent,RomGrid model,int address,String bits,int selected,boolean adjacent) {
        this.parent=parent;
        this.grid=model;
        this.revision=RomGuide.revision();
        this.address=address;
        this.bits=bits;
        this.selected=selected;
        air=adjacent;
        key=returnKey();
        // Une seule indexation par visite, même pour les grilles inversées, obliques ou en miroir.
        positions=new BlockPos[grid.width()];
        for (int a=0;a<grid.capacity();a++) for (int b=0;b<grid.width();b++) {
            var p=grid.at(a,b);
            index.put(p,a*grid.width()+b);
            if (a==address) positions[b]=p;
        }
    }

    static String returnKey() {
        for (var mapping:Minecraft.getInstance().options.keyMappings)
            if (mapping!=null && mapping.getName().equals("key.redstoneengineering.workbench"))
                return mapping.getTranslatedKeyMessage().getString();
        return "F7";
    }

    public static void register() {
        ClientPlayConnectionEvents.DISCONNECT.register((_,_) -> active=null);
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            var visit=current();
            if (visit!=null && c.gui.screen()==null) {
                if (visit.parent instanceof RomReadScreen reading) reading.updateScan();
                if (!Workbench.hidden()) visit.draw(c);
            }
        });
        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("redstoneengineering","rom_address"),(g,_) -> {
            var c=Minecraft.getInstance();
            var visit=current();
            if (visit!=null && c.gui.screen()==null && !Workbench.hidden()) visit.hud(c,g);
        });
    }

    static void show(Screen parent,RomMemory memory,int address,String bits,int selectedBit) {
        var grid=memory.grid();
        if (RomGuide.access()==null || !Permissions.allowed(Permissions.Right.MEASURE)
                || address<0 || address>=grid.capacity() || selectedBit<0 || selectedBit>=grid.width()
                || bits.length()!=grid.width() || !bits.chars().allMatch(b -> b=='0' || b=='1' || b=='?')) return;
        active=new RomOverlay(parent,grid,address,bits,selectedBit,grid.mirror() || memory.zero().isAir() || memory.one().isAir());
        Minecraft.getInstance().gui.setScreen(null);
    }

    private static @Nullable RomOverlay current() {
        var visit=active;
        if (visit!=null && (visit.revision!=RomGuide.revision() || RomGuide.access()==null
                || !Permissions.allowed(Permissions.Right.MEASURE))) active=null;
        return active;
    }

    public static boolean back() {
        var visit=current();
        if (visit==null) return false;
        active=null;
        Minecraft.getInstance().gui.setScreen(visit.parent);
        return true;
    }

    private static int color(char value) {
        return switch (value) { case '1' -> ONE; case '0' -> ZERO; case '!' -> UNKNOWN; default -> 0xFFA8B2BF; };
    }

    private char symbol(int b) {
        return parent instanceof RomReadScreen reading ? reading.symbol(address,b) : bits.charAt(b);
    }

    private int number(int b) { return RomGuide.bitNumber(grid.width(),b); }

    private void draw(Minecraft client) {
        var player=client.player;
        if (player==null) return;
        var eye=player.getEyePosition();
        try (var _=client.collectPerTickGizmos()) {
            for (int b=0;b<positions.length;b++) {
                var cell=Objects.requireNonNull(positions[b]);
                double distance=cell.distToCenterSqr(eye);
                if (distance>RADIUS*RADIUS) continue;
                boolean preview=parent instanceof RomAssistant;
                int tint=preview ? b==0?0xFF61A7FF:b==positions.length-1?FOCUS:0xFFBF89FF : color(symbol(b));
                boolean focus=b==selected;
                Gizmos.cuboid(new AABB(cell).inflate(.012),
                        GizmoStyle.strokeAndFill(tint,focus?3f:1.6f,(tint&0xFFFFFF)|0x24000000));
                var center=Vec3.atCenterOf(cell);
                if (focus && !preview) {
                    Gizmos.cuboid(new AABB(cell).inflate(.052),GizmoStyle.stroke(FOCUS,2.5f));
                    Gizmos.point(center.add(0,.57,0),FOCUS,9f);
                }
                if (focus || preview && b==positions.length-1 || distance<64 && grid.mirror())
                    Gizmos.billboardText("b"+number(b)+(preview?"":" = "+symbol(b)),center.add(0,.80,0),
                            TextGizmo.Style.forColorAndCentered(focus?FOCUS:tint));
                if (grid.mirror()) mirror(b,center,tint);
            }
        }
    }

    private void mirror(int bit,@NonNull Vec3 center,int tint) {
        var output=Vec3.atCenterOf(grid.output(address,bit));
        var opposite=Vec3.atCenterOf(grid.at(grid.partner(address),bit));
        var axis=output.subtract(center);
        // Le bus commun traverse la case de sortie, perpendiculairement aux deux entrées.
        var side=new Vec3(axis.z*.5,0,-axis.x*.5);
        var junction=output.add(0,-.31,0);
        Gizmos.line(junction.subtract(side),junction.add(side),OUTPUT,4f);
        Gizmos.arrow(center.add(0,-.31,0),junction.subtract(axis.scale(.08)),tint,2.5f);
        Gizmos.arrow(opposite.add(0,-.31,0),junction.add(axis.scale(.08)),OUTPUT,2.5f);
    }

    private @NonNull String aim(Minecraft c) {
        if (c.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK) {
            var p=hit.getBlockPos();
            Integer slot=index.get(p);
            if (slot==null && air) slot=index.get(p.relative(hit.getDirection()));
            if (slot!=null) {
                int a=slot/grid.width(), b=slot%grid.width();
                return tr("Visée","Aiming")+" · @"+a+" · bit "+number(b)+(a==address && !(parent instanceof RomAssistant)?" = "+symbol(b):"");
            }
        }
        if (grid.mirror()) return tr("Sortie commune","Shared output")+" · @"+address+" → ← @"+grid.partner(address);
        return tr("Vise une case pour voir son adresse","Aim at a cell to see its address");
    }

    private void hud(Minecraft c,GuiGraphicsExtractor g) {
        var player=c.player;
        if (player==null) return;
        var target=Objects.requireNonNull(positions[selected]);
        int distance=(int)Math.ceil(player.position().distanceTo(Vec3.atCenterOf(target)));
        String title=key+tr(" · Retour"," · Back")+"   @"+address+" · bit "+number(selected)+" = "+symbol(selected)
                +" · 2^"+number(selected);
        if (parent instanceof RomAssistant) title=key+tr(" · Retour   Bleu = fort   Jaune = faible"," · Back   Blue = high   Yellow = low");
        String coordinates=target.toShortString()+" · "+distance+" m";
        if (parent instanceof RomReadScreen reading && (symbol(selected)=='!' || symbol(selected)=='?'))
            coordinates+=" · "+reading.issue(address,selected);
        String detail=aim(c);
        int width=Math.min(g.guiWidth()-4,12+Math.max(c.font.width(title),Math.max(c.font.width(coordinates),c.font.width(detail))));
        int middle=g.guiWidth()/2;
        g.fill(middle-width/2,2,middle+(width+1)/2,39,0xDF14191C);
        g.centeredText(c.font,clip(c,title,width),middle,5,FOCUS);
        g.centeredText(c.font,clip(c,coordinates,width),middle,16,symbol(selected)=='!'?UNKNOWN:ZERO);
        g.centeredText(c.font,clip(c,detail,width),middle,27,OUTPUT);
    }

    private static @NonNull String clip(Minecraft c,String text,int width) {
        return c.font.plainSubstrByWidth(Objects.requireNonNull(text),width-8);
    }
}
