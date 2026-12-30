package fr.guimex.redstoneengineering.builder;

import java.util.Objects;
import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.NonNull;

/**
 * Contrôles locaux identiques pour le relevé, la pose et la restauration.
 * L'opération conserve séparément son jeton, les droits d'origine et le journal.
 */
public final class RomSafety {
    private RomSafety() {}

    /** Instantané d'un refus sur une paire visible. -1 indique une poudre absente. */
    public record Diagnostic(BlockPos cell,int address,int bit,int delay,boolean powered,boolean locked,
                             int input,int output,int opposite,boolean airHere,
                             BlockPos partnerCell,int partnerAddress,boolean airOpposite,
                             BlockState found,BlockState low,BlockState high) {
        public boolean airUnknown() { return airHere || airOpposite; }
        public boolean active() { return powered || locked || input>0 || output>0 || opposite>0; }
    }

    static Diagnostic diagnose(ServerPlayer player,RomMemory memory,RomGrid.Cell cell,RomStation station) {
        var grid=memory.grid();
        int address=cell.address(), index=cell.index();
        var pos=cell.pos();
        if (!pos.equals(grid.at(address,index)) || station==null && !reachable(player,pos)) return null;
        if (station!=null) station.require(player,grid,cell);
        var level=player.level();
        var state=level.getBlockState(pos);
        var high=memory.state(new RomGrid.Cell(address,index,pos,true));
        if (!grid.mirror()) return new Diagnostic(pos,address,grid.width()-1-index,0,false,false,
                -1,-1,-1,false,pos,address,false,state,memory.zero(),high);
        var output=grid.output(address,index);
        int partner=grid.partner(address);
        var opposite=grid.at(partner,index);
        boolean repeater=state.is(Blocks.REPEATER);
        boolean missing=state.is(Blocks.AIR) && memory.air()=='?';
        boolean otherMissing=memory.air()=='?' && level.getBlockState(opposite).is(Blocks.AIR);
        var step=output.subtract(pos);
        int inputPower=power(level.getBlockState(pos.subtract(step)));
        int otherPower=power(level.getBlockState(opposite.offset(step)));
        // Conserver le repère du contrôle refusé, même si son partenaire est aussi indéterminé.
        return new Diagnostic(pos,address,grid.width()-1-index,
                repeater?state.getValue(RepeaterBlock.DELAY):0,
                repeater && state.getValue(RepeaterBlock.POWERED),repeater && state.getValue(RepeaterBlock.LOCKED),
                inputPower,power(level.getBlockState(output)),otherPower,missing,opposite,partner,otherMissing,
                state,memory.zero(),high);
    }

    private static int power(BlockState state) {
        return state.is(Blocks.REDSTONE_WIRE)?state.getValue(BlockStateProperties.POWER):-1;
    }

    /** Ne lancer le rayon de visibilité qu'après contrôle des chunks de tout le trajet. */
    public static boolean reachable(ServerPlayer player, BlockPos pos) {
        var level = player.level();
        if (!level.getServer().isSameThread() || pos == null || !level.isInWorldBounds(pos)
                || !level.getWorldBorder().isWithinBounds(pos) || !player.isWithinBlockInteractionRange(pos,0))
            return false;
        int x = pos.getX(), z = pos.getZ();
        var eye = BlockPos.containing(player.getEyePosition());
        // Marge pour les voisins des diodes, leurs entrées et les notifications vanilla.
        for (int cx = (Math.min(eye.getX(),x) - 5) >> 4; cx <= (Math.max(eye.getX(),x) + 5) >> 4; cx++) {
            for (int cz = (Math.min(eye.getZ(),z) - 5) >> 4; cz <= (Math.max(eye.getZ(),z) + 5) >> 4; cz++) {
                if (level.getChunkSource().getChunkNow(cx,cz) == null) return false;
            }
        }
        return BuilderServer.reachable(player,pos);
    }

    /**
     * Vérifie la case et son environnement sans les modifier. Le support attendu tient
     * compte des cases déjà écrites par cette opération et attestées dans son journal.
     */
    public static void check(ServerPlayer player, RomGrid grid, @NonNull BlockPos pos,
                             BlockState before, BlockState after, String support) {
        // Une grille en miroir exige aussi le modèle de la paire et son adresse logique.
        if (grid.mirror() || RomMemory.torch(before) || RomMemory.torch(after)) unsafe();
        if (!grid.contains(pos)) throw new IllegalArgumentException("conflict");
        if (!reachable(player,pos)) throw new IllegalArgumentException("range");
        checkArea(player,pos,before,after,support,null,null,false);
    }

    static @NonNull BlockPos backing(@NonNull BlockPos pos,BlockState torch) {
        return torch.is(Blocks.REDSTONE_WALL_TORCH)
                ? pos.relative(torch.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite()) : pos.below();
    }

    static void stableTorch(@NonNull ServerLevel level,@NonNull BlockPos pos,BlockState torch) {
        var support=backing(pos,torch);
        if (!level.isInWorldBounds(support) || !level.getWorldBorder().isWithinBounds(support)
                || !torch.canSurvive(level,pos)) throw new IllegalArgumentException("support");
        if (!RomMemory.supported(torch) || level.hasNeighborSignal(support)
                || pending(level,pos,Blocks.REDSTONE_TORCH) || pending(level,pos,Blocks.REDSTONE_WALL_TORCH)) unsafe();
    }

    /** La paroi fait partie du relevé y compris après retrait de la torche. */
    static String support(@NonNull ServerLevel level,@NonNull BlockPos pos,BlockState model) {
        String base=level.getBlockState(pos.below()).toString();
        if (model!=null && model.is(Blocks.REDSTONE_WALL_TORCH))
            return base+"|"+level.getBlockState(backing(pos,model));
        return base;
    }

    static void check(ServerPlayer player, RomMemory memory, RomGrid.Cell cell,
                      BlockState before, BlockState after, String support) {
        check(player,memory,cell,before,after,support,null,false);
    }

    static void check(ServerPlayer player,RomMemory memory,RomGrid.Cell cell,
                      BlockState before,BlockState after,String support,RomStation station,boolean live) {
        var grid=memory.grid();
        var pos=cell.pos();
        if (!pos.equals(grid.at(cell.address(),cell.index()))) throw new IllegalArgumentException("conflict");
        if (station!=null) station.require(player,grid,cell);
        else if (!reachable(player,pos)) throw new IllegalArgumentException("range");
        if (memory.torchPair()) {
            var model=RomMemory.torch(memory.one())?memory.one():memory.zero();
            if ((before!=model && !before.is(Blocks.AIR)) || (after!=model && !after.is(Blocks.AIR))) unsafe();
            if (grid.contains(backing(pos,model))) throw new IllegalArgumentException("support");
            checkArea(player,pos,before,after,support,null,model,false);
            return;
        }
        if (!grid.wiring().inputs().isEmpty()) {
            var model=memory.state(new RomGrid.Cell(cell.address(),cell.index(),pos,true));
            var input=model.getValue(DiodeBlock.FACING);
            var output=pos.relative(input.getOpposite());
            wire(player.level(),pos.relative(input),live);
            wire(player.level(),output,live);
            checkArea(player,pos,before,after,support,output,null,live);
            return;
        }
        if (!grid.mirror()) {
            if (RomMemory.torch(before) || RomMemory.torch(after)) unsafe();
            checkArea(player,pos,before,after,support,null,null,false);
            return;
        }
        var output=grid.output(cell.address(),cell.index());
        var level=player.level();
        checkArea(player,pos,before,after,support,output,null,live);
        checkPair(level,memory,cell,before,after,live);
    }

    // La puissance est transitoire. Orientation, délai et verrouillage restent contrôlés.
    static BlockState physical(BlockState state,boolean live) {
        return live && state.is(Blocks.REPEATER)?state.setValue(RepeaterBlock.POWERED,false):state;
    }

    private static void checkArea(ServerPlayer player,@NonNull BlockPos pos,BlockState before,
                                  BlockState after,String support,BlockPos output,BlockState torch,boolean live) {
        var level = player.level();
        if (physical(level.getBlockState(pos),live) != before) throw new IllegalArgumentException("conflict");
        if (!support(level,pos,torch).equals(support))
            throw new IllegalArgumentException("support");
        if (torch!=null) stableTorch(level,pos,torch);
        if (!RomMemory.supported(before) || !RomMemory.supported(after)) unsafe();
        if (!before.canSurvive(level,pos) || !after.canSurvive(level,pos))
            throw new IllegalArgumentException("support");
        if (before != after && !after.isAir()) {
            if (player.getBoundingBox().intersects(pos)) throw new IllegalArgumentException("range");
            if (!level.isUnobstructed(after,pos,CollisionContext.empty())) unsafe();
        }
        // Un cadre ou un tableau peut tomber même si toutes les cases adjacentes sont de l'air.
        if (!level.getEntitiesOfClass(BlockAttachedEntity.class,new AABB(pos).inflate(1)).isEmpty()) unsafe();
        inspect(level,pos,before,live);
        if (after != before && DiodeBlock.isDiode(after)) diode(level,pos,after,live);
        if (!live && level.hasNeighborSignal(pos)) unsafe();
        // La mise à jour d'une diode se propage aussi autour de son bloc de sortie.
        // Vérifier les deux couronnes, sans exclure les autres cases de la mémoire.
        for (int dx = -2; dx <= 2; dx++) for (int dy = -2; dy <= 2; dy++) for (int dz = -2; dz <= 2; dz++) {
            int distance = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
            if (distance == 0 || distance > 2) continue;
            var neighbor = pos.offset(dx,dy,dz);
            var state = level.getBlockState(neighbor);
            // Une source active ne peut pas être traitée comme un bloc inerte, même autorisée en exemple.
            if (RomMemory.torch(state) || torch!=null && DiodeBlock.isDiode(state)) unsafe();
            if (neighbor.equals(pos.above()) && DiodeBlock.isDiode(state) && before != after)
                throw new IllegalArgumentException("support");
            if (output!=null && dy==0) {
                // Source fixe derrière la poudre d’entrée, hors des cases écrites.
                if (live && state.is(Blocks.REDSTONE_BLOCK)
                        && neighbor.equals(pos.offset(pos.subtract(output)).offset(pos.subtract(output)))) continue;
                if (state.is(Blocks.REDSTONE_WIRE)) {
                    if (distance==1 && !neighbor.equals(output) && !neighbor.equals(pos.offset(pos.subtract(output))))
                        unsafe();
                    wire(level,neighbor,live);
                    continue;
                }
                if (state.is(Blocks.TARGET) && distance==2 && neighbor.distManhattan(output)==1) {
                    quiet(level,neighbor,state,live);
                    continue;
                }
            }
            // Les parois en verre coloré portent les fils de la ROM verticale.
            inspect(level,neighbor,state,live);
        }
    }

    private static void quiet(ServerLevel level,@NonNull BlockPos pos,BlockState state,boolean live) {
        if (!state.canSurvive(Objects.requireNonNull(level),pos) || pending(level,pos,state.getBlock())
                || !live && (state.getValue(BlockStateProperties.POWER)!=0 || level.hasNeighborSignal(pos))) unsafe();
        var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if (chunk==null) throw new IllegalArgumentException("range");
        if (chunk.getBlockEntityNbt(pos)!=null || chunk.getBlockEntities().containsKey(pos)) unsafe();
    }

    private static void wire(ServerLevel level,@NonNull BlockPos pos,boolean live) {
        var state=level.getBlockState(pos);
        if (!state.is(Blocks.REDSTONE_WIRE)) unsafe();
        quiet(level,pos,state,live);
    }

    /** Les trois poudres et les deux bits convergents distinguent la paire des relais de transport. */
    private static void checkPair(@NonNull ServerLevel level,RomMemory memory,RomGrid.Cell cell,
                                  BlockState before,BlockState after,boolean live) {
        var grid=memory.grid();
        int address=cell.address(), bit=cell.index(), partner=grid.partner(address);
        var pos=cell.pos();
        var output=grid.output(address,bit);
        var opposite=grid.at(partner,bit);
        var step=output.subtract(pos);
        if (step.getY()!=0 || pos.distManhattan(output)!=1 || !opposite.equals(output.offset(step))
                || !output.equals(grid.output(partner,bit)) || grid.contains(output)) unsafe();
        if (memory.logical(address,bit,before)=='?' || memory.logical(address,bit,after)=='?'
                || memory.logical(partner,bit,level.getBlockState(opposite))=='?') unsafe();
        // Même un zéro plein doit pouvoir recevoir le répéteur prévu, des deux côtés.
        if (!memory.one().canSurvive(level,pos) || !memory.one().canSurvive(level,opposite))
            throw new IllegalArgumentException("support");
        wire(level,pos.subtract(step),live);
        wire(level,output,live);
        wire(level,opposite.offset(step),live);
        // La ligne commune continue perpendiculairement aux deux entrées.
        var side=step.getX()==0 ? Direction.EAST : Direction.SOUTH;
        if (!continues(level,output,side) && !continues(level,output,side.getOpposite())) unsafe();
    }

    private static boolean continues(ServerLevel level,@NonNull BlockPos output,@NonNull Direction side) {
        var state=level.getBlockState(output.relative(side));
        return state.is(Blocks.REDSTONE_WIRE) || state.is(Blocks.TARGET)
                || state.is(Blocks.REPEATER) && state.getValue(DiodeBlock.FACING).getAxis()==side.getAxis();
    }

    private static void inspect(@NonNull ServerLevel level, @NonNull BlockPos pos, BlockState state,boolean live) {
        if (!state.getFluidState().isEmpty()) unsafe();
        if (pending(level,pos,Blocks.REPEATER) && !(live && state.is(Blocks.REPEATER)) || pending(level,pos,Blocks.COMPARATOR)) unsafe();
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4,pos.getZ() >> 4);
        if (chunk == null) throw new IllegalArgumentException("range");
        // Même getBlockEntity(CHECK) peut matérialiser une entité en attente. Consulter les deux tables.
        if (chunk.getBlockEntityNbt(pos) != null) unsafe();
        var entity = chunk.getBlockEntities().get(pos);
        if (state.is(Blocks.COMPARATOR)) {
            if (!(entity instanceof ComparatorBlockEntity comparator) || comparator.isRemoved()
                    || comparator.getOutputSignal() != 0) unsafe();
        } else if (entity != null || state.hasBlockEntity()) unsafe();
        if (DiodeBlock.isDiode(state)) {
            diode(level,pos,state,live);
            return;
        }
        // Liste positive. Observer, piston, poudre, bloc en chute ou attaché ne sont
        // jamais tenus pour inertes au seul motif qu'ils n'émettent rien à cet instant.
        if (state.isAir() || RomMemory.supported(state)) return;
        if (state.getBlock().getClass() != Block.class || state.isSignalSource() || state.hasAnalogOutputSignal()
                || !state.isCollisionShapeFullBlock(level,pos)) unsafe();
    }

    private static boolean pending(ServerLevel level, @NonNull BlockPos pos, @NonNull Block block) {
        var ticks = level.getBlockTicks();
        return ticks.hasScheduledTick(pos,block) || ticks.willTickThisTick(pos,block);
    }

    private static void diode(@NonNull ServerLevel level, @NonNull BlockPos pos, BlockState state,boolean live) {
        if (!RomMemory.supported(physical(state,live)) || !state.canSurvive(level,pos)
                || !(live && state.is(Blocks.REPEATER)) && level.hasNeighborSignal(pos)) unsafe();
        if (state.getBlock() instanceof RepeaterBlock repeater && repeater.isLocked(level,pos,state)) unsafe();
        if (state.is(Blocks.COMPARATOR)) {
            // Le comparateur peut observer une source analogique à travers un bloc conducteur.
            var facing = state.getValue(DiodeBlock.FACING);
            if (facing == null) throw new IllegalArgumentException("unsafe");
            var near = pos.relative(facing);
            var far = near.relative(facing);
            if (level.getBlockState(near).hasAnalogOutputSignal() || level.getBlockState(far).hasAnalogOutputSignal()
                    || !level.getEntitiesOfClass(ItemFrame.class,new AABB(far)).isEmpty()) unsafe();
        }
    }

    /** Une seule mutation directe. L'appelant effectue aussi une relecture après stabilisation. */
    static boolean apply(ServerPlayer player, RomMemory memory, RomGrid.Cell cell,
                         BlockState before, BlockState after, String support) {
        return apply(player,memory,cell,before,after,support,null,false);
    }

    static boolean apply(ServerPlayer player,RomMemory memory,RomGrid.Cell cell,
                         BlockState before,BlockState after,String support,RomStation station,boolean live) {
        var pos=cell.pos();
        var level = player.level();
        var access = new RomAccess(level.getServer(),player.getUUID(),level.dimension(),Permissions.revision());
        if (access.authorize(true) != player) throw new IllegalArgumentException("rights");
        if (after == null) throw new IllegalArgumentException("unsafe");
        check(player,memory,cell,before,after,support,station,live);
        if (before == after) return true;
        if (!level.setBlockAndUpdate(pos,after)) return false;
        if (DiodeBlock.isDiode(after)) level.neighborChanged(pos,level.getBlockState(pos.below()).getBlock(),null);
        return physical(level.getBlockState(pos),live) == after;
    }

    private static void unsafe() { throw new IllegalArgumentException("unsafe"); }
}
