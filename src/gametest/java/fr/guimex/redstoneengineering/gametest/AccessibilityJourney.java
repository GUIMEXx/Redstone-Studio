package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.builder.Wrench;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;

import java.util.Objects;

import static fr.guimex.redstoneengineering.gametest.ShortcutClientGameTest.field;

/** UI-08/09/11. Clavier pour parcourir les commandes, clics sur les seules commandes visibles. */
final class AccessibilityJourney {
    private static final String ADVANCED="Options avancées et aide";
    private static final String BLUR="Flou en arrière-plan";
    private static final String PREVIEW="Multiclé · aperçu";
    private static final String SYMBOLS="Distinguer les états par + et −";
    private static final String SOUND="Sons des boutons";
    private final ClientGameTestContext game;

    private AccessibilityJourney(ClientGameTestContext game) { this.game=game; }

    static void play(ClientGameTestContext game,TestServerContext server) {
        new AccessibilityJourney(game).check();
    }

    private void check() {
        boolean sound=Industrial.sound, motion=Industrial.motion, symbols=Industrial.symbols;
        boolean blur=Industrial.blur, ghost=Wrench.ghost;
        open();
        click("Réglages");
        click("Aspect");
        String theme=theme();
        try {
            folded(BLUR,PREVIEW);
            if (sound) click(SOUND);
            if (motion) click("Animations");
            if (!symbols) click(SYMBOLS);
            silent();
            if (!Industrial.symbols) throw new AssertionError("Symboles absents");
            click(ADVANCED);
            InspectorJourney.checkLabels(game,"Les refus restent lisibles sans animation.",
                    "Peut réduire les performances graphiques.","Peut coûter des images par seconde.");
            if (!Industrial.blur) click(BLUR);
            if (!Industrial.blur) throw new AssertionError("Flou inactif");
            game.waitTicks(8);
            game.takeScreenshot("accessibilite-flou-actif");
            restore(BLUR,"Rétablir Flou · non");
            if (Industrial.blur) throw new AssertionError("Le flou reste actif après rétablissement");
            game.takeScreenshot("accessibilite-cout-flou");
            if (Wrench.ghost) click(PREVIEW);
            if (Wrench.ghost) throw new AssertionError("Aperçu de pose encore actif");
            restore(PREVIEW,"Rétablir Aperçu · oui");
            if (!Wrench.ghost) throw new AssertionError("Aperçu de pose non rétabli");
            game.takeScreenshot("accessibilite-cout-apercu");
            click(ADVANCED);
            folded(BLUR,PREVIEW);
            rejectTheme("Profil à copier","Appliquer","Format ou contraste invalide. Essaie le thème par défaut.");
            game.takeScreenshot("accessibilite-refus-sans-effets");
            close();
            AutoDustScreenGameTest.setDisplay(game,960,720,3,"en_us");
            open();
            click("Settings");
            click("Theme");
            folded("Background blur","Wrench · preview");
            if (!theme.equals(theme())) throw new AssertionError("Profil altéré par le refus");
            click("Advanced options and help");
            InspectorJourney.checkLabels(game,"Refusals remain visible without motion.",
                    "Can reduce graphics performance.","Can lower frame rate.");
            hover("Background blur");
            game.takeScreenshot("accessibility-small-blur");
            hover("Wrench · preview");
            game.takeScreenshot("accessibility-small-preview");
            click("Advanced options and help");
            rejectTheme("Copy or paste a profile","Apply","Check format and contrast. Try the default theme.");
            game.takeScreenshot("accessibility-small-rejected");
            click("<");
            click("Quick guide");
            click("Tutorial");
            click("Next");
            demonstration();
            click("Skip");
            close();
        } finally {
            if (Boolean.TRUE.equals(game.computeOnClient(c -> c.gui.screen() instanceof Panel))) close();
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            open();
            click("Réglages");
            click("Aspect");
            if (Industrial.blur!=blur || Wrench.ghost!=ghost) {
                click(ADVANCED);
                if (Industrial.blur!=blur) click(BLUR);
                if (Wrench.ghost!=ghost) click(PREVIEW);
                click(ADVANCED);
            }
            if (Industrial.symbols!=symbols) click(SYMBOLS);
            if (Industrial.sound!=sound) click(SOUND);
            if (Industrial.motion!=motion) click("Animations");
            if (Industrial.sound!=sound || Industrial.motion!=motion || Industrial.blur!=blur ||
                    Industrial.symbols!=symbols || Wrench.ghost!=ghost || !theme.equals(theme()))
                throw new AssertionError("Réglages initiaux non retrouvés");
            close();
        }
        LogUtils.getLogger().info("Accessibilité · options avancées, rétablissement, refus silencieux FR/EN et tutoriel volontaire en 320×240");
    }

    private void rejectTheme(String label,String apply,String expected) {
        silent();
        int length=theme().length();
        click(label);
        var input=game.getInput();
        input.pressKey(InputConstants.KEY_END);
        for (int i=0;i<length;i++) input.pressKey(InputConstants.KEY_BACKSPACE);
        input.typeChars("RE1-L-125-FFFFFF");
        game.waitTicks(3);
        if (!theme().equals("RE1-L-125-FFFFFF")) throw new AssertionError("Profil de test mal saisi");
        click(apply);
        game.waitTicks(8);
        game.runOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p) || !field(p,"message").toString().contains(expected))
                throw new AssertionError("Refus non signalé "+expected);
        });
    }

    private String theme() {
        return Objects.requireNonNull(game.computeOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("Réglages fermés");
            return p.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                    .map(EditBox::getValue).findFirst().orElseThrow();
        }));
    }

    private void silent() {
        if (Industrial.sound || Industrial.motion) throw new AssertionError("Sons ou animations réactivés");
    }

    private void demonstration() {
        silent();
        game.waitTicks(12);
        InspectorJourney.checkLabels(game,"Step 1/8","Output 00");
        click("Play");
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !step(p).startsWith("Step 1/8"),80);
        click("Pause");
        String paused=Objects.requireNonNull(game.computeOnClient(c -> step((Panel)Objects.requireNonNull(c.gui.screen()))));
        game.waitTicks(12);
        InspectorJourney.checkLabels(game,paused);
        game.takeScreenshot("accessibility-small-pause");
        click("Step");
        int next=Integer.parseInt(paused.substring(5,6))%8+1;
        InspectorJourney.checkLabels(game,"Step "+next+"/8");
        silent();
    }

    private static String step(Panel panel) {
        for (Object row:(java.util.List<?>)field(panel,"rows")) {
            if (field(row,"previous") instanceof String text && text.startsWith("Step ")) return text;
        }
        return "Step 1/8";
    }

    private void folded(String first,String second) {
        game.runOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p) || p.children().stream().anyMatch(w -> w instanceof Button b &&
                    (b.getMessage().getString().equals(first) || b.getMessage().getString().equals(second))))
                throw new AssertionError("Options avancées visibles par défaut");
        });
    }

    private void open() {
        game.getInput().pressKey(InputConstants.KEY_F7);
        ready();
    }

    private void close() {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        game.waitTicks(4);
    }

    private void ready() {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),60);
        game.waitTicks(4);
    }

    private void click(String name) { point(name,"",true); }

    private void hover(String name) { point(name,"",false); }

    private void restore(String setting,String label) { point(label,setting,true); }

    /** Plusieurs lignes portent le même nom. Choisir le rétablissement placé sous le bon réglage. */
    private void point(String name,String after,boolean press) {
        ready();
        for (int attempt=0;attempt<48;attempt++) {
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                boolean found=after.isEmpty();
                for (var child:p.children()) {
                    if (!(child instanceof AbstractWidget b)) continue;
                    String label=b.getMessage().getString();
                    if (!found) { found=label.equals(after); continue; }
                    if (!(b instanceof Button && label.equals(name) || b instanceof EditBox && label.startsWith(name))) continue;
                    if (!b.active || !p.reachable(b)) break;
                    return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                }
                return new int[0];
            });
            if (xy!=null && xy.length==2) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                if (press) game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(press ? 5 : 12);
                return;
            }
            game.getInput().pressKey(InputConstants.KEY_TAB);
            game.waitTicks(1);
        }
        game.takeScreenshot("accessibilite-commande-absente");
        throw new AssertionError("Commande inaccessible "+name+" après "+after);
    }
}
