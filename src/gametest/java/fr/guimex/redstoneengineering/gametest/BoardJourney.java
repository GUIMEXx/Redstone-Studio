package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.lab.BoardCanvas;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import java.util.Objects;
import java.util.function.Predicate;

/** Tous les gestes utilisent les coordonnées de l’interface 640 × 360 à l’échelle 3. */
final class BoardJourney {
    private final ClientGameTestContext game;

    BoardJourney(ClientGameTestContext context) { game=context; }

    private void click(int x,int y) {
        AutoDustScreenGameTest.moveGuiCursor(game,x,y);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        game.waitTicks(3);
    }

    private void drag(int x,int y,int endX,int endY) {
        AutoDustScreenGameTest.moveGuiCursor(game,x,y);
        game.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        try {
            game.waitTicks(2);
            AutoDustScreenGameTest.moveGuiCursor(game,(x+endX)/2,(y+endY)/2);
            AutoDustScreenGameTest.moveGuiCursor(game,endX,endY);
            game.waitTicks(3);
        } finally { game.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT); }
        game.waitTicks(3);
    }

    private void check(Predicate<BoardCanvas> condition,String message) {
        game.runOnClient(c -> {
            var canvas = Objects.requireNonNull(c.gui.screen()).children().stream()
                    .filter(BoardCanvas.class::isInstance).<BoardCanvas>map(BoardCanvas.class::cast).findFirst().orElseThrow();
            if (!canvas.visible || !condition.test(canvas)) throw new AssertionError(message+" "+canvas.document().encode());
        });
    }

    void restore() {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),30);
        check(v -> v.document().node(3).y()==0 && v.signal(6)==0,"Exemple au démarrage");
        click(585,39);
        click(44,120);
        check(v -> v.document().node(3).y()<0 && v.document().links().size()==6 && v.signal(6)==1,
                "Relecture de la retenue et du déplacement");
        game.takeScreenshot("relance-circuit");
    }

    void play() {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),30);
        check(v -> v.signal(5)==0 && v.signal(6)==0,"Initial");
        click(208,144);
        check(v -> v.signal(5)==1 && v.signal(6)==0,"Somme");
        click(208,238);
        check(v -> v.signal(5)==0 && v.signal(6)==1,"Retenue");
        game.takeScreenshot("libre-addition");
        drag(364,144,364,103);
        check(v -> v.document().node(3).y()<0 && v.document().links().size()==6,"Déplacement");
        click(407,39);
        check(v -> v.document().nodes().size()==5 && v.document().links().size()==3,"Suppression");
        click(231,39);
        check(v -> v.document().nodes().size()==6 && v.signal(6)==1,"Annulation");
        game.getInput().holdKey(InputConstants.KEY_LSHIFT);
        try {
            click(364,103);
            click(364,238);
        } finally { game.getInput().releaseKey(InputConstants.KEY_LSHIFT); }
        click(407,39);
        check(v -> v.document().nodes().size()==4 && v.document().links().isEmpty(),"Suppression groupée");
        click(231,39);
        check(v -> v.document().nodes().size()==6 && v.document().links().size()==6
                && v.signal(5)==0 && v.signal(6)==1,"Annulation groupée");
        click(585,39);
        click(44,101);
        click(44,158);
        check(v -> v.document().nodes().isEmpty(),"Nouveau");
        click(585,39);
        // Une entrée reliée à une sortie depuis la palette.
        click(44,82);
        click(240,175);
        click(44,101);
        click(470,175);
        check(v -> v.document().nodes().size()==2,"Placement");
        drag(287,175,423,175);
        check(v -> v.document().links().size()==1 && v.signal(2)==0,"Câblage");
        click(240,175);
        check(v -> v.signal(2)==1,"Entrée reliée");
        game.takeScreenshot("libre-connexion");
        click(585,39);
        click(44,120);
        check(v -> v.document().nodes().size()==6 && v.signal(6)==1,"Réouverture");
        click(44,139);
        check(v -> v.document().nodes().size()==12 && v.document().links().size()==12,"Sous-circuit");
        game.takeScreenshot("libre-modules");
        click(44,177);
        check(v -> v.document().nodes().size()==6,"Exemple");
        click(585,39);
        // Sélectionner Mémoire puis poser une horloge. Le bouton Pas doit produire deux fronts.
        click(44,62);
        click(44,120);
        click(44,82);
        click(360,294);
        check(v -> v.document().node(7).kind()==fr.guimex.redstoneengineering.lab.LogicBoard.Kind.CLOCK
                && v.signal(7)==0,"Horloge");
        click(142,39);
        check(v -> v.signal(7)==1,"Horloge haute");
        click(44,317);
        game.takeScreenshot("libre-horloge");
        click(142,39);
        check(v -> v.signal(7)==0,"Horloge basse");
        click(231,39);
        check(v -> v.document().nodes().size()==6,"Annuler l’horloge");
        AutoDustScreenGameTest.setDisplay(game,960,720,3,"en_us");
        game.waitTicks(6);
        check(v -> v.getWidth()==298 && v.document().nodes().size()==6,"Canevas compact");
        game.takeScreenshot("libre-anglais-compact");
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
        game.waitTicks(6);
        check(v -> v.getWidth()==618 && v.document().nodes().size()==6,"Canevas restauré");
        com.mojang.logging.LogUtils.getLogger().info("Circuit libre · entrées, déplacement, suppression, annulation, câblage, sauvegarde et copie validés");
    }
}
