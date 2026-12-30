package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** SIM-02/03. Les gestes passent par F7. Le témoin lit uniquement les lignes produites par le panneau. */
final class SimulationJourney {
    private static final String INPUTS="01 11 00 10";
    private static final String OUTPUTS="10 01 00 10";
    private static final String BREAK="Ⅱ 7/40 t3  AB 01  2←1  SC ?0";
    private static final String INTERNAL="Couple 1 · 2/3 10 · 4/5 ?0 · 6/7 ?0";
    private static Monitor active;
    private final ClientGameTestContext game;

    static {
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            if (active!=null && c.gui.screen() instanceof Panel p) active.observe(p);
        });
    }

    private SimulationJourney(ClientGameTestContext game) { this.game=game; }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var player=new SimulationJourney(game);
        server.runCommand("tp @a 0.5 94 3.5 180 28");
        game.waitFor(c -> c.level!=null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
        server.runCommand("fill -2 90 -2 3 90 5 minecraft:smooth_stone");
        server.runCommand("fill -2 91 -2 3 95 5 minecraft:air");
        server.runCommand("setblock 0 91 0 minecraft:repeater[facing=west,delay=3]");
        server.runCommand("setblock -1 91 0 minecraft:redstone_block");
        game.waitTicks(16);
        Map<BlockPos,BlockState> witness=new HashMap<>();
        server.runOnServer(s -> {
            for (int x=-2;x<=3;x++) for (int z=-2;z<=5;z++) for (int y=90;y<=93;y++) {
                var pos=new BlockPos(x,y,z);
                witness.put(pos,s.overworld().getBlockState(pos));
            }
        });
        player.setup();
        var slow=player.playback(4);
        player.click("4 év./s");
        var fast=player.playback(8);
        require(slow.frames.equals(fast.frames),"Séquences différentes à 4 et 8 événements par seconde");
        require(fast.duration()<slow.duration(),"La lecture à 8 év./s ne gagne pas de temps");
        player.fault();
        player.restore();
        server.runOnServer(s -> witness.forEach((pos,state) ->
                require(s.overworld().getBlockState(Objects.requireNonNull(pos))==state,"Bloc réel modifié en "+pos)));
        LogUtils.getLogger().info("SIM · 40 événements et états identiques, 4 év./s {} ms, 8 év./s {} ms. XOR 7/40 t3, pas, retour, défaut, réparation. {} blocs témoins.",
                slow.duration()/1_000_000,fast.duration()/1_000_000,witness.size());
    }

    private static void require(boolean valid,String message) {
        if (!valid) throw new AssertionError("SIM · "+message);
    }

    private void setup() {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Étude");
        click("Circuit");
        click("Grille");
        click("Éditer");
        click("Démo S/C");
        // Sélectionner la cellule XOR de la première colonne, indépendamment de la sélection précédente.
        int[] xy=game.computeOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("Éditeur absent");
            for (var widget:p.children()) {
                if (widget instanceof AbstractWidget b && p.reachable(b)
                        && b.getMessage().getString().equals("Circuit virtuel"))
                    return new int[]{b.getX()+b.getWidth()/5+12,b.getY()+14};
            }
            throw new AssertionError("Grille invisible");
        });
        press(xy);
        if (has("Retirer arrêt")) click("Retirer arrêt");
        if (has("Instantané")) click("Instantané");
        click("Délai 2 RT");
        require(has("Délai 3 RT"),"Réglage XOR à 3 RT");
        click("Essais");
        enter(INPUTS);
        click("Recalculer la séquence");
        enter("01 20");
        click("Recalculer la séquence");
        InspectorJourney.checkLabels(game,"AB  "+INPUTS,"SC  "+OUTPUTS);
        enter(INPUTS);
        click("Recalculer la séquence");
        InspectorJourney.checkLabels(game,"AB  "+INPUTS,"SC  "+OUTPUTS);
        click("Éditer");
        click("Avec délais");
        click("Essais");
        InspectorJourney.checkLabels(game,"SC  "+OUTPUTS);
        click("Voir la dernière sortie");
        InspectorJourney.checkLabels(game,"Ⅱ 40/40 t3  AB 10  C←0  SC 10");
        click("Éditer");
        click("Instantané");
        click("Vue");
        for (int i=0;i<5 && !has("4 év./s");i++) click(" év./s");
    }

    private static final class Monitor {
        private final List<String> frames=new ArrayList<>();
        private long second, last;

        /** La lecture est cadencée par l'interface, pas par le nombre d'images affichées. */
        void observe(Panel panel) {
            String status="",internal="";
            try {
                var field=Panel.class.getDeclaredField("rows");
                field.setAccessible(true);
                for (Object row:(List<?>)field.get(panel)) {
                    var previous=Objects.requireNonNull(row).getClass().getDeclaredField("previous");
                    previous.setAccessible(true);
                    if (previous.get(row) instanceof String line) {
                        if (line.contains("/40 t") && line.contains("  AB ")) status=line;
                        if (line.startsWith("Couple ")) internal=line;
                    }
                }
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            if (status.isEmpty()) return;
            String value=status.substring(2)+"\n"+internal;
            if (!frames.isEmpty() && frames.getLast().equals(value)) return;
            frames.add(value);
            if (frames.size()==2) second=System.nanoTime();
            last=System.nanoTime();
        }

        long duration() { return last-second; }

        void verify(int speed) {
            require(frames.size()==40,"Nombre d’événements à "+speed+" év./s · "+frames);
            String[] inputs=INPUTS.split(" "),outputs=OUTPUTS.split(" ");
            String[] nodes={"A","B","3","5","7","C","2","4","6","S"};
            for (int i=0;i<40;i++) {
                String actual=frames.get(i);
                int pair=i/10, step=i%10;
                int tick=pair*4+(step<2 ? 0 : step<6 ? 1 : 3);
                require(actual.startsWith((i+1)+"/40 t"+tick+"  AB ") && actual.contains("  "+nodes[step]+"←")
                        && actual.contains("\nCouple "+(pair+1)+" · 2/3 "),"Événement "+(i+1)+" · "+actual);
                if (step==9) {
                    String sc=outputs[pair];
                    require(actual.contains(" AB "+inputs[pair]+"  S←"+sc.charAt(0)+"  SC "+sc)
                            && actual.endsWith("2/3 "+sc+" · 4/5 "+sc+" · 6/7 "+sc),"Sortie instable "+actual);
                }
            }
        }
    }

    private Monitor playback(int speed) {
        require(has(speed+" év./s"),"Vitesse "+speed+" absente");
        click("Essais");
        click("Recalculer la séquence");
        click("Vue");
        InspectorJourney.checkLabels(game,"Ⅱ 1/40 t0  AB 0?");
        var monitor=new Monitor();
        try {
            game.runOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("Vue absente");
                monitor.observe(p);
                active=monitor;
            });
            click("Lecture / pause");
            game.waitFor(_ -> monitor.frames.size()>=40,3000);
        } finally {
            game.runOnClient(_ -> active=null);
        }
        monitor.verify(speed);
        InspectorJourney.checkLabels(game,"Ⅱ 40/40 t15  AB 10  S←1  SC 10");
        game.takeScreenshot("simulation-"+speed+"-evenements");
        return monitor;
    }

    private void fault() {
        click("Éditer");
        click("Arrêt ici");
        click("Vue");
        click("Lecture / pause");
        game.waitFor(c -> {
            if (!(c.gui.screen() instanceof Panel p)) return false;
            var view=new Monitor();
            view.observe(p);
            return !view.frames.isEmpty() && view.frames.getLast().startsWith("7/40 t3");
        },500);
        InspectorJourney.checkLabels(game,BREAK,INTERNAL,"2 ← XOR(A, B) · 3 RT");
        game.waitTicks(10);
        InspectorJourney.checkLabels(game,BREAK);
        game.takeScreenshot("simulation-arret-xor");
        click("Pas  ▶");
        InspectorJourney.checkLabels(game,"Ⅱ 8/40 t3  AB 01  4←1  SC ?0","4/5 10");
        click("◀ Retour");
        InspectorJourney.checkLabels(game,BREAK,INTERNAL);
        click("Éditer");
        click("Forcer à 0");
        InspectorJourney.checkLabels(game,"Premier effet · ligne 1 · 10 → 00");
        click("Essais");
        InspectorJourney.checkLabels(game,"SC  00 01 00 00");
        click("Vue");
        InspectorJourney.checkLabels(game,"Ⅱ 7/40 t3  AB 01  2←0","Défaut 2");
        click("Fin de séquence");
        InspectorJourney.checkLabels(game,"Ⅱ 40/40 t15  AB 10  S←0  SC 00");
        game.takeScreenshot("simulation-xor-en-panne");
        click("Éditer");
        click("Sans panne");
        click("Vue");
        InspectorJourney.checkLabels(game,BREAK,INTERNAL);
        game.takeScreenshot("simulation-retour-sain");
        click("Essais");
        InspectorJourney.checkLabels(game,"SC  "+OUTPUTS);
    }

    private void restore() {
        click("Éditer");
        click("Retirer arrêt 2");
        click("Démo S/C");
        click("Essais");
        enter("00 01 10 11");
        click("Recalculer la séquence");
        InspectorJourney.checkLabels(game,"SC  00 10 10 01");
        click("Vue");
        for (int i=0;i<5 && !has("4 év./s");i++) click(" év./s");
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
    }

    private boolean has(String text) {
        return Boolean.TRUE.equals(game.computeOnClient(c -> c.gui.screen() instanceof Panel panel
                && panel.children().stream().anyMatch(w -> w instanceof Button b && b.getMessage().getString().contains(text))));
    }

    private void enter(String text) {
        click("Entrées A et B");
        int length=Objects.requireNonNull(game.computeOnClient(c -> c.gui.screen() instanceof Panel p ? p.children().stream()
                .filter(w -> w instanceof EditBox e && e.isFocused())
                .mapToInt(w -> Objects.requireNonNull((EditBox)w).getValue().length()).findFirst().orElseThrow() : -1));
        var input=game.getInput();
        input.pressKey(InputConstants.KEY_END);
        for (int i=0;i<length;i++) input.pressKey(InputConstants.KEY_BACKSPACE);
        input.typeChars(Objects.requireNonNull(text));
        game.waitFor(c -> c.gui.screen() instanceof Panel p && p.children().stream().anyMatch(w ->
                w instanceof EditBox e && e.getValue().equals(text)),30);
    }

    private void press(int[] xy) {
        AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        game.waitTicks(5);
    }

    private void click(String label) {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
        for (int page=0;page<6;page++) {
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var child:p.children()) {
                    if (child instanceof AbstractWidget w && (w instanceof Button || w instanceof EditBox)
                            && w.active && p.reachable(w) && w.getMessage().getString().contains(label))
                        return new int[]{w.getX()+w.getWidth()/2,w.getY()+w.getHeight()/2};
                }
                return new int[0];
            });
            if (xy!=null && xy.length>0) { press(xy); return; }
            game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
            game.waitTicks(5);
        }
        game.takeScreenshot("simulation-commande-absente");
        throw new AssertionError("Commande inaccessible "+label);
    }
}
