package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

/** TMP-03. Les commandes préparent le banc. Le joueur compare, actionne, relit puis interrompt le signal. */
final class PlaybackJourney {
    private static final @NonNull BlockPos SIGNAL = new BlockPos(0,91,0);
    private static final @NonNull BlockPos CONTROL = new BlockPos(2,91,0);
    private final ClientGameTestContext game;
    private final TestServerContext server;

    private PlaybackJourney(ClientGameTestContext game,TestServerContext server) {
        this.game=game;
        this.server=server;
    }

    /** Témoin physique extérieur au calcul du premier écart de l'oscilloscope. */
    private static volatile MinecraftServer observed;
    private static volatile long rise;
    static {
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (s==observed && rise<0 && s.overworld().getBlockState(SIGNAL).getValue(BlockStateProperties.POWER)>0)
                rise=s.overworld().getGameTime();
        });
    }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var journey=new PlaybackJourney(game,server);
        journey.prepare();
        long first=journey.compare();
        journey.replay(first);
        journey.gap();
    }

    private void prepare() {
        server.runCommand("tp @a 0.5 94 3.5 180 28");
        game.waitFor(c -> c.level!=null && requireNonNull(c.level).getChunkSource().hasChunk(0,0),60);
        server.runCommand("fill -2 90 -3 4 90 5 minecraft:smooth_stone");
        server.runCommand("fill -2 91 -3 4 95 5 minecraft:air");
        server.runCommand("setblock 0 91 -1 minecraft:lever[face=floor,facing=east]");
        server.runCommand("setblock 0 91 0 minecraft:redstone_wire");
        server.runCommand("setblock 2 91 0 minecraft:redstone_wire");
        server.runCommand("item replace entity @a hotbar.0 with minecraft:redstone");
        game.getInput().pressKey(InputConstants.KEY_1);
        game.waitFor(c -> c.player!=null && requireNonNull(c.player).getMainHandItem().is(Items.REDSTONE),50);
        aim(SIGNAL,28);
        game.getInput().pressKey(InputConstants.KEY_J);
        bus("0");
        aim(CONTROL,28);
        game.getInput().pressKey(InputConstants.KEY_J);
        bus("00");
        long start=InstrumentTools.trace().getLast().tick;
        server.waitFor(s -> s.overworld().getGameTime()>=start+80,160);
    }

    private void aim(BlockPos target,int pitch) {
        server.runCommand("tp @a "+(target.getX()+.5)+" 91 "+(target.getZ()+3.5)+" 180 "+pitch);
        game.waitTicks(6);
        game.getInput().lookAt(180,pitch);
        game.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                && hit.getBlockPos().equals(target),60);
        game.waitTicks(3);
        game.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
    }

    private void bus(String bits) {
        game.waitFor(_ -> {
            var data=InstrumentTools.trace();
            return !data.isEmpty() && data.getLast().width()==bits.length()
                    && data.getLast().bus(bits.length(),false).equals(bits);
        },60);
    }

    private long compare() {
        open("Diagnostic","Règles");
        long base=InstrumentTools.trace().stream().filter(f -> f.level(0)==0 && f.level(1)==0)
                .findFirst().orElseThrow().tick;
        click("Garder la courbe et recommencer");
        bus("00");
        labels("Alignement à la première mesure complète.","Même début de courbe");
        long first=InstrumentTools.trace().getFirst().tick;
        if (first<=base) throw new AssertionError("Les deux mesures doivent partir de GT distincts");
        game.takeScreenshot("relecture-alignement");
        close();
        aim(SIGNAL.north(),25);
        rise=-1;
        try {
            server.runOnServer(s -> observed=s);
            game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            bus("10");
            server.waitFor(_ -> rise>first,40);
        } finally {
            observed=null;
        }
        game.waitTicks(12);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        bus("00");
        long difference=rise-first;
        if (difference>=80) throw new AssertionError("Le front dépasse la plage de référence garantie");
        open("Diagnostic","Règles");
        game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
        game.waitTicks(5);
        labels("Premier écart à +"+difference+" GT · "+(base+difference)+" → "+rise+" · 1 GT");
        game.takeScreenshot("relecture-premier-ecart");
        close();
        LogUtils.getLogger().info("TMP-03 · bases {} et {}, premier écart physique au GT {} (+{} GT)",base,first,rise,difference);
        return first;
    }

    private void replay(long first) {
        open("Instruments","Bus");
        click("Revoir la courbe en cours");
        click("Début");
        labels("Relecture · "+first+" GT · MSB","4 mesures par seconde.");
        click("Allumage suivant");
        labels("Relecture · "+rise+" GT · MSB","10  ·  2  ·  0x2");
        click("◀ 1 GT");
        labels("Relecture · "+(rise-1)+" GT · MSB","00  ·  0  ·  0x0");
        click("1 GT ▶");
        labels("Relecture · "+rise+" GT · MSB");
        game.takeScreenshot("relecture-front");
        long started=System.nanoTime();
        click("Lire / pause");
        game.waitFor(c -> c.gui.screen() instanceof Panel p && cursor(p)>=rise+2,200);
        click("Lire / pause");
        long elapsed=System.nanoTime()-started;
        long paused=cursor();
        if (paused<rise+2 || paused-rise>elapsed/250_000_000L)
            throw new AssertionError("Cadence de relecture invalide · "+(paused-rise)+" GT sur "+elapsed+" ns");
        long live=InstrumentTools.trace().getLast().tick;
        long resume=System.nanoTime()+500_000_000L;
        game.waitFor(_ -> System.nanoTime()>=resume && InstrumentTools.trace().getLast().tick>live,200);
        if (cursor()!=paused) throw new AssertionError("Le curseur de relecture avance encore en pause");
        game.takeScreenshot("relecture-pause");
        click("Retour au bus");
        click("Sondes");
        click("Effacer courbes et repères");
        bus("00");
        close();
        LogUtils.getLogger().info("TMP-03 · relecture de {} échantillons en {} ms, pause indépendante du monde",paused-rise,elapsed/1_000_000);
    }

    private void gap() {
        aim(CONTROL,28);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        bus("0?");
        game.waitTicks(8);
        aim(CONTROL.below(),28);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        bus("00");
        open("Diagnostic","Règles");
        game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
        game.waitTicks(5);
        labels("Alignement à la première mesure complète.","? Mesure manquante ou courbe vide");
        var samples=InstrumentTools.trace();
        if (!samples.getFirst().bus(2,false).equals("00") || !samples.getLast().bus(2,false).equals("00")
                || samples.stream().noneMatch(f -> f.level(1)<0))
            throw new AssertionError("Une lacune entre deux mesures complètes était attendue");
        game.takeScreenshot("relecture-lacune");
        close();
    }

    private long cursor() {
        return Objects.requireNonNull(game.computeOnClient(c -> c.gui.screen() instanceof Panel p ? cursor(p) : -1L));
    }

    /** Lecture seule de la ligne affichée. Les déplacements du curseur passent par les boutons. */
    private static long cursor(Panel panel) {
        String prefix="Relecture · ";
        try {
            var rows=Panel.class.getDeclaredField("rows");
            rows.setAccessible(true);
            for (var row:(java.util.List<?>)rows.get(panel)) {
                var field=Objects.requireNonNull(row).getClass().getDeclaredField("previous");
                field.setAccessible(true);
                if (field.get(row) instanceof String line && line.startsWith(prefix))
                    return Long.parseLong(line.substring(prefix.length(),line.indexOf(" GT")));
            }
            return -1;
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private void labels(String... required) { InspectorJourney.checkLabels(game,required); }

    private void open(String tool,String tab) {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Analyse");
        click(tool);
        click(tab);
    }

    private void close() {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        game.waitTicks(4);
    }

    private void click(String label) {
        for (int page=0;page<8;page++) {
            game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
            int[] xy = game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var child : p.children()) {
                    if (child instanceof Button b && b.active && p.reachable(b)
                            && b.getMessage().getString().contains(label))
                        return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                }
                return new int[0];
            });
            if (xy!=null && xy.length!=0) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(5);
                return;
            }
            game.getInput().pressKey(page<3 ? InputConstants.KEY_PAGEUP : InputConstants.KEY_PAGEDOWN);
            game.waitTicks(4);
        }
        throw new AssertionError("Commande inaccessible · "+label);
    }
}
