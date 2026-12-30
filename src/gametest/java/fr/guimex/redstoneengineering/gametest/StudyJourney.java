package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Objects;
import org.jspecify.annotations.NonNull;

/** Un joueur suit les cours par F7, essaie une réponse fausse puis reprend depuis le catalogue. */
public final class StudyJourney {
    public static void revokeHints(ClientGameTestContext game,Runnable revoke,Runnable restore) {
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
        game.waitTicks(10);
        var player=new StudyJourney(game);
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        player.click("Étude");
        player.click("Académie");
        if (player.has("Catalogue")) player.click("Catalogue");
        player.answer("0110");
        player.click("Indice");
        player.labels("Commence par le 1 de droite. Reporte la retenue à chaque étape.","Additionne les chiffres de droite à gauche. Ajoute chaque retenue à la colonne suivante.");
        revoke.run();
        game.waitTicks(6);
        player.labels("Ce serveur masque les indices");
        if (player.has("Indice") || player.has("Revoir le demi-additionneur"))
            throw new AssertionError("Aide accessible après révocation");
        game.takeScreenshot("academie-revocation");
        restore.run();
        game.waitTicks(6);
        for (String phrase : java.util.List.of("Commence par le 1 de droite. Reporte la retenue à chaque étape.","Additionne les chiffres de droite à gauche. Ajoute chaque retenue à la colonne suivante.")) {
            if (InspectorJourney.displayed(game).contains(phrase)) throw new AssertionError("Indice restauré "+phrase);
        }
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
    }
    private static final String REPEATER="1 · Le répéteur", ADD="4 · Addition et retenue";
    private static final @NonNull BlockPos TARGET=new BlockPos(0,91,0);
    private final ClientGameTestContext game;

    private StudyJourney(ClientGameTestContext game) { this.game=game; }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var player=new StudyJourney(game);
        server.runCommand("tp @a 0.5 94 3.5 180 28");
        game.waitFor(c -> c.level!=null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
        server.runCommand("fill -2 90 -2 2 90 5 minecraft:smooth_stone");
        server.runCommand("fill -2 91 -2 2 95 5 minecraft:air");
        server.runCommand("setblock 0 91 0 minecraft:repeater[facing=west,delay=3]");
        server.runCommand("tp @a 0.5 91 3.5 180 28");
        game.waitFor(c -> {
            var local=c.player;
            return local!=null && local.onGround() && Math.abs(local.getY()-91)<.01;
        },50);
        game.getInput().lookAt(180,28);
        game.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                && TARGET.equals(hit.getBlockPos()),50);
        game.waitTicks(4);
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        player.click("Étude");
        player.click("Académie");
        if (player.has("Catalogue")) player.click("Catalogue");
        player.repeater();
        player.clock();
        player.quiz();
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        server.runOnServer(s -> {
            if (s.overworld().getBlockState(TARGET).getOptionalValue(RepeaterBlock.DELAY).orElse(0)!=3)
                throw new AssertionError("La démonstration a modifié la cible");
        });
        LogUtils.getLogger().info("Académie F7 · trois niveaux, 3 RT, favoris, 16 GT = 1,25 Hz, fronts et retenue corrigée");
    }

    private void repeater() {
        click("Tous les cours");
        boolean starred=has(REPEATER);
        allLessons();
        click(REPEATER);
        if (starred) click("Favori");
        click("Favori");
        if (has("Détaillé")) click("Détaillé");
        if (has("Expert")) click("Expert");
        labels("Quand l’entrée s’allume, le répéteur attend puis renvoie un signal à pleine puissance (15).");
        game.takeScreenshot("academie-essentiel");
        click("Essentiel");
        labels("Aligne un levier, trois poudres, un répéteur et une lampe. Oriente la flèche vers la lampe. Clique droit pour changer le délai.");
        game.takeScreenshot("academie-detaille");
        click("Détaillé");
        labels("Aligne un levier, trois poudres, un répéteur et une lampe. Oriente la flèche vers la lampe. Clique droit pour changer le délai.","La sortie se verrouille");
        game.takeScreenshot("academie-expert");
        click("Expert");
        for (int i=0;i<3 && !has("Délai · 1 RT");i++) click("Délai ·");
        labels("+2 GT");
        click("Délai · 1 RT");
        labels("+4 GT");
        click("Délai · 2 RT");
        labels("+6 GT");
        click("Modèle 3D");
        click("Pivoter de 90°");
        for (int i=0;i<5;i++) click("+1 GT");
        game.takeScreenshot("academie-modele-avant");
        click("+1 GT");
        game.takeScreenshot("academie-modele-apres");
        click("Animer");
        game.waitTicks(10);
        click("Pause");
        click("Masquer le modèle");
        click("Vérifier la cible · 3 RT");
        game.runOnClient(c -> {
            try {
                var footer=Panel.class.getDeclaredField("message");
                footer.setAccessible(true);
                if (!"Défi réussi".equals(footer.get(c.gui.screen())))
                    throw new AssertionError("Défi 3 RT non validé");
            } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
        });
        game.takeScreenshot("academie-defi-repeteur");
        click("Délai · 3 RT");
        click("Délai · 4 RT");
        click("Catalogue");
        click("Tous les cours");
        game.takeScreenshot("academie-favoris");
        click(REPEATER);
        labels(REPEATER);
        click("Catalogue");
        allLessons();
    }

    private void allLessons() {
        click("Favoris  ›");
        click("Historique  ›");
    }

    private void clock() {
        click("5 · Horloge");
        labels("10 GT · 2.00 Hz");
        for (int i=0;i<6;i++) click("+ 1 GT");
        labels("16 GT · 1.25 Hz");
        game.takeScreenshot("academie-horloge-16gt");
        click("Repérer un changement de signal");
        labels("Front montant ou descendant","Le passage de 0 à 1 est un front montant. Le retour de 1 à 0 est un front descendant.");
        game.takeScreenshot("academie-fronts");
        click("Catalogue");
    }

    private void quiz() {
        answer("0110");
        labels("Commence par le 1 de droite. Reporte la retenue à chaque étape.");
        click("Indice");
        labels("Additionne les chiffres de droite à gauche. Ajoute chaque retenue à la colonne suivante.");
        game.takeScreenshot("academie-retenue-indices");
        click("Revoir le demi-additionneur");
        labels("Un demi-additionneur additionne deux bits. Il a deux sorties, la somme et la retenue.");
        click("Catalogue");
        answer("1000");
        labels("Bonne réponse !");
        game.takeScreenshot("academie-retenue-corrigee");
        click("Cours");
        click("Catalogue");
        if (!has("[x] "+ADD)) throw new AssertionError("Réussite absente du catalogue");
    }

    private void answer(String bits) {
        click(ADD);
        click("Quiz");
        labels("Écris 0111 + 0001 avec quatre chiffres binaires.");
        click("");
        game.getInput().typeChars(Objects.requireNonNull(bits));
        game.waitTicks(3);
        click("Vérifier");
    }

    private void labels(String... required) { InspectorJourney.checkLabels(game,required); }

    private boolean has(String name) {
        return Objects.requireNonNull(game.computeOnClient(c -> c.gui.screen() instanceof Panel p && p.children().stream()
                .anyMatch(w -> w instanceof Button b && b.getMessage().getString().contains(name))));
    }

    /** Le nom vide désigne le seul champ de réponse. Aucun déplacement de widget par le test. */
    private void click(String name) {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
        for (int attempt=0;attempt<7;attempt++) {
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var item:p.children()) {
                    if (!(item instanceof AbstractWidget w) || !w.active || !p.reachable(w)) continue;
                    if (name.isEmpty() ? w instanceof EditBox :
                            w instanceof Button && w.getMessage().getString().contains(name))
                        return new int[]{w.getX()+w.getWidth()/2,w.getY()+w.getHeight()/2};
                }
                return new int[0];
            });
            if (Objects.requireNonNull(xy).length!=0) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(6);
                return;
            }
            game.getInput().pressKey(attempt<2 ? InputConstants.KEY_PAGEUP : InputConstants.KEY_PAGEDOWN);
            game.waitTicks(6);
        }
        throw new AssertionError("Commande de cours inaccessible "+name);
    }
}
