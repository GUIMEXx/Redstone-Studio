package fr.guimex.redstoneengineering.gametest;

import fr.guimex.redstoneengineering.api.EngineeringTool;
import fr.guimex.redstoneengineering.instruments.SignalTrace;

/** Extension autonome chargée uniquement dans le profil GameTest. */
public final class ExampleTools implements EngineeringTool {
    @Override public void register(Registry registry) {
        registry.gate("NAND", (a, b) -> 1 - (a & b));
        registry.instrument("P1", "GT", frames -> {
            long period = SignalTrace.analyze(frames, 0).period();
            return period > 0 ? period : Double.NaN;
        });
    }
}
