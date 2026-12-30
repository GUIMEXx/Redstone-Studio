package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.RomArchive.Data;
import fr.guimex.redstoneengineering.builder.RomArchive.Progress;
import fr.guimex.redstoneengineering.lab.Assembler;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class RomHistoryLoadTest {
    private static final int COUNT=1024;
    private static final int WIDTH=16;

    @BeforeAll static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private record Stamp(boolean directory,FileTime modified,String sha256) {}

    /** Seuls les temps de modification sont comparés, une lecture pouvant changer la date d'accès. */
    private static Map<Path,Stamp> snapshot(Path world) throws IOException,NoSuchAlgorithmException {
        var digest=MessageDigest.getInstance("SHA-256");
        var entries=new TreeMap<Path,Stamp>();
        try(var paths=Files.walk(world)) {
            for(var path:paths.toList()) {
                var attrs=java.util.Objects.requireNonNull(Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS));
                assertTrue(attrs.isDirectory() || attrs.isRegularFile(),path::toString);
                String hash=attrs.isDirectory()?"":HexFormat.of().formatHex(digest.digest(Files.readAllBytes(path)));
                entries.put(world.relativize(path),new Stamp(attrs.isDirectory(),attrs.lastModifiedTime(),hash));
            }
        }
        return entries;
    }

    @Test void fullHistoryOfRestoredOperationsIsReadOnly(@TempDir Path root)
            throws IOException,NoSuchAlgorithmException {
        var world=Files.createDirectory(root.resolve("world"));
        var directory=Files.createDirectory(new RomArchive(world).directory());
        var origin=new BlockPos(0,91,0);
        var memory=new RomMemory("Historique",new RomGrid(origin,origin.east(),origin.south(),WIDTH,1,false,false),
                origin.west(),origin.north(),Blocks.GLASS.defaultBlockState(),Blocks.STONE.defaultBlockState());
        var image=Assembler.assemble("16\nSET 1111111111111111","SET");
        var before=Collections.<BlockState>nCopies(WIDTH,memory.zero());
        var supports=Collections.<String>nCopies(WIDTH,Blocks.STONE.defaultBlockState().toString());
        var restored=new Progress(new BitSet(),new BitSet(),true,true);
        var expected=new ArrayList<Data>(COUNT);
        // Une seule création par racine évite d'indexer 1+2+…+1024 dossiers pendant la préparation.
        // L'identité du monde temporaire (dimension et propriétaire) reste la même dans les fichiers.
        for(int number=1;number<=COUNT;number++) {
            var isolated=new RomArchive(Files.createDirectory(root.resolve("entry-"+number)));
            var id=new UUID(1,number);
            var data=new Data(id,memory,image,before,supports);
            isolated.create(data);
            isolated.update(id,restored);
            Files.move(isolated.directory().resolve("1-"+id),directory.resolve(number+"-"+id));
            expected.add(data);
        }

        // Les empreintes réchauffent le cache disque. Chaque mesure utilise une instance Java neuve.
        var initial=snapshot(world);
        assertEquals(2+3*COUNT,initial.size());
        var inventory=new RomArchive(world);
        var recoverable=new RomArchive(world);
        var history=new RomArchive(world);
        long start=System.nanoTime();
        var usage=inventory.usage();
        long indexed=System.nanoTime();
        var none=recoverable.previous(null,false);
        long searched=System.nanoTime();
        var latest=history.previous(null,true);
        long ended=System.nanoTime();
        System.out.printf(Locale.ROOT,
                "ROM_HISTORY operations=%d restored=%d bitsPerWord=%d reservedBytes=%d cache=warm "
                        +"usageMs=%.3f previousRecoverableMs=%.3f previousAllMs=%.3f%n",
                COUNT,COUNT,WIDTH,usage.used(),(indexed-start)/1e6,(searched-indexed)/1e6,(ended-searched)/1e6);

        assertEquals(COUNT,usage.occupied());
        assertEquals(0,usage.pending());
        assertEquals(0,usage.slotsLeft());
        assertTrue(usage.bytesLeft()>0);
        assertTrue(none.isEmpty(),"Aucune écriture ne reste à restaurer");
        assertEquals(expected.getLast(),latest.orElseThrow().data());
        assertEquals(restored,latest.orElseThrow().progress());
        assertEquals(expected.reversed().stream().map(data->data.id()).toList(),new RomArchive(world).list());

        var after=snapshot(world);
        assertEquals(initial.keySet(),after.keySet());
        initial.forEach((path,stamp)->assertEquals(stamp,after.get(path),path::toString));
    }
}
