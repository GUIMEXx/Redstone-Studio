package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.lab.AssemblerScreen;
import fr.guimex.redstoneengineering.client.lab.Programs;
import fr.guimex.redstoneengineering.client.lab.BoardCanvas;
import fr.guimex.redstoneengineering.lab.LogicBoard;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import java.util.List;
import java.util.Objects;

/** Uniquement souris et clavier pour agir. Le modèle sert à vérifier les effets. */
final class ProgramJourney {
    private final ClientGameTestContext game;

    ProgramJourney(ClientGameTestContext game) { this.game=game; }

    private void click(int x,int y) {
        AutoDustScreenGameTest.moveGuiCursor(game,x,y);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        game.waitTicks(3);
    }

    private void action(int n) { click(60+n*104,41); }

    private void type(String text) {
        var input=game.getInput();
        click(45,76);
        input.holdKey(InputConstants.KEY_LCONTROL);
        try { input.pressKey(InputConstants.KEY_A); }
        finally { input.releaseKey(InputConstants.KEY_LCONTROL); }
        int i=0;
        for (String line:text.split("\n",-1)) {
            if (i++>0) input.pressKey(InputConstants.KEY_RETURN);
            if (!line.isEmpty()) input.typeChars(Objects.requireNonNull(line));
        }
        game.waitTicks(2);
    }

    private void checkWords() {
        game.runOnClient(_ -> {
            var image=Programs.image();
            if (image==null || !image.words().stream().map(w -> w.bits()).toList()
                    .equals(List.of("1011","0101","1100","0001")))
                throw new AssertionError("Programme incorrect "+Programs.profile()+" / "+Programs.source());
        });
    }

    private void panel() {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),40);
        game.waitTicks(3);
    }

    private void checkRom(int address, int expected) {
        game.runOnClient(c -> {
            var canvas=Objects.requireNonNull(c.gui.screen()).children().stream()
                    .filter(BoardCanvas.class::isInstance).<BoardCanvas>map(BoardCanvas.class::cast)
                    .findFirst().orElseThrow();
            var board=canvas.document();
            if (board.nodes().size()!=3 || board.links().size()!=2 || board.node(1).kind()!=LogicBoard.Kind.ROM
                    || canvas.signal(2)!=address || canvas.signal(3)!=expected)
                throw new AssertionError("ROM @"+address+" = "+expected+" · "+board.encode());
        });
    }

    private void cycleRom() {
        int[] words={11,5,12,1};
        for(int i=0;i<4;i++) {
            checkRom(i,words[i]);
            click(209,193);
        }
        checkRom(0,11);
    }

    private void simulatedRom() {
        panel();
        click(585,39);
        click(44,158);
        click(420,15);
        game.waitForScreen(AssemblerScreen.class);
        click(185,15);
        panel();
        game.takeScreenshot("rom-simulation");
        cycleRom();
        click(585,39);
        click(44,82);
        click(44,101);
        click(44,158);
        click(44,120);
        game.takeScreenshot("rom-relecture");
        cycleRom();
        click(364,193);
        click(420,15);
        game.waitForScreen(AssemblerScreen.class);
        type("LIRE 7");
        action(2);
        click(293,15);
        panel();
        checkRom(0,7);
        click(231,39);
        checkRom(0,11);
    }

    // typeChars envoie déjà le caractère, même lorsque le clavier système est coupé.
    private void nativeInput(boolean expected) {
        game.runOnClient(c -> {
            boolean enabled=org.lwjgl.sdl.SDLKeyboard.SDL_TextInputActive(c.getWindow().handle());
            if (enabled!=expected) throw new AssertionError("Saisie système active="+enabled+", attendu="+expected);
        });
    }

    private void emptyEditor() {
        type("");
        game.getInput().pressKey(InputConstants.KEY_BACKSPACE);
        game.waitTicks(2);
    }

    private void directTyping() {
        var input=game.getInput();
        String originalProfile=Programs.profile(), originalCode=Programs.source();
        action(0);
        emptyEditor();
        action(0);
        emptyEditor();
        action(2);
        game.runOnClient(_ -> {
            if (!Programs.profile().isEmpty() || !Programs.source().isEmpty()) throw new AssertionError("Effacement");
        });
        game.takeScreenshot("assembleur-vide");
        click(123,76);
        nativeInput(true);
        input.pressKey(InputConstants.KEY_TAB);
        game.waitTicks(2);
        nativeInput(false);
        click(123,76);
        nativeInput(true);
        input.holdKey(InputConstants.KEY_L);
        try { input.typeChars("l"); } finally { input.releaseKey(InputConstants.KEY_L); }
        game.waitTicks(2);
        game.runOnClient(_ -> {
            if (!Programs.source().equals("l")) throw new AssertionError("Première lettre "+Programs.source());
        });
        input.typeChars("ire 5");
        game.waitTicks(2);
        game.takeScreenshot("assembleur-saisie-directe");
        action(2);
        click(30,332);
        nativeInput(true);
        click(90,76);
        nativeInput(true);
        input.typeChars("4");
        input.pressKey(InputConstants.KEY_RETURN);
        input.typeChars("LIRE 0 u3");
        game.waitTicks(2);
        game.runOnClient(_ -> {
            if (!Programs.source().equals("lire 5") || !Programs.profile().equals("4\nLIRE 0 u3"))
                throw new AssertionError("Documents "+Programs.profile()+" / "+Programs.source());
        });
        type(originalProfile);
        action(0);
        type(originalCode);
        action(2);
        checkWords();
    }

    void play() {
        click(420,15);
        game.waitForScreen(AssemblerScreen.class);
        action(2);
        checkWords();
        nativeInput(true);
        game.takeScreenshot("assembleur-mots");
        directTyping();
        boolean replacing=Boolean.TRUE.equals(game.computeOnClient(_ -> Programs.occupied(1)));
        action(4);
        if (replacing) action(4);
        if (Boolean.TRUE.equals(game.computeOnClient(_ -> !Programs.occupied(1)))) throw new AssertionError("Sauvegarde");
        type("# exemple\n\nLIRE 8");
        game.runOnClient(_ -> {
            if (Programs.image()!=null || !Programs.source().equals("# exemple\n\nLIRE 8"))
                throw new AssertionError("Texte ou invalidation "+Programs.source());
        });
        action(2);
        game.takeScreenshot("assembleur-erreur");
        click(30,332);
        game.getInput().pressKey(InputConstants.KEY_END);
        game.getInput().pressKey(InputConstants.KEY_BACKSPACE);
        game.getInput().typeChars("5");
        action(2);
        game.runOnClient(_ -> {
            var image=Programs.image();
            if (image==null || image.words().size()!=1 || !image.words().getFirst().bits().equals("0101")
                    || image.words().getFirst().line()!=3) throw new AssertionError("Correction "+Programs.source());
        });
        // La protection du brouillon doit survivre à la fermeture de l’écran.
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        game.waitForScreen(Panel.class);
        nativeInput(false);
        click(420,15);
        game.waitForScreen(AssemblerScreen.class);
        action(5);
        game.runOnClient(_ -> {
            if (!Programs.source().equals("# exemple\n\nLIRE 5")) throw new AssertionError("Brouillon perdu");
        });
        action(5);
        action(2);
        checkWords();
        action(0);
        type("12\nLIRE 1111 u8\nECRIRE 01001100 u4");
        action(0);
        type("LIR");
        action(1);
        game.runOnClient(_ -> {
            if (!Programs.source().equals("LIRE 0")) throw new AssertionError("Complétion "+Programs.source());
        });
        type("LIRE 5\nECRIRE 3");
        action(2);
        game.runOnClient(_ -> {
            var image=Programs.image();
            if (image==null || !image.words().stream().map(w -> w.bits()).toList()
                    .equals(List.of("111100000101","010011000011"))) throw new AssertionError("Profil 12 bits");
        });
        click(340,86);
        game.takeScreenshot("assembleur-decodage");
        action(5);
        action(5);
        action(2);
        checkWords();
        AutoDustScreenGameTest.setDisplay(game,960,720,3,"en_us");
        game.waitTicks(6);
        nativeInput(true);
        game.takeScreenshot("assembleur-compact");
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
        game.waitTicks(6);
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        game.waitForScreen(Panel.class);
        checkWords();
        simulatedRom();
    }
}
