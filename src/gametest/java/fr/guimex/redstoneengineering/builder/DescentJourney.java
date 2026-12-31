package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import java.util.*;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import org.jspecify.annotations.NonNull;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import fr.guimex.redstoneengineering.builder.ProgressiveBus.*;
import fr.guimex.redstoneengineering.gametest.AutoDustScreenGameTest;

public class DescentJourney implements FabricClientGameTest {
    private final @NonNull BlockPos A,B;
    private final Layout row;
    private final int width;
    private final Mode strategy;

    public DescentJourney() {
        this(new BlockPos(11,100,13),new BlockPos(11,64,4),Layout.RIGHT);
    }

    DescentJourney(@NonNull BlockPos a,@NonNull BlockPos b,Layout layout) {
        this(a,b,layout,8,Mode.AUTO);
    }

    DescentJourney(@NonNull BlockPos a,@NonNull BlockPos b,Layout layout,int bits,Mode mode) {
        width=bits;
        strategy=mode;
        A=a;
        B=b;
        row=layout;
    }

    private void setup(MinecraftServer s) {
        var world=s.overworld();
        if (strategy==Mode.COMPACT) {
            world.setBlockAndUpdate(A.below(),Blocks.WOOL.pick(DyeColor.BLUE).defaultBlockState());
            return;
        }
        for (int i=0;i<width;i++) for (int j=0;j<=7;j++)
            for (var pos:List.of(A.east(i*2).south(j),B.east(i*2).north(j))) {
                world.setBlockAndUpdate(pos.below(),Blocks.WOOL.pick(DyeColor.BLUE).defaultBlockState());
                world.setBlockAndUpdate(pos,Blocks.REDSTONE_WIRE.defaultBlockState());
            }
    }
    private final class Bench {
        final Slices slices=new Slices();
        final Mode mode;
        Bench(Mode mode) { this.mode=mode; }
        Result result;
        Request request;
        void step(MinecraftServer s) {
            if (request==null) {
                var cfg=new Config(width,32,row,row,2,2,mode,true,true,true,
                        new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
                request=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension(),A,B,
                        Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,width,true,null,null,"",new Options(0,0,null,null,cfg));
            }
            long score=slices.scoringNanos, electric=slices.electricalNanos;
            long search=slices.searchNanos(), preview=slices.previewNanos();
            result=slices.advance(()->BuilderServer.run(s,request,0));
            score=slices.scoringNanos-score;
            electric=slices.electricalNanos-electric;
            System.out.println("R07J ns "+slices.steps()+" "+(slices.searchNanos()-search-score-electric)
                    +" "+score+" "+electric+" "+(slices.previewNanos()-preview));
            if (result!=null) System.out.println("R07I "+mode+" steps="+slices.steps()+" expanded="+slices.expanded()+
                    " searchUs="+slices.searchNanos()/1000+" previewUs="+slices.previewNanos()/1000+
                    " peakUs="+slices.peakNanos()/1000+" over="+slices.overruns()+" "+result.contacts().size()+" contacts "+result.report());
        }
    }

    private static volatile ServerTickEvents.@org.jspecify.annotations.Nullable EndTick observer;
    static {
        ServerTickEvents.END_SERVER_TICK.register(s->{
            var active=observer;
            if (active!=null) active.onEndTick(s);
        });
    }

    private static int power(MinecraftServer s,@NonNull BlockPos p) {
        return s.overworld().getBlockState(p).getValue(RedstoneWireBlock.POWER);
    }

    private final class Meter {
        int start,mask,previous,expected;
        final int[] front=new int[width];
        void drive(MinecraftServer s,int value) {
            start=s.getTickCount();
            previous=mask;
            mask=value;
            Arrays.fill(front,-1);
            observer=current->{if (current==s) tick(s);};
            for (int i=0;i<width;i++) s.overworld().setBlockAndUpdate(A.east(i*2).south().above(strategy==Mode.COMPACT?0:1),
                    ((mask&(1<<i))!=0?Blocks.REDSTONE_BLOCK:Blocks.AIR).defaultBlockState());
        }
        void tick(MinecraftServer s) {
            for (int i=0;i<width;i++) {
                boolean on=(mask&(1<<i))!=0;
                if ((power(s,B.east(i*2))>0)==on) {
                    if (front[i]<0) front[i]=s.getTickCount()-start;
                } else if (front[i]>=0) throw new AssertionError("transient "+i);
            }
        }
        void verify(MinecraftServer s) {
            observer=null;
            int[] outputs=new int[width];
            for (int i=0;i<width;i++) outputs[i]=power(s,B.east(i*2));
            System.out.println("R07I mask="+mask+" outputs="+Arrays.toString(outputs)+" GT="+Arrays.toString(front));

            for (int i=0;i<width;i++) {
                boolean on=(mask&(1<<i))!=0;
                if (power(s,B.east(i*2).relative(strategy==Mode.COMPACT?Direction.SOUTH:Direction.NORTH))!=Math.max(0,outputs[i]-1) || (outputs[i]>0)!=on || front[i]<0 || ((mask^previous)&(1<<i))!=0 && front[i]!=expected)
                    throw new AssertionError("bit "+i);
            }
        }
    }

    private static void photo(ClientGameTestContext game,TestServerContext server,String camera,String name) {
        server.runCommand("tp @a "+camera);
        game.waitTicks(24);
        game.takeScreenshot("R07I-"+name);
    }

    private static Status stage() { return Objects.requireNonNull(ProgressiveBus.status()); }

    private static void waitPhase(ClientGameTestContext game,Phase phase) {
        game.waitFor(_->stage().phase()==phase || !stage().active(),400);
        if (stage().phase()!=phase) throw new AssertionError(stage());
    }

    private Bench preview(ClientGameTestContext game,TestServerContext server,Mode mode) {
        var bench=new Bench(mode);
        for (int n=0;n<800 && bench.result==null;n++) {
            server.runOnServer(bench::step);
            game.waitTicks(1);
        }
        if (bench.result==null) throw new AssertionError("budget");
        var bounds=net.minecraft.world.level.levelgen.structure.BoundingBox.encapsulatingPositions(
                bench.result.ghosts().stream().map(Ghost::pos).toList());
        System.out.println("R07I bounds "+bounds+" stats="+bench.result.stats());
        return bench;
    }
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        int rights=Permissions.selected();
        try (var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            server.runCommand("setblock 22 106 22 glass");
            server.runCommand("tp @a 22 107 22");
            game.waitTicks(25);
            for (int y=60;y<=104;y+=4) server.runCommand("fill -10 "+y+" -35 65 "+(y+3)+" 48 air");
            server.runCommand("setblock 22 106 22 glass");
            server.runCommand("tp @a 22 107 22");
            if (strategy==Mode.COMPACT)
                for (int y=78;y<=129;y+=6) server.runCommand("fill 40 "+y+" -4 102 "+(y+5)+" 42 air");
            server.runCommand("time set noon");
            server.runCommand("weather clear");
            game.waitTicks(10);
            for (int repeat=0;repeat<(strategy==Mode.COMPACT?0:row==Layout.RIGHT?3:1);repeat++) {
                var free=preview(game,server,strategy);
                if (free.result.token()==0 || free.result.stats()==null || free.slices.expanded()!=0) throw new AssertionError(free.result.report());
            }
            server.runOnServer(this::setup);
            preview(game,server,strategy);
            var bench=preview(game,server,strategy);
            if (Boolean.getBoolean("routing.baseline")) {
                if (bench.slices.expanded()!=156000 || bench.result.token()!=0) throw new AssertionError("baseline changed");
                server.runCommand("fill 11 99 13 25 100 20 air");
                server.runCommand("fill 11 63 -3 25 64 4 air");
                var original=preview(game,server,strategy);
                server.runOnServer(s->BuilderServer.run(s,original.request,original.result.token()));
                waitPhase(game,Phase.DONE);
                server.runCommand("gamemode spectator @a");
                game.getInput().pressKey(InputConstants.KEY_F1);
                photo(game,server,strategy==Mode.COMPACT?"80 108 72 165 6":row==Layout.RIGHT?"55 94 48 146 12":"67 91 55 130 9","before-free");
                game.getInput().pressKey(InputConstants.KEY_F1);
                return;
            }
            if (bench.result.token()==0 || !bench.result.contacts().isEmpty()) throw new AssertionError(bench.result.report());
            server.runOnServer(s->System.out.println("R07I "+BuilderServer.run(s,bench.request,bench.result.token()).report()));
            waitPhase(game,Phase.DONE);
            System.out.println("R07I built "+stage());
            if (stage().writes()!=bench.result.stats().blocks()) throw new AssertionError(stage());
            server.runOnServer(s->{
                var seen=new HashSet<BlockPos>();
                for (var ghost:bench.result.ghosts()) {
                    var state=s.overworld().getBlockState(ghost.pos());
                    boolean matches=ghost.output()!=null
                            ?state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.DELAY)==ghost.delay()
                                && state.getValue(DiodeBlock.FACING).getOpposite()==ghost.output()
                            :ghost.low()?state.is(Blocks.REDSTONE_WIRE):state.is(Blocks.WOOL.pick(DyeColor.BLUE));
                    if (!matches || !seen.add(ghost.pos())) throw new AssertionError(ghost+" "+state);
                }
                if (seen.size()!=stage().writes()) throw new AssertionError(seen.size());
                System.out.println("R07J matched ghosts="+seen.size());
            });
            server.runCommand("gamemode spectator @a");
            game.getInput().pressKey(InputConstants.KEY_F1);
            photo(game,server,strategy==Mode.COMPACT?"80 108 72 165 6":row==Layout.RIGHT?"55 94 48 146 12":"67 91 55 130 9","off");
            if (strategy==Mode.COMPACT) server.runOnServer(s->{
                for (int i=0;i<width;i++) {
                    var q=B.east(i*2).south();
                    if (!s.overworld().getBlockState(q).isAir() || !s.overworld().getBlockState(q.below()).isAir())
                        throw new AssertionError("output obstructed");
                    s.overworld().setBlockAndUpdate(q.below(),Blocks.STONE.defaultBlockState());
                    s.overworld().setBlockAndUpdate(q,Blocks.REDSTONE_WIRE.defaultBlockState());
                }
            });
            var meter=new Meter();
            meter.expected=2*bench.result.stats().high();
            if (bench.slices.expanded()!=0 || bench.result.stats().low()!=bench.result.stats().high()
                    || row==Layout.RIGHT && meter.expected!=10) throw new AssertionError(bench.result.report());
            boolean photographed=false;
            int all=(1<<width)-1;
            var masks=new ArrayList<>(List.of(0,all,all&0xAAAA,all&0x5555));
            for (int bit=0;bit<width;bit++) masks.add(1<<bit);
            masks.add(all);
            for (int bit=0;bit<width;bit++) {
                masks.add(all^(1<<bit));
                masks.add(all);
            }
            masks.add(0);
            for (int mask:masks) {
                server.runOnServer(s->meter.drive(s,mask));
                game.waitTicks(Math.max(40,meter.expected+8));
                server.runOnServer(meter::verify);
                if (mask==all && !photographed) {
                    photographed=true;
                    photo(game,server,strategy==Mode.COMPACT?"80 108 72 165 6":row==Layout.RIGHT?"55 94 48 146 12":"67 91 55 130 9","on");
                    photo(game,server,strategy==Mode.COMPACT?"68 145 43 159 32":row==Layout.RIGHT?"23 110 24 164 36":"36 116 42 160 32","A");
                    photo(game,server,strategy==Mode.COMPACT?"68 92 44 159 20":row==Layout.RIGHT?"14 70 -9 -17 22":"34 74 9 0 25","B");
                }
            }
            photo(game,server,strategy==Mode.COMPACT?"80 108 72 165 6":row==Layout.RIGHT?"55 94 48 146 12":"67 91 55 130 9","shutdown");
            game.getInput().pressKey(InputConstants.KEY_F1);
        } finally {
            observer=null;
            if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
        }
    }
}