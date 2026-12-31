package fr.guimex.redstoneengineering.client.builder;

import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.client.lab.RomWrench;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.wrench.WrenchItem;
import fr.guimex.redstoneengineering.wrench.WrenchServer.Action;
import fr.guimex.redstoneengineering.wrench.WrenchServer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

import static com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
import static com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_MIDDLE;
import static com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;
import static fr.guimex.redstoneengineering.client.builder.DiodeControls.*;
import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Gestes de la main principale. La molette ne touche jamais au contenu des cases. */
public final class Wrench {
    enum Mode {
        BUILD("Construction", "Build"), SELECT("Sélection", "Select"), TUNE("Réglage", "Tune"),
        COPY("Copie", "Copy"), ROUTE("Routage", "Route"), ROM("ROM", "ROM");
        final String fr, en;
        Mode(String fr, String en) { this.fr = fr; this.en = en; }
        @NonNull String title() { return tr(fr, en); }
        Mode next(int steps) { return values()[Math.floorMod(ordinal() + steps, values().length)]; }
    }
    public static boolean hud = true, compact, ghost = true;
    static Mode mode = Mode.BUILD;
    static int index;
    static boolean modeWheel;
    static long activity;
    private static boolean equipped, shifted;
    private static double scroll;
    private static Direction facing;

    private Wrench() {}

    public static void openPalette(Runnable inspect,Runnable instruments,Runnable diagnostics) {
        var client=Minecraft.getInstance();
        if (equipped(client)) client.gui.setScreen(new WrenchPalette(inspect,instruments,diagnostics));
    }

    static void select(Mode next,int slot) {
        var client=Minecraft.getInstance();
        if (!equipped(client)) return;
        if (next!=mode && mode==Mode.ROM) RomWrench.clear();
        boolean enter=mode!=next && next==Mode.ROM;
        scroll=0;
        mode=next;
        if (slot>=0 && next==Mode.BUILD) { index=slot; facing=null; }
        if (slot>=0 && next==Mode.ROUTE) BuilderTools.settings().width(slot+1);
        client.gui.setScreen(null);
        if (enter) RomWrench.enter();
        touch(false);
    }

    public static void register() {
        WrenchView.register();
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((_, _) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((_, _) -> reset());
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            boolean current = equipped(c);
            if (current && !equipped) touch(false);
            if (!current && equipped) RomWrench.clear();
            if (!current || c.gui.screen() != null) {
                scroll = 0;
                BuilderTools.stopOutputs();
            }
            equipped = current;
            if (current && ghost && !c.gui.hud.isHidden() && c.gui.screen() == null && c.gui.overlay() == null
                    && Permissions.allowed(Permissions.Right.PLACE) && (mode == Mode.BUILD || mode == Mode.TUNE)) {
                var action = aim(c);
                if (action != null) WrenchView.preview(c, action, mode == Mode.TUNE);
            }
        });
    }

    private static void reset() {
        RomWrench.clear();
        equipped = false;
        mode = Mode.BUILD;
        index = wheel.getFirst();
        facing = null;
        scroll = 0;
    }

    public static boolean equipped(Minecraft c) {
        var player = c.player;
        return player != null && privateCreative(c) && player.getMainHandItem().is(WrenchItem.ITEM);
    }

    private static boolean input(Minecraft c, long window) {
        return c.getWindow().handle() == window && c.isWindowActive() && c.gui.screen() == null
                && c.gui.overlay() == null && c.mouseHandler.isMouseGrabbed() && equipped(c);
    }

    private static void touch(boolean modes) {
        modeWheel = modes;
        activity = System.nanoTime();
    }

    private static final fr.guimex.redstoneengineering.workbench.Notebook favorites =
            new fr.guimex.redstoneengineering.workbench.Notebook(net.fabricmc.loader.api.FabricLoader.getInstance()
                    .getConfigDir().resolve("re-wrench.json"));
    static final java.util.List<Integer> catalogue=java.util.stream.IntStream.range(0,WrenchItem.PARTS.size()).boxed().toList();
    static java.util.List<Integer> wheel=loadWheel(favorites);

    private static String id(int slot) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(java.util.Objects.requireNonNull(WrenchItem.PARTS.get(slot))).toString();
    }

    static java.util.List<Integer> loadWheel(fr.guimex.redstoneengineering.workbench.Notebook source) {
        var slots=new java.util.LinkedHashSet<Integer>();
        for (String saved:source.get("wheel","").split(",")) {
            for (int slot:catalogue) if (id(slot).equals(saved)) slots.add(slot);
        }
        return slots.isEmpty()?catalogue:java.util.List.copyOf(slots);
    }

    static boolean writeWheel(fr.guimex.redstoneengineering.workbench.Notebook target,java.util.List<Integer> slots) {
        if (slots.isEmpty() || !catalogue.containsAll(slots) || slots.stream().distinct().count()!=slots.size()) return false;
        return target.put("wheel",slots.stream().map(slot->id(slot)).collect(java.util.stream.Collectors.joining(",")));
    }

    static boolean saveWheel(java.util.List<Integer> slots) {
        if (!writeWheel(favorites,slots)) return false;
        wheel=java.util.List.copyOf(slots);
        select(Mode.BUILD,wheel.getFirst());
        return true;
    }

    private static int step(int n) {
        if (n==0) return index;
        int current=wheel.indexOf(index);
        if (current<0 && n<0) current=0;
        return wheel.get(Math.floorMod(current+n,wheel.size()));
    }

    static Item part(int steps) {
        return WrenchItem.PARTS.get(step(steps));
    }

    static BlockState target(Minecraft c) {
        var level=c.level;
        return c.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && level != null
                ? level.getBlockState(hit.getBlockPos()) : null;
    }

    static Item sampleItem(BlockState state) {
        if (state == null) return Items.AIR;
        if (state.is(Blocks.REDSTONE_WALL_TORCH)) return Items.REDSTONE_TORCH;
        return state.getBlock().asItem();
    }

    static boolean directional(Item item) {
        return item == Items.PISTON || item == Items.STICKY_PISTON || item == Items.OBSERVER || item == Items.LEVER;
    }

    public static boolean scroll(long window, double delta) {
        var c = Minecraft.getInstance();
        if (!input(c, window)) return false;
        if (!Double.isFinite(delta) || delta == 0) return true;
        boolean shift = c.hasShiftDown();
        if (shift != shifted || delta * scroll > 0) scroll = 0;
        shifted = shift;
        scroll -= Math.clamp(delta, -32, 32);
        int n = (int) scroll;
        scroll -= n;
        if (n == 0) return true;
        touch(shift);
        if (shift) {
            if (mode == Mode.ROM) RomWrench.clear();
            mode = mode.next(n);
            if (mode == Mode.ROM) RomWrench.enter();
            return true;
        }
        switch (mode) {
            case BUILD -> {
                index = step(n);
                facing = null;
            }
            case SELECT -> { if ((n & 1) != 0) BuilderTools.changeSelection(); }
            case TUNE -> {
                var item = sampleItem(target(c));
                if (item == Items.COMPARATOR) subtract ^= (n & 1) != 0;
                else if (directional(item)) rotate(c, n);
                else delay = 1 + Math.floorMod(delay - 1 + n, 4);
                changed();
            }
            case COPY -> BuilderTools.changeSlot(n);
            case ROUTE -> BuilderTools.settings().width(1+Math.floorMod(BuilderTools.routeBits()-1+n,32));
            case ROM -> RomWrench.scroll(n);
        }
        return true;
    }

    static Direction orientation() { return facing; }

    static Direction direction(@NonNull BlockState state) {
        if (DiodeBlock.isDiode(state)) return state.getValue(DiodeBlock.FACING).getOpposite();
        if (state.hasProperty(DirectionalBlock.FACING)) return state.getValue(DirectionalBlock.FACING);
        if (state.hasProperty(LeverBlock.FACING)) return state.getValue(LeverBlock.FACING);
        return null;
    }

    private static void rotate(Minecraft c, int steps) {
        var target = target(c);
        Item item = mode == Mode.TUNE ? sampleItem(target) : part(0);
        if (item == Items.REPEATER || item == Items.COMPARATOR) {
            if (!locked && target != null && DiodeBlock.isDiode(target)) output = direction(target);
            output = Direction.from2DDataValue(Math.floorMod(output.get2DDataValue() + steps, 4));
            locked = true;
            changed();
        } else if (directional(item)) {
            Direction d = facing == null && target != null ? direction(target) : facing;
            if (d == null) d = Direction.NORTH;
            if (item == Items.LEVER) facing = Direction.from2DDataValue(Math.floorMod(d.get2DDataValue() + steps, 4));
            else facing = Direction.values()[Math.floorMod(d.ordinal() + steps, 6)];
        } else notice(tr("Sens automatique", "Automatic direction"));
    }

    private static void pick(Minecraft c) {
        var state = target(c);
        int i = WrenchItem.PARTS.indexOf(sampleItem(state));
        if (state == null || i < 0 || !Permissions.allowed(Permissions.Right.MEASURE)) {
            notice(tr("Vise une pièce à copier", "Aim at a part to copy"));
            return;
        }
        index = i;
        facing = null;
        if (DiodeBlock.isDiode(state)) {
            output = direction(state);
            locked = true;
            if (state.is(Blocks.REPEATER)) delay = state.getValue(RepeaterBlock.DELAY);
            else subtract = state.getValue(ComparatorBlock.MODE) == ComparatorMode.SUBTRACT;
            changed();
        } else if (directional(part(0))) facing = direction(state);
        notice(tr("Prélevé · ", "Picked · ") + part(0).getDefaultInstance().getHoverName().getString());
    }

    private static Action aim(Minecraft c) {
        var level = c.level;
        var player = c.player;
        if (!(c.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || level == null || player == null) return null;
        var item = mode == Mode.TUNE ? sampleItem(target(c)) : part(0);
        if (item == null) return null;
        Direction dir = directional(item) ? facing : locked ? output : null;
        if (item == Items.LEVER && dir != null && dir.getAxis().isVertical()) dir = null;
        return new Action(player.getUUID(), level.dimension(), hit, item, dir, delay, subtract, Permissions.revision());
    }

    private static void apply(Minecraft c) {
        var server = c.getSingleplayerServer();
        var action = aim(c);
        boolean adjust = mode == Mode.TUNE;
        if (action == null || server == null) { notice(tr("Vise un bloc", "Aim at a block")); return; }
        if (!Permissions.allowed(Permissions.Right.PLACE)) {
            notice(tr("Active Pose assistée dans Droits", "Enable assisted placement in Rights"));
            return;
        }
        var level = c.level;
        server.execute(() -> {
            boolean ok = adjust ? WrenchServer.adjust(server, action) : WrenchServer.place(server, action);
            c.execute(() -> {
                var player = c.player;
                if (level != c.level || player == null || !equipped(c)) return;
                if (ok) player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getInteractAnimation(), false);
                else notice(adjust ? tr("Rien n’a changé. Vérifie le bloc visé et le réglage.", "No change. Check the target and setting.")
                        : tr("Pose refusée. Rapproche-toi et vérifie le support.", "Can’t place here. Move closer and check the support."));
            });
        });
    }

    public static boolean click(long window, int button) {
        var c = Minecraft.getInstance();
        if (button != MOUSE_BUTTON_LEFT && button != MOUSE_BUTTON_MIDDLE && button != MOUSE_BUTTON_RIGHT) return false;
        if (!input(c, window)) return false;
        touch(false);
        if (BuilderTools.outputClick(button == MOUSE_BUTTON_RIGHT)) return true;
        if ((mode==Mode.SELECT || mode==Mode.ROUTE) && button==MOUSE_BUTTON_RIGHT && c.hasShiftDown()) {
            BuilderTools.wrenchOutput(mode==Mode.SELECT?0:BuilderTools.routeBits());
            return true;
        }
        if (mode == Mode.ROM && button == MOUSE_BUTTON_MIDDLE) RomWrench.assembler();
        else if (button == MOUSE_BUTTON_MIDDLE) pick(c);
        else switch (mode) {
            case ROM -> RomWrench.inspect(button == MOUSE_BUTTON_RIGHT);
            case BUILD, TUNE -> {
                if (button == MOUSE_BUTTON_RIGHT) apply(c);
                else if (c.hasShiftDown()) { locked = false; facing = null; changed(); }
                else rotate(c, 1);
            }
            case SELECT -> BuilderTools.action("selection", button == MOUSE_BUTTON_RIGHT);
            case COPY -> {
                if (button == MOUSE_BUTTON_LEFT) BuilderTools.rotateTemplate();
                else Workbench.wrenchPreview(false, 0);
            }
            case ROUTE -> {
                if (button == MOUSE_BUTTON_LEFT) BuilderTools.routeStart();
                else Workbench.wrenchPreview(true, BuilderTools.routeBits());
            }
        }
        return true;
    }

    public static boolean romMode() {
        return mode == Mode.ROM && equipped(Minecraft.getInstance());
    }

    public static void configure() {
        if (mode == Mode.ROM) { RomWrench.assistant(); return; }
        Workbench.wrenchSettings(mode == Mode.ROUTE, switch (mode) {
            case BUILD, TUNE, ROM -> 1;
            case SELECT -> 0;
            case COPY -> 3;
            case ROUTE -> 0;
        });
    }
}
