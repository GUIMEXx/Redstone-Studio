package fr.guimex.redstoneengineering.client.builder;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.gametest.AutoDustScreenGameTest;
import fr.guimex.redstoneengineering.wrench.WrenchItem;
import java.util.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.builder.BusCopy;
import net.minecraft.world.item.DyeColor;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.NonNull;
import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

public final class RetryJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos A=new BlockPos(11,100,13),B=new BlockPos(11,64,4);

    private static void aim(ClientGameTestContext game,TestServerContext server,@NonNull BlockPos p) {
        server.runCommand("tp @a "+(p.getX()+0.5)+" "+p.getY()+" "+(p.getZ()+0.5)+" 0 90");
        game.waitFor(c->c.mouseHandler.isMouseGrabbed() && c.hitResult instanceof BlockHitResult hit
                && hit.getBlockPos().equals(p.below()),80);
        game.waitTicks(3);
    }

    private static void button(ClientGameTestContext game,String label) {
        game.waitFor(c->c.gui.screen() instanceof Panel p && p.children().stream().anyMatch(w->
                w instanceof AbstractWidget button && button.getMessage().getString().equals(label)),300);
        game.waitTicks(4);
    }

    private static Config config(Mode mode) {
        return new Config(8,32,Layout.RIGHT,Layout.RIGHT,2,2,mode,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
    }

    private static void options() {
        var settings=new BusSettings();
        var red=new Finish(Material.CONCRETE,DyeColor.RED);
        var cfg=new Config(14,32,Layout.UP,Layout.DOWN,3,2,Mode.SHORT,false,true,true,
                red,Map.of(5,new Finish(Material.TERRACOTTA,DyeColor.WHITE)),null,null,false)
                .withCopy(A.east(32),BusCopy.parse("2,5",true)).vertical(Vertical.TOWER,Vertical.COMPACT);
        settings.loadBus(cfg);
        var before=settings.snapshot(0,false);
        for (int n=0;n<3;n++) settings.retryMode();
        var after=settings.snapshot(0,false);
        if (!after.toString().equals(before.toString().replace("mode=SHORT","mode=AUTO"))
                || !after.copy().bits().equals(List.of(2,5)) || !after.overrides().equals(before.overrides())
                || !after.overrides().get(5).equals(cfg.overrides().get(5))) throw new AssertionError(after);
        System.out.println("R07I retry options "+after);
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
                server.runCommand("tp @a 22 107 22");
                game.waitTicks(25);
                for (int y=60;y<=104;y+=4) server.runCommand("fill -10 "+y+" -54 65 "+(y+3)+" 30 air");
                server.runOnServer(s->{
                    for (var p:new BlockPos[]{A,B}) s.overworld().setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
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
                game.runOnClient(c->{
                    options();
                    Wrench.select(Wrench.Mode.ROUTE,7);
                    Workbench.wrenchSettings(true,0);
                    var panel=(Panel)Objects.requireNonNull(c.gui.screen());
                    var settings=BuilderTools.settings();
                    settings.loadBus(config(Mode.AUTO));
                    BuilderTools.planBus(panel,0,false);
                    settings.width(14);
                    if (BuilderTools.routeBits()!=14 || Wrench.scroll(c.getWindow().handle(),6)) throw new AssertionError("wheel");
                    panel.refresh();
                });
                game.waitTicks(30);
                game.runOnClient(c->{
                    var panel=(Panel)Objects.requireNonNull(c.gui.screen());
                    if (BuilderTools.routeBits()!=14 || panel.children().stream().anyMatch(w->w instanceof AbstractWidget b
                            && b.getMessage().getString().equals("Construire"))) throw new AssertionError("obsolete preview");
                    BuilderTools.settings().width(8);
                    BuilderTools.planBus(panel,0,false);
                    BuilderTools.refresh(panel);
                });
                for (int n=0;n<2;n++) {
                    game.runOnClient(c->{
                        BuilderTools.settings().loadBus(config(Mode.MANUAL));
                        BuilderTools.planBus((Panel)Objects.requireNonNull(c.gui.screen()),0,false);
                    });
                    button(game,"Réessayer en Auto");
                    if (n==0) game.takeScreenshot("R07I-retry");
                    click(game,"Réessayer en Auto");
                    button(game,"Construire");
                    game.runOnClient(_->{
                        var cfg=BuilderTools.settings().snapshot(0,false);
                        if (!cfg.equals(config(Mode.AUTO)) || BuilderTools.routeBits()!=8) throw new AssertionError(cfg);
                    });
                }
                game.takeScreenshot("R07I-preview");
                // Un port occupé reste occupé après la bascule en Auto.
                server.runCommand("setblock 11 64 4 diamond_block");
                game.runOnClient(c->{
                    BuilderTools.settings().loadBus(config(Mode.FIXED));
                    BuilderTools.planBus((Panel)Objects.requireNonNull(c.gui.screen()),0,false);
                });
                button(game,"Réessayer en Auto");
                click(game,"Réessayer en Auto");
                button(game,"Copier les détails");
                game.runOnClient(c->{
                    if (!BuilderTools.settings().snapshot(0,false).equals(config(Mode.AUTO))
                            || Objects.requireNonNull(c.gui.screen()).children().stream().anyMatch(w->
                            w instanceof AbstractWidget button && button.getMessage().getString().equals("Réessayer en Auto")))
                        throw new AssertionError("retry loop");
                });
                server.runOnServer(s->{
                    if (!s.overworld().getBlockState(B).is(Blocks.DIAMOND_BLOCK)) throw new AssertionError("B overwritten");
                });
                server.runCommand("setblock 11 64 4 air");
                game.runOnClient(c->BuilderTools.planBus((Panel)Objects.requireNonNull(c.gui.screen()),0,false));
                button(game,"Construire");
                System.out.println("R07J blocked B, Auto refusal and recovery OK");
                game.getInput().pressKey(InputConstants.KEY_F7);
                game.waitFor(c->c.gui.screen()==null,30);
                server.runCommand("setblock 40 95 33 glass");
                server.runCommand("tp @a 40 96 33 137 25");
                game.waitTicks(20);
                game.runOnClient(c->c.gui.hud.getChat().clearMessages(false));
                game.takeScreenshot("R07I-hud");
                server.runCommand("setblock 10 99 13 stone");
                server.runCommand("setblock 10 100 13 redstone_wire");
                game.runOnClient(c->{
                    Workbench.wrenchSettings(true,0);
                    BuilderTools.planBus((Panel)Objects.requireNonNull(c.gui.screen()),0,false);
                });
                button(game,"Copier les détails");
                game.waitTicks(8);
                game.takeScreenshot("R07I-contacts");
                server.runCommand("fill 10 99 13 10 100 13 air");
                server.runOnServer(s->{
                    for (int bit=0;bit<8;bit++) for (int j=0;j<=7;j++)
                        for (var q:List.of(A.east(2*bit).south(j),B.east(2*bit).north(j))) {
                            s.overworld().setBlockAndUpdate(q.below(),Blocks.WOOL.pick(DyeColor.BLUE).defaultBlockState());
                            s.overworld().setBlockAndUpdate(q,Blocks.REDSTONE_WIRE.defaultBlockState());
                        }
                });
                game.runOnClient(c->{
                    BuilderTools.settings().loadBus(config(Mode.SHORT));
                    BuilderTools.planBus((Panel)Objects.requireNonNull(c.gui.screen()),0,false);
                });
                button(game,"Construire");
                game.takeScreenshot("R07I-short-connected");
                game.getInput().pressKey(InputConstants.KEY_F7);
                game.waitFor(c->c.gui.screen()==null && c.mouseHandler.isMouseGrabbed(),30);
                game.runOnClient(c->{
                    if (!Wrench.scroll(c.getWindow().handle(),-6) || BuilderTools.routeBits()!=14
                            || BuilderTools.settings().bits()!=14) throw new AssertionError("wheel outside panel");
                    if (!Wrench.scroll(c.getWindow().handle(),6) || BuilderTools.routeBits()!=8)
                        throw new AssertionError("wheel reverse");
                });
                System.out.println("R07I width cancellation, stop, retry twice, short route and wheel passed");
            } finally {
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}