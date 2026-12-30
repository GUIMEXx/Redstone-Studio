package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.RomMemory.Catalog;
import fr.guimex.redstoneengineering.lab.Assembler;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

final class RomProfileTest {
    private static final String WORLD="minecraft:overworld";
    private static final String CUSTOM="12\n# machine B\nLDI 1100 r4 u4";

    @BeforeAll static void vanillaStates() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static RomMemory memory(String name,int x) {
        var o=new BlockPos(x,80,2);
        return new RomMemory(name,new RomGrid(o,o.north(),o.east(),12,4,false,false),
                o.west(),o.south(),Blocks.STONE.defaultBlockState(),Blocks.AIR.defaultBlockState());
    }

    @Test void distinctProfilesFollowTheirOwnMemoryAndDimension(@TempDir Path root) {
        var a=memory("Mémoire A",0);
        var b=memory("Mémoire B",16);
        var c=new Catalog(root,WORLD);
        c.save(a,false,Assembler.LDI_12);
        c.save(b,false,CUSTOM);
        var reopened=new Catalog(root,WORLD);
        assertEquals(Assembler.LDI_12,reopened.profile(reopened.load("MÉMOIRE A")));
        assertEquals(CUSTOM,reopened.profile(b));
        assertEquals("",reopened.profile(memory("Mémoire A",32)));
        assertEquals("",new Catalog(root,"minecraft:the_nether").profile(a));
        assertEquals("",new Catalog(root.resolve("other"),WORLD).profile(a));
    }

    @Test void replacementRequiresConsentAndValidationEvenForTheSameGrid(@TempDir Path root) {
        var a=memory("ROM",0);
        var c=new Catalog(root,WORLD);
        c.save(a,false);
        assertEquals("",c.profile(a));
        assertThrows(IllegalArgumentException.class,()->c.save(a,false,CUSTOM));
        c.save(a,true,CUSTOM);
        assertThrows(IllegalArgumentException.class,()->c.save(a,false,""));
        for (String invalid:new String[]{Assembler.LDI_16,"12\nBAD 1001","garbage",CUSTOM+"\n#"+"a".repeat(30000)}) {
            var ex=assertThrows(IllegalArgumentException.class,()->c.save(memory("ROM",7),true,invalid));
            assertEquals("rom.profile",ex.getMessage());
            var reopened=new Catalog(root,WORLD);
            assertEquals(a,reopened.load("ROM"));
            assertEquals(CUSTOM,reopened.profile(a));
        }
        c.save(a,false);
        assertEquals(CUSTOM,c.profile(a));
        c.save(a,true,"");
        assertEquals("",new Catalog(root,WORLD).profile(a));
    }

    @Test void staleTransactionCannotReplaceEitherValue(@TempDir Path root) {
        var a=memory("ROM",0);
        var c=new Catalog(root,WORLD);
        c.save(a,false,CUSTOM);
        var stale=new Catalog(root,WORLD);
        var b=memory("rom",32);
        c.save(b,true,Assembler.LDI_12);
        assertThrows(IllegalArgumentException.class,()->stale.save(memory("ROM",50),true,CUSTOM));
        var reopened=new Catalog(root,WORLD);
        assertEquals(b,reopened.load("ROM"));
        assertEquals(Assembler.LDI_12,reopened.profile(b));
    }
}