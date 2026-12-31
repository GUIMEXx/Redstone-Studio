package fr.guimex.redstoneengineering.client.builder;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.gametest.AutoDustScreenGameTest;
import fr.guimex.redstoneengineering.wrench.WrenchItem;
import java.util.Objects;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.NonNull;
import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

public final class WrenchOutputJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos A=new BlockPos(-24,180,0),B=A.east(48),C=A.east(18).north(14);

    private static void aim(ClientGameTestContext game,TestServerContext server,@NonNull BlockPos p) {
        server.runCommand("tp @a "+(p.getX()+0.5)+" 180 "+(p.getZ()+0.5)+" 0 90");
        game.waitFor(c->c.mouseHandler.isMouseGrabbed() && c.hitResult instanceof BlockHitResult hit
                && hit.getBlockPos().equals(p.below()),80);
        game.waitTicks(3);
    }

    private static void output(ClientGameTestContext game) {
        game.getInput().holdKey(InputConstants.KEY_LSHIFT);
        try {
            game.waitFor(c->c.hasShiftDown(),20);
            game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        } finally {
            game.getInput().releaseKey(InputConstants.KEY_LSHIFT);
        }
        game.waitTicks(5);
        System.out.println("R07E Multiclé "+game.computeOnClient(_->BuilderTools.status()));
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            int rights=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
                server.runOnServer(s->{
                    for (var p:new BlockPos[]{A,B,C}) s.overworld().setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
                });
                game.runOnClient(c->{
                    var stack=new ItemStack(WrenchItem.ITEM);
                    Objects.requireNonNull(c.player).getInventory().setItem(0,stack);
                    Objects.requireNonNull(c.gameMode).handleCreativeModeItemAdd(stack,36);
                });
                game.getInput().pressKey(InputConstants.KEY_1);
                game.waitFor(Wrench::equipped,50);
                game.runOnClient(_->Wrench.select(Wrench.Mode.SELECT,0));
                aim(game,server,A);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(5);
                aim(game,server,B);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
                game.waitFor(_->BuilderTools.status().startsWith("A → B"),30);
                aim(game,server,C);
                output(game);
                game.waitFor(_->BuilderTools.status().contains("B + C"),20);
                game.runOnClient(c->c.gui.hud.getChat().clearMessages(false));
                game.takeScreenshot("R07E-selection-C");
                output(game);
                game.waitFor(_->BuilderTools.status().startsWith("A → B") && !BuilderTools.status().contains("+ C"),20);
                game.runOnClient(_->Wrench.select(Wrench.Mode.ROUTE,0));
                output(game);
                game.waitForScreen(Panel.class);
                game.waitFor(c->c.gui.screen() instanceof Panel p && p.children().stream().anyMatch(w->
                        w instanceof AbstractWidget button && button.getMessage().getString().equals("Construire")),100);
                game.waitTicks(5);
                game.takeScreenshot("R07E-copie-C");
                server.runOnServer(s->{
                    for (var p:new BlockPos[]{A,B,C}) if (!s.overworld().getBlockState(Objects.requireNonNull(p)).isAir())
                        throw new AssertionError("Écriture anticipée");
                });
                click(game,"Construire");
                game.waitFor(_->fr.guimex.redstoneengineering.builder.ProgressiveBus.status()!=null
                        && !fr.guimex.redstoneengineering.builder.ProgressiveBus.status().active(),400);
                game.waitTicks(12);
                for (boolean on:new boolean[]{true,false}) {
                    server.runOnServer(s->s.overworld().setBlockAndUpdate(A.west(),(on?Blocks.REDSTONE_BLOCK:Blocks.AIR).defaultBlockState()));
                    game.waitTicks(24);
                    server.runOnServer(s->{
                        for (var p:new BlockPos[]{B,C}) {
                            int power=s.overworld().getBlockState(Objects.requireNonNull(p)).getValue(RedstoneWireBlock.POWER);
                            System.out.println("R07E "+p+" on="+on+" output="+power);
                            if ((power>0)!=on) throw new AssertionError(p);
                        }
                    });
                }
                click(game,"Fermer le bilan");
                click(game,"8");
                click(game,"Paramètres avancés");
                game.runOnClient(c->Objects.requireNonNull(c.gui.screen()).children().stream()
                        .filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                        .map(net.minecraft.client.gui.components.EditBox.class::cast).findFirst().orElseThrow().setValue("2,5"));
                click(game,"Synchro · globale");
                game.runOnClient(_->{
                    var cfg=BuilderTools.settings().snapshot(0,false);
                    if (!cfg.copy().bits().equals(java.util.List.of(2,5)) || !cfg.copy().independent())
                        throw new AssertionError(cfg);
                    System.out.println("R07H UI "+cfg.copy().mapping(8));
                });
                game.takeScreenshot("R07H-extraction");
                AutoDustScreenGameTest.setDisplay(game,960,720,3,"en_us");
                game.runOnClient(c->((Panel)Objects.requireNonNull(c.gui.screen())).top());
                click(game,"Advanced settings");
                game.takeScreenshot("R07H-english-small");
            } catch (AssertionError | RuntimeException error) {
                game.takeScreenshot("R07E-wrench-error");
                throw error;
            } finally {
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
