package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.wrench.WrenchItem;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import java.util.Objects;
import org.jspecify.annotations.NonNull;

/** BLD-03/07/08/09. Préparation et caméra par commandes. Actions par F7, molette et clics en jeu. */
final class ShapeJourney {
    private final ClientGameTestContext game;
    private final TestServerContext server;
    private static final String BUILD="Construction",ROUTE="Routage et bus";

    private ShapeJourney(ClientGameTestContext game,TestServerContext server) {
        this.game=game;
        this.server=server;
    }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var test=new ShapeJourney(game,server);
        test.prepare();
        boolean bulk=Permissions.allowed(Permissions.Right.BULK);
        if (!bulk) test.right(true);
        test.volume();
        test.oversize();
        test.distance();
        test.lanes();
        test.faces();
        if (!bulk) test.right(false);
        LogUtils.getLogger().info("BLD · volume 2×2×2, reprise de vue, 33 cases refusées, 8 pistes de 4, quatre torches murales et quatre sorties verrouillées");
    }

    private static void require(boolean valid,String message) {
        if (!valid) throw new AssertionError("BLD · "+message);
    }

    private void prepare() {
        server.runCommand("tp @a 0.5 94 -1.5 0 36");
        game.waitFor(c -> c.level!=null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
        server.runCommand("fill -5 90 -6 38 90 27 minecraft:smooth_stone");
        server.runCommand("fill -5 91 -6 38 95 27 minecraft:air");
        server.runCommand("setblock 0 91 0 minecraft:repeater[facing=north,delay=3]");
        server.runCommand("setblock 1 91 0 minecraft:repeater[facing=north,delay=3]");
        server.runCommand("setblock 0 91 1 minecraft:redstone_wire");
        server.runCommand("setblock 1 91 1 minecraft:white_wool");
        server.runCommand("setblock 1 92 1 minecraft:red_wool");
        server.runCommand("setblock 9 91 2 minecraft:stone");
        server.runCommand("item replace entity @a hotbar.1 with redstoneengineering:multicle");
        game.getInput().pressKey(InputConstants.KEY_1);
        game.waitTicks(16);
    }

    private void right(boolean grant) {
        home();
        click("Accès");
        click("Réglages");
        click("Droits");
        click("Édition de zone");
        game.waitFor(_ -> Permissions.allowed(Permissions.Right.BULK)==grant,40);
        close();
    }

    private void look(int x,int z,int yaw,int pitch) {
        server.runCommand("tp @a "+(x+.5)+" 91 "+(z+.5)+" "+yaw+" "+pitch);
        game.waitFor(c -> {
            var player=c.player;
            return player!=null && player.onGround() && Math.abs(player.getX()-x-.5)<.01
                    && Math.abs(player.getZ()-z-.5)<.01;
        },80);
        game.getInput().lookAt(yaw,pitch);
        game.waitTicks(5);
    }

    private void aim(@NonNull BlockPos target,Direction face) {
        game.waitFor(c -> c.hitResult instanceof BlockHitResult h && h.getType()==HitResult.Type.BLOCK
                && h.getBlockPos().equals(target) && (face==null || h.getDirection()==face),50);
    }

    private void volume() {
        look(0,-2,0,36);
        aim(new BlockPos(0,91,0),null);
        open(BUILD);
        click("Dessus / circuit");
        click("Fixer A");
        close();
        look(1,-2,0,2);
        aim(new BlockPos(1,92,1),Direction.NORTH);
        open(BUILD);
        click("Fixer B");
        labels("2 × 2 × 2 = 8 cases · distance 3","A · 0, 91, 0","B · 1, 92, 1");
        click("Garder cette vue");
        click("Compter les matériaux");
        String white=game.computeOnClient(_ -> Component.translatable(Blocks.WOOL.white().getDescriptionId()).getString());
        String red=game.computeOnClient(_ -> Component.translatable(Blocks.WOOL.red().getDescriptionId()).getString());
        labels("2 × répéteur sud 3 RT","1 × poudre","3 × vide","1 × "+white,"1 × "+red);
        game.takeScreenshot("blocs-volume-mixte");
        click("Effacer A et B");
        click("Bloc visé");
        close();
        look(3,-2,90,25);
        open(BUILD);
        click("Rouvrir la vue");
        labels("2 × 2 × 2 = 8 cases · distance 3","A · 0, 91, 0","B · 1, 92, 1");
        require(has("Bloc visé"),"Mode de visée perdu");
        game.runOnClient(c -> {
            var player=c.player;
            require(player!=null && Math.abs(player.getXRot()-2)<.1
                    && Math.abs(player.getYRot())<.1 && Math.abs(player.getX()-3.5)<.01
                    && Math.abs(player.getZ()+1.5)<.01,"Vue incorrecte ou téléportation");
        });
        game.takeScreenshot("blocs-vue-reprise");
        click("Bloc visé");
        close();
    }

    private void mark(int x,int z,boolean first) {
        look(x,z,0,90);
        aim(new BlockPos(x,90,z),Direction.UP);
        open(ROUTE);
        click(first ? "Fixer A" : "Fixer B");
    }

    private void oversize() {
        mark(10,6,true);
        close();
        mark(21,17,false);
        close();
        open(BUILD);
        labels("12 × 1 × 12 = 144 cases","144 > 128 cases. Découpez la zone.");
        click("Poser la poudre");
        labels("144 > 128 cases. Découpez la zone.");
        require(!has("Confirmer"),"Zone excessive proposée");
        game.takeScreenshot("blocs-volume-refus");
        close();
        server.runOnServer(s -> {
            for (int x=10;x<=21;x++) for (int z=6;z<=17;z++)
                require(s.overworld().getBlockState(new BlockPos(x,91,z)).isAir(),"Écriture dans la zone refusée");
        });
    }

    private void distance() {
        mark(0,6,true);
        close();
        mark(32,6,false);
        labels("33 × 1 × 1 = 33 cases · distance 32","Signal 15 insuffisant. Délai minimal estimé 2 RT.",
                "Premier relais proposé · 15, 91, 6");
        game.takeScreenshot("blocs-portee-33");
        click("Trajet");
        click("Comparer les trajets");
        labels("Hors de portée · approche de A (0, 91, 6) ou divise le trajet.");
        require(!has("Confirmer"),"Proposition hors de portée");
        server.runOnServer(s -> {
            for (int x=0;x<=32;x++) require(s.overworld().getBlockState(new BlockPos(x,91,6)).isAir(),
                    "Écriture hors de portée "+x);
        });
        game.takeScreenshot("blocs-portee-refus");
        close();
    }

    private void lanes() {
        mark(0,10,true);
        close();
        mark(3,10,false);
        click("Bus");
        click("8");
        require(has("8 bits"),"Largeur");
        click("Paramètres avancés");
        click("Couleurs des bits");
        click("Couleurs automatiques");
        require(has("0"),"Bit initial");
        click("Retour");
        click("Voir le trajet");
        require(!has("Confirmer") && !has("Construire"),"Bus entier hors de portée confirmé");
        verifyLanes(0);
        close();
        for (int bit=0;bit<8;bit++) {
            look(1,10+bit*2,0,85);
            open(ROUTE);
            click("Bus");
            if (bit>0) click("Bit "+(bit-1));
            require(has("Bit "+bit),"Bit absent "+bit);
            click("Tracer ce bit");
            labels("8 × 4 · bits 0 à 7","Pose exclusive du bit "+bit+".","4 cases · conflits 0",
                    "0, 91, "+(10+2*bit)+" → 3, 91, "+(10+2*bit));
            verifyLanes(bit);
            if (bit==0 || bit==7) game.takeScreenshot("blocs-bit-"+bit);
            click("Confirmer");
            verifyLanes(bit+1);
            close();
        }
        look(1,9,0,19);
        game.takeScreenshot("blocs-huit-pistes");
    }

    private void verifyLanes(int count) {
        server.runOnServer(s -> {
            for (int z=9;z<=25;z++) for (int x=-1;x<=4;x++) {
                var pos=new BlockPos(x,91,z);
                boolean wire=x>=0 && x<4 && z>=10 && z<10+2*count && z%2==0;
                var state=s.overworld().getBlockState(pos);
                require(wire ? state.is(Blocks.REDSTONE_WIRE) : state.isAir(),"Piste "+count+" en "+pos+" "+state);
                require(s.overworld().getBlockState(pos.below()).is(Blocks.SMOOTH_STONE),"Support changé "+pos);
            }
        });
    }

    private void faces() {
        game.getInput().pressKey(InputConstants.KEY_2);
        game.waitFor(c -> c.player!=null && requireNonNull(c.player).getMainHandItem().is(WrenchItem.ITEM),40);
        game.getInput().scroll(-1);
        game.waitTicks(5);
        var wall=new BlockPos(9,91,2);
        var sides=new Direction[]{Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
        var names=new String[]{"nord","est","sud","ouest"};
        int[] yaw={0,90,180,-90};
        for (int i=0;i<4;i++) {
            var d=Objects.requireNonNull(sides[i]);
            var eye=wall.relative(d,3);
            look(eye.getX(),eye.getZ(),yaw[i],24);
            aim(wall,d);
            game.takeScreenshot("blocs-torche-"+names[i]);
            use();
            server.runOnServer(s -> {
                var state=s.overworld().getBlockState(wall.relative(d));
                require(state.is(Blocks.REDSTONE_WALL_TORCH)
                        && state.getValue(BlockStateProperties.HORIZONTAL_FACING)==d,"Torche "+d+" · "+state);
            });
        }
        game.getInput().scroll(-1);
        game.waitTicks(5);
        for (int i=0;i<4;i++) {
            var d=Objects.requireNonNull(sides[i]);
            var pos=new BlockPos(14+3*i,91,0);
            look(pos.getX(),-3,0,28);
            aim(pos.below(),Direction.UP);
            open(BUILD);
            click("Fixer A");
            click("Diodes");
            if (i==0) click("Verrouiller la sortie");
            else click("Sortie · "+names[i-1]);
            require(has("Sortie · "+names[i]),"Direction "+names[i]);
            click("Poser des répéteurs");
            labels("vide → répéteur "+names[i]+" 1 RT");
            click("Abandonner");
            close();
            aim(pos.below(),Direction.UP);
            server.runOnServer(s -> require(s.overworld().getBlockState(pos).isAir(),"Aperçu appliqué"));
            game.takeScreenshot("blocs-sortie-"+names[i]);
            use();
            server.runOnServer(s -> {
                var state=s.overworld().getBlockState(pos);
                require(state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.FACING)==d.getOpposite()
                        && state.getValue(RepeaterBlock.DELAY)==1,"Sortie "+d+" · "+state);
            });
        }
        game.getInput().pressKey(InputConstants.KEY_1);
        game.waitTicks(4);
    }

    private void use() {
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        game.waitTicks(8);
    }

    private void home() {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
    }

    private void open(String tool) {
        home();
        click("Bâtir");
        click(tool);
        click("Zone");
    }

    private void close() {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        game.waitTicks(4);
    }

    private void labels(String... required) { InspectorJourney.checkLabels(game,required); }

    private boolean has(String label) {
        return Boolean.TRUE.equals(game.computeOnClient(c -> c.gui.screen() instanceof Panel p
                && p.children().stream().anyMatch(w -> w instanceof Button b && b.getMessage().getString().contains(label))));
    }

    private void click(String label) {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
        for (int i=0;i<12;i++) {
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var w:p.children()) if (w instanceof Button b && b.active && p.reachable(b)
                        && b.getMessage().getString().contains(label))
                    return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                return new int[0];
            });
            if (xy!=null && xy.length==2) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(7);
                return;
            }
            boolean up=Boolean.TRUE.equals(game.computeOnClient(c -> c.gui.screen() instanceof Panel p && p.children().stream()
                    .anyMatch(w -> w instanceof Button b && b.getMessage().getString().contains(label) && b.getY()<p.height/2)));
            game.getInput().pressKey(i>=5 ? InputConstants.KEY_TAB : up ? InputConstants.KEY_PAGEUP : InputConstants.KEY_PAGEDOWN);
            game.waitTicks(4);
        }
        game.takeScreenshot("blocs-commande-absente");
        throw new AssertionError("Commande inaccessible "+label);
    }
}
