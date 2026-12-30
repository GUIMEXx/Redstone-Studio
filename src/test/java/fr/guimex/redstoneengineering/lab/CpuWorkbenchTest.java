package fr.guimex.redstoneengineering.lab;

import fr.guimex.redstoneengineering.workbench.Notebook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class CpuWorkbenchTest {
    private static final Cpu.Profile BASE = Cpu.Profile.parse(Cpu.ISA,Cpu.ISA);
    private static final Cpu.Profile ALTERNATE = Cpu.Profile.parse(Cpu.ISA.replace("ADD SUB","SUB ADD"),Cpu.ISA);

    @Test void delegatesTheThirdMicrostepToAnImportedProfile() {
        var cpu = new Cpu();
        for (String text : List.of(ALTERNATE.export(),ALTERNATE.exportIsa())) {
            var profile = Cpu.Profile.read(text);
            assertEquals(ALTERNATE,profile);
            assertEquals("JMP 31", profile.decode(profile.encode("JMP 31")));
            assertThrows(IllegalArgumentException.class, () -> profile.assemble("JMP 32"));
            var program = Cpu.Image.program(profile,Cpu.DEMO);
            assertEquals(program,Cpu.Image.read(program.export()));
            assertTrue(cpu.write(program,true));
            cpu.run(2);
            cpu.step();
            assertTrue(cpu.bus().contains("ROM[02]"));
            cpu.step();
            assertTrue(cpu.bus().contains("ADD R0 R1 → µSUB"));
            cpu.step();
            assertEquals(5,cpu.register(0));
        }
    }

    @Test void incompatibleProfileLeavesLoadedProgramAndRegistersUntouched() {
        var cpu = new Cpu();
        cpu.run(-1);
        var loaded = cpu.read();
        for (String text : List.of(BASE.export().replace("-1|","-2|"),BASE.export().replace("PC5","PC6"),
                BASE.export().replace("R4x16","R5x16"), BASE.export().replace("ROM32","ROM64"),
                BASE.exportIsa().replace("ISA-1","ISA-2"), BASE.exportIsa().replace("MOV","LOAD"),
                BASE.export()+"|HALT", BASE.export()+" ".repeat(401))) {
            assertThrows(IllegalArgumentException.class, () ->
                    cpu.write(Cpu.Image.program(Cpu.Profile.read(text),"HALT"),true));
            assertEquals(loaded,cpu.read());
            assertEquals(15,cpu.register(0));
        }
    }

    @Test void completionOnlyProposesValidProgramsAndPreservesEarlierValues() {
        assertEquals(List.of("LDI R2 37; ADD R2 R1"),Assembly.complete(BASE,"LDI R2 37; ad R2, r"));
        assertEquals(List.of("JMP 0","JNZ R0 0"),Assembly.complete(BASE,"j"));
        assertEquals(16,Assembly.complete(BASE,"").size());
        for (var invalid:List.of("JMP 32","JNZ R5","HALT; XX","HALT; ".repeat(32)+"O","ADD R1,,","R".repeat(1025)))
            assertTrue(Assembly.complete(BASE,invalid).isEmpty());
        String colours = Assembly.listing(Cpu.Image.program(BASE,Cpu.DEMO),false);
        assertTrue(colours.contains("@00  §bLDI §eR0 §a10§r"));
        assertTrue(colours.contains("@04  §bHALT§r"));
        assertTrue(Assembly.listing(Cpu.Image.program(BASE,"ADD R0 R2"),true).contains("§1ADD §5R0 §5R2"));
    }

    @Test void ramPreviewRejectsStaleAndUnapprovedWritesAndCanBeRestored() {
        var cpu = new Cpu();
        var edit = cpu.preview(255,0x8001);
        assertTrue(edit.difference().contains("1000000000000001"));
        assertFalse(cpu.patch(edit,false));
        assertNull(cpu.undoPreview());
        assertEquals(0,cpu.memory(255));
        assertTrue(cpu.patch(edit,true));
        assertEquals(0x8001,cpu.memory(255));
        assertFalse(cpu.patch(edit,true));
        assertTrue(cpu.patch(cpu.undoPreview(),true));
        assertEquals(0,cpu.memory(255));
        var pending=cpu.preview(0,1234);
        cpu.step();
        assertFalse(cpu.patch(pending,true));
        cpu.reset();
        assertFalse(cpu.patch(pending,true));
        assertNull(cpu.undoPreview());
        assertThrows(IllegalArgumentException.class,()->cpu.preview(256,0));
        assertThrows(IllegalArgumentException.class,()->cpu.preview(-1,0));
        assertThrows(IllegalArgumentException.class,()->cpu.preview(0,65536));
    }

    @Test void rotatesEightDistinctVersionsAndSurvivesReopening(@TempDir Path temp) {
        Path path=temp.resolve("rom.json");
        var backups=new CpuBackups(path);
        for (int i=0;i<10;i++) assertTrue(backups.keep(Cpu.Image.program(BASE,"LDI R2 "+i)));
        var restored=new CpuBackups(path);
        assertEquals(backups.images(),restored.images());
        assertEquals(8,restored.images().size());
        assertTrue(restored.images().getFirst().source().startsWith("LDI R2 2"));
        var first=restored.images().getFirst();
        assertTrue(restored.keep(first));
        assertEquals(first,new CpuBackups(path).images().getLast());
        assertEquals(8,restored.images().size());
        assertFalse(backups.keep(first));
    }

    @Test void corruptOrUnknownHistoryCannotBeSilentlyReplaced(@TempDir Path temp) throws Exception {
        Path path=temp.resolve("rom.json");
        assertTrue(new Notebook(path).put("images","RE-CPU-2|unsupported"));
        var backups=new CpuBackups(path);
        var initial=Files.readString(path);
        assertTrue(backups.readOnly());
        assertFalse(backups.keep(Cpu.Image.program(BASE,Cpu.DEMO)));
        assertEquals(initial,Files.readString(path));
    }
}
