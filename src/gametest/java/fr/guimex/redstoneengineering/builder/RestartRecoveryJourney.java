package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.lab.Assembler;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.impl.client.gametest.world.TestWorldSaveImpl;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.NonNull;

import static fr.guimex.redstoneengineering.builder.BuilderServer.*;
import static java.util.Objects.requireNonNull;

/** Separate JVMs, only via docs/testing/recovery.init.gradle. No crash hooks. */
public final class RestartRecoveryJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos A=new BlockPos(0,151,0), B=A.east();
    private static final Block RED=Blocks.WOOL.pick(DyeColor.RED), YELLOW=Blocks.WOOL.pick(DyeColor.YELLOW),
            BLUE=Blocks.WOOL.pick(DyeColor.BLUE);
    private final Path root=Path.of(requireNonNull(System.getProperty("recovery.root")));

    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static Request request(MinecraftServer s,Tool tool) {
        return new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),Level.OVERWORLD,
                A,B,tool,Direction.EAST,1,false,DyeColor.BLUE,1,true);
    }

    private static Result preview(MinecraftServer s,Tool tool) {
        return BuilderServer.run(s,request(s,tool),0);
    }

    private static void apply(MinecraftServer s,Tool tool,int count) {
        var plan=preview(s,tool);
        check(plan.token()!=0 && plan.ghosts().size()==count,tool+" "+plan.report());
        BuilderServer.run(s,request(s,tool),plan.token());
    }

    private static void zone(MinecraftServer s,String step,Block a,Block b,boolean undo) {
        var level=s.overworld();
        boolean available=preview(s,Tool.UNDO).token()!=0;
        String state=step+" A="+level.getBlockState(A)+" B="+level.getBlockState(B)
                +" sentinel="+level.getBlockState(A.west())+" undo="+available;
        check(level.getBlockState(A)==a.defaultBlockState() && level.getBlockState(B)==b.defaultBlockState()
                && level.getBlockState(A.west()).is(Blocks.DIAMOND_BLOCK) && available==undo,state);
        System.out.println("PROOF "+state);
    }

    private static void copy(Path from,Path to) {
        try (var files=Files.walk(from)) {
            for (var file:files.toList()) {
                if (file.equals(from) || file.getFileName().toString().equals("session.lock")) continue;
                check(!Files.isSymbolicLink(file),"symlink");
                Files.copy(file,to.resolve(from.relativize(file)));
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    // Freeze the save on the server thread before cleanup or the next batch can run.
    private void snapshot(MinecraftServer s,String name) {
        s.saveEverything(true,true,true);
        try {
            copy(s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize(),Files.createDirectory(root.resolve(name)));
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static RomAccess access(MinecraftServer s) {
        return new RomAccess(s,request(s,Tool.COLOR).owner(),Level.OVERWORLD,Permissions.revision());
    }

    private static void ready(TestServerContext server) {
        server.runCommand("tp @a 0.5 151 3.5 180 28");
        server.waitFor(s->Permissions.allowed(Permissions.Right.BULK)
                && BuilderServer.grantsLab(s,access(s).owner(),Level.OVERWORLD),150);
    }

    private static void fixture(TestServerContext server) {
        server.runCommand("fill -5 150 -6 5 150 6 stone");
        server.runCommand("fill -5 151 -6 5 156 6 air");
        server.runCommand("setblock -1 151 0 diamond_block");
        server.runCommand("setblock 0 151 0 red_wool");
        server.runCommand("setblock 1 151 0 yellow_wool");
    }

    private static void journal(MinecraftServer s,String stage,int expected,boolean restored) {
        var archive=new RomArchive(s.overworld(),access(s).owner());
        var ids=archive.list();
        check(ids.size()==1,"archive count "+ids.size());
        var p=archive.progress(ids.getFirst());
        check(p.written().cardinality()==expected && p.pending().isEmpty()
                && p.complete()==restored && p.restoring()==restored,p.toString());
        StringBuilder cells=new StringBuilder();
        for (int i=0;i<20;i++) {
            var pos=new BlockPos(i%5-2,151,i/5-4);
            var state=s.overworld().getBlockState(pos);
            check(state.is(p.written().get(i)?Blocks.GLASS:Blocks.STONE),pos+" "+state+" "+p);
            cells.append(state.is(Blocks.GLASS)?'1':'0');
        }
        System.out.println("PROOF "+stage+" cells="+cells+" written="+expected+" pending=0 complete="+p.complete());
    }

    private void seed(MinecraftServer s) {
        zone(s,"before",RED,YELLOW,false);
        var saved=preview(s,Tool.BACKUP);
        check(saved.report().contains("sauvegardée"),saved.report());
        apply(s,Tool.COLOR,2);
        zone(s,"clean",BLUE,BLUE,true);
        snapshot(s,"clean");
        apply(s,Tool.UNDO,2);
        var plan=preview(s,Tool.COLOR);
        check(plan.token()!=0,plan.report());
        InterruptedEditJourney.interruptAfterFirst(s,request(s,Tool.COLOR),()->snapshot(s,"unrecorded"));
        zone(s,"partial",BLUE,YELLOW,true);
        var origin=new BlockPos(-2,151,-4);
        var grid=new RomGrid(origin,origin.east(),origin.south(),5,4,false,false);
        var memory=new RomMemory("Recovery",grid,new BlockPos(3,151,-2),new BlockPos(3,151,-3),
                Blocks.GLASS.defaultBlockState(),Blocks.STONE.defaultBlockState());
        var image=Assembler.assemble("5\nSET 11111","SET\nSET\nSET\nSET");
        var access=access(s);
        var writer=RomWriter.session(access);
        writer.prepareConnected(memory,image,0,false,()->true);
        // Drive exactly one real write batch without racing the integrated server.
        try {
            var tick=RomWriter.class.getDeclaredMethod("tick");
            tick.setAccessible(true);
            for (int i=0;i<12 && writer.mutations().isEmpty();i++) {
                var view=RomWriter.view(access);
                if (view.phase()==RomWriter.Phase.PREVIEW) writer.confirm(view.token());
                tick.invoke(writer);
            }
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        var view=RomWriter.view(access);
        check(writer.mutations().size()==16,view.phase()+" "+view.issue()+" "+view.next());
        journal(s,"batch",16,false);
        snapshot(s,"partial");
    }

    private void reopen(@NonNull ClientGameTestContext game,String name,java.util.function.Consumer<TestServerContext> test) {
        var saves=requireNonNull(game.computeOnClient(c->c.gameDirectory.toPath().resolve("saves")));
        try {
            var dir=Files.createTempDirectory(Files.createDirectories(saves),"Recovery-");
            copy(root.resolve(name),dir);
            try (var world=new TestWorldSaveImpl(game,requireNonNull(dir)).open()) {
                world.getConnection().waitForChunksRender();
                ready(world.getServer());
                test.accept(world.getServer());
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static void conflict(MinecraftServer s,boolean manual) {
        if (manual) s.overworld().setBlockAndUpdate(A,Blocks.EMERALD_BLOCK.defaultBlockState());
        var result=preview(s,Tool.RESTORE);
        check(result.token()==0 && result.report().contains("Bloc modifié"),result.report());
        zone(s,(manual?"manual":"unrecorded")+" refused="+result.report(),manual?Blocks.EMERALD_BLOCK:BLUE,YELLOW,false);
    }

    private static void restoreRom(MinecraftServer s) {
        var access=access(s);
        var writer=RomWriter.session(access);
        writer.previous();
        var view=RomWriter.view(access);
        check(view.phase()==RomWriter.Phase.STOPPED && view.resumable() && view.undoable(),view.phase()+" "+view.issue());
        writer.undo();
        var plan=RomWriter.view(access);
        check(plan.phase()==RomWriter.Phase.RESTORE_PREVIEW && plan.rows().size()==16 && plan.token()!=0,plan.issue());
        System.out.println("PROOF STOPPED resume=true undo=true RESTORE_PREVIEW rows="+plan.rows().size());
        writer.confirm(plan.token());
    }

    private void recover(TestServerContext server) {
        server.runOnServer(s->{
            zone(s,"reload",BLUE,YELLOW,false);
            journal(s,"reload",16,false);
            apply(s,Tool.RESTORE,1);
            zone(s,"restored",RED,YELLOW,true);
            restoreRom(s);
        });
        server.waitFor(s->{
            var view=RomWriter.view(access(s));
            check(view.phase()!=RomWriter.Phase.STOPPED,view.issue()+" "+view.next());
            return view.phase()==RomWriter.Phase.RESTORED;
        },120);
        server.runOnServer(s->{
            journal(s,"restored",0,true);
            check(RomWriter.session(access(s)).mutations().size()==16,"duplicate writes");
            snapshot(s,"restored");
        });
    }

    private static void verify(MinecraftServer s) {
        zone(s,"second-reload",RED,YELLOW,false);
        var plan=preview(s,Tool.RESTORE);
        check(plan.token()==0 && plan.report().contains("identique"),plan.report());
        journal(s,"second-reload",0,true);
        var archive=new RomArchive(s.overworld(),access(s).owner());
        check(archive.previous(null,false).isEmpty(),"ROM replay");
        System.out.println("PROOF no replay zone="+plan.report()+" ROM=empty");
    }

    private static void isolated(MinecraftServer s) {
        var plan=preview(s,Tool.RESTORE);
        check(plan.token()==0 && plan.report().contains("indisponible"),plan.report());
        check(new RomArchive(s.overworld(),access(s).owner()).list().isEmpty(),"foreign ROM");
        zone(s,"other-world no backup or ROM",RED,YELLOW,false);
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        String phase=System.getProperty("recovery.phase","");
        System.out.println("PROOF phase="+phase+" pid="+ProcessHandle.current().pid());
        if (phase.equals("verify")) {
            reopen(game,"restored",server->server.runOnServer(RestartRecoveryJourney::verify));
            return;
        }
        if (phase.equals("recover")) {
            reopen(game,"clean",server->server.runOnServer(s->{
                zone(s,"clean-reload",BLUE,BLUE,false);
                apply(s,Tool.RESTORE,2);
                zone(s,"clean-restored",RED,YELLOW,true);
            }));
            reopen(game,"unrecorded",server->server.runOnServer(s->conflict(s,false)));
            reopen(game,"partial",server->server.runOnServer(s->conflict(s,true)));
            reopen(game,"partial",this::recover);
        } else check(phase.equals("seed"),phase);
        try(var world=game.worldBuilder().adjustSettings(
                v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            fixture(server);
            world.getConnection().waitForChunksRender();
            ready(server);
            if (phase.equals("recover")) {
                server.runOnServer(RestartRecoveryJourney::isolated);
                return;
            }
            server.runCommand("fill -2 151 -4 2 151 -1 stone");
            server.runCommand("setblock 3 151 -2 glass");
            server.runCommand("setblock 3 151 -3 stone");
            server.runOnServer(this::seed);
        }
    }
}
