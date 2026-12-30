package fr.guimex.redstoneengineering.client.workbench;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class WindowBoundsTest {
    @Test void defaultKeepsCrosshairClearAt720p() {
        assertEquals(new WindowBounds(396, 60, 238, 240), WindowBounds.fit(640, 360, -1, -1, -1, -1));
        assertEquals(new WindowBounds(219, 30, 202, 180), WindowBounds.fit(427, 240, -1, -1, -1, -1));
        assertEquals(new WindowBounds(112, 30, 202, 180), WindowBounds.fit(320, 240, -1, -1, -1, -1));
    }

    @Test void savedSizeAndDragNeverEscapeAfterScaleChange() {
        for (int w : new int[]{320, 427, 640, 960})
            for (int h : new int[]{240, 360, 540})
                for (int size : new int[]{1, 202, 238, 520, 99999}) {
                    var b = WindowBounds.fit(w, h, 2070, 900, size, size);
                    assertTrue(b.x() >= 2 && b.x() + b.width() <= w - 2);
                    assertTrue(b.y() >= 2 && b.y() + b.height() <= h - 2);
                    assertTrue(b.width() >= 202 && b.width() <= 520);
                    assertTrue(b.height() >= 156 && b.height() <= 520);
                }
    }

    @Test void cornerNeverMovesOrJumpsBeyondTheScreen() {
        var box = WindowBounds.fit(427,240,-1,-1,-1,-1);
        assertEquals(box, box.resize(240,0,0));
        assertEquals(new WindowBounds(195,30,226,192), box.resize(240,-24,12));
        var expanded = box.resize(240,-999,999);
        assertEquals(421,expanded.x()+expanded.width());
        assertEquals(30,expanded.y());
        assertEquals(238,expanded.y()+expanded.height());
        assertEquals(156,box.resize(240,999,-999).height());
    }

    @Test void movementPreservesSizeAtEveryEdge() {
        var box = new WindowBounds(219,30,202,180);
        assertEquals(new WindowBounds(2,2,202,180),box.move(427,240,-999,-999));
        assertEquals(new WindowBounds(223,58,202,180),box.move(427,240,999,999));
        assertEquals(new WindowBounds(158,20,202,180),box.move(427,240,-61,-10));
    }
}
