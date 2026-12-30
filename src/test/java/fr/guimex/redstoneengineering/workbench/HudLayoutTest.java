package fr.guimex.redstoneengineering.workbench;

import fr.guimex.redstoneengineering.workbench.HudLayout.Box;
import fr.guimex.redstoneengineering.workbench.HudLayout.Card;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class HudLayoutTest {
    private static List<Card> cards(int count) {
        var cards = new ArrayList<Card>();
        cards.add(new Card("scope",1,2,(mode,_) -> mode==0 ? 38 : mode==1 ? 105 : 153));
        for (int i=1; i<count; i++) cards.add(new Card("id"+i,i%4,2,(mode,_) -> 18+mode*8));
        return cards;
    }

    @Test void focusKeepsGuideAndNewestReadingWithoutChangingTheProfile() {
        var profile = cards(8);
        var original = List.copyOf(profile);
        assertEquals(List.of(profile.get(7), profile.getFirst()), HudLayout.focus(profile, "id7"));
        assertEquals(original, profile);
        Card guide = new Card("guide",0,1,(_,_)->26);
        profile.add(guide);
        for (String id : List.of("guide","absent","scope"))
            assertEquals(List.<Card>of(guide,profile.getFirst(),profile.get(1)), HudLayout.focus(profile,id));
        assertEquals(List.of(guide), HudLayout.focus(List.<Card>of(guide),"guide"));
    }

    @Test void simultaneousToolsFitAndRecoverPreferredFormats() {
        var cards = cards(11);
        var small = HudLayout.fit(320,240,true,List.<Box>of(new Box(203,5,111,42),new Box(65,164,190,33)),cards,"id10");
        assertEquals(11, small.size());
        var large = HudLayout.fit(960,540,false,List.of(),cards,"id10");
        assertEquals(11, large.size());
        assertTrue(large.stream().allMatch(p -> p.format()==2));
        assertEquals("scope",large.getFirst().id());
    }

    @Test void overflowKeepsLastRequestedToolAndOriginalOrder() {
        var cards=cards(26);
        var crowded=HudLayout.fit(320,240,false,List.of(),cards,"id25");
        assertTrue(crowded.size()<cards.size());
        assertEquals("id25",crowded.getFirst().id());
        assertEquals("scope",cards.getFirst().id());
        assertTrue(HudLayout.fit(180,100,false,List.of(),cards,"scope").isEmpty());
    }

    @Test void resizeAvoidsReservedAreasAndOtherTools() {
        for (int w=240; w<=960; w+=47) for (int h=158; h<=540; h+=23) {
            var zones = new ArrayList<>(List.of(new Box(w-122,6,118,62),new Box(w/2-105,h-80,210,39)));
            for (var p : HudLayout.fit(w,h,true,zones,cards(11),"scope")) {
                var b=p.box();
                assertTrue(b.x()>=6 && b.x()+b.width()<=w-6 && b.y()>=6 && b.y()+b.height()<=h-47);
                assertTrue(b.x()+b.width()<=w/2-16 || (b.x()>=w/2+16 && b.y()>=55));
                assertTrue(zones.stream().noneMatch(b::overlaps));
                zones.add(b);
            }
        }
    }
}
