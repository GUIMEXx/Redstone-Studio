package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

/** Utilise les raccourcis et les contrôles du jeu dans un monde isolé. */
public final class WorkbenchGameTest implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext context) {
        try (var world = context.worldBuilder().adjustSettings(
                s -> s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand("fill -2 90 -3 2 90 4 minecraft:stone");
            world.getServer().runCommand("fill -2 91 -3 2 95 4 minecraft:air");
            world.getServer().runCommand("tp @a 0.5 91 3.5 180 32");
            context.waitTicks(7);
            context.getInput().lookAt(180, 32);
            context.waitFor(c -> c.hitResult != null && requireNonNull(c.hitResult).getType() == net.minecraft.world.phys.HitResult.Type.BLOCK);
            context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
            AutoDustScreenGameTest.setDisplay(context, 1920, 1080, 3, "fr_fr");
            new BeginnerJourney(context).play();
            context.getInput().pressKey(InputConstants.KEY_F7);
            context.waitForScreen(Panel.class);
            context.waitTicks(4);
            context.takeScreenshot("atelier-accueil");
            click(context, "−");
            click(context, "+");
            setField(context, "AutoDust");
            click(context, "Rechercher");
            click(context, "Épingler");
            click(context, "Retirer des favoris");
            click(context, "Tout afficher");
            setField(context, "barre rapide");
            click(context, "Rechercher");
            click(context, "Barre rapide");
            context.takeScreenshot("atelier-barre-rapide");
            click(context, "Disposition latérale");
            context.takeScreenshot("atelier-barre-laterale");
            click(context, "Accès · Projets");
            click(context, "<");
            click(context, "Tout afficher");
            setField(context, "barre rapide");
            click(context, "Rechercher");
            click(context, "Disposition latérale");
            click(context, "Barre rapide");
            click(context, "Tout afficher");
            setField(context, "daltonisme");
            click(context, "Rechercher");
            click(context, "Distinguer les états par + et −");
            if (!fr.guimex.redstoneengineering.client.ui.Industrial.symbols) throw new AssertionError("Symboles");
            context.takeScreenshot("atelier-daltonisme");
            click(context, "Rétablir Symboles · non");
            if (fr.guimex.redstoneengineering.client.ui.Industrial.symbols) throw new AssertionError("Valeur par défaut");
            click(context, "Tout afficher");
            click(context, "Construction");
            click(context, "Fixer A");
            click(context, "Diodes");
            click(context, "Délai · 1 RT");
            click(context, "Délai · 2 RT");
            click(context, "Poser des répéteurs");
            context.waitTicks(4);
            context.takeScreenshot("atelier-apercu");
            click(context, "Confirmer");
            var repeater = new net.minecraft.core.BlockPos(0, 91, 0);
            world.getServer().waitFor(s -> s.overworld().getBlockState(repeater)
                    .getOptionalValue(net.minecraft.world.level.block.RepeaterBlock.DELAY).orElse(0) == 3, 40);
            click(context, "Annuler…");
            context.waitTicks(4);
            click(context, "Confirmer");
            world.getServer().waitFor(s -> s.overworld().getBlockState(repeater).isAir(), 40);
            click(context, "<");
            click(context, "Académie");
            click(context, "1 · Le répéteur");
            click(context, "Délai · 1 RT");
            click(context, "Délai · 2 RT");
            context.takeScreenshot("atelier-lecon");
            click(context, "Quiz");
            setField(context, "6");
            click(context, "Vérifier");
            locate(context, "Cours suivant",-1);
            context.takeScreenshot("atelier-cours");
            click(context,"Cours");
            click(context,"Catalogue");
            click(context,"Créer");
            fill(context,"Essai lampe","Allume la lampe","Pose un levier","Compare deux signaux");
            click(context,"Préparer le quiz");
            fill(context,"Quel niveau est éteint ?","Le plus petit nombre","0");
            click(context,"Ajouter au pack personnel");
            click(context,"Packs");
            click(context,"Charger pour copier");
            context.waitFor(c -> Objects.requireNonNull(c.gui.screen()).children().stream()
                    .anyMatch(b -> b instanceof EditBox e && e.getValue().contains("Essai lampe")),20);
            context.takeScreenshot("cours-personnel");
            click(context, "<");
            click(context, "Projets");
            setField(context, "Ordinateur de test");
            click(context, "Créer ou ouvrir");
            setField(context, "ALU huit bits");
            click(context, "Enregistrer");
            click(context, "Relevés");
            click(context, "Relever la cible");
            click(context, "Garder cette version");
            click(context, "Comparer à v1");
            context.takeScreenshot("atelier-projet");
            click(context,"Tâches");
            for (String item : new String[]{"Entrée A","Entrée B"}) {
                setField(context, Objects.requireNonNull(item));
                click(context,"Ajouter");
            }
            click(context,"Prérequis");
            setField(context, "Somme");
            type(context,1,"1,2");
            click(context,"Ajouter");
            click(context,"[ ] 3 · Somme");
            click(context,"[ ] 1 · Entrée A");
            click(context,"[ ] 3 · Somme");
            click(context,"[ ] 2 · Entrée B");
            click(context,"[ ] 3 · Somme");
            context.waitFor(c -> Objects.requireNonNull(c.gui.screen()).children().stream()
                    .anyMatch(b -> b instanceof Button btn && btn.getMessage().getString().startsWith("[x] 3 · Somme")),20);
            context.takeScreenshot("projet-prerequis");
            click(context,"Carnet");
            click(context,"Exporter en Markdown");
            click(context,"Relevés");
            click(context,"1 point");
            click(context,"Retrouver ce bloc");
            context.waitFor(c -> c.gui.screen()==null &&
                    fr.guimex.redstoneengineering.client.overlay.Overlay.active("guide"),30);
            context.waitTicks(6);
            context.takeScreenshot("projet-retour");
            context.getInput().pressKey(InputConstants.KEY_F7);
            context.waitForScreen(Panel.class);
            click(context,"Projets");
            click(context,"Relevés");
            click(context,"Arrêter");
            click(context, "<");
            click(context, "Réglages");
            click(context, "Pose assistée");
            if (Permissions.allowed(Permissions.Right.PLACE)) throw new AssertionError("Droit de pose encore actif");
            click(context, "Rétablir");
            click(context, "Aspect");
            click(context, "Clair");
            click(context, "Taille des explications");
            context.takeScreenshot("atelier-theme");
            click(context, "Par défaut");
            verifyShortcuts(context);
            click(context,"Droits");
            var archive = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("re-notes.json.gz");
            click(context,"Créer une archive du carnet");
            context.waitTicks(125);
            click(context,"Créer une archive du carnet");
            if (java.nio.file.Files.exists(archive)) throw new AssertionError("Confirmation expirée acceptée");
            click(context,"Créer une archive du carnet");
            if (!java.nio.file.Files.isRegularFile(archive)) throw new AssertionError("Archive absente");
            click(context, "Modules");
            click(context, "Activer pour cette partie");
            click(context, "gametest / NAND");
            context.takeScreenshot("atelier-extensions");
            click(context, "Désactiver les outils ajoutés");
            if (!Permissions.allowed(Permissions.Right.PLACE)) throw new AssertionError("Droit non restauré");
            click(context, "<");
            click(context, "AutoDust");
            context.waitForScreen(fr.guimex.redstoneengineering.client.autodust.AutoDustScreen.class);
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitForScreen(Panel.class);
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            AutoDustScreenGameTest.assertClosed(context);
            context.getInput().holdKey(InputConstants.KEY_F7);
            context.waitTicks(10);
            context.getInput().releaseKey(InputConstants.KEY_F7);
            context.takeScreenshot("atelier-radial");
            click(context, "Atelier");
            context.waitForScreen(Panel.class);
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            AutoDustScreenGameTest.assertClosed(context);
            compactWindows(context);
        }
    }

    private static void verifyShortcuts(ClientGameTestContext context) {
        click(context, "Touches");
        click(context, "Profils et échange");
        click(context, "Exporter");
        String bindings = Objects.requireNonNull(context.computeOnClient(c -> Objects.requireNonNull(c.gui.screen()).children()
                .stream().filter(EditBox.class::isInstance).<EditBox>map(EditBox.class::cast).findFirst().orElseThrow().getValue()));
        if (!bindings.startsWith("RE-KEYS-1|") || !bindings.contains("|scope=key.keyboard.j|"))
            throw new AssertionError("Export des raccourcis " + bindings);
        setField(context, Objects.requireNonNull(bindings.replace("scope=key.keyboard.j", "scope=key.keyboard.f7")));
        click(context, "Importer");
        context.takeScreenshot("atelier-conflit");
        click(context, "Proposer");
        locate(context, "Appliquer les touches",-1);
        click(context, "Annuler l’aperçu");
        click(context, "Profils et échange");
        click(context, "Exporter");
        context.runOnClient(c -> {
            String after = Objects.requireNonNull(c.gui.screen()).children().stream().filter(EditBox.class::isInstance)
                    .<EditBox>map(EditBox.class::cast).findFirst().orElseThrow().getValue();
            if (!bindings.equals(after)) throw new AssertionError("Import appliqué sans confirmation");
        });
    }

    private static net.minecraft.client.gui.navigation.@NonNull ScreenRectangle box(ClientGameTestContext context) {
        return Objects.requireNonNull(context.computeOnClient(c -> Objects.requireNonNull(c.gui.screen()).getRectangle()));
    }

    private static void compactWindows(ClientGameTestContext context) {
        AutoDustScreenGameTest.setDisplay(context, 1281, 720, 3, "fr_fr");
        context.getInput().pressKey(InputConstants.KEY_F7);
        context.waitForScreen(Panel.class);
        context.waitTicks(4);
        context.takeScreenshot("compact-accueil");
        var expected = box(context);
        if (expected.left() <= 213 || expected.width() != 202 || expected.height() != 180)
            throw new AssertionError("Viseur ou format compact " + expected);
        var pages = new String[]{"Guide rapide", "Construction", "Routage et bus", "Inspecteur", "Instruments",
                "Diagnostic", "Académie", "Laboratoire", "Circuit", "CPU", "Projets", "Réglages", "Modifier le HUD", "Outil actif"};
        int index = 0;
        for (String page : pages) {
            click(context, page);
            context.waitTicks(3);
            context.runOnClient(c -> {
                boolean lab = page.equals("Laboratoire") || page.equals("Circuit") || page.equals("CPU");
                var bounds = lab ? new net.minecraft.client.gui.navigation.ScreenRectangle(
                        0, 0, c.getWindow().getGuiScaledWidth(), c.getWindow().getGuiScaledHeight()) : expected;
                if (!(c.gui.screen() instanceof Panel p) || p.getTitle().getString().equals("Atelier")
                        || !bounds.equals(p.getRectangle()) || c.isPaused()) throw new AssertionError("Écran " + page);
            });
            context.takeScreenshot("compact-page-" + ++index);
            if (page.equals("CPU")) {
                click(context, "ROM");
                setField(context, "LDI R2 37; AD R2, R");
                click(context, "Compléter");
                context.runOnClient(c -> {
                    String source = Objects.requireNonNull(c.gui.screen()).children().stream()
                            .filter(EditBox.class::isInstance).<EditBox>map(EditBox.class::cast).findFirst().orElseThrow().getValue();
                    if (!"LDI R2 37; ADD R2 R1".equals(source)) throw new AssertionError("Complétion CPU " + source);
                });
                context.takeScreenshot("atelier-cpu-assembleur");
                click(context, "Démo 10 + 5");
                click(context, "Suivi");
            }
            if (page.equals("Guide rapide")) {
                verifyScrolling(context);
                click(context, "Tutoriel");
                click(context, "Passer");
                click(context, "Tutoriel");
                click(context, "Suivant");
                click(context, "Lecture");
                context.waitTicks(10);
                context.takeScreenshot("atelier-tutoriel");
                click(context, "Pause");
                click(context, "Un pas");
                click(context, "Passer");
            }
            click(context, "<");
        }
        click(context, "−");
        if (box(context).height() != 30) throw new AssertionError("Réduction");
        click(context, "+");
        var original=Objects.requireNonNull(context.computeOnClient(c -> Objects.requireNonNull(c.gui.screen()).children()
                .stream().filter(EditBox.class::isInstance).<EditBox>map(EditBox.class::cast).findFirst().orElseThrow()));
        setField(context, "CPU");
        AutoDustScreenGameTest.moveGuiCursor(context, expected.left()+30, expected.top()+13);
        context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        AutoDustScreenGameTest.moveGuiCursor(context, expected.left()-12, expected.top()+19);
        context.waitTicks(2);
        var moved=box(context);
        context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        if(moved.left()>=expected.left() || moved.top()<=expected.top() || moved.width()!=expected.width())
            throw new AssertionError("Déplacement du titre "+moved);
        AutoDustScreenGameTest.moveGuiCursor(context, moved.left() + 4, moved.bottom() - 4);
        context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        AutoDustScreenGameTest.moveGuiCursor(context, moved.left()-6, moved.bottom()+3);
        context.waitTicks(2);
        var intermediate=box(context);
        AutoDustScreenGameTest.moveGuiCursor(context, moved.left()-20, moved.bottom()+8);
        context.waitTicks(3);
        context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        var resized = box(context);
        if (intermediate.width() <= moved.width() || resized.width() <= intermediate.width()
                || resized.right()!=moved.right() || resized.top()!=moved.top())
            throw new AssertionError("Redimensionnement " + resized);
        context.runOnClient(c -> {
            if(!Objects.requireNonNull(c.gui.screen()).children().contains(original) || !"CPU".equals(original.getValue()))
                throw new AssertionError("Champ de recherche reconstruit ou saisie perdue pendant le geste");
        });
        context.takeScreenshot("compact-deplacement-taille");
        click(context, "×");
        AutoDustScreenGameTest.assertClosed(context);
        context.getInput().pressKey(InputConstants.KEY_F7);
        context.waitForScreen(Panel.class);
        if (!resized.equals(box(context))) throw new AssertionError("Taille non conservée");
        click(context, "Analyse");
        if (!expected.equals(box(context))) throw new AssertionError("Position importée depuis un autre espace");
        click(context, "Accès");
        if (!resized.equals(box(context))) throw new AssertionError("Position perdue en changeant d’espace");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(context);
        AutoDustScreenGameTest.setDisplay(context, 1920, 1080, 3, "fr_fr");
    }

    private static void verifyScrolling(ClientGameTestContext context) {
        context.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning());
        context.runOnClient(c -> {
            var p=(Panel) Objects.requireNonNull(c.gui.screen());
            var b=p.getRectangle();
            if (p.mouseScrolled(1,1,0,-1) || p.mouseScrolled(b.left()+10,b.top()+10,0,-1))
                throw new AssertionError("Molette interceptée hors contenu");
            if(!p.mouseScrolled(b.left()+40,b.top()+80,0,-1) || !p.mouseScrolled(b.left()+40,b.top()+80,0,-1))
                throw new AssertionError("Défilement du guide inaccessible");
        });
        context.waitFor(c -> c.gui.screen() instanceof Panel p && p.scrollOffset()>0);
        context.getInput().pressKey(InputConstants.KEY_PAGEUP);
        context.waitFor(c -> c.gui.screen() instanceof Panel p && p.scrollOffset()==0);
    }

    private static void fill(ClientGameTestContext context, String... values) {
        long count=Objects.requireNonNull(context.computeOnClient(c -> Objects.requireNonNull(c.gui.screen()).children().stream()
                .filter(EditBox.class::isInstance).count()));
        if (count!=values.length) throw new AssertionError("Champs du cours incomplets");
        for (int i=0;i<values.length;i++) type(context,i,Objects.requireNonNull(values[i]));
    }

    static void setField(ClientGameTestContext context, @NonNull String input) {
        type(context,0,input);
    }

    private static EditBox field(Screen screen,int index) {
        return screen.children().stream().filter(EditBox.class::isInstance)
                .map(EditBox.class::cast).skip(index).findFirst().orElseThrow();
    }

    static void type(ClientGameTestContext context,int index,@NonNull String text) {
        var input=context.getInput();
        context.waitFor(c -> !(c.gui.screen() instanceof Panel p) || !p.transitioning());
        int[] point=locate(context,"",index);
        AutoDustScreenGameTest.moveGuiCursor(context,point[0],point[1]);
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        int length=Objects.requireNonNull(context.computeOnClient(c -> {
            var edit=field(Objects.requireNonNull(c.gui.screen()),index);
            if (!edit.isFocused()) throw new AssertionError("Champ inaccessible "+index);
            return edit.getValue().length();
        }));
        input.pressKey(InputConstants.KEY_END);
        for (int i=0;i<length;i++) input.pressKey(InputConstants.KEY_BACKSPACE);
        if (!text.isEmpty()) input.typeChars(text);
        context.waitTicks(3);
        context.runOnClient(c -> {
            var edit=field(Objects.requireNonNull(c.gui.screen()),index);
            if (!text.equals(edit.getValue())) throw new AssertionError("Saisie tronquée "+text);
        });
    }

    private static int[] locate(ClientGameTestContext context,String label,int index) {
        return find(context,screen -> {
            if (index>=0) return field(screen,index);
            for (int pass=0;pass<2;pass++) {
                for (var entry:screen.children()) if (entry instanceof Button b) {
                    String name=b.getMessage().getString();
                    if (pass==0 ? name.equals(label) : label.length()>1 && name.contains(label)) return b;
                }
            }
            throw new AssertionError("Contrôle indisponible "+label+" · "+screen.children().stream()
                    .filter(Button.class::isInstance).map(Button.class::cast).map(b -> b.getMessage().getString()).toList());
        },label+" champ "+index);
    }

    static void scrollTo(ClientGameTestContext context,java.util.function.Predicate<AbstractWidget> matches) {
        find(context,screen -> {
            for (var entry:screen.children())
                if (entry instanceof AbstractWidget w && matches.test(w)) return w;
            throw new AssertionError("Widget absent");
        },"widget");
    }

    private static int[] find(ClientGameTestContext context,
                              java.util.function.Function<Screen,AbstractWidget> select,String description) {
        for (int step=0;step<40;step++) {
            int[] point=Objects.requireNonNull(context.computeOnClient(c -> {
                var screen=Objects.requireNonNull(c.gui.screen());
                return position(screen,select.apply(screen));
            }));
            if (point.length==2) return point;
            AutoDustScreenGameTest.moveGuiCursor(context,point[0],point[1]);
            context.getInput().scroll(point[2]);
            context.waitTicks(5);
        }
        throw new AssertionError("Défilement impossible · "+description);
    }

    private static int[] position(Screen screen,
                                  AbstractWidget w) {
        int center=w.getY()+w.getHeight()/2;
        if (screen instanceof Panel p && !p.reachable(w)) {
            var box=p.getRectangle();
            int delta=box.top()+box.height()/2-center;
            int steps=Math.clamp(Math.abs(delta)/24,1,6);
            return new int[]{box.left()+20,box.bottom()-38,delta>0 ? steps : -steps};
        }
        if (!w.visible) throw new AssertionError("Contrôle masqué "+w.getMessage().getString());
        return new int[]{w.getX()+w.getWidth()/2,center};
    }

    /** Sélection du groupe par le même clic qu’en jeu, puis défilement dans la fenêtre réelle. */
    public static void click(ClientGameTestContext context, String label) {
        context.waitTicks(2);
        String group = switch (label) {
            case "Construction", "Routage et bus", "Projets" -> "Bâtir";
            case "Diagnostic", "Instruments", "Inspecteur" -> "Analyse";
            case "Laboratoire", "Circuit", "CPU", "Académie" -> "Étude";
            case "Réglages", "AutoDust", "Modifier le HUD", "Outil actif" -> "Accès";
            default -> "";
        };
        if (!group.isEmpty() && Boolean.TRUE.equals(context.computeOnClient(c ->
                c.gui.screen() instanceof Panel panel && panel.getTitle().getString().equals("Atelier")))) {
            click(context, group);
        }
        context.waitFor(c -> !(c.gui.screen() instanceof Panel p) || !p.transitioning());
        int[] point = locate(context,label,-1);
        AutoDustScreenGameTest.moveGuiCursor(context, point[0], point[1]);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        if (label.equals("×")) AutoDustScreenGameTest.assertClosed(context);
        context.waitTicks(3);
    }
}
