package fr.guimex.redstoneengineering.client.workbench;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.autodust.PanelTransition;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.client.ui.Industrial.Style;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static fr.guimex.redstoneengineering.client.ui.Industrial.*;

/** Fenêtre commune. Les éléments du corps défilent indépendamment des commandes de navigation. */
public final class Panel extends Screen implements Navigation.Page {
    private static final int HEADER = 30, FOOTER = 28;
    private int bodyStart = HEADER;
    private int tab;
    boolean details;
    final ShortcutSettings shortcuts = new ShortcutSettings();
    final Tutorial tutorial = new Tutorial();
    private String boxKey;
    private WindowBounds origin;
    private boolean closing;
    private boolean titleTap;
    private int tapX, tapY;
    private int slide;
    private final PanelTransition scrollMotion = new PanelTransition();
    private final List<Button> barButtons = new ArrayList<>();
    private final List<String> barNames = new ArrayList<>();
    private final List<Button> tabButtons = new ArrayList<>();
    private final PanelTransition entrance = new PanelTransition();
    private int windowX, windowY, preferredWidth, preferredHeight;
    private final List<Row> rows = new ArrayList<>();
    private final List<AbstractWidget> fixed = new ArrayList<>();
    private final Workbench.Page page;
    private final Panel previous;
    private Runnable circuitForm;
    public void circuitForm(Runnable form) {
        circuitForm=form;
        top();
    }
    private fr.guimex.redstoneengineering.client.lab.BoardCanvas savedCanvas;

    @Override public boolean inWorkbench() { return !closing; }
    boolean capturing() { return shortcuts.capturing(); }
    @Override public boolean canResume() { return !full || Workbench.labAccess(); }

    private Panel parentFor(Workbench.Page target) {
        for (Panel p=this; p!=null; p=p.previous) if (p.page==target) return p.previous;
        return this;
    }

    private void back() {
        if (previous!=null && previous.canResume()) minecraft.gui.setScreen(previous);
        else if (page!=Workbench.Page.HOME) Navigation.home();
        else onClose();
    }
    private final boolean full;
    private boolean labGranted, classic;
    private long accessRevision;
    private String labLanguage = "";
    private String hint="";
    private fr.guimex.redstoneengineering.client.lab.BoardCanvas canvas;

    public void hint(String value) { hint=value; }
    private int x, y, w, h, scroll, content, drag, dx, dy;
    private String message = "";
    private boolean refreshPending, collapsed, revealResult;
    private static final String DEFAULT_STYLE = "RE1-D-100-FFBA64";
    private static String style = Workbench.book.get("theme", DEFAULT_STYLE);
    private String draft = style;
    private float textScale;
    private int accent;
    private boolean light;
    private int opacity = 100;
    private int ink(int color) {
        int tint = color == EDGE ? accent : !light ? color : color == COPPER ? 0xFF884009 : 0xFF152A3B;
        return opacity == 100 ? tint : alpha(tint, opacity);
    }

    void applyStyle(String next) {
        if (!validStyle(next)) {
            message(tr("Format ou contraste invalide. Essaie le thème par défaut.", "Check format and contrast. Try the default theme."));
            return;
        }
        if (Workbench.save(this, "theme", next)) {
            draft = style = next;
            refresh();
        }
    }

    private static boolean validStyle(String next) {
        if (!next.matches("RE1-[LD]-(100|125|150)-[0-9a-fA-F]{6}")) return false;
        int rgb = Integer.parseInt(next.substring(10), 16);
        int brightness = (299 * (rgb >> 16) + 587 * (rgb >> 8 & 255) + 114 * (rgb & 255)) / 1000;
        return next.charAt(4) == 'L' ? brightness <= 110 : brightness >= 145;
    }

    void styleOptions() {
        heading(tr("Aspect et accessibilité", "Appearance and accessibility"));
        pair(tr("Clair", "Light"), () -> applyStyle("RE1-L-" + style.substring(6, 10) + "00575F"),
                tr("Sombre", "Dark"), () -> applyStyle("RE1-D-" + style.substring(6, 10) + "FFBA64"));
        button(tr("Taille des explications · ", "Explanation size · ") + style.substring(6, 9) + "%", () -> {
            String scale = textScale == 1 ? "125" : textScale == 1.25f ? "150" : "100";
            applyStyle(style.substring(0, 6) + scale + style.substring(9));
        });
        field(tr("Profil à copier ou coller · les 6 derniers signes règlent la couleur", "Copy or paste a profile · the last 6 characters set the color"),
                draft, 16, s -> { draft = s; message(""); });
        pair(tr("Appliquer", "Apply"), () -> applyStyle(draft), tr("Par défaut", "Defaults"), () -> applyStyle(DEFAULT_STYLE));
        if (details) text(tr("Exemple · ", "Example · ")+DEFAULT_STYLE);
    }
    public boolean lightTheme() { return light; }
    public int contentWidth() { return w - 22; }
    public boolean reachable(AbstractWidget control) {
        return control.visible && (barButtons.contains(control) || fixed.contains(control) || control.getY() >= y + bodyStart &&
                control.getBottom() <= y + h - FOOTER);
    }

    /** L'onglet reste à portée pendant le défilement. */
    private void reflowTabs() {
        int n = tabButtons.size();
        if (n == 0) return;
        int available = contentWidth() + 3;
        // Répartir selon la largeur réelle des mots dans la langue active.
        int lines = 0;
        for (int first = 0; first < n; lines++) {
            int last = first, used = 0;
            while (last < n) {
                int need = font.width(tabButtons.get(last).getMessage()) + 9;
                if (last > first && used + need > available) break;
                used += need;
                last++;
            }
            int left = 0;
            for (int i = first; i < last; i++) {
                var b = tabButtons.get(i);
                int span = i == last - 1 ? available - left
                        : font.width(b.getMessage()) + 9 + (available - used) / (last - first);
                place(b, x + 9 + left, span - 3);
                b.setY(y + HEADER + lines * 20);
                left += span;
            }
            first = last;
        }
        bodyStart = HEADER + 20 * lines + 2;
    }

    private void place(AbstractWidget widget, int left, int width) {
        widget.setX(left);
        if (widget.getWidth() == width) return;
        if (widget instanceof Industrial.Control button) button.fit(width);
        else widget.setWidth(width);
    }

    private void reflow(Row row) {
        if (row.percent!=null) return;
        if (row.source != null) {
            row.previous = null;
            return;
        }
        var a = row.widgets.getFirst();
        row.height = a.getHeight() + 4;
        row.stacked = false;
        if (row.grid>0) {
            int columns=Math.min(row.grid,Math.max(1,(contentWidth()+2)/24));
            int n=row.widgets.size();
            row.height=23*((n+columns-1)/columns);
            for (int i=0;i<n;i++) {
                int left=(i%columns)*(contentWidth()+2)/columns;
                int end=(i%columns+1)*(contentWidth()+2)/columns;
                place(row.widgets.get(i),x+9+left,end-left-2);
            }
            row.gridColumns=columns;
            return;
        }
        switch (row.widgets.size()) {
            case 3 -> {
                place(a, x + 10, w - 68);
                row.widgets.get(1).setX(x + w - 54);
                row.widgets.get(2).setX(x + w - 32);
            }
            case 2 -> {
                var b = row.widgets.getLast();
                int half = (contentWidth() - 4) / 2;
                row.stacked = a.getHeight() != 21 && Math.max(font.width(a.getMessage()), font.width(b.getMessage())) > half - 6;
                if (row.stacked) row.height *= 2;
                place(a, x + 9, row.stacked ? contentWidth() : half);
                place(b, row.stacked ? x + 9 : x + half + 13, row.stacked ? contentWidth() : half);
            }
            default -> {
                if (a instanceof EditBox) place(a, x + 10, w - 24);
                else if (a instanceof Industrial.Control) place(a, x + 9, contentWidth());
                else {
                    int size = Math.min(contentWidth(), row.naturalWidth);
                    place(a, x + (w - size) / 2, size);
                }
            }
        }
    }

    /** Un geste déplace les contrôles existants. Seule la largeur impose de recalculer les lignes. */
    private void placeBar() {
        int top = y >= 22 ? y - 21 : y + h + 3;
        int room = Math.max(x, width-x-w) - 3;
        boolean column = room >= 29 && (Industrial.sidebar || top + 18 > height);
        int size = column ? Math.min(108, room) : 29;
        int left = x >= size + 3 ? x - size - 3 : x + w + 3;
        int i = 0;
        for (var button : barButtons) {
            if (button instanceof Industrial.Control control) control.fitShortcut(size, barNames.get(i));
            button.visible = column || top + 18 <= height;
            button.setX(column ? left : x + i * 31);
            button.setY(column ? y + i * 20 : top);
            i++;
        }
    }

    private void position(WindowBounds box) {
        int deltaX = box.x() - x, deltaY = box.y() - y;
        int dw = box.width() - w, dh = box.height() - h;
        x = box.x(); y = box.y(); w = box.width(); h = box.height();
        placeBar();
        for (var widget : fixed) {
            boolean footer = widget.getY() >= y - deltaY + bodyStart;
            widget.setX(widget.getX() + deltaX + dw);
            widget.setY(widget.getY() + deltaY + (footer ? dh : 0));
        }
        if (dw != 0) {
            reflowTabs();
            for (Row row : rows) reflow(row);
            layoutRows();
        } else {
            for (Row row : rows) for (var widget : row.widgets) widget.setX(widget.getX() + deltaX);
            positionRows();
        }
    }

    public int tabs(String... labels) {
        if (labels.length == 0) throw new IllegalArgumentException("Onglets vides");
        tab = Math.clamp(tab, 0, labels.length - 1);
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            var button = control(9, HEADER, contentWidth(), 17, labels[i], () -> tab(index), Style.TAB, i == tab, ItemStack.EMPTY);
            fixed.add(button);
            tabButtons.add(button);
        }
        reflowTabs();
        return tab;
    }

    public void tab(int next) {
        shortcuts.stopListening();
        tutorial.pause();
        if (page == Workbench.Page.HOME && next != tab) loadBox(next);
        if (next!=tab) AreaPanel.cancel(this);
        tab = next;
        message = "";
        top();
    }

    public void primary(String name, Runnable action) {
        widgets(control(9, 0, contentWidth(), 18, name, action, Style.PRIMARY, false, ItemStack.EMPTY));
    }

    public void toggle(String name, boolean on, Runnable action) {
        widgets(control(9, 0, contentWidth(), 19, name, action, Style.SWITCH, on, ItemStack.EMPTY));
    }

    void cards(String first, @NonNull Item a, Runnable left, String second, @NonNull Item b, Runnable right) {
        int half = (contentWidth() - 4) / 2;
        widgets(control(9, 0, half, 21, first, left, Style.CARD, false, new ItemStack(a)),
                control(13 + half, 0, half, 21, second, right, Style.CARD, false, new ItemStack(b)));
    }

    void search(String name, String initial, @NonNull Consumer<String> change, Runnable clear) {
        EditBox field = new EditBox(font, x + 10, 0, w - 68, 17, Component.literal(Objects.requireNonNull(name)));
        field.setMaxLength(45);
        field.setValue(Objects.requireNonNull(initial));
        field.setHint(Component.literal(Objects.requireNonNull(name)));
        field.setResponder(change);
        widgets(addWidget(field), searchKey(w - 54, "→", tr("Rechercher", "Search"), this::top),
                searchKey(w - 32, "×", tr("Tout afficher", "Show all"), clear));
    }

    private Button searchKey(int left, String glyph, String name, Runnable action) {
        var key = command(left, 0, 19, glyph, action);
        key.setMessage(Component.literal(Objects.requireNonNull(name)));
        key.setTooltip(net.minecraft.client.gui.components.Tooltip.create(key.getMessage()));
        return key;
    }

    private static final class Row {
        List<AbstractWidget> widgets = List.of();
        Supplier<String> source;
        java.util.function.IntSupplier percent;
        String previous;
        List<FormattedCharSequence> lines = List.of();
        int top, height, ink, naturalWidth, grid, gridColumns;
        boolean stacked;
    }

    Panel(Workbench.Page page, int initialTab) {
        super(Component.literal(page.title()));
        this.page = page;
        previous = page!=Workbench.Page.HOME && Minecraft.getInstance().gui.screen() instanceof Panel current
                ? current.parentFor(page) : null;
        full = Workbench.laboratory(page) && !LocalPolicy.online();
        tab = initialTab;
        loadBox(page == Workbench.Page.HOME ? initialTab : Workbench.workspace());
        if (motion) entrance.animateTo(1, System.nanoTime(), PanelTransition.OPEN_NS);
        else entrance.snap(1);
    }

    private void loadBox(int workspace) {
        boxKey = (workspace == 0 ? "" : "space." + workspace + ".") + "box." + page.name();
        windowX = windowY = preferredWidth = preferredHeight = -1;
        String config = Workbench.book.get(boxKey, "");
        if (config.matches("[0-9]{1,5}(,[0-9]{1,5}){3}")) {
            int[] box = java.util.Arrays.stream(config.split(",")).mapToInt(Integer::parseInt).toArray();
            windowX = box[0];
            windowY = box[1];
            preferredWidth = box[2];
            preferredHeight = box[3];
        }
    }

    public static @NonNull String tr(String fr, String en) {
        return Objects.requireNonNull(Minecraft.getInstance().getLanguageManager().getSelected().startsWith("fr") ? fr : en);
    }

    @Override
    protected void init() {
        accessRevision = Permissions.revision();
        {
            String language = Minecraft.getInstance().getLanguageManager().getSelected();
            if (!labLanguage.isEmpty() && !labLanguage.equals(language)) message = "";
            labLanguage = language;
        }
        if (!validStyle(style)) draft = style = DEFAULT_STYLE;
        light = style.charAt(4) == 'L';
        textScale = Integer.parseInt(style.substring(6, 9)) / 100f;
        accent = Integer.parseInt(style.substring(10), 16) | 0xFF000000;
        rows.clear();
        canvas=null;
        hint="";
        fixed.clear();
        barButtons.clear();
        barNames.clear();
        tabButtons.clear();
        bodyStart = HEADER;
        int initialHeight=page==Workbench.Page.ROUTE && preferredHeight<0?346:preferredHeight;
        var box = WindowBounds.fit(width, height, windowX, windowY, preferredWidth, initialHeight);
        x = full ? 0 : box.x();
        w = full ? width : box.width();
        h = preferredHeight < 0 && page == Workbench.Page.HOME ? Math.min(box.height(), 196) : box.height();
        if (full) h = height;
        y = full ? 0 : windowY < 0 ? (height - h) / 2 : box.y();
        fixed.add(command(w - 23, 8, 16, "×", () -> Navigation.hide(this)));
        fixed.add(command(w - 42, 8, 16, page == Workbench.Page.HOME ? "?" : "<",
                () -> { if (page==Workbench.Page.HOME) Workbench.open(Workbench.Page.HELP); else back(); }));
        if (page!=Workbench.Page.HOME) {
            var home = control(full?w-61:w-99,8,16,16,tr("Accueil","Home"),Navigation::home,
                    Style.HOME,false,ItemStack.EMPTY);
            home.setTooltip(net.minecraft.client.gui.components.Tooltip.create(home.getMessage()));
            fixed.add(home);
        }
        if (page==Workbench.Page.HOME) {
            fixed.add(control(w-120,7,56,18,tr("Livre","Guide"),()->FieldGuide.open(this,0),
                    Style.PLAIN,false,new ItemStack(net.minecraft.world.item.Items.BOOK)));
        }
        if (full) labNavigation();
        else fixed.add(command(w - 61, 8, 16, collapsed ? "+" : "−", () -> {
            shortcuts.stopListening();
            tutorial.pause();
            collapsed = !collapsed;
            refresh();
        }));
        if (page != Workbench.Page.HOME && page != Workbench.Page.HELP) {
            fixed.add(command(w - 80, 8, 16, Workbench.pinned(page) ? "★" : "☆", () -> {
                Workbench.pin(this, page);
                refresh();
            }));
        }
        if (collapsed) return;
        if (!full || page!=Workbench.Page.SIM || classic) {
            fixed.add(command(w - 47, h - 22, 17, "▲", () -> move(-Math.max(34, viewport() - 16))));
            fixed.add(command(w - 27, h - 22, 17, "▼", () -> move(Math.max(34, viewport() - 16))));
        }
        labGranted = full && Workbench.labAccess();
        if (labGranted && page == Workbench.Page.SIM && !classic) {
            if (circuitForm!=null) circuitForm.run();
            else {
                canvas = new fr.guimex.redstoneengineering.client.lab.BoardCanvas(this,viewport()-4);
                if (savedCanvas!=null) canvas.restoreView(savedCanvas);
                savedCanvas=null;
                custom(canvas);
            }
        } else Workbench.populate(page, this);
        if (!full && Industrial.shortcutsBar) {
            for (var target : Workbench.shortcuts()) {
                var caption = switch (target) {
                    case DUST -> "AD";
                    case BUILD -> tr("Bât","Bld");
                    case SCOPE -> "Osc";
                    case ROUTE -> "Bus";
                    case STUDY -> "Aca";
                    case PROJECT -> "Prj";
                    case INSPECT -> "Ins";
                    case DIAG -> "Dia";
                    case HUD -> "HUD";
                    case SETTINGS -> tr("Rég","Set");
                    case QUICK -> tr("Act","Now");
                    default -> target.title().substring(0,3);
                };
                var button = control(0,0,29,18,caption,()->Workbench.open(target),Style.TAB,page==target,ItemStack.EMPTY);
                button.setMessage(Component.literal(tr("Accès · ","Open · ")+target.title()));
                button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(button.getMessage()));
                barButtons.add(button);
                barNames.add(target.title());
            }
            placeBar();
        }
        layoutRows();
    }

    private void labNavigation() {
        var pages = List.of(Workbench.Page.SIM, Workbench.Page.LAB, Workbench.Page.CPU);
        String[] names = {"Circuit", tr("Banc", "Bench"), "CPU"};
        int step = Math.min(94, (w - 94) / 5);
        if (Workbench.labAccess()) {
            String title = step < 80 ? "ASM" : tr("Assembleur", "Assembler");
            var editor = control(9+step*4,7,step-3,18,title, () -> {
                if (Workbench.labAccess()) Minecraft.getInstance().gui.setScreen(
                        new fr.guimex.redstoneengineering.client.lab.AssemblerScreen(this));
            },Style.TAB,false,ItemStack.EMPTY);
            editor.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                    tr("Écrire un programme", "Write a program"))));
            fixed.add(editor);
        }
        if (page == Workbench.Page.SIM) {
            fixed.add(control(9+step*3,7,step-3,18,classic ? tr("Libre","Free") : tr("Grille","Grid"),
                    () -> { classic=!classic; tab(0); },Style.TAB,classic,ItemStack.EMPTY));
        }
        for (int i = 0; i < pages.size(); i++) {
            var target = pages.get(i);
            fixed.add(control(9 + step*i, 7, step-3, 18, names[i],
                    () -> Workbench.open(target), Style.TAB, page == target, ItemStack.EMPTY));
        }
    }

    public void heading(String value) { label(() -> value, EDGE); }
    public void text(String value) { label(() -> value, TEXT); }
    public void live(Supplier<String> source) { label(source, COPPER); }

    public void progress(java.util.function.IntSupplier percent) {
        Row row=new Row();
        row.percent=percent;
        row.height=10;
        rows.add(row);
    }

    private void label(Supplier<String> source, int color) {
        Row row = new Row();
        row.source = source;
        row.ink = color;
        rows.add(row);
    }

    public void hint(String label,String tip,Runnable action) {
        var button=command(9,0,w-22,label,action);
        button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(Objects.requireNonNull(tip))));
        widgets(button);
    }

    public void button(String label, Runnable action) {
        widgets(command(9, 0, w - 22, label, action));
    }

    public record Choice(@NonNull String label, ItemStack icon, boolean selected, Runnable action) {}

    public void choices(List<Choice> choices,int columns,boolean iconsOnly) {
        var row=new Row();
        row.grid=columns;
        row.widgets=new ArrayList<>();
        for (var choice:choices) {
            var button=control(9,0,50,21,iconsOnly?"":choice.label,choice.action,Style.TAB,
                    choice.selected,choice.icon);
            if (iconsOnly) {
                button.setMessage(Component.literal(choice.label));
                button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(button.getMessage()));
            }
            row.widgets.add(button);
        }
        reflow(row);
        rows.add(row);
    }

    public void pair(String first, Runnable left, String second, Runnable right) {
        int half = (w - 26) / 2;
        widgets(command(9, 0, half, first, left), command(13 + half, 0, half, second, right));
    }

    private Button command(int left, int top, int size, String label, Runnable action) {
        Button button = control(left, top, size, size <= 17 ? 16 : 17, label, action, Style.PLAIN, false, ItemStack.EMPTY);
        if (top == 8) {
            String hint = switch (label) {
                case "×" -> tr("Fermer", "Close");
                case "<" -> tr("Retour", "Back");
                case "?" -> tr("Guide rapide", "Quick guide");
                case "−" -> tr("Réduire", "Collapse");
                case "+" -> tr("Agrandir", "Expand");
                case "★" -> tr("Retirer des favoris", "Unpin");
                default -> tr("Épingler", "Pin");
            };
            button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(hint)));
        }
        return button;
    }

    private Button control(int left, int top, int size, int height, String label, Runnable action,
                           Style style, boolean selected, ItemStack icon) {
        return addWidget(new Industrial.Control(font, x + left, y + top, size, height,
                Objects.requireNonNull(label), action, style, selected, Objects.requireNonNull(icon)));
    }

    public void field(String label, String initial, int max, @NonNull Consumer<String> change) {
        if (!label.isBlank()) heading(label);
        EditBox field = new EditBox(font, x + 10, 0, w - 24, 18, Component.literal(label));
        field.setMaxLength(max);
        field.setValue(Objects.requireNonNull(initial));
        field.setResponder(change);
        widgets(addWidget(field));
    }

    public void custom(AbstractWidget widget) {

        widget.setX(x + (w - widget.getWidth()) / 2);
        widgets(addWidget(widget));
    }

    private void widgets(AbstractWidget... controls) {
        Row row = new Row();
        row.widgets = List.of(controls);
        row.naturalWidth = controls[0].getWidth();
        reflow(row);
        rows.add(row);
    }

    /** Diffère la reconstruction pour laisser le traitement du clic se terminer. */
    public void top() { revealResult = false; scroll = 0; scrollMotion.snap(0); refresh(); }
    public void refresh() { refreshPending = true; }

    /** À appeler après un geste explicite qui produit un résultat en fin de page.
     * Attendre le prochain calcul des hauteurs, en particulier pour les valeurs dynamiques. */
    public void revealResult() {
        message = "";
        revealResult = true;
    }
    public void message(String value) { message = value; }

    @Override
    public void tick() {
        if (!closing) AreaPanel.tick(this);
        if (closing) {
            if (entrance.valueAt(System.nanoTime()) == 0) super.onClose();
            return;
        }
        if (accessRevision != Permissions.revision() && switch (page) {
            case STUDY, INSPECT, SCOPE, DIAG -> true;
            case LAB, SIM -> !full;
            default -> false;
        }) {
            finishGesture();
            setFocused(null);
            message = "";
            top();
        }
        if (full && labGranted != Workbench.labAccess()) {
            setFocused(null);
            top();
        }
        if (!minecraft.isWindowActive() && (drag != 0 || isDragging())) finishGesture();
        if (drag != 0) return;
        if (refreshPending) {
            refreshPending = false;
            rebuildWidgets();
        }
        if (!collapsed) {
            layoutRows();
            if (revealResult) {
                revealResult = false;
                move(limit() - Math.round(scrollMotion.target()));
            }
        }
    }

    private int viewport() { return h - bodyStart - FOOTER; }

    private void layoutRows() {
        content = 0;
        for (Row row : rows) {
            row.top = content;
            if (row.source != null) {
                String next = row.source.get();
                if (!next.equals(row.previous)) {
                    row.previous = next;
                    row.lines = font.split(Component.literal(next), (int) ((w - 24) / textScale));
                    row.height = (int) Math.ceil(row.lines.size() * 11 * textScale) + 5;
                }
            }
            content += row.height;
        }
        positionRows();
    }

    private int limit() { return Math.max(0, content - viewport()); }

    private void positionRows() {
        scroll = Math.clamp(scroll, 0, limit());
        if (scrollMotion.target() > limit()) scrollMotion.snap(scroll);
        for (Row row : rows) {
            int top = row.top - scroll;
            int index=0;
            for (var widget : row.widgets) {
                if (row.grid>0 && index++%row.gridColumns==0 && index>1) top+=23;
                widget.setY(y + bodyStart + top);
                widget.visible = widget.getHeight() <= 24
                        ? top >= 0 && top + widget.getHeight() <= viewport()
                        : top + widget.getHeight() > 0 && top < viewport();
                if (row.stacked) top += widget.getHeight() + 4;
            }
        }
    }

    private void snap(int value) {
        scroll = Math.clamp(value, 0, limit());
        scrollMotion.snap(scroll);
        positionRows();
    }

    private void move(int amount) {
        int target = Math.clamp(Math.round(scrollMotion.target()) + amount, 0, limit());
        if (motion) scrollMotion.animateTo(target, System.nanoTime(), PanelTransition.SCROLL_NS);
        else snap(target);
    }

    public int scrollOffset() { return scroll; }
    public boolean transitioning() { return closing || entrance.valueAt(System.nanoTime()) < 1; }

    /** Permet au clavier d'atteindre les commandes masquées par le défilement. */
    public boolean reveal(AbstractWidget widget) {
        if (fixed.contains(widget) || barButtons.contains(widget)) return widget.visible;
        int top = widget.getY() - y - bodyStart;
        int over = top + widget.getHeight() - viewport();
        snap(scroll + (top < 0 ? top : Math.max(0, over)));
        return reachable(widget);
    }

    @Override public void onClose() {
        if (closing) return;
        finishGesture();
        if (!motion) {
            super.onClose();
            return;
        }
        closing = true;
        scrollMotion.snap(scroll);
        entrance.animateTo(0, System.nanoTime(), PanelTransition.CLOSE_NS, PanelTransition.Curve.EASE_IN);
    }

    @Override
    public void extractRenderState(@NonNull GuiGraphicsExtractor g, int mx, int my, float delta) {
        long now = System.nanoTime();
        int target = Math.round(scrollMotion.valueAt(now));
        if (target != scroll) {
            scroll = target;
            positionRows();
        }
        float progress = entrance.valueAt(now);
        opacity = Math.round(progress * 100);
        if (opacity < 2) return;
        // Screen extrait déjà le fond avant ce rendu. Un deuxième flou ferait planter le jeu.
        slide = full ? 0 : Math.round(PanelTransition.SLIDE_DISTANCE * (1 - progress));
        g.pose().pushMatrix();
        g.pose().translate(slide, 0);
        drawFrame(g, mx - slide, my, delta, progress);
        g.pose().popMatrix();
    }

    private void drawFrame(GuiGraphicsExtractor g, int mx, int my, float delta, float progress) {
        int frameHeight = collapsed ? HEADER : h;
        Industrial.frame(g, x, y, w, frameHeight, Industrial.alpha(light ? 0xFFF7F2EB : SURFACE, Math.round((light || full ? 100 : 94) * progress)), alpha(EDGE, opacity), alpha(INNER, opacity));
        Industrial.stripes(g, x, y, w, alpha(INNER, opacity));
        String title = Objects.requireNonNull(page.title().toUpperCase(java.util.Locale.ROOT));
        int titleSpace = w - (page == Workbench.Page.HOME ? 135 : 111);
        if (!full && font.width(title) > titleSpace) {
            if (mx >= x && mx < x + titleSpace && my >= y && my < y + HEADER)
                g.setTooltipForNextFrame(font, Component.literal(title), mx, my);
            title = font.plainSubstrByWidth(title, titleSpace - font.width("…")) + "…";
        }
        if (!full) g.text(font, title, x + 9 + Math.round(5 * (1-progress)), y + 12, ink(TEXT), false);
        g.horizontalLine(x + 2, x + w - 3, y + HEADER - 2, alpha(INNER, opacity));
        g.fill(x + 2, y + HEADER - 2, x + 2 + Math.round((w-4) * progress), y + HEADER - 1,
                Industrial.alpha(COPPER, Math.round(100 * (1-progress))));
        for (var widget : fixed) widget.setAlpha(progress);
        if (collapsed) {
            for (var widget : fixed) widget.extractRenderState(g, mx, my, delta);
            return;
        }
        int start = y + bodyStart, end = start + viewport();
        g.enableScissor(x + 2, start, x + w - 2, end);
        for (Row row : rows) {
            int top = start + row.top - scroll;
            if (top >= end || top + row.height < start) continue;
            for (var widget : row.widgets) {
                widget.setAlpha(progress);
                widget.extractRenderState(g, mx, my >= start && my < end ? my : -1, delta);
            }
            if (row.percent!=null) {
                int value=Math.max(0,Math.min(100,row.percent.getAsInt()));
                int left=x+9, length=w-22;
                g.fill(left,top,left+length,top+6,ink(INNER));
                if (value>0) g.fill(left,top,left+length*value/100,top+6,ink(COPPER));
            }
            if (!row.lines.isEmpty()) {
                var pose = g.pose();
                pose.pushMatrix();
                if (row.ink == EDGE) {
                    g.fill(x + 6, top, x + w - 9, top + row.height - 2, alpha(light ? 0xFFE6DFD6 : 0xFF33302D, opacity));
                    g.fill(x + 6, top, x + 8, top + row.height - 2, ink(EDGE));
                }
                pose.translate(x + 10, top + 2);
                pose.scale(textScale);
                int yLine = 0;
                for (var line : row.lines) {
                    float lineTop = top + 2 + yLine * textScale;
                    if (lineTop >= start && lineTop + font.lineHeight * textScale <= end)
                        g.text(font, Objects.requireNonNull(line), 0, yLine, ink(row.ink == EDGE ? TEXT : row.ink), false);
                    yLine += 11;
                }
                pose.popMatrix();
            }
        }
        g.disableScissor();
        if (content > viewport()) {
            int bar = Math.max(9, viewport() * viewport() / content);
            int top = start + (viewport() - bar) * scroll / (content - viewport());
            g.fill(x + w - 7, top, x + w - 4, top + bar, ink(COPPER));
        }
        g.horizontalLine(x + 2, x + w - 3, end, alpha(INNER, opacity));
        String status = Objects.requireNonNull(message.isEmpty() ? (hint.isEmpty() ? Workbench.footer(page) : hint) : message);
        var lines = font.split(Component.literal(status), w - 69);
        if (lines.size() > 2) {
            lines = font.split(Component.literal(status), w - 82);
            g.text(font, "…", x + w - 64, end + 15, ink(COPPER), false);
        }
        if (!message.isEmpty()) g.fill(x + 9, end + 5, x + 11, end + 23, ink(COPPER));
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            g.text(font, Objects.requireNonNull(lines.get(i)), x + 14, end + (lines.size() == 1 ? 10 : 5) + i*10,
                    ink(message.isEmpty() ? DIM : COPPER), false);
        }
        if (lines.size() > 2 && my >= end && my < y + h && mx > x && mx < x + w - 48)
            g.setTooltipForNextFrame(font, Component.literal(status), mx, my);
        for (var widget : fixed) widget.extractRenderState(g, mx, my, delta);
        for (var button : barButtons) {
            button.setAlpha(progress);
            button.extractRenderState(g, mx, my, delta);
        }
        if (full) return;
        boolean grip = drag == 2 || mx >= x && mx < x + 14 && my >= y+h-14 && my < y+h;
        Industrial.grip(g, x, y+h-3, alpha(grip ? COPPER : EDGE, opacity));
        boolean overTitle = mx >= x && mx < x + w - 82 && my >= y && my < y + HEADER - 2;
        if (grip || drag == 1 || overTitle) g.requestCursor(com.mojang.blaze3d.platform.cursor.CursorTypes.RESIZE_ALL);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        mx -= slide;
        if (canvas!=null && !closing) return canvas.mouseScrolled(mx,my,horizontal,vertical);
        if (closing || drag != 0 || collapsed || mx < x || mx >= x + w || my < y + bodyStart
                || my >= y+h-FOOTER || limit() == 0) return false;
        move((int) Math.round(-vertical * 24));
        return true;
    }

    @Override
    public boolean mouseClicked(@NonNull MouseButtonEvent event, boolean twice) {
        if (closing || drag != 0) return true;
        int px = (int) event.x() - x - slide, py = (int) event.y() - y;
        // Le double-clic de Minecraft peut provenir du bouton +, voire de l'écran précédent.
        boolean resetTitle = twice && titleTap && Math.abs(px - tapX) <= 4 && Math.abs(py - tapY) <= 4;
        titleTap = false;
        if (px < 0 || px >= w || py < 0 || py >= (collapsed ? HEADER : h)) {
            var translated = new MouseButtonEvent(event.x() - slide, event.y(), event.buttonInfo());
            for (var button : barButtons) if (button.visible && button.mouseClicked(translated, twice)) return true;
            return false;
        }
        snap(scroll);
        // Une action rapide vise la dernière image affichée, même pendant le glissement.
        if (slide != 0) event = new MouseButtonEvent(event.x() - slide, event.y(), event.buttonInfo());
        if (!full && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (!collapsed && px < 14 && py >= h - 14) drag = 2;
            else if (py < HEADER - 2 && px < w - (page==Workbench.Page.HOME ? 122 : 101)) {
                if (resetTitle) {
                    windowX = windowY = preferredWidth = preferredHeight = -1;
                    if (!Workbench.book.put(boxKey, ""))
                        message(tr("Position non enregistrée", "Position not saved"));
                    collapsed = false;
                    top();
                    return true;
                }
                drag = 1;
                tapX = px;
                tapY = py;
                titleTap = true;
            }
            if (drag != 0) {
                entrance.snap(1);
                origin = new WindowBounds(x, y, w, h);
                dx = (int)event.x() + slide;
                slide = 0;
                dy = (int)event.y();
                return true;
            }
        }
        if (py < bodyStart || py >= h - FOOTER) {
            for (var button : fixed) if (button.mouseClicked(event, twice)) return true;
            return false;
        }
        return super.mouseClicked(event, twice);
    }

    @Override
    public boolean mouseDragged(@NonNull MouseButtonEvent e, double deltaX, double deltaY) {
        if (closing) return true;
        if (drag == 0) return super.mouseDragged(slide == 0 ? e : new MouseButtonEvent(e.x()-slide,e.y(),e.buttonInfo()),deltaX,deltaY);
        if (e.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        int offsetX = (int)e.x() - dx;
        int offsetY = (int)e.y() - dy;
        var box = drag == 1 ? origin.move(width, height, offsetX, offsetY) : origin.resize(height, offsetX, offsetY);
        if (!box.equals(origin)) titleTap = false;
        position(box);
        windowX = x; windowY = y; preferredWidth = w; preferredHeight = h;
        return true;
    }

    private void finishGesture() {
        setDragging(false);
        if (drag == 0) return;
        drag = 0;
        var b = new WindowBounds(x, y, w, h);
        if (!b.equals(origin) && !Workbench.book.put(boxKey, x+","+y+","+w+","+h))
            message(tr("Position non enregistrée", "Position not saved"));
    }

    @Override
    public boolean mouseReleased(@NonNull MouseButtonEvent event) {
        if (closing) return true;
        if (drag == 0) return super.mouseReleased(slide == 0 ? event : new MouseButtonEvent(event.x()-slide,event.y(),event.buttonInfo()));
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) finishGesture();
        return true;
    }

    @Override
    public boolean keyPressed(@NonNull KeyEvent event) {
        if (closing) return true;
        if (!collapsed && shortcuts.capture(this, event)) return true;
        if (event.input()==InputConstants.KEY_ESCAPE) { back(); return true; }
        if (event.input() == InputConstants.KEY_PAGEUP || event.input() == InputConstants.KEY_PAGEDOWN) {
            move((viewport() - 12) * (event.input() == InputConstants.KEY_PAGEUP ? -1 : 1));
            return true;
        }
        if (page == Workbench.Page.HOME && getFocused() instanceof EditBox &&
                (event.input() == InputConstants.KEY_RETURN || event.input() == InputConstants.KEY_NUMPADENTER)) {
            top();
            return true;
        }
        if (event.input() == InputConstants.KEY_TAB && !collapsed) {
            var list = children();
            int step = minecraft.hasShiftDown() ? -1 : 1;
            int current = list.indexOf(getFocused());
            for (int i = 1; i <= list.size(); i++) {
                var next = list.get(Math.floorMod(current + step*i, list.size()));
                if (next instanceof AbstractWidget button && button.active && reveal(button)) {
                    setFocused(button);
                    return true;
                }
            }
        }
        return super.keyPressed(event);
    }

    @Override public net.minecraft.client.gui.navigation.@NonNull ScreenRectangle getRectangle() {
        return new net.minecraft.client.gui.navigation.ScreenRectangle(x, y, w, collapsed ? HEADER : h);
    }

    @Override public void removed() {
        AreaPanel.cancel(this);
        finishGesture();
        shortcuts.stopListening();
        savedCanvas = canvas;
        Workbench.remember(page, tab);
        super.removed();
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(@NonNull GuiGraphicsExtractor g, int mx, int my, float delta) {
        if (Industrial.blur) extractBlurredBackground(g);
    }
}
