package fr.guimex.redstoneengineering.workbench;

import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import static fr.guimex.redstoneengineering.workbench.ProjectBoard.*;
import static org.junit.jupiter.api.Assertions.*;

class ArchivePolicyTest {
    @TempDir Path temp;

    @Test void fullNotebookKeepsBothPacksAndTheRollingBackup() throws Exception {
        var path = temp.resolve("book.json");
        var book = new Notebook(path);
        assertTrue(book.put("course.previous", "ancien"));
        String original = "A".repeat(16_384);
        assertTrue(book.put("course", original));
        for (int i=0; i<15; i++) assertTrue(book.put("fill."+i, "B".repeat(65_536)));
        var saved = Files.readAllBytes(path);
        var backup = Files.readAllBytes(temp.resolve("book.json.bak"));
        // La copie de secours seule tiendrait, le remplacement complet dépasse 1 Mio en UTF-8.
        assertFalse(book.putWithPrevious("course", "course.previous", "é".repeat(32_768)));
        assertArrayEquals(saved, Files.readAllBytes(path));
        assertArrayEquals(backup, Files.readAllBytes(temp.resolve("book.json.bak")));
        for (var copy : java.util.List.of(book, new Notebook(path))) {
            assertEquals(original, copy.get("course", ""));
            assertEquals("ancien", copy.get("course.previous", ""));
        }
    }

    @Test void packReplacementRequiresAnUnchangedNotebookAndKeepsThePreviousDistinctVersion() {
        var path = temp.resolve("book.json");
        var book = new Notebook(path);
        assertTrue(book.putWithPrevious("course", "course.previous", "A"));
        assertEquals("", book.get("course.previous", ""));
        var stale = new Notebook(path);
        assertTrue(book.putWithPrevious("course", "course.previous", "B"));
        assertEquals("A", new Notebook(temp.resolve("book.json.bak")).get("course", ""));
        assertTrue(book.putWithPrevious("course", "course.previous", "B"));
        assertFalse(stale.putWithPrevious("course", "course.previous", "C"));
        assertFalse(book.putWithPrevious("course", "course", "D"));
        assertFalse(book.putWithPrevious("course", "../invalid", "E"));
        var loaded = new Notebook(path);
        assertEquals("B", loaded.get("course", ""));
        assertEquals("A", loaded.get("course.previous", ""));
    }

    @Test void interruptionPreservesOriginalAndAllowsExplicitRecovery() throws Exception {
        var path=temp.resolve("book.json");
        var book=new Notebook(path);
        assertTrue(book.put("name","été"));
        assertTrue(book.put("name","hiver"));
        Files.writeString(path,"{");
        var recovered=new Notebook(path);
        assertTrue(recovered.recovered());
        assertTrue(recovered.readOnly());
        assertFalse(recovered.put("name","écraser"));
        assertEquals("été",recovered.get("name",""));
        assertEquals("{",Files.readString(path));
        assertTrue(recovered.restore());
        assertEquals("été",new Notebook(path).get("name",""));
        try(var list=Files.newDirectoryStream(temp,"re-damaged-*")) {
            assertEquals("{", Files.readString(list.iterator().next()));
        }
    }

    @Test void archiveCannotReplaceFutureSchemaOrConcurrentEdits() throws Exception {
        var path=temp.resolve("book.json");
        var book=new Notebook(path);
        assertTrue(book.put("note","A"));
        assertTrue(book.compress());
        assertTrue(book.put("note","B"));
        assertTrue(book.restore());
        assertEquals("A",book.get("note",""));
        assertTrue(new Notebook(path).put("note","C"));
        assertFalse(book.restore());
        Files.writeString(path,"{\"schema\":2,\"values\":{}}");
        assertFalse(new Notebook(path).restore());
        assertFalse(new Notebook(path).recovered());
    }

    @Test void scopedPurgeAndUtf8Budget() throws Exception {
        var book=new Notebook(temp.resolve("book.json"));
        var exported=book.export("Rapport");
        var keep=Files.writeString(exported.resolveSibling("notes.md"),"Autre");
        assertThrows(java.io.IOException.class,()->book.export("é".repeat(600000)));
        assertTrue(book.purgeExports());
        assertFalse(Files.exists(exported));
        assertTrue(Files.exists(keep));
    }

    @Test void multiplePrerequisitesAndStructuredProvenanceSurviveReload() {
        var p=Project.load("ALU","").withSheet(new Project.Sheet("8×2","A,B","S,C","4 GT","Mesure P1"));
        p.add("Somme",0);
        p.add("Retenue",0);
        p.add("Module","1, 2");
        assertThrows(IllegalArgumentException.class,()->p.add("Cycle","1,4"));
        assertTrue(p.toggle(0));
        assertFalse(p.toggle(2));
        assertTrue(p.toggle(1));
        assertTrue(p.toggle(2));
        var reloaded=Project.load("ALU",p.encode());
        assertFalse(reloaded.toggle(0));
        assertFalse(reloaded.toggle(1));
        assertTrue(reloaded.markdown().contains("Mesure P1"));
        assertTrue(reloaded.markdown().contains("[1, 2]"));
        assertTrue(reloaded.markdown().contains("Délai · 4 GT"));
        String english=reloaded.markdown(false);
        assertTrue(english.contains("## Technical sheet"));
        assertTrue(english.contains("Inputs · A,B"));
        assertTrue(english.contains("Outputs · S,C"));
        assertTrue(english.contains("Delay · 4 GT"));
        assertTrue(english.contains("Source · Mesure P1"));
        assertTrue(english.contains("[1, 2]"));
        var old=Project.load("ALU","{\"name\":\"ALU\",\"memo\":\"\",\"tasks\":[{\"name\":\"A\",\"prerequisite\":0,\"done\":false}],\"blocks\":{},\"versions\":[]}");
        assertTrue(old.toggle(0));
        assertEquals("",old.sheet().inputs());
    }

    @Test void ceilingAndRevocation() {
        try {
            long start=Permissions.revision();
            Permissions.restrict(READ|SHARE,~0);
            assertTrue(Permissions.allowed(Right.SHARE));
            assertFalse(Permissions.allowed(Right.ADMIN));
            assertFalse(Permissions.allowed(Right.PLACE));
            Permissions.toggle(Right.TIME);
            assertFalse(Permissions.allowed(Right.TIME));
            Permissions.restrict(READ,~0);
            assertFalse(Permissions.allowed(Right.SHARE));
            assertTrue(Permissions.revision()>start);
        } finally { Permissions.reset(); }
    }

    @Test void reviewIsSeparateFromSharingAndRejectsStaleActions() {
        var b=new ProjectBoard();
        var a=UUID.randomUUID();
        var m=UUID.randomUUID();
        assertEquals(0,permissions(-1));
        assertEquals(0,permissions(SHARE|Permissions.bit(Right.PLACE)));
        assertFalse(b.process(a,-1,SUBMIT,0,"refus").accepted());
        assertFalse(b.process(a,SHARE,SUBMIT,0,"a".repeat(MAX+1)).accepted());
        assertFalse(b.process(a,SHARE,SUBMIT,0,"a\0b").accepted());
        assertTrue(b.process(a,SHARE,SUBMIT,0,"ALU").accepted());
        assertEquals("",b.process(m,SHARE,FETCH,0,"").pending());
        assertFalse(b.process(a,SHARE,APPROVE,1,"").accepted());
        assertFalse(b.process(a,SHARE|ADMIN,APPROVE,1,"").accepted());
        assertFalse(b.process(m,ADMIN,APPROVE,0,"").accepted());
        assertTrue(b.process(m,ADMIN,APPROVE,1,"").accepted());
        assertEquals("",b.process(a,READ,FETCH,0,"").published());
        assertEquals("ALU",b.process(a,SHARE,FETCH,0,"").published());
        assertTrue(b.process(m,ADMIN,WITHDRAW,2,"").accepted());
        assertEquals("",b.process(a,SHARE,FETCH,0,"").published());
    }

    @Test void remoteMeasurementsRequireExplicitIndependentGrants() {
        assertEquals(Permissions.bit(Right.STUDY)|Permissions.bit(Right.LAB),READ);
        assertEquals(0,READ & (MEASURE|ADVANCED|NO_HINTS));
        assertEquals(Permissions.bit(Right.MEASURE),MEASURE);
        assertEquals(Permissions.bit(Right.ADVANCED),ADVANCED);
        assertEquals(1<<10,NO_HINTS);
        for(int base:new int[]{0,READ,SHARE,ADMIN,READ|SHARE|ADMIN}) {
            for(int restriction:new int[]{0,NO_HINTS}) {
                int policy=base|restriction;
                assertEquals(policy,permissions(policy));
                assertEquals(policy|MEASURE,permissions(policy|MEASURE));
                assertEquals(policy|MEASURE|ADVANCED,permissions(policy|MEASURE|ADVANCED));
                assertEquals(0,permissions(policy|ADVANCED));
            }
        }
        int all=READ|MEASURE|ADVANCED|SHARE|ADMIN|NO_HINTS;
        for(var denied:new Right[]{Right.HIDDEN,Right.PLACE,Right.BULK,Right.TIME})
            assertEquals(0,permissions(all|Permissions.bit(denied)));
        for(int bit=11;bit<Integer.SIZE;bit++) assertEquals(0,permissions(all|(1<<bit)));
    }

    @Test void hintRestrictionSurvivesDeniedActionsAndMeasurementRevocation() {
        var board=new ProjectBoard();
        var author=UUID.randomUUID();
        var reviewer=UUID.randomUUID();
        var reader=UUID.randomUUID();
        assertTrue(board.process(author,SHARE,SUBMIT,0,"public").accepted());
        assertTrue(board.process(reviewer,ADMIN,APPROVE,1,"").accepted());
        assertTrue(board.process(author,SHARE,SUBMIT,2,"privé").accepted());
        for(int mask:new int[]{READ|MEASURE|ADVANCED|NO_HINTS,READ|MEASURE|NO_HINTS,READ|NO_HINTS,NO_HINTS}) {
            var policy=new View(mask,-1,"contenu","brouillon","nom",true);
            assertEquals(mask,policy.mask());
            assertEquals("",policy.published());
            assertEquals("",policy.pending());
            assertEquals("",policy.author());
            for(int action:new int[]{FETCH,SUBMIT,APPROVE,REJECT,WITHDRAW}) {
                var result=board.process(reader,mask,action,3,"essai");
                assertEquals(mask,result.mask());
                assertEquals(action==FETCH,result.accepted());
                assertEquals(3,result.revision());
                assertEquals("",result.published());
                assertEquals("",result.pending());
                assertEquals("",result.author());
            }
        }
        var stale=board.process(reviewer,ADMIN|NO_HINTS,APPROVE,2,"");
        assertFalse(stale.accepted());
        assertEquals(ADMIN|NO_HINTS,stale.mask());
        assertEquals("public",stale.published());
        assertEquals("privé",stale.pending());
        assertEquals(author.toString(),stale.author());
        assertFalse(board.process(reviewer,ADMIN|ADVANCED,APPROVE,3,"").accepted());
    }
}
