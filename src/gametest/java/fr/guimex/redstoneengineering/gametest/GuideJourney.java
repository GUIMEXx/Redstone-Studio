package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.workbench.Academy;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

/** ACA-05. Seuls le sol, le point de départ et le contenu initial de la barre sont préparés. */
final class GuideJourney {
    private static final @NonNull BlockPos WIRE = new BlockPos(0,91,0);
    private static final @NonNull BlockPos DIODE = new BlockPos(0,91,-1);
    private static final @NonNull BlockPos LAMP = new BlockPos(0,91,-2);
    private static final @NonNull BlockPos SOURCE = new BlockPos(0,91,1);
    private final ClientGameTestContext game;
    private final TestServerContext server;

    private GuideJourney(ClientGameTestContext game,TestServerContext server) {
        this.game = game;
        this.server = server;
    }

    static void play(ClientGameTestContext game,TestServerContext server) {
        server.runCommand("tp @a 2.8 95 2.3 138 29");
        game.waitFor(c -> {
            var level = c.level;
            return level!=null && level.getChunkSource().hasChunk(0,0) && level.getChunkSource().hasChunk(0,-1);
        },80);
        server.runCommand("fill -2 90 -4 5 90 5 minecraft:smooth_stone");
        server.runCommand("fill -2 91 -4 5 95 5 minecraft:air");
        server.runCommand("item replace entity @a hotbar.0 with minecraft:redstone");
        server.runCommand("item replace entity @a hotbar.1 with minecraft:repeater");
        server.runCommand("item replace entity @a hotbar.2 with minecraft:redstone_lamp");
        server.runCommand("item replace entity @a hotbar.3 with minecraft:redstone_block");
        server.runCommand("tp @a 2.8 91 2.3 138 29");
        game.waitFor(c -> {
            var local = c.player;
            return local!=null && local.onGround() && Math.abs(local.getY()-91)<.01;
        },60);
        game.waitTicks(8);
        game.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
        var player = new GuideJourney(game,server);
        player.build();
        player.power();
        player.academy();
        player.click("Arrêter le guide");
        game.waitFor(_ -> Academy.guidance().isEmpty(),30);
        player.click("Catalogue");
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        LogUtils.getLogger().info("ACA-05 · construction à la souris, orientation corrigée, 1 → 2 → 3 RT, lampe éteinte puis allumée et éteinte");
    }

    private void build() {
        hold(InputConstants.KEY_1,Items.REDSTONE);
        // Les deux visées obliques sont de part et d'autre de la limite nord/ouest.
        aim(WIRE.below(),.84,.16,1);
        academy();
        if (has("Catalogue")) click("Catalogue");
        click("1 · Le répéteur");
        click("Guider la construction");
        expect("1/3 · Poudre");
        game.takeScreenshot("guide-poudre");
        aim(WIRE.below(),.84,.16,1);
        use();
        expect("2/3 · Répéteur");
        server.waitFor(s -> s.overworld().getBlockState(WIRE).is(Blocks.REDSTONE_WIRE),40);
        hold(InputConstants.KEY_2,Items.REPEATER);
        aim(DIODE.below(),.16,-.16,1);
        use();
        diode(Direction.EAST,1);
        expect("2/3 · Sortie côté flèche");
        game.takeScreenshot("guide-mauvais-sens");
        server.runCommand("time set midnight");
        game.waitFor(c -> c.level!=null && requireNonNull(c.level).isDarkOutside(),60);
        game.waitTicks(8);
        game.takeScreenshot("guide-nuit");
        server.runCommand("time set noon");
        game.waitFor(c -> c.level!=null && !requireNonNull(c.level).isDarkOutside(),60);
        aim(DIODE,.5,-.5,.125);
        destroy();
        expect("2/3 · Répéteur");
        server.waitFor(s -> s.overworld().getBlockState(DIODE).isAir(),40);
        aim(DIODE.below(),.5,-.5,1);
        use();
        diode(Direction.SOUTH,1);
        expect("2/3 · Règle 3 RT");
        aim(DIODE,.5,-.5,.125);
        use();
        diode(Direction.SOUTH,2);
        expect("2/3 · Règle 3 RT");
        game.takeScreenshot("guide-deux-rt");
        use();
        diode(Direction.SOUTH,3);
        expect("3/3 · Lampe");
        hold(InputConstants.KEY_3,Items.REDSTONE_LAMP);
        aim(LAMP.below(),.5,-1.5,1);
        use();
        expect("Montage conforme");
        lamp(false);
        game.takeScreenshot("guide-conforme");
    }

    private void power() {
        hold(InputConstants.KEY_4,Items.REDSTONE_BLOCK);
        aim(SOURCE.below(),.5,1.5,1);
        use();
        server.waitFor(s -> s.overworld().getBlockState(SOURCE).is(Blocks.REDSTONE_BLOCK),40);
        lamp(true);
        expect("Lampe allumée");
        aim(DIODE,.5,-.5,.125);
        game.takeScreenshot("guide-lampe-allumee");
        aim(SOURCE,.5,1.5,1);
        destroy();
        lamp(false);
        diode(Direction.SOUTH,3);
        server.runOnServer(s -> {
            var level = s.overworld();
            if (!level.getBlockState(SOURCE).isAir() || !level.getBlockState(WIRE).is(Blocks.REDSTONE_WIRE))
                throw new AssertionError("Le montage n’est plus intact");
            for (int z=-2; z<=1; z++)
                if (!level.getBlockState(new BlockPos(0,90,z)).is(Blocks.SMOOTH_STONE))
                    throw new AssertionError("Support modifié en z="+z);
        });
    }

    private void lamp(boolean on) {
        server.waitFor(s -> {
            var state = s.overworld().getBlockState(LAMP);
            return state.is(Blocks.REDSTONE_LAMP) && state.getValue(BlockStateProperties.LIT)==on;
        },60);
        game.waitFor(c -> c.level!=null && requireNonNull(c.level).getBlockState(LAMP).getOptionalValue(BlockStateProperties.LIT)
                .filter(value -> value==on).isPresent(),40);
    }

    private void diode(Direction direction,int delay) {
        server.waitFor(s -> {
            var state = s.overworld().getBlockState(DIODE);
            return state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.FACING)==direction
                    && state.getValue(RepeaterBlock.DELAY)==delay;
        },40);
    }

    private void aim(BlockPos target,double x,double z,double height) {
        double dx=2.8-x, dz=2.3-z;
        float yaw=(float)Math.toDegrees(Math.atan2(dx,-dz));
        float pitch=(float)Math.toDegrees(Math.atan2(92.62-target.getY()-height,Math.hypot(dx,dz)));
        game.getInput().lookAt(yaw,pitch);
        game.waitTicks(4);
        game.waitFor(c -> c.gui.screen()==null && c.hitResult instanceof BlockHitResult hit
                && hit.getType()==HitResult.Type.BLOCK && hit.getDirection()==Direction.UP
                && target.equals(hit.getBlockPos()),40);
    }

    private void expect(String status) {
        game.waitFor(c -> c.gui.screen()==null && Academy.guidance().equals(status),60);
        game.waitTicks(3);
    }

    private void hold(int key,@NonNull Item item) {
        game.getInput().pressKey(key);
        game.waitFor(c -> c.player!=null && requireNonNull(c.player).getMainHandItem().is(item),40);
        server.waitFor(s -> s.getPlayerList().getPlayers().getFirst().getMainHandItem().is(item),40);
    }

    private void use() {
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        game.waitTicks(7);
    }

    private void destroy() {
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        game.waitTicks(7);
    }

    private void academy() {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Étude");
        click("Académie");
    }

    private boolean has(String name) {
        return Boolean.TRUE.equals(game.computeOnClient(c -> c.gui.screen() instanceof Panel p && p.children().stream()
                .anyMatch(w -> w instanceof Button b && b.getMessage().getString().contains(name))));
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
            game.getInput().pressKey(page<2 ? InputConstants.KEY_PAGEUP : InputConstants.KEY_PAGEDOWN);
            game.waitTicks(4);
        }
        throw new AssertionError("Commande inaccessible · "+label);
    }
}
