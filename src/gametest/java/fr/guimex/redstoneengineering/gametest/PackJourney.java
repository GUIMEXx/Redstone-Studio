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

/** ACA-08/09. Le joueur échange le texte du pack dans le champ F7 sans ouvrir le carnet. */
final class PackJourney {
    private static final String ORIGINAL="Lampe du laboratoire";
    private static final String IMPORTED="Levier du laboratoire";
    private static final String JSON="{\"schema\":1,\"lessons\":[{\"title\":\"Levier du laboratoire\","
            +"\"concept\":\"Un levier garde sa position.\",\"details\":\"Actionne le levier.\","
            +"\"expert\":\"Lis la force du signal.\",\"question\":\"Force maximale ?\","
            +"\"hint\":\"Quinze.\",\"answer\":\"15\"}]}";
    private static final String REPLACE="Remplacer le pack";
    private final ClientGameTestContext game;

    private PackJourney(ClientGameTestContext game) { this.game=game; }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var player=new PackJourney(game);
        player.open();
        player.profiles();
        player.exchange();
        player.close();
        LogUtils.getLogger().info("Académie F7 · profils, création, version refusée, abandon, import, quiz et récupération");
    }

    private void open() {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Étude");
        click("Académie");
    }

    private void close() {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        game.waitTicks(4);
    }

    static void resumeCourse(ClientGameTestContext game, boolean restored) {
        var player=new PackJourney(game);
        player.open();
        if (restored) {
            player.click("Reprendre");
            player.require("Essentiel");
            InspectorJourney.checkLabels(game,"1 · Le répéteur");
            game.takeScreenshot("relance-reprendre");
            player.click("Catalogue");
            player.click("Tous les cours");
            player.require("1 · Le répéteur");
        } else {
            player.click("Profil · Débutant");
            player.click("Profil · Intermédiaire");
            player.click("Recherche");
            player.type(0,"verrouille");
            player.click("Filtrer");
            player.absent("4 · Addition et retenue");
            player.click("1 · Le répéteur");
            player.require("Expert");
            InspectorJourney.checkLabels(game,"La sortie se verrouille");
            player.click("Favori");
            player.click("Catalogue");
            player.click("Profil · Expert");
            player.click("Profil · Personnalisé");
        }
        player.close();
    }

    private void profiles() {
        for (int i=0;i<3 && !has("Profil · Débutant");i++) click("Profil ·");
        lesson("Débutant","Essentiel");
        click("Profil · Débutant");
        lesson("Intermédiaire","Détaillé","Aligne un levier, trois poudres, un répéteur et une lampe. Oriente la flèche vers la lampe. Clique droit pour changer le délai.");
        click("Profil · Intermédiaire");
        lesson("Expert","Expert","La sortie se verrouille");
        click("Profil · Expert");
        click("1 · Le répéteur");
        click("Expert  ›");
        click("Essentiel  ›");
        click("Catalogue");
        close();
        open();
        lesson("Personnalisé","Détaillé","Aligne un levier, trois poudres, un répéteur et une lampe. Oriente la flèche vers la lampe. Clique droit pour changer le délai.");
        click("Profil · Personnalisé");
        require("Profil · Débutant");
    }

    private void lesson(String profile,String depth,String... lines) {
        require("Profil · "+profile);
        click("1 · Le répéteur");
        require(depth+"  ›");
        InspectorJourney.checkLabels(game,lines);
        click("Catalogue");
    }

    private void exchange() {
        if (!has(ORIGINAL)) {
            click("Créer");
            type(0,ORIGINAL);
            type(1,"Une lampe indique un signal.");
            type(2,"Pose un levier puis une lampe.");
            type(3,"Observe le retard de la lampe.");
            click("Préparer le quiz");
            type(0,"Quelle force signifie aucune alimentation ?");
            type(1,"La plus petite force.");
            click("Ajouter au pack personnel");
            feedback("Remplis tous les champs");
            type(2,"0");
            game.takeScreenshot("academie-editeur-quiz");
            click("Ajouter au pack personnel");
        }
        require(ORIGINAL);
        click("Packs");
        click("Charger pour copier");
        String original=value();
        if (!original.contains(ORIGINAL) || !original.contains("La plus petite force."))
            throw new AssertionError("Export incomplet");
        reject(JSON.replace("\"schema\":1","\"schema\":2"),original);
        reject("{",original);
        type(0,JSON);
        click(REPLACE);
        feedback("Clique encore");
        game.takeScreenshot("academie-remplacement");
        close();
        open();
        require(ORIGINAL);
        absent(IMPORTED);
        click("Packs");
        expect(JSON);
        click(REPLACE);
        feedback("Clique encore");
        click("Charger pour copier");
        expect(original);
        type(0,JSON);
        replace();
        absent(ORIGINAL);
        click(IMPORTED);
        InspectorJourney.checkLabels(game,"Un levier garde sa position.");
        click("Quiz");
        type(0,"15");
        click("Vérifier");
        InspectorJourney.checkLabels(game,"Bonne réponse !");
        game.takeScreenshot("academie-quiz-importe");
        click("Cours");
        click("Catalogue");
        click("Packs");
        click("Charger pour copier");
        expect(JSON);
        reject("{",JSON);
        click("Afficher le pack précédent");
        expect(original);
        feedback("Pack précédent chargé");
        game.takeScreenshot("academie-pack-precedent");
        replace();
        require(ORIGINAL);
        absent(IMPORTED);
        click("Packs");
        click("Charger pour copier");
        expect(original);
        click("Afficher le pack précédent");
        expect(JSON);
        click("Cours");
    }

    private void replace() {
        click(REPLACE);
        feedback("Clique encore");
        click(REPLACE);
    }

    private void reject(String bad,String expected) {
        type(0,bad);
        click(REPLACE);
        feedback(bad.length()>1 ? "Format non reconnu" : "Pack incomplet");
        if (bad.length()>1) game.takeScreenshot("academie-version-refusee");
        else game.takeScreenshot("academie-json-incomplet");
        click("Charger pour copier");
        expect(expected);
        feedback("Pack actuel chargé");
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

    private String value() {
        return game.computeOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("Packs absent");
            for (var child:p.children()) if (child instanceof EditBox e) return e.getValue();
            throw new java.util.NoSuchElementException();
        });
    }

    private void expect(String expected) {
        if (!value().equals(expected)) throw new AssertionError("Contenu du pack différent après copie");
    }

    private boolean has(String name) {
        return Objects.requireNonNull(game.computeOnClient(c -> c.gui.screen() instanceof Panel p && p.children().stream()
                .anyMatch(w -> w instanceof Button b && b.getMessage().getString().contains(name))));
    }

    private void require(String name) {
        if (!has(name)) throw new AssertionError("Commande absente "+name);
    }

    private void absent(String name) {
        if (has(name)) throw new AssertionError("Cours inattendu "+name);
    }

    private static EditBox focusedField(Panel panel) {
        for (var widget : panel.children())
            if (widget instanceof EditBox field && field.isFocused()) return field;
        throw new AssertionError("Aucun champ actif");
    }

    private void type(int field,String text) {
        click("",field);
        var input=game.getInput();
        int length = Objects.requireNonNull(game.computeOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("Éditeur fermé");
            return focusedField(p).getValue().length();
        }));
        if (length>0) {
            input.pressKey(InputConstants.KEY_END);
            game.waitTicks(2);
            for (int i=0;i<length;i++) input.pressKey(InputConstants.KEY_BACKSPACE);
            game.waitTicks(3);
            if (!value().isEmpty()) throw new AssertionError("Effacement incomplet · "+value().length());
        }
        input.typeChars(Objects.requireNonNull(text));
        game.waitTicks(3);
        game.runOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("Éditeur fermé");
            var editor=focusedField(p);
            String actual=editor.getValue();
            if (!actual.equals(text)) throw new AssertionError("Saisie différente · champ "+field
                    +" · reçu "+actual.length()+" caractères sur "+text.length());
        });
    }

    private void click(String name) { click(name,-1); }

    private void click(String name,int field) {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
        for (int attempt=0;attempt<14;attempt++) {
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                int index=0;
                for (var item:p.children()) {
                    if (!(item instanceof AbstractWidget w)) continue;
                    boolean match=field>=0 ? w instanceof EditBox && index++==field :
                            w instanceof Button && w.getMessage().getString().contains(name);
                    if (match && w.active && p.reachable(w))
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
        throw new AssertionError("Commande inaccessible "+(field>=0 ? "champ "+field : name));
    }
}
