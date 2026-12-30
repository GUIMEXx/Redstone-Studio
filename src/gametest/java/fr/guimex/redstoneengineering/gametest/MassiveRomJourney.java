package fr.guimex.redstoneengineering.gametest;

import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.builder.RomAccess;
import fr.guimex.redstoneengineering.builder.RomArchive;
import fr.guimex.redstoneengineering.builder.RomGrid;
import fr.guimex.redstoneengineering.builder.RomMemory;
import fr.guimex.redstoneengineering.builder.RomWriter;
import fr.guimex.redstoneengineering.builder.RomWriter.Phase;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.lab.Assembler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Test technique du serveur intégré dans une sauvegarde créée par Fabric.
 * Le pilote déplace le joueur réel vers les prochaines cases. Le moteur de jeu assure les ticks,
 * la visibilité, les limites de portée, les mutations, les écritures disque et les rechargements.
 */
public final class MassiveRomJourney implements FabricClientGameTest {
    private static final int WORDS=1024, WIDTH=16, CELLS=WIDTH*WORDS;
    private static final @NonNull BlockPos ONE=new BlockPos(-65,91,-64), ZERO=ONE.south();

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        int choices=Permissions.selected();
        try { execute(game); }
        finally {
            if (Permissions.selected()!=choices) Permissions.privateWorld(choices);
        }
    }

    private static void execute(ClientGameTestContext game) {
        TestWorldSave save;
        Checkpoint pause;
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            save=world.getWorldSave();
            var server=world.getServer();
            // Uniquement dans le banc jetable. Garder les marges chargées évite les aléas de streaming.
            server.runCommand("forceload add -80 -80 79 79");
            server.runCommand("tp @a -63.5 94 -63.5 0 90");
            server.runOnServer(s -> build(s.overworld()));
            game.waitTicks(12);
            var access=authorize(server);
            server.runOnServer(_ -> RomWriter.session(access).prepare(memory(),program(),()->true));
            travel(server,access,Phase.PREVIEW,0);
            server.runOnServer(s -> {
                check(s.overworld(),new BitSet());
                require(new RomArchive(s.overworld(),access.owner()).list().isEmpty(),"archive avant confirmation");
                confirm(access,Phase.PREVIEW);
            });
            travel(server,access,Phase.WRITE,256);
            // Séparer le test de l'éloignement du test de la fermeture du serveur.
            server.runCommand("tp @a 0.5 110 0.5 0 90");

            game.waitTicks(4);
            var snapshot=RomWriter.view(access);
            require(snapshot.phase()==Phase.WRITE && snapshot.saved(),"écriture partielle attendue");
            game.waitTicks(15);
            require(RomWriter.view(access).done()==snapshot.done(),"écriture hors de portée");
            pause=Objects.requireNonNull(server.computeOnServer(s -> checkpoint(access,s.overworld())));
            require(pause.written().cardinality()>=256 && pause.written().cardinality()<CELLS,
                    "interruption hors de la phase de mutation");
            LogUtils.getLogger().info("ROM 1024 · fermeture à {} changements",pause.written().cardinality());
        }
        try (var world=save.open()) {
            world.getConnection().waitForChunksRender();
            var server=world.getServer();
            var access=authorize(server);
            server.runOnServer(s -> {
                require(checkpoint(access,s.overworld()).equals(pause),"journal différent à la reprise");
                var writer=RomWriter.session(access);
                writer.previous();
                var view=RomWriter.view(access);
                require(view.phase()==Phase.STOPPED && view.resumable(),"reprise non proposée : "+view.issue());
                writer.resume(view);
            });
            travel(server,access,Phase.DONE,0);
            game.waitTicks(12);
            server.runOnServer(s -> {
                var done=checkpoint(access,s.overworld());
                require(done.id().equals(pause.id()) && done.written().cardinality()==CELLS,
                        "écriture incomplète ou opération dupliquée");
                var writer=RomWriter.session(access);
                require(writer.mutations().size()==CELLS-pause.written().cardinality(),
                        "cases déjà posées réécrites à la reprise");
                writer.undo();
                check(s.overworld(),done.written());
                confirm(access,Phase.RESTORE_PREVIEW);
            });
            travel(server,access,Phase.RESTORED,0);
            game.waitTicks(12);
            server.runOnServer(s -> restored(access,s.overworld(),pause.id()));
            server.runCommand("forceload remove -80 -80 79 79");
        }
        try (var world=save.open()) {
            world.getConnection().waitForChunksRender();
            var server=world.getServer();
            var access=authorize(server);
            server.runOnServer(s -> restored(access,s.overworld(),pause.id()));
            LogUtils.getLogger().info("ROM 1024 · 16 384 changements restaurés et témoins intacts après réouverture");
        }
    }

    private static RomAccess authorize(TestServerContext server) {
        if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
        server.waitFor(s -> {
            var player=s.getPlayerList().getPlayers().getFirst();
            return fr.guimex.redstoneengineering.builder.BuilderServer.grantsLab(s,player.getUUID(),player.level().dimension());
        },100);
        return Objects.requireNonNull(server.computeOnServer(s -> {
            var p=s.getPlayerList().getPlayers().getFirst();
            return new RomAccess(s,p.getUUID(),p.level().dimension(),Permissions.revision());
        }));
    }

    private static void require(boolean valid,String message) {
        if (!valid) throw new AssertionError("ROM 1024 · "+message);
    }

    private static Assembler.Image program() {
        var source=new StringBuilder();
        for (int a=0;a<WORDS;a++) source.append("LDI R").append(a%16).append(' ').append(a/16).append('\n');
        return Assembler.assemble("16\nLDI 1000 r4 u8",source.toString());
    }

    private static RomMemory memory() {
        var banks=new ArrayList<RomGrid.Bank>();
        for (int b=0;b<8;b++) {
            var p=new BlockPos(-64+16*b,91,-64);
            banks.add(new RomGrid.Bank(p,p.east(),p.south(),128,List.of(),List.of()));
        }
        var first=banks.getFirst();
        var grid=new RomGrid(first.origin(),first.bit(),first.word(),WIDTH,WORDS,false,false).withBanks(banks);
        return new RomMemory("Massive",grid,ONE,ZERO,wool(true),wool(false));
    }

    private static @NonNull BlockState wool(boolean bit) {
        return Blocks.WOOL.pick(bit?DyeColor.RED:DyeColor.BLUE).defaultBlockState();
    }

    // Oracle indépendant du programme, des banques du mod et de leur fonction de position.
    private static int expected(int address) {
        return 0x8000 | (address&15)<<8 | (address>>4);
    }

    private static @NonNull BlockPos at(int address,int bit) {
        return new BlockPos(-64+16*(address/128)+bit,91,-64+address%128);
    }

    private static void build(ServerLevel level) {
        level.setBlock(new BlockPos(0,109,0),Blocks.SMOOTH_STONE.defaultBlockState(),2);
        for (int x=-66;x<=65;x++) for (int z=-66;z<=65;z++) {
            var pos=new BlockPos(x,91,z);
            level.setBlock(pos.below(),Blocks.SMOOTH_STONE.defaultBlockState(),2);
            if (x< -64 || x>63 || z< -64 || z>63)
                level.setBlock(pos,Blocks.WOOL.pick(DyeColor.GREEN).defaultBlockState(),2);
        }
        for (int a=0;a<WORDS;a++) for (int b=0;b<WIDTH;b++)
            level.setBlock(at(a,b),wool((expected(a)&(0x8000>>b))==0),2);
        level.setBlock(ONE,wool(true),2);
        level.setBlock(ZERO,wool(false),2);
    }

    private static void check(ServerLevel level,BitSet written) {
        for (int a=0;a<WORDS;a++) {
            int value=0;
            for (int b=0;b<WIDTH;b++) {
                var pos=at(a,b);
                var actual=level.getBlockState(pos);
                if (actual!=wool(true) && actual!=wool(false)) throw new AssertionError("État imprévu "+pos+" "+actual);
                boolean bit=(actual==wool(true))==written.get(a*WIDTH+b);
                value=value<<1 | (bit?1:0);
            }
            if (value!=expected(a)) throw new AssertionError("Adresse "+a+" · attendu "+expected(a)+" · obtenu "+value);
        }
        for (int x=-66;x<=65;x++) for (int z=-66;z<=65;z++) {
            var p=new BlockPos(x,91,z);
            if (!level.getBlockState(p.below()).is(Blocks.SMOOTH_STONE) || !level.getBlockState(p.above()).isAir())
                throw new AssertionError("Support ou voisin modifié "+p);
            if (x>=-64 && x<=63 && z>=-64 && z<=63) continue;
            var expected=p.equals(ONE)?wool(true):p.equals(ZERO)?wool(false):Blocks.WOOL.pick(DyeColor.GREEN).defaultBlockState();
            if (level.getBlockState(p)!=expected) throw new AssertionError("Témoin modifié "+p);
        }
    }

    private record Checkpoint(UUID id,BitSet written) {}

    private static Checkpoint checkpoint(RomAccess access,ServerLevel level) {
        var archive=new RomArchive(level,access.owner());
        var ids=archive.list();
        require(ids.size()==1,"nombre d’opérations "+ids.size());
        var id=ids.getFirst();
        var data=archive.read(id);
        require(data.memory().equals(memory()) && data.image().equals(program()),"profil ou positions altérés");
        for (int i=0;i<CELLS;i++) {
            var original=wool((expected(i/16)&(0x8000>>(i%16)))==0);
            if (data.before().get(i)!=original) throw new AssertionError("Sauvegarde initiale erronée au bit "+i);
        }
        var state=archive.progress(id);
        require(state.pending().isEmpty(),"intentions non résolues");
        var written=state.written();
        check(level,written);
        return new Checkpoint(id,written);
    }

    private static void restored(RomAccess access,ServerLevel level,UUID id) {
        var state=checkpoint(access,level);
        require(state.id().equals(id) && state.written().isEmpty(),"annulation incomplète");
        var journal=new RomArchive(level,access.owner()).progress(id);
        require(journal.complete() && journal.restoring(),"journal non terminé");
    }

    private static void confirm(RomAccess access,Phase phase) {
        var view=RomWriter.view(access);
        require(view.phase()==phase && view.changes()==CELLS && view.rows().size()==CELLS && view.token()!=0,
                "aperçu global manquant "+view.phase()+" "+view.changes());
        for (int i=0;i<CELLS;i++) {
            var row=view.rows().get(i);
            if (row.address()!=i/16 || row.bit()!=i%16 || !at(i/16,i%16).equals(Objects.requireNonNull(row.pos())))
                throw new AssertionError("Aperçu décalé à "+i);
        }
        RomWriter.session(access).confirm(view.token());
    }

    private static void travel(TestServerContext server,RomAccess access,Phase destination,int threshold) {
        int ticks=server.waitFor(s -> {
            var v=RomWriter.view(access);
            if (v.phase()==destination && v.done()>=threshold) return true;
            if (v.phase()==Phase.STOPPED || v.phase()==Phase.IDLE || v.token()!=0)
                throw new AssertionError("ROM 1024 · "+v.phase()+" "+v.issue()+" "+v.next()+" après "+v.done());
            var target=v.next();
            if (target!=null) {
                var player=s.getPlayerList().getPlayers().getFirst();
                if (player.blockPosition().getX()!=target.getX() || player.blockPosition().getZ()!=target.getZ()
                        || player.blockPosition().getY()!=92)
                    player.teleportTo(target.getX()+.5,92,target.getZ()+.5);
            }
            return false;
        },50_000);
        LogUtils.getLogger().info("ROM 1024 · {} après {} ticks",destination,ticks);
    }
}
