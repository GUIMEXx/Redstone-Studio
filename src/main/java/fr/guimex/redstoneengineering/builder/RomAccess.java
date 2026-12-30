package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;
import java.util.UUID;

/** Identité de la session de sélection. Toutes les lectures du monde passent par le serveur intégré. */
public record RomAccess(MinecraftServer server, @NonNull UUID owner, ResourceKey<Level> dimension, long revision) {
    public record Sample(BlockPos pos,BlockState state) {
        @Override public @NonNull BlockPos pos() {
            var point=pos;
            if (point==null) throw new IllegalArgumentException("missing");
            return point;
        }
    }

    public ServerPlayer authorize(boolean write) {
        if (!server.isSameThread()) throw new IllegalStateException("server");
        var player=server.getPlayerList().getPlayer(owner);
        if (revision!=Permissions.revision() || player==null
                || !BuilderServer.eligible(server,player,owner,dimension)
                || !BuilderServer.grantsLab(server,owner,dimension)
                || !Permissions.allowed(Right.MEASURE) || write && !Permissions.allowed(Right.BULK))
            throw new IllegalArgumentException("rights");
        return player;
    }

    public Sample capture(BlockHitResult seen,boolean adjacent,boolean example) {
        var player=authorize(false);
        var level=player.level();
        if (seen==null || seen.getType()!=HitResult.Type.BLOCK || seen.isInside() || seen.isWorldBorderHit()
                || !BuilderServer.reachable(player,seen.getBlockPos())
                || !(player.pick(Math.min(6,player.blockInteractionRange()),1,false) instanceof BlockHitResult hit)
                || hit.getType()!=HitResult.Type.BLOCK || !hit.getBlockPos().equals(seen.getBlockPos())
                || hit.getDirection()!=seen.getDirection()) throw new IllegalArgumentException("aim");
        var pos=adjacent ? hit.getBlockPos().relative(hit.getDirection()) : hit.getBlockPos();
        if (!BuilderServer.reachable(player,pos) || !level.getWorldBorder().isWithinBounds(pos))
            throw new IllegalArgumentException("aim");
        var state=level.getBlockState(pos);
        if (adjacent && !state.isAir()) throw new IllegalArgumentException("air");
        if (example) verifyExample(player,new Sample(pos,state));
        return new Sample(pos.immutable(),state);
    }

    static void verifyExample(ServerPlayer player,Sample sample) {
        verifyExample(player,sample,false);
    }

    static void verifyExample(ServerPlayer player,Sample sample,boolean station) {
        var pos=sample.pos();
        var level=player.level();
        var state=sample.state();
        if (state==null || !RomMemory.supported(state) || !level.isInWorldBounds(pos)
                || !level.getWorldBorder().isWithinBounds(pos)) throw new IllegalArgumentException("rom.state");
        if (station) RomStation.loaded(player,pos);
        else if (!BuilderServer.reachable(player,pos)) return;
        if (RomMemory.torch(state)) RomSafety.stableTorch(level,pos,state);
        var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if (chunk==null || chunk.getBlockEntityNbt(pos)!=null) throw new IllegalArgumentException("rom.state");
        var entity=chunk.getBlockEntities().get(pos);
        if (!level.getBlockState(pos).equals(state) || !state.canSurvive(level,pos)
                || state.hasBlockEntity()!=(entity!=null)
                || entity!=null && (!(entity instanceof ComparatorBlockEntity comparator)
                || comparator.isRemoved() || comparator.getOutputSignal()!=0)) throw new IllegalArgumentException("rom.state");
    }

    public void verify(RomMemory memory) {
        var player=authorize(false);
        var level=player.level();
        var grid=memory.grid();
        // Une banque peut être tournée, irrégulière ou éloignée des autres. Ces contrôles
        // de coordonnées ne demandent ni état de bloc ni chargement de chunk.
        for (int a=0;a<grid.capacity();a++) for(int i=0;i<grid.width();i++) {
            var pos=grid.at(a,i);
            if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos))
                throw new IllegalArgumentException("bounds");
        }
        verifyExample(player,new Sample(memory.onePos(),memory.one()));
        verifyExample(player,new Sample(memory.zeroPos(),memory.zero()));
    }
}
