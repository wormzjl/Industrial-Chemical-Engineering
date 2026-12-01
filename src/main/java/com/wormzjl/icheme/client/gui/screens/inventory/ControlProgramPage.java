package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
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

        void close();

        /** Asks the server for device page {@code page} of the box's readings and outputs. */
        void browse(int page);
    }

    private static final int GRID = 8;

    private final Host host;
    private final KitDoor panel = new KitDoor(), list = new KitDoor();
    private final ProgramView view = new ProgramView(), preview = new ProgramView();
    private final ProgramEditor editor = new ProgramEditor(ProgramDraft.EMPTY);
    private final Map<Long, Long> submitted = new LinkedHashMap<>();
    private final Map<Long, String> presses = new LinkedHashMap<>();
    private final Map<String, String> typed = new HashMap<>();

    private @Nullable UUID box;
    private CompoundTag row = new CompoundTag();
    private long revision = -1;
    private @Nullable CompoundTag runningTag;
    private @Nullable ProgramDraft running;
    private boolean dirty, moved, fitted, confirmSimple;
    private long generation;
    private ProgramPage.Layout layout = ProgramPage.layout(0, 0);
    private ProgramPage.Page sub = ProgramPage.Page.PROGRAM;
    private int template, family, first, requestedPage;
    private @Nullable BlockKinds.Kind armed;
    private @Nullable String selected, dragging, picker;
    private @Nullable ProgramDiagram.Pin wiring;
    private boolean panning;
    private double dragX, dragY;
    private ProgramPickers.Filter filter = ProgramPickers.Filter.ALL;
    private String reply = "";
    private @Nullable String refused;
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

    private boolean editing() {
        return host.mayBuild();
    }

    // ---- the view ---------------------------------------------------------------------------------------------------------

    /** Whether box {@code id}'s row holds a program. */
    static boolean holds(@Nullable CompoundTag row) {
        return row != null && row.contains("program", Tag.TAG_COMPOUND);
    }

    /**
     * Takes box {@code id}'s row of a new view: the running program, its revision and values, the readings and outputs it offers.
     * A draft with no change follows the running program; a draft with changes stays, and the footer says the program moved.
     */
    void receive(UUID id, CompoundTag row) {
        boolean other = !id.equals(box);
        this.row = row;
        long rev = row.getLong("revision");
        var tag = holds(row) ? row.getCompound("program") : null;
        if (other) {
            box = id;
            submitted.clear();
            presses.clear();
            selected = null;
            picker = null;
            armed = null;
            wiring = null;
            reply = "";
            refused = null;
            confirmSimple = false;
            sub = ProgramPage.Page.PROGRAM;
            runningTag = null;
            revision = -1;
            dirty = false;
        }
        boolean programMoved = other || !Objects.equals(tag, runningTag);
        if (programMoved) {
            runningTag = tag;
            running = draftOf(tag);
        }
        if (!submitted.isEmpty()) return;
        if (dirty) {
            if (rev != revision) moved = true;
            return;
        }
        if (programMoved || rev != revision) {
            var next = running != null ? running : simpleLoop(row);
            // A draft the running program now equals (its own Apply answered) keeps its history.
            if (other || !same(editor.draft(), tag)) editor.reset(next);
            revision = rev;
            moved = false;
            if (other) fitted = false;
            if (selected != null && editor.draft().node(selected) == null) selected = null;
        }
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

    /** The simple form's loop as a draft (the box holds no program yet): what Program shows before the first Apply. */
    private static ProgramDraft simpleLoop(CompoundTag row) {
        try {
            var s = ControlSettings.load(row.getCompound("settings"));
            if (s.sensor() == null) return ProgramDraft.EMPTY;
            var dimension = ProgramReadings.dimension(s.unit());
            String sensorKind = "";
            for (var in : tags(row, "inputs")) if (in.getUUID("id").equals(s.sensor())) sensorKind = in.getString("kind");
            ControlOutput output = null;
            for (var out : tags(row, "outputs"))
                if (out.getLong("id") == s.output()) {
                    var kinds = new ArrayList<ControlOutput.Kind>();
                    for (var h : tags(out, "handles")) kinds.add(ControlOutput.Kind.valueOf(h.getString("kind")));
                    var kind = ProgramTemplates.loopHandle(kinds, sensorKind, dimension, s.action() == ControlSettings.Action.INLET);
                    if (kind != null) output = ControlOutput.of(s.output(), kind);
                }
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

    /** The last scan's values by block id. */
    private Map<String, List<ProgramDiagram.Value>> values() {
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
        return out;
    }

    /** What the readings and handles of the view carry: the catalog a draft is checked against before Apply. */
    private ProgramCompiler.Catalog catalog() {
        var readings = new HashMap<UUID, List<Dimension>>();
        for (var in : tags(row, "inputs")) readings.put(in.getUUID("id"), ProgramReadings.offered(in.getString("unit"), in.getString("secondUnit")));
        // A reading the page does not list now (another page) keeps the dimension its block asks for.
        for (var node : editor.draft().nodes())
            if (node.block() instanceof Block.Tag t && !readings.containsKey(t.tag())) readings.put(t.tag(), List.of(t.dimension()));
        var handles = new HashMap<UUID, Dimension>();
        for (var node : editor.draft().nodes()) if (node.handle() != null) handles.put(node.handle().id(), node.handle().dimension());
        return ProgramDraft.catalog(readings, handles);
    }

    private final ProgramDiagram.Names names = new ProgramDiagram.Names() {
        @Override
        public String reading(UUID tag) {
            for (var in : tags(row, "inputs")) if (in.getUUID("id").equals(tag)) return in.getString("label");
            return "?";
        }

        @Override
        public String handle(ControlOutput output) {
            return outputLabel(output.host()) + " " + tr(ProgramReadings.kindKey(output.kind()));
        }

        @Override
        public String text(String key) {
            return tr(key);
        }
    };

    private String outputLabel(long host) {
        for (var out : tags(row, "outputs")) if (out.getLong("id") == host) return out.getString("label");
        return String.format(java.util.Locale.ROOT, "#%d", host);
    }

    private ProgramDiagram diagram(Font font) {
        var sel = selected == null ? Set.<String>of() : Set.of(selected);
        return diagram = new ProgramDiagram(new ProgramDiagram.Input(editor.draft(), running, values(), names, units(), sel, refused, wiring),
                GuiCanvas.measure(font));
    }

    // ---- the screen's build -----------------------------------------------------------------------------------------------

    ProgramPage.Layout layout(int width, int height) {
        return layout = ProgramPage.layout(width, height);
    }

    private ProgramPage.State state() {
        var u = units();
        // A box with no program yet shows its loop as a draft: Apply makes it the box's program.
        boolean draft = dirty || running == null && !editor.draft().nodes().isEmpty();
        return new ProgramPage.State(sub, editing(), family, first, editor.canUndo(), editor.canRedo(), draft, !submitted.isEmpty(), holds(row),
                u.temperature().symbol(), u.pressure().symbol(), u.time().unit(""));
    }

    /** Builds the page's widgets at {@code left}, {@code top}: the frame's keys, the panel's or the list's widgets. */
    void init(int left, int top) {
        var m = GuiCanvas.measure(host.font());
        view.layout(layout.glass());
        preview.layout(layout.preview());
        if (!fitted) {
            view.fit(diagram(host.font()).bounds());
            fitted = true;
        }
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
        var node = editor.draft().node(selected);
        if (node == null) return null;
        if (picker != null && editing()) return pickerRows(node);
        return ProgramPanel.rows(panelInput(node), TEXTS);
    }

    private ProgramPanel.Input panelInput(ProgramDraft.Node node) {
        var u = units();
        var in = ProgramReadings.in(editor.draft(), node.id(), catalog());
        String reading = "";
        List<Dimension> offered = List.of();
        if (node.block() instanceof Block.Tag t) {
            reading = t.tag().equals(BlockKinds.UNPICKED) ? tr(ProgramPage.KEY + "pick_reading") : names.reading(t.tag());
            for (var r : tags(row, "inputs")) if (r.getUUID("id").equals(t.tag())) offered = ProgramReadings.offered(r.getString("unit"), r.getString("secondUnit"));
        } else if (node.block() instanceof Block.Handle) reading = node.handle() == null ? tr(ProgramPage.KEY + "pick_handle") : names.handle(node.handle());
        var shown = new ArrayList<String>();
        var d = diagram == null ? diagram(host.font()) : diagram;
        for (int i = 0; i < node.block().outputs(); i++) {
            var v = d.value(node.id(), i);
            shown.add(v == null ? "—" : d.valueText(v));
        }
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
                    var output = ControlOutput.of(out.getLong("id"), kind);
                    String holder = h.hasUUID("holder") && !h.getUUID("holder").equals(box) ? h.getString("holderName") : null;
                    all.add(new ProgramPickers.Candidate("pick:" + output.host() + ":" + kind.name(), out.getString("label") + " " + tr(ProgramReadings.kindKey(kind)),
                            tr(ProgramReadings.kindKey(kind)), List.of(output.dimension()), holder, output.equals(node.handle())));
                }
        int pages = Math.max(1, row.getInt(readings ? "inputPages" : "outputPages"));
        return ProgramPickers.rows(!readings, all, filter, row.getInt(readings ? "inputPage" : "outputPage"), requestedPage, pages, TEXTS);
    }

    private AbstractWidget field(Column.Field f, Rect r) {
        var box = new SkinField(host.font(), r.x(), r.y(), r.w(), r.h(), Component.literal(f.label()), ControlProgramPage::skin);
        box.setMaxLength(f.key().equals("points") ? 256 : f.key().equals("text") || f.key().equals("published") ? 48 : 32);
        var node = selected == null ? null : editor.draft().node(selected);
        if (node != null) {
            var u = units();
            var shown = ProgramPanel.fields(node, u, ProgramReadings.in(editor.draft(), node.id(), catalog()));
            box.setValue(typed.getOrDefault(selected + ":" + f.key(), shown.getOrDefault(f.key(), "")));
        }
        box.setEditable(editing());
        box.setResponder(v -> entered(f.key(), v));
        return host.add(box);
    }

    /** An entry typed: kept as typed, and in the draft once it is a valid entry. */
    private void entered(String key, String value) {
        if (selected == null || !editing()) return;
        var node = editor.draft().node(selected);
        if (node == null) return;
        typed.put(selected + ":" + key, value);
        if (key.equals("name")) {
            String old = selected;
            if (!value.equals(old) && editor.rename(old, value)) {
                typed.remove(old + ":name");
                selected = value;
                edited();
            }
            return;
        }
        var next = ProgramPanel.entered(node, key, value, units(), ProgramReadings.in(editor.draft(), node.id(), catalog()));
        if (next != null && editor.set(selected, next, "entry:" + selected + ":" + key)) edited();
    }

    private void edited() {
        dirty = true;
        generation++;
        confirmSimple = false;
        refused = null;
        reply = "";
    }

    /** The page's part of the screen's signature: what changes its widgets. */
    String signature() {
        var node = selected == null ? null : editor.draft().node(selected);
        String panelPart = "";
        if (node != null) {
            var in = panelInput(node);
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
        String status = status();
        s.status(c, layout.status(), m.cut(status, layout.status().w() - 4), tone());
        s.hDivider(c, 8, layout.w() - 8, layout.footer());
        s.softKeys(c, ProgramPage.unitTray(layout));
        String hint = null;
        if (sub == ProgramPage.Page.TEMPLATES) {
            hint = list.draw(c, s, x, y);
            var box = s.well(c, layout.preview());
            // The template is drawn as it stands, not as a draft against the box's program.
            var shownTemplate = ProgramTemplates.of(ProgramTemplates.Template.values()[template]);
            var d = new ProgramDiagram(new ProgramDiagram.Input(shownTemplate, shownTemplate, Map.of(), names, units(), Set.of(), null, null), m);
            preview.layout(box);
            preview.fit(d.bounds());
            c.clip(box);
            d.draw(c, preview.frame());
            c.unclip();
            var hintText = tr(ProgramTemplates.Template.values()[template].key() + ".hint");
            int ty = layout.preview().bottom() + 6;
            for (var line : m.wrap(hintText, layout.preview().w() - 4)) {
                if (ty + 9 > layout.footer() - 2) break;
                c.text(line, layout.preview().x() + 2, ty, Palette.TEXT);
                ty += 10;
            }
            return hint;
        }
        var box = s.well(c, layout.glass());
        view.layout(box);
        var d = diagram(host.font());
        c.clip(box);
        for (int gy = box.y() + 8; gy < box.bottom(); gy += 16)
            for (int gx = box.x() + 8; gx < box.right(); gx += 16) c.fill(gx, gy, gx + 1, gy + 1, 0x24FFFFFF);
        d.draw(c, view.frame());
        if (d.parts().isEmpty()) {
            int ty = box.y() + 30;
            for (var line : m.wrap(tr(ProgramPage.KEY + (editing() ? "empty" : "empty_reader")), box.w() - 20)) {
                c.text(line, box.x() + 10, ty, Palette.MUTED);
                ty += 10;
            }
        }
        c.unclip();
        s.softKeys(c, ProgramPage.zoomTray(layout));
        if (editing()) {
            var well = s.well(c, ProgramPage.tileWell(layout));
            ProgramPage.drawTiles(c, m, ProgramPage.tiles(layout, well, family, first), ProgramPage.captions(layout), armed, TEXTS);
        } else {
            var p = layout.palette();
            c.text(m.cut(tr(ProgramPage.KEY + "reader"), p.w() - 10), p.x() + 5, p.y() + p.h() / 2 - 4, Palette.MUTED);
        }
        if (panelRows() != null) {
            var p = layout.panel();
            c.fill(p.x(), p.y(), p.right(), p.bottom(), 0xFF000000);
            s.page(c, new Rect(p.x() + 1, p.y(), p.w() - 1, p.h()));
            panel.placeAll(List.of(panelRows()), m);
            var h = panel.draw(c, s, x, y);
            if (h != null) return h;
        }
        if (box.contains(x, y) && !layout.panel().contains(x, y)) {
            var hit = d.hit(view.frame(), x, y);
            if (hit.block() != null && hit.pin() == null) {
                var node = editor.draft().node(hit.block());
                if (node != null) return node.id() + " — " + tr(node.kind().key());
            }
        }
        return hint;
    }

    /** The status line: an answer or a refusal, the pending Apply, a moved program, a draft's changes, else the box's state. */
    private String status() {
        if (confirmSimple) return tr(ProgramPage.KEY + "confirm_simple");
        if (!reply.isEmpty()) return refused == null ? reply : tr(ProgramPage.KEY + "refused", reply);
        if (!submitted.isEmpty()) return tr("control.pending");
        if (moved) return tr(ProgramPage.KEY + "moved");
        int n = editor.draft().nodes().size();
        var state = row.getString("status");
        String words = state.isEmpty() ? tr("control.waiting") : state.replace('_', ' ');
        String count = tr(ProgramPage.KEY + "count", n, com.wormzjl.icheme.science.control.Program.LIMIT);
        if (dirty) return tr(ProgramPage.KEY + "draft", count);
        if (running == null) return tr(ProgramPage.KEY + "none", count);
        return words + ". " + count;
    }

    private int tone() {
        if (!reply.isEmpty()) return Palette.RED;
        if (confirmSimple || moved || dirty) return Palette.WARN;
        return Palette.ACCENT;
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
        if (onZoomKeys(x, y)) return false;
        if (button != 0) return false;
        if (editing()) {
            var well = ProgramPage.tileWell(layout);
            var kind = ProgramPage.tileAt(ProgramPage.tiles(layout, inset(well), family, first), x, y);
            if (kind != null) {
                armed = armed == kind ? null : kind;
                wiring = null;
                return true;
            }
        }
        if (!glassInside().contains(x, y)) return false;
        var f = view.frame();
        var d = diagram == null ? diagram(host.font()) : diagram;
        var hit = d.hit(f, x, y);
        String before = selected;
        if (armed != null && editing()) {
            int gx = snap(f.designX(x)), gy = snap(f.designY(y));
            var id = editor.add(armed, gx, gy);
            if (id == null) reply = tr(ProgramPage.KEY + "full");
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
                if (editor.wire(wiring.id(), wiring.index(), pin.id(), pin.index())) edited();
                wiring = null;
            } else if (editor.draft().into(pin.id(), pin.index()) != null && editor.unwire(pin.id(), pin.index())) edited();
        } else if (hit.block() != null) {
            selected = hit.block();
            wiring = null;
            if (!Objects.equals(before, selected)) picker = null;
            var node = editor.draft().node(selected);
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

    private static Rect inset(Rect well) {
        return new Rect(well.x() + 1, well.y() + 1, well.w() - 2, well.h() - 2);
    }

    private static int snap(double design) {
        return (int) Math.round(design / GRID) * GRID;
    }

    boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (sub == ProgramPage.Page.TEMPLATES) return list.drag(y);
        if (panel.drag(y)) return true;
        if (dragging != null) {
            var f = view.frame();
            if (editor.move(dragging, snap(f.designX(x) - dragX), snap(f.designY(y) - dragY), "drag:" + dragging)) edited();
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
        if (dragging != null) editor.endStep();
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
            editor.copy(List.of(selected));
            return true;
        }
        if (ctrl && key == GLFW.GLFW_KEY_V && editor.canPaste()) {
            var pasted = editor.paste(2 * GRID, 2 * GRID);
            if (!pasted.isEmpty()) {
                selected = pasted.getFirst();
                picker = null;
                edited();
                host.rebuild();
            } else reply = tr(ProgramPage.KEY + "full");
            return true;
        }
        return false;
    }

    // ---- actions ----------------------------------------------------------------------------------------------------------

    void act(String key) {
        if (!key.equals("page:simple")) confirmSimple = false;
        var node = selected == null ? null : editor.draft().node(selected);
        switch (key) {
            case "page:simple" -> {
                if (!holds(row) || !editing()) {
                    host.simple();
                    return;
                }
                if (!confirmSimple) {
                    confirmSimple = true;
                    break;
                }
                confirmSimple = false;
                submitted.put(send(null), generation);
                host.simple();
                return;
            }
            case "page:program" -> sub = ProgramPage.Page.PROGRAM;
            case "templates" -> sub = sub == ProgramPage.Page.TEMPLATES ? ProgramPage.Page.PROGRAM : ProgramPage.Page.TEMPLATES;
            case "clear" -> {
                if (editor.replace(new ProgramDraft(editor.draft().enabled(), List.of(), List.of()))) {
                    selected = null;
                    picker = null;
                    edited();
                }
            }
            case "zoom_in", "zoom_out" -> {
                var b = glassInside();
                view.zoom(key.equals("zoom_in") ? ProgramView.STEP : 1 / ProgramView.STEP, b.x() + b.w() / 2.0, b.y() + b.h() / 2.0);
            }
            case "fit" -> view.fit(diagram(host.font()).bounds());
            case "tiles:prev" -> first = Math.max(0, first - Math.max(1, ProgramPage.tiles(layout, inset(ProgramPage.tileWell(layout)), family, first).size()));
            case "tiles:next" -> {
                int shown = ProgramPage.tiles(layout, inset(ProgramPage.tileWell(layout)), family, first).size();
                int count = BlockKinds.family(BlockKinds.Family.values()[family]).size();
                if (first + shown < count) first += shown;
            }
            case "close" -> {
                host.close();
                return;
            }
            case "apply" -> apply();
            case "revert" -> {
                editor.reset(running != null ? running : simpleLoop(row));
                dirty = false;
                moved = false;
                reply = "";
                refused = null;
                typed.clear();
                revision = row.getLong("revision");
                if (selected != null && editor.draft().node(selected) == null) selected = null;
            }
            case "undo" -> {
                if (editor.undo()) after();
            }
            case "redo" -> {
                if (editor.redo()) after();
            }
            case "use" -> {
                if (editing() && editor.replace(ProgramTemplates.of(ProgramTemplates.Template.values()[template]))) {
                    selected = null;
                    picker = null;
                    edited();
                    fitted = false;
                }
                sub = ProgramPage.Page.PROGRAM;
            }
            case "unit:temperature" -> ClientConfig.temperature(ClientConfig.temperature().next());
            case "unit:pressure" -> ClientConfig.pressure(ClientConfig.pressure().next());
            case "unit:time" -> ClientConfig.flowTime(ClientConfig.flowTime().next());
            case "delete" -> {
                if (node != null && editing() && editor.remove(List.of(node.id()))) {
                    selected = null;
                    picker = null;
                    edited();
                }
            }
            case "press" -> {
                if (node != null && box != null) {
                    long seq = host.nextSequence();
                    presses.put(seq, node.id());
                    ControlNetwork.press(host.menu(), seq, box, node.id());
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
                var dimension = offered.isEmpty() || offered.contains(t.dimension()) && !t.tag().equals(BlockKinds.UNPICKED) ? t.dimension() : offered.getFirst();
                if (editor.pickTag(node.id(), tag, dimension)) edited();
            } else {
                int colon = arg.indexOf(':');
                var output = ControlOutput.of(Long.parseLong(arg.substring(0, colon)), ControlOutput.Kind.valueOf(arg.substring(colon + 1)));
                if (editor.pickHandle(node.id(), output)) edited();
            }
            picker = null;
            return;
        }
        if (key.startsWith("as:") && node.block() instanceof Block.Tag t) {
            if (editor.pickTag(node.id(), t.tag(), Dimension.valueOf(key.substring(3)))) edited();
            return;
        }
        var next = ProgramPanel.pressed(node.block(), key);
        if (next != null && editor.set(node.id(), next, null)) {
            typed.keySet().removeIf(k -> k.startsWith(node.id() + ":"));
            edited();
        }
    }

    private void after() {
        dirty = true;
        generation++;
        typed.clear();
        if (selected != null && editor.draft().node(selected) == null) selected = null;
    }

    /** Apply: the draft checked as the server will check it, then sent whole. Apply stays usable while an earlier one waits. */
    private void apply() {
        if (!editing() || box == null) return;
        var d = editor.draft();
        var refusal = d.refusal(catalog());
        if (refusal != null) {
            reply = refusal.words();
            refused = refusal.block();
            return;
        }
        try {
            submitted.put(send(facts(d).save()), generation);
            reply = "";
            refused = null;
        } catch (IllegalArgumentException invalid) {
            reply = tr("control.invalid");
        }
    }

    private static ProgramFacts facts(ProgramDraft d) {
        var places = new LinkedHashMap<String, ProgramFacts.Place>();
        for (var e : d.places().entrySet()) places.put(e.getKey(), new ProgramFacts.Place(e.getValue()[0], e.getValue()[1]));
        return new ProgramFacts(d.enabled(), d.program(), places, d.handles());
    }

    private long send(@Nullable CompoundTag program) {
        long seq = host.nextSequence();
        ControlNetwork.program(host.menu(), seq, box, revision, program);
        return seq;
    }

    /** An answer of the server; whether it was one of this page's. */
    boolean answer(ControlMenuCommands.Result result) {
        var press = presses.remove(result.sequence());
        if (press != null) {
            if (!result.text().equals("APPLIED")) {
                reply = result.text();
                refused = press;
            }
            return true;
        }
        var sent = submitted.remove(result.sequence());
        if (sent == null) return false;
        boolean applied = result.text().equals("APPLIED");
        if (applied || result.text().equals("CHANGED")) revision = Math.max(revision, result.revision());
        if (applied) {
            if (sent == generation) {
                dirty = false;
                moved = false;
                typed.clear();
            }
            reply = "";
            refused = null;
        } else {
            reply = result.text();
            int space = reply.lastIndexOf(' ');
            String last = space < 0 ? "" : reply.substring(space + 1);
            refused = editor.draft().node(last) != null ? last : null;
            if (result.text().equals("CHANGED")) moved = true;
        }
        return true;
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
        return !submitted.isEmpty() || !presses.isEmpty();
    }
}
