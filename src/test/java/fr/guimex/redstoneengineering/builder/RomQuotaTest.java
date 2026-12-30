package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.RomArchive.Data;
import fr.guimex.redstoneengineering.builder.RomArchive.Progress;
import fr.guimex.redstoneengineering.lab.Assembler;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class RomQuotaTest {
    private static final long BUDGET=128L<<20;
    private static final long JOURNALS=2L*(17<<10);
    private static final long SMALL=JOURNALS+4096;

    @BeforeAll static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Data sample() {
        var o=new BlockPos(-2,91,5);
        var memory=new RomMemory("Quota",new RomGrid(o,o.east(),o.south(),1,1,false,false),
                o.west(),o.east(),Blocks.GLASS.defaultBlockState(),Blocks.STONE.defaultBlockState());
        return new Data(UUID.randomUUID(),memory,Assembler.assemble("1\nSET 1","SET"),
                List.<BlockState>of(memory.zero()),List.of("stone"));
    }

    private static Progress written() {
        var set=new BitSet();
        set.set(0);
        return new Progress(set,new BitSet(),true);
    }

    private static void refuses(String reason,@NonNull Executable action) {
        assertEquals(reason,assertThrows(IllegalArgumentException.class,action).getMessage());
    }

    @Test void previousSkipsRestoredWithoutLosingAccessInHistory(@TempDir Path root) {
        var book=new RomArchive(root);
        var a=sample();
        var b=sample();
        assertTrue(book.previous(null,true).isEmpty());
        book.create(a);
        book.update(a.id(),written());
        book.create(b);
        var restored=new Progress(new BitSet(),new BitSet(),true,true);
        book.update(b.id(),restored);
        assertEquals(b,book.previous(null,true).orElseThrow().data());
        assertEquals(a,book.previous(null,false).orElseThrow().data());
        assertEquals(b,book.previous(a.id(),true).orElseThrow().data());
        assertEquals(a,book.previous(b.id(),true).orElseThrow().data());
        book.update(a.id(),restored);
        assertTrue(new RomArchive(root).previous(a.id(),false).isEmpty());
        assertEquals(b,book.previous(a.id(),true).orElseThrow().data());
    }

    private static Path pending(RomArchive book,int i) throws IOException {
        return Files.createDirectory(book.directory().resolve("pending-"+new UUID(0,i)));
    }

    private static Path folder(RomArchive book,UUID id) throws IOException {
        try(var entries=Files.list(book.directory())) {
            return entries.filter(p->p.getFileName().toString().endsWith("-"+id)).findFirst().orElseThrow();
        }
    }

    private static void sparse(Path path,long bytes) throws IOException {
        // Une seule écriture dans le monde temporaire, sans allouer un tableau de 128 Mio.
        try (var file=FileChannel.open(path,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE,
                StandardOpenOption.SPARSE)) {
            file.write(ByteBuffer.wrap(new byte[]{1}),bytes-1);
        }
        assertEquals(bytes,Files.size(path));
    }

    @Test void pendingCountsBeforeAdmissionAndOldEntriesRemainRecoverable(@TempDir Path root) throws IOException {
        var book=new RomArchive(root);
        var a=sample();
        var b=sample();
        var refused=sample();
        assertEquals(1024,book.usage().slotsLeft());
        assertEquals(BUDGET,book.usage().bytesLeft());
        assertFalse(Files.exists(book.directory()));
        book.create(a);
        book.update(a.id(),written());
        for(int i=1;i<=1022;i++) pending(book,i);
        var almost=book.usage();
        assertEquals(1023,almost.occupied());
        assertEquals(1022,almost.pending());
        assertEquals(1,almost.slotsLeft());
        book.create(b);
        var full=book.usage();
        assertEquals(1024,full.occupied());
        assertEquals(0,full.slotsLeft());
        refuses("quota",()->book.create(refused));
        assertEquals(full,book.usage());
        assertFalse(Files.exists(book.directory().resolve("pending-"+refused.id())));
        assertEquals(List.of(b.id(),a.id()),book.list());

        // Historique issu d'une ancienne version qui a laissé entrer un dossier de trop.
        var stranded=pending(book,1023);
        var restarted=new RomArchive(root);
        assertEquals(1025,restarted.usage().occupied());
        assertEquals(0,restarted.usage().slotsLeft());
        assertEquals(a,restarted.read(a.id()));
        assertEquals(written(),restarted.progress(a.id()));
        var restored=new Progress(new BitSet(),new BitSet(),true,true);
        restarted.update(a.id(),restored);
        assertEquals(restored,new RomArchive(root).progress(a.id()));
        refuses("quota",()->restarted.create(refused));
        restarted.shelve(restarted.ticket(a.id()));
        assertEquals(1024,restarted.usage().occupied());
        refuses("quota",()->restarted.create(refused));
        restarted.update(b.id(),written());
        restarted.shelve(restarted.ticket(b.id()));
        assertEquals(1,restarted.usage().slotsLeft());
        restarted.create(refused);
        assertEquals(refused,new RomArchive(root).read(refused.id()));
        assertTrue(Files.isDirectory(stranded));
    }

    @Test void rescueScanIsBoundedEvenIfEveryDirectoryIsPending(@TempDir Path root) throws IOException {
        var book=new RomArchive(root);
        Files.createDirectory(book.directory());
        for(int i=1;i<=2048;i++) pending(book,i);
        assertEquals(2048,book.usage().pending());
        assertTrue(book.list().isEmpty());
        pending(book,2049);
        refuses("storage",book::usage);
        refuses("storage",book::list);
    }

    @Test void admissionReservesBothJournalsAndPreservesHistoryOverBudget(@TempDir Path root) throws IOException {
        var book=new RomArchive(root);
        var first=sample();
        var last=sample();
        var rejected=sample();
        book.create(first);
        assertEquals(SMALL,book.usage().used());
        // Répartir le poids entre huit préparations interrompues, chacune sous 16 Mio.
        long payload=BUDGET-2*SMALL-8*JOURNALS;
        for(int i=0;i<8;i++) sparse(pending(book,i).resolve("initial.bin"),payload/8);
        assertEquals(SMALL,book.usage().bytesLeft());
        book.create(last);
        assertEquals(BUDGET,book.usage().used());
        assertEquals(0,book.usage().bytesLeft());
        assertTrue(book.usage().slotsLeft()>0);
        refuses("quota",()->book.create(rejected));
        assertEquals(10,book.usage().occupied());
        pending(book,8);
        var reopened=new RomArchive(root);
        assertEquals(0,reopened.usage().bytesLeft());
        assertEquals(List.of(last.id(),first.id()),reopened.list());
        assertEquals(first,reopened.read(first.id()));
        reopened.update(first.id(),written());
        assertEquals(written(),reopened.progress(first.id()));
        refuses("quota",()->reopened.create(rejected));
        assertFalse(Files.exists(book.directory().resolve("pending-"+rejected.id())));
    }

    @Test void oneByteShortFailsBeforeStagingDespiteFreeSlots(@TempDir Path root) throws IOException {
        var book=new RomArchive(root);
        Files.createDirectory(book.directory());
        long payload=BUDGET-SMALL-8*JOURNALS;
        for(int i=0;i<8;i++) sparse(pending(book,i).resolve("initial.bin"),payload/8+(i==0?1:0));
        var before=book.usage();
        assertEquals(SMALL-1,before.bytesLeft());
        var data=sample();
        refuses("quota",()->book.create(data));
        assertEquals(before,book.usage());
        assertFalse(Files.exists(book.directory().resolve("pending-"+data.id())));
    }

    @Test void shelvingPreservesBothFilesAndCannotBeReplayedOrRedirected(@TempDir Path root) throws IOException {
        var book=new RomArchive(root);
        var data=sample();
        book.create(data);
        book.update(data.id(),written());
        var folder=folder(book,data.id());
        var initial=Files.readAllBytes(folder.resolve("initial.bin"));
        var progress=Files.readAllBytes(folder.resolve("progress.bin"));
        var ticket=book.ticket(data.id());
        assertEquals(data,book.read(data.id()));
        new RomArchive(root).shelve(ticket);
        assertFalse(Files.exists(folder));
        assertEquals(0,new RomArchive(root).usage().occupied());
        assertEquals(BUDGET,new RomArchive(root).usage().bytesLeft());
        refuses("storage",()->book.shelve(ticket));
        refuses("storage",()->book.read(data.id()));
        refuses("storage",()->book.progress(data.id()));
        try(var paths=Files.walk(root)) {
            var copies=paths.filter(p->p.getFileName().toString().equals("initial.bin")).toList();
            assertEquals(1,copies.size());
            var copy=copies.getFirst();
            assertEquals(book.directory().resolveSibling(book.directory().getFileName()+"-shelved")
                    .resolve(folder.getFileName()).resolve("initial.bin"),copy);
            assertArrayEquals(initial,Files.readAllBytes(copy));
            assertArrayEquals(progress,Files.readAllBytes(copy.resolveSibling("progress.bin")));
        }
    }

    @Test void existingDestinationAndAnotherOwnerCannotReceiveTheMove(@TempDir Path root) throws IOException {
        var source=new RomArchive(root);
        var other=new RomArchive(root,"minecraft:overworld",UUID.randomUUID());
        var data=sample();
        for(var book:List.of(source,other)) {
            book.create(data);
            book.update(data.id(),written());
        }
        var ticket=source.ticket(data.id());
        refuses("storage",()->other.shelve(ticket));
        var path=folder(source,data.id());
        var destination=Files.createDirectories(source.directory()
                .resolveSibling(source.directory().getFileName()+"-shelved").resolve(path.getFileName()));
        var sentinel=Files.writeString(destination.resolve("initial.bin"),"à conserver");
        refuses("storage",()->new RomArchive(root).shelve(ticket));
        assertEquals("à conserver",Files.readString(sentinel));
        assertEquals(data,new RomArchive(root).read(data.id()));
        assertEquals(data,other.read(data.id()));
    }

    @Test void incompletePendingAndRestoringJobsRemainInPlace(@TempDir Path root) {
        var book=new RomArchive(root);
        var data=sample();
        book.create(data);
        refuses("storage",()->book.ticket(data.id()));
        for(var state:List.of(new Progress(new BitSet(),written().written(),false),
                new Progress(written().written(),new BitSet(),false,true),
                new Progress(written().written(),written().written(),false,true))) {
            book.update(data.id(),state);
            refuses("storage",()->book.ticket(data.id()));
            assertEquals(state,new RomArchive(root).progress(data.id()));
        }
        assertEquals(List.of(data.id()),book.list());
    }

    @Test void staleConfirmationFailsEvenAfterTheSameProgressReturns(@TempDir Path root) {
        var first=new RomArchive(root);
        var data=sample();
        first.create(data);
        first.update(data.id(),written());
        var stale=first.ticket(data.id());
        var second=new RomArchive(root);
        second.update(data.id(),new Progress(written().written(),new BitSet(),false,true));
        refuses("storage",()->first.shelve(stale));
        second.update(data.id(),written());
        refuses("storage",()->first.shelve(stale));
        assertEquals(written(),new RomArchive(root).progress(data.id()));
        assertEquals(data,new RomArchive(root).read(data.id()));
    }

    @Test void extraFileOrCorruptJournalStopsTheMove(@TempDir Path root) throws IOException {
        var book=new RomArchive(root);
        var a=sample();
        var b=sample();
        book.create(a);
        book.update(a.id(),written());
        book.create(b);
        book.update(b.id(),written());
        var aTicket=book.ticket(a.id());
        var bTicket=book.ticket(b.id());
        var aFolder=folder(book,a.id());
        var bFolder=folder(book,b.id());
        var third=Files.writeString(aFolder.resolve("notes.txt"),"à conserver");
        refuses("storage",()->book.shelve(aTicket));
        assertEquals("à conserver",Files.readString(third));
        Files.writeString(bFolder.resolve("progress.bin"),"incomplet");
        refuses("storage",()->book.shelve(bTicket));
        assertTrue(Files.exists(bFolder.resolve("initial.bin")));
        assertEquals("incomplet",Files.readString(bFolder.resolve("progress.bin")));
    }
}
