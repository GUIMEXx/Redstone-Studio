package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.builder.BuilderTools;
import fr.guimex.redstoneengineering.client.lab.LabTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.lab.CircuitStencil;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.AbstractWidget;

import java.util.Objects;

import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

/** Parcours dans le répertoire jetable de GameTest. L’écran de départ et de retour est Circuit → Vue. */
public final class SimBridgeClientJourney {
    private SimBridgeClientJourney() {}

    public static void run(ClientGameTestContext context) {
        click(context, "Blocs");
        click(context, "Enregistrer ce circuit");
        click(context, "Éditer");
        click(context, "Fils seuls");
        context.waitFor(_ -> LabTools.outputs().equals("00 01 10 11"), 30);
        dragAdder(context);
        context.waitFor(_ -> LabTools.outputs().equals("00 10 10 01"), 30);
        context.takeScreenshot("lab-palette-circuit");
        click(context, "Fils seuls");
        click(context, "Délai 0 RT");
        click(context, "Blocs");
        for (int n = 1; n < 12; n++) click(context, "Tranche " + n + " / 12");
        click(context, "Vers tranche");
        context.runOnClient(_ -> {
            var slice = BuilderTools.readSlice(12);
            if (slice.cells().size() != 8 || CircuitStencil.decode(slice).cells().getFirst().delay() != 1)
                throw new AssertionError("Tranche 12 et son répéteur attendus");
        });
        click(context, "Insérer");
        context.waitFor(_ -> LabTools.outputs().equals("00 10 10 01"), 30);
        click(context, "Blocs");
        click(context, "Lire tranche");
        context.waitFor(_ -> LabTools.outputs().equals("00 01 10 11"), 30);
        click(context, "Blocs");
        click(context, "Ouvrir");
        context.waitFor(_ -> LabTools.outputs().equals("00 10 10 01"), 30);
        click(context, "Vue");
        click(context, "Fin de séquence");
        com.mojang.logging.LogUtils.getLogger().info("Circuit · dépôt S/C, sous-circuit réutilisé et tranche 12 relue avec délai 1 RT");
    }

    private static void dragAdder(ClientGameTestContext context) {
        context.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning());
        WorkbenchGameTest.scrollTo(context,w -> w.getMessage().getString().equals("Circuit virtuel"));
        int[] area = Objects.requireNonNull(context.computeOnClient(c -> {
            var panel = (Panel) Objects.requireNonNull(c.gui.screen());
            for (var entry : panel.children()) {
                if (entry instanceof AbstractWidget grid && grid.getMessage().getString().equals("Circuit virtuel")
                        && panel.reachable(grid)) return new int[]{grid.getX(), grid.getY(), grid.getWidth()};
            }
            throw new AssertionError("Grille de simulation inaccessible");
        }));
        int left = area[0], top = area[1], width = area[2];
        AutoDustScreenGameTest.moveGuiCursor(context, left + width * 11 / 12, top + 81);
        context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        try {
            context.waitTicks(2);
            AutoDustScreenGameTest.moveGuiCursor(context, left + width / 2, top + 49);
            AutoDustScreenGameTest.moveGuiCursor(context, left + width * 3 / 10, top + 17);
            context.waitTicks(2);
        } finally {
            context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        }
        context.waitTicks(4);
    }
}
