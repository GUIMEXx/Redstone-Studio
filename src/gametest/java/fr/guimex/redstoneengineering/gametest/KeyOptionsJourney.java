package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.autodust.AutoDustScreen;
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
import net.minecraft.network.chat.Component;

import java.util.Arrays;
import java.util.Objects;

/** Les widgets donnent seulement les coordonnées. Défilement, clics et saisie passent par le jeu. */
final class KeyOptionsJourney {
    private static final String MENU="key.redstoneengineering.menu";
    private static final String WORKBENCH="key.redstoneengineering.workbench";
    private final ClientGameTestContext game;
    private record Spot(int x,int y) {}

    private KeyOptionsJourney(ClientGameTestContext game) { this.game=game; }

    private static KeyMapping mapping(Minecraft client,String id) {
        return Arrays.stream(client.options.keyMappings).filter(k -> k.getName().equals(id)).findFirst()
                .orElseThrow(() -> new AssertionError("Touche absente "+id));
    }

    private static int bound(Minecraft client,String id) {
        return KeyMappingHelper.getBoundKeyOf(Objects.requireNonNull(mapping(client,id))).getValue();
    }

    private static Spot find(ContainerEventHandler container,String label,int top,int bottom) {
        var items=container.children();
        for(int i=0;i<items.size();i++) {
            var item=items.get(i);
            if (container instanceof AbstractSelectionList<?> list &&
                    (list.getRowTop(i)<top || list.getRowBottom(i)>bottom)) continue;
            if (item instanceof Button b && b.active && b.visible && b.getY()>=top && b.getBottom()<=bottom
                    && b.getMessage().getString().equals(label))
                return new Spot(b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2);
            if (item instanceof ContainerEventHandler nested) {
                int start=top, end=bottom;
                if (item instanceof AbstractSelectionList<?> list) {
                    start=Math.max(start,list.getY());
                    end=Math.min(end,list.getBottom());
                }
                var found=find(nested,label,start,end);
                if (found!=null) return found;
            }
        }
        return null;
    }

    private Spot locate(String label) {
        for(int n=0;n<36;n++) {
            Spot found=game.computeOnClient(c -> {
                var screen=Objects.requireNonNull(c.gui.screen());
                return find(screen,label,0,screen.height);
            });
            if (found!=null) return found;
            AutoDustScreenGameTest.moveGuiCursor(game,320,170);
            game.getInput().scroll(-6);
            game.waitTicks(4);
        }
        game.takeScreenshot("options-touche-introuvable");
        throw new AssertionError("Bouton introuvable "+label);
    }

    private void click(Spot spot) {
        AutoDustScreenGameTest.moveGuiCursor(game,spot.x(),spot.y());
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        game.waitTicks(4);
    }

    private void option(String id) {
        String label=game.computeOnClient(_ -> Component.translatable(Objects.requireNonNull(id)).getString());
        click(locate(label));
    }

    private void options() {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        game.waitForScreen(PauseScreen.class);
        option("menu.options");
        game.waitForScreen(OptionsScreen.class);
        option("options.controls");
        game.waitForScreen(ControlsScreen.class);
        option("controls.keybinds");
        game.waitForScreen(KeyBindsScreen.class);
        game.waitTicks(5);
    }

    private void back() {
        for (int i=0;i<4;i++) {
            game.getInput().pressKey(InputConstants.KEY_ESCAPE);
            game.waitTicks(4);
        }
        AutoDustScreenGameTest.assertClosed(game);
    }

    private Spot current() {
        return locate(game.computeOnClient(c -> mapping(c,MENU).getTranslatedKeyMessage().getString()));
    }

    private void assign(Spot spot,int key) {
        click(spot);
        game.waitFor(c -> c.gui.screen() instanceof KeyBindsScreen screen && screen.selectedKey==mapping(c,MENU),30);
        game.getInput().pressKey(key);
        game.waitFor(c -> c.gui.screen() instanceof KeyBindsScreen screen && screen.selectedKey==null && bound(c,MENU)==key,30);
        game.waitTicks(5);
    }

    private void check(int active,int inactive) {
        var input=game.getInput();
        input.pressKey(inactive);
        game.waitTicks(7);
        game.runOnClient(c -> {
            if (c.gui.screen()!=null) throw new AssertionError("L’ancienne touche ouvre encore un écran");
        });
        input.holdKey(active);
        try {
            game.waitForScreen(AutoDustScreen.class);
            var first=game.computeOnClient(c -> c.gui.screen());
            game.waitTicks(12);
            game.runOnClient(c -> {
                if (c.gui.screen()!=first) throw new AssertionError("Double ouverture pendant le maintien");
            });
            game.takeScreenshot(active==InputConstants.KEY_F8 ? "options-f8-retablie" : "options-nouvelle-touche");
        } finally { input.releaseKey(active); }
        input.pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
    }

    static void play(ClientGameTestContext game) {
        var journey=new KeyOptionsJourney(game);
        int next=Objects.requireNonNull(game.computeOnClient(c -> {
            if (bound(c,MENU)!=InputConstants.KEY_F8 || bound(c,WORKBENCH)!=InputConstants.KEY_F7)
                throw new AssertionError("Profil initial F7/F8 attendu");
            for(int key:new int[]{InputConstants.KEY_Y,InputConstants.KEY_N,InputConstants.KEY_H}) {
                var candidate=InputConstants.Type.KEYBOARD.getOrCreate(key);
                if (Arrays.stream(c.options.keyMappings).noneMatch(k -> k.matches(candidate))) return key;
            }
            throw new AssertionError("Pas de touche libre dans le profil de test");
        }));
        journey.options();
        var menu=journey.current();
        journey.assign(menu,InputConstants.KEY_F7);
        try {
            game.runOnClient(c -> {
                var keys=(KeyBindsScreen)Objects.requireNonNull(c.gui.screen());
                boolean conflict=keys.children().stream().filter(AbstractSelectionList.class::isInstance)
                        .map(w -> (ContainerEventHandler)w).flatMap(w -> w.children().stream())
                        .filter(ContainerEventHandler.class::isInstance).map(w -> (ContainerEventHandler)w)
                        .flatMap(row -> row.children().stream()).anyMatch(w -> w instanceof Button b
                                && b.isMouseOver(menu.x(),menu.y()) && b.getMessage().getString().contains("["));
                if (bound(c,WORKBENCH)!=InputConstants.KEY_F7 || !conflict)
                    throw new AssertionError("Le conflit F7 doit être visible sans déplacer la touche du menu");
            });
            game.takeScreenshot("options-conflit-f7");
            journey.assign(menu,next);
            game.takeScreenshot("options-touche-libre");
            journey.back();
            journey.check(next,InputConstants.KEY_F8);
            new BeginnerJourney(game).checkBinding(Objects.requireNonNull(game.computeOnClient(c ->
                    Arrays.stream(c.options.keyMappings).filter(k -> k.getName().equals(MENU))
                            .findFirst().orElseThrow().getTranslatedKeyMessage().getString())));
        } finally {
            if (!Boolean.TRUE.equals(game.computeOnClient(c -> c.gui.screen() instanceof KeyBindsScreen))) {
                if (Boolean.TRUE.equals(game.computeOnClient(c -> c.gui.screen()!=null))) {
                    game.getInput().pressKey(InputConstants.KEY_ESCAPE);
                    AutoDustScreenGameTest.assertClosed(game);
                }
                journey.options();
                var changed=journey.current();
                journey.assign(changed,InputConstants.KEY_F8);
            } else journey.assign(menu,InputConstants.KEY_F8);
            journey.back();
        }
        journey.check(InputConstants.KEY_F8,next);
        LogUtils.getLogger().info("Options Minecraft · conflit F7 visible, touche libre {}, retour à F8 par les menus",next);
    }
}
