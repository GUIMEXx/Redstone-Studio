package fr.guimex.redstoneengineering.client.autodust;

import fr.guimex.redstoneengineering.client.autodust.HudLayout.Area;
import fr.guimex.redstoneengineering.config.HudPreferences;
import fr.guimex.redstoneengineering.config.HudPreferences.Anchor;
import fr.guimex.redstoneengineering.config.HudPreferences.Position;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;

class HudLayoutTest {
    @ParameterizedTest
    @EnumSource(Anchor.class)
    void alignsToTheChosenCorner(Anchor anchor) {
        var area = Area.forScreen(640, 360, anchor);
        var settings = HudPreferences.defaults().withPosition(new Position(anchor, 0, 0));
        var box = area.place(settings, 130, 50);
        assertEquals(anchor.right() ? area.right() : area.left(), anchor.right() ? box.right() : box.x());
        assertEquals(anchor.bottom() ? area.bottom() : area.top(), anchor.bottom() ? box.bottom() : box.y());
        var withEffects = Area.forScreen(640, 360, anchor, true);
        assertEquals(anchor.right() ? 55 : area.top(), withEffects.top());
    }

    @Test
    void dragConvertsCoordinatesToRetreatsFromTheAnchor() {
        var area = Area.forScreen(640, 360, Anchor.BOTTOM_RIGHT);
        var position = area.positionAt(Anchor.BOTTOM_RIGHT, 400, 180, 130, 50);
        var box = area.place(HudPreferences.defaults().withPosition(position), 130, 50);
        assertEquals(400, box.x());
        assertEquals(180, box.y());
        assertEquals(new Position(Anchor.BOTTOM_RIGHT, 1000, 0),
                area.positionAt(Anchor.BOTTOM_RIGHT, -100, 900, 130, 50));
    }

    @Test
    void smallerGuiFitsTheWidgetWithoutLosingItsScaleOrPositionPreference() {
        var settings = HudPreferences.defaults().withAppearance(HudPreferences.Format.DETAILED, 155, 94)
                .withPosition(new Position(Anchor.TOP_RIGHT, 700, 400));
        var large = Area.forScreen(640, 360, Anchor.TOP_RIGHT).place(settings, 160, 96);
        var smallArea = Area.forScreen(320, 240, Anchor.TOP_RIGHT);
        var small = smallArea.place(settings, 160, 96);
        assertTrue(small.scale() < large.scale());
        assertTrue(small.right() <= smallArea.right() && small.bottom() <= smallArea.bottom());
        assertTrue(small.x() >= smallArea.left() && small.y() >= smallArea.top());
        assertEquals(large, Area.forScreen(640, 360, Anchor.TOP_RIGHT).place(settings, 160, 96));
    }

    @Test
    void recipeNotificationReservesSpaceOnlyOnTheRight() {
        var settings = HudPreferences.defaults().withPosition(new Position(Anchor.TOP_RIGHT, 0, 0));
        var regular = Area.forScreen(320, 240, Anchor.TOP_RIGHT).place(settings, 110, 42);
        var reserved = Area.forScreen(320, 240, Anchor.TOP_RIGHT, true).place(settings, 110, 42);
        assertTrue(reserved.y() >= 32);
        assertEquals(regular.x(), reserved.x());
        assertEquals(Area.forScreen(320, 240, Anchor.TOP_LEFT), Area.forScreen(320, 240, Anchor.TOP_LEFT, true));
    }

    @Test
    void dragResizesProportionallyWithinTheConfiguredLimits() {
        assertEquals(125, HudLayout.scaleAfterDrag(100, 40, 160));
        assertEquals(175, HudLayout.scaleAfterDrag(100, 300, 160));
        assertEquals(75, HudLayout.scaleAfterDrag(100, -500, 160));
    }
}
