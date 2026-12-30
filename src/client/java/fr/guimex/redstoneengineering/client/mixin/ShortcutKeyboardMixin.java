package fr.guimex.redstoneengineering.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.shortcut.ClientShortcuts;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.NonNull;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class ShortcutKeyboardMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void redstoneengineering$observeKey(long window, int action, @NonNull KeyEvent event, CallbackInfo callback) {
        var key = InputConstants.getKey(event);
        if (fr.guimex.redstoneengineering.client.workbench.Navigation.intercept(window,action,key)) {
            callback.cancel();
            return;
        }
        ClientShortcuts.observe(window, action, key);
    }
}
