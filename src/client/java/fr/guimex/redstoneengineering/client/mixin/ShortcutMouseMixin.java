package fr.guimex.redstoneengineering.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.builder.Wrench;
import fr.guimex.redstoneengineering.client.shortcut.ClientShortcuts;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class ShortcutMouseMixin {
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void redstoneengineering$wheel(long window, double horizontal, double vertical, CallbackInfo callback) {
        if (Wrench.scroll(window, vertical)) callback.cancel();
    }

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void redstoneengineering$observeButton(long window, MouseButtonInfo button, int action, CallbackInfo callback) {
        if (action == InputConstants.PRESS && (fr.guimex.redstoneengineering.client.lab.RomGuide.click(window, button.button())
                || Wrench.click(window, button.button()))) {
            callback.cancel();
            return;
        }
        var key = InputConstants.Type.MOUSE.getOrCreate(button.button());
        if (fr.guimex.redstoneengineering.client.workbench.Navigation.intercept(window,action,key)) callback.cancel();
        else ClientShortcuts.observe(window, action, key);
    }
}
