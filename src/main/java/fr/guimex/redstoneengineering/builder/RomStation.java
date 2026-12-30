package fr.guimex.redstoneengineering.builder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.NonNull;

/** Autorisation serveur limitée à une grille, un joueur et un tick. */
final class RomStation {
    private final ServerPlayer owner;
    private final RomGrid grid;
    private final int tick;

    private RomStation(ServerPlayer player,RomGrid grid) {
        owner=player;
        this.grid=grid;
        tick=player.level().getServer().getTickCount();
    }

    static RomStation open(RomAccess access,RomGrid grid) {
        var player=access.authorize(true);
        if (!RomDetector.visibleCell(player,grid)) throw new IllegalArgumentException("origin");
        return new RomStation(player,grid);
    }

    private static final int RANGE=16;

    static boolean nearby(ServerPlayer player,RomGrid grid) {
        var eye=player.getEyePosition();
        for (int a=0;a<grid.capacity();a++) for(int b=0;b<grid.width();b++) {
            var p=grid.at(a,b);
            if (p.distToCenterSqr(eye)<=RANGE*RANGE && player.mayInteract(player.level(),p)
                    && player.level().getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)!=null) return true;
        }
        return false;
    }

    static RomStation manual(RomAccess access,RomGrid grid) {
        var player=access.authorize(true);
        return nearby(player,grid) ? new RomStation(player,grid) : null;
    }

    void require(ServerPlayer player,RomGrid requested,RomGrid.Cell cell) {
        if (owner!=player || requested!=grid || tick!=player.level().getServer().getTickCount()
                || !grid.at(cell.address(),cell.index()).equals(cell.pos())) throw new IllegalArgumentException("origin");
        loaded(player,cell.pos());
    }

    // Une ligne sélectionnée peut être lue. Elle ne reçoit aucune mise à jour si son bit est identique.
    void unchanged(ServerPlayer player,RomMemory memory,RomGrid.Cell cell,
                   BlockState expected,String support) {
        require(player,memory.grid(),cell);
        var level=player.level();
        var pos=cell.pos();
        var actual=level.getBlockState(pos);
        var output=grid.output(cell.address(),cell.index());
        if (!level.getBlockState(output).is(Blocks.REDSTONE_WIRE)
                || !level.getBlockState(pos.offset(pos.subtract(output))).is(Blocks.REDSTONE_WIRE))
            throw new IllegalArgumentException("unsafe");
        if (actual.isAir()!=expected.isAir() || actual!=expected && memory.colorBit(expected)!='?'
                || memory.logical(cell.address(),cell.index(),actual)!=(cell.one()?'1':'0'))
            throw new IllegalArgumentException("conflict");
        if (!support.equals(RomSafety.support(level,pos,null)) || !memory.one().canSurvive(level,pos))
            throw new IllegalArgumentException("support");
    }

    static void loaded(ServerPlayer player,@NonNull BlockPos pos) {
        var level=player.level();
        if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || !player.mayInteract(level,pos)) throw new IllegalArgumentException("bounds");
        // Partenaire, sorties, voisins des diodes et supports. Aucun chargement forcé.
        for (int x=(pos.getX()-5)>>4;x<=(pos.getX()+5)>>4;x++)
            for (int z=(pos.getZ()-5)>>4;z<=(pos.getZ()+5)>>4;z++)
                if (level.getChunkSource().getChunkNow(x,z)==null) throw new IllegalArgumentException("unloaded");
    }
}
