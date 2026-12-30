package fr.guimex.redstoneengineering.gametest;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;

public final class RedstoneLampGameTest {
    /** Vérifie qu'une lampe éteinte s'allume quand on place une source redstone à côté. */
    @GameTest
    public void powersAdjacentLamp(GameTestHelper test) {
        var lamp = new BlockPos(2, 1, 2);
        test.setBlock(lamp, Blocks.REDSTONE_LAMP);
        test.assertBlockProperty(lamp, RedstoneLampBlock.LIT, false);

        test.setBlock(lamp.east(), Blocks.REDSTONE_BLOCK);
        // Le moteur réessaie l'assertion à chaque tick jusqu'à la limite du test.
        test.succeedWhen(() -> test.assertBlockProperty(lamp, RedstoneLampBlock.LIT, true));
    }
}
