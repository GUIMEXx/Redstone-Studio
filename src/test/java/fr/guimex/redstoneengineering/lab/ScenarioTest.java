package fr.guimex.redstoneengineering.lab;

import fr.guimex.redstoneengineering.workbench.Notebook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static fr.guimex.redstoneengineering.lab.Bench.Operation.*;
import static org.junit.jupiter.api.Assertions.*;

class ScenarioTest {
    private static final String XOR_ROWS="0 0 0 2; 0 1 1 3; 1 0 1 4; 1 1 0 2";
    private static final Bench.Plan PLAN=new Bench.Plan(1,OR,XOR,0,2,42,0,2);

    @Test void manualRowsTakePrecedenceOverGeneratorAndReadAtTheirOwnTick() {
        var input=Scenario.parse(PLAN,XOR_ROWS);
        var report=Bench.run(Scenario.read(input.export()));
        assertEquals(8,report.tested());
        assertTrue(report.last().passed());
        assertEquals(2,report.first().getFirst().tick());
        assertEquals(6,report.first().get(1).tick());
        assertEquals(11,report.first().get(2).tick());
        assertEquals(29,report.last().tick());
        assertEquals(1,report.last().cycle());
        assertTrue(report.export().contains(XOR_ROWS));
    }

    @Test void randomizedSampleAndManualExportRoundTrip(@TempDir Path temp) throws Exception {
        var generator=new Bench.Plan(8,ADD,ADD,3,2,413,50,5);
        var generated=Scenario.read(generator.export());
        assertEquals(250,generated.total());
        assertEquals(generator.export(),generated.export());
        var path=temp.resolve("lab.json");
        var book=new Notebook(path);
        assertTrue(book.put("series.1",generated.export()));
        assertTrue(book.put("series.2",Scenario.parse(PLAN,XOR_ROWS).export()));
        var reopened=new Notebook(path);
        assertEquals(Bench.run(generator),Bench.run(Scenario.read(reopened.get("series.1",""))));
        var report=Bench.run(Scenario.read(reopened.get("series.2","")));
        assertTrue(Files.readString(reopened.export(report.export())).contains("1,3,29,1,1,0,0"));
    }

    @Test void replayOneFailureWithItsOwnInputsEvenAcrossCycles() {
        var scenario=Scenario.parse(PLAN,"0 0 0 0; 1 0 1 2");
        var r=Bench.run(scenario);
        assertEquals(3,r.tested());
        assertEquals("TIME",r.diagnostic());
        assertEquals(1,r.last().cycle());
        assertEquals(r.last(),r.replay(XOR,2));
        assertTrue(r.replay(XOR,0).passed());
        assertEquals(r.last().tick(),r.replay(XOR,0).tick());
        assertFalse(r.last().passed());
    }

    @Test void stableLogicalMismatchIsNotAMissedDeadline() {
        var r=Bench.run(new Bench.Plan(1,XOR,OR,2,2,0,0,1));
        assertEquals("VALUE",r.diagnostic());
        assertEquals(3,r.last().index());
        assertFalse(r.replay(OR,0).passed());
        assertTrue(r.replay(XOR,2).passed());
    }

    @Test void rejectMalformedScenariosOutOfRangeValuesAndTruncatedRows() {
        for (String invalid:new String[]{"1 0 1","2 0 1 0","1 0 -1 0","1 0 0 256","1 0 0 2;", "1 0 0 1; ".repeat(64)+"1 0 0 1"})
            assertThrows(IllegalArgumentException.class,()->Scenario.parse(PLAN,invalid));
        assertThrows(IllegalArgumentException.class,()->Scenario.read("RE-STEPS-1\n"+PLAN.export()+"\n"));
        assertThrows(IllegalArgumentException.class,()->Scenario.read("RE-STEPS-2\n"+PLAN.export()+"\n"+XOR_ROWS));
    }

    @Test void firstMismatchPreventsCostComparison() {
        var mismatch=Logic.compare(Logic.parse("A OU B"),Logic.parse("A XOR B"));
        assertEquals("110",Logic.abc(mismatch.mismatch()));
        assertTrue(mismatch.secondMinusFirst().isEmpty());
        assertEquals(9,mismatch.rows().lines().count());
    }

    @Test void expandedXorMatchesTheConcreteImplementationAtEqualCost() {
        var direct=Logic.parse("A ^ B");
        var expanded=Logic.parse("A ^ B",true);
        var discrete=Logic.parse("(A | B) & !(A & B)");
        assertEquals(discrete,expanded);
        assertEquals(new Logic.Cost(3,2),Logic.compare(direct,discrete).secondMinusFirst().orElseThrow());
        assertEquals(new Logic.Cost(0,0),Logic.compare(expanded,discrete).secondMinusFirst().orElseThrow());
    }

    @Test void explainWhyAIsUnused() {
        assertEquals("011 111 → B & C",Logic.groups(Logic.parse("(!A & B & C) | (A & B & C)").table()));
        assertEquals("∅ → 0",Logic.groups(0));
    }
}
