package fr.guimex.redstoneengineering.client.shortcut;

import fr.guimex.redstoneengineering.client.autodust.AutoDustMode;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Objects;

/** Règles d'appui et intention d’activation, indépendants du moteur. */
final class ShortcutState<K extends @NonNull Object> {
    enum Shortcut { MENU, TOGGLE, HOLD }
    enum Signal { NONE, MENU, TOGGLE_ON, HOLD_ON, OFF }

    private final EnumMap<@NonNull Shortcut, K> pressed = new EnumMap<>(Shortcut.class);
    private AutoDustMode mode = AutoDustMode.OFF;

    Signal press(@NonNull Shortcut shortcut, K key, boolean allowed) {
        Objects.requireNonNull(key, "key");
        boolean pressedBefore = pressed.containsKey(shortcut);
        @Nullable K previous = pressed.put(shortcut, key);
        if (key.equals(previous)) {
            return Signal.NONE;
        }
        if (shortcut == Shortcut.HOLD && pressedBefore && mode == AutoDustMode.HOLD) {
            stop();
        }
        if (!allowed) {
            return Signal.NONE;
        }
        return switch (shortcut) {
            case MENU -> Signal.MENU;
            case TOGGLE -> toggle();
            case HOLD -> {
                if (active()) {
                    yield Signal.NONE;
                }
                mode = AutoDustMode.HOLD;
                yield Signal.HOLD_ON;
            }
        };
    }

    Signal release(K key) {
        if (pressed.isEmpty()) {
            return Signal.NONE;
        }
        boolean endsHold = key.equals(holdingKey());
        pressed.values().removeIf(key::equals);
        if (endsHold) {
            stop();
            return Signal.OFF;
        }
        return Signal.NONE;
    }

    @Nullable K holdingKey() {
        return mode == AutoDustMode.HOLD ? pressed.get(Shortcut.HOLD) : null;
    }

    boolean active() {
        return mode != AutoDustMode.OFF;
    }

    AutoDustMode mode() {
        return mode;
    }

    Signal toggle() {
        if (active()) {
            stop();
            return Signal.OFF;
        }
        mode = AutoDustMode.TOGGLE;
        return Signal.TOGGLE_ON;
    }

    void stop() {
        mode = AutoDustMode.OFF;
    }

    void reset() {
        pressed.clear();
        stop();
    }

}
