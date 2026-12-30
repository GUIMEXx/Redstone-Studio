package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.overlay.Overlay;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.NonNull;

/** INS-01 à 05. La caméra et les stimuli sont préparés sur le serveur. Le joueur agit par F7. */
public final class InspectorJourney {
    private static final @NonNull BlockPos TARGET=new BlockPos(0,91,0);
    private final ClientGameTestContext game;
    private final TestServerContext server;
    private final Map<BlockPos,BlockState> reference=new HashMap<>();

    private InspectorJourney(ClientGameTestContext game,TestServerContext server) {
        this.game=game;
        this.server=server;
    }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var player=new InspectorJourney(game,server);
        player.prepare();
        player.lock();
        player.layers();
        player.quasi();
        LogUtils.getLogger().info("Inspecteur F7 · verrou 3 RT, 15 → 15 puis 0 → 15 puis 0 → 0, historique, quatre calques et quasi-connectivité");
    }

    private void prepare() {
        server.runCommand("tp @a 0.5 94 3.5 180 28");
        game.waitFor(c -> c.level!=null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
        server.runCommand("fill -4 90 -4 8 90 6 minecraft:smooth_stone");
        server.runCommand("fill -4 91 -4 8 95 6 minecraft:air");
        server.runCommand("setblock 0 91 0 minecraft:repeater[facing=west,delay=3]");
        server.runCommand("setblock -1 91 0 minecraft:redstone_block");
        server.runCommand("setblock 4 91 0 minecraft:dispenser[facing=north]");
        server.runCommand("setblock 5 92 0 minecraft:redstone_block");
        game.waitTicks(16);
        diode(true,false);
        server.runCommand("setblock 0 91 -1 minecraft:repeater[facing=north]");
        server.runCommand("setblock 0 91 -2 minecraft:redstone_block");
        game.waitTicks(12);
        diode(true,true);
        snapshot();
    }

    private void diode(boolean powered,boolean locked) {
        server.runOnServer(s -> {
            var expected=Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING,Direction.WEST)
                    .setValue(RepeaterBlock.DELAY,3).setValue(RepeaterBlock.LOCKED,locked)
                    .setValue(RepeaterBlock.POWERED,powered);
            var actual=s.overworld().getBlockState(TARGET);
            if (actual!=expected) throw new AssertionError("Montage témoin "+actual+" au lieu de "+expected);
        });
    }

    private void snapshot() {
        server.runOnServer(s -> {
            for(int x=-2;x<=6;x++) for(int y=90;y<=93;y++) for(int z=-3;z<=2;z++) {
                var p=new BlockPos(x,y,z);
                reference.put(p,s.overworld().getBlockState(p));
            }
        });
    }

    private void unchanged() {
        server.runOnServer(s -> reference.forEach((p,state) -> {
            if (s.overworld().getBlockState(Objects.requireNonNull(p))!=state) throw new AssertionError("Modification par l’inspecteur "+p);
        }));
    }

    private void close() {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        game.waitTicks(4);
    }

    private void click(String label) {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
        for(int i=0;i<5;i++) {
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                return p.children().stream().filter(w -> w instanceof Button b && b.active && p.reachable(b)
                                && b.getMessage().getString().contains(label))
                        .map(w -> (Button)w).map(b -> new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2})
                        .findFirst().orElse(new int[0]);
            });
            if (Objects.requireNonNull(xy).length!=0) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(6);
                return;
            }
            game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
            game.waitTicks(5);
        }
        throw new AssertionError("Commande inaccessible "+label);
    }

    private void inspector(int x,int pitch) {
        server.runCommand("tp @a "+(x+.5)+" 91 3.5 180 "+pitch);
        game.waitFor(c -> {
            var player=c.player;
            return player!=null && player.onGround() && Math.abs(player.getX()-x-.5)<.01;
        },50);
        game.getInput().lookAt(180,pitch);
        game.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                && hit.getBlockPos().equals(new BlockPos(x,91,0)),50);
        game.waitTicks(4);
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Analyse");
        click("Inspecteur");
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
        game.waitTicks(5);
    }

    private void measure(int in,int out) {
        game.waitFor(_ -> Arrays.equals(InstrumentTools.measurement(),new int[]{in,out,3}),50);
        game.waitTicks(5);
    }

    /** Lecture des lignes calculées par le panneau. Aucun clic, défilement ni appel au modèle ici. */
    private void labels(String... required) { checkLabels(game,required); }

    public static void checkLabels(ClientGameTestContext game,String... required) {
        String content=displayed(game);
        for(String label:required) if (!content.contains(label))
            throw new AssertionError("Texte absent "+label+" dans "+content);
    }

    static String displayed(ClientGameTestContext game) {
        return game.computeOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("Inspecteur absent");
            try {
                var field=Panel.class.getDeclaredField("rows");
                field.setAccessible(true);
                var content=new StringBuilder();
                for(var row:(java.util.List<?>)field.get(p)) {
                    var previous=Objects.requireNonNull(row).getClass().getDeclaredField("previous");
                    previous.setAccessible(true);
                    if (previous.get(row) instanceof String line) content.append(line).append('\n');
                }
                return content.toString();
            } catch (ReflectiveOperationException ex) { throw new AssertionError("Lignes non consultables",ex); }
        });
    }

    private long observedAt;
    private long startAt(int x) {
        var match=java.util.regex.Pattern.compile(x+", 91, 0 · GT ([0-9]+)\n([0-9-]+ [0-9:]+)").matcher(displayed(game));
        if (!match.find()) throw new AssertionError("Date de suivi absente · "+displayed(game));
        java.time.LocalDateTime.parse(match.group(2),java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        return Long.parseLong(match.group(1));
    }

    private void lock() {
        inspector(0,28);
        measure(15,15);
        labels("verrouillé","3 RT","ouest","est");
        click("+ Sonde ici");
        game.waitFor(_ -> InstrumentTools.info("diag").contains("Verrouillé"),50);
        game.takeScreenshot("inspecteur-verrouille");
        unchanged();
        server.runCommand("setblock -1 91 0 minecraft:air");
        game.waitTicks(16);
        diode(true,true);
        measure(0,15);
        labels("verrouillé","Entrée 0","Sortie max 15");
        snapshot();
        game.takeScreenshot("inspecteur-verrou-maintenu");
        unchanged();
        server.runCommand("setblock 0 91 -2 minecraft:air");
        game.waitTicks(16);
        diode(false,false);
        measure(0,0);
        labels("libre","Entrée 0","Sortie max 0");
        snapshot();
        click("Suivi");
        labels("15 → 15","0 → 15","0 → 0","GT");
        observedAt=startAt(0);
        game.waitTicks(4);
        if (startAt(0)!=observedAt) throw new AssertionError("Début de suivi instable");
        game.takeScreenshot("inspecteur-historique-verrou");
        unchanged();
    }

    private void layers() {
        click("Calques");
        click("· Valeur");
        game.waitFor(_ -> Overlay.active("inspect") && InstrumentTools.info("inspect").contains("0/15")
                && !InstrumentTools.info("inspect").contains("RT"),50);
        click("· Direction");
        game.waitFor(_ -> InstrumentTools.info("inspect").contains("O→E"),50);
        click("· Délai");
        game.waitFor(_ -> InstrumentTools.info("inspect").contains("3 RT"),50);
        click("· Liaisons");
        click("Étiquettes des sondes");
        click("Étiquettes des sondes");
        game.takeScreenshot("inspecteur-calques-actifs");
        close();
        game.waitFor(_ -> Overlay.active("inspect") && Overlay.drawnCount()>0 && !InstrumentTools.trace().isEmpty(),50);
        game.waitTicks(10);
        game.takeScreenshot("inspecteur-etiquette");
        unchanged();
        inspector(0,28);
        click("Calques");
        click("Masquer les calques");
        game.waitFor(_ -> !Overlay.active("inspect"),50);
        close();
        game.takeScreenshot("inspecteur-calques-masques");
        unchanged();
    }

    private void quasi() {
        inspector(4,22);
        server.runOnServer(s -> {
            var dispenser=new BlockPos(4,91,0);
            if (s.overworld().hasNeighborSignal(dispenser) || !s.overworld().hasNeighborSignal(dispenser.above()))
                throw new AssertionError("Le témoin doit être alimenté uniquement au-dessus");
        });
        labels("quasi-connectivité","Vérifie son alimentation");
        game.takeScreenshot("inspecteur-quasi-connectivite");
        click("Suivi");
        if (startAt(4)<=observedAt) throw new AssertionError("Ancien historique de sonde réutilisé");
        game.takeScreenshot("inspecteur-nouveau-suivi");
        unchanged();
        close();
    }
}
