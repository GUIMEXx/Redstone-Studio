package fr.guimex.redstoneengineering.mixin;

import fr.guimex.redstoneengineering.autodust.AutoDustPlacement;
import fr.guimex.redstoneengineering.autodust.AutoDustServer;
import fr.guimex.redstoneengineering.wrench.WrenchServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NullMarked;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@NullMarked
@Mixin(BlockItem.class)
abstract class BlockItemMixin {
    @Shadow
    public abstract Block getBlock();

    @Inject(method = "place", at = @At("TAIL"), locals = LocalCapture.CAPTURE_FAILHARD)
    private void redstoneengineering$afterPlacement(BlockPlaceContext initial,
            CallbackInfoReturnable<InteractionResult> callback, BlockPlaceContext resolved,
            BlockState expected, BlockPos position) {
        if (resolved.getLevel() instanceof ServerLevel level && resolved.getPlayer() instanceof ServerPlayer player
                && !AutoDustPlacement.inProgress() && callback.getReturnValue() instanceof InteractionResult.Success
                && expected.is(getBlock()) && player.getItemInHand(resolved.getHand()) == resolved.getItemInHand()) {
            AutoDustServer.onPlaced(level, player, position, getBlock(), resolved.getHand());
            fr.guimex.redstoneengineering.builder.BuilderServer.onPlaced(level, player, position, getBlock(), resolved.getHand());
        }
    }

    @Inject(method = "getPlacementState", at = @At("RETURN"), cancellable = true)
    private void redstoneengineering$orientWrench(BlockPlaceContext context, CallbackInfoReturnable<BlockState> callback) {
        BlockState original = callback.getReturnValue();
        if (original != null) {
            BlockState oriented = WrenchServer.orient(context, original);
            if (oriented != original) callback.setReturnValue(oriented);
        }
    }

    @Inject(method = "placeBlock", at = @At("HEAD"), cancellable = true)
    private void redstoneengineering$protectTarget(BlockPlaceContext context, BlockState state,
                                                   CallbackInfoReturnable<Boolean> callback) {
        if (context.getLevel() instanceof ServerLevel && (!AutoDustPlacement.mayPlace(context, state)
                || !WrenchServer.mayPlace(context, state)
                || !fr.guimex.redstoneengineering.builder.SurvivalDust.mayPlace(context, state))) {
            callback.setReturnValue(false);
        }
    }
}
