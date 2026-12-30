package fr.guimex.redstoneengineering.workbench;

import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static fr.guimex.redstoneengineering.workbench.ProjectBoard.*;
import static org.junit.jupiter.api.Assertions.*;

final class PolicyTransitionTest {
    @Test void remoteCeilingRejectsPrivateRightsEvenWhenCalledDirectly() {
        try {
            for (var right:java.util.List.of(Right.PLACE,Right.BULK,Right.HIDDEN,Right.TIME)) {
                Permissions.restrict(MEASURE|SHARE|Permissions.bit(java.util.Objects.requireNonNull(right)),~0);
                assertFalse(Permissions.allowed(right));
                assertFalse(Permissions.allowed(Right.MEASURE));
                assertFalse(Permissions.allowed(Right.SHARE));
            }
            Permissions.restrict(ADVANCED,~0);
            assertFalse(Permissions.allowed(Right.ADVANCED));
            Permissions.restrict(READ|NO_HINTS|MEASURE,~0);
            assertTrue(Permissions.allowed(Right.MEASURE));
            assertFalse(Permissions.allowed(Right.PLACE));
            Permissions.privateWorld(Permissions.localRights());
            assertTrue(Permissions.allowed(Right.BULK));
        } finally { Permissions.reset(); }
    }

    @Test void disconnectedAuthorCannotBeApprovedAfterSharingIsRevoked(@TempDir Path root) {
        var file=root.resolve("re-access.json");
        var author=UUID.randomUUID();
        var reviewer=UUID.randomUUID();
        var rules=new Notebook(file);
        assertTrue(rules.putPair(author.toString(),""+SHARE,reviewer.toString(),""+ADMIN));
        var b=new ProjectBoard();
        var pending=b.process(author,rights(rules,author),SUBMIT,0,"Plan");
        assertFalse(b.revokePending(id->rights(rules,id)));
        assertTrue(rules.put(author.toString(),""+READ));
        var updated=new Notebook(file);
        assertTrue(b.revokePending(id->rights(updated,id)));
        var stale=b.process(reviewer,rights(updated,reviewer),APPROVE,pending.revision(),"");
        assertFalse(stale.accepted());
        assertTrue(stale.pending().isEmpty() && stale.published().isEmpty() && stale.author().isEmpty());
        assertEquals(pending.revision()+1,stale.revision());
        assertTrue(rules.put(author.toString(),""+SHARE));
        assertFalse(b.process(author,rights(rules,author),SUBMIT,pending.revision(),"Ancien").accepted());
        assertTrue(b.process(author,rights(rules,author),SUBMIT,stale.revision(),"Nouveau").accepted());
    }

    @Test void invalidRulesMustNotRestorePreviouslyGrantedPrivileges(@TempDir Path root) throws Exception {
        var file=root.resolve("re-access.json");
        var author=UUID.randomUUID();
        var rules=new Notebook(file);
        assertTrue(rules.put("default",""+SHARE));
        assertTrue(rules.put(author.toString(),""+ADMIN));
        Files.writeString(file,"{");
        var invalid=new Notebook(file);
        assertTrue(invalid.recovered());
        assertEquals(0,rights(invalid,author));
        var b=new ProjectBoard();
        b.process(author,SHARE,SUBMIT,0,"draft");
        assertTrue(b.revokePending(id->rights(invalid,id)));
        assertTrue(b.process(author,ADMIN,FETCH,0,"").pending().isEmpty());
    }

    @Test void malformedLocalMaskGrantsNoPartialAccess() {
        for (String invalid:new String[]{"-1","bad","",Integer.toString(Permissions.localRights()|ADMIN),
                Integer.toString(Permissions.localRights()|Permissions.bit(Right.HIDDEN))})
            assertEquals(0,Permissions.localMask(invalid));
    }

    @Test void measurementRevisionOnlyTracksEffectiveMeasurementRights() {
        try {
            int mask=READ|MEASURE|ADVANCED;
            Permissions.restrict(mask,mask);
            long start=Permissions.measurementRevision();
            Permissions.restrict(mask|NO_HINTS|SHARE,mask|SHARE);
            assertEquals(start,Permissions.measurementRevision());
            Permissions.restrict(READ,mask);
            Permissions.restrict(mask,mask);
            assertEquals(start+2,Permissions.measurementRevision());
        } finally { Permissions.reset(); }
    }
}
