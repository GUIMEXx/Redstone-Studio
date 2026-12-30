package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.builder.RomAccess;
import fr.guimex.redstoneengineering.builder.RomArchive;
import fr.guimex.redstoneengineering.builder.RomGrid;
import fr.guimex.redstoneengineering.builder.RomMemory;
import fr.guimex.redstoneengineering.builder.RomSafety;
import fr.guimex.redstoneengineering.builder.RomWriter;
import fr.guimex.redstoneengineering.builder.RomWriter.Phase;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.lab.Assembler;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Épreuves techniques sur le serveur intégré, distinctes du parcours souris de MemoryJourney. */
final class RomTransactionJourney {
    private static final @NonNull BlockPos CELL = new BlockPos(-8,91,0);
    private static final @NonNull BlockPos NEIGHBOR = new BlockPos(-8,91,-1);
    private static final Assembler.Image IMAGE = Assembler.assemble("1\nSET 1","SET");
    private final ClientGameTestContext game;
    private final TestServerContext server;
    private final RomMemory memory;
    private final RomAccess access;
    private final RomWriter writer;

    private RomTransactionJourney(ClientGameTestContext game, TestServerContext server) {
        this.game = game;
        this.server = server;
        memory = new RomMemory("Sécurité",new RomGrid(CELL,CELL,CELL,1,1,false,false),
                CELL.west(),CELL.east(),Blocks.WOOL.pick(DyeColor.BLUE).defaultBlockState(),Blocks.AIR.defaultBlockState());
        access = server.computeOnServer(s -> new RomAccess(s,s.getPlayerList().getPlayers().getFirst().getUUID(),
                Level.OVERWORLD,Permissions.revision()));
        writer = server.computeOnServer(_ -> RomWriter.session(access));
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError("ROM · " + reason);
    }

    private static void rejected(String code, Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException ex) {
            require(code.equals(ex.getMessage()),code + " attendu, reçu " + ex.getMessage());
            return;
        }
        throw new AssertionError("ROM · refus manquant " + code);
    }

    private RomWriter.View await(Phase expected) {
        for (int i = 0; i < 40; i++) {
            var view = RomWriter.view(access);
            if (view.phase() == expected) return view;
            if (view.phase() == Phase.STOPPED) break;
            game.waitTicks(2);
        }
        throw new AssertionError("ROM · " + expected + " attendu, reçu " + RomWriter.view(access));
    }

    private void stopped(String issue) {
        var result = await(Phase.STOPPED);
        require(issue.equals(result.issue()) && result.token() == 0,issue + " attendu, reçu " + result);
    }

    private void cell(BlockState expected) {
        server.runOnServer(s -> require(s.overworld().getBlockState(CELL) == expected,"case attendue " + expected));
    }

    private long preview(BooleanSupplier valid) {
        server.runOnServer(_ -> writer.prepare(memory,IMAGE,valid));
        var view = await(Phase.PREVIEW);
        require(view.token() != 0 && view.changes() == 1 && view.rows().size() == 1,"aperçu incomplet");
        cell(memory.zero());
        return view.token();
    }

    private void unsafeNeighbors() {
        server.runOnServer(s -> {
            var player = access.authorize(true);
            var level = s.overworld();
            String support = level.getBlockState(CELL.below()).toString();
            rejected("conflict",() -> RomSafety.check(player,memory.grid(),NEIGHBOR,memory.zero(),memory.one(),support));
            for (var block : List.of(Blocks.OBSERVER,Blocks.PISTON,Blocks.SAND,Blocks.WATER,Blocks.TORCH)) {
                level.setBlockAndUpdate(NEIGHBOR,block.defaultBlockState());
                try {
                    require(level.getBlockState(NEIGHBOR).is(block),"préparation " + block);
                    rejected("unsafe",() -> RomSafety.check(player,memory.grid(),CELL,memory.zero(),memory.one(),support));
                    require(level.getBlockState(NEIGHBOR).is(block),"voisin modifié " + block);
                    require(level.getBlockState(CELL).isAir(),"écriture avec voisin dangereux");
                } finally {
                    level.setBlockAndUpdate(NEIGHBOR,Objects.requireNonNull(memory.zero()));
                }
            }
        });
        game.waitTicks(10);
        server.runOnServer(s -> s.overworld().setBlockAndUpdate(CELL,Blocks.STONE.defaultBlockState()));
        server.runOnServer(_ -> writer.prepare(memory,IMAGE,() -> true));
        stopped("conflict");
        cell(Blocks.STONE.defaultBlockState());
        server.runOnServer(s -> s.overworld().setBlockAndUpdate(CELL,Objects.requireNonNull(memory.zero())));
    }

    private void freshness() {
        var valid = new AtomicBoolean(true);
        long changed = preview(valid::get);
        server.runOnServer(_ -> {
            valid.set(false);
            writer.confirm(changed);
        });
        stopped("changed");
        long old = preview(() -> true);
        server.runOnServer(s -> {
            // Le contexte Fabric ne propose pas d'avancer directement l'horloge du serveur.
            // Simuler uniquement la date limite passée et exercer la vraie confirmation.
            try {
                var deadline = RomWriter.class.getDeclaredField("deadline");
                deadline.setAccessible(true);
                require(deadline.getInt(writer) > s.getTickCount(),"échéance initiale");
                deadline.setInt(writer,s.getTickCount() - 1);
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
            writer.confirm(old);
        });
        stopped("expired");
        long example = preview(() -> true);
        server.runOnServer(s -> {
            s.overworld().setBlockAndUpdate(Objects.requireNonNull(memory.onePos()),Blocks.STONE.defaultBlockState());
            writer.confirm(example);
        });
        stopped("rom.state");
        server.runOnServer(s -> s.overworld().setBlockAndUpdate(Objects.requireNonNull(memory.onePos()),Objects.requireNonNull(memory.one())));
        long token = preview(() -> true);
        server.runOnServer(s -> {
            writer.confirm(old);
            require(RomWriter.view(access).token() == token,"ancien jeton accepté");
            s.overworld().setBlockAndUpdate(CELL.below(),Blocks.STONE.defaultBlockState());
            writer.confirm(token);
        });
        stopped("support");
        cell(memory.zero());
        server.runOnServer(s -> {
            require(writer.mutations().isEmpty(),"mutation après changement de support");
            s.overworld().setBlockAndUpdate(CELL.below(),Blocks.SMOOTH_STONE.defaultBlockState());
        });
    }

    private void concurrentUndo() {
        long token = preview(() -> true);
        var id = server.computeOnServer(s -> {
            var archive = new RomArchive(s.overworld(),access.owner());
            var previous = archive.list();
            writer.confirm(token);
            writer.confirm(token);
            var ids = archive.list();
            require(ids.size() == previous.size() + 1,"archive dupliquée ou absente");
            var created = ids.getFirst();
            require(!previous.contains(created),"nouvelle opération introuvable");
            var data = archive.read(created);
            require(data.image().equals(IMAGE) && data.memory().equals(memory)
                    && data.before().equals(List.of(memory.zero())),"sauvegarde illisible avant pose");
            require(s.overworld().getBlockState(CELL).isAir(),"pose avant le premier lot");
            return created;
        });
        await(Phase.DONE);
        cell(memory.one());
        server.runOnServer(s -> {
            writer.confirm(token);
            require(writer.mutations().equals(List.of(CELL)),"rejeu de la pose");
            var status = new RomArchive(s.overworld(),access.owner()).progress(id);
            require(status.complete() && status.pending().isEmpty() && status.written().cardinality() == 1,
                    "journal d’écriture");
            writer.undo();
            long restore = RomWriter.view(access).token();
            require(restore != 0 && restore != token,"jeton de restauration");
            writer.confirm(token);
            require(RomWriter.view(access).phase() == Phase.RESTORE_PREVIEW,"rejeu pendant l’annulation");
            s.overworld().setBlockAndUpdate(CELL,Blocks.STONE.defaultBlockState());
            writer.confirm(restore);
        });
        stopped("conflict");
        cell(Blocks.STONE.defaultBlockState());
        server.runOnServer(s -> {
            require(writer.mutations().equals(List.of(CELL)),"écrasement concurrent");
            // Le tiers remet lui-même l'état attendu avant une nouvelle demande d'annulation.
            s.overworld().setBlockAndUpdate(CELL,Objects.requireNonNull(memory.one()));
            writer.undo();
            require(RomWriter.view(access).phase() == Phase.RESTORE_PREVIEW,"nouvel aperçu manquant");
            writer.confirm(RomWriter.view(access).token());
        });
        await(Phase.RESTORED);
        cell(memory.zero());
        server.runOnServer(s -> {
            var status = new RomArchive(s.overworld(),access.owner()).progress(id);
            require(status.complete() && status.written().isEmpty() && status.pending().isEmpty(),"journal restauré");
            require(writer.mutations().equals(List.of(CELL,CELL)),"mutations hors cible");
            // Coupure juste après le dernier retrait, avant que la vérification soit consignée.
            var book = new RomArchive(s.overworld(),access.owner());
            book.update(id,new RomArchive.Progress(new java.util.BitSet(),new java.util.BitSet(),false,true));
            // Les scénarios précédents ont pu conserver d’autres opérations interrompues.
            int remaining=book.list().size();
            do {
                writer.historyPrevious();
            } while (!Objects.requireNonNull(id).equals(Objects.requireNonNull(RomWriter.history(access)).operation()) && --remaining>0);
            require(id.equals(Objects.requireNonNull(RomWriter.history(access)).operation()),"journal du test introuvable");
            require(RomWriter.view(access).resumable(),"vérification finale non récupérable");
            var selected=RomWriter.view(access);
            writer.previous();
            var other=RomWriter.view(access);
            require(other.phase()==Phase.STOPPED && !id.equals(other.operation()),"deux suspensions attendues");
            rejected("changed",()->writer.resume(selected));
            rejected("changed",()->writer.undo(selected));
            require(writer.mutations().isEmpty() && RomWriter.view(access)==other,"modification de la mauvaise opération");
            writer.previous();
            require(id.equals(RomWriter.view(access).operation()),"reprise du mauvais journal");
            writer.resume(RomWriter.view(access));
            require(RomWriter.view(access).phase()==Phase.VERIFY,"reprise sans relecture");
        });
        await(Phase.RESTORED);
        server.runOnServer(s -> {
            require(writer.mutations().isEmpty(),"mutation pendant la reprise de vérification");
            require(new RomArchive(s.overworld(),access.owner()).progress(id).complete(),"archive non close");
        });
    }

    private void revoked() {
        long token = preview(() -> true);
        server.runOnServer(_ -> {
            Permissions.toggle(Permissions.Right.BULK);
            try {
                rejected("rights",() -> RomWriter.session(access));
            } finally {
                Permissions.toggle(Permissions.Right.BULK);
            }
            writer.confirm(token);
        });
        stopped("rights");
        cell(memory.zero());
        game.waitTicks(5);
        server.runOnServer(_ -> rejected("rights",() -> RomWriter.session(access)));
    }

    private void dimension() {
        long token = preview(() -> true);
        server.runCommand("execute in minecraft:the_nether run tp @a 0 170 0");
        game.waitFor(c -> c.level != null && requireNonNull(c.level).dimension() == Level.NETHER && c.gui.screen() == null);
        server.runOnServer(_ -> {
            writer.confirm(token);
            rejected("rights",() -> RomWriter.session(access));
        });
        stopped("rights");
    }

    static void run(ClientGameTestContext game, TestServerContext server) {
        int initial = Permissions.selected();
        String location = server.computeOnServer(s -> {
            var p = s.getPlayerList().getPlayers().getFirst();
            return p.getX() + " " + p.getY() + " " + p.getZ() + " " + p.getYRot() + " " + p.getXRot();
        });
        try {
            server.runCommand("fill -12 90 -4 -4 90 4 minecraft:smooth_stone");
            server.runCommand("fill -12 91 -4 -4 95 4 minecraft:air");
            server.runCommand("setblock -9 91 0 minecraft:blue_wool");
            server.runCommand("tp @a -7.5 91 1.5 180 65");
            game.waitTicks(10);
            var test = new RomTransactionJourney(game,server);
            test.unsafeNeighbors();
            test.freshness();
            test.concurrentUndo();
            test.revoked();
            new RomTransactionJourney(game,server).dimension();
        } finally {
            server.runCommand("execute in minecraft:overworld run tp @a " + location);
            game.waitFor(c -> c.level != null && requireNonNull(c.level).dimension() == Level.OVERWORLD && c.gui.screen() == null);
            if (Permissions.selected() != initial) Permissions.privateWorld(initial);
            game.waitTicks(8);
        }
        server.runOnServer(s -> require(s.overworld().getBlockState(CELL).isAir(),"pose après changement de dimension"));
        require(Permissions.selected() == initial,"droits non restaurés");
        LogUtils.getLogger().info("ROM technique · voisins, état, source, délai simulé, exemple, support, rejeu, archive, conflit, révocation, dimension");
    }
}
