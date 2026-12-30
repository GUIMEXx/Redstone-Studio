package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.overlay.Overlay;
import fr.guimex.redstoneengineering.client.workbench.Academy;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.lab.Cpu;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.NonNull;

import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

/** Monde jetable. Les commandes construisent le banc et actionnent son unique départ. */
public final class QualificationClientGameTest implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext context) {
        try (var world=context.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            AutoDustScreenGameTest.setDisplay(context,1920, 1080, 3, "fr_fr");
            var server=world.getServer();
            program(context,server);
            guide(context,server);
            PhysicalCpuBench.run(context,server);
        }
    }

    private static void program(ClientGameTestContext ctx,TestServerContext server) {
        var cpu=new Cpu();
        cpu.run(-1);
        if (!cpu.halted() || cpu.output()!=15) throw new AssertionError("Programme de référence");
        server.runCommand("tp @a -2.5 91 8.5 180 22");
        ctx.waitFor(c -> c.level!=null && requireNonNull(c.level).getChunkSource().hasChunk(-1,0));
        server.runCommand("fill -15 90 -6 10 90 9 minecraft:smooth_stone");
        server.runCommand("fill -15 91 -6 10 96 9 minecraft:air");
        // Deux constantes analogiques par atténuation. Le départ alimente A, puis B après quatre relais.
        server.runCommand("fill 8 91 -3 8 91 0 minecraft:redstone_wire");
        server.runCommand("setblock 7 91 0 minecraft:repeater[facing=east]");
        server.runCommand("fill 1 91 0 6 91 0 minecraft:redstone_wire");
        server.runCommand("fill -13 91 -4 7 91 -4 minecraft:redstone_wire");
        server.runCommand("fill -13 91 -3 -13 91 1 minecraft:redstone_wire");
        for (int x : new int[]{6,0,-6,-12})
            server.runCommand("setblock "+x+" 91 -4 minecraft:repeater[facing=east,delay=4]");
        server.runCommand("setblock -12 91 1 minecraft:repeater[facing=west]");
        server.runCommand("fill -11 91 1 -1 91 1 minecraft:redstone_wire");
        // ADD saturant 0…15 par trois soustractions. Le troisième comparateur droit isole le retour.
        server.runCommand("setblock 0 91 -1 minecraft:redstone_block");
        server.runCommand("setblock 0 91 0 minecraft:comparator[facing=north,mode=subtract]");
        server.runCommand("setblock 0 91 1 minecraft:comparator[facing=north,mode=subtract]");
        server.runCommand("setblock 0 91 2 minecraft:comparator[facing=north]");
        server.runCommand("setblock -1 91 3 minecraft:redstone_block");
        server.runCommand("setblock 0 91 3 minecraft:comparator[facing=west,mode=subtract]");
        server.runCommand("setblock 1 91 3 minecraft:redstone_wire");
        server.runCommand("setblock 2 91 3 minecraft:redstone_lamp");
        ctx.waitTicks(18);
        for (int round=0;round<2;round++) {
            checkPins(server,0,0,0);
            server.runCommand("setblock 8 91 -4 minecraft:redstone_block");
            ctx.waitTicks(18);
            checkPins(server,10,0,10);
            ctx.waitTicks(38);
            checkPins(server,10,5,cpu.output());
            if (round==0) {
                server.runCommand("setblock 8 91 -4 minecraft:air");
                ctx.waitTicks(56);
            }
        }
        LogUtils.getLogger().info("Banc vanilla · deux départs autonomes 0 → 10 → 15, sortie CPU virtuel {}",cpu.output());
        server.runCommand("tp @a -2.5 107 14.5 180 48");
        ctx.getInput().lookAt(180,48);
        ctx.runOnClient(c->c.gui.hud.getChat().clearMessages(false));
        ctx.waitTicks(5);
        ctx.takeScreenshot("addition-vanilla-sequence");
    }

    private static void checkPins(TestServerContext server,int a,int b,int output) {
        server.runOnServer(game -> {
            var world=game.overworld();
            int left=world.getBlockState(new BlockPos(1,91,0)).getValue(BlockStateProperties.POWER);
            int right=world.getBlockState(new BlockPos(-1,91,1)).getValue(BlockStateProperties.POWER);
            int result=world.getBlockState(new BlockPos(1,91,3)).getValue(BlockStateProperties.POWER);
            if (left!=a || right!=b || result!=output) throw new AssertionError(
                    "A,B,OUT attendus "+a+","+b+","+output+" obtenus "+left+","+right+","+result);
        });
    }

    private static void guide(ClientGameTestContext ctx,TestServerContext server) {
        server.runCommand("tp @a 0.5 91 8.5 180 38");
        ctx.getInput().lookAt(180,38);
        ctx.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(new BlockPos(0,90,6)),60);
        ctx.getInput().pressKey(InputConstants.KEY_F7);
        ctx.waitForScreen(Panel.class);
        click(ctx,"Académie");
        click(ctx,"1 · Le répéteur");
        click(ctx,"Favori");
        click(ctx,"Guider la construction");
        ctx.waitFor(c -> c.gui.screen()==null && Academy.guidance().contains("Poudre"),60);
        server.runCommand("setblock 0 91 6 minecraft:redstone_wire");
        server.runCommand("setblock 0 91 5 minecraft:repeater[facing=north,delay=3]");
        ctx.waitFor(_ -> Academy.guidance().contains("Inverse"),40);
        ctx.runOnClient(c->c.gui.hud.getChat().clearMessages(false));
        ctx.waitTicks(3);
        ctx.takeScreenshot("academie-orientation");
        server.runCommand("setblock 0 91 5 minecraft:repeater[facing=south]");
        ctx.waitFor(_ -> Academy.guidance().contains("3 RT"),40);
        server.runCommand("setblock 0 91 5 minecraft:repeater[facing=south,delay=3]");
        ctx.waitFor(_ -> Academy.guidance().contains("Lampe"),40);
        server.runCommand("setblock 0 91 4 minecraft:redstone_lamp");
        ctx.waitFor(_ -> Academy.guidance().contains("conforme"),40);
        ctx.runOnClient(_->Overlay.enable("guide",false));
        ctx.getInput().pressKey(InputConstants.KEY_F7);
        ctx.waitForScreen(Panel.class);
        click(ctx,"Académie");
        click(ctx,"Catalogue");
        ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(ctx);
        LogUtils.getLogger().info("Guide · sauts d’étape, sens inversé, délai puis montage conforme");
    }
}
