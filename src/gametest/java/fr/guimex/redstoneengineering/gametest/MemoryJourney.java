package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.lab.AssemblerScreen;
import fr.guimex.redstoneengineering.client.lab.RomGuide;
import fr.guimex.redstoneengineering.client.lab.RomScreen;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import fr.guimex.redstoneengineering.builder.RomWriter.Phase;
import fr.guimex.redstoneengineering.client.lab.RomJobs;
import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.client.gui.components.Button;
import java.util.Objects;
import fr.guimex.redstoneengineering.builder.RomWriter;
import fr.guimex.redstoneengineering.builder.RomAccess;
import fr.guimex.redstoneengineering.client.lab.RomWriteScreen;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.core.Direction;
import org.jspecify.annotations.NonNull;

/** Le serveur prépare la scène et la caméra. Le joueur sélectionne avec la souris. */
final class MemoryJourney {
    private final ClientGameTestContext game;
    private final TestServerContext server;

    MemoryJourney(ClientGameTestContext game,TestServerContext server) {
        this.game=game;
        this.server=server;
    }

    private void tap(int x,int y) {
        AutoDustScreenGameTest.moveGuiCursor(game,x,y);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        game.waitTicks(4);
    }

    private void aim(int step,int x,int z,boolean air) {
        server.runCommand("tp @a "+(x+.5)+" 92 "+(z+.5)+" 0 90");
        game.waitTicks(8);
        tap(air?275:60,77+step*20);
        game.waitFor(c -> c.gui.screen()==null && c.hitResult instanceof BlockHitResult hit
                && hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(new BlockPos(x,air?90:91,z)),50);
        if (step==0) game.takeScreenshot("memoire-visee");
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        game.waitTicks(8);
        game.runOnClient(c -> {
            if (!(c.gui.screen() instanceof RomScreen) || !Objects.equals(new BlockPos(x,91,z),RomGuide.point(step)))
                throw new AssertionError("Repère "+step+" "+RomGuide.message()+" "+RomGuide.point(step));
        });
    }

    /** Rechercher uniquement parmi les boutons actuellement visibles, puis avancer d’une page. */
    private void visible(String label) {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),40);
        for(int page=0;page<10;page++) {
            var xy=Objects.requireNonNull(game.computeOnClient(c -> Objects.requireNonNull(c.gui.screen()).children().stream()
                    .filter(e -> e instanceof Button b && b.active && b.visible && b.getMessage().getString().contains(label))
                    .map(e -> (Button)e).map(b -> new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2})
                    .findFirst().orElse(new int[0])));
            if (xy.length>0) { tap(xy[0],xy[1]); return; }
            game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
            game.waitTicks(4);
        }
        throw new AssertionError("Bouton introuvable "+label);
    }

    private void phase(Phase expected) {
        for (int i=0;i<30;i++) {
            var v=Objects.requireNonNull(game.computeOnClient(_ -> RomJobs.view()));
            if (v.phase()==expected) { game.waitTicks(3); return; }
            if (v.phase()==Phase.STOPPED) break;
            game.waitTicks(2);
        }
        var v=Objects.requireNonNull(game.computeOnClient(_ -> RomJobs.view()));
        game.takeScreenshot("rom-echec");
        throw new AssertionError(expected+" / "+v.phase()+" "+v.issue()+" "+v.done()+"/"+v.total()+" "+v.next());
    }

    private void checkA(boolean programmed) {
        var words=programmed?new String[]{"1011","0101","1100","0001"}:new String[]{"0000","0100","0000","0001"};
        server.runOnServer(s -> {
            for(int bit=0;bit<4;bit++) for (int address=0;address<4;address++) {
                var state=s.overworld().getBlockState(new BlockPos(8+bit,91,address));
                if (words[address].charAt(bit)=='1' ? !state.is(Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.BLUE))
                        : !state.isAir()) throw new AssertionError("ROM A @"+address+" bit "+bit+" "+state);
            }
        });
    }

    private final java.util.Map<BlockPos,BlockState> initial=new java.util.LinkedHashMap<>();
    private final java.util.Map<BlockPos,BlockState> first=new java.util.LinkedHashMap<>();
    private final java.util.Map<BlockPos,BlockState> second=new java.util.LinkedHashMap<>();

    private void photo(@NonNull String name) {
        server.runCommand("tp @a 15.5 104 1.5 0 90");
        game.waitTicks(2);
        game.getInput().pressKey(InputConstants.KEY_F1);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(InputConstants.KEY_F1);
        game.waitTicks(2);
    }

    private void prepareSecond() {
        server.runCommand("fill 15 90 -4 26 90 6 minecraft:smooth_stone");
        server.runCommand("fill 15 91 -4 26 95 6 minecraft:air");
        String zero="minecraft:repeater[facing=north,delay=1]";
        String one="minecraft:repeater[facing=south,delay=3]";
        for(int x:new int[]{17,19,21,23}) server.runCommand("fill "+x+" 91 0 "+x+" 91 3 "+zero);
        for(int x:new int[]{18,20,22}) server.runCommand("setblock "+x+" 90 1 minecraft:green_wool");
        server.runCommand("setblock 17 91 0 "+one);
        server.runCommand("setblock 19 91 2 "+one);
        server.runCommand("setblock 20 91 -1 "+one);
        server.runCommand("setblock 20 91 4 "+zero);
        game.waitTicks(16);
        server.runOnServer(s -> {
            for(int x=6;x<=25;x++) for(int y=90;y<=92;y++) for(int z=-2;z<=5;z++) {
                var pos=new BlockPos(x,y,z);
                initial.put(pos,s.overworld().getBlockState(pos));
            }
            String[] a={"1011","0101","1100","0001"};
            String[] b={"1000","0011","1010","1101"};
            for(int k=0;k<4;k++) for(int j=0;j<4;j++) {
                first.put(new BlockPos(8+j,91,k),a[k].charAt(j)=='1'
                        ? Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.BLUE).defaultBlockState()
                        : Blocks.AIR.defaultBlockState());
                boolean on=b[k].charAt(j)=='1';
                second.put(new BlockPos(17+2*k,91,3-j),Blocks.REPEATER.defaultBlockState()
                        .setValue(RepeaterBlock.FACING,on?Direction.SOUTH:Direction.NORTH)
                        .setValue(RepeaterBlock.DELAY,on?3:1)
                        .setValue(RepeaterBlock.POWERED,false).setValue(RepeaterBlock.LOCKED,false));
            }
            if (initial.get(new BlockPos(20,91,-1))!=second.get(new BlockPos(17,91,3))
                    || initial.get(new BlockPos(20,91,4))!=second.get(new BlockPos(17,91,2)))
                throw new AssertionError("Exemples inactifs attendus");
        });
        photo("deux-rom-avant");
    }

    private void compare(boolean a,boolean b) {
        server.runOnServer(s -> {
            var world=s.overworld();
            for(var entry:initial.entrySet()) {
                var pos=Objects.requireNonNull(entry.getKey());
                BlockState expected=entry.getValue();
                if (a) expected=first.getOrDefault(pos,expected);
                if (b) expected=second.getOrDefault(pos,expected);
                var actual=world.getBlockState(pos);
                if (expected!=actual) throw new AssertionError("ROM / témoin "+pos+" attendu "+expected+" obtenu "+actual);
            }
            for(int k=0;k<4;k++) {
                var left=new StringBuilder();
                var right=new StringBuilder();
                for(int j=0;j<4;j++) {
                    left.append(world.getBlockState(new BlockPos(8+j,91,k)).isAir()?0:1);
                    right.append(world.getBlockState(new BlockPos(17+2*k,91,3-j)).getValue(RepeaterBlock.DELAY)==3?1:0);
                }
                com.mojang.logging.LogUtils.getLogger().info("Deux ROM · ligne physique {} · A {} · B {} · {} états vérifiés",k,left,right,initial.size());
            }
        });
    }

    private void mutations(java.util.Map<BlockPos,BlockState> expected,int count) {
        server.runOnServer(s -> {
            var player=s.getPlayerList().getPlayers().getFirst();
            var access=new RomAccess(s,player.getUUID(),player.level().dimension(),Permissions.revision());
            var actual=RomWriter.session(access).mutations();
            var reference=new java.util.ArrayList<BlockPos>();
            for(var entry:expected.entrySet()) {
                if (initial.get(entry.getKey())!=entry.getValue()) {
                    for(int i=0;i<count;i++) reference.add(entry.getKey());
                }
            }
            for(var pos:actual) if (!reference.remove(pos)) throw new AssertionError("Mutation imprévue "+pos);
            if (!reference.isEmpty()) throw new AssertionError("Mutations manquantes "+reference);
            com.mojang.logging.LogUtils.getLogger().info("Journal ROM · {} positions vérifiées {}",actual.size(),actual);
        });
    }

    private void secondMemory() {
        compare(true,false);
        mutations(first,1);
        tap(35,15);
        game.waitForScreen(RomScreen.class);
        tap(603,41);
        aim(0,17,3,false);
        aim(1,17,2,false);
        aim(2,19,3,false);
        aim(3,20,-1,false);
        aim(4,20,4,false);
        tap(350,98);
        game.runOnClient(_ -> {
            var grid=Objects.requireNonNull(RomGuide.grid());
            if (!grid.at(0,0).equals(new BlockPos(17,91,0))) throw new AssertionError("Bits seuls");
        });
        tap(350,98);
        tap(500,98);
        game.runOnClient(_ -> {
            var grid=Objects.requireNonNull(RomGuide.grid());
            if (!grid.at(0,0).equals(new BlockPos(23,91,3))) throw new AssertionError("Mots seuls");
        });
        tap(350,98);
        tap(487,41);
        game.waitFor(_ -> RomGuide.names().size()==2,60);
        game.takeScreenshot("deux-rom-axes");
        // L'intervalle entre deux pistes permet de rester hors des cases de répéteurs.
        server.runCommand("tp @a 20.5 91 2.5 0 90");
        game.waitTicks(8);
        tap(185,15);
        tap(110,41);
        phase(Phase.PREVIEW);
        mutations(second,0);
        compare(true,false);
        game.takeScreenshot("deux-rom-apercu-b");
        tap(530,41);
        phase(Phase.DONE);
        game.waitTicks(12);
        compare(true,true);
        mutations(second,1);
        tap(597,15);
        photo("deux-rom-ensemble");
        server.runCommand("tp @a 20.5 91 2.5 0 90");
        game.waitTicks(8);
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(RomWriteScreen.class);
        tap(320,41);
        phase(Phase.RESTORE_PREVIEW);
        compare(true,true);
        tap(530,41);
        phase(Phase.RESTORED);
        game.waitTicks(15);
        compare(true,false);
        mutations(second,2);
        game.takeScreenshot("deux-rom-annuler-b");
        tap(517,15);
        phase(Phase.DONE);
        game.runOnClient(_ -> {
            if (!RomJobs.view().name().equals("ROM 1")) throw new AssertionError("Opération A non retrouvée");
        });
        server.runCommand("tp @a 9.5 92 1.5 0 90");
        game.waitTicks(8);
    }

    private void write() {
        server.runCommand("tp @a 9.5 92 1.5 0 90");
        game.waitTicks(10);
        tap(185,15);
        tap(110,41);
        phase(Phase.PREVIEW);
        checkA(false);
        game.takeScreenshot("rom-apercu");
        compare(false,false);
        mutations(first,0);
        tap(320,41);
        phase(Phase.IDLE);
        checkA(false);
        compare(false,false);
        mutations(first,0);
        tap(110,41);
        phase(Phase.PREVIEW);
        tap(530,41);
        phase(Phase.DONE);
        checkA(true);
        game.takeScreenshot("rom-ecrite");
        secondMemory();
        tap(320,41);
        phase(Phase.RESTORE_PREVIEW);
        checkA(true);
        tap(530,41);
        phase(Phase.RESTORED);
        game.waitTicks(15);
        checkA(false);
        game.takeScreenshot("rom-restauree");
        compare(false,false);
        mutations(first,1);
        tap(35,15);
        game.waitForScreen(RomScreen.class);
    }

    void play() {
        server.runCommand("fill 6 90 -4 14 90 6 minecraft:smooth_stone");
        server.runCommand("fill 6 91 -4 14 95 6 minecraft:air");
        server.runCommand("setblock 10 91 -1 minecraft:blue_wool");
        server.runCommand("setblock 9 91 1 minecraft:blue_wool");
        server.runCommand("setblock 11 91 3 minecraft:blue_wool");
        prepareSecond();
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        if (!Permissions.allowed(Permissions.Right.BULK)) {
            visible("Réglages");
            visible("Édition de zone");
            visible("<");
        }
        visible("Étude");
        visible("Circuit");
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),40);
        tap(420,15);
        game.waitForScreen(AssemblerScreen.class);
        tap(580,41);
        tap(580,41);
        tap(268,41);
        tap(580,15);
        game.waitForScreen(RomScreen.class);
        tap(60,77);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        game.waitForScreen(RomScreen.class);
        game.runOnClient(_ -> {
            if (RomGuide.point(0)!=null) throw new AssertionError("Visée non annulée");
        });
        aim(0,8,0,true);
        aim(1,9,0,true);
        aim(2,8,1,true);
        aim(3,10,-1,false);
        aim(4,9,-1,true);
        tap(350,98);
        tap(500,98);
        game.runOnClient(_ -> {
            var grid=RomGuide.grid();
            if (grid==null || !grid.at(0,0).equals(new BlockPos(11,91,3)))
                throw new AssertionError("Ordre inversé "+grid);
        });
        tap(350,98);
        tap(500,98);
        tap(487,41);
        game.waitFor(_ -> RomGuide.names().contains("ROM 1"),50);
        game.takeScreenshot("memoire-grille");
        tap(603,41);
        game.runOnClient(_ -> {
            if (RomGuide.point(0)!=null || RomGuide.point(3)==null || RomGuide.name().equals("ROM 1"))
                throw new AssertionError("Duplication");
        });
        tap(447,41);
        tap(546,41);
        game.waitFor(_ -> RomGuide.grid()!=null,50);
        AutoDustScreenGameTest.setDisplay(game,960,720,3,"en_us");
        game.waitTicks(7);
        game.takeScreenshot("memoire-compact");
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
        game.waitTicks(7);
        write();
        tap(590,15);
        game.waitForScreen(AssemblerScreen.class);
        server.runOnServer(s -> {
            var world=s.overworld();
            for(int x=8;x<12;x++) for(int z=0;z<4;z++) {
                var state=world.getBlockState(new BlockPos(x,91,z));
                if (x==11 && z==3 || x==9 && z==1 ? !state.is(Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.BLUE)) : !state.isAir())
                    throw new AssertionError("Modification pendant la sélection");
            }
        });
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        game.waitForScreen(Panel.class);
        visible("×");
        photo("deux-rom-fin");
        compare(false,false);
    }
}
