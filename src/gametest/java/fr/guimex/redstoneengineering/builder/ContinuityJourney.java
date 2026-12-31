package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import org.jspecify.annotations.NonNull;
import java.util.*;

public final class ContinuityJourney implements FabricClientGameTest {
    private static final int[] LENGTHS={0,1,5,10,12,13,14,15,16};
    private static final boolean baseline=Boolean.getBoolean("route.before");
    private static void place(ServerLevel world,@NonNull BlockPos p,@NonNull Direction dir,boolean diode) {
        world.setBlockAndUpdate(p.below(),Blocks.WOOL.pick(DyeColor.LIGHT_GRAY).defaultBlockState());
        world.setBlockAndUpdate(p,diode?Objects.requireNonNull(Blocks.REPEATER.defaultBlockState()
                .<Direction,Direction>setValue(DiodeBlock.FACING,dir.getOpposite())):Blocks.REDSTONE_WIRE.defaultBlockState());
    }
    private record Row(@NonNull BlockPos a,@NonNull BlockPos b,@NonNull Direction dir,int up,int down) {
        @NonNull BlockPos source() { return a.relative(dir,-up-2); }
        @NonNull BlockPos receiver() { return b.relative(dir,down+1); }
        void setup(ServerLevel world) {
            for(int i=0;i<=up+1;i++) place(world,a.relative(dir,-i),dir,i>up);
            for(int i=0;i<=down+1;i++) place(world,b.relative(dir,i),dir,i>down);
        }
        void set(ServerLevel world,boolean on) {
            world.setBlockAndUpdate(source(),(on?Blocks.REDSTONE_BLOCK:Blocks.AIR).defaultBlockState());
        }
        boolean read(ServerLevel world) {
            return world.getBlockState(receiver()).getValue(RepeaterBlock.POWERED);
        }
    }
    private static Request request(MinecraftServer s,Row row,int width,Layout axis) {
        return request(s,row,width,axis,axis==Layout.UP?3:2);
    }
    private static Request request(MinecraftServer s,Row row,int width,Layout axis,int pitch) {
        var cfg=new Config(width,32,axis,axis,pitch,2,Mode.SHORT,true,false,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        return new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension(),
                row.a,row.b,Tool.BUS,row.dir,1,false,DyeColor.BLUE,width,true,null,null,"",new Options(0,0,null,null,cfg));
    }
    private static int power(ServerLevel w,@NonNull BlockPos p) {
        return w.getBlockState(p).getValue(RedstoneWireBlock.POWER);
    }
    private static void matrix(ClientGameTestContext game,TestServerContext server) {
        var rows=new ArrayList<Row>();
        for(int d:new int[]{1,-1}) for(int i=0;i<LENGTHS.length;i++) {
            var a=new BlockPos(-4*d,d==1?190:198,(i-4)*3);
            int n=LENGTHS[i];
            rows.add(new Row(a,a.east(8*d),d==1?Direction.EAST:Direction.WEST,n,n));
        }
        server.runOnServer(s->rows.forEach(r->{r.setup(s.overworld());r.set(s.overworld(),r.dir==Direction.WEST);}));
        game.waitTicks(8);
        var accepted=new ArrayList<Row>();
        for (var row:rows) server.runOnServer(s->{
            var r=request(s,row,1,Layout.SOUTH);
            var p=BuilderServer.run(s,r,0);
            System.out.println("K PLAN "+row.dir+" n="+row.up+" "+p.report());
            if (!baseline && (p.token()!=0)!=(row.up<15)) throw new AssertionError(row+" "+p.report());
            if (p.token()==0) return;
            var reply=BuilderServer.run(s,r,p.token());
            if (!reply.report().contains("appliqué")) throw new AssertionError(reply.report());
            accepted.add(row);
        });
        server.runOnServer(s->accepted.forEach(r->r.set(s.overworld(),true)));
        game.waitTicks(14);
        server.runOnServer(s->{
            var world=s.overworld();
            for(var row:accepted) {
                System.out.println("K READ "+row.dir+" n="+row.up+" A="+power(world,row.a)+" B="+power(world,row.b)
                        +" last="+power(world,row.receiver().relative(row.dir,-1))+" receiver="+row.read(world));
                if (!baseline && (!row.read(world) || power(world,row.a)!=15-row.up)) throw new AssertionError(row);
            }
        });
        server.runCommand("gamemode spectator @a");
        game.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);
        server.runCommand("tp @a 0 218 0 180 90");
        game.waitTicks(18);
        game.takeScreenshot(baseline?"K-before":"K-after");
        server.runCommand("tp @a 0 196 8 180 36");
        game.waitTicks(15);
        game.takeScreenshot("K-dark-input");
        game.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);
    }
    private static void shapes(ClientGameTestContext game,TestServerContext server) {
        var receivers=new ArrayList<BlockPos>();
        var sources=new ArrayList<Row>();
        for(int shape=0;shape<6;shape++) {
            int form=shape;
            var a=new BlockPos(-4,150+shape*5,0);
            var b=a.east(8);
            var row=new Row(a,b,Direction.EAST,0,0);
            sources.add(row);
            server.runOnServer(s->{
                var world=s.overworld();
                place(world,a,Direction.EAST,false);
                place(world,a.west(),Direction.EAST,true);
                place(world,b,Direction.EAST,false);
                if (form==4) {
                    var existing=request(s,new Row(b,b.east(20),Direction.EAST,0,0),1,Layout.SOUTH);
                    var plan=BuilderServer.run(s,existing,0);
                    if (plan.token()==0 || !BuilderServer.run(s,existing,plan.token()).report().contains("appliqué"))
                        throw new AssertionError(plan.report());
                    place(world,b.east(21),Direction.EAST,true);
                    receivers.add(b.east(21));
                } else {
                    for (int j=1;j<=13;j++) {
                        var dir=form<2?Direction.NORTH:Direction.EAST;
                        var pos=b.relative(dir,j).above(j>=4 && form==2?1:j>=4 && form==3?-1:0);
                        place(world,pos,dir,j==13);
                        if (j==13) receivers.add(pos);
                    }
                    if (form==1) {
                        for (int j=1;j<=6;j++) place(world,b.south(j),Direction.SOUTH,j==6);
                        receivers.add(b.south(6));
                    }
                }
            });
            game.waitTicks(4);
            server.runOnServer(s->{
                var world=s.overworld();
                var r=request(s,row,1,Layout.SOUTH);
                var p=BuilderServer.run(s,r,0);
                if (p.token()==0) throw new AssertionError(p.report());
                if (form==1 && !baseline) {
                    System.out.println("K T "+p.report());
                    if (p.report().contains("inconnue") || !p.report().contains("portée non garantie"))
                        throw new AssertionError("known source with branched load: "+p.report());
                }
                if (form==5 && !baseline) {
                    var q=b.east(13);
                    world.setBlockAndUpdate(q,Blocks.AIR.defaultBlockState());
                    var refused=BuilderServer.run(s,r,p.token());
                    if (!world.getBlockState(a.east()).isAir() || refused.report().contains("appliqué"))
                        throw new AssertionError("stale receiver");
                    System.out.println("K STALE "+refused.report());
                    place(world,q,Direction.EAST,true);
                    p=BuilderServer.run(s,r,0);
                }
                var before=world.getBlockState(b);
                var applied=BuilderServer.run(s,r,p.token(),true);
                if (!applied.report().contains("appliqué")) throw new AssertionError(applied.report());
                System.out.println("K SHAPE "+form+" contacts="+p.contacts().size()+" B="+before+" -> "+world.getBlockState(b));
                row.set(world,true);
            });
        }
        game.waitTicks(16);
        server.runOnServer(s->{
            var world=s.overworld();
            for(var p:receivers) {
                var state=world.getBlockState(Objects.requireNonNull(p));
                System.out.println("K DEVICE "+p+" "+state);
                if (!baseline && !state.getValue(RepeaterBlock.POWERED)) throw new AssertionError(p);
            }
            sources.forEach(r->r.set(world,false));
        });
        game.waitTicks(14);
        server.runOnServer(s->{
            var world=s.overworld();
            for(var p:receivers) if (world.getBlockState(Objects.requireNonNull(p)).getValue(RepeaterBlock.POWERED))
                throw new AssertionError("backfeed "+p);
            var row=new Row(new BlockPos(-4,181,0),new BlockPos(4,181,0),Direction.EAST,1,15);
            row.setup(world);
            var rejected=BuilderServer.run(s,request(s,row,1,Layout.SOUTH),0);
            System.out.println("K TOO FAR "+rejected.report());
            if (!baseline && rejected.token()!=0) throw new AssertionError("downstream");
        });
    }

    private static void branches(ClientGameTestContext game,TestServerContext server) {
        var a=new BlockPos(-4,138,0);
        var b=a.east(24);
        var c=a.east(10).north(16);
        var row=new Row(a,b,Direction.EAST,0,1);
        server.runOnServer(s->{
            var world=s.overworld();
            row.setup(world);
            for (int i=0;i<=15;i++) place(world,c.north(i),Direction.NORTH,i==15);
        });
        game.waitTicks(4);
        server.runOnServer(s->{
            var cfg=new Config(1,32,Layout.UP,Layout.UP,2,2,Mode.SHORT,true,true,true,
                    new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),c,null,false);
            var r=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension(),
                    a,b,Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,1,true,null,null,"",new Options(0,0,null,null,cfg));
            var p=BuilderServer.run(s,r,0);
            if (p.token()==0 || !p.contacts().isEmpty()) throw new AssertionError(p.report());
            System.out.println("K COPY "+p.report());
            var reply=BuilderServer.run(s,r,p.token());
            if (ProgressiveBus.status()==null && !reply.report().contains("appliqué")) throw new AssertionError(reply.report());
        });
        if (ProgressiveBus.status()!=null) {
            game.waitFor(_->!ProgressiveBus.status().active(),300);
            var status=Objects.requireNonNull(ProgressiveBus.status());
            if (status.phase()!=ProgressiveBus.Phase.DONE) throw new AssertionError(status);
            server.runOnServer(s->ProgressiveBus.control(s,status.id(),ProgressiveBus.Action.CLOSE));
        }
        for(boolean on:new boolean[]{true,false}) {
            server.runOnServer(s->row.set(s.overworld(),on));
            game.waitTicks(22);
            server.runOnServer(s->{
                var level=s.overworld();
                System.out.println("K COPY active="+on+" B="+power(level,b)+" C="+power(level,c)+" last="+power(level,c.north(14)));
                if (row.read(level)!=on || level.getBlockState(c.north(15)).getValue(RepeaterBlock.POWERED)!=on)
                    throw new AssertionError("C");
            });
        }
        server.runOnServer(s->{
            var first=new Row(a.above(6),a.above(6).east(8),Direction.EAST,1,6);
            var second=new Row(first.a.south(2),first.b.south(2),Direction.EAST,1,6);
            first.setup(s.overworld());
            second.setup(s.overworld());
            place(s.overworld(),first.b.east(4).south(),Direction.EAST,false);
            var result=BuilderServer.run(s,request(s,first,2,Layout.SOUTH),0);
            System.out.println("K SHORT "+result.report());
            if (result.token()!=0 || !result.report().contains("reliées entre bits")) throw new AssertionError(result.report());
        });
    }

    private static volatile net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.@org.jspecify.annotations.Nullable EndTick meter;
    static {
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(s->{
            var active=meter;
            if (active!=null) active.onEndTick(s);
        });
    }

    private static final class Bank {
        final List<Row> rows=new ArrayList<>();
        final int width;
        final Layout axis;
        final int[] output,front;
        int delay,previous,mask;
        final int pitch;
        Bank(int width,int y) { this(width,y,width==4?3:2); }
        Bank(int width,int y,int pitch) {
            this.pitch=pitch;
            this.width=width;
            axis=width<=4?Layout.UP:Layout.SOUTH;
            front=new int[width];
            output=new int[width];
            for(int i=0;i<width;i++) {
                var a=new BlockPos(-4,y+(axis==Layout.UP?i*pitch:0),axis==Layout.UP?0:i*2-31);
                rows.add(new Row(a,a.east(8),Direction.EAST,LENGTHS[i%7],LENGTHS[(i+3)%7]));
            }
        }
        void build(MinecraftServer s) {
            var r=request(s,rows.getFirst(),width,axis,pitch);
            long start=System.nanoTime();
            var preview=BuilderServer.run(s,r,0);
            long previewUs=(System.nanoTime()-start)/1000;
            System.out.println("L CONTACT "+preview.contacts());
            if (preview.token()==0 || !preview.contacts().isEmpty()) throw new AssertionError(preview.report()+preview.contacts());
            var stats=Objects.requireNonNull(preview.stats());
            delay=4+2*stats.high();
            for(int i=0;i<width;i++) {
                var row=rows.get(i);
                int signal=15-row.up;
                boolean relay=false;
                for(int x=1;x<=8;x++) {
                    var q=row.a.east(x);
                    boolean here=preview.ghosts().stream().anyMatch(g->g.pos().equals(q) && g.output()==Direction.EAST);
                    signal=here||relay?15:signal-1;
                    relay=here;
                }
                output[i]=signal;
                if (signal<=row.down) throw new AssertionError(row);
            }
            System.out.println("K BANK bits="+width+" previewUs="+previewUs+" stats="+stats);
            var result=BuilderServer.run(s,r,preview.token());
            if (ProgressiveBus.status()==null && !result.report().contains("appliqué")) throw new AssertionError(result.report());
        }
        void drive(MinecraftServer s,int value) {
            previous=mask;
            mask=value;
            Arrays.fill(front,-1);
            for (int i=0;i<width;i++) rows.get(i).set(s.overworld(),(mask&(1<<i))!=0);
        }
        void sample(ServerLevel world,int elapsed) {
            for(int i=0;i<width;i++) {
                boolean wanted=(mask&(1<<i))!=0;
                if (rows.get(i).read(world)==wanted) {
                    if (front[i]<0) front[i]=elapsed;
                } else if (front[i]>=0) throw new AssertionError("glitch "+i);
            }
        }
        void verify(ServerLevel world) {
            for(int i=0;i<width;i++) {
                var row=rows.get(i);
                boolean on=(mask&(1<<i))!=0;
                int predicted=on?output[i]-row.down:0;
                int actual=power(world,row.receiver().west());
                int atB=power(world,row.b);
                boolean locked=false;
                for(int x=-row.up-1;x<=9+row.down;x++) {
                    var state=world.getBlockState(row.a.east(x));
                    if (state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.LOCKED)) locked=true;
                }
                System.out.println("L DATA "+width+" "+pitch+" "+mask+" "+i+" "+power(world,row.a)+" "+atB+" "+output[i]+" "+locked);
                if (locked || atB!=(on?output[i]:0) || power(world,row.a)!=(on?15-row.up:0)) throw new AssertionError("power or lock "+i);
                System.out.println("K BIT "+width+" "+mask+" "+i+" "+predicted+" "+actual+" "+row.read(world)+" "+front[i]+" "+delay);
                if (row.read(world)!=on || actual!=predicted || front[i]<0 ||
                        ((previous^mask)&(1<<i))!=0 && front[i]!=delay)
                    throw new AssertionError("receiver "+width+"/"+i+" GT "+front[i]+" expected "+delay);
            }
        }
    }

    private static void compact(ClientGameTestContext game,TestServerContext server) {
        var bank=new Bank(4,226,2);
        server.runOnServer(s->bank.rows.forEach(row->row.setup(s.overworld())));
        game.waitTicks(5);
        server.runCommand("setblock 6 232 11 glass");
        server.runCommand("tp @a 6 233 11 151 19");
        game.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);
        game.waitTicks(14);
        game.takeScreenshot("L-ports");
        server.runOnServer(bank::build);
        int[] start={0};
        for(int value:new int[]{0,15,5,10,1,2,4,8,14,13,11,7,0}) {
            server.runOnServer(s->{
                bank.drive(s,value);
                start[0]=s.getTickCount();
                meter=current->{if(current==s) bank.sample(s.overworld(),s.getTickCount()-start[0]);};
            });
            server.waitFor(s->s.getTickCount()-start[0]>=12,60);
            server.runOnServer(s->{meter=null;bank.verify(s.overworld());});
            if (value==5) game.takeScreenshot("L-active");
        }
        game.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);
        server.runCommand("tp @a 0 221 0");
        server.runCommand("gamemode creative @a");
        game.waitTicks(10);
    }

    private static void banks(ClientGameTestContext game,TestServerContext server) {
        var banks=new ArrayList<Bank>();
        int y=226;
        for(int width:new int[]{2,4,8,14,16,24,32}) {
            var bank=width==2?new Bank(2,202,4):new Bank(width,width==4?210:y);
            banks.add(bank);
            if (width!=2) y+=12;
            server.runOnServer(s->bank.rows.forEach(row->row.setup(s.overworld())));
            game.waitTicks(4);
            server.runOnServer(bank::build);
            if (ProgressiveBus.status()!=null) {
                game.waitFor(_->!ProgressiveBus.status().active(),300);
                var state=Objects.requireNonNull(ProgressiveBus.status());
                if (state.phase()!=ProgressiveBus.Phase.DONE) throw new AssertionError(state);
                server.runOnServer(s->ProgressiveBus.control(s,state.id(),ProgressiveBus.Action.CLOSE));
            }
        }
        int[] start={0};
        var masks=new ArrayList<>(List.of(0,-1,0x55555555,0xaaaaaaaa,0));
        for(int i=0;i<32;i++) masks.add(1<<i);
        var random=new Random(71012);
        for(int i=0;i<8;i++) masks.add(random.nextInt());
        for(int i=0;i<32;i++) masks.add(~(1<<i));
        masks.add(0);
        for(int value:masks) {
            server.runOnServer(s->{
                banks.forEach(b->b.drive(s,value));
                start[0]=s.getTickCount();
                meter=current->{if(current==s) banks.forEach(b->b.sample(s.overworld(),s.getTickCount()-start[0]));};
            });
            server.waitFor(s->s.getTickCount()-start[0]>=12,60);
            server.runOnServer(s->{meter=null;banks.forEach(b->b.verify(s.overworld()));});
        }
        // Impulsion de quatre ticks, observée derrière le relais récepteur.
        server.runOnServer(s->{
            start[0]=s.getTickCount();
            banks.forEach(b->b.drive(s,-1));
            meter=current->{
                if (current!=s) return;
                int t=s.getTickCount()-start[0];
                if (t==4) banks.forEach(b->b.drive(s,0));
                for (var b:banks) for(var row:b.rows)
                    if (row.read(s.overworld())!=(t>=b.delay && t<b.delay+4)) throw new AssertionError("pulse "+t+" "+row);
            };
        });
        server.waitFor(s->s.getTickCount()-start[0]>=16,60);
        meter=null;
        System.out.println("K PULSE 4 GT OK");
        for (int length:new int[]{1,2,6}) {
            server.runOnServer(s->{
                start[0]=s.getTickCount();
                banks.forEach(b->b.drive(s,-1));
                meter=current->{
                    if (current!=s) return;
                    int t=s.getTickCount()-start[0];
                    if (t==length) banks.forEach(b->b.drive(s,0));
                    int active=0;
                    for (var b:banks) for(var row:b.rows) {
                        boolean on=row.read(s.overworld());
                        if (on) active++;
                        if (length==6 && on!=(t>=b.delay && t<b.delay+length)) throw new AssertionError("long pulse "+t);
                        if (t>=18 && on) throw new AssertionError("stuck receiver");
                    }
                    System.out.println("L PULSE "+length+" "+t+" "+active);
                };
            });
            server.waitFor(s->s.getTickCount()-start[0]>=19,60);
            meter=null;
        }
    }

    private static void sideTap(ClientGameTestContext game,TestServerContext server) {
        server.runCommand("tp @a -9 146 -575");
        game.waitTicks(35);
        var a=new BlockPos(-9,128,-567);
        var b=new BlockPos(-9,138,-583);
        var cfg=new Config(1,32,Layout.DOWN,Layout.DOWN,2,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        server.runOnServer(s->{
            var world=s.overworld();
            var r=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),world.dimension(),
                    a,b,Tool.BUS,Direction.NORTH,1,false,DyeColor.BLUE,1,true,null,null,"",new Options(0,0,null,null,cfg));
            for(int i=0;i<=11;i++) place(world,a.east(i),Direction.WEST,i==11);
            var direct=BuilderServer.run(s,r,0);
            System.out.println("K TAP direct "+direct.report());
            if (direct.token()==0) throw new AssertionError(direct.report());
            for(int i=1;i<=5;i++) place(world,a.west(i),Direction.WEST,i==5);
            var p=BuilderServer.run(s,r,0);
            System.out.println("K TAP fork "+p.report());
            if (p.token()==0) throw new AssertionError(p.report());
            var reply=BuilderServer.run(s,r,p.token(),true);
            if (!reply.report().contains("appliqué")) throw new AssertionError(reply.report());
        });
        for(boolean active:new boolean[]{true,false}) {
            server.runOnServer(s->s.overworld().setBlockAndUpdate(a.east(12),
                    (active?Blocks.REDSTONE_BLOCK:Blocks.AIR).defaultBlockState()));
            game.waitTicks(30);
            server.runOnServer(s->{
                var world=s.overworld();
                boolean old=world.getBlockState(a.west(5)).getValue(RepeaterBlock.POWERED);
                boolean added=power(world,b)>0;
                System.out.println("K TAP on="+active+" A="+power(world,a)+" B="+power(world,b)+" old="+old+" new="+added);
                if (old!=active || added!=active || power(world,a)!=(active?5:0)) throw new AssertionError("tap");
            });
        }
    }

    private static void stackedTaps(ClientGameTestContext game,TestServerContext server) {
        var a=new BlockPos(-33,128,-567);
        var b=new BlockPos(-33,138,-583);
        var cfg=new Config(4,32,Layout.DOWN,Layout.DOWN,2,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        var slices=new Slices();
        BuilderServer.Result[] preview={null};
        server.runOnServer(s->{
            var world=s.overworld();
            for(int bit=0;bit<4;bit++) {
                for(int x=-5;x<=11;x++) place(world,a.below(2*bit).east(x),Direction.WEST,x==-5 || x==11);
                for(int x=-5;x<=0;x++) place(world,b.below(2*bit).east(x),Direction.WEST,x==-5);
            }
            world.setBlockAndUpdate(a.below(2).east(12),Blocks.REDSTONE_BLOCK.defaultBlockState());
        });
        game.waitTicks(8);
        for(int tick=0;tick<500 && preview[0]==null;tick++) server.runOnServer(s->{
            var world=s.overworld();
            var r=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),world.dimension(),
                    a,b,Tool.BUS,Direction.NORTH,1,false,DyeColor.BLUE,4,true,null,null,"",new Options(0,0,null,null,cfg));
            preview[0]=slices.advance(()->BuilderServer.run(s,r,0));
            var p=preview[0];
            if (p==null) return;
            System.out.println("K STACK "+p.report());
            if (p.token()==0) throw new AssertionError(p.report());
            var reply=BuilderServer.run(s,r,p.token(),true);
            if (ProgressiveBus.status()==null && !reply.report().contains("appliqué")) throw new AssertionError(reply.report());
        });
        if (preview[0]==null) throw new AssertionError("preview timeout");
        if (ProgressiveBus.status()!=null) {
            game.waitFor(_->!ProgressiveBus.status().active(),300);
            var state=Objects.requireNonNull(ProgressiveBus.status());
            if (state.phase()!=ProgressiveBus.Phase.DONE) throw new AssertionError(state);
            server.runOnServer(s->ProgressiveBus.control(s,state.id(),ProgressiveBus.Action.CLOSE));
        }
        for(int mask:new int[]{5,10,15,0}) {
            server.runOnServer(s->{
                for(int bit=0;bit<4;bit++) s.overworld().setBlockAndUpdate(a.below(2*bit).east(12),
                        ((mask&(1<<bit))!=0?Blocks.REDSTONE_BLOCK:Blocks.AIR).defaultBlockState());
            });
            game.waitTicks(45);
            server.runOnServer(s->{
                var world=s.overworld();
                for(int bit=0;bit<4;bit++) {
                    var start=a.below(2*bit);
                    var end=b.below(2*bit);
                    boolean old=world.getBlockState(start.west(5)).getValue(RepeaterBlock.POWERED);
                    boolean added=world.getBlockState(end.west(5)).getValue(RepeaterBlock.POWERED);
                    boolean on=(mask&(1<<bit))!=0;
                    System.out.println("K STACK mask="+mask+" bit="+bit+" A="+power(world,start)+" B="+power(world,end)+" old="+old+" new="+added);
                    if (old!=on || added!=on || power(world,start)!=(on?5:0)) throw new AssertionError("stack");
                }
            });
        }
    }

    private static void weakFeed(ClientGameTestContext game,TestServerContext server) {
        var a=new BlockPos(-8,72,0);
        var row=new Row(a,a.east(18),Direction.EAST,9,3);
        server.runOnServer(s->{
            var world=s.overworld();
            row.setup(world);
            world.setBlockAndUpdate(a.west(10),Blocks.AIR.defaultBlockState());
            var r=request(s,row,1,Layout.SOUTH);
            var p=BuilderServer.run(s,r,0);
            System.out.println("L WEAK "+p.report());
            if (p.token()==0 || !p.report().contains("sans garantie") ||
                    p.ghosts().stream().noneMatch(g->g.pos().equals(a.east(6)) && g.output()==Direction.EAST))
                throw new AssertionError(p.report());
            var reply=BuilderServer.run(s,r,p.token());
            if (!reply.report().contains("appliqué")) throw new AssertionError(reply.report());
        });
        for(boolean on:new boolean[]{true,false}) {
            server.runOnServer(s->s.overworld().setBlockAndUpdate(a.west(10),
                    (on?Blocks.REDSTONE_BLOCK:Blocks.AIR).defaultBlockState()));
            game.waitTicks(10);
            server.runOnServer(s->{
                var world=s.overworld();
                System.out.println("L WEAK "+power(world,a)+" "+power(world,row.b)+" "+power(world,row.receiver().west()));
                if (power(world,a)!=(on?6:0) || power(world,row.b)!=(on?4:0) || row.read(world)!=on)
                    throw new AssertionError("conditional feed");
            });
        }
    }

    private static void detour(ClientGameTestContext game,TestServerContext server) {
        var a=new BlockPos(-15,82,0);
        var row=new Row(a,a.east(30),Direction.EAST,0,0);
        server.runOnServer(s->{
            for(int z=-4;z<=4;z++) s.overworld().setBlockAndUpdate(a.east(15).south(z),Blocks.STONE.defaultBlockState());
        });
        for(int pass=0;pass<3;pass++) {
            var slices=new Slices();
            BuilderServer.Result[] reply={null};
            for(int i=0;i<200 && reply[0]==null;i++) {
                server.runOnServer(s->reply[0]=slices.advance(()->BuilderServer.run(s,request(s,row,1,Layout.SOUTH),0)));
                game.waitTicks(1);
            }
            System.out.println("L DETOUR "+slices.steps()+" "+slices.expanded());
            if (reply[0]==null || reply[0].token()==0) throw new AssertionError("detour");
        }
    }

    private static void mixed(ClientGameTestContext game,TestServerContext server,boolean toStack) {
        var a=new BlockPos(-20,toStack?98:120,0);
        var b=a.east(40).above(toStack?0:4);
        var start=toStack?Layout.SOUTH:Layout.UP;
        var end=toStack?Layout.UP:Layout.SOUTH;
        var cfg=new Config(2,32,start,end,3,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        var rows=List.of(new Row(a,b,Direction.EAST,0,2),
                new Row(toStack?a.south(3):a.above(3),toStack?b.above(3):b.south(3),Direction.EAST,0,2));
        server.runOnServer(s->rows.forEach(row->row.setup(s.overworld())));
        game.waitTicks(6);
        int[] delay={0};
        server.runOnServer(s->{
            var r=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension(),
                    a,b,Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,2,true,null,null,"",new Options(0,0,null,null,cfg));
            var p=BuilderServer.run(s,r,0);
            System.out.println("L MIX "+start+" "+p.report()+p.contacts());
            if (p.token()==0 || !p.contacts().isEmpty()) throw new AssertionError(p.report());
            delay[0]=4+2*Objects.requireNonNull(p.stats()).high();
            var reply=BuilderServer.run(s,r,p.token());
            if (ProgressiveBus.status()==null && !reply.report().contains("appliqué")) throw new AssertionError(reply.report());
        });
        if (ProgressiveBus.status()!=null) {
            game.waitFor(_->!ProgressiveBus.status().active(),300);
            var state=Objects.requireNonNull(ProgressiveBus.status());
            if (state.phase()!=ProgressiveBus.Phase.DONE) throw new AssertionError(state);
            server.runOnServer(s->ProgressiveBus.control(s,state.id(),ProgressiveBus.Action.CLOSE));
        }
        for(int mask:new int[]{1,2,3,0}) {
            int[] time={0};
            server.runOnServer(s->{
                int prev=0;
                for(int bit=0;bit<2;bit++) {
                    if (rows.get(bit).read(s.overworld())) prev|=1<<bit;
                    rows.get(bit).set(s.overworld(),(mask&(1<<bit))!=0);
                }
                int previous=prev;
                time[0]=s.getTickCount();
                meter=current->{
                    if (current!=s) return;
                    int tick=s.getTickCount()-time[0];
                    for(int bit=0;bit<2;bit++) {
                        boolean wanted=((tick<delay[0]?previous:mask)&(1<<bit))!=0;
                        if (rows.get(bit).read(s.overworld())!=wanted) throw new AssertionError("mixed "+mask+" "+bit+" "+tick);
                    }
                };
            });
            server.waitFor(s->s.getTickCount()-time[0]>=delay[0]+5,100);
            server.runOnServer(s->{
                meter=null;
                for (int bit=0;bit<2;bit++) {
                    var row=rows.get(bit);
                    int out=power(s.overworld(),row.b);
                    int last=power(s.overworld(),row.receiver().west());
                    System.out.println("L MIXBIT "+start+" "+mask+" "+bit+" "+out+" "+last+" "+delay[0]);
                    if (last!=Math.max(0,out-2) || row.read(s.overworld())!=((mask&(1<<bit))!=0))
                        throw new AssertionError("mixed output");
                }
            });
        }
    }

    public static final class Mixed implements FabricClientGameTest {
        @Override public void runTest(@NonNull ClientGameTestContext game) {
            int rights=Permissions.selected();
            try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
                var server=world.getServer();
                world.getConnection().waitForChunksRender();
                game.waitFor(_->Workbench.labAccess(),80);
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                server.runCommand("setblock 0 145 0 glass");
                server.runCommand("tp @a 0 146 0");
                game.waitTicks(25);
                detour(game,server);
                weakFeed(game,server);
                mixed(game,server,true);
                mixed(game,server,false);
            } finally { meter=null; if (Permissions.selected()!=rights) Permissions.privateWorld(rights); }
        }
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        int rights=Permissions.selected();
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
            server.runCommand("setblock 0 220 0 glass");
            server.runCommand("tp @a 0 221 0");
            server.runCommand("time set noon");
            server.runCommand("weather clear");
            game.waitTicks(30);
            if (!baseline) {
                compact(game,server);
                server.runCommand("tp @a -33 146 -575");
                game.waitTicks(35);
                stackedTaps(game,server);
                sideTap(game,server);
            }
            server.runCommand("tp @a 0 221 0");
            game.waitTicks(25);
            matrix(game,server);
            server.runCommand("tp @a 0 221 0");
            server.runCommand("gamemode creative @a");
            game.waitTicks(10);
            shapes(game,server);
            if (!baseline) {
                branches(game,server);
                banks(game,server);
            }
        } finally { meter=null; if (Permissions.selected()!=rights) Permissions.privateWorld(rights); }
    }
}
