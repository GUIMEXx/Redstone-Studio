package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;

import java.util.Objects;

/** EXT-01/02. Dans un monde neuf sans sonde, les outils restent facultatifs. */
final class ExtensionJourney {
    private static final String THEME="Profil à copier";
    private static final String ISA="Instructions (ISA)";
    private static final String MICRO="Étapes (microcode)";
    private static final String LOAD="Importer profil ou instructions";
    private static final String NAND="gametest / NAND";
    private static final String METER="gametest / P1";
    private final ClientGameTestContext game;

    private ExtensionJourney(ClientGameTestContext game) { this.game=game; }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var player=new ExtensionJourney(game);
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        player.settings();
        player.theme();
        player.modules();
        player.click("<");
        player.click("Étude");
        player.click("CPU");
        String clipboard=game.computeOnClient(c -> c.keyboardHandler.getClipboard());
        try {
            player.processor();
        } finally {
            game.runOnClient(c -> c.keyboardHandler.setClipboard(Objects.requireNonNull(clipboard)));
        }
        player.click("<");
        player.settings();
        player.click("Modules");
        player.disabled();
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        LogUtils.getLogger().info("Extensions F7 · profils visuels et CPU, NAND 1110, retrait et encodage natif 2100");
    }

    private void settings() {
        click("Accès");
        click("Réglages");
    }

    private void theme() {
        click("Aspect");
        String original=value(THEME);
        boolean light=original.startsWith("RE1-D-");
        String trial=light ? "RE1-L-125-003344" : "RE1-D-125-FFEABB";
        try {
            apply(trial);
            checkTheme(trial);
            game.takeScreenshot("extensions-theme-importe");
            apply(light ? "RE1-L-125-FFFFFF" : "RE1-D-125-000000");
            feedback("Format ou contraste invalide. Essaie le thème par défaut.");
            game.takeScreenshot("extensions-theme-refuse");
            click("<");
            settings();
            click("Aspect");
            checkTheme(trial);
        } finally {
            apply(original);
            checkTheme(original);
        }
    }

    private void apply(String text) {
        type(THEME,text);
        click("Appliquer");
    }

    private void checkTheme(String code) {
        if (!code.equals(value(THEME)) || !has("Taille des explications · "+code.substring(6,9)+"%"))
            throw new AssertionError("Taille ou teinte différente du profil "+code);
        game.runOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p) || p.lightTheme()!=code.startsWith("RE1-L-"))
                throw new AssertionError("Contraste de thème incorrect");
        });
    }

    private void modules() {
        click("Modules");
        disabled();
        click("Activer pour cette partie");
        try {
            click(NAND);
            feedback("00 01 10 11   →  1 1 1 0");
            game.takeScreenshot("extensions-nand-1110");
            click(METER);
            feedback("?");
            feedback("Aucune mesure");
        } finally {
            click("Désactiver les outils ajoutés");
        }
        disabled();
        feedback("Outils ajoutés désactivés");
        game.takeScreenshot("extensions-desactivees");
    }

    private void disabled() {
        if (has(NAND) || has(METER) || !has("Activer pour cette partie"))
            throw new AssertionError("Les outils externes sont encore disponibles");
    }

    private void processor() {
        click("ROM");
        String program=value("Programme en édition");
        click("Outils");
        click("Fichiers");
        click("Copier programme");
        feedback("Copié dans le presse-papiers");
        click("Microcode");
        String isa=value(ISA), micro=value(MICRO);
        click(LOAD);
        feedback("Valeur refusée");
        unchanged(isa,micro);
        game.takeScreenshot("extensions-profil-cpu-refuse");
        roundTrip("Copier profil",ISA,isa,micro);
        roundTrip("Copier les instructions",MICRO,isa,micro);
        String instruction=value("Instruction à convertir");
        try {
            type("Instruction à convertir","ADD R0 R1");
            click("Encoder puis décoder");
            InspectorJourney.checkLabels(game,"2100   0010000100000000 → ADD R0 R1");
            game.takeScreenshot("extensions-cpu-autonome");
        } finally {
            type("Instruction à convertir",instruction);
        }
        click("Fichiers");
        click("ROM");
        if (!value("Programme en édition").equals(program)) type("Programme en édition",program);
        click("Suivi");
    }

    private void roundTrip(String copy,String field,String isa,String micro) {
        click(copy);
        feedback("Copié dans le presse-papiers");
        // Rendre le brouillon invalide pour distinguer l'import d'un simple retour à la ROM.
        type(field,"HALT");
        click(LOAD);
        feedback("Brouillon chargé");
        InspectorJourney.checkLabels(game,"✓  ROM");
        click("Outils");
        click("Microcode");
        unchanged(isa,micro);
    }

    private void unchanged(String isa,String micro) {
        if (!isa.equals(value(ISA)) || !micro.equals(value(MICRO)))
            throw new AssertionError("Jeu d’instructions ou microcode différent après import");
    }

    private String value(String label) {
        return game.computeOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
            return p.children().stream().filter(w -> w instanceof EditBox e && e.getMessage().getString().contains(label))
                    .map(w -> Objects.requireNonNull((EditBox)w).getValue()).findFirst().orElseThrow(() -> new AssertionError("Champ absent "+label));
        });
    }

    private void type(String label,String text) {
        click(label);
        int length=value(label).length();
        var input=game.getInput();
        input.pressKey(InputConstants.KEY_END);
        for (int i=0;i<length;i++) input.pressKey(InputConstants.KEY_BACKSPACE);
        if (!text.isEmpty()) input.typeChars(Objects.requireNonNull(text));
        game.waitTicks(3);
        if (!text.equals(value(label))) throw new AssertionError("Saisie incomplète "+label);
    }

    private boolean has(String name) {
        return Objects.requireNonNull(game.computeOnClient(c -> c.gui.screen() instanceof Panel p && p.children().stream()
                .anyMatch(w -> w instanceof Button b && b.getMessage().getString().contains(name))));
    }

    private void feedback(String fragment) {
        game.runOnClient(c -> {
            try {
                var footer=Panel.class.getDeclaredField("message");
                footer.setAccessible(true);
                String actual=(String)footer.get(c.gui.screen());
                if (!actual.contains(fragment)) throw new AssertionError("Message attendu "+fragment+", reçu "+actual);
            } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
        });
    }

    private void click(String label) {
        for (int i=0;i<10;i++) {
            game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var child:p.children()) {
                    if (child instanceof AbstractWidget b && (b instanceof Button || b instanceof EditBox)
                            && b.active && p.reachable(b) && b.getMessage().getString().contains(label)
                            && !b.getMessage().getString().startsWith("Accès · "))
                        return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                }
                return new int[0];
            });
            if (xy!=null && xy.length==2) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(6);
                return;
            }
            boolean up=i<2 && Boolean.TRUE.equals(game.computeOnClient(c ->
                    c.gui.screen() instanceof Panel p && p.scrollOffset()>0));
            game.getInput().pressKey(up ? InputConstants.KEY_PAGEUP : InputConstants.KEY_PAGEDOWN);
            game.waitTicks(5);
        }
        game.takeScreenshot("extensions-commande-absente");
        throw new AssertionError("Commande introuvable "+label);
    }
}
