package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.*;
import java.io.IOException;
import java.nio.file.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

final class BusJournalTest {
    @Test void coloredSupportsSurviveReload() throws IOException {
        for (var material:Material.values()) for (var color:DyeColor.values()) {
            var finish=new Finish(material,Objects.requireNonNull(color));
            var cfg=new Config(32,32,Layout.WEST,Layout.WEST,2,2,Mode.AUTO,true,true,true,
                    new Finish(Material.WOOL,DyeColor.BLUE),Map.<Integer,Finish>of(31,finish),null,null,false);
            var stored=BusJournal.decode(BusJournal.encode(cfg),Config.class);
            assertTrue(stored.valid());
            assertEquals(finish,stored.finish(31));
            assertEquals(cfg.base(),stored.finish(0));
        }
    }

    @Test void rejectsInvalidOverrides() {
        var base=new Finish(Material.WOOL,DyeColor.BLUE);
        for (int bit:new int[]{-1,32}) {
            var cfg=new Config(8,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.AUTO,true,true,true,
                    base,Map.of(bit,base),null,null,false);
            assertFalse(cfg.valid());
        }
        assertFalse(new Config(8,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.AUTO,true,true,true,
                new Finish(null,DyeColor.BLUE),Map.of(),null,null,false).valid());
    }

    @Test void roundTrip(@TempDir Path directory) throws IOException {
        var a=new BlockPos(-150,180,0);
        var cfg=new Config(32,32,Layout.UP,Layout.UP,2,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.<Integer,Finish>of(5,new Finish(Material.CONCRETE,DyeColor.YELLOW)),null,null,false)
                .withMinOutput(2);
        var options=new Options(0,0,null,new Exclusion(a.west(),a.west(2)),cfg,Set.<BlockPos>of(a.south()),Pins.EMPTY,true);
        var entry=new BusJournal.Entry(1,"world",new BusJournal.Route(a,a.east(300),options,false),2432,64);
        var path=directory.resolve("test.json");
        var data=BusJournal.encode(entry);
        BusJournal.atomic(path,"first");
        BusJournal.atomic(path,data);
        assertEquals(entry,BusJournal.decode(Files.readString(path),BusJournal.Entry.class));
        assertThrows(IOException.class,()->BusJournal.decode(data.substring(0,data.length()-5),BusJournal.Entry.class));
        assertThrows(IOException.class,()->BusJournal.decode(data.replace("2432","2450"),BusJournal.Entry.class));
    }
}
