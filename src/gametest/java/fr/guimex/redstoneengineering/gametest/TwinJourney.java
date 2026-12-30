package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

/** SIM-04. Sondes et comparaison par F7. Seuls le montage témoin, la position et les stimuli passent par commandes. */
final class TwinJourney {
    private static final @NonNull BlockPos A = new BlockPos(0,91,-1);
    private static final @NonNull BlockPos B = new BlockPos(1,91,2);
    private static final @NonNull BlockPos SUM = new BlockPos(0,91,6);
    private static final @NonNull BlockPos CARRY = new BlockPos(2,95,0);
    private static final int STRIDE = 48;
    private static final String READ = "Lire quatre sondes ABSC";
    private final ClientGameTestContext game;
    private final TestServerContext server;

    private TwinJourney(ClientGameTestContext game,TestServerContext server) {
        this.game = game;
        this.server = server;
    }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var player = new TwinJourney(game,server);
        player.build();
        player.probe(A,"-2.5 91 -0.5",-90,26,1);
        player.probe(B,"4.5 91 2.5",90,26,2);
        player.probe(SUM,"0.5 91 9.5",180,28,3);
        player.probe(CARRY,"5.5 91 0.5",90,-45,4);
        player.prepare();
        player.misalignment();
        player.compare(true);
        player.compare(false);
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
    }

    /** Même demi-additionneur que LabClientGameTest, avec un dégagement latéral pour les quatre sondes. */
    private void build() {
        server.runCommand("tp @a 0.5 91 8.5 180 5");
        game.waitFor(c -> c.level != null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
        server.runCommand("fill -5 90 -4 8 90 10 minecraft:smooth_stone");
        server.runCommand("fill -5 91 -4 8 97 10 minecraft:air");
        // Sorties des deux comparateurs soustracteurs, isolées par les répéteurs.
        server.runCommand("setblock 1 91 0 minecraft:comparator[facing=west,mode=subtract]");
        server.runCommand("setblock 0 91 1 minecraft:comparator[facing=east,mode=subtract]");
        server.runCommand("setblock 2 91 0 minecraft:repeater[facing=west]");
        server.runCommand("setblock -1 91 1 minecraft:repeater[facing=east]");
        server.runCommand("fill 3 91 0 3 91 6 minecraft:redstone_wire");
        server.runCommand("fill -2 91 1 -2 91 6 minecraft:redstone_wire");
        server.runCommand("fill -1 91 6 2 91 6 minecraft:redstone_wire");
        // Deux inverseurs à la base, puis une porte NOR sur la couche supérieure.
        server.runCommand("setblock 0 91 -1 minecraft:repeater[facing=south]");
        server.runCommand("setblock 1 91 2 minecraft:repeater[facing=north]");
        server.runCommand("setblock 0 91 -2 minecraft:stone");
        server.runCommand("setblock 1 91 3 minecraft:stone");
        server.runCommand("setblock 0 92 -2 minecraft:redstone_torch");
        server.runCommand("setblock 1 92 3 minecraft:redstone_torch");
        server.runCommand("fill 0 93 -2 0 93 3 minecraft:stone");
        server.runCommand("setblock 1 93 3 minecraft:stone");
        server.runCommand("fill 0 94 -2 0 94 3 minecraft:redstone_wire");
        server.runCommand("setblock 1 94 3 minecraft:redstone_wire");
        server.runCommand("setblock 1 93 0 minecraft:stone");
        server.runCommand("setblock 1 94 0 minecraft:repeater[facing=west]");
        server.runCommand("setblock 2 94 0 minecraft:stone");
        server.runCommand("setblock 2 95 0 minecraft:redstone_torch");
        game.waitTicks(22);
    }

    private void probe(BlockPos target,String position,int yaw,int pitch,int count) {
        server.runCommand("tp @a "+position+" "+yaw+" "+pitch);
        game.waitTicks(8);
        game.getInput().lookAt(yaw,pitch);
        game.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                && target.equals(hit.getBlockPos()),60);
        game.waitTicks(3);
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Analyse");
        click("Instruments");
        click("Sondes");
        click("+ Sonde ici");
        game.waitFor(_ -> {
            var scope = InstrumentTools.scopeView();
            return scope!=null && scope.names().size()==count;
        },50);
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
    }

    private void prepare() {
        server.runCommand("tp @a 6.5 91 0.5 72 -5");
        stimulate(3);
        game.waitTicks(24);
        checkPhysical("1101");
        game.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
        game.takeScreenshot("jumeau-montage");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Étude");
        click("Circuit");
        click("Grille");
        click("Éditer");
        click("Démo S/C");
        if (has("Instantané")) click("Instantané");
        click("Essais");
        type("Entrées A et B","00 01 10 11");
        click("Recalculer la séquence");
        InspectorJourney.checkLabels(game,"SC  00 10 10 01");
        click("Mesure");
        if (!has(READ)) click("Inclure A et B");
        type("Décalage depuis le dernier tick","1");
    }

    private boolean has(String label) {
        return Boolean.TRUE.equals(game.computeOnClient(c -> c.gui.screen() instanceof Panel p && p.children().stream()
                .anyMatch(w -> w instanceof Button b && b.getMessage().getString().contains(label))));
    }

    private void misalignment() {
        // Trois échantillons hors historique, puis quatre lectures du même couple au lieu de la séquence.
        type("Temps entre deux mesures en ticks de jeu (GT)","511");
        read("? ? ? 1101");
        InspectorJourney.checkLabels(game,"Relevé incomplet","Première mesure absente · 1");
        InspectorJourney.checkLabels(game,"Incomplète · vérifie le pas et les sondes");
        game.takeScreenshot("jumeau-lacunes");
        type("Décalage depuis le dernier tick","0");
        type("Temps entre deux mesures en ticks de jeu (GT)","2");
        read("1101 1101 1101 1101");
        InspectorJourney.checkLabels(game,"Ligne 1 · ABSC 0000 / 1101","Entrées différentes");
        game.takeScreenshot("jumeau-mauvais-alignement");
        type("Temps entre deux mesures en ticks de jeu (GT)",Integer.toString(STRIDE));
    }

    private void stimulate(int pair) {
        server.runCommand("setblock 0 91 0 minecraft:"+(pair<2 ? "air" : "redstone_block"));
        server.runCommand("setblock 1 91 1 minecraft:"+(pair%2==0 ? "air" : "redstone_block"));
    }

    private void compare(boolean broken) {
        // Ouverture physique de la branche A − B. Seul le couple 10 perd sa somme.
        server.runCommand("setblock 3 91 3 minecraft:"+(broken ? "air" : "redstone_wire"));
        String[] rows = {"0000","0110",broken ? "1000" : "1010","1101"};
        long[] start = {0};
        server.runOnServer(s -> start[0]=s.overworld().getGameTime());
        for (int row=0; row<rows.length; row++) {
            long change = start[0]+(long)row*STRIDE;
            if (row!=0) server.waitFor(s -> s.overworld().getGameTime()>=change,80);
            stimulate(row);
            server.waitFor(s -> s.overworld().getGameTime()>=change+22,60);
            checkPhysical(rows[row]);
        }
        String measured = String.join(" ",rows);
        read(measured);
        if (broken) {
            InspectorJourney.checkLabels(game,"Ligne 3 · ABSC 1010 / 1000","Dépendances simulées",
                    "S ←","t6 A=1","t6 B=0","t8 2=1","t8 4=1","t8 6=1","t8 S=1");
            game.takeScreenshot("jumeau-sortie-divergente");
        } else {
            InspectorJourney.checkLabels(game,"Toutes les lignes concordent");
            game.takeScreenshot("jumeau-repare");
        }
        LogUtils.getLogger().info("SIM-04 · pas {} GT · ABSC {} · {}",STRIDE,measured,broken ? "écart S ligne 3" : "concordance");
    }

    private void checkPhysical(String expected) {
        server.runOnServer(s -> {
            var level = s.overworld();
            String actual = (level.getBlockState(A).getValue(BlockStateProperties.POWERED) ? "1" : "0")
                    +(level.getBlockState(B).getValue(BlockStateProperties.POWERED) ? "1" : "0")
                    +(level.getBlockState(SUM).getValue(BlockStateProperties.POWER)>0 ? "1" : "0")
                    +(level.getBlockState(CARRY).getValue(BlockStateProperties.LIT) ? "1" : "0");
            if (!actual.equals(expected)) throw new AssertionError("Montage réel "+actual+" au lieu de "+expected);
        });
        var trace = InstrumentTools.trace();
        String observed = trace.isEmpty() ? "∅" : trace.getLast().bus(4,false);
        if (!observed.equals(expected)) throw new AssertionError("Sondes ABSC "+observed+" au lieu de "+expected);
    }

    private void read(String expected) {
        click(READ);
        InspectorJourney.checkLabels(game,"Capture réelle",expected);
        click("Chercher le premier écart");
        game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
        game.waitTicks(6);
    }

    private void type(String label,String value) {
        click(label);
        var input=game.getInput();
        int length=Objects.requireNonNull(game.computeOnClient(c -> {
            if (c.gui.screen() instanceof Panel p) {
                for (var child : p.children()) {
                    if (child instanceof EditBox e && e.isFocused() && e.getMessage().getString().contains(label))
                        return e.getValue().length();
                }
            }
            throw new AssertionError("Champ de mesure inaccessible "+label);
        }));
        input.pressKey(InputConstants.KEY_END);
        for (int i=0;i<length;i++) input.pressKey(InputConstants.KEY_BACKSPACE);
        input.typeChars(Objects.requireNonNull(value));
        game.waitFor(c -> c.gui.screen() instanceof Panel p && p.children().stream().anyMatch(w ->
                w instanceof EditBox e && e.getMessage().getString().contains(label) && e.getValue().equals(value)),30);
    }

    private void click(String label) {
        for (int i=0;i<8;i++) {
            game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var child:p.children()) {
                    if (child instanceof AbstractWidget b && (b instanceof Button || b instanceof EditBox)
                            && b.active && p.reachable(b) && b.getMessage().getString().contains(label))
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
            boolean up=i==0 && Boolean.TRUE.equals(game.computeOnClient(c ->
                    c.gui.screen() instanceof Panel p && p.scrollOffset()>0));
            game.getInput().pressKey(up ? InputConstants.KEY_PAGEUP : InputConstants.KEY_PAGEDOWN);
            game.waitTicks(5);
        }
        game.takeScreenshot("jumeau-commande-absente");
        throw new AssertionError("Commande du simulateur introuvable "+label);
    }
}
