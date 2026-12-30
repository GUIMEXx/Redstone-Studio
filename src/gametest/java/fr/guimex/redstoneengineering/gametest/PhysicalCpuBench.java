package fr.guimex.redstoneengineering.gametest;

import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.lab.Cpu;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Banc de l'alpha 5 sur deux mots, isolé du mod dans le monde jetable Fabric.
 * Un arrêt inhibe la lecture de ce mot et des suivants. L'accumulateur plafonne à 15. */
final class PhysicalCpuBench {
    private final ServerLevel level;

    private PhysicalCpuBench(ServerLevel level) { this.level=level; }

    private static @NonNull BlockPos pos(int x,int z) { return new BlockPos(x,151,z); }
    private void set(int x,int z,BlockState s) { level.setBlockAndUpdate(pos(x,z),Objects.requireNonNull(s)); }
    private void wire(int x,int z) { set(x,z,REDSTONE_WIRE.defaultBlockState()); }
    private void relay(int x,int z,Direction back,int delay) {
        set(x,z,REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING,back).setValue(RepeaterBlock.DELAY,delay));
    }
    private void sub(int x,int z,Direction back) {
        set(x,z,COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING,back).setValue(ComparatorBlock.MODE,ComparatorMode.SUBTRACT));
    }
    private void code(int x, boolean halt) {
        set(x,-8,LEVER.defaultBlockState().setValue(LeverBlock.FACE,AttachFace.FLOOR).setValue(LeverBlock.POWERED,halt));
    }
    private void constant(int x,int z,int n) {
        if (n<0 || n>15) throw new AssertionError("ROM");
        if (!(level.getBlockEntity(pos(x,z)) instanceof Container bin)) throw new AssertionError("Tonneau absent");
        bin.clearContent();
        for(int i=0;i<Math.ceil((n-1)*27.0/14);i++) bin.setItem(i,new ItemStack(Items.WOODEN_SWORD));
        bin.setChanged();
        level.updateNeighbourForOutputSignal(pos(x,z), BARREL);
    }
    private void build() {
        for(int x=-10;x<=9;x++) for(int z=-10;z<=10;z++)
            if (!level.getBlockState(pos(x,z)).isAir() || !level.getBlockState(pos(x,z).below()).isAir())
                throw new IllegalStateException("Plateforme non vide");
        for(int x=-10;x<=9;x++) for(int z=-10;z<=10;z++) level.setBlockAndUpdate(pos(x,z).below(),SMOOTH_STONE.defaultBlockState());
        // Une ligne à retard donne l'adresse active. Une instruction HALT bloque tous les étages suivants.
        for(int x:new int[]{3,-3}) {
            code(x,false);
            relay(x,-7,NORTH,1);
            sub(x,-6,EAST);
        }
        wire(2,-6);
        relay(1,-6,EAST,4);
        wire(0,-6);
        relay(-1,-6,EAST,4);
        wire(-2,-6);
        for(int x=-4;x>=-7;x--) wire(x,-6);
        for(int z=-5;z<=6;z++) {
            if(z==-4 || z==0) relay(-7,z,NORTH,4); else wire(-7,z);
        }
        for(int x=-6;x<=-2;x++) wire(x,6);
        // Le front ouvre successivement les portes de lecture des deux mots.
        wire(2,-5);
        relay(2,-4,NORTH,1);
        set(2,-3,STONE.defaultBlockState());
        set(2,-2,REDSTONE_WALL_TORCH.defaultBlockState().setValue(RedstoneWallTorchBlock.FACING,SOUTH));
        relay(2,-1,NORTH,1);
        set(3,0,BARREL.defaultBlockState());
        sub(2,0,EAST);
        wire(1,0);
        relay(-2,5,SOUTH,1);
        set(-2,4,STONE.defaultBlockState());
        set(-2,3,REDSTONE_WALL_TORCH.defaultBlockState().setValue(RedstoneWallTorchBlock.FACING,NORTH));
        relay(-2,2,SOUTH,1);
        set(-3,1,BARREL.defaultBlockState());
        sub(-2,1,WEST);
        wire(-1,1);
        // OUT = 15 - max(0,(15-A)-B). La somme ne déborde pas sur les six programmes.
        set(0,-1,REDSTONE_BLOCK.defaultBlockState());
        sub(0,0,NORTH);
        sub(0,1,NORTH);
        set(0,2,COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING,NORTH));
        set(-1,3,REDSTONE_BLOCK.defaultBlockState());
        sub(0,3,WEST);
        wire(1,3);
        set(2,3,REDSTONE_LAMP.defaultBlockState());
    }
    private int power(int x,int z) {return level.getBlockState(pos(x,z)).getValue(BlockStateProperties.POWER);}

    /** Banc arithmétique isolé. Le comparateur borne la différence à zéro. */
    static void subtract(TestServerContext server) {
        server.runCommand("fill -4 150 -4 4 150 4 stone");
        server.runCommand("fill -4 151 -4 4 153 4 air");
        server.runCommand("tp @a 0.5 151 3.5");
        server.runOnServer(s -> {
            var bench=new PhysicalCpuBench(s.overworld());
            bench.set(-1,0,BARREL.defaultBlockState());
            bench.set(0,-2,BARREL.defaultBlockState());
            bench.set(0,-1,COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING,NORTH));
            bench.sub(0,0,WEST);
            bench.wire(1,0);
        });
        var cpu=new Cpu();
        for (int[] pair:new int[][]{{10,5},{5,10},{12,12}}) {
            int a=pair[0], b=pair[1];
            cpu.write(Cpu.Image.program(cpu.read().profile(),
                    "LDI R2 "+a+"; LDI R3 "+b+"; SUB R2 R3; OUT R2; HALT"),true);
            cpu.run(2);
            if (cpu.pc()!=2 || cpu.register(2)!=a || cpu.register(3)!=b)
                throw new AssertionError("opérandes SUB");
            cpu.step();
            cpu.step();
            if (cpu.phase()!=Cpu.Phase.EXECUTE || cpu.register(2)!=a)
                throw new AssertionError("écriture anticipée");
            cpu.step();
            if (cpu.phase()!=Cpu.Phase.FETCH || cpu.register(2)!=((a-b)&65535))
                throw new AssertionError("fin SUB");
            cpu.run(-1);
            server.runOnServer(s -> {
                var bench=new PhysicalCpuBench(s.overworld());
                bench.constant(-1,0,a);
                bench.constant(0,-2,b);
            });
            waitTicks(server,12);
            server.runOnServer(s -> {
                int out=new PhysicalCpuBench(s.overworld()).power(1,0);
                if (out!=Math.max(0,a-b) || cpu.output()!=((a-b)&65535) || !cpu.halted())
                    throw new AssertionError("SUB "+a+" - "+b+" physique="+out+" CPU="+cpu.output());
                LogUtils.getLogger().info("SUB {} - {} physique={} CPU={}",a,b,out,cpu.output());
            });
        }
    }

    static void run(ClientGameTestContext game,TestServerContext server) {
        server.runOnServer(s -> new PhysicalCpuBench(s.overworld()).build());
        server.runCommand("tp @a -1.5 151 9.5 180 32");
        for (int[] row:new int[][]{{10,5,0,0},{10,5,0,1},{10,5,1,0},{3,5,0,0},{6,7,0,0},{7,4,0,0}}) {
            int a=row[0], b=row[1];
            boolean stopFirst=row[2]!=0, stopSecond=row[3]!=0;
            String source=stopFirst ? "HALT" : "LDI R0 "+a+"; "+
                    (stopSecond ? "OUT R0; HALT" : "LDI R1 "+b+"; ADD R0 R1; OUT R0; HALT");
            var cpu=new Cpu();
            var image=Cpu.Image.program(cpu.read().profile(),source);
            cpu.write(image,true);
            if (!cpu.read().equals(image)) throw new AssertionError("Programme "+source);
            cpu.instruction();
            int first=cpu.register(0), second=stopFirst || stopSecond ? 0 : b;
            cpu.run(-1);
            if (first!=(stopFirst?0:a) || !cpu.halted() || cpu.output()!=first+second || cpu.register(0)!=cpu.output())
                throw new AssertionError("Simulation "+source);

            server.runOnServer(s -> s.overworld().setBlockAndUpdate(pos(4,-6),AIR.defaultBlockState()));
            waitTicks(server,68);
            server.runOnServer(s -> {
                var bench=new PhysicalCpuBench(s.overworld());
                bench.code(3,stopFirst);
                bench.code(-3,stopSecond);
                bench.constant(3,0,a);
                bench.constant(-3,1,b);
            });
            waitTicks(server,12);
            sample(server,source,"RESET",0,0,0);
            server.runOnServer(s -> s.overworld().setBlockAndUpdate(pos(4,-6),REDSTONE_BLOCK.defaultBlockState()));
            // Seule la redstone vanilla pilote les lectures après le départ.
            waitTicks(server,26);
            sample(server,source,"A",first,0,first);
            waitTicks(server,40);
            sample(server,source,"OUT",first,second,cpu.output());
            if (cpu.output()==15) game.takeScreenshot("processeur-physique-15");
        }
    }

    private static void waitTicks(TestServerContext server,int ticks) {
        long[] end={0};
        server.runOnServer(s -> end[0]=s.overworld().getGameTime()+ticks);
        server.waitFor(s -> s.overworld().getGameTime()>=end[0],ticks+80);
    }

    private static void sample(TestServerContext server,String source,String step,int a,int b,int out) {
        server.runOnServer(s -> {
            var bench=new PhysicalCpuBench(s.overworld());
            int pa=bench.power(1,0), pb=bench.power(-1,1), value=bench.power(1,3);
            LogUtils.getLogger().info("{} · {} · A={} B={} OUT={} à GT {}",source,step,pa,pb,value,s.overworld().getGameTime());
            if (pa!=a || pb!=b || value!=out)
                throw new AssertionError(source+" "+step+" attendu "+a+"/"+b+"/"+out+" obtenu "+pa+"/"+pb+"/"+value);
        });
    }
}
