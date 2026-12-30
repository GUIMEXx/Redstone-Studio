package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.builder.BuilderTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ComparatorMode;

import java.util.Objects;

final class BuildJourney {
    private final ClientGameTestContext game;
    private final TestServerContext server;
    private final BlockState[] source=new BlockState[3];

    BuildJourney(ClientGameTestContext game,TestServerContext server) {
        this.game=game;
        this.server=server;
    }

    private void mark(int x,int z,boolean first,boolean blank) {
        var target=new BlockPos(x,blank?90:91,z);
        server.runCommand("tp @a "+(x+.5)+" 91 "+(z+2.5)+" 180 "+(blank?39:37));
        game.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                && hit.getBlockPos().equals(target),60);
        open("Bâtir","Construction");
        click(first?"Fixer A":"Fixer B");
        game.waitFor(_ -> BuilderTools.status().startsWith(first?"A":"A → B"),40);
    }

    private void sourceCheck(boolean removed) {
        game.waitTicks(8);
        server.runOnServer(s -> {
            for (int x=0;x<3;x++) {
                var state=s.overworld().getBlockState(new BlockPos(x,91,0));
                if (removed && x==1 ? !state.isAir() : state!=source[x])
                    throw new AssertionError("Zone mixte "+x+" · "+state+" / "+source[x]);
            }
        });
    }

    private void grid(boolean built) {
        sourceCheck(false);
        server.runOnServer(s -> {
            for(int x=-1;x<=3;x++) for (int z=2;z<=6;z++) {
                var pos=new BlockPos(x,91,z);
                var state=s.overworld().getBlockState(pos);
                if (!s.overworld().getBlockState(pos.below()).is(Blocks.SMOOTH_STONE))
                    throw new AssertionError("Support "+pos);
                boolean correct=!built || (x!=0 && x!=2) ? state.isAir() : switch(z) {
                    case 3 -> state.is(Blocks.COMPARATOR) && state.getValue(ComparatorBlock.FACING)==Direction.EAST
                            && state.getValue(ComparatorBlock.MODE)==ComparatorMode.SUBTRACT;
                    case 4 -> state.is(Blocks.REDSTONE_WIRE);
                    case 5 -> state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.FACING)==Direction.NORTH
                            && state.getValue(RepeaterBlock.DELAY)==3;
                    default -> state.isAir();
                };
                if (!correct) throw new AssertionError("Grille "+pos+" · "+state);
            }
        });
    }

    void play() {
        server.runCommand("fill -4 90 -4 8 90 9 minecraft:smooth_stone");
        server.runCommand("fill -4 91 -4 8 95 9 minecraft:air");
        server.runCommand("setblock 0 91 0 minecraft:repeater[facing=east,delay=3]");
        server.runCommand("setblock 2 91 0 minecraft:comparator[facing=north,mode=subtract]");
        server.runCommand("setblock 1 91 0 minecraft:redstone_wire");
        server.runCommand("tp @a 0.5 91 2.5 180 37");
        game.waitTicks(15);
        server.runOnServer(s -> {
            for (int x=0;x<3;x++) source[x]=s.overworld().getBlockState(new BlockPos(x,91,0));
        });
        if (!Permissions.allowed(Permissions.Right.BULK)) {
            open("Accès","Réglages");
            click("Édition de zone");
            close();
        }
        mark(0,0,true,false);
        close();
        mark(2,0,false,false);
        click("Garder cette vue");
        click("Compter les matériaux");
        game.takeScreenshot("chantier-materiaux");
        click("Effacer A et B");
        close();
        game.getInput().lookAt(90,5);
        open("Bâtir","Construction");
        click("Rouvrir la vue");
        game.waitFor(c -> c.player!=null && Math.abs(requireNonNull(c.player).getXRot()-37)<.1
                && BuilderTools.status().startsWith("A → B"),40);
        click("Retirer la poudre");
        sourceCheck(false);
        game.takeScreenshot("chantier-retrait-mixte");
        click("Abandonner");
        sourceCheck(false);
        click("Retirer la poudre");
        click("Confirmer");
        sourceCheck(true);
        click("Annuler…");
        click("Confirmer");
        sourceCheck(false);
        click("Copies");
        click("Enregistrer A");
        if (has("Confirmer le remplacement")) click("Confirmer le remplacement");
        close();
        mark(0,3,true,true);
        server.runCommand("tp @a 1.5 91 4.5 180 45");
        game.waitTicks(8);
        click("Copies");
        for (int i=0;i<4 && !has("↻ 90°");i++) click("↻ ");
        if (!has("Miroir X ✓")) click("Miroir X");
        for (int i=0;i<4 && !has("X × 2");i++) click("X ×");
        for (int i=0;i<4 && !has("Z × 1");i++) click("Z ×");
        game.takeScreenshot("chantier-copie-reglages");
        click("Prévisualiser la copie");
        grid(false);
        game.takeScreenshot("chantier-copie-apercu");
        click("Confirmer");
        grid(true);
        close();
        server.runCommand("tp @a 1.5 96 4.5 180 90");
        game.waitTicks(3);
        game.takeScreenshot("chantier-copie-physique");
        server.runCommand("tp @a 1.5 91 4.5 180 45");
        game.waitTicks(6);
        open("Bâtir","Construction");
        click("Annuler…");
        click("Confirmer");
        grid(false);
        close();
        LogUtils.getLogger().info("Zone mixte, reprise de vue, retrait sélectif, grille miroir 90° et restaurations vérifiés");
    }

    private void routePoint(int x,int z,boolean start) {
        server.runCommand("tp @a "+(x+.5)+" 91 "+(z+.5)+" 0 90");
        game.waitFor(c -> c.hitResult instanceof BlockHitResult h && h.getType()==HitResult.Type.BLOCK
                && h.getBlockPos().equals(new BlockPos(x,90,z)),60);
        open("Bâtir","Routage et bus");
        click(start?"Fixer A":"Fixer B");
    }

    private void corridor(boolean built) {
        game.waitTicks(7);
        server.runOnServer(s -> {
            for (int x=-3;x<=3;x++) for (int z=0;z<=5;z++) {
                var pos=new BlockPos(x,91,z);
                var state=s.overworld().getBlockState(pos);
                if (built && (Math.abs(x)==3 || z==5)) {
                    if (x==3 && z==1) {
                        if (!state.is(Blocks.REPEATER) || state.getValue(RepeaterBlock.FACING)!=Direction.SOUTH
                                || state.getValue(RepeaterBlock.DELAY)!=1)
                            throw new AssertionError("Relais "+state);
                    } else if (!state.is(Blocks.REDSTONE_WIRE)) throw new AssertionError("Fil "+pos+" "+state);
                } else if (!state.isAir()) throw new AssertionError("Écriture hors trajet "+pos);
            }
        });
    }

    void route() {
        server.runCommand("fill -3 90 0 -3 90 5 minecraft:smooth_stone");
        server.runCommand("fill 3 90 0 3 90 5 minecraft:smooth_stone");
        server.runCommand("fill -3 90 5 3 90 5 minecraft:smooth_stone");
        server.runCommand("setblock 0 90 2 minecraft:smooth_stone");
        server.runCommand("tp @a 0.5 91 2.5 0 90");
        game.waitTicks(12);
        if (!Permissions.allowed(Permissions.Right.BULK)) {
            open("Accès","Réglages");
            click("Édition de zone");
            close();
        }
        routePoint(0,5,true);
        click("Trajet");
        click("Éviter la zone A");
        close();
        routePoint(-3,0,true);
        close();
        routePoint(3,0,false);
        server.runCommand("tp @a 0.5 91 2.5 0 45");
        game.waitTicks(8);
        click("Trajet");
        click("Comparer les trajets");
        corridor(false);
        if (has("Confirmer")) throw new AssertionError("Passage interdit");
        game.takeScreenshot("trajet-exclusion");
        click("Trajet");
        click("Autoriser cette zone");
        server.runCommand("fill 0 91 5 0 94 5 minecraft:stone");
        click("Comparer les trajets");
        game.waitTicks(8);
        if (has("Confirmer")) throw new AssertionError("Passage muré");
        game.takeScreenshot("trajet-sans-issue");
        server.runCommand("fill 0 91 5 0 94 5 minecraft:air");
        corridor(false);
        click("Trajet");
        click("Priorité");
        click("Comparer les trajets");
        corridor(false);
        game.takeScreenshot("trajet-relais");
        click("Abandonner");
        corridor(false);
        click("Trajet");
        click("Priorité");
        click("Comparer les trajets");
        corridor(false);
        click("Confirmer");
        corridor(true);
        close();
        server.runCommand("setblock -3 91 -1 minecraft:redstone_block");
        var output=new BlockPos(3,91,0);
        server.waitFor(s -> s.overworld().getBestNeighborSignal(output)==15,40);
        server.runCommand("tp @a 0.5 98 2.5 180 90");
        game.waitTicks(3);
        game.takeScreenshot("trajet-alimente");
        server.runCommand("setblock -3 91 -1 minecraft:air");
        server.runCommand("tp @a 0.5 91 2.5 0 45");
        game.waitTicks(10);
        open("Bâtir","Routage et bus");
        click("Annuler…");
        click("Confirmer");
        corridor(false);
        close();
        LogUtils.getLogger().info("Exclusion, barrière, X et Z, détour de 17 cases, relais 1 RT, sortie 15 et annulation vérifiés");
    }

    private boolean has(String label) {
        return Objects.requireNonNull(game.computeOnClient(c -> c.gui.screen() instanceof Panel p && p.children().stream()
                .anyMatch(w -> w instanceof Button b && b.getMessage().getString().contains(label))));
    }

    private void open(String group, String tool) {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click(group);
        click(tool);
    }

    private void close() {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        game.waitTicks(3);
    }

    private void click(String label) {
        for (int page=0;page<8;page++) {
            game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
            int[] xy = game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var child : p.children()) {
                    if (child instanceof Button b && b.active && p.reachable(b)
                            && b.getMessage().getString().contains(label))
                        return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                }
                return new int[0];
            });
            if (xy!=null && xy.length!=0) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(5);
                return;
            }
            game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
            game.waitTicks(4);
        }
        game.takeScreenshot("chantier-echec");
        throw new AssertionError("Commande inaccessible · "+label);
    }
}
