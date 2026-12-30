package fr.guimex.redstoneengineering.gametest;

import org.jspecify.annotations.NonNull;
import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.instruments.SignalTrace;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;

import java.nio.file.*;
import java.util.List;
import java.util.Objects;

/** Hors manifeste standard. Lecture d’une fixture explicite, jeu sur une copie unique. */
public final class CpuStudyJourney implements FabricClientGameTest {
    private ClientGameTestContext game;
    private TestServerContext server;

    private static void log(Object value) { System.out.println("CPU5 "+value); }

    @Override public void runTest(@NonNull ClientGameTestContext context) {
        game=context;
        Path src=Path.of(Objects.requireNonNull(System.getenv("RE_CPU5_COPY"))).toAbsolutePath().normalize();
        Path saves=Objects.requireNonNull(game.computeOnClient(c->c.gameDirectory.toPath().resolve("saves"))).toAbsolutePath().normalize();
        if (saves.startsWith(src) || !Files.isRegularFile(src.resolve("level.dat"))) throw new AssertionError(src);
        try {
            Files.createDirectories(saves);
            var base=Files.createTempDirectory(saves,"CPU5-test-");
            try (var files=Files.walk(src)) {
                for (var file:files.toList()) {
                    if (file.equals(src)||file.getFileName().toString().equals("session.lock")) continue;
                    if (Files.isSymbolicLink(file)) throw new AssertionError(file);
                    Files.copy(file,base.resolve(src.relativize(file)));
                }
            }
            try (var world=new net.fabricmc.fabric.impl.client.gametest.world.TestWorldSaveImpl(Objects.requireNonNull(game),Objects.requireNonNull(base)).open()) {
                server=world.getServer();
                world.getConnection().waitForChunksRender();
                AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
                game.waitTicks(15);
                server.runCommand("tp @a -28 141 -771 180 65");
                game.waitTicks(45);
                if ("range".equals(System.getenv("RE_CPU5_CASE"))) range();
                else diagnostic();
            }
        } catch (java.io.IOException error) { throw new IllegalStateException(error); }
    }

    private void select(int address) {
        server.runOnServer(s->{
            var w=s.overworld();
            for (int i=0;i<10;i++) {
                var p=new BlockPos(-10,81+2*i,-756);
                var state=w.getBlockState(p);
                if (state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED)!=((address&(1<<i))!=0))
                    ((net.minecraft.world.level.block.LeverBlock)state.getBlock()).pull(state,w,p,s.getPlayerList().getPlayers().getFirst());
            }
        });
    }

    private void clock() {
        server.runOnServer(s->{
            var w=s.overworld();
            var pos=new BlockPos(-28,108,-770);
            var state=w.getBlockState(pos);
            ((net.minecraft.world.level.block.ButtonBlock)state.getBlock()).press(state,w,pos,s.getPlayerList().getPlayers().getFirst());
        });
        game.waitTicks(21);
    }
    private void diagnostic(){
        server.runCommand("gamemode creative @a");
        server.runOnServer(s->{var p=s.getPlayerList().getPlayers().getFirst();
        p.getAbilities().flying=true;
        p.onUpdateAbilities();
        });
        select(0);
        server.runCommand("tp @a -27.5 109 -768.5 0 90");
        game.waitTicks(45);
        log("aim "+game.computeOnClient(c->c.hitResult instanceof BlockHitResult h?h.getBlockPos():null));
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Analyse");
        click("Diagnostic");
        click("3D");
        click("A ·");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitTicks(8);
        server.runCommand("tp @a -29.5 109 -768.5 0 90");
        game.waitTicks(14);
        log("aim "+game.computeOnClient(c->c.hitResult instanceof BlockHitResult h?h.getBlockPos():null));
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("B ·");
        click("Analyser la zone");
        game.waitTicks(6);
        InspectorJourney.checkLabels(game,"3 composants","Estimation 4 GT");
        log("area "+InspectorJourney.displayed(game));
        clock();
        game.waitTicks(18);
        InspectorJourney.checkLabels(game,"observé","32/32");
        log("measure "+InspectorJourney.displayed(game));
        game.takeScreenshot("diag");
        click("Garder l’essai");
        click("Analyser la zone");
        clock();
        game.waitTicks(20);
        InspectorJourney.checkLabels(game,"Référence identique");
        log("ref "+InspectorJourney.displayed(game));
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitTicks(10);
        game.takeScreenshot("trace");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("CPU");
        game.runOnClient(_->fr.guimex.redstoneengineering.client.instruments.CpuStudyChecks.preparePorts());
        click("Configurer");
        click("Charger");
        click("Retour");
        click("Suivre");
        game.waitTicks(8);
        clock();
        game.waitTicks(30);
        InspectorJourney.checkLabels(game,"fronts 1","END non configuré");
        log("debug "+InspectorJourney.displayed(game));
        game.takeScreenshot("cpu5");
        server.runOnServer(s->fr.guimex.redstoneengineering.client.instruments.CpuStudyChecks.verify(s.overworld(),0));
        select(1);
        game.waitTicks(110);
        clock();
        game.waitTicks(65);
        log("second "+InspectorJourney.displayed(game));
        server.runOnServer(s->fr.guimex.redstoneengineering.client.instruments.CpuStudyChecks.verify(s.overworld(),1));
        game.waitTicks(8);
        for(String at:new String[]{"-40.5 126 -774.5","-42.5 126 -775.5","-7.5 119 -753.5","-5.5 119 -753.5","-9.5 89 -757.5"}){
        server.runCommand("tp @a "+at+" 0 0");
        game.waitTicks(8); log("view "+at+" "+InspectorJourney.displayed(game));}
        InspectorJourney.checkLabels(game,"fronts 2","0000000001");
        game.getInput().pressKey(InputConstants.KEY_PAGEUP);
        game.waitTicks(5);
        click("Configurer");
        game.takeScreenshot("settings");
        log("settings "+InspectorJourney.displayed(game));
        click("Sauver");
        click("Charger");
        InspectorJourney.checkLabels(game,"CLK, @, IR, R1, R2");
    }

    private void range(){
        server.runCommand("gamemode creative @a");
        server.runOnServer(s->{var p=s.getPlayerList().getPlayers().getFirst();
        p.getAbilities().flying=true;
        p.onUpdateAbilities();});
        server.runCommand("tp @a -27.5 109 -768.5 0 90");
        game.waitTicks(22);
        game.getInput().pressKey(InputConstants.KEY_J);
        game.waitTicks(10);
        server.runCommand("tp @a -29.5 109 -768.5 0 90");
        game.waitTicks(12);
        game.getInput().pressKey(InputConstants.KEY_J);
        game.waitTicks(10);
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Analyse");
        click("Instruments");
        // Le suivi doit fonctionner dès la pose, sans basculer le réglage.
        game.waitTicks(8);
        log("tracking "+InspectorJourney.displayed(game));
        game.takeScreenshot("suivi");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitTicks(8);
        server.runCommand("tp @a -28 150 -442 180 40");
        game.waitTicks(110);
        server.runOnServer(s->{var w=s.overworld();
        var pos=new BlockPos(-28,108,-770);
        if(w.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null || !w.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.pack(pos)))throw new AssertionError("inactive sector");});
        clock();
        game.waitTicks(24);
        clock();
        game.waitTicks(22);
        game.runOnClient(_->{for(var id:List.of("meter","bus","frequency","analysis","diag","inspect")){
        var text=fr.guimex.redstoneengineering.client.instruments.InstrumentTools.info(id);
        log("HUD "+id+" "+text);
        if(text.isBlank()||text.contains("?"))throw new AssertionError(id+" "+text);
        fr.guimex.redstoneengineering.client.overlay.Overlay.enable(id,true);
        }});
        game.waitTicks(8);
        game.takeScreenshot("hud-far");
        var data=fr.guimex.redstoneengineering.client.instruments.InstrumentTools.trace();
        var window=data.subList(Math.max(0,data.size()-100),data.size());
        log("distance "+window.size()+" lastBus "+data.getLast().bus(2,false)+" offset "+SignalTrace.offset(window,0,1)+" p1 "+SignalTrace.analyze(window,0)+" p2 "+SignalTrace.analyze(window,1));
        if(SignalTrace.analyze(window,0).rises()<2||SignalTrace.analyze(window,1).rises()<2) throw new AssertionError("missing far ticks");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        game.waitTicks(10);
        game.takeScreenshot("oscillo");
        click("Suivi à distance");
        game.waitTicks(45);
        var after=fr.guimex.redstoneengineering.client.instruments.InstrumentTools.trace();
        log("off "+after.getLast().bus(2,false));
        if(!after.getLast().bus(2,false).equals("??"))throw new AssertionError("leak");
        server.runOnServer(s->{var w=s.overworld();
        var pos=new BlockPos(-28,108,-770);
        if(w.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.pack(pos)))throw new AssertionError("sector still active");
        log("release ok");});
    }
    private void click(String label) {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
        for (int page=0;page<10;page++) {
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var widget:p.children()) {
                    if (widget instanceof Button b && b.active && p.reachable(b)
                            && b.getMessage().getString().contains(label))
                        return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                }
                return new int[0];
            });
            if (Objects.requireNonNull(xy).length==2) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(6);
                return;
            }
            game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
            game.waitTicks(4);
        }
        throw new AssertionError("Commande Diagnostic introuvable "+label);
    }
}
