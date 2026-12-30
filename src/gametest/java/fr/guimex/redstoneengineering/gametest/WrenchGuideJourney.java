package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.controls.ControlsScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Objects;

/** Les widgets donnent les positions. Aucun appel de commande interne ni de défilement programmatique. */
public final class WrenchGuideJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos WITNESS=new BlockPos(0,91,0);

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            server.runCommand("tp @a 0.5 94 0.5 0 90");
            world.getConnection().waitForChunksRender();
            server.runCommand("fill -1 90 -1 1 90 1 minecraft:smooth_stone");
            server.runCommand("fill -1 91 -1 1 96 1 minecraft:air");
            server.runCommand("setblock 0 91 0 minecraft:gold_block");
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            game.waitFor(c -> c.player!=null && requireNonNull(c.player).onGround() && c.mouseHandler.isMouseGrabbed(),100);
            var player=new Player(game);
            int next=Objects.requireNonNull(game.computeOnClient(c -> {
                if (bound(c)!=InputConstants.KEY_K) throw new AssertionError("K attendu dans le profil neuf");
                for (int key:new int[]{InputConstants.KEY_Y,InputConstants.KEY_H,InputConstants.KEY_N}) {
                    var value=InputConstants.Type.KEYBOARD.getOrCreate(key);
                    if (Arrays.stream(c.options.keyMappings).noneMatch(k -> k.matches(value))) return key;
                }
                throw new AssertionError("Aucune touche de test libre");
            }));
            try {
                player.rebind(next);
                player.guide(true);
                AutoDustScreenGameTest.setDisplay(game,960,720,3,"en_us");
                player.guide(false);
            } finally {
                if (Boolean.TRUE.equals(game.computeOnClient(c -> c.gui.screen() instanceof Panel))) player.close();
                AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
                if (Boolean.TRUE.equals(game.computeOnClient(c -> bound(c)!=InputConstants.KEY_K)))
                    player.rebind(InputConstants.KEY_K);
            }
            player.guide(true);
            server.runOnServer(s -> {
                var level=s.overworld();
                if (!level.getBlockState(WITNESS).is(Blocks.GOLD_BLOCK)
                        || !level.getBlockState(WITNESS.above()).isAir()
                        || !level.getBlockState(WITNESS.below()).is(Blocks.SMOOTH_STONE))
                    throw new AssertionError("Le parcours du guide a modifié la cible ou ses voisins");
            });
        }
    }

    private static @NonNull KeyMapping settings(Minecraft c) {
        return Objects.requireNonNull(Arrays.stream(c.options.keyMappings)
                .filter(key -> key.getName().equals("key.redstoneengineering.tool_settings"))
                .findFirst().orElseThrow());
    }

    private static int bound(Minecraft c) { return KeyMappingHelper.getBoundKeyOf(settings(c)).getValue(); }

    private record Spot(int x,int y) {}
    private record Player(ClientGameTestContext game) {
        private void click(Spot spot) {
            AutoDustScreenGameTest.moveGuiCursor(game,spot.x(),spot.y());
            game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            game.waitTicks(5);
        }

        private void close() {
            game.getInput().pressKey(InputConstants.KEY_ESCAPE);
            AutoDustScreenGameTest.assertClosed(game);
            game.waitTicks(4);
        }

        private void guide(boolean french) {
            game.getInput().pressKey(InputConstants.KEY_F7);
            game.waitForScreen(Panel.class);
            button(french?"Accès":"Quick");
            button(french?"Guide rapide":"Quick guide");
            button(french?"Multiclé":"Wrench");
            var key=Objects.requireNonNull(game.computeOnClient(c -> settings(c).getTranslatedKeyMessage().getString()));
            InspectorJourney.checkLabels(game,french?"ROM · lire / éditer":"ROM · read / edit",
                    french?"Clic milieu pour l’assembleur":"Middle-click for the assembler",
                    key+(french?" ouvre l’assistant":" opens setup"),
                    french?"aperçu puis ta confirmation":"preview and confirmation",
                    french?"Un ? reste inconnu":"A ? stays unknown");
            String prefix=(french?"guide-fr-":"guide-en-")+key;
            game.takeScreenshot(prefix+"-gestes");
            Spot cursor=Objects.requireNonNull(game.computeOnClient(c -> {
                var box=Objects.requireNonNull(c.gui.screen()).getRectangle();
                return new Spot(box.left()+box.width()/2,box.top()+box.height()/2);
            }));
            AutoDustScreenGameTest.moveGuiCursor(game,cursor.x(),cursor.y());
            game.getInput().scroll(-5);
            game.waitFor(c -> c.gui.screen() instanceof Panel p && p.scrollOffset()>0,40);
            game.waitTicks(6);
            game.takeScreenshot(prefix+"-modes");
            game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
            game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
            game.waitTicks(8);
            game.takeScreenshot(prefix+"-rom");
            close();
        }

        private void button(String label) {
            game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),60);
            for (int i=0;i<10;i++) {
                Spot spot=game.computeOnClient(c -> {
                    if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                    for (var child:p.children()) if (child instanceof Button b && b.active && p.reachable(b)
                            && label.equals(b.getMessage().getString()))
                        return new Spot(b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2);
                    return null;
                });
                if (spot!=null) { click(spot); return; }
                game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
                game.waitTicks(5);
            }
            game.takeScreenshot("guide-commande-inaccessible");
            throw new AssertionError("Bouton du guide inaccessible · "+label);
        }

        private static @Nullable Spot visible(ContainerEventHandler root,String label,int top,int bottom) {
            var children=root.children();
            for (int i=0;i<children.size();i++) {
                var child=children.get(i);
                if (root instanceof AbstractSelectionList<?> list &&
                        (list.getRowTop(i)<top || list.getRowBottom(i)>bottom)) continue;
                if (child instanceof Button b && b.active && b.visible && b.getY()>=top && b.getBottom()<=bottom
                        && label.equals(b.getMessage().getString()))
                    return new Spot(b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2);
                if (child instanceof ContainerEventHandler group) {
                    var found=child instanceof AbstractSelectionList<?> list
                            ? visible(group,label,Math.max(top,list.getY()),Math.min(bottom,list.getBottom()))
                            : visible(group,label,top,bottom);
                    if (found!=null) return found;
                }
            }
            return null;
        }

        private void option(String translation) {
            for (int i=0;i<36;i++) {
                Spot spot=game.computeOnClient(c -> {
                    var menu=Objects.requireNonNull(c.gui.screen());
                    String label=translation.isEmpty()?settings(c).getTranslatedKeyMessage().getString()
                            :Component.translatable(Objects.requireNonNull(translation)).getString();
                    return visible(menu,label,0,menu.height);
                });
                if (spot!=null) { click(spot); return; }
                AutoDustScreenGameTest.moveGuiCursor(game,320,170);
                game.getInput().scroll(-6);
                game.waitTicks(4);
            }
            game.takeScreenshot("guide-touche-inaccessible");
            throw new AssertionError("Option inaccessible · "+translation);
        }

        private void rebind(int code) {
            var input=game.getInput();
            input.pressKey(InputConstants.KEY_ESCAPE);
            game.waitForScreen(PauseScreen.class);
            option("menu.options");
            game.waitForScreen(OptionsScreen.class);
            option("options.controls");
            game.waitForScreen(ControlsScreen.class);
            option("controls.keybinds");
            game.waitForScreen(KeyBindsScreen.class);
            option("");
            game.waitFor(c -> c.gui.screen() instanceof KeyBindsScreen s && s.selectedKey==settings(c),30);
            input.pressKey(code);
            game.waitFor(c -> c.gui.screen() instanceof KeyBindsScreen s && s.selectedKey==null && bound(c)==code,30);
            game.waitTicks(5);
            game.takeScreenshot(code==InputConstants.KEY_K?"guide-k-retabli":"guide-touche-changee");
            for (int i=0;i<4;i++) {
                input.pressKey(InputConstants.KEY_ESCAPE);
                game.waitTicks(4);
            }
            AutoDustScreenGameTest.assertClosed(game);
        }
    }
}
