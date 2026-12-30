package fr.guimex.redstoneengineering.builder;

import static java.util.Objects.requireNonNull;

import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.NonNull;

import static fr.guimex.redstoneengineering.builder.BuilderServer.*;

public final class InterruptedEditJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos A=new BlockPos(0,151,0);
    private static final @NonNull BlockPos B=A.east();

    private static Request request(MinecraftServer s,Tool tool) {
        return new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),Level.OVERWORLD,
                A,tool==Tool.SURVIVAL?A:B,tool,Direction.EAST,1,false,DyeColor.BLUE,1,true);
    }
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }
    private static Result apply(MinecraftServer s,Tool tool) {
        var request=request(s,tool);
        var preview=BuilderServer.run(s,request,0);
        check(preview.token()>0,tool+" "+preview.report());
        return BuilderServer.run(s,request,preview.token());
    }

    /** Injecter une interruption entre deux écritures, après le contrôle global du lot.
     * Le simulateur n’expose aucun crochet de test dans le mod distribué. */
    static Result interruptAfterFirst(MinecraftServer s,Request undo) {
        return interruptAfterFirst(s,undo,()->s.overworld().setBlockAndUpdate(B.above(),Blocks.TORCH.defaultBlockState()));
    }

    static Result interruptAfterFirst(MinecraftServer s,Request undo,Runnable afterWrite) {
        try {
            var field=BuilderServer.class.getDeclaredField("pending");
            field.setAccessible(true);
            var preview=field.get(null);
            var accessor=preview.getClass().getDeclaredMethod("change");
            accessor.setAccessible(true);
            var change=accessor.invoke(preview);
            var edits=change.getClass().getDeclaredMethod("edits");
            edits.setAccessible(true);
            var list=(java.util.List<?>)edits.invoke(change);
            var first=(Edit)requireNonNull(list.getFirst());
            check(first.pos().equals(A) && (undo.tool()==Tool.COLOR || first.after().isAir()),"préfixe");
            field.set(null,null);
            var level=s.overworld();
            level.setBlockAndUpdate(A,first.after());
            afterWrite.run();
            var stop=BuilderServer.class.getDeclaredMethod("interrupted",net.minecraft.server.level.ServerLevel.class,
                    Request.class,java.util.List.class,change.getClass());
            stop.setAccessible(true);
            return (Result)stop.invoke(null,level,undo,java.util.List.of(first),change);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static void partial(MinecraftServer s) {
        var level=s.overworld();
        apply(s,Tool.PLANE);
        check(level.getBlockState(B).is(Blocks.WOOL.pick(DyeColor.BLUE)),"plan");
        var undo=request(s,Tool.UNDO);
        var pending=BuilderServer.run(s,undo,0);
        check(pending.token()!=0,pending.report());
        var stopped=interruptAfterFirst(s,undo);
        check(level.getBlockState(A).isAir() && level.getBlockState(B).is(Blocks.WOOL.pick(DyeColor.BLUE))
                && level.getBlockState(B.above()).is(Blocks.TORCH),"annulation partielle "+stopped.report());
        level.setBlockAndUpdate(A,Blocks.STONE.defaultBlockState());
        check(BuilderServer.run(s,request(s,Tool.REDO),0).token()==0 && level.getBlockState(A).is(Blocks.STONE),
                "rétablissement sur conflit");
        level.setBlockAndUpdate(A,Blocks.AIR.defaultBlockState());
        apply(s,Tool.REDO);
        check(level.getBlockState(A).is(Blocks.WOOL.pick(DyeColor.BLUE)) && level.getBlockState(B.above()).is(Blocks.TORCH),
                "rétablir seulement le préfixe");
        apply(s,Tool.UNDO);
        level.setBlockAndUpdate(B.above(),Blocks.AIR.defaultBlockState());
        apply(s,Tool.UNDO);
        check(level.getBlockState(A).isAir() && level.getBlockState(B).isAir(),"reste de l’historique");
        System.out.println("PARTIAL OK");
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(
                v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            server.runCommand("fill -5 150 -3 5 150 6 stone");
            server.runCommand("fill -5 151 -3 5 155 6 air");
            server.runCommand("tp @a 0.5 151 3.5 180 28");
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Permissions.allowed(Permissions.Right.BULK),80);
            server.runOnServer(InterruptedEditJourney::partial);
            long[] token={0};
            server.runOnServer(s->{
                var far=new BlockPos(120000,151,120000);
                var chunks=s.overworld().getChunkSource();
                check(loadedState(s.overworld(),far)==null && chunks.getChunkNow(7500,7500)==null,"secteur distant");
                token[0]=BuilderServer.run(s,request(s,Tool.PLANE),0).token();
                check(token[0]!=0,"avant changement de dimension");
            });
            server.runCommand("execute in minecraft:the_nether run tp @a 0.5 151 3.5");
            game.waitFor(mc->mc.level!=null && requireNonNull(mc.level).dimension().equals(Level.NETHER),160);
            server.runCommand("execute in minecraft:overworld run tp @a 0.5 151 3.5 180 28");
            game.waitFor(mc->mc.level!=null && requireNonNull(mc.level).dimension().equals(Level.OVERWORLD),160);
            game.waitTicks(6);
            server.runOnServer(s->{
                var expired=BuilderServer.run(s,request(s,Tool.PLANE),token[0]);
                check(s.overworld().getBlockState(A).isAir() && expired.report().contains("expir"),expired.report());
                System.out.println("DIMENSION OK");
            });
            server.runCommand("gamemode survival @a");
            server.runCommand("item replace entity @a weapon.mainhand with minecraft:redstone 1");
            game.getInput().lookAt(180,28);
            game.waitFor(c->c.player!=null && !requireNonNull(c.player).isCreative()
                    && c.hitResult instanceof BlockHitResult h && h.getBlockPos().equals(A.below()),100);
            game.waitTicks(5);
            server.runOnServer(s->{
                var player=s.getPlayerList().getPlayers().getFirst();
                var dust=request(s,Tool.SURVIVAL);
                var preview=BuilderServer.run(s,dust,0);
                check(preview.token()!=0,preview.report());
                player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
                BuilderServer.run(s,dust,preview.token());
                check(s.overworld().getBlockState(A).isAir() && player.getMainHandItem().isEmpty(),"poudre disparue");
                System.out.println("RESOURCE OK");
            });
        }
    }
}
