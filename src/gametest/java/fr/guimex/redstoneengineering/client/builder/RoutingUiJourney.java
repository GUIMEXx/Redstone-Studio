package fr.guimex.redstoneengineering.client.builder;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.builder.BuilderServer;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.builder.ProgressiveBus;
import net.minecraft.world.item.DyeColor;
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

public final class RoutingUiJourney implements FabricClientGameTest {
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

    private static void shot(ClientGameTestContext game,String name) {
        game.waitTicks(4);
        game.takeScreenshot("R07H-"+name);
    }

    private static void check(ClientGameTestContext game,int width) {
        game.runOnClient(_->{
            if (BuilderTools.settings().snapshot(0,false).width()!=width) throw new AssertionError("width "+width);
        });
    }

    private static void descent(ClientGameTestContext game,TestServerContext server) {
        var a=new BlockPos(-6,230,10);
        var b=a.below(42);
        var cfg=new Config(16,32,Layout.RIGHT,Layout.RIGHT,3,2,Mode.AUTO,true,true,true,
                new Finish(Material.TERRACOTTA,DyeColor.BLUE),java.util.Map.of(),null,null,false);
        var slices=new Slices();
        server.runOnServer(s->ProgressiveBus.control(s,Objects.requireNonNull(ProgressiveBus.status()).id(),ProgressiveBus.Action.CLOSE));
        for (int i=0;i<400 && ProgressiveBus.status()==null;i++) {
            server.runOnServer(s->{
                var request=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension(),a,b,
                        Tool.BUS,net.minecraft.core.Direction.EAST,1,false,DyeColor.BLUE,16,true,null,null,"",new Options(0,0,null,null,cfg));
                var preview=slices.advance(()->BuilderServer.run(s,request,0));
                if (preview==null) return;
                if (preview.token()==0 || preview.stats()==null || !preview.contacts().isEmpty()) throw new AssertionError(preview.report());
                System.out.println("R07H descent "+preview.stats());
                BuilderServer.run(s,request,preview.token());
            });
            game.waitTicks(1);
        }
        if (ProgressiveBus.status()==null) throw new AssertionError("No descent after "+slices.steps()+" steps");
        game.waitFor(_->ProgressiveBus.status()!=null && !ProgressiveBus.status().active(),400);
        if (ProgressiveBus.status().phase()!=ProgressiveBus.Phase.DONE) throw new AssertionError(ProgressiveBus.status());
        server.runOnServer(s->{
            for (int i=0;i<16;i+=2) s.overworld().setBlockAndUpdate(a.south(3*i).west(),Blocks.REDSTONE_BLOCK.defaultBlockState());
        });
        game.waitTicks(30);
        server.runOnServer(s->{
            for (int i=0;i<16;i++) if ((s.overworld().getBlockState(b.south(3*i)).getValue(RedstoneWireBlock.POWER)>0)!=(i%2==0))
                throw new AssertionError("output "+i);
            System.out.println("R07H 16 down alternating OK");
        });
    }

    private static void menu(ClientGameTestContext game,TestServerContext server) {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click(game,"Routage et bus");
        if (Boolean.getBoolean("routing.checkPreferences")) game.runOnClient(_->{
            var saved=BuilderTools.settings().snapshot(0,false).base();
            if (saved.material()!=fr.guimex.redstoneengineering.builder.BusPlanner.Material.TERRACOTTA
                    || saved.color()!=net.minecraft.world.item.DyeColor.BLACK) throw new AssertionError(saved);
            System.out.println("R07H preferences after client restart "+saved);
        });
        for (int n:new int[]{1,16,32,8}) { click(game,""+n);check(game,n); }
        click(game,"Empiler les bits");
        click(game,"Synchroniser les bits");
        game.runOnClient(_->{
            var cfg=BuilderTools.settings().snapshot(0,false);
            if (cfg.sync() || cfg.start()!=fr.guimex.redstoneengineering.builder.BusPlanner.Layout.UP)
                throw new AssertionError(cfg);
        });
        click(game,"Synchroniser les bits");
        shot(game,"01-menu");
        String label=Objects.requireNonNull(game.computeOnClient(_->BuilderTools.settings().blockIcon().getHoverName().getString()));
        click(game,label);
        shot(game,"02-materiaux");
        for (var material:new String[]{"Béton","Verre","Laine","Terre cuite"}) click(game,material);
        for (var dye:net.minecraft.world.item.DyeColor.values()) {
            String name=Objects.requireNonNull(game.computeOnClient(_->new ItemStack(Objects.requireNonNull(Blocks.DYED_TERRACOTTA.pick(dye))).getHoverName().getString()));
            click(game,name);
            game.runOnClient(_->{
                var picked=BuilderTools.settings().draftChoice();
                if (picked==null || picked.color()!=dye) throw new AssertionError(dye);
            });
        }
        System.out.println("R07H 16 colors OK");
        shot(game,"03-couleurs");
        click(game,"Confirmer");
        game.runOnClient(_->{
            var cfg=BuilderTools.settings().snapshot(0,false);
            if (cfg.base().color()!=net.minecraft.world.item.DyeColor.BLACK || !cfg.base().equals(new BusSettings().snapshot(0,false).base()))
                throw new AssertionError("preferences");
        });
        click(game,"Paramètres avancés");
        shot(game,"05-avance");
        click(game,"Couleurs des bits");
        click(game,"Couleurs automatiques");
        click(game,"Couleurs personnalisées");
        click(game,"3");
        click(game,"Béton");
        click(game,"Béton rouge");
        click(game,"Confirmer");
        shot(game,"04-bits");
        click(game,"Retour");
        click(game,"Paramètres avancés");
        click(game,"1");
        click(game,"8");
        game.runOnClient(_->{
            var cfg=BuilderTools.settings().snapshot(0,false);
            if (cfg.finish(3).color()!=net.minecraft.world.item.DyeColor.RED || !cfg.sync()) throw new AssertionError(cfg);
        });
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitFor(c->c.gui.screen()==null,30);
        AutoDustScreenGameTest.setDisplay(game,1280,720,2,"fr_fr");
        game.runOnClient(_->Wrench.select(Wrench.Mode.ROUTE,7));
        shot(game,"07-hud");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        shot(game,"menu-1280");
        click(game,"Voir le trajet");
        game.waitFor(c->c.gui.screen() instanceof Panel p && p.children().stream().anyMatch(w->
                w instanceof AbstractWidget button && button.getMessage().getString().equals("Construire")),200);
        shot(game,"06-apercu");
        click(game,"Construire");
        game.waitFor(_->fr.guimex.redstoneengineering.builder.ProgressiveBus.status()!=null
                        && !fr.guimex.redstoneengineering.builder.ProgressiveBus.status().active(),400);
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitFor(c->c.gui.screen()==null,30);
        server.runOnServer(s->{
            for(int i=0;i<8;i++) s.overworld().setBlockAndUpdate(A.west().above(2*i),Blocks.REDSTONE_BLOCK.defaultBlockState());
        });
        game.waitTicks(25);
        server.runOnServer(s->{
            var level=s.overworld();
            for(int i=0;i<8;i++) {
                if (level.getBlockState(B.above(i*2)).getValue(RedstoneWireBlock.POWER)<=0) throw new AssertionError("power "+i);
                if (i==3 && !level.getBlockState(A.east(4).above(5)).is(Blocks.CONCRETE.pick(net.minecraft.world.item.DyeColor.RED)))
                    throw new AssertionError("material");
            }
            System.out.println("R07H 8 powered, bit 3 red concrete");
        });
        game.getInput().pressKey(InputConstants.KEY_F1);
        server.runCommand("gamemode spectator @a");
        server.runCommand("time set noon");
        server.runCommand("weather clear");
        server.runCommand("tp @a -24 203 36 -148 21");
        game.waitTicks(20);
        shot(game,"09-multicolore");
        server.runCommand("tp @a 33 193 13 113 11");
        game.waitTicks(22);
        shot(game,"09-sorties");
        game.getInput().pressKey(InputConstants.KEY_F1);
        server.runCommand("gamemode creative @a");
        game.waitTicks(4);
        descent(game,server);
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
                game.takeScreenshot("R07H-selection-C");
                output(game);
                game.waitFor(_->BuilderTools.status().startsWith("A → B") && !BuilderTools.status().contains("+ C"),20);
                menu(game,server);
            } catch (AssertionError | RuntimeException error) {
                game.takeScreenshot("R07H-wrench-error");
                throw error;
            } finally {
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
