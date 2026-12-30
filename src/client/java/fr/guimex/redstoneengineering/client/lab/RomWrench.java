package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.builder.RomAccess;
import fr.guimex.redstoneengineering.builder.RomMemory;
import fr.guimex.redstoneengineering.builder.RomReader;
import fr.guimex.redstoneengineering.client.builder.Wrench;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.lab.RomListing;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Objects;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Inspection ponctuelle. Le serveur valide la visée avant de résoudre le câblage logique. */
public final class RomWrench {
    private static long generation,revision;
    private static String choice="",result="";
    private record Reading(int address,int bit,String bits,char value) {}
    private RomWrench() {}

    public static void clear() {
        generation++;
        choice=result="";
    }

    private static void notice(String text) {
        Minecraft.getInstance().gui.hud.setOverlayMessage(Component.literal(Objects.requireNonNull(text)),false);
    }

    private static String settingsKey() {
        for (var key:Minecraft.getInstance().options.keyMappings)
            if (key!=null && key.getName().equals("key.redstoneengineering.tool_settings"))
                return key.getTranslatedKeyMessage().getString();
        return "K";
    }

    public static void enter() {
        RomGuide.begin();
        if (RomGuide.access()==null) { notice(RomGuide.error("rights")); return; }
        notice(tr("Molette · ROM   Clic milieu · Assembleur   ","Scroll · ROM   Middle-click · Assembler   ")+settingsKey()+" · Assistant");
    }

    public static @NonNull String caption() {
        if (RomGuide.access()==null) return tr("ROM · Accès requis","ROM · Access required");
        if (!choice.isEmpty()) return tr("Clic pour ouvrir ","Click to open ")+choice;
        if (RomGuide.revision()==revision && !result.isEmpty()) return Objects.requireNonNull(result);
        return RomGuide.point(0)==null ? "ROM · "+settingsKey()+tr(" pour repérer"," to locate")
                : RomGuide.name()+tr(" · Vise une case"," · Aim at a cell");
    }

    public static void scroll(int step) {
        RomGuide.begin();
        if (RomGuide.access()==null) { notice(RomGuide.error("rights")); return; }
        var names=RomGuide.names();
        if (names.isEmpty()) { notice(tr("Aucune ROM enregistrée · ","No saved ROM · ")+settingsKey()); return; }
        int index=names.indexOf(choice.isEmpty()?RomGuide.name():choice);
        clear();
        choice=names.get(Math.floorMod(index<0 && step<0 ? step : index+step,names.size()));
        notice(tr("Clic pour remplacer les repères par ","Click to replace markers with ")+choice);
    }

    public static void assembler() {
        clear();
        RomGuide.begin();
        if (RomGuide.access()==null) { notice(RomGuide.error("rights")); return; }
        Minecraft.getInstance().gui.setScreen(new AssemblerScreen(null));
    }

    public static void assistant() {
        clear();
        RomGuide.begin();
        if (RomGuide.access()==null) { notice(RomGuide.error("rights")); return; }
        RomAssistant.open(new RomScreen(new AssemblerScreen(null)));
    }

    public static void inspect(boolean edit) {
        RomGuide.begin();
        if (RomGuide.access()==null || !Permissions.allowed(Permissions.Right.MEASURE)) {
            notice(RomGuide.error("rights"));
            return;
        }
        if (!choice.isEmpty()) {
            String name=choice;
            clear();
            RomGuide.load(name);
            notice(tr("Ouverture · ","Opening · ")+name);
            return;
        }
        clear();
        RomMemory memory;
        try { memory=RomGuide.memory(); }
        catch (IllegalArgumentException ex) { assistant(); return; }
        var c=Minecraft.getInstance();
        if (!(c.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK) {
            notice(RomGuide.error("aim"));
            return;
        }
        long request=generation;
        RomGuide.send(access -> {
            try { return read(access,memory,hit); }
            catch (IllegalArgumentException ex) {
                return new Failure(String.valueOf(ex.getMessage()));
            }
        }, response -> {
            if (request!=generation || !Wrench.romMode() || c.gui.screen()!=null) return;
            if (response instanceof Failure failure) {
                notice(failure.code().equals("outside") ? tr("Hors ROM · Vise une case de ","Outside ROM · Aim at a cell of ")+memory.name()
                        : RomGuide.error(failure.code()));
            } else if (response instanceof Reading reading) show(memory,reading,edit);
        });
    }

    private record Failure(String code) {}

    private static @NonNull Reading read(RomAccess access,RomMemory memory,BlockHitResult hit) {
        var grid=memory.grid();
        boolean adjacent=!grid.contains(hit.getBlockPos());
        if (adjacent && !grid.contains(hit.getBlockPos().relative(hit.getDirection())))
            throw new IllegalArgumentException("outside");
        var sample=access.capture(hit,adjacent,false);
        for (int a=0;a<grid.capacity();a++) for (int b=0;b<grid.width();b++) {
            if (!grid.at(a,b).equals(sample.pos())) continue;
            RomReader.Result reading;
            try {
                reading=new RomReader(access,memory,grid.mirror()).scanAt(a);
            } catch (IllegalArgumentException e) {
                if (!grid.mirror() || "rights".equals(e.getMessage())) throw e;
                reading=new RomReader(access,memory).scanAt(a);
            }
            String bits=reading.words().get(a);
            char value=reading.issue(a*grid.width()+b).isEmpty()?bits.charAt(b):'!';
            return new Reading(a,RomGuide.bitNumber(grid.width(),b),bits,value);
        }
        throw new IllegalArgumentException("outside");
    }

    private static void show(RomMemory memory,Reading r,boolean edit) {
        String linked=RomGuide.savedProfile();
        String profile=linked.isEmpty()?Programs.profile():linked;
        String line=RomListing.decode(profile,List.of(r.bits())).source();
        String cell="@"+r.address()+" b"+r.bit()+"="+r.value();
        result=cell+" · "+line;
        revision=RomGuide.revision();
        if (edit) {
            clear();
            Minecraft.getInstance().gui.setScreen(new AssemblerScreen(null,r.address(),profile,line.equals("?")?"":line,r.bits()));
        } else {
            String detail=r.value()=='!' ? tr("Case à vérifier","Check cell")
                    : line.equals("?") ? tr("Il manque des bits. Rapproche-toi.","Missing bits. Move closer.") : line;
            var role=switch(fr.guimex.redstoneengineering.lab.Assembler.role(profile,r.bits(),r.bit())) {
                case OPCODE -> "Opcode";
                case REGISTER -> tr("Registre","Register");
                case VALUE -> tr("Valeur","Value");
                case PADDING -> tr("Réservé","Reserved");
                case UNKNOWN -> "?";
            };
            notice(memory.name()+" · "+cell+" · "+role+" · "+detail
                    +(r.bits().length()<=16?" · "+r.bits():""));
        }
    }
}
