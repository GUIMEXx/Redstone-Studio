package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Un clic n'est possible que sur un bouton visible. Jamais de Panel.reveal ou d'appel de l'action. */
final class BeginnerJourney {
    private final ClientGameTestContext game;
    private int clicks, scrolls, returns;
    private final List<String> problems = new ArrayList<>();
    private record Spot(int x,int y) {}

    BeginnerJourney(ClientGameTestContext game) { this.game=game; }

    private Spot visible(String label) {
        return game.computeOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel panel)) return null;
            for (var item : panel.children()) {
                if (item instanceof Button b && b.active && panel.reachable(b)
                        && b.getMessage().getString().equals(label))
                    return new Spot(b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2);
            }
            return null;
        });
    }

    private void arrive() {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),30);
        game.waitTicks(2);
    }

    private void press(Spot spot) {
        AutoDustScreenGameTest.moveGuiCursor(game,spot.x,spot.y);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        clicks++;
        game.waitTicks(3);
    }

    private void click(String label) {
        arrive();
        for (int i=0;i<32;i++) {
            var spot=visible(label);
            if (spot!=null) {
                press(spot);
                if (label.equals("<")) returns++;
                return;
            }
            var b=Objects.requireNonNull(game.computeOnClient(c-> Objects.requireNonNull(c.gui.screen()).getRectangle()));
            int before=Objects.requireNonNull(game.computeOnClient(c->((Panel)Objects.requireNonNull(c.gui.screen())).scrollOffset()));
            AutoDustScreenGameTest.moveGuiCursor(game,b.left()+30,b.bottom()-38);
            game.getInput().scroll(-1);
            scrolls++;
            game.waitTicks(5);
            if (Boolean.TRUE.equals(game.computeOnClient(c->((Panel)Objects.requireNonNull(c.gui.screen())).scrollOffset()==before))) break;
        }
        throw new AssertionError("Bouton hors de portée · "+label);
    }

    private void home() {
        if (Boolean.TRUE.equals(game.computeOnClient(c->c.gui.screen()!=null))) {
            if (visible("Accueil")!=null) click("Accueil");
            game.getInput().pressKey(InputConstants.KEY_ESCAPE);
            AutoDustScreenGameTest.assertClosed(game);
        }
        game.getInput().pressKey(InputConstants.KEY_F7);
        arrive();
    }

    void checkBinding(String key) {
        home();
        var field = Objects.requireNonNull(game.computeOnClient(c -> {
            var panel = (Panel)Objects.requireNonNull(c.gui.screen());
            for (var entry : panel.children()) if (entry instanceof EditBox e && panel.reachable(e))
                return new Spot(e.getX()+8,e.getY()+6);
            return null;
        }));
        press(field);
        game.getInput().typeChars(Objects.requireNonNull(key));
        game.getInput().pressKey(InputConstants.KEY_RETURN);
        arrive();
        game.takeScreenshot("recherche-touche");
        click(key+" · AutoDust");
        game.waitForScreen(fr.guimex.redstoneengineering.client.autodust.AutoDustScreen.class);
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        arrive();
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
    }

    void quickAndPin() {
        var input=game.getInput();
        input.holdKey(InputConstants.KEY_F7);
        game.waitTicks(5);
        input.releaseKey(InputConstants.KEY_F7);
        arrive();
        for (String space : List.of("Bâtir","Analyse","Étude","Accès")) click(space);
        var field=Objects.requireNonNull(game.computeOnClient(c -> {
            var panel=(Panel)Objects.requireNonNull(c.gui.screen());
            for(var item:panel.children()) if (item instanceof EditBox e && panel.reachable(e))
                return new Spot(e.getX()+6,e.getY()+6);
            return null;
        }));
        press(field);
        input.typeChars("autodust");
        input.pressKey(InputConstants.KEY_RETURN);
        game.waitTicks(5);
        if (visible("Retirer des favoris")==null) click("Épingler");
        arrive();
        if (visible("Retirer des favoris")==null) throw new AssertionError("Favori absent");
        game.takeScreenshot("joueur-favori");
        home();
        click("★  AutoDust");
        game.waitForScreen(fr.guimex.redstoneengineering.client.autodust.AutoDustScreen.class);
        input.pressKey(InputConstants.KEY_ESCAPE);
        arrive();
        input.pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        input.holdKey(InputConstants.KEY_F7);
        game.waitTicks(8);
        input.releaseKey(InputConstants.KEY_F7);
        game.waitTicks(2);
        game.takeScreenshot("joueur-roue");
        input.pressKey(InputConstants.KEY_4);
        game.waitForScreen(fr.guimex.redstoneengineering.client.autodust.AutoDustScreen.class);
        game.waitTicks(6);
    }

    void persistence(boolean restored) {
        if (restored) {
            home();
            click("★  AutoDust");
            game.waitForScreen(fr.guimex.redstoneengineering.client.autodust.AutoDustScreen.class);
            game.takeScreenshot("relance-autodust");
            game.getInput().pressKey(InputConstants.KEY_ESCAPE);
            arrive();
        } else quickAndPin();
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        PackJourney.resumeCourse(game,restored);
        home();
        click("Étude");
        click("Circuit");
        var board=new BoardJourney(game);
        if (restored) board.restore();
        else board.play();
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        arrive();
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
    }

    void play() {
        home();
        game.takeScreenshot("debut-accueil");
        String[][] groups={{"Accès","Guide rapide","Outil actif","Modifier le HUD","Réglages"},
                {"Bâtir","Construction","Routage et bus","Projets"},
                {"Analyse","Inspecteur","Instruments","Diagnostic"},
                {"Étude","Académie","Laboratoire","Circuit","CPU"}};
        int pages=0;
        for (String[] row:groups) {
            if (!row[0].equals("Accès")) click(row[0]);
            for (int i=1;i<row.length;i++) {
                var name=row[i];
                int before=scrolls;
                click(name);
                arrive();
                String title=game.computeOnClient(c->Objects.requireNonNull(c.gui.screen()).getTitle().getString());
                String expected = switch (name) {
                    case "Laboratoire" -> "Labo · Virtuel";
                    case "Circuit","CPU" -> name+" · Virtuel";
                    default -> name;
                };
                if (!expected.equals(title)) throw new AssertionError("Ouverture · "+name+" → "+title);
                game.takeScreenshot("debut-page-"+(++pages));
                LogUtils.getLogger().info("JOUEUR · {} → {} · {} cran(s) pour ouvrir",name,title,scrolls-before);
                click("<");
                arrive();
            }
        }
        LogUtils.getLogger().info("JOUEUR · {} pages · {} clics dont {} retours · {} crans",pages,clicks,returns,scrolls);
        String[][] queries={{"multicle","Guide rapide"},{"repeteur","Équiper · Répéteur"},
                {"poudre","AutoDust"},{"sonde","Instruments"},{"aide","Guide rapide"},
                {"sauvegarde","Construction"},{"addition","CPU · Virtuel"},{"horloge","Instruments"},
                {"bus","Routage et bus"},{"oscilloscope","Instruments"},
                {"portes logiques","Circuit · Virtuel"},{"copier","Construction · Copies"},
                {"clavier","Réglages · Touches"},{"assembleur","Assembleur"},
                {"rom physique","ROM physique"},{"mode rom","Assistant ROM"},{"poids guides","Assistant ROM"},
                {"figer le trace","Instruments · Oscillo"},{"controle du temps","Instruments · Temps"},
                {"edition de zone","Réglages · Droits"},{"bits par mot","ROM physique"},
                {"pack enseignant","Académie · Packs"},{"sauvegarde de session","Construction · Zone"},
                {"cpu 5","Assembleur"},{"banc de test","Labo · Banc"},{"recolorer","Construction · Teinte"},
                {"mot binaire","Construction · ROM"},
                {"F8","F8 · AutoDust"},{"F9","F9 · AutoDust"},{"j","J · Instruments"}};
        for (String[] query:queries) {
            home();
            var field=Objects.requireNonNull(game.computeOnClient(c->{
                var panel=(Panel)Objects.requireNonNull(c.gui.screen());
                for(var entry:panel.children()) if (entry instanceof EditBox e && panel.reachable(e))
                    return new Spot(e.getX()+8,e.getY()+6);
                return null;
            }));
            press(field);
            game.getInput().typeChars(Objects.requireNonNull(query[0]));
            game.getInput().pressKey(InputConstants.KEY_RETURN);
            game.waitTicks(4);
            var results=game.computeOnClient(c->{
                var panel=(Panel)Objects.requireNonNull(c.gui.screen());
                return panel.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(panel::reachable).map(b->b.getMessage().getString()).toList();
            });
            if (!Objects.requireNonNull(results).contains(query[1])) problems.add(query[0]);
            LogUtils.getLogger().info("JOUEUR · recherche {} → {}",query[0],results);
            if (List.of("copier","clavier","assembleur","portes logiques","F8","j").contains(query[0]))
                game.takeScreenshot("recherche-"+query[0].replace(' ','-'));
            if ("copier".equals(query[0]) || "clavier".equals(query[0])) {
                click(query[1]);
                arrive();
                String target = "copier".equals(query[0]) ? "Construction" : "Réglages";
                game.waitFor(c -> c.gui.screen() instanceof Panel page
                        && target.equals(page.getTitle().getString()), 30);
                game.takeScreenshot("destination-"+query[0]);
            }
            if ("assembleur".equals(query[0])) {
                click(query[1]);
                game.waitForScreen(fr.guimex.redstoneengineering.client.lab.AssemblerScreen.class);
                game.getInput().pressKey(InputConstants.KEY_ESCAPE);
                arrive();
            }
            if ("multicle".equals(query[0])) {
                game.takeScreenshot("debut-multicle");
                click("Guide rapide");
                arrive();
                game.waitFor(c -> c.gui.screen() instanceof Panel p && p.getTitle().getString().equals("Guide rapide"),20);
                game.takeScreenshot("guide-inventaire");
            }
        }
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        LogUtils.getLogger().info("JOUEUR · recherches à corriger {}",problems);
        if (!problems.isEmpty()) throw new AssertionError("Résultats absents · "+problems);
    }
}
