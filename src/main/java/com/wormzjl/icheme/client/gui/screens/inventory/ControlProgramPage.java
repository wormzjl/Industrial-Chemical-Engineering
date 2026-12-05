package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.ScreenTours;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.GuiCanvas;
import com.wormzjl.icheme.client.gui.common.kit.KitDoor;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitchWidget;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.kit.SkinButton;
import com.wormzjl.icheme.client.gui.common.kit.SkinField;
import com.wormzjl.icheme.client.gui.control.BlockKinds;
import com.wormzjl.icheme.client.gui.control.ProgramDiagram;
import com.wormzjl.icheme.client.gui.control.ProgramDraft;
import com.wormzjl.icheme.client.gui.control.ProgramEditor;
import com.wormzjl.icheme.client.gui.control.ProgramPage;
import com.wormzjl.icheme.client.gui.control.ProgramPanel;
import com.wormzjl.icheme.client.gui.control.ProgramPickers;
import com.wormzjl.icheme.client.gui.control.ProgramReadings;
import com.wormzjl.icheme.client.gui.control.ProgramSession;
import com.wormzjl.icheme.client.gui.control.ProgramTemplates;
import com.wormzjl.icheme.client.gui.control.ProgramUnits;
import com.wormzjl.icheme.client.gui.control.ProgramView;
import com.wormzjl.icheme.network.ControlNetwork;
import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.runtime.control.ControlSettings;
import com.wormzjl.icheme.runtime.control.ProgramFacts;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import com.wormzjl.icheme.world.inventory.ControlMenuCommands;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * The control box's Program page in {@link ControlPanelScreen} (batch 2026-12-01-control-system, brief 5; sheets 01 to 06): the
 * glass with the draft, the palette, the selected block's panel over the glass's right end, the pickers and the templates' list;
 * Apply sends the whole program, answered on the engine's schedule while the draft stays editable. The draft is the client's
 * until Apply; a scheduled update replaces it only while it holds no change. The running program's values come with the view.
 */
final class ControlProgramPage {
    /** What the page asks of its screen. */
    interface Host {
        int menu();

        boolean mayBuild();

        Font font();

        <T extends AbstractWidget> T add(T widget);

        void rebuild();

        long nextSequence();

        /** Shows the simple form's page. */
        void simple();

        /** A device's own controller (brief 7): opens its device's page again. */
        void overview();

        void close();

        /** Asks the server for device page {@code page} of the box's readings and outputs. */
        void browse(int page);
    }

    private static final int GRID = 8;

    private final Host host;
    private final KitDoor panel = new KitDoor(), list = new KitDoor();
    private final ProgramView view = new ProgramView(), preview = new ProgramView();
    /** Each visited box's draft, its history and its answers, while the screen is open. */
    private final ProgramSession session = new ProgramSession((draft, key) -> same(draft, (CompoundTag) key));

    private CompoundTag row = new CompoundTag();
    private boolean fitted, confirmSimple;
    /** A note on the status line until the next edit or click (what a click unwired). */
    private @Nullable String notice;
    /** Ends a rename's coalescing step at each click: renames typed between two clicks are one step. */
    private int renameStep;
    private ProgramPage.Layout layout = ProgramPage.layout(0, 0);
    private ProgramPage.Page sub = ProgramPage.Page.PROGRAM;
    private int template, family, first, requestedPage;
    private @Nullable BlockKinds.Kind armed;
    private @Nullable String selected, dragging, picker;
    private @Nullable ProgramDiagram.Pin wiring;
    private boolean panning;
    private double dragX, dragY;
    private ProgramPickers.Filter filter = ProgramPickers.Filter.ALL;
    private @Nullable ProgramDiagram diagram;

    ControlProgramPage(Host host) {
        this.host = host;
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gui.icheme." + key, args).getString();
    }

    private static final HeatControlColumn.Texts TEXTS = ControlProgramPage::tr;

    private static Skin skin() {
        return ClientConfig.skin();
    }

    private static ProgramUnits units() {
        return new ProgramUnits(ClientConfig.temperature(), ClientConfig.pressure(), ClientConfig.flowTime());
    }

    /** Whether the player may edit: one who may build here, once the shown box's program has arrived. */
    private boolean editing() {
        return host.mayBuild() && b().seen();
    }

    private ProgramSession.Box b() {
        return session.box();
    }

    private ProgramEditor editor() {
        return session.box().editor();
    }

    private @Nullable ProgramDraft running() {
        return session.box().running();
    }

    // ---- the view ---------------------------------------------------------------------------------------------------------

    /** Whether box {@code id}'s row carries its program (only the row of the box the view shows does). */
    static boolean holds(@Nullable CompoundTag row) {
        return row != null && row.contains("program", Tag.TAG_COMPOUND);
    }

    /** The most blocks box {@code row}'s program may hold: a built-in controller's 32 (its row names its host), a box's 128. */
    static int limit(@Nullable CompoundTag row) {
        return row != null && row.getLong("host") != 0 ? com.wormzjl.icheme.science.control.Program.BUILT_IN_LIMIT
                : com.wormzjl.icheme.science.control.Program.LIMIT;
    }

    /** Whether the box holds a program, as every row says: what the simple form reads. */
    static boolean runs(@Nullable CompoundTag row) {
        return row != null && row.getBoolean("holdsProgram");
    }

    /**
     * Takes box {@code id}'s row of a new view: the running program, its revision and values, the readings and outputs it offers.
     * A draft with no change follows the running program; a draft with changes stays, and the footer says the program moved. A
     * box chosen again (a DCS) comes back with its own draft ({@link ProgramSession}).
     */
    void receive(UUID id, CompoundTag row) {
        this.row = row;
        var tag = holds(row) ? row.getCompound("program") : null;
        // A row that holds a program it does not carry: the selection has not reached the server yet; the box keeps its draft.
        boolean other = runs(row) && tag == null ? session.chosen(id)
                : session.receive(id, new ProgramSession.View(tag, draftOf(tag), row.getLong("revision")), () -> simpleLoop(row));
        if (other) {
            selected = null;
            picker = null;
            armed = null;
            wiring = null;
            confirmSimple = false;
            notice = null;
            sub = ProgramPage.Page.PROGRAM;
            fitted = false;
        }
        editor().limit(limit(row));
        if (selected != null && editor().draft().node(selected) == null) selected = null;
    }

    /** Whether {@code draft} saves as {@code tag}. */
    private static boolean same(ProgramDraft draft, @Nullable CompoundTag tag) {
        if (tag == null) return false;
        try {
            return facts(draft).save().equals(tag);
        } catch (IllegalArgumentException differs) {
            return false;
        }
    }

    /** The draft a saved program holds; null where there is none or it does not read. */
    private static @Nullable ProgramDraft draftOf(@Nullable CompoundTag tag) {
        if (tag == null) return null;
        try {
            var facts = ProgramFacts.load(tag);
            var places = new LinkedHashMap<String, int[]>();
            for (var e : facts.places().entrySet()) places.put(e.getKey(), new int[] {e.getValue().x(), e.getValue().y()});
            return ProgramDraft.of(facts.enabled(), facts.program(), places, facts.handles());
        } catch (IllegalArgumentException damaged) {
            return null;
        }
    }

    /**
     * The page opened from the simple form: a box with no program and no draft of its own shows the form's loop, from the form's
     * unapplied entries where it has some ({@code entered}; null: the saved settings).
     */
    void opened(@Nullable ControlSettings entered) {
        if (running() != null || b().dirty() || session.current() == null || runs(row)) return;
        editor().reset(simpleLoop(row, entered));
        fitted = false;
    }

    /** The simple form's loop as a draft (the box holds no program yet): what Program shows before the first Apply. */
    private static ProgramDraft simpleLoop(CompoundTag row) {
        return simpleLoop(row, null);
    }

    /**
     * The loop of {@code entered} (null: the saved settings). The server resolved its handle for the saved settings: kept only
     * where the entries leave the sensor, output, unit and action as saved, else the handle stays to pick.
     */
    private static ProgramDraft simpleLoop(CompoundTag row, @Nullable ControlSettings entered) {
        try {
            var saved = ControlSettings.load(row.getCompound("settings"));
            var s = entered != null ? entered : saved;
            if (s.sensor() == null) return ProgramDraft.EMPTY;
            var dimension = ProgramReadings.dimension(s.unit());
            boolean resolvedForThese = entered == null || Objects.equals(entered.sensor(), saved.sensor()) && entered.output() == saved.output()
                    && entered.unit() == saved.unit() && entered.action() == saved.action();
            // The handle the server resolves for these settings; none where its law answers with a status: the part to pick.
            var output = resolvedForThese ? ProgramTemplates.loopOutput(s.output(), row.getString("handle")) : null;
            return withEnabled(ProgramTemplates.loop(s.sensor(), dimension, s.target(), output, s.action() == ControlSettings.Action.INLET), s.enabled());
        } catch (IllegalArgumentException unreadable) {
            return ProgramDraft.EMPTY;
        }
    }

    private static ProgramDraft withEnabled(ProgramDraft d, boolean on) {
        return new ProgramDraft(on, d.nodes(), d.wires());
    }

    private static List<CompoundTag> tags(CompoundTag t, String key) {
        return t.getList(key, Tag.TAG_COMPOUND).stream().map(x -> (CompoundTag) x).toList();
    }

    // ---- caches: each is built again only when what it shows changes, never each frame --------------------------------------
    private @Nullable CompoundTag valuesRow, catalogRow;
    private Map<String, List<ProgramDiagram.Value>> valuesCache = Map.of();
    private @Nullable ProgramDraft catalogDraft;
    private @Nullable ProgramCompiler.Catalog catalogCache;
    private Object[] diagramKey = {}, panelKey = {};
    private @Nullable List<Column.Row> panelCache;
    private @Nullable ProgramPanel.Input inputCache;

    /** Whether two cache keys are one: drafts, rows, fonts and diagrams by identity (a change makes a new one), the rest by value. */
    private static boolean matches(Object[] a, Object[] b) {
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            var x = a[i];
            if (x == b[i]) continue;
            boolean byValue = x instanceof String || x instanceof ProgramUnits || x instanceof ProgramDiagram.Pin || x instanceof Boolean
                    || x instanceof Integer || x instanceof Enum<?>;
            if (!byValue || !x.equals(b[i])) return false;
        }
        return true;
    }

    /** The last scan's values by block id: read once a view. */
    private Map<String, List<ProgramDiagram.Value>> values() {
        if (row == valuesRow) return valuesCache;
        valuesRow = row;
        var out = new HashMap<String, List<ProgramDiagram.Value>>();
        for (var b : tags(row, "values")) {
            var list = new ArrayList<ProgramDiagram.Value>();
            for (var v : tags(b, "out")) {
                Dimension d;
                try {
                    d = Dimension.valueOf(v.getString("dimension"));
                } catch (IllegalArgumentException unknown) {
                    d = Dimension.NUMBER;
                }
                list.add(new ProgramDiagram.Value(v.getDouble("v"), v.getBoolean("good"), d));
            }
            out.put(b.getString("block"), list);
        }
        return valuesCache = out;
    }

    /** What the readings and handles of the view carry: the catalog a draft is checked against before Apply. */
    private ProgramCompiler.Catalog catalog() {
        if (catalogCache != null && row == catalogRow && editor().draft() == catalogDraft) return catalogCache;
        catalogRow = row;
        catalogDraft = editor().draft();
        var readings = new HashMap<UUID, List<Dimension>>();
        for (var in : tags(row, "inputs")) readings.put(in.getUUID("id"), ProgramReadings.offered(in.getString("unit"), in.getString("secondUnit")));
        return catalogCache = ProgramReadings.catalog(readings, catalogDraft);
    }

    private final ProgramDiagram.Names names = new ProgramDiagram.Names() {
        @Override
        public String reading(UUID tag) {
            for (var in : tags(row, "inputs")) if (in.getUUID("id").equals(tag)) return ProgramReadings.id(in.getString("label"));
            return "?";
        }

        @Override
        public String handle(ControlOutput output) {
            return outputLabel(output.host()) + " " + tr(ProgramReadings.kindKey(output.kind()), output.index());
        }

        @Override
        public String text(String key) {
            return tr(key);
        }
    };

    /** A reading's whole label ({@code L-0007 Hot tank level}), as the panel names it; {@code ?} where the view does not list it. */
    private String readingLabel(UUID tag) {
        for (var in : tags(row, "inputs")) if (in.getUUID("id").equals(tag)) return in.getString("label");
        return "?";
    }

    private String outputLabel(long host) {
        for (var out : tags(row, "outputs")) if (out.getLong("id") == host) return out.getString("label");
        return String.format(java.util.Locale.ROOT, "#%d", host);
    }

    /** The glass's diagram: built again only when the draft, the view, the units, the selection, a refusal or an armed pin changes. */
    private ProgramDiagram diagram(Font font) {
        var u = units();
        Object[] key = {editor().draft(), running(), row, u, selected, b().refused(), wiring, font};
        if (diagram != null && matches(key, diagramKey)) return diagram;
        diagramKey = key;
        var sel = selected == null ? Set.<String>of() : Set.of(selected);
        return diagram = new ProgramDiagram(new ProgramDiagram.Input(editor().draft(), running(), values(), names, u, sel, b().refused(), wiring),
                GuiCanvas.measure(font));
    }

    // ---- the screen's build -----------------------------------------------------------------------------------------------

    ProgramPage.Layout layout(int width, int height) {
        return layout = ProgramPage.layout(width, height);
    }

    private ProgramPage.State state() {
        var u = units();
        // A box with no program yet shows its loop as a draft: Apply makes it the box's program.
        boolean draft = b().dirty() || running() == null && !editor().draft().nodes().isEmpty();
        return new ProgramPage.State(sub, editing(), family, first, editor().canUndo(), editor().canRedo(), draft, session.applying(), runs(row),
                u.temperature().symbol(), u.pressure().symbol(), u.time().unit(""), row.getLong("host") != 0);
    }

    @Nullable Rect tourAnchor(String key) {
        return ScreenTours.program(layout, state(), TEXTS).get(key);
    }

    /** Builds the page's widgets at {@code left}, {@code top}: the frame's keys, the panel's or the list's widgets. */
    void init(int left, int top) {
        var m = GuiCanvas.measure(host.font());
        for (var k : ProgramPage.keys(layout, state(), TEXTS)) {
            var r = k.rect();
            var b = new SkinButton(left + r.x(), top + r.y(), r.w(), r.h(), Component.literal(k.text()), p -> act(k.key()), ControlProgramPage::skin)
                    .latched(k.press() == Skin.Press.CURRENT).primary(k.press() == Skin.Press.PRIMARY).soft(k.soft());
            if (k.key().equals("page:simple") && confirmSimple) b.primary(true);
            b.active = k.press() != Skin.Press.OFF;
            if (k.hint() != null) b.setTooltip(Tooltip.create(Component.literal(k.hint())));
            host.add(b);
        }
        if (sub == ProgramPage.Page.TEMPLATES) {
            var rows = ProgramPickers.templates(template, TEXTS);
            list.layout(layout.list(), rows, m);
            list.placeAll(List.of(rows), m);
            list.place(left, top);
            return;
        }
        var rows = panelRows();
        if (rows == null) return;
        panel.layout(ProgramPage.panelArea(layout), rows, m);
        panel.placeAll(List.of(rows), m);
        panel.keep(this::field, (spec, slot) -> host.add(SkinButton.of(spec, slot, this::act, ControlProgramPage::skin)),
                (spec, slot) -> host.add(RotarySwitchWidget.of(spec, slot, ControlProgramPage::skin, () -> false, this::act)));
        panel.place(left, top);
    }

    /** The panel's rows: the picker's where one is open, else the selected block's; null where no panel shows. */
    private @Nullable List<Column.Row> panelRows() {
        if (selected == null) return null;
        var node = editor().draft().node(selected);
        if (node == null) return null;
        // Built again only when the diagram (draft, view, units, selection), the picker or the device page changes.
        Object[] key = {diagram(host.font()), picker, filter, requestedPage, editing()};
        if (panelCache == null || !matches(key, panelKey)) {
            panelKey = key;
            inputCache = panelInput(node);
            panelCache = picker != null && editing() ? pickerRows(node) : ProgramPanel.rows(inputCache, TEXTS);
        }
        return panelCache;
    }

    private ProgramPanel.Input panelInput(ProgramDraft.Node node) {
        var u = units();
        var in = ProgramReadings.in(editor().draft(), node.id(), catalog());
        String reading = "";
        List<Dimension> offered = List.of();
        if (node.block() instanceof Block.Tag t) {
            reading = t.tag().equals(BlockKinds.UNPICKED) ? tr(ProgramPage.KEY + "pick_reading") : readingLabel(t.tag());
            for (var r : tags(row, "inputs")) if (r.getUUID("id").equals(t.tag())) offered = ProgramReadings.offered(r.getString("unit"), r.getString("secondUnit"));
        } else if (node.block() instanceof Block.Handle) reading = node.handle() == null ? tr(ProgramPage.KEY + "pick_handle") : names.handle(node.handle());
        var shown = new ArrayList<String>();
        var d = diagram(host.font());
        for (int i = 0; i < node.block().outputs(); i++) {
            var v = d.value(node.id(), i);
            shown.add(v == null ? "—" : d.valueText(v));
        }
        var running = running();
        boolean pressable = running != null && running.node(node.id()) != null && running.node(node.id()).block() instanceof Block.Push;
        return new ProgramPanel.Input(node, editing(), u, in, reading, offered, shown, pressable);
    }

    private List<Column.Row> pickerRows(ProgramDraft.Node node) {
        boolean readings = ProgramReadings.readingPicker(node.block());
        var all = new ArrayList<ProgramPickers.Candidate>();
        if (readings) {
            var tag = ((Block.Tag) node.block()).tag();
            for (var in : tags(row, "inputs")) {
                var id = in.getUUID("id");
                all.add(new ProgramPickers.Candidate("pick:" + id, in.getString("label"), in.getString("kind").toLowerCase(java.util.Locale.ROOT),
                        ProgramReadings.offered(in.getString("unit"), in.getString("secondUnit")), null, id.equals(tag)));
            }
        } else
            for (var out : tags(row, "outputs"))
                for (var h : tags(out, "handles")) {
                    ControlOutput.Kind kind;
                    try {
                        kind = ControlOutput.Kind.valueOf(h.getString("kind"));
                    } catch (IllegalArgumentException unknown) {
                        continue;
                    }
                    var output = ControlOutput.of(out.getLong("id"), kind, h.getInt("index"));
                    String holder = h.hasUUID("holder") && !h.getUUID("holder").equals(session.current()) ? h.getString("holderName") : null;
                    all.add(new ProgramPickers.Candidate("pick:" + output.host() + ":" + kind.name() + ":" + output.index(), out.getString("label") + " " + tr(ProgramReadings.kindKey(kind), output.index()),
                            tr(ProgramReadings.kindKey(kind), output.index()), List.of(output.dimension()), holder, output.equals(node.handle())));
                }
        int pages = Math.max(1, row.getInt(readings ? "inputPages" : "outputPages"));
        return ProgramPickers.rows(!readings, all, filter, row.getInt(readings ? "inputPage" : "outputPage"), requestedPage, pages, TEXTS);
    }

    private AbstractWidget field(Column.Field f, Rect r) {
        var box = new SkinField(host.font(), r.x(), r.y(), r.w(), r.h(), Component.literal(f.label()), ControlProgramPage::skin);
        box.setMaxLength(f.key().equals("points") ? 256 : f.key().equals("text") || f.key().equals("published") ? 48 : 32);
        var node = selected == null ? null : editor().draft().node(selected);
        if (node != null) {
            var u = units();
            var shown = ProgramPanel.fields(node, u, panelRows() != null && inputCache != null ? inputCache.in() : null);
            box.setValue(b().typed(selected + ":" + f.key(), shown.getOrDefault(f.key(), "")));
        }
        box.setEditable(editing());
        box.setResponder(v -> entered(f.key(), v));
        return host.add(box);
    }

    /** An entry typed: kept as typed, and in the draft once it is a valid entry. */
    private void entered(String key, String value) {
        if (selected == null || !editing()) return;
        var node = editor().draft().node(selected);
        if (node == null) return;
        b().type(selected + ":" + key, value);
        if (key.equals("name")) {
            String old = selected;
            // The keystrokes of one rename, between two clicks, are one undo step.
            if (!value.equals(old) && editor().rename(old, value, "rename:" + renameStep)) {
                b().forget(old + ":name");
                selected = value;
                edited();
            }
            return;
        }
        var next = ProgramPanel.entered(node, key, value, units(), ProgramReadings.in(editor().draft(), node.id(), catalog()));
        if (next != null && editor().set(selected, next, "entry:" + selected + ":" + key)) edited();
    }

    private void edited() {
        session.edited();
        confirmSimple = false;
        notice = null;
    }

    /** The page's part of the screen's signature: what changes its widgets. */
    String signature() {
        var node = selected == null ? null : editor().draft().node(selected);
        String panelPart = "";
        if (node != null && panelRows() != null && inputCache != null) {
            var in = inputCache;
            panelPart = node.block() + ":" + in.editor() + ":" + in.in() + ":" + in.reading() + ":" + in.offered() + ":" + in.pressable() + ":" + picker + ":" + filter
                    + ":" + row.getInt("inputPage") + ":" + row.getInt("outputPage") + ":" + tags(row, "inputs").size() + ":" + tags(row, "outputs");
        }
        var s = state();
        return sub + "/" + selected + "/" + panelPart + "/" + s + "/" + template + "/" + confirmSimple + "/" + units();
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------------

    /** Draws the page under its widgets on {@code c} (page coordinates); the hint at ({@code x}, {@code y}), or null. */
    @Nullable String draw(Canvas c, double x, double y) {
        var s = skin();
        var m = GuiCanvas.measure(host.font());
        ProgramPage.paintFrame(c, s, m, layout, status(), tone());
        if (sub == ProgramPage.Page.TEMPLATES) {
            var hint = list.draw(c, s, x, y);
            var shown = ProgramTemplates.Template.values()[template];
            // The template is drawn as it stands, not as a draft against the box's program.
            var t = ProgramTemplates.of(shown);
            ProgramPage.paintTemplate(c, s, m, layout, new ProgramDiagram(new ProgramDiagram.Input(t, t, Map.of(), names, units(), Set.of(), null, null), m),
                    preview, tr(shown.key() + ".hint"));
            return hint;
        }
        var d = diagram(host.font());
        var box = ProgramPage.paintGlass(c, s, m, layout, d, view, tr(ProgramPage.KEY + (editing() ? "empty" : "empty_reader")), !fitted);
        fitted = true;
        ProgramPage.paintPalette(c, s, m, layout, editing(), family, first, armed, tr(ProgramPage.KEY + "reader"), TEXTS);
        var rows = panelRows();
        if (rows != null) {
            ProgramPage.paintPanel(c, s, layout);
            panel.placeAll(List.of(rows), m);
            var h = panel.draw(c, s, x, y);
            if (h != null) return h;
        }
        if (box.contains(x, y) && !layout.panel().contains(x, y)) {
            var hit = d.hit(view.frame(), x, y);
            if (hit.block() != null && hit.pin() == null) {
                var node = editor().draft().node(hit.block());
                if (node != null) {
                    // A block named by its kind says it once (brief 16); a name given to it stands beside its kind.
                    String shown = BlockKinds.shown(node.id(), node.kind(), ControlProgramPage::tr);
                    return shown.equals(node.id()) ? node.id() + " — " + tr(node.kind().key()) : shown;
                }
            }
            if (hit.pin() != null) {
                // An acronym pin (the Hold's PV and SP) says what it is.
                var node = editor().draft().node(hit.pin().id());
                var key = node == null ? null : node.kind().pinKey(hit.pin().out(), hit.pin().index());
                if (key != null) return tr(key);
            }
        }
        return null;
    }

    /** The status line: an answer or a refusal, the pending Apply, a moved program, a draft's changes, else the box's state. */
    private String status() {
        var b = b();
        if (confirmSimple) return tr(ProgramPage.KEY + "confirm_simple");
        if (!b.reply().isEmpty()) return b.refused() == null ? b.reply() : tr(ProgramPage.KEY + "refused", b.reply());
        // A queued Apply or press shows as pending until the engine answers it.
        if (session.applying()) return tr("control.pending");
        if (session.pressing() != null) return tr(ProgramPage.KEY + "press_pending", session.pressing());
        if (notice != null) return notice;
        if (b.moved()) return tr(ProgramPage.KEY + "moved");
        var state = row.getString("status");
        String words = state.isEmpty() ? tr("control.waiting") : state.replace('_', ' ');
        if (!b.seen()) return tr("control.waiting");
        int n = editor().draft().nodes().size();
        String count = tr(ProgramPage.KEY + "count", n, limit(row));
        if (b.dirty()) return tr(ProgramPage.KEY + "draft", count);
        if (running() == null) return tr(ProgramPage.KEY + "none", count);
        return words + ". " + count;
    }

    private int tone() {
        var b = b();
        if (!b.reply().isEmpty()) return Palette.RED;
        if (confirmSimple || session.applying() || session.pressing() != null || notice != null || b.moved() || b.dirty()) return Palette.WARN;
        return Palette.ACCENT;
    }

    /**
     * What the simple form's page says of the shown box's drop to it (the switch is at once, the drop an engine event): pending
     * until answered, then a refusal's words; null for none. Its colour: {@link #simpleNoteRefused}.
     */
    @Nullable String simpleNote() {
        if (session.dropping()) return tr(ProgramPage.KEY + "drop_pending");
        var refused = b().dropReply();
        return refused == null ? null : tr(ProgramPage.KEY + "drop_refused", refused);
    }

    boolean simpleNoteRefused() {
        return !session.dropping() && b().dropReply() != null;
    }

    // ---- input ------------------------------------------------------------------------------------------------------------

    private Rect glassInside() {
        return view.box();
    }

    private boolean onPanel(double x, double y) {
        return panelRows() != null && layout.panel().contains(x, y);
    }

    /** A click at page point ({@code x}, {@code y}) the widgets did not take. */
    boolean mouseClicked(double x, double y, int button) {
        if (sub == ProgramPage.Page.TEMPLATES) {
            var action = list.action(x, y);
            if (action != null) {
                act(action);
                return true;
            }
            return list.press(x, y, button);
        }
        if (onPanel(x, y)) {
            var action = panel.action(x, y);
            if (action != null) {
                act(action);
                return true;
            }
            // The panel's widgets take the rest; the glass under the panel takes nothing.
            return panel.press(x, y, button);
        }
        // A click ends the step in hand: typing after it, in the same entry or a rename, is a step of its own.
        editor().endStep();
        renameStep++;
        notice = null;
        if (onZoomKeys(x, y)) return false;
        if (button != 0) return false;
        if (editing()) {
            var kind = ProgramPage.tileAt(ProgramPage.shownTiles(layout, skin(), family, first), x, y);
            if (kind != null) {
                armed = armed == kind ? null : kind;
                wiring = null;
                return true;
            }
        }
        if (!glassInside().contains(x, y)) return false;
        var f = view.frame();
        var d = diagram(host.font());
        var hit = d.hit(f, x, y);
        // A wired input unwires only on its drawn square: where its larger hit box covers a block's edge, the block wins.
        if (hit.pin() != null && !hit.pin().out() && wiring == null && editor().draft().into(hit.pin().id(), hit.pin().index()) != null
                && !d.onDrawnPin(f, hit.pin(), x, y))
            hit = new ProgramDiagram.Hit(d.blockAt(f, x, y), null);
        String before = selected;
        if (armed != null && editing()) {
            int gx = snap(f.designX(x)), gy = snap(f.designY(y));
            var id = editor().add(armed, gx, gy);
            if (id == null) b().refuse(tr(ProgramPage.KEY + "full"), null);
            else {
                selected = id;
                picker = null;
                edited();
            }
            armed = null;
        } else if (hit.pin() != null && editing()) {
            var pin = hit.pin();
            if (pin.out()) wiring = wiring != null && wiring.equals(pin) ? null : pin;
            else if (wiring != null) {
                if (editor().wire(wiring.id(), wiring.index(), pin.id(), pin.index())) edited();
                wiring = null;
            } else {
                var wire = editor().draft().into(pin.id(), pin.index());
                if (wire != null && editor().unwire(pin.id(), pin.index())) {
                    edited();
                    var to = editor().draft().node(pin.id());
                    String inName = to == null || pin.index() >= to.kind().ins.size() ? String.valueOf(pin.index()) : to.kind().ins.get(pin.index());
                    var from = editor().draft().node(wire.from());
                    notice = tr(ProgramPage.KEY + "unwired", from == null ? wire.from() : BlockKinds.shown(wire.from(), from.kind(), ControlProgramPage::tr),
                            (to == null ? pin.id() : BlockKinds.shown(pin.id(), to.kind(), ControlProgramPage::tr)) + " " + inName);
                }
            }
        } else if (hit.block() != null) {
            selected = hit.block();
            wiring = null;
            if (!Objects.equals(before, selected)) picker = null;
            var node = editor().draft().node(selected);
            if (editing() && node != null) {
                dragging = selected;
                dragX = f.designX(x) - node.x();
                dragY = f.designY(y) - node.y();
            }
        } else {
            selected = null;
            picker = null;
            wiring = null;
            panning = true;
        }
        if (!Objects.equals(before, selected)) host.rebuild();
        return true;
    }

    private static int snap(double design) {
        return (int) Math.round(design / GRID) * GRID;
    }

    boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (sub == ProgramPage.Page.TEMPLATES) return list.drag(y);
        if (panel.drag(y)) return true;
        if (dragging != null) {
            var f = view.frame();
            if (editor().move(dragging, snap(f.designX(x) - dragX), snap(f.designY(y) - dragY), "drag:" + dragging)) edited();
            return true;
        }
        if (panning) {
            view.pan(dx, dy);
            return true;
        }
        return false;
    }

    void mouseReleased() {
        panel.release();
        list.release();
        if (dragging != null) editor().endStep();
        dragging = null;
        panning = false;
    }

    boolean mouseScrolled(double x, double y, double delta) {
        if (sub == ProgramPage.Page.TEMPLATES) return list.wheel(x, y, delta);
        if (onPanel(x, y)) return panel.wheel(x, y, delta);
        if (glassInside().contains(x, y)) {
            view.wheel(delta, x, y);
            return true;
        }
        return false;
    }

    /** A key the focused entry did not take: Delete, Ctrl+Z, Ctrl+Y, Ctrl+C, Ctrl+V, Escape (drops an armed tile or wire first). */
    boolean keyPressed(int key) {
        if (sub != ProgramPage.Page.PROGRAM) return false;
        if (key == GLFW.GLFW_KEY_ESCAPE && (armed != null || wiring != null || picker != null)) {
            armed = null;
            wiring = null;
            if (picker != null) {
                picker = null;
                host.rebuild();
            }
            return true;
        }
        if (!editing()) return false;
        boolean ctrl = Screen.hasControlDown();
        if (key == GLFW.GLFW_KEY_DELETE && selected != null) {
            act("delete");
            return true;
        }
        if (ctrl && key == GLFW.GLFW_KEY_Z) {
            act("undo");
            return true;
        }
        if (ctrl && key == GLFW.GLFW_KEY_Y) {
            act("redo");
            return true;
        }
        if (ctrl && key == GLFW.GLFW_KEY_C && selected != null) {
            editor().copy(List.of(selected));
            return true;
        }
        if (ctrl && key == GLFW.GLFW_KEY_V && editor().canPaste()) {
            var pasted = editor().paste(2 * GRID, 2 * GRID);
            if (!pasted.isEmpty()) {
                selected = pasted.getFirst();
                picker = null;
                edited();
                host.rebuild();
            } else b().refuse(tr(ProgramPage.KEY + "full"), null);
            return true;
        }
        return false;
    }

    // ---- actions ----------------------------------------------------------------------------------------------------------

    void act(String key) {
        if (!key.equals("page:simple")) confirmSimple = false;
        var node = selected == null ? null : editor().draft().node(selected);
        switch (key) {
            case "page:simple" -> {
                if (!runs(row) || !editing()) {
                    host.simple();
                    return;
                }
                if (!confirmSimple) {
                    confirmSimple = true;
                    break;
                }
                confirmSimple = false;
                session.sent(send(null), true);
                host.simple();
                return;
            }
            case "page:program" -> sub = ProgramPage.Page.PROGRAM;
            case "page:overview" -> {
                host.overview();
                return;
            }
            case "templates" -> sub = sub == ProgramPage.Page.TEMPLATES ? ProgramPage.Page.PROGRAM : ProgramPage.Page.TEMPLATES;
            case "clear" -> {
                if (editor().replace(new ProgramDraft(editor().draft().enabled(), List.of(), List.of()))) {
                    selected = null;
                    picker = null;
                    edited();
                }
            }
            case "zoom_in", "zoom_out" -> {
                var b = glassInside();
                view.zoom(key.equals("zoom_in") ? ProgramView.STEP : 1 / ProgramView.STEP, b.x() + b.w() / 2.0, b.y() + b.h() / 2.0);
            }
            case "fit" -> fitted = false;
            case "tiles:prev" -> first = Math.max(0, first - Math.max(1, ProgramPage.shownTiles(layout, skin(), family, first).size()));
            case "tiles:next" -> {
                int shown = ProgramPage.shownTiles(layout, skin(), family, first).size();
                int count = BlockKinds.family(BlockKinds.Family.values()[family]).size();
                if (first + shown < count) first += shown;
            }
            case "close" -> {
                host.close();
                return;
            }
            case "apply" -> apply();
            case "revert" -> {
                // One undoable step back to the running program (or the loop): Undo brings the draft back.
                session.revert(() -> simpleLoop(row), row.getLong("revision"));
                notice = null;
                if (selected != null && editor().draft().node(selected) == null) selected = null;
            }
            case "undo" -> {
                if (editor().undo()) after();
            }
            case "redo" -> {
                if (editor().redo()) after();
            }
            case "use" -> {
                if (editing() && editor().replace(ProgramTemplates.of(ProgramTemplates.Template.values()[template]))) {
                    selected = null;
                    picker = null;
                    edited();
                    fitted = false;
                }
                sub = ProgramPage.Page.PROGRAM;
            }
            // Typed text was in the old unit: the entries show the draft again in the new one.
            case "unit:temperature" -> {
                ClientConfig.temperature(ClientConfig.temperature().next());
                b().clearTyped();
            }
            case "unit:pressure" -> {
                ClientConfig.pressure(ClientConfig.pressure().next());
                b().clearTyped();
            }
            case "unit:time" -> {
                ClientConfig.flowTime(ClientConfig.flowTime().next());
                b().clearTyped();
            }
            case "delete" -> {
                if (node != null && editing() && editor().remove(List.of(node.id()))) {
                    selected = null;
                    picker = null;
                    edited();
                }
            }
            case "press" -> {
                if (node != null && session.current() != null) {
                    long seq = host.nextSequence();
                    session.pressed(seq, node.id());
                    ControlNetwork.press(host.menu(), seq, session.current(), node.id());
                }
            }
            case "pick" -> {
                picker = node == null ? null : node.id();
                filter = ProgramPickers.Filter.ALL;
            }
            case "back" -> picker = null;
            case "devices:prev", "devices:next" -> {
                int pages = Math.max(1, row.getInt(node != null && ProgramReadings.readingPicker(node.block()) ? "inputPages" : "outputPages"));
                requestedPage = Math.clamp(Math.clamp(requestedPage, 0, pages - 1) + (key.endsWith("next") ? 1 : -1), 0, pages - 1);
                host.browse(requestedPage);
            }
            default -> other(key, node);
        }
        host.rebuild();
    }

    private void other(String key, @Nullable ProgramDraft.Node node) {
        if (key.startsWith("family:")) {
            int f = Integer.parseInt(key.substring(7));
            family = layout.tiny() ? (f + 1) % BlockKinds.Family.values().length : f;
            first = 0;
            return;
        }
        if (key.startsWith("template:")) {
            template = Integer.parseInt(key.substring(9));
            return;
        }
        if (key.startsWith("filter:")) {
            filter = ProgramPickers.Filter.valueOf(key.substring(7));
            return;
        }
        if (node == null || !editing()) return;
        if (key.startsWith("pick:")) {
            var arg = key.substring(5);
            if (node.block() instanceof Block.Tag t) {
                var tag = UUID.fromString(arg);
                var offered = List.<Dimension>of();
                for (var in : tags(row, "inputs")) if (in.getUUID("id").equals(tag)) offered = ProgramReadings.offered(in.getString("unit"), in.getString("secondUnit"));
                if (editor().pickTag(node.id(), tag, ProgramReadings.pickDimension(t, offered))) {
                    // A pick can change the unit of the entries downstream: their typed text is read again from the draft.
                    b().clearTyped();
                    edited();
                }
            } else {
                var parts = arg.split(":");
                var output = ControlOutput.of(Long.parseLong(parts[0]), ControlOutput.Kind.valueOf(parts[1]), Integer.parseInt(parts[2]));
                if (editor().pickHandle(node.id(), output)) {
                    b().clearTyped();
                    edited();
                }
            }
            picker = null;
            return;
        }
        if (key.startsWith("as:") && node.block() instanceof Block.Tag t) {
            if (editor().pickTag(node.id(), t.tag(), Dimension.valueOf(key.substring(3)))) {
                b().clearTyped();
                edited();
            }
            return;
        }
        var next = ProgramPanel.pressed(node.block(), key);
        if (next != null && editor().set(node.id(), next, null)) {
            b().clearTyped(node.id());
            edited();
        }
    }

    private void after() {
        session.stepped();
        notice = null;
        if (selected != null && editor().draft().node(selected) == null) selected = null;
    }

    /** Apply: the draft checked as the server will check it, then sent whole. Apply stays usable while an earlier one waits. */
    private void apply() {
        if (!editing() || session.current() == null) return;
        var d = editor().draft();
        var refusal = d.refusal(catalog());
        if (refusal != null) {
            b().refuse(refusal.words(), refusal.block());
            return;
        }
        try {
            session.sent(send(facts(d).save()), false);
        } catch (IllegalArgumentException invalid) {
            b().refuse(tr("control.invalid"), null);
        }
    }

    private static ProgramFacts facts(ProgramDraft d) {
        var places = new LinkedHashMap<String, ProgramFacts.Place>();
        for (var e : d.places().entrySet()) places.put(e.getKey(), new ProgramFacts.Place(e.getValue()[0], e.getValue()[1]));
        return new ProgramFacts(d.enabled(), d.program(), places, d.handles());
    }

    private long send(@Nullable CompoundTag program) {
        long seq = host.nextSequence();
        ControlNetwork.program(host.menu(), seq, session.current(), session.revision(), program);
        return seq;
    }

    /** An answer of the server; whether it was one of this page's. */
    boolean answer(ControlMenuCommands.Result result) {
        return session.answer(result.sequence(), result.revision(), result.text());
    }

    /** Moves the panel's and the list's widgets to where their views show them, before they draw. */
    void place(int left, int top) {
        panel.place(left, top);
        list.place(left, top);
    }

    /** Rebuilds the screen keeping the caret in the panel's entry it was in. */
    void rebuildKeepingEntry(net.minecraft.client.gui.components.events.ContainerEventHandler screen, Runnable rebuild) {
        panel.rebuildKeepingEntry(screen, rebuild);
    }

    /** Whether page point ({@code x}, {@code y}) is on the zoom keys' tray (its keys are widgets). */
    boolean onZoomKeys(double x, double y) {
        return sub == ProgramPage.Page.PROGRAM && ProgramPage.zoomTray(layout).contains(x, y);
    }

    /** Whether the page waits for an answer. */
    boolean pending() {
        return session.pending();
    }
}
