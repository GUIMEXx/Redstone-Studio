package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.RomArchive.Data;
import fr.guimex.redstoneengineering.builder.RomArchive.Progress;
import fr.guimex.redstoneengineering.lab.Assembler;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class RomArchiveTest {
    private static final @NonNull BlockPos O = new BlockPos(-5, 90, 8);
    private static final String DIM = "minecraft:overworld";
    private static final UUID OWNER = UUID.randomUUID();

    @BeforeAll static void vanillaStates() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static void storage(@NonNull Executable action) {
        assertEquals("storage", assertThrows(IllegalArgumentException.class, action).getMessage());
    }

    private static BitSet bits(int... indices) {
        var bits = new BitSet();
        for (int i : indices) bits.set(i);
        return bits;
    }

    private static Data sample() {
        var grid = new RomGrid(O, O.north(), O.east(2), 4, 4, true, true);
        var one = Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.DELAY, 3);
        var zero = Blocks.REPEATER.defaultBlockState();
        var memory = new RomMemory("ROM B", grid, O.west(), O.east(), one, zero);
        var image = new Assembler.Image(4, List.<Assembler.Word>of(new Assembler.Word(0, "1011", 3)));
        var supports = new ArrayList<>(Collections.<String>nCopies(4, Blocks.STONE.defaultBlockState().toString()));
        supports.set(3, Blocks.SMOOTH_STONE.defaultBlockState().toString());
        var before = new ArrayList<>(List.<BlockState>of(zero, zero, Blocks.AIR.defaultBlockState(), one));
        var data = new Data(UUID.randomUUID(), memory, image, before, supports);
        before.clear();
        supports.clear();
        return data;
    }

    private static RomArchive journal(Path root) { return new RomArchive(root, DIM, OWNER); }

    @Test void pageAfterRestartSeparatesInterruptedWorkAndRejectsStaleTicket(@TempDir Path root) {
        var book = journal(root);
        var a = sample();
        var b = sample();
        book.create(a);
        var finished = new Progress(bits(0,2), bits(), true);
        book.update(a.id(), finished);
        book.create(b);
        book.update(b.id(), new Progress(bits(), bits(2), false));
        var reopened = journal(root);
        var latest = reopened.page(null, true, false);
        assertEquals(2, latest.usage().occupied());
        assertEquals(b, latest.selection().data());
        assertNull(latest.ticket());
        var older = reopened.page(b.id(), true, false);
        assertEquals(a, older.selection().data());
        assertNotNull(older.ticket());
        assertNotNull(reopened.page(a.id(), false, true).ticket());
        book.update(a.id(), finished);
        storage(() -> reopened.shelve(older.ticket()));
        assertEquals(List.of(b.id(), a.id()), journal(root).list());
    }

    @Test void mirrorAirNeedsExplicitChoiceAndKeepsItsPhysicalState(@TempDir Path root) {
        var grid=new RomGrid(O,O.above(2),O.south(2),1,2,false,false,new MirrorLayout(Direction.WEST,16,8,false));
        var one=Blocks.REPEATER.defaultBlockState();
        var zero=Blocks.STONE.defaultBlockState();
        var air=Blocks.AIR.defaultBlockState();
        var old=new RomMemory("ROM",grid,O.north(),O.south(),one,zero);
        assertEquals('?',RomMemory.decode(old.encode()).logical(0,0,air));
        assertThrows(IllegalArgumentException.class,()->RomMemory.decode(old.encode()+"|air=x"));
        for (char value:new char[]{'0','1'}) {
            var m=new RomMemory("ROM",grid,O.north(),O.south(),one,zero,value);
            assertEquals(m,RomMemory.decode(m.encode()));
            assertEquals(value,m.logical(0,0,air));
            assertEquals('0',m.logical(0,0,zero));
            assertEquals('?',m.logical(0,0,Blocks.DIRT.defaultBlockState()));
            var image=Assembler.assemble("1\nCLR 0\nSET 1","CLR\nSET");
            var id=UUID.randomUUID();
            var data=new Data(id,m,image,List.<BlockState>of(air,air),List.of("stone","stone"));
            journal(root).create(data);
            int changed=value=='0'?1:0;
            journal(root).update(id,new Progress(bits(changed),bits(),true));
            assertEquals(data,journal(root).read(id));
            assertEquals(bits(changed),journal(root).progress(id).written());
        }
    }

    @Test void snapshotDistinguishesUnseenFromUnknown() {
        var issues=new java.util.HashMap<Integer,String>();
        issues.put(1,"minecraft:air");
        var result=new RomReader.Result(List.of("0?","?1"),3,2,2,issues);
        issues.clear();
        assertEquals(1,result.unread());
        assertEquals(1,result.anomalies());
        assertFalse(result.unread(1));
        assertTrue(result.unread(2));
        assertFalse(result.unread(3));
        assertEquals("minecraft:air",result.issue(1));
    }

    @Test void mirroredOriginalKeepsOppositeFacingOnReload(@TempDir Path root) {
        var grid=new RomGrid(O,O.above(2),O.south(2),1,2,false,false,new MirrorLayout(Direction.WEST,16,8,false));
        var east=Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING,Direction.EAST)
                .setValue(RepeaterBlock.DELAY,3);
        var west=east.setValue(RepeaterBlock.FACING,Direction.WEST);
        var memory=new RomMemory("Miroir",grid,O.north(),O.south(),east,Blocks.STONE.defaultBlockState());
        var image=Assembler.assemble("1\nCLR 0","CLR\nCLR");
        var supports=List.<String>of("stone","stone");
        var id=UUID.randomUUID();
        var data=new Data(id,memory,image,List.of(east,west),supports);
        journal(root).create(data);
        var progress=new Progress(bits(0,1),bits(),true);
        journal(root).update(id,progress);
        assertEquals(data,journal(root).read(id));
        assertEquals(progress,journal(root).progress(id));
        storage(()->new Data(id,memory,image,List.of(east,east),supports));
        storage(()->new Data(id,memory,image,List.<BlockState>of(east,Blocks.AIR.defaultBlockState()),supports));
        storage(()->new Data(id,memory,image,List.of(east,west.setValue(RepeaterBlock.POWERED,true)),supports));
    }

    private static Path operation(RomArchive book, UUID id) throws IOException {
        try (var dirs = Files.list(book.directory())) {
            return dirs.filter(p -> p.getFileName().toString().endsWith(id.toString())).findFirst().orElseThrow();
        }
    }

    @Test void durableIntentsSurviveRestartAndAnInterruptedUndo(@TempDir Path root) throws IOException {
        var book = journal(root);
        var a = sample();
        var b = sample();
        book.create(a);
        var file = operation(book, a.id()).resolve("initial.bin");
        byte[] initial = Files.readAllBytes(file);
        assertEquals(new Progress(bits(), bits(), false), book.progress(a.id()));
        book.create(b);
        assertEquals(List.of(b.id(), a.id()), book.list());
        var written = bits(0);
        var pending = bits(2);
        var mark = new Progress(written, pending, false);
        written.clear();
        pending.clear();
        mark.written().clear();
        mark.pending().clear();
        book.update(a.id(), mark);
        var reopened = journal(root);
        assertEquals(new Progress(bits(0), bits(2), false), reopened.progress(a.id()));
        assertEquals(a, reopened.read(a.id()));
        assertEquals(4, a.before().size());
        assertEquals(4, a.supports().size());
        assertEquals(List.of(b.id(), a.id()), reopened.list());
        assertTrue(reopened.progress(b.id()).written().isEmpty());
        reopened.update(a.id(), new Progress(bits(0, 2), bits(), true));
        var undo = new Progress(bits(0, 2), bits(0), false, true);
        reopened.update(a.id(), undo);
        assertEquals(undo, journal(root).progress(a.id()));
        reopened.update(a.id(), new Progress(bits(), bits(), true, true));
        assertEquals(new Progress(bits(), bits(), true, true), journal(root).progress(a.id()));
        assertArrayEquals(initial, Files.readAllBytes(file));
        assertTrue(new RomArchive(root, DIM, UUID.randomUUID()).list().isEmpty());
        assertTrue(new RomArchive(root, "minecraft:the_nether", OWNER).list().isEmpty());
        assertTrue(journal(Files.createDirectory(root.resolve("autre"))).list().isEmpty());
    }

    @Test void refusesUnchangedUnusedAndForeignCells(@TempDir Path root) {
        var data = sample();
        var book = journal(root);
        book.create(data);
        storage(() -> book.create(data));
        storage(() -> book.update(data.id(), new Progress(bits(1), bits(), false)));
        storage(() -> book.update(data.id(), new Progress(bits(), bits(3), false)));
        storage(() -> book.update(data.id(), new Progress(bits(4), bits(), false)));
        storage(() -> book.update(data.id(), new Progress(bits(0), bits(), true)));
        storage(() -> book.update(data.id(), new Progress(bits(0, 2), bits(), true, true)));
        storage(() -> book.update(UUID.randomUUID(), new Progress(bits(0), bits(), false)));
        storage(() -> new Progress(bits(), bits(0), true));
        storage(() -> new Progress(bits(65536), bits(), false));
        storage(() -> new Data(data.id(), data.memory(), data.image(), List.of(), data.supports()));
        storage(() -> new Data(data.id(), data.memory(), data.image(), data.before(), List.of()));
        storage(() -> new Data(data.id(), data.memory(), data.image(), data.before(), Collections.nCopies(4, "\n")));
        storage(() -> new Data(data.id(), data.memory(), data.image(), data.before(), Collections.nCopies(4, "x".repeat(513))));
        storage(() -> new Data(data.id(), data.memory(), data.image(),
                Collections.<BlockState>nCopies(4, Blocks.CHEST.defaultBlockState()), data.supports()));
        assertEquals(new Progress(bits(), bits(), false), book.progress(data.id()));
    }

    @Test void refusesChangedRevisionEvenAfterReturningToTheSameBits(@TempDir Path root) {
        var book = journal(root);
        var data = sample();
        book.create(data);
        var old = journal(root);
        var mark = old.progress(data.id());
        old.read(data.id());
        book.update(data.id(), new Progress(bits(), bits(2), false));
        book.update(data.id(), mark);
        storage(() -> old.update(data.id(), new Progress(bits(2), bits(), false)));
        assertEquals(mark, journal(root).progress(data.id()));
    }

    @Test void refusesSwappedProgressAndCorruptOriginalWithoutOverwriting(@TempDir Path root) throws IOException {
        var book = journal(root);
        var a = sample();
        var b = sample();
        book.create(a);
        book.create(b);
        var wrong = Files.readAllBytes(operation(book, b.id()).resolve("progress.bin"));
        var progress = operation(book, a.id()).resolve("progress.bin");
        Files.write(progress, wrong);
        storage(() -> book.progress(a.id()));
        storage(() -> book.update(a.id(), new Progress(bits(0), bits(), false)));
        assertArrayEquals(wrong, Files.readAllBytes(progress));
        var original = operation(book, b.id()).resolve("initial.bin");
        byte[] bytes = Files.readAllBytes(original);
        bytes[bytes.length / 2] ^= 1;
        Files.write(original, bytes);
        storage(() -> journal(root).read(b.id()));
        storage(() -> journal(root).progress(b.id()));
        assertArrayEquals(bytes, Files.readAllBytes(original));
        Files.write(original, new byte[4]);
        storage(() -> book.update(b.id(), new Progress(bits(), bits(), false)));
    }

    @Test void failedCreationDoesNotHideOlderHistory(@TempDir Path root) throws IOException {
        var book = journal(root);
        var data = sample();
        Files.writeString(book.directory(), "barrière");
        storage(() -> book.create(data));
        assertEquals("barrière", Files.readString(book.directory()));
        var other = journal(Files.createDirectory(root.resolve("ok")));
        other.create(data);
        Files.createDirectory(other.directory().resolve("pending-" + UUID.randomUUID()));
        assertEquals(List.of(data.id()), other.list());
        assertEquals(data, other.read(data.id()));
    }

    @Test void fullGridKeepsTheLastBitAndUsesASmallSeparateJournal(@TempDir Path root) throws IOException {
        var book = journal(root);
        var grid = new RomGrid(O, O.east(), O.south(), 256, 256, false, false);
        var memory = new RomMemory("XL", grid, O.west(), O.north(),
                Blocks.STONE.defaultBlockState(), Blocks.AIR.defaultBlockState());
        List<Assembler.Word> words = new ArrayList<>();
        for (int i = 0; i < 256; i++) words.add(new Assembler.Word(i, "1".repeat(256), i + 1));
        List<BlockState> before = Collections.nCopies(65536, memory.zero());
        var data = new Data(UUID.randomUUID(), memory, new Assembler.Image(256, words), before,
                Collections.<String>nCopies(65536, Blocks.GLASS.defaultBlockState().toString()));
        book.create(data);
        var done = new BitSet();
        done.set(0, 65536);
        var intent = new Progress(done, bits(65535), false, true);
        book.update(data.id(), intent);
        assertEquals(intent, journal(root).progress(data.id()));
        assertEquals(data, journal(root).read(data.id()));
        var path = operation(book, data.id());
        assertTrue(Files.size(path.resolve("progress.bin")) <= 17 * 1024);
        assertTrue(Files.size(path.resolve("initial.bin")) < 300 * 1024);
    }
}
