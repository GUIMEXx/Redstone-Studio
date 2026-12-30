package fr.guimex.redstoneengineering.client.lab;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.lab.Assembler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import java.util.concurrent.atomic.AtomicReference;

public final class ProfileKeys {
    private static final AtomicReference<String> clip=new AtomicReference<>("");
    public static void open(Minecraft mc) {
        Programs.edit(Assembler.LDI_12,"");
        var screen=new AssemblerScreen(null,-1,Programs.profile(),"","",clip::get,clip::set);
        mc.gui.setScreen(screen);
        for (char ch:"LDI R0 5".toCharArray()) {
            if (!screen.charTyped(new CharacterEvent(ch))) throw new AssertionError("saisie "+ch);
        }
        screen.keyPressed(new KeyEvent(InputConstants.KEY_RETURN,0,InputConstants.MOD_CONTROL));
        if (Programs.image()==null) throw new AssertionError("Ctrl+Entrée");
    }

    public static void transfer(Minecraft mc) {
        var screen=(AssemblerScreen) mc.gui.screen();
        requireNonNull(screen).keyPressed(new KeyEvent(InputConstants.KEY_C,'c',InputConstants.MOD_CONTROL | InputConstants.MOD_SHIFT));
        if (!clip.get().equals(Assembler.exportProfile(Assembler.LDI_12))) throw new AssertionError("Ctrl+Maj+C");
        clip.set(Assembler.exportProfile(Assembler.LDI_16));
        var paste=new KeyEvent(InputConstants.KEY_V,'v',InputConstants.MOD_CONTROL);
        screen.keyPressed(paste);
        if (!Programs.profile().equals(Assembler.LDI_12)) throw new AssertionError("premier collage");
        screen.keyPressed(paste);
        if (!Programs.profile().equals(Assembler.LDI_16) || !Programs.source().equals("LDI R0 5"))
            throw new AssertionError("double collage");
    }
}
