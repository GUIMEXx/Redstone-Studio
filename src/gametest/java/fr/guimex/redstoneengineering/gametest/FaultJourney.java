package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

import java.util.Objects;


/** Le serveur prépare le banc et positionne le joueur. Les défauts et leur correction passent par la souris. */
final class FaultJourney {
    private static final @NonNull BlockPos WRITE = new BlockPos(1032,91,8);
    private static final @NonNull BlockPos DATA = new BlockPos(1034,91,8);
    private static final @NonNull BlockPos BRIDGE = new BlockPos(1033,91,8);
    private static final @NonNull BlockPos TORCH = new BlockPos(1037,91,8);
    private final ClientGameTestContext game;
    private final TestServerContext server;

    private FaultJourney(ClientGameTestContext game,TestServerContext server) {
        this.game = game;
        this.server = server;
    }

    /** Le témoin lit le fil réel au même instant de la boucle du jeu, indépendamment des sondes. */
    private static final class Pulse {
        final MinecraftServer server;
        long start = -1, end = -1;
        Pulse(MinecraftServer server) { this.server=server; }
    }

    private static volatile Pulse witness;
    static {
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            var pulse = witness;
            if (pulse==null || s!=pulse.server || pulse.end>=0) return;
            var world=s.overworld();
            boolean high=world.getBlockState(DATA).getValue(BlockStateProperties.POWER)>0;
            if (high && pulse.start<0) pulse.start=world.getGameTime();
            if (!high && pulse.start>=0) pulse.end=world.getGameTime();
        });
    }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var player = new FaultJourney(game,server);
        player.prepare();
        player.conflict();
        player.bridge();
        player.redundancy();
        player.unload();
        player.burnout();
    }

    private void prepare() {
        // Banc hors des chunks de départ pour pouvoir observer un vrai déchargement ensuite.
        server.runCommand("tp @a 1032.5 94 11.5 180 28");
        game.waitFor(c -> c.level!=null && requireNonNull(c.level).getChunkSource().hasChunk(64,0),120);
        server.runCommand("fill 1030 90 5 1039 90 13 minecraft:smooth_stone");
        server.runCommand("fill 1030 91 5 1039 96 13 minecraft:air");
        server.runCommand("fill 1032 91 7 1034 91 7 minecraft:lever[face=floor,facing=east]");
        server.runCommand("setblock 1032 91 8 minecraft:redstone_wire");
        server.runCommand("setblock 1034 91 8 minecraft:redstone_wire");
        server.runCommand("setblock 1038 91 8 minecraft:stone");
        server.runCommand("setblock 1037 91 8 minecraft:redstone_wall_torch[facing=west]");
        server.runCommand("setblock 1037 92 8 minecraft:stone");
        server.runCommand("item replace entity @a hotbar.0 with minecraft:redstone");
        game.getInput().pressKey(InputConstants.KEY_1);
        server.waitFor(s -> s.getPlayerList().getPlayers().getFirst().getMainHandItem()
                .is(net.minecraft.world.item.Items.REDSTONE),50);
        pin(WRITE,1);
        pin(DATA,2);
        bus("00");
    }

    private void conflict() {
        open("Diagnostic");
        click("Règles");
        click("P1 et P2 · jamais actifs ensemble");
        click("P1 · écriture (WRITE)   P2 · donnée (DATA)");
        labels("Aucun chevauchement observé","DATA n’a pas changé pendant l’écriture.");
        close();
        aim(WRITE.north(),25);
        right();
        bus("10");
        aim(DATA.north(),25);
        var pulse=Objects.requireNonNull(server.computeOnServer(Pulse::new));
        witness=pulse;
        try {
            right();
            bus("11");
            right();
            bus("10");
            server.waitFor(_ -> pulse.end>pulse.start && pulse.start>=0,40);
        } finally {
            witness=null;
        }
        aim(WRITE.north(),25);
        right();
        bus("00");
        long width=pulse.end-pulse.start;
        open("Diagnostic");
        click("Règles");
        labels("GT "+pulse.start+" · P1 ["+WRITE.toShortString()+"] + P2 ["+DATA.toShortString()+"]",
                "DATA change pendant l’écriture. Garde la valeur stable au tick "+pulse.start);
        pageDown();
        game.takeScreenshot("defaut-premier-conflit");
        click("Signaux");
        type("Impulsions plus courtes",Long.toString(width));
        labels("Une mesure par tick de jeu (GT). Un signal plus court peut passer inaperçu.",
                "P2 · "+DATA.toShortString()+"  1 front montant");
        type("Impulsions plus courtes",Long.toString(width+1));
        labels("P2 · "+DATA.toShortString()+"  Impulsion de "+width+" GT @ "+pulse.start);
        game.takeScreenshot("defaut-seuil-impulsion");
        close();
        LogUtils.getLogger().info("DIA-02 et MES-07 · conflit au GT {} · durée physique {} GT, seuil égal puis +1",pulse.start,width);
    }

    private void bridge() {
        aim(BRIDGE.below(),28);
        right();
        pin(BRIDGE,3);
        bus("000");
        open("Diagnostic");
        click("Schéma");
        click("Indépendants");
        labels("Pont détecté. Vérifie la poudre en "+BRIDGE.toShortString());
        game.takeScreenshot("defaut-pont");
        click("Reliés par fil");
        labels("Liaison horizontale observée par "+BRIDGE.toShortString());
        close();
        aim(BRIDGE,28);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        game.waitTicks(7);
        bus("00?");
        server.runOnServer(s -> {
            if (!s.overworld().getBlockState(BRIDGE).isAir() || !s.overworld().getBlockState(BRIDGE.below()).is(Blocks.SMOOTH_STONE))
                throw new AssertionError("Coupure non limitée à la poudre centrale");
        });
        open("Diagnostic");
        labels("air observé. Vérifie le bloc manquant.");
        click("Schéma");
        click("Reliés par fil");
        labels("Continuité non démontrée","P3 ["+BRIDGE.toShortString()+"] Air");
        game.takeScreenshot("defaut-coupure");
        close();
        aim(BRIDGE.below(),28);
        right();
        bus("000");
    }

    private void redundancy() {
        open("Instruments");
        click("Sondes");
        click("Voie suivante");
        click("Effacer courbes et repères");
        close();
        aim(BRIDGE.north(),25);
        right();
        bus("111");
        right();
        bus("000");
        open("Diagnostic");
        labels("Même signal que P2","Redondance possible. Change une entrée pour comparer.");
        pageDown();
        game.takeScreenshot("defaut-redondance");
        close();
    }

    private void unload() {
        server.runCommand("tp @a 0.5 260 0.5 180 25");
        server.waitFor(s -> s.overworld().getChunkSource().getChunkNow(64,0)==null,440);
        bus("???");
        open("Diagnostic");
        labels("mesure interrompue.");
        click("Schéma");
        click("Reliés par fil");
        labels("Continuité inconnue en "+WRITE.toShortString());
        server.runOnServer(s -> {
            if (s.overworld().getChunkSource().getChunkNow(64,0)!=null)
                throw new AssertionError("Le diagnostic a rechargé le banc");
        });
        game.takeScreenshot("defaut-chunk-absent");
        close();
        aim(BRIDGE,28);
        bus("000");
        open("Diagnostic");
        click("Schéma");
        click("Reliés par fil");
        labels("Liaison horizontale observée par "+BRIDGE.toShortString());
        close();
        LogUtils.getLogger().info("DIA-01 et DIA-03 · pont, air, retour du fil, redondance, chunk déchargé puis revenu");
    }

    private void burnout() {
        // Le bloc au-dessus de la torche alimente la poudre que le joueur ajoute sur son support.
        aim(TORCH,20);
        game.getInput().pressKey(InputConstants.KEY_J);
        bus("0001");
        var feedback=TORCH.east().above();
        aim(TORCH.east(),12);
        right();
        open("Diagnostic");
        game.waitFor(_ -> {
            var trace=InstrumentTools.trace();
            int drops=0;
            for (int i=1;i<trace.size();i++)
                if (trace.get(i-1).level(3)>0 && trace.get(i).level(3)==0) drops++;
            return drops==8;
        },60);
        game.waitTicks(3);
        labels("Extinctions fréquentes.","8 extinctions sur ≤ 60 GT. Indice seul");
        pageDown();
        game.takeScreenshot("defaut-surchauffe");
        long dark=InstrumentTools.trace().getLast().tick;
        server.waitFor(s -> s.overworld().getGameTime()>=dark+65,120);
        game.waitTicks(4);
        labels("0 extinctions sur ≤ 60 GT. Indice seul");
        server.runOnServer(s -> {
            var level=s.overworld();
            var state=level.getBlockState(TORCH);
            if (!state.is(Blocks.REDSTONE_WALL_TORCH) || state.getValue(BlockStateProperties.LIT)
                    || !level.getBlockState(feedback).is(Blocks.REDSTONE_WIRE))
                throw new AssertionError("La torche doit être éteinte, le circuit toujours présent");
        });
        game.takeScreenshot("defaut-surchauffe-historique");
        close();
        LogUtils.getLogger().info("DIA-03 · huit extinctions réelles, couverture bornée à 60 GT, torche intacte");
    }

    private void aim(BlockPos target,int pitch) {
        double x=target.getX()+(target.equals(TORCH) ? .82 : .5);
        server.runCommand("tp @a "+x+" 91 "+(target.getZ()+3.5)+" 180 "+pitch);
        game.waitFor(c -> {
            var local=c.player;
            return local!=null && local.onGround() && Math.abs(local.getX()-x)<.01;
        },120);
        game.getInput().lookAt(180,pitch);
        game.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                && target.equals(hit.getBlockPos()),60);
        game.waitTicks(4);
        game.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
    }

    private void pin(BlockPos target,int count) {
        aim(target,28);
        game.getInput().pressKey(InputConstants.KEY_J);
        game.waitFor(_ -> {
            var trace=InstrumentTools.trace();
            return !trace.isEmpty() && trace.getLast().width()==count;
        },50);
    }

    private void bus(String bits) {
        game.waitFor(_ -> {
            var trace=InstrumentTools.trace();
            return !trace.isEmpty() && trace.getLast().width()==bits.length()
                    && trace.getLast().bus(bits.length(),false).equals(bits);
        },60);
    }

    private void right() {
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        game.waitTicks(7);
    }

    private void open(String tool) {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Analyse");
        click(tool);
    }

    private void close() {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        game.waitTicks(4);
    }

    private void pageDown() {
        game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
        game.waitTicks(5);
    }

    private void labels(String... required) { InspectorJourney.checkLabels(game,required); }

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
        // Le champ reçoit le caractère avant le prochain calcul des lignes de diagnostic.
        game.waitTicks(3);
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
            boolean up=i<3 && Boolean.TRUE.equals(game.computeOnClient(c ->
                    c.gui.screen() instanceof Panel p && p.scrollOffset()>0));
            game.getInput().pressKey(up ? InputConstants.KEY_PAGEUP : InputConstants.KEY_PAGEDOWN);
            game.waitTicks(5);
        }
        game.takeScreenshot("defaut-commande-absente");
        throw new AssertionError("Commande du diagnostic introuvable "+label);
    }
}
