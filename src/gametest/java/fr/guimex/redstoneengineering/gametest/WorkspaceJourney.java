package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.shortcut.ClientShortcuts;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.navigation.ScreenRectangle;

import java.util.Objects;

import static fr.guimex.redstoneengineering.gametest.ShortcutClientGameTest.field;
import static fr.guimex.redstoneengineering.gametest.ShortcutClientGameTest.hud;
import org.jspecify.annotations.NonNull;

/** UI-04/05/07/10. Les lectures du HUD servent uniquement d'assertions. */
final class WorkspaceJourney {
    private static final String[] SPACES={"Bâtir","Analyse","Étude"};
    private final ClientGameTestContext game;

    private WorkspaceJourney(ClientGameTestContext game) { this.game=game; }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var player=new WorkspaceJourney(game);
        player.gestures();
        player.spaces();
        player.instrument();
        player.accessibility();
        player.tutorial();
        LogUtils.getLogger().info("Espaces F7 · seuil 6/7, arrêt AutoDust, trois positions, 320×240, barres et HUD indépendant");
    }

    private void gestures() {
        var input=game.getInput();
        input.holdKey(InputConstants.KEY_F7);
        try {
            game.waitTicks(6);
            game.runOnClient(c -> {
                if (c.gui.screen()!=null) throw new AssertionError("Radial avant le septième tick");
            });
        } finally { input.releaseKey(InputConstants.KEY_F7); }
        ready();
        sameAfterDelay();
        close();
        input.holdKey(InputConstants.KEY_F7);
        try {
            game.waitTicks(7);
            game.waitFor(c -> {
                var screen=c.gui.screen();
                return screen!=null && !(screen instanceof Panel)
                        && screen.children().stream().filter(Button.class::isInstance).count()==6;
            },3);
        } finally { input.releaseKey(InputConstants.KEY_F7); }
        sameAfterDelay();
        game.takeScreenshot("espaces-radial-relache");
        input.pressKey(InputConstants.KEY_1);
        ready();
        sameAfterDelay();
        close();
    }

    private void sameAfterDelay() {
        var screen=Objects.requireNonNull(game.computeOnClient(c -> c.gui.screen()));
        game.waitTicks(5);
        game.runOnClient(c -> {
            if (c.gui.screen()!=screen) throw new AssertionError("Double déclenchement de F7");
        });
    }

    private void spaces() {
        arm();
        open();
        var original=new ScreenRectangle[3];
        var moved=new ScreenRectangle[3];
        for (int i=0;i<3;i++) {
            click(SPACES[i]);
            stopped();
            original[i]=box();
            moveTo(20+i*110,32+i*26);
            moved[i]=box();
            if (moved[i].left()!=20+i*110 || moved[i].top()!=32+i*26)
                throw new AssertionError("Déplacement "+SPACES[i]+" "+moved[i]);
        }
        close();
        stopped();
        open();
        for (int i=0;i<3;i++) {
            click(SPACES[i]);
            stopped();
            if (!moved[i].equals(box())) throw new AssertionError("Espace non mémorisé "+SPACES[i]);
            game.takeScreenshot("espaces-position-"+i);
            moveTo(original[i].left(),original[i].top());
            if (!original[i].equals(box())) throw new AssertionError("Retour à la position initiale "+SPACES[i]);
        }
    }

    private void instrument() {
        click("Analyse");
        click("Inspecteur");
        var original=box();
        click("−");
        if (box().height()!=30) throw new AssertionError("Réduction de l'inspecteur");
        try {
            resize(960,720);
            if (box().height()!=30) throw new AssertionError("Instrument rouvert par le changement de taille");
            visible(320,240);
            game.takeScreenshot("espaces-inspecteur-reduit");
            click("+");
            if (box().height()<156) throw new AssertionError("Instrument encore réduit");
            visible(320,240);
            game.takeScreenshot("espaces-inspecteur-restaure");
        } finally { resize(1920,1080); }
        if (!original.equals(box())) throw new AssertionError("Dimensions perdues après retour au grand écran");
        click("<");
        click("Accès");
    }

    private void resize(int width,int height) {
        game.getInput().resizeWindow(width,height);
        game.waitFor(c -> c.getWindow().getGuiScaledWidth()==width/3 &&
                c.getWindow().getGuiScaledHeight()==height/3,60);
        ready();
    }

    private void visible(int width,int height) {
        var r=box();
        if (r.left()<0 || r.top()<0 || r.right()>width || r.bottom()>height)
            throw new AssertionError("Instrument hors écran "+r);
    }

    private void accessibility() {
        click("Réglages");
        click("Aspect");
        boolean symbols=Industrial.symbols, bar=Industrial.shortcutsBar, side=Industrial.sidebar;
        if (!bar) click("Barre rapide");
        if (side) click("Disposition latérale");
        checkBar(false);
        click("Disposition latérale");
        checkBar(true);
        game.takeScreenshot("espaces-barre-laterale");
        if (!side) click("Disposition latérale");
        if (!bar) click("Barre rapide");
        if (!symbols) click("Distinguer les états par + et −");
        if (!Industrial.symbols) throw new AssertionError("Symboles non activés");
        game.takeScreenshot("espaces-symboles");
        if (!symbols) click("Distinguer les états par + et −");
        int original=scale();
        setScale(100);
        close();
        var before=arm();
        game.takeScreenshot("espaces-hud-100");
        open();
        stopped();
        click("Réglages");
        click("Aspect");
        setScale(150);
        game.takeScreenshot("espaces-explications-150");
        close();
        var after=arm();
        game.takeScreenshot("espaces-hud-150");
        open();
        stopped();
        click("Réglages");
        click("Aspect");
        setScale(original);
        if (before.width()!=after.width() || before.height()!=after.height()) throw new AssertionError("HUD agrandi avec le texte "+before+" puis "+after);
        click("<");
    }

    private void checkBar(boolean column) {
        game.runOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("Réglages fermés");
            var buttons=new java.util.ArrayList<Button>();
            for (var child:p.children()) if (child instanceof Button b
                    && b.getMessage().getString().startsWith("Accès · ") && p.reachable(b)) buttons.add(b);
            if (buttons.size()!=4) throw new AssertionError("Barre incomplète "+buttons.size());
            var first=buttons.getFirst();
            if (column && first.getWidth()<=29) throw new AssertionError("Noms de la barre latérale");
            for (int i=1;i<4;i++) {
                var b=buttons.get(i);
                if (column ? b.getX()!=first.getX() || b.getY()<=first.getY() :
                        b.getY()!=first.getY() || b.getX()<=first.getX())
                    throw new AssertionError("Disposition incorrecte de la barre");
            }
        });
    }

    private int scale() {
        return Objects.requireNonNull(game.computeOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("Aspect fermé");
            for (var child:p.children()) if (child instanceof Button b) {
                String label=b.getMessage().getString();
                if (label.startsWith("Taille des explications · ")) return Integer.parseInt(label.substring(label.length()-4,label.length()-1));
            }
            throw new AssertionError("Réglage de la taille absent");
        }));
    }

    private void setScale(int target) {
        for (int i=0;i<2 && scale()!=target;i++) click("Taille des explications · "+scale()+"%");
        if (scale()!=target) throw new AssertionError("Taille des explications bloquée");
    }

    private ScreenRectangle arm() {
        game.getInput().pressKey(InputConstants.KEY_F9);
        game.waitFor(_ -> Boolean.TRUE.equals(field(field(ClientShortcuts.class,"instance"),"confirmed"))
                && field(field(hud(),"presentation"),"format")!=null,60);
        game.waitTicks(12);
        return Objects.requireNonNull(game.computeOnClient(_ -> {
            var b=field(hud(),"bounds");
            return new ScreenRectangle((int)field(b,"x"),(int)field(b,"y"),(int)field(b,"width"),(int)field(b,"height"));
        }));
    }

    private void stopped() {
        game.runOnClient(_ -> {
            if (!Boolean.FALSE.equals(field(field(ClientShortcuts.class,"instance"),"confirmed"))
                    || field(field(hud(),"presentation"),"format")!=null)
                throw new AssertionError("AutoDust réarmé sans geste");
        });
    }

    private void tutorial() {
        click("Guide rapide");
        click("Tutoriel");
        click("Passer");
        InspectorJourney.checkLabels(game,"Premiers gestes");
        close();
        open();
        click("Guide rapide");
        click("Tutoriel");
        InspectorJourney.checkLabels(game,"1/3 · Premiers pas");
        click("Suivant");
        click("Un pas");
        click("Un pas");
        InspectorJourney.checkLabels(game,"Pas 3/8","Sortie 15");
        game.takeScreenshot("espaces-tutoriel-repris");
        click("Passer");
        close();
        stopped();
    }

    private @NonNull ScreenRectangle box() {
        return Objects.requireNonNull(game.computeOnClient(c -> Objects.requireNonNull(c.gui.screen()).getRectangle()));
    }

    private void moveTo(int left,int top) {
        var b=box();
        if (b.left()==left && b.top()==top) return;
        AutoDustScreenGameTest.moveGuiCursor(game,b.left()+36,b.top()+12);
        game.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        try {
            AutoDustScreenGameTest.moveGuiCursor(game,left+36,top+12);
            game.waitTicks(3);
        } finally { game.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT); }
        game.waitTicks(4);
    }

    private void ready() {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),60);
        game.waitTicks(3);
    }

    private void open() {
        game.getInput().pressKey(InputConstants.KEY_F7);
        ready();
    }

    private void close() {
        if (Boolean.TRUE.equals(game.computeOnClient(c->c.gui.screen() instanceof Panel p
                && !p.getTitle().getString().equals("Atelier")))) {
            click("Accueil");
            ready();
        }
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        game.waitTicks(5);
    }

    private void click(String name) {
        ready();
        for (int i=0;i<8;i++) {
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var child:p.children()) if (child instanceof Button b && b.active && p.reachable(b)
                        && b.getMessage().getString().equals(name))
                    return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                return new int[0];
            });
            if (xy!=null && xy.length==2) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                ready();
                return;
            }
            boolean up=i<2 && Boolean.TRUE.equals(game.computeOnClient(c ->
                    c.gui.screen() instanceof Panel p && p.scrollOffset()>0));
            game.getInput().pressKey(up ? InputConstants.KEY_PAGEUP : InputConstants.KEY_PAGEDOWN);
            game.waitTicks(6);
        }
        game.takeScreenshot("espaces-commande-absente");
        throw new AssertionError("Commande inaccessible "+name);
    }
}
