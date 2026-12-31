package fr.guimex.redstoneengineering.builder;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.gametest.AutoDustScreenGameTest;
import java.util.*;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.NonNull;

/** Quatre postes isolés dans un monde jetable, mêmes masques pour chaque poste. */
public final class StructureJourney implements FabricClientGameTest {
    private static final Space EMPTY=new Space() {
        public boolean clear(BlockPos p) { return true; }
        public int cost(BlockPos p,int bit) { return 1; }
    };

    private record Rig(StructureFixture f,Plan plan,List<@NonNull Ghost> ghosts) {
        void drive(ServerLevel level,int mask) {
            for (int i=0;i<f.width();i++) {
                var source=f.port(false,i).relative(f.forward().getOpposite());
                level.setBlockAndUpdate(source,((mask & (1<<i))!=0?Blocks.REDSTONE_BLOCK:Blocks.AIR).defaultBlockState());
            }
        }

        void verify(ServerLevel level,int mask) {
            var powers=new ArrayList<Integer>();
            for (var line:plan.lines()) {
                int bit=line.bit();
                boolean on=(mask & (1<<bit))!=0;
                for (var cell:line.path()) {
                    var state=level.getBlockState(Objects.requireNonNull(cell));
                    boolean active=state.is(Blocks.REPEATER)?state.getValue(RepeaterBlock.POWERED)
                            :state.getValue(RedstoneWireBlock.POWER)>0;
                    if (on!=active) throw new AssertionError(f+" mask="+mask+" bit="+bit+" "+cell+" "+state);
                }
                var b=f.port(true,bit);
                powers.add(level.getBlockState(b).getValue(RedstoneWireBlock.POWER));
                if (f.shape()==2 && level.getBlockState(b.relative(f.forward())).getValue(BlockStateProperties.LIT)!=on)
                    throw new AssertionError("Lampe "+f+" "+mask+" "+bit);
            }
            System.out.println("R03 MASK "+f.shape()+" "+f.width()+" "+f.forward()+" "+mask+" "+powers);
        }

        void clear(ServerLevel level) {
            for (var g:ghosts.reversed()) level.setBlockAndUpdate(g.pos(),Blocks.AIR.defaultBlockState());
            if (f.shape()==2) for (int i=0;i<f.width();i++)
                level.setBlockAndUpdate(f.port(true,i).relative(f.forward()),Blocks.AIR.defaultBlockState());
        }
    }

    private static Rig build(MinecraftServer s,StructureFixture f) {
        var level=s.overworld();
        var r=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),level.dimension(),f.a(),f.b(),Tool.BUS,
                Direction.EAST,1,false,DyeColor.PURPLE,f.width(),true,null,null,"",new Options(0,0,null,null,f.config()));
        long start=System.nanoTime();
        var preview=BuilderServer.run(s,r,0);
        long ns=System.nanoTime()-start;
        if (preview.token()==0 || !preview.contacts().isEmpty()) throw new AssertionError(f+" "+preview.report());
        var signals=new HashSet<BlockPos>();
        for (var g:preview.ghosts()) {
            if (!level.getBlockState(g.pos()).isAir()) throw new AssertionError("Écriture anticipée "+g.pos());
            if (g.low()) signals.add(g.pos());
        }
        Plan match=null;
        for (boolean z:new boolean[]{false,true}) {
            var model=new BusPlanner(f.config(),EMPTY,z).plan(f.a(),f.b(),null);
            if (model.valid() && model.lines().stream().allMatch(line->signals.containsAll(line.path()))
                    && model.lines().stream().mapToInt(line->line.path().size()).sum()==signals.size()) {
                match=model;
                break;
            }
        }
        if (match==null) throw new AssertionError("Géométrie "+f);
        start=System.nanoTime();
        var reply=BuilderServer.run(s,r,preview.token());
        long pose=System.nanoTime()-start;
        if (!reply.report().contains("appliqué")) throw new AssertionError(f+" "+reply.report());
        int glass=0,relays=0;
        for (var g:preview.ghosts()) {
            var state=level.getBlockState(g.pos());
            if (g.output()!=null) {
                if (!state.is(Blocks.REPEATER) || state.getValue(RepeaterBlock.FACING).getOpposite()!=g.output()
                        || state.getValue(RepeaterBlock.DELAY)!=g.delay()) throw new AssertionError(g);
                relays++;
            } else if (g.low()) {
                if (!state.is(Blocks.REDSTONE_WIRE)) throw new AssertionError(g);
            } else if (f.shape()==1 && state.is(Blocks.STAINED_GLASS.pick(DyeColor.PURPLE))) glass++;
            else if (!state.is(Blocks.WOOL.pick(f.config().base().color()))) throw new AssertionError(g);
        }
        if (f.shape()==1 && glass==0) throw new AssertionError("Verre absent");
        if (f.shape()==2) for (int i=0;i<f.width();i++)
            level.setBlockAndUpdate(f.port(true,i).relative(f.forward()),Blocks.REDSTONE_LAMP.defaultBlockState());
        System.out.println("R03 BUILD "+f.shape()+" "+f.width()+" "+f.forward()+" "+ns+" "+pose+" "+signals.size()
                +" "+relays+" "+glass+" A="+f.a().toShortString()+" B="+f.b().toShortString());
        return new Rig(f,match,preview.ghosts());
    }

    // Observer la première transition du bit 0, sans garder de référence au monde.
    private static final class Fronts {
        private final Map<BlockPos,Integer> pending=new HashMap<>();
        private int start;

        void arm(MinecraftServer server,List<Rig> stations) {
            start=server.getTickCount();
            for (var rig:stations) pending.put(rig.f.b(),rig.f.shape());
        }

        void tick(MinecraftServer server) {
            var it=pending.entrySet().iterator();
            while (it.hasNext()) {
                var entry=it.next();
                var pos=Objects.requireNonNull(entry.getKey());
                if (server.overworld().getBlockState(pos).getValue(RedstoneWireBlock.POWER)>0) {
                    System.out.println("R03 FRONT "+entry.getValue()+" "+(server.getTickCount()-start)+" "+pos);
                    it.remove();
                }
            }
        }
    }

    private static void photo(ClientGameTestContext game,TestServerContext server,int shape,String label) {
        int x=shape%2==1?-20:20,z=shape<=2?-20:20;
        int y=switch(shape) {case 1->212;case 2->207;case 3->207;default->204;};
        int dx=switch(shape) {case 1->-18;case 2->24;case 3->8;default->-8;};
        int dz=switch(shape) {case 1->40;case 2->18;default->28;};
        int yaw=switch(shape) {case 1->-156;case 2->127;case 3->164;default->-164;};
        int pitch=switch(shape) {case 1->6;case 2->16;case 3->22;default->18;};
        var view=new BlockPos(x+dx,y,z+dz);
        server.runOnServer(s->s.overworld().setBlockAndUpdate(view.below(),Blocks.STONE.defaultBlockState()));
        server.runCommand("tp @a "+(view.getX()+0.5)+" "+y+" "+(view.getZ()+0.5)+" "+yaw+" "+pitch);
        game.waitTicks(12);
        game.takeScreenshot("R04-"+shape+"-"+label);
        server.runCommand("tp @a 0.5 245 0.5 0 90");
        server.runOnServer(s->s.overworld().setBlockAndUpdate(view.below(),Blocks.AIR.defaultBlockState()));
    }

    // Une seule inscription Fabric pour toutes les sessions du banc.
    private static volatile ServerTickEvents.@org.jspecify.annotations.Nullable EndTick observer;
    private static int lastTick=-1, calls;
    static {
        ServerTickEvents.END_SERVER_TICK.register(server->{
            var active=observer;
            if (active!=null) active.onEndTick(server);
        });
    }

    private static void observe(MinecraftServer s,Fronts fronts) {
        observer=current->{
            if (current!=s) return;
            int tick=current.getTickCount();
            if (tick!=lastTick) {
                calls=0;
                lastTick=tick;
            }
            calls++;
            fronts.tick(current);
        };
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            int rights=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
                server.runCommand("setblock 0 244 0 glass");
                server.runCommand("tp @a 0.5 245 0.5 0 90");
                server.runCommand("time set noon");
                server.runCommand("weather clear");
                game.waitTicks(35);
                var fronts=new Fronts();
                server.runOnServer(s->observe(s,new Fronts()));
                game.waitTicks(4);
                server.runOnServer(s->{
                    System.out.println("R03B première session appels/tick="+calls);
                    if (calls!=1) throw new AssertionError("StructureJourney appels/tick="+calls);
                    observe(s,fronts);
                });
                game.waitTicks(4);
                server.runOnServer(_->{
                    System.out.println("R03B seconde session appels/tick="+calls);
                    if (calls!=1) throw new AssertionError("StructureJourney appels/tick="+calls);
                });
                game.getInput().pressKey(InputConstants.KEY_F1);
                for (int width:new int[]{1,2,4,8}) for (var direction:Direction.Plane.HORIZONTAL) {
                    if (width==1 && direction!=Direction.EAST) continue;
                    int count=width==1?2:4;
                    var dir=Objects.requireNonNull(direction);
                    var stations=new ArrayList<Rig>();
                    server.runOnServer(s->{
                        for (int shape=1;shape<=count;shape++) {
                            int y=switch(shape) {case 1->184;case 2->212;case 3->202;default->182;};
                            var center=new BlockPos(shape%2==1?-20:20,y,shape<=2?-20:20);
                            var a=shape<=2?center.relative(dir.getCounterClockWise(),(width-1)*(shape==1?2:3)/2)
                                    :center.relative(dir.getOpposite(),12);
                            stations.add(build(s,new StructureFixture(shape,width,dir,a)));
                        }
                    });
                    int all=(1<<width)-1;
                    var masks=new ArrayList<Integer>();
                    masks.add(0);
                    for (int i=0;i<width;i++) masks.add(1<<i);
                    if (width>1) {
                        masks.add(all&0x55);
                        masks.add(all&0xaa);
                        masks.add(all);
                    }
                    masks.add(0);
                    for (int index=0;index<masks.size();index++) {
                        int mask=masks.get(index);
                        boolean measure=index==1;
                        server.runOnServer(s->{
                            if (measure) fronts.arm(s,stations);
                            stations.forEach(r->r.drive(s.overworld(),mask));
                        });
                        game.waitTicks(16);
                        server.runOnServer(s->stations.forEach(r->r.verify(s.overworld(),mask)));
                        if (measure && !fronts.pending.isEmpty()) throw new AssertionError(fronts.pending);
                        if ((width==1 || width==4) && dir==Direction.EAST && (mask==all || index==0)) {
                            for (int shape=1;shape<=count;shape++) photo(game,server,shape,width+"bit-"+(mask==all?"on":"off"));
                        }
                    }
                    server.runOnServer(s->stations.forEach(r->r.clear(s.overworld())));
                }
            } finally {
                observer=null;
                game.getInput().pressKey(InputConstants.KEY_F1);
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
