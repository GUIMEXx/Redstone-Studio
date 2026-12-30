package fr.guimex.redstoneengineering.client.autodust;

import fr.guimex.redstoneengineering.config.HudPreferences;
import fr.guimex.redstoneengineering.config.HudPreferences.Format;
import org.jspecify.annotations.Nullable;

/** Animation de l’indicateur, alimentée par le mode réel et le temps monotone du client. */
final class HudPresentation {
    private static final long ENTER_NS = 180_000_000L;
    private static final long EXIT_NS = 150_000_000L;
    private static final long RESHAPE_NS = 130_000_000L;
    private static final long GLOW_NS = 210_000_000L;

    private final PanelTransition visibility = new PanelTransition();
    private final PanelTransition shape = new PanelTransition();
    private final PanelTransition light = new PanelTransition();
    private @Nullable Format format;
    private AutoDustMode drawnMode = AutoDustMode.OFF;
    private float alpha;
    private float entrance;
    private float glow;
    private boolean leaving;

    static @Nullable Format visibleFormat(HudPreferences hud, AutoDustMode mode, boolean inContext) {
        if (!hud.enabled() || !inContext || mode == AutoDustMode.OFF) {
            return null;
        }
        return mode == AutoDustMode.HOLD ? Format.MINIMAL : hud.format();
    }

    void update(HudPreferences hud, AutoDustMode mode, boolean inContext, boolean animate, long now) {
        Format requested = visibleFormat(hud, mode, inContext);
        if (requested == null) {
            if (!leaving || !inContext || !hud.enabled() || !animate) {
                reset();
                return;
            }
        } else {
            boolean activating = format == null || leaving;
            boolean newFormat = format != null && format != requested;
            format = requested;
            drawnMode = mode;
            leaving = false;
            if (animate) {
                visibility.animateTo(1, now, ENTER_NS);
                if (activating) {
                    light.snap(1);
                    light.animateTo(0, now, GLOW_NS, PanelTransition.Curve.EASE_IN);
                }
                if (newFormat) {
                    shape.snap(0);
                    shape.animateTo(1, now, RESHAPE_NS);
                }
            } else {
                visibility.snap(1);
                shape.snap(1);
                light.snap(0);
            }
        }
        // La forme adopte un bref fondu lorsque le contenu change.
        float reshape = shape.valueAt(now);
        entrance = visibility.valueAt(now);
        glow = light.valueAt(now);
        alpha = entrance * (0.65f + 0.35f * reshape);
        if (leaving && entrance == 0) {
            reset();
        }
    }

    void beginExit(long now) {
        if (format != null && drawnMode == AutoDustMode.TOGGLE) {
            leaving = true;
            visibility.animateTo(0, now, EXIT_NS, PanelTransition.Curve.EASE_IN);
        }
    }

    void reset() {
        format = null;
        drawnMode = AutoDustMode.OFF;
        alpha = 0;
        entrance = 0;
        glow = 0;
        leaving = false;
        visibility.snap(0);
        shape.snap(1);
        light.snap(0);
    }

    HudPresentation() {
        reset();
    }

    @Nullable Format format() { return format; }
    AutoDustMode drawnMode() { return drawnMode; }
    float alpha() { return alpha; }
    float entrance() { return entrance; }
    float glow() { return glow; }
}
