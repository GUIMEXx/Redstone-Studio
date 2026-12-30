package fr.guimex.redstoneengineering.workbench;

import fr.guimex.redstoneengineering.lab.Assembler;
import fr.guimex.redstoneengineering.lab.Cpu;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class AreaAndCourseTest {
    @Test void maximumVolumeAcrossNegativeCoordinatesAndProjectReopening(@TempDir Path root) {
        var box=new ProjectArea.Box("id/dimension",-22,-1,-9,32,8,16);
        var before=ProjectArea.capture(box,(x,_,_)->x==-22?"?":"air");
        var after=ProjectArea.capture(box,(x,y,z)->x==9 && y==6 && z==6?"stone":"air");
        var file=root.resolve("book.json");
        var book=new Notebook(file);
        assertTrue(book.putPair("area.0.a",before.encode(),"area.0.b",after.encode()));
        var reopened=new Notebook(file);
        var diff=ProjectArea.decode(reopened.get("area.0.a","")).compare(
                ProjectArea.decode(reopened.get("area.0.b","")));
        assertEquals(128,diff.unknown());
        assertEquals(List.of(new ProjectArea.Change(9,6,6,"air","stone")),diff.changes());
        assertThrows(IllegalArgumentException.class,()->new ProjectArea.Box("id",0,0,0,32,8,17));
        var oversized=ProjectArea.capture(box,(x,y,z)->"large-state-with-properties-"+x+"_"+y+"_"+z);
        assertThrows(IllegalArgumentException.class,oversized::encode);
        assertEquals(before.encode(),reopened.get("area.0.a",""));
    }

    @Test void rejectOtherWorldShiftedBoundsOrInvalidPalette() {
        var box=new ProjectArea.Box("one",1,2,3,2,1,1);
        var sample=ProjectArea.capture(box,(_,_,_)->"air");
        for (var other:List.of(new ProjectArea.Box("two",1,2,3,2,1,1),
                new ProjectArea.Box("one",2,2,3,2,1,1))) {
            var next=ProjectArea.capture(other,(_,_,_)->"stone");
            assertThrows(IllegalArgumentException.class,()->sample.compare(next));
        }
        assertThrows(IllegalArgumentException.class,()->new ProjectArea(1,box,List.of("air"),"xx"));
        assertThrows(IllegalArgumentException.class,()->ProjectArea.capture(box,(_,_,_)->"?"));
    }

    @Test void teacherRoundTripWithRulesAndLegacyLesson(@TempDir Path root) {
        var old=new Course.Lesson("A","Intro","D","E","Q","H","1");
        var lesson=new Course.Lesson("B","Intro","D","E","Q","H","6",
                new Course.Rules(false,List.of("6 GT","six")));
        var course=new Course(2,List.<Course.Lesson>of(old,lesson));
        var file=root.resolve("pack.json");
        assertTrue(new Notebook(file).put("course",course.encode()));
        var contents=new Notebook(file).get("course","");
        var copy=Course.parse(contents);
        assertEquals(course,copy);
        assertFalse(copy.lessons().getFirst().hintsAllowed(false));
        assertFalse(copy.lessons().getLast().hintsAllowed(true));
        assertTrue(copy.lessons().getLast().accepts(" Six "));
        assertFalse(copy.lessons().getLast().accepts("16 GT"));
        for (var invalid:List.of(contents.replace("false","1"),contents.replace("false","\"false\""),
                contents.replace("\"schema\":2","\"schema\":1"),contents.replace("alternatives","scripts"))) {
            assertThrows(RuntimeException.class,()->Course.parse(invalid));
        }
    }

    @Test void equivalentAdderAcceptsDecompositionAndRejectsHiddenThirdInput() {
        assertEquals(-1,Course.halfAdderMismatch("(A OU B) ET NON (A ET B)","B ET A"));
        assertEquals(6,Course.halfAdderMismatch("A OU B","A ET B"));
        assertEquals(1,Course.halfAdderMismatch("A XOR B","(A ET B) OU C"));
    }

    @Test void incompatibleInstructionFormatsCannotBeApplied() {
        var cpu=new Cpu();
        var current=cpu.read();
        String cpuCode=current.profile().export();
        assertThrows(IllegalArgumentException.class,()->Cpu.Profile.read(cpuCode.replace("RE-PROFILE-1","RE-PROFILE-9")));
        assertEquals(current,cpu.read());
        assertThrows(IllegalArgumentException.class,()->Assembler.importProfile("RE-ASM-1\n8\nA 0 u7\nB 00 u6"));
        assertThrows(IllegalArgumentException.class,()->Assembler.exportProfile("8\nA 0 u8"));
    }
}
