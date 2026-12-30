package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.gametest.AutoDustScreenGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import org.jspecify.annotations.NonNull;

public final class PreviewLabelsJourney implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        for (String lang:new String[]{"en_us","fr_fr"}) {
            AutoDustScreenGameTest.setDisplay(game,960,720,3,java.util.Objects.requireNonNull(lang));
            game.runOnClient(mc->{
                var label=RomWriteScreen.shortState("minecraft:redstone_wall_torch[facing=east,lit=false]");
                String expected=lang.equals("fr_fr")?"Torche · Éteinte · Est":"Torch · Off · East";
                if (!label.equals(expected) || mc.font.width(label)>mc.getWindow().getGuiScaledWidth()-28)
                    throw new AssertionError(label);
                System.out.println("M18 "+lang+" "+label);
            });
        }
    }
}
