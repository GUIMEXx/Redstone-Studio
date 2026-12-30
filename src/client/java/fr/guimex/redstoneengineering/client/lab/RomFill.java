package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.builder.RomMemory;
import fr.guimex.redstoneengineering.builder.RomSelection;
import fr.guimex.redstoneengineering.lab.Assembler;

/** Consentement éphémère, lié à la mémoire et au programme actuellement affichés. */
final class RomFill {
    private static Assembler.Image selected;
    private static long revision;
    private RomFill() {}
    static boolean active() {
        return selected!=null && selected==Programs.image() && revision==RomGuide.revision();
    }
    // Le consentement est consommé dès la préparation. L’aperçu doit encore désigner les NOP ajoutés.
    static int paddingStart(Assembler.Image program,int cells,int width) {
        if (program==null || program.width()!=width || cells%width!=0) return -1;
        int count=program.words().size();
        return cells/width>count?count:-1;
    }

    static void clear() { selected=null; }
    static void toggle() {
        selected=active()?null:Programs.image();
        revision=RomGuide.revision();
    }
    static Assembler.Image image(RomMemory memory,Assembler.Image original) {
        if(!active())return original;
        clear();
        return RomSelection.fill(original,memory.grid().capacity(),Programs.profile());
    }
}
