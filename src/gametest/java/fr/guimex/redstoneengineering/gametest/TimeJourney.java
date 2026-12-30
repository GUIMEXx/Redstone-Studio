package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.builder.WorldActivity;
import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import fr.guimex.redstoneengineering.instruments.SignalTrace;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

/** Le monde créatif de test fournit le signal. Les mesures et le temps passent par F7. */
final class TimeJourney {
    private final ClientGameTestContext game;
    private final TestServerContext server;

    private TimeJourney(ClientGameTestContext game, TestServerContext server) {
        this.game = game;
        this.server = server;
    }

    static void play(ClientGameTestContext game, TestServerContext server) {
        var player = new TimeJourney(game,server);
        server.runCommand("tp @a 0.5 91 3.5 180 28");
        game.waitFor(c -> c.level!=null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
        server.runCommand("fill -3 90 -3 4 90 6 minecraft:smooth_stone");
        server.runCommand("fill -3 91 -3 4 95 6 minecraft:air");
        server.runCommand("fill 0 91 0 1 91 0 minecraft:redstone_wire");
        server.runCommand("tp @a 0.5 91 3.5 180 28");
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
        game.waitTicks(12);
        boolean initial = Permissions.allowed(Right.TIME);
        try {
            player.probes();
            player.right(true);
            player.steps();
            player.graph();
            player.breakpoints();
        } finally {
            if (Permissions.allowed(Right.TIME)!=initial) {
                if (Boolean.TRUE.equals(game.computeOnClient(c -> c.gui.screen() instanceof Panel))) player.close();
                player.right(initial);
            }
        }
        server.waitFor(s -> !s.tickRateManager().isFrozen(),60);
    }

    private void right(boolean enabled) {
        if (Permissions.allowed(Right.TIME)==enabled) return;
        open("Accès","Réglages");
        click("Droits");
        click("Contrôle du temps");
        game.waitFor(_ -> Permissions.allowed(Right.TIME)==enabled,40);
        close();
    }

    private void probes() {
        for (int x=0;x<2;x++) {
            aim(x);
            open("Analyse","Instruments");
            click("Sondes");
            click("+ Sonde ici");
            close();
        }
        game.waitFor(_ -> {
            var data = InstrumentTools.trace();
            return !data.isEmpty() && data.getLast().bus(2,false).equals("00");
        },60);
        open("Analyse","Instruments");
        click("Sondes");
        click("Désactiver");
        game.waitFor(_ -> InstrumentTools.trace().getLast().bus(2,false).equals("0?"),60);
        close();
        open("Analyse","Instruments");
        click("Sondes");
        click("Voie précédente");
        click("Désactiver");
        game.takeScreenshot("temps-deux-sondes-coupees");
        close();
        var stopped = InstrumentTools.trace();
        if (stopped.isEmpty() || !stopped.getLast().bus(2,false).equals("0?"))
            throw new AssertionError("Dernière mesure perdue à la désactivation");
        var counts = WorldActivity.snapshot();
        server.runCommand("setblock 0 90 0 minecraft:redstone_block");
        long start = tick();
        server.waitFor(s -> s.overworld().getGameTime()>=start+20,80);
        if (!stopped.equals(InstrumentTools.trace()) || !counts.equals(WorldActivity.snapshot()))
            throw new AssertionError("Acquisition résiduelle avec toutes les voies désactivées");
        open("Analyse","Instruments");
        click("Sondes");
        click("Réactiver");
        game.waitFor(_ -> InstrumentTools.trace().getLast().level(0)==15,60);
        var resumed = InstrumentTools.trace();
        var gap = resumed.get(stopped.size());
        var first = resumed.get(stopped.size()+1);
        if (!gap.bus(2,false).equals("??") || gap.tick<=start+20 || first.tick!=gap.tick+1
                || first.level(0)!=15 || first.level(1)!=SignalTrace.UNKNOWN || first.rising(gap,0)
                || SignalTrace.analyze(resumed,0).rises()!=0)
            throw new AssertionError("Lacune de reprise ou faux front");
        close();
        LogUtils.getLogger().info("MES-02 · zéro lecture et zéro trame pendant 20 GT, reprise au GT {} sans faux front",gap.tick);
    }

    private void name(@NonNull String label) {
        click("Nom de sonde");
        var input=game.getInput();
        input.pressKey(InputConstants.KEY_END);
        input.pressKey(InputConstants.KEY_BACKSPACE);
        input.pressKey(InputConstants.KEY_BACKSPACE);
        input.typeChars(label);
        game.waitTicks(4);
    }

    private InstrumentTools.ScopeView graphView() {
        return Objects.requireNonNull(game.computeOnClient(_ -> InstrumentTools.scopeView()));
    }

    private void graph() {
        server.runCommand("setblock 0 90 0 minecraft:smooth_stone");
        server.runCommand("setblock 1 91 0 minecraft:repeater[facing=west,delay=1]");
        // Les deux fronts mesurés sont émis par les ticks des répéteurs vanilla.
        server.runCommand("setblock -1 91 0 minecraft:repeater[facing=west]");
        open("Analyse","Instruments");
        click("Sondes");
        name("CLK");
        click("Couleur");
        click("Voie suivante");
        click("Réactiver");
        name("WRITE");
        click("Couleur");
        var live=graphView();
        if (!live.names().equals(java.util.List.of("CLK","WRITE"))
                || !live.colors().equals(java.util.List.of(1,2))) throw new AssertionError(live.names()+" "+live.colors());
        click("Oscillo");
        game.waitTicks(10);
        server.runCommand("setblock -2 91 0 minecraft:redstone_block");
        game.waitTicks(13);
        server.runCommand("setblock -2 91 0 minecraft:air");
        game.waitTicks(14);
        click("Figer le tracé");
        var frozen=graphView();
        if (!frozen.held() || SignalTrace.offset(frozen.frames(),0,1).orElse(-1L)!=2)
            throw new AssertionError("Décalage de deux GT attendu, figé="+frozen.held()+" écart="+SignalTrace.offset(frozen.frames(),0,1)+" bus="+frozen.frames().stream().skip(Math.max(0,frozen.frames().size()-65)).map(f->f.bus(2,false)).toList());
        click("Montée précédente");
        long rise=graphView().frames().getLast().tick;
        click("Zoom ×");
        click("Zoom ×");
        var zoomed=graphView();
        if (zoomed.zoom()==frozen.zoom() || zoomed.frames().getLast().tick!=rise
                || zoomed.frames().getLast().level(1)!=15 || zoomed.frames().size()>=zoomed.timeline().size()
                || InstrumentTools.trace().getLast().tick<=frozen.frames().getLast().tick)
            throw new AssertionError("Front perdu après zoom ou acquisition interrompue");
        game.getInput().pressKey(InputConstants.KEY_PAGEUP);
        game.waitTicks(6);
        game.takeScreenshot("mesures-front-centre");
        AutoDustScreenGameTest.setDisplay(game,960,720,3,"fr_fr");
        game.waitTicks(6);
        game.takeScreenshot("mesures-front-compact");
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
        game.waitTicks(7);
        click("Direct");
        close();
        LogUtils.getLogger().info("CLK et WRITE · écart 2 GT, montée WRITE au GT {} maintenue après zoom",rise);
    }

    private void breakpoints() {
        open("Analyse","Instruments");
        click("Temps");
        for (int mode=1;mode<=4;mode++) {
            server.runCommand("setblock -2 91 0 minecraft:air");
            game.waitTicks(7);
            if (mode==2) {
                click("Bus");
                game.getInput().typeChars("11");
            }
            click("#"+mode+" ");
            server.runCommand("setblock -2 91 0 minecraft:redstone_block");
            server.waitFor(s -> s.tickRateManager().isFrozen(),60);
            long now=tick();
            frozenAt(now);
            var last=InstrumentTools.trace().getLast();
            if (last.tick!=now || !last.bus(2,false).equals(mode==1?"10":"11"))
                throw new AssertionError("Pause #"+mode+" à "+now+" · "+last.tick+" "+last.bus(2,false));
            game.getInput().pressKey(InputConstants.KEY_PAGEUP);
            game.waitTicks(6);
            InspectorJourney.checkLabels(game,"GT "+now+"  ·  #"+mode);
            game.takeScreenshot("temps-arret-"+mode);
            click("Reprendre");
            server.waitFor(s -> !s.tickRateManager().isFrozen(),50);
            LogUtils.getLogger().info("Pause #{} · GT {} · bus {}",mode,now,last.bus(2,false));
        }
        close();
    }

    private long tick() {
        long[] result = {0};
        server.runOnServer(s -> result[0]=s.overworld().getGameTime());
        return result[0];
    }

    private void frozenAt(long expected) {
        game.waitTicks(5);
        server.runOnServer(s -> {
            long actual = s.overworld().getGameTime();
            if (!s.tickRateManager().isFrozen() || s.tickRateManager().isSteppingForward() || actual!=expected)
                throw new AssertionError("Pause attendue au GT "+expected+", obtenu "+actual);
        });
    }

    private void steps() {
        open("Analyse","Instruments");
        click("Temps");
        click("Pause");
        server.waitFor(s -> s.tickRateManager().isFrozen(),50);
        long start = tick();
        frozenAt(start);
        click("+1 GT");
        frozenAt(start+1);
        click("+1 RT");
        frozenAt(start+3);
        for (String value : new String[]{"0","201","200"}) {
            game.getInput().pressKey(InputConstants.KEY_PAGEUP);
            game.waitTicks(5);
            click("Avance en pause");
            var input = game.getInput();
            input.pressKey(InputConstants.KEY_END);
            for (int i=0;i<3;i++) input.pressKey(InputConstants.KEY_BACKSPACE);
            input.typeChars(Objects.requireNonNull(value));
            game.waitFor(c -> c.gui.screen() instanceof Panel p && p.children().stream().anyMatch(w ->
                    w instanceof EditBox e && e.getMessage().getString().contains("Avance en pause")
                    && e.getValue().equals(value)),30);
            click("Avancer du nombre choisi");
            if (value.equals("200")) {
                server.waitFor(s -> s.overworld().getGameTime()>=start+203,350);
                frozenAt(start+203);
            } else frozenAt(start+3);
            game.takeScreenshot("temps-pas-"+value);
        }
        game.getInput().pressKey(InputConstants.KEY_PAGEUP);
        game.waitTicks(5);
        click("Reprendre");
        server.waitFor(s -> !s.tickRateManager().isFrozen() && s.overworld().getGameTime()>start+203,60);
        close();
        LogUtils.getLogger().info("TMP-01 · gel confirmé au GT {}, pas 1, 2 et 200 GT exacts, 0 et 201 sans effet",start);
    }

    private void aim(int x) {
        game.getInput().lookAt(x==0 ? 180 : -162,28);
        var target = new BlockPos(x,91,0);
        game.waitFor(c -> c.gui.screen()==null && c.hitResult instanceof BlockHitResult hit
                && hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(target),60);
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
                    if (child instanceof AbstractWidget b && (b instanceof Button || b instanceof EditBox)
                            && (!label.equals("Bus") || b instanceof EditBox)
                            && b.active && p.reachable(b)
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
            boolean rewind=page==0 && Boolean.TRUE.equals(game.computeOnClient(c ->
                    c.gui.screen() instanceof Panel p && p.scrollOffset()>0));
            game.getInput().pressKey(rewind ? InputConstants.KEY_PAGEUP : InputConstants.KEY_PAGEDOWN);
            game.waitTicks(4);
        }
        game.takeScreenshot("temps-echec");
        throw new AssertionError("Commande inaccessible · "+label);
    }
}
