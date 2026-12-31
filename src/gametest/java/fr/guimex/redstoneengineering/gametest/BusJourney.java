package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.builder.BuilderTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import fr.guimex.redstoneengineering.instruments.SignalTrace;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** RTE-03 et BLD-07. Construction par F7, stimulation et lecture sur le serveur de test. */
final class BusJourney {
    private static final String BOTH = "Comparer et tracer les deux bus";
    // Référence indépendante du calcul de routage. Ordre A0, A1, B0, B1.
    private static final int[] ROWS = {-3,-1,3,1};
    private final ClientGameTestContext game;
    private final TestServerContext server;

    private BusJourney(ClientGameTestContext game, TestServerContext server) {
        this.game = game;
        this.server = server;
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError("Bus · " + reason);
    }

    private void click(String label) {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
        for (int page = 0; page < 8; page++) {
            int[] xy = Objects.requireNonNull(game.computeOnClient(c -> {
                if (c.gui.screen() instanceof Panel panel) {
                    for (var entry : panel.children()) {
                        if (entry instanceof Button b && b.active && panel.reachable(b)
                                && b.getMessage().getString().contains(label))
                            return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                    }
                }
                return new int[0];
            }));
            if (xy.length == 2) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(5);
                return;
            }
            game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
            game.waitTicks(4);
        }
        throw new AssertionError("Bus · commande inaccessible " + label);
    }

    private void open() {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
    }

    private void close() {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        game.waitFor(c -> c.gui.screen() == null,50);
        game.waitTicks(3);
    }

    private void rights(boolean enabled) {
        if (Permissions.allowed(Right.BULK) == enabled) return;
        open();
        click("Accès");
        click("Réglages");
        click("Droits");
        click("Édition de zone");
        game.waitFor(_ -> Permissions.allowed(Right.BULK) == enabled,40);
        close();
    }

    private void routes() {
        open();
        click("Bâtir");
        click("Routage et bus");
        click("Zone");
    }

    private void mark(int x, int z, boolean first) {
        server.runCommand("tp @a " + (x+.5) + " 91 " + (z+.5) + " 0 90");
        var floor = new BlockPos(x,90,z);
        game.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && hit.getBlockPos().equals(floor),60);
        routes();
        click(first ? "Fixer A" : "Fixer B");
        game.waitFor(_ -> first ? BuilderTools.status().startsWith("A") && !BuilderTools.status().startsWith("A → B")
                : BuilderTools.status().startsWith("A → B"),40);
    }

    private void width(int desired) {
        for (int i = 0; i < 8; i++) {
            String label = game.computeOnClient(c -> {
                if (c.gui.screen() instanceof Panel p) {
                    for (var entry : p.children()) {
                        if (entry instanceof Button b && b.getMessage().getString().matches("[1-8] bits"))
                            return b.getMessage().getString();
                    }
                }
                return "";
            });
            require(!label.isEmpty(),"largeur absente");
            if (label.equals(desired + " bits")) return;
            click(label);
        }
        throw new AssertionError("Largeur du bus");
    }

    private void noWires() {
        server.runOnServer(s -> {
            for (int z = -4; z <= 4; z++) for (int x = 0; x <= 3; x++)
                require(s.overworld().getBlockState(new BlockPos(x,91,z)).isAir(),"écriture anticipée");
        });
    }

    private void build() {
        mark(0,-3,true);
        close();
        mark(3,-3,false);
        click("Garder cette vue");
        click("Bus");
        click("Paramètres avancés");
        width(2);
        // Les deux paires sont encore identiques, donc superposées.
        click(BOTH);
        game.takeScreenshot("bus-conflit-superposition");
        click("Zone");
        game.runOnClient(c -> require(c.gui.screen() instanceof Panel p && p.children().stream()
                .noneMatch(e -> e instanceof Button b && b.getMessage().getString().equals("Confirmer")),
                "conflit confirmable"));
        noWires();
        close();
        mark(3,3,true);
        close();
        mark(0,3,false);
        close();
        // La position médiane rend les seize cases et leurs supports accessibles ensemble.
        server.runCommand("tp @a 2 91 0.5 0 55");
        game.waitTicks(6);
        routes();
        click("Bus");
        width(2);
        click(BOTH);
        game.waitFor(c -> c.gui.screen() instanceof Panel p && p.children().stream()
                .anyMatch(e -> e instanceof Button b && b.active && b.getMessage().getString().equals("Confirmer")),50);
        noWires();
        game.takeScreenshot("bus-apercu-deux-sens");
        click("Confirmer");
        server.waitFor(s -> s.overworld().getBlockState(new BlockPos(3,91,-3)).is(Blocks.REDSTONE_WIRE),40);
        close();
        server.runOnServer(s -> read(s.overworld(),0));
    }

    /** Le circuit testé est déjà posé. Les répéteurs pilotes sont du matériel de mesure. */
    private void drivers(int secondDelay) {
        server.runOnServer(s -> {
            for (int lane = 0; lane < ROWS.length; lane++) {
                boolean east = lane < 2;
                var state = Blocks.REPEATER.defaultBlockState()
                        .setValue(RepeaterBlock.FACING,east ? Direction.WEST : Direction.EAST)
                        .setValue(RepeaterBlock.DELAY,east ? 2 : secondDelay);
                s.overworld().setBlockAndUpdate(new BlockPos(east ? -1 : 4,91,ROWS[lane]),Objects.requireNonNull(state));
            }
        });
        game.waitTicks(8);
    }

    private static int[] read(ServerLevel level, int mask) {
        int[] outputs = new int[ROWS.length];
        for (int lane = 0; lane < ROWS.length; lane++) {
            for (int d = 0; d < 4; d++) {
                int x = lane < 2 ? d : 3-d;
                var pos = new BlockPos(x,91,ROWS[lane]);
                var state = level.getBlockState(pos);
                require(state.is(Blocks.REDSTONE_WIRE),"fil manquant " + pos);
                int power = state.getValue(RedstoneWireBlock.POWER);
                int expected = (mask & 1 << lane) == 0 ? 0 : 15-d;
                require(power == expected,"GT " + level.getGameTime() + " " + pos + " attendu " + expected + " lu " + power);
                if (d == 3) outputs[lane] = power;
            }
        }
        for (int z = -4; z <= 4; z += 2) for (int x = 0; x <= 3; x++) {
            var gap = new BlockPos(x,91,z);
            require(level.getBlockState(gap).isAir(),"pont " + gap);
            require(level.getBlockState(gap.below()).is(Blocks.SMOOTH_STONE),"support " + gap);
        }
        return outputs;
    }

    private void pulse(int mask, int secondDelay) {
        List<SignalTrace.Frame> trace = new ArrayList<>();
        for (boolean on : List.of(true,false)) {
            long start = Objects.requireNonNull(server.computeOnServer(s -> {
                var level = s.overworld();
                for (int i = 0; i < ROWS.length; i++) {
                    if ((mask & 1 << i) != 0) level.setBlockAndUpdate(new BlockPos(i < 2 ? -2 : 5,91,ROWS[i]),
                            (on ? Blocks.REDSTONE_BLOCK : Blocks.AIR).defaultBlockState());
                }
                return level.getGameTime();
            }));
            server.waitFor(s -> {
                var level = s.overworld();
                long tick = level.getGameTime();
                long elapsed = tick - start;
                int active = (elapsed >= 4 ? 3 : 0) | (elapsed >= secondDelay * 2 ? 12 : 0);
                var outputs = read(level,mask & (on ? active : ~active));
                if (on && (trace.isEmpty() || trace.getLast().tick != tick))
                    trace.add(new SignalTrace.Frame(tick,System.nanoTime(),false,outputs));
                return elapsed >= 8;
            },20);
            if (on && mask == 15) {
                game.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
                game.takeScreenshot("bus-alimentes-" + secondDelay + "rt");
            }
        }
        if (mask == 15) {
            for (int a = 0; a < 2; a++) {
                long difference = SignalTrace.offset(trace,a,a+2).orElseThrow();
                require(difference == (secondDelay-2)*2,"écart d’arrivée " + difference);
            }
            LogUtils.getLogger().info("Deux bus · fronts A et B sur les deux bits, écart mesuré {} GT",
                    SignalTrace.offset(trace,0,2).orElseThrow());
        }
    }

    static void play(ClientGameTestContext game, TestServerContext server) {
        var test = new BusJourney(game,server);
        boolean bulk = Permissions.allowed(Right.BULK);
        server.runCommand("fill -4 90 -5 7 90 5 minecraft:smooth_stone");
        server.runCommand("fill -4 91 -5 7 96 5 minecraft:air");
        server.runCommand("tp @a 2 91 0.5 0 65");
        game.waitTicks(10);
        test.rights(true);
        test.build();
        server.runCommand("fill 1 95 6 2 95 6 minecraft:smooth_stone");
        server.runCommand("tp @a 2 96 6.5 180 45");
        test.drivers(2);
        for (int i = 0; i < 4; i++) test.pulse(1 << i,2);
        test.pulse(15,2);
        test.drivers(3);
        test.pulse(15,3);
        test.rights(bulk);
    }
}
