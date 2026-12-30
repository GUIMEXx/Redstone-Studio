package fr.guimex.redstoneengineering.client.autodust;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PanelSizeTest {
    @Test
    void keepsTheDefaultWidthWhenSpaceAllows() {
        assertEquals(238, PanelSize.width(PanelSize.DEFAULT_WIDTH, 314));
        assertEquals(238, PanelSize.width(PanelSize.DEFAULT_WIDTH, 634));
    }

    @Test
    void clampsBothDimensionsDuringResize() {
        assertEquals(188, PanelSize.width(80, 314));
        assertEquals(156, PanelSize.height(80, 234));
        assertEquals(314, PanelSize.width(600, 314));
        assertEquals(234, PanelSize.height(600, 234));
    }

    @Test
    void availableSpaceWinsOverMinimumsInAVerySmallViewport() {
        assertEquals(143, PanelSize.width(238, 143));
        assertEquals(102, PanelSize.height(156, 102));
        assertEquals(0, PanelSize.width(238, -1));
    }
}
