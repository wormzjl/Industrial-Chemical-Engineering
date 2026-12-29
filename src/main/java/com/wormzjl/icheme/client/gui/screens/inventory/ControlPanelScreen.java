package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.gui.common.*;
import com.wormzjl.icheme.client.gui.common.kit.*;
import com.wormzjl.icheme.network.AssemblyNetwork;
import com.wormzjl.icheme.network.ControlNetwork;
import com.wormzjl.icheme.client.gui.control.ProgramUnits;
import com.wormzjl.icheme.client.gui.control.TrendPlot;
import com.wormzjl.icheme.client.gui.control.TrendReadings;
import com.wormzjl.icheme.client.gui.control.PlantOverlay;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.runtime.control.*;
import com.wormzjl.icheme.runtime.fluid.ConverterUnit;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.world.inventory.ControlPanelMenu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/** Client drafts survive scheduled reading updates. */
public final class ControlPanelScreen extends AbstractContainerScreen<ControlPanelMenu> implements com.wormzjl.icheme.client.gui.control.ConsoleReturn.Keeps {
    private int controllerPage, controllerPages = 1;
    private int requestedControllerPage, requestedDevicePage;
    private ControlColumns.Layout layout;
    private final KitDoor door = new KitDoor();
    private UUID selected, sentSelection;
    private String page = "loop", hovered, signature = "";
    private long sequence = -1;
    private List<CompoundTag> controllers = List.of();
    private List<CompoundTag> alarms = List.of();
    private final Map<UUID, Draft> drafts = new HashMap<>();
    private long requestSequence;
    private final Map<Long, LoopSubmission> submittedLoops = new LinkedHashMap<>();
    private final SequencedMap<Long, ConverterSubmission> submittedConverters = new LinkedHashMap<>();

    // A console's pages (batch 2026-12-01-control-system, briefs 10 and 13): its tab; whether the Flowsheet page shows a
    // controller's own pages (Open); the Tags page's kind, find text and page as the player set them, and the list as the last
    // view gave it; the frame; the faceplates' pushes waiting for their answer.
    private DcsView.Tab tab = DcsView.Tab.FLOWSHEET;
    /** The Trends page's span and whether its reading picker is open (brief 11). */
    private DcsView.Span span = DcsView.Span.FIVE_MINUTES;
    private boolean picking;
    // The Trends page as the last view gave it and the console's revision; the readings last sent while their edits wait
    // (null with none waiting), the edits waiting, the answer to the last refused one; the table's row pressed last; the
    // point under the pointer (read each frame, outside the signature); the table's glass as last drawn.
    private CompoundTag trendView = new CompoundTag();
    private long trendRevision;
    private @org.jetbrains.annotations.Nullable List<UUID> trendDraft;
    private final Set<Long> submittedTrends = new HashSet<>();
    private String trendReply = "";
    private int selectedTrend = -1, trendCursor = -1;
    private @org.jetbrains.annotations.Nullable Rect trendBox, tagBox;
    private DcsColumns.Table trendTable;
    private CompoundTag pensFor;
    private ProgramUnits pensUnits;
    private List<DcsColumns.Pen> pens = List.of();
    private List<TrendPlot.Line> trendLines = List.of();
    private boolean open;
    private String find = "";
    /** The readings the console records, as the Flowsheet page's view gives them (brief 13). */
    private List<CompoundTag> recordedList = List.of();
    private int kind, requestedTagPage, tagPage, tagPages = 1, tagCount, tagTotal, tagSilent;
    // The kind and find text the screen last sent, and the ticks since the find text last changed (DcsColumns.sendFind).
    private int sentKind, findTicks;
    private String sentFind = "";
    private List<CompoundTag> tagList = List.of();
    private DcsColumns.Frame frame;
    private DcsColumns.Table table;
    private TagPage tagPageShown;
    private final Map<Long, UUID> submittedPresses = new HashMap<>();
    private static final HeatControlColumn.Texts T = ControlPanelScreen::tr;

    /** The box's Program page (batch 2026-12-01-control-system, brief 5): it takes the window while it shows. */
    private final ControlProgramPage program = new ControlProgramPage(new ControlProgramPage.Host() {
        @Override
        public int menu() {
            return menu.containerId;
        }

        @Override
        public boolean mayBuild() {
            return menu.player().mayBuild();
        }

        @Override
        public net.minecraft.client.gui.Font font() {
            return font;
        }

        @Override
        public <T extends AbstractWidget> T add(T widget) {
            return addRenderableWidget(widget);
        }

        @Override
        public void rebuild() {
            rebuildWidgets();
        }

        @Override
        public long nextSequence() {
            return ++requestSequence;
        }

        @Override
        public void overview() {
            ControlPanelScreen.this.overview();
        }

        @Override
        public void simple() {
            page = "loop";
            door.reset();
            rebuildWidgets();
        }

        @Override
        public void close() {
            onClose();
        }

        @Override
        public void browse(int devicePage) {
            requestedDevicePage = devicePage;
            ControlPanelScreen.this.browse();
        }
    });

    /** The console's Flowsheet page (brief 13): its state and input; the screen forwards. */
    private final ControlFlowsheetPage flowsheet = new ControlFlowsheetPage(new ControlFlowsheetPage.Host() {
        @Override
        public int menu() {
            return menu.containerId;
        }

        @Override
        public boolean mayBuild() {
            return menu.player().mayBuild();
        }

        @Override
        public long nextSequence() {
            return ++requestSequence;
        }

        @Override
        public long revision() {
            return trendRevision;
        }

        @Override
        public void rebuild() {
            rebuildWidgets();
        }

        @Override
        public void browse() {
            ControlPanelScreen.this.browse();
        }

        @Override
        public ProgramUnits units() {
            return ControlPanelScreen.units();
        }

        @Override
        public List<UUID> recorded() {
            return plotted();
        }

        @Override
        public void record(List<UUID> readings) {
            sendTrends(readings);
        }

        @Override
        public void place(long sequence, String key, int x, int y) {
            ControlNetwork.place(menu.containerId, sequence, trendRevision, key, false, x, y);
        }

        @Override
        public void routeStream(long sequence, com.wormzjl.icheme.runtime.control.PlantSheet.Stream stream,
                                List<com.wormzjl.icheme.science.flowsheet.Flowsheet.Point> route,
                                @Nullable List<com.wormzjl.icheme.science.flowsheet.Flowsheet.Point> expectedRoute) {
            ControlNetwork.routeStream(menu.containerId, sequence, trendRevision, stream, route, expectedRoute);
        }

        @Override
        public void renameStream(long sequence, String key, String name) {
            ControlNetwork.renameStream(menu.containerId, sequence, trendRevision, key, name);
        }

        @Override
        public void consoleOpen(long sequence, String tile, String part, int unit) {
            // The console to return to, kept until the player leaves the pages it leads to (brief 14, 6.3).
            com.wormzjl.icheme.client.gui.control.ConsoleReturn.remember(menu.pos(), menu.panel());
            ControlNetwork.consoleOpen(menu.containerId, sequence, tile, part, unit);
        }

        @Override
        public void consoleController(long sequence, long host) {
            ControlNetwork.consoleController(menu.containerId, sequence, host);
        }

        @Override
        public void acknowledge(long sequence, @Nullable UUID alarm) {
            ControlNetwork.acknowledge(menu.containerId, sequence, alarm);
        }

        @Override
        public String[] reading(CompoundTag live) {
            if (!live.contains("value", Tag.TAG_DOUBLE)) return new String[]{"—", ""};
            var u = units();
            var dim = dimension(live.getString("unit"));
            return new String[]{ProgramUnits.number(u.display(live.getDouble("value"), dim)), u.symbol(dim)};
        }

        @Override
        public String text(String key, Object... args) {
            return tr(key, args);
        }
    });

    /** The wall's source settings. */
    private final ControlWallPage wallPage = new ControlWallPage(new ControlWallPage.Host() {
        @Override
        public boolean mayBuild() {
            return menu.player().mayBuild();
        }

        @Override
        public long nextSequence() {
            return ++requestSequence;
        }

        @Override
        public UUID wall() {
            return menu.panel();
        }

        @Override
        public void link(long sequence, UUID target, long revision, boolean linked) {
            ControlNetwork.linkWall(menu.containerId, sequence, target, revision, linked);
        }

        @Override
        public void page(int index) {
            requestedDevicePage = index;
            browse();
        }
    });

    private record LoopSubmission(UUID target, long generation) {}
    private record ConverterSubmission(long target, ConverterUnit.Mode mode, long generation, Set<String> fields) {}
    /** The page's help tour (batch 2026-11-12-tutorial-system, P6), opened by the ? key at the title row's right; none before the first view. */
    private final com.wormzjl.icheme.client.gui.tutorial.TourHost tour = new com.wormzjl.icheme.client.gui.tutorial.TourHost(
            this::tourPage, this::anchor);

    /** Whether a console shows one of its own pages under its tabs: neither a controller's own pages nor a unit's page (brief 16: its tour). */
    private boolean consolePage() {
        return menu.dcs() && !menu.wallSettings() && !dcsForm() && !dcsUnit();
    }

    private @Nullable String tourPage() {
        if (menu.wallSettings()) return ScreenTours.WALL;
        if (consolePage()) return ScreenTours.CONSOLE;
        return tourReady() ? ScreenTours.control(page) : null;
    }

    /** Whether the page shows what its tour points at: a loop's pages a selected controller, a column's its view, a converter's its tag. */
    private boolean tourReady() {
        return switch (page) {
            case "controllers" -> true;
            case "column" -> operation != null;
            case "converter" -> converterTag() != null;
            case "program" -> selected() != null;
            default -> draft() != null;
        };
    }

    /** A tour's anchor on the screen: the title, the list key, Close or Apply, else a door row's widget or group (ScreenTours.controlFrame). */
    private com.wormzjl.icheme.client.gui.common.kit.Rect anchor(String key, boolean reveal) {
        if (page.equals("program")) {
            var rect = program.tourAnchor(key);
            return rect == null ? null : rect.moved(leftPos, topPos);
        }
        if (page.equals("column") && key.equals("start")) {
            var selector = OperationColumn.dcsSelectorSlot(door.columns());
            return selector == null ? null : TourAnchors.reveal(door.view(), selector, reveal).moved(leftPos, topPos);
        }
        if (menu.wallSettings()) {
            if (door.columns().isEmpty()) return null;
            if (key.equals("wall:link")) return revealConsoleRow(ScreenTours.wallLink(door.column()), reveal);
            var rect = ScreenTours.wall(imageWidth, title.getString(), GuiCanvas.measure(font), door.view().viewport()).get(key);
            return rect == null ? null : rect.moved(leftPos, topPos);
        }
        if (consolePage()) {
            if (this.frame == null) return null;
            if (key.equals("trend_plot") && tab == DcsView.Tab.TRENDS && !picking && !door.columns().isEmpty())
                return revealConsoleRow(ScreenTours.trendPlot(door.column()), reveal);
            boolean sheet = sheetPage();
            var places = ScreenTours.console(this.frame.tabs(), sheet ? sheetBox() : null,
                    sheet && sheetPanel() ? com.wormzjl.icheme.client.gui.control.PlantGlass.panelArea(sheetBox()) : null);
            return com.wormzjl.icheme.client.gui.tutorial.TourHost.resolve(places.get(key), door, key, reveal, ControlPanelScreen::tr, leftPos, topPos);
        }
        var frame = ScreenTours.controlFrame(layout, title.getString(), GuiCanvas.measure(font));
        if (key.equals("page") && !door.columns().isEmpty())
            return com.wormzjl.icheme.client.gui.common.TourAnchors.reveal(door.view(), ScreenTours.page(door.columns()), reveal).moved(leftPos, topPos);
        return com.wormzjl.icheme.client.gui.tutorial.TourHost.resolve(frame.get(key), door, key, reveal, ControlPanelScreen::tr, leftPos, topPos);
    }

    private @Nullable Rect revealConsoleRow(@Nullable Rect rect, boolean reveal) {
        return rect == null ? null : TourAnchors.reveal(door.view(), rect, reveal).moved(leftPos, topPos);
    }

    private static final class Draft {
        /** The target as a faceplate's Hold at shows it, in the client's unit, while the player edits it there; else null. */
        String hold;
        String name, target;
        boolean enabled, dirty;
        UUID sensor;
        long output, revision, generation, lastRequest;
        String reply = "";
        CompoundTag chosenInput;
        Sensor.Unit unit;
        ControlSettings.Action action;
        /** A switched-off loop's held output (brief 15), as the server last sent it or the player last set it; else null. */
        ControlSettings.Hand hand;
        /** The Output entry as the player types it, in the client's unit; else null (it follows the held value). */
        String out;
        /**
         * Whether the player set the held output in this edit (a typed Output, a state position, Release). Only then is {@code
         * hand} sent; every other edit of a loop in Hand goes with {@code holdOutput} and the server keeps the output (submit).
         */
        boolean handSet;

        Draft(ControlSettings s, long revision) {
            name = s.name();
            target = Double.toString(s.target());
            enabled = s.enabled();
            sensor = s.sensor();
            output = s.output();
            unit = s.unit();
            action = s.action();
            hand = s.hand();
            this.revision = revision;
        }

        void changed() {
            generation++;
            dirty = true;
        }

        ControlSettings settings() {
            return new ControlSettings(
                    name, enabled, sensor, output, unit, Double.parseDouble(target), action, enabled || output == 0 || !handSet ? null : hand);
        }
    }

    public ControlPanelScreen(ControlPanelMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = menu.dcs() ? 464 : 246;
        imageHeight = 390;
        inventoryLabelY = 1000;
        if (menu.wallSettings()) {
            tab = DcsView.Tab.WALL;
            return;
        }
        var remote = menu.remoteDisplay();
        if (remote != null) {
            tab = remote.tab() == DcsView.Tab.WALL ? DcsView.Tab.FLOWSHEET : remote.tab();
            kind = sentKind = remote.kind().ordinal();
            find = sentFind = remote.find();
            requestedTagPage = remote.page();
            span = remote.span();
            picking = remote.picking();
            restoredTrend = remote.trend();
            restoredFirstTag = remote.firstTag();
            flowsheet.restoreDisplay(remote.frame(), remote.pickKind().isEmpty() ? null
                    : new PlantOverlay.Pick(remote.pickKind(), remote.pickKey(), remote.pickSlot()));
            return;
        }
        // A local console opens at this player's last tab, zoom and pick.
        var kept = menu.dcs() ? com.wormzjl.icheme.client.gui.control.ConsoleViews.kept(menu.panel()) : null;
        if (kept != null) {
            try {
                tab = DcsView.Tab.valueOf(kept.tab());
                if (tab == DcsView.Tab.WALL) tab = DcsView.Tab.FLOWSHEET;
            } catch (IllegalArgumentException unknown) {
                tab = DcsView.Tab.FLOWSHEET;
            }
            flowsheet.restore(kept);
            tellKept = tab != DcsView.Tab.FLOWSHEET;
        }
    }

    /** Set while a kept tab has not yet been told to the server. */
    private boolean tellKept;
    private DcsDisplay sentDisplay;
    private UUID restoredTrend;
    private int restoredFirstTag;

    @Override
    public void removed() {
        super.removed();
        if (menu.localDcs()) com.wormzjl.icheme.client.gui.control.ConsoleViews.keep(menu.panel(), flowsheet.keep(tab.name()));
    }

    /**
     * Whether this screen keeps the console to return to (brief 14, 6.3): a built-in controller's page (its cell no control box), or
     * the console itself while its Open page waits for the server.
     */
    @Override
    public boolean keepsConsoleReturn() {
        if (menu.dcs()) return menu.panel().equals(com.wormzjl.icheme.client.gui.control.ConsoleReturn.panel());
        return hostedPage();
    }

    /** A built-in controller's page: its cell holds no control box (the client's menu has no host). */
    private boolean hostedPage() {
        return minecraft != null && minecraft.level != null
                && !(minecraft.level.getBlockEntity(menu.pos()) instanceof com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity);
    }

    private static Skin skin() {
        return ClientConfig.skin();
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gui.icheme." + key, args).getString();
    }

    // A DCS's column page (W6.2): the columns its bus reaches, the one chosen, its Operation view and its entries' drafts.
    private List<CompoundTag> columns = List.of();
    private long column;
    private OperationView operation;
    private final Map<Long, ColumnEditor> columnEditors = new HashMap<>();
    private final SequencedMap<Long, ColumnSubmission> submittedColumns = new LinkedHashMap<>();
    private long columnSequence;

    private static final class ColumnEditor {
        final Map<String, String> drafts = new HashMap<>();
        OperationView view;
        long replySequence;
        String reply = "";
    }

    private record ColumnSubmission(long host, ColumnCommands.Action action, Map<String, String> drafts) {}

    private ColumnEditor columnEditor(long host) {
        return columnEditors.computeIfAbsent(host, ignored -> new ColumnEditor());
    }

    private RotarySwitch.State columnSwitch() {
        boolean waiting = false;
        for (var submitted : submittedColumns.reversed().values()) {
            if (submitted.host() != column) continue;
            waiting = true;
            if (submitted.action() != ColumnCommands.Action.APPLY)
                return new RotarySwitch.State(submitted.action() == ColumnCommands.Action.START, true);
        }
        return new RotarySwitch.State(operation != null && operation.running(), waiting);
    }

    private void sendColumn(ColumnCommands.Action action, List<Double> values) {
        var editor = columnEditor(column);
        if (submittedColumns.size() >= ColumnCommands.MAX_PENDING) {
            editor.reply = ColumnCommands.BUSY;
            return;
        }
        var savedDrafts = action == ColumnCommands.Action.APPLY ? Map.copyOf(editor.drafts) : Map.<String, String>of();
        var command = new ColumnCommands.Command(column, action, values);
        long request = ++columnSequence;
        editor.reply = "";
        submittedColumns.put(request, new ColumnSubmission(column, action, savedDrafts));
        ControlNetwork.column(menu.containerId, request, command);
    }

    private void receiveColumns(CompoundTag snapshot) {
        if (snapshot.contains("operation")) {
            var editor = columnEditor(snapshot.getLong("column"));
            editor.view = AssemblyNetwork.decodeOperation(snapshot.getByteArray("operation"));
        }
        for (var result : menu.takeColumnReplies()) {
            var submitted = submittedColumns.get(result.sequence());
            if (submitted == null || submitted.host() != result.host()) continue;
            submittedColumns.remove(result.sequence());
            var editor = columnEditor(result.host());
            boolean applied = ColumnCommands.APPLIED.equals(result.text());
            if (result.sequence() >= editor.replySequence) {
                editor.replySequence = result.sequence();
                editor.reply = applied ? "" : result.text();
            }
            if (!applied) continue;
            if (submitted.action() == ColumnCommands.Action.APPLY && editor.drafts.equals(submitted.drafts()))
                editor.drafts.clear();
        }
    }

    private String columnLabel() {
        return columns.stream().filter(c -> c.getLong("id") == column).map(c -> c.getString("label")).findFirst().orElse("");
    }

    /** The column page: the column's status, then its Operation door (Control and the set points), as its tab defines them. */
    private List<Column.Row> columnPage() {
        if (operation == null) return List.of(new Column.Group(columnLabel(), null, List.of(new Column.Paragraph(tr("control.waiting"), Palette.TEXT))));
        var status = OperationColumn.status(operation, ControlPanelScreen::tr, ClientConfig.informationDetail());
        boolean waiting = columnSwitch().waiting();
        String columnReply = columnEditor(column).reply;
        boolean note = waiting || !columnReply.isBlank();
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Group(columnLabel(), status.hint(),
                List.of(new Column.Paragraph(GuiCanvas.measure(font).cut(waiting ? tr("control.pending") : !columnReply.isBlank() ? columnReply : status.text(), 100),
                                note ? Palette.TEXT : status.palette(), !columnReply.isBlank() ? columnReply : status.hint()))));
        rows.add(OperationColumn.controlGroup(ControlPanelScreen::tr));
        rows.addAll(OperationColumn.rows(new OperationColumn.Input(operation, waiting, ClientConfig.operationUnits()), ControlPanelScreen::tr));
        return rows;
    }

    // A DCS's converter page (batch 2026-11-12-fluid-conversion, W4/W5): the converters its bus reaches, the one chosen and
    // its entries' drafts. Mode presses and complete Apply forms are separate commands.
    private List<CompoundTag> converters = List.of();
    private long converter;
    private final Map<Long, ConverterEditor> converterEditors = new HashMap<>();

    private static final class ConverterEditor {
        final Map<String, String> drafts = new HashMap<>();
        long generation, lastForm;
        String reply = "";
    }

    private ConverterEditor converterEditor(long host) {
        return converterEditors.computeIfAbsent(host, ignored -> new ConverterEditor());
    }

    private boolean converterPending() {
        return submittedConverters.values().stream().anyMatch(request -> request.target() == converter);
    }

    private ConverterUnit.Mode converterMode(CompoundTag view) {
        for (var request : submittedConverters.reversed().values())
            if (request.target() == converter && request.mode() != null) return request.mode();
        return ConverterUnit.Mode.valueOf(view.getString("mode"));
    }

    private void sendConverter(ConverterCommands.Command command, Set<String> fields) {
        var editor = converterEditor(command.host());
        long request = ++requestSequence;
        if (command.action() != ConverterCommands.Action.SET_MODE) editor.lastForm = request;
        editor.reply = "";
        submittedConverters.put(request, new ConverterSubmission(
                command.host(), command.mode(), editor.generation, Set.copyOf(fields)));
        ControlNetwork.converter(menu.containerId, request, command);
    }

    private CompoundTag converterTag() {
        return converters.stream().filter(c -> c.getLong("id") == converter).findFirst().orElse(null);
    }

    /** A converter's draft values as shown, from its published settings: the rate in L per the player's time basis, the deadband and thresholds in %. */
    private static Map<String, String> converterValues(CompoundTag c) {
        var out = new HashMap<String, String>();
        out.put("converterRate", ProcessUi.number(ClientConfig.flowTime().display(c.getDouble("rate"))));
        out.put("converterDeadband", ProcessUi.number(100 * c.getDouble("deadband")));
        var t = c.getList("thresholds", 6);
        for (int i = 0; i < ConverterDoor.THRESHOLDS.size(); i++) {
            double v = i < t.size() ? t.getDouble(i) : -1;
            out.put(ConverterDoor.THRESHOLDS.get(i), v < 0 ? "" : ProcessUi.number(100 * v));
        }
        return out;
    }

    /** The converter page: its status (or the console's answer), then the converter's own groups as its page shows them. */
    private List<Column.Row> converterPage() {
        var c = converterTag();
        if (c == null) return List.of(new Column.Paragraph(tr("control.waiting"), Palette.TEXT));
        var words = new ArrayList<String>();
        if (!c.getString("status").isEmpty()) words.add(c.getString("status").replace('_', ' '));
        for (var a : c.getList("alarms", 8)) words.add(tr("control.alarm." + a.getAsString().toLowerCase(Locale.ROOT)));
        boolean alarm = !c.getList("alarms", 8).isEmpty();
        var rows = new ArrayList<Column.Row>();
        var editor = converterEditor(converter);
        boolean pending = converterPending() || c.getBoolean("pending");
        String reply = editor.reply;
        rows.add(new Column.Group(c.getString("label"), null, List.of(new Column.Paragraph(pending ? tr("control.pending") : !reply.isBlank() ? reply : String.join(" / ", words),
                alarm && reply.isBlank() && !pending ? Palette.RED : Palette.TEXT, null))));
        var flow = ClientConfig.flowTime();
        java.util.function.DoubleFunction<String> shown = v -> ProcessUi.number(flow.display(v));
        double forge = c.getDouble("forge"), fill = c.getDouble("icheme");
        var t = c.getList("thresholds", 6);
        var thresholds = new ArrayList<String>();
        for (int i = 0; i < ConverterDoor.THRESHOLDS.size(); i++) thresholds.add(i < t.size() && t.getDouble(i) >= 0 ? ProcessUi.number(100 * t.getDouble(i)) : "—");
        String rule = c.getString("rule");
        var in = new ConverterDoor.Input(menu.player().mayBuild(), ConverterDoor.Mode.valueOf(converterMode(c).name()), flow.unit("L"), shown.apply(c.getDouble("rated")), shown.apply(c.getDouble("rate")),
                ProcessUi.number(100 * c.getDouble("deadband")), thresholds,
                new ConverterDoor.Tank(forge, ProcessUi.number(100 * forge), tr("fluid.converter_tank.forge_amount", ProcessUi.number(c.getLong("stored")), ProcessUi.number(c.getLong("capacity")))),
                c.getString("fluid").isEmpty() ? null : c.getString("fluid"),
                new ConverterDoor.Tank(fill < 0 ? Double.NaN : fill, fill < 0 ? "—" : ProcessUi.number(100 * fill), c.getBoolean("closed") ? tr("control.converter.closed") : tr("control.converter.open")),
                rule.isEmpty() ? null : rule, false, List.of(), shown.apply(c.getDouble("booked")), c.getString("direction").toLowerCase(Locale.ROOT));
        rows.addAll(ConverterDoor.rows(in, (key, args) -> tr("fluid." + key, args)));
        return rows;
    }

    private CompoundTag selected() {
        return controllers.stream()
                .filter(c -> c.getUUID("id").equals(selected))
                .findFirst()
                .orElse(null);
    }

    private Draft draft() {
        return drafts.get(selected);
    }

    private static List<CompoundTag> tags(CompoundTag t, String key) {
        return t == null
                ? List.of()
                : t.getList(key, 10).stream().map(x -> (CompoundTag) x).toList();
    }

    private CompoundTag input() {
        var d = draft();
        if (d == null || d.sensor == null) return null;
        var reading = tags(selected(), "inputs").stream().filter(t -> t.getUUID("id").equals(d.sensor)).findFirst().orElse(null);
        if (reading != null) d.chosenInput = reading;
        return d.chosenInput != null && d.chosenInput.getUUID("id").equals(d.sensor) ? d.chosenInput : null;
    }

    private static String symbol(String unit) {
        try {
            return switch (Sensor.Unit.valueOf(unit)) {
                case ABSOLUTE_PASCAL -> "Pa(a)";
                case KELVIN -> "K";
                case KILOGRAM_PER_SECOND -> "kg/s";
                case CUBIC_METRE_PER_SECOND -> "m³/s";
                case METRE -> "m";
                case HEIGHT_PERCENT -> "%";
                case REVOLUTIONS_PER_MINUTE -> "rpm";
                case STATE -> "";
                // A pollution index is dimensionless (WP10).
                case INDEX -> "";
                // A power, in SI as every reading here and its target entry (control system, brief 2).
                case WATT -> "W";
                case FRACTION -> "";
            };
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private List<Column.Row> right() {
        if (page.equals("column")) return columnPage();
        if (page.equals("converter")) return converterPage();
        var row = selected();
        var d = draft();
        if (row == null || d == null)
            return List.of(new Column.Paragraph(tr("control.waiting"), Palette.TEXT));
        if (page.equals("input"))
            return withNavigation(
                    ControlColumns.choices(
                            tr("control.input"),
                            tags(row, "inputs").stream()
                                    .map(
                                            t ->
                                                    new ControlColumns.Choice(
                                                            "sensor:" + t.getUUID("id"),
                                                            t.getString("label"),
                                                            Objects.equals(
                                                                    d.sensor, t.getUUID("id")),
                                                            sensorHint(t)))
                                    .toList(),
                            ControlPanelScreen::tr),
                    row.getInt("inputPage"),
                    requestedDevicePage,
                    row.getInt("inputPages"),
                    "devices");
        if (page.equals("output"))
            return withNavigation(
                    ControlColumns.choices(
                            tr("control.output"),
                            tags(row, "outputs").stream()
                                    // A device's own controller acts on its own handles only (brief 7).
                                    .filter(t -> row.getLong("host") == 0 || t.getLong("id") == row.getLong("host"))
                                    .map(
                                            t ->
                                                    new ControlColumns.Choice(
                                                            "device:" + t.getLong("id"),
                                                            t.getString("label"),
                                                            d.output == t.getLong("id")))
                                    .toList(),
                            ControlPanelScreen::tr),
                    row.getInt("outputPage"),
                    requestedDevicePage,
                    row.getInt("outputPages"),
                    "devices");
        var input = input();
        String primary = input == null ? symbol(d.unit.name()) : symbol(input.getString("unit")),
                secondary = input == null ? "" : symbol(input.getString("secondUnit"));
        boolean second = input != null && input.getString("secondUnit").equals(d.unit.name());
        String value =
                input == null
                        ? "—"
                        : input.getString("quality").equals("AVAILABLE")
                                ? String.format(
                                        Locale.ROOT,
                                        "%.4g",
                                        input.getDouble(second ? "secondary" : "value"))
                                : "—";
        String output =
                tags(row, "outputs").stream()
                        .filter(t -> t.getLong("id") == d.output)
                        .map(t -> t.getString("label"))
                        .findFirst()
                        .orElse(tr(d.output == 0 ? "control.none" : "control.disconnected"));
        String state =
                loopPending(selected)
                        ? tr("control.pending")
                        : !d.reply.isBlank() ? d.reply : row.getString("status");
        if (state.isBlank()) state = tr("control.waiting");
        // A device's own controller says who holds its handles: Hand, Auto or Remote (brief 7).
        var mode = mode(row);
        if (mode != null) state = mode + ". " + state;
        var variable =
                input == null
                        ? ControlColumns.Variable.UNKNOWN
                        : ControlColumns.Variable.valueOf(input.getString("kind"));
        var loop = new ArrayList<Column.Row>(pageKeys(row));
        loop.addAll(ControlColumns.loop(
                new ControlColumns.View(
                        d.enabled,
                        primary,
                        secondary,
                        second,
                        input == null
                                ? d.sensor != null ? tr("control.disconnected") : tr("control.none")
                                : input.getString("label"),
                        value,
                        output,
                        state,
                        d.action == ControlSettings.Action.OUTLET,
                        variable,
                        row.getBoolean("across"),
                        row.getBoolean("lacking")),
                sensorHint(input),
                menu.player().mayBuild(),
                selected.toString(),
                manual(d, row),
                ControlPanelScreen::tr));
        return loop;
    }

    /** The simple form's page keys (brief 5), with the drop to the form pending or refused; a device's own controller's tabs (brief 7). */
    private List<Column.Row> pageKeys(CompoundTag row) {
        return com.wormzjl.icheme.client.gui.control.ProgramPage.simpleKeys(row.getLong("host") != 0, ControlProgramPage.runs(row), program.simpleNote(),
                program.simpleNoteRefused(), ControlPanelScreen::tr);
    }

    /** A device's own controller's Overview tab (brief 7): the server opens the device's page again. */
    private void overview() {
        var row = selected();
        if (row != null && row.getLong("host") != 0) ControlNetwork.openHost(menu.containerId, row.getLong("host"), true);
    }

    /**
     * The mode word of a device's own controller (brief 7): its host's handles' modes as the view lists them, HAND, AUTO or
     * REMOTE; null for a box.
     */
    private String mode(CompoundTag row) {
        long host = row.getLong("host");
        if (host == 0) return null;
        var modes = new ArrayList<String>();
        for (var t : tags(row, "outputs"))
            if (t.getLong("id") == host)
                for (var h : t.getList("handles", 10)) modes.add(((CompoundTag) h).getString("mode"));
        return tr("control.mode." + com.wormzjl.icheme.client.gui.control.ProgramPage.mode(modes));
    }

    private static String sensorHint(CompoundTag input) {
        boolean located = input != null && input.contains("position", 4);
        var p =
                located
                        ? net.minecraft.core.BlockPos.of(input.getLong("position"))
                        : net.minecraft.core.BlockPos.ZERO;
        return ControlColumns.sensorHint(
                new ControlColumns.SensorLocation(
                        located,
                        input != null && input.getBoolean("mountLocated"),
                        p.getX(),
                        p.getY(),
                        p.getZ(),
                        input == null ? 0 : input.getLong("equipment")),
                ControlPanelScreen::tr);
    }

    private static List<Column.Row> withNavigation(
            List<Column.Row> rows, int page, int requested, int pages, String key) {
        var out = new ArrayList<>(rows);
        out.addAll(ControlColumns.navigation(page, requested, pages, key, ControlPanelScreen::tr));
        return out;
    }

    private List<Column.Row> controllerRows() {
        return withNavigation(
                ControlColumns.controllers(
                        controllers.stream()
                                .map(
                                        t -> {
                                            var id = t.getUUID("id");
                                            String name =
                                                    t.getCompound("settings").getString("name");
                                            return new ControlColumns.Choice(
                                                    "controller:" + id,
                                                    name.isBlank()
                                                            ? t.getString("controllerId")
                                                            : name,
                                                    id.equals(selected));
                                        })
                                .toList(),
                        ControlPanelScreen::tr),
                controllerPage,
                requestedControllerPage,
                controllerPages,
                "controllers");
    }

    /** The alarms group: last in the controller list on a DCS, last in the loop page on a controller box. */
    private List<Column.Row> alarmRows() {
        return ControlColumns.alarms(
                alarms.stream().map(t -> new ControlColumns.Alarm(t.getString("label"), t.getString("alarm"), t.contains("panel") ? null : sensorHint(t),
                        t.contains("panel") ? t.getString("text") : null, t.getBoolean("acknowledged"))).toList(),
                ControlPanelScreen::tr);
    }

    private List<List<Column.Row>> rows() {
        var r = right();
        if (!menu.dcs()) {
            if (!page.equals("loop")) return List.of(r);
            var all = new ArrayList<>(r);
            all.addAll(alarmRows());
            return List.of(all);
        }
        return dcsRows();
    }

    /** Whether a console shows a controller's own pages (Open on a faceplate). */
    private boolean dcsForm() {
        return menu.dcs() && tab == DcsView.Tab.FLOWSHEET && open;
    }

    /** Whether a console shows a column's or a converter's page (Open page on the Flowsheet page's panel). */
    private boolean dcsUnit() {
        return menu.dcs() && tab == DcsView.Tab.FLOWSHEET && (page.equals("column") || page.equals("converter"));
    }

    /** Whether a console shows its plant sheet: the Flowsheet tab, neither a controller's own pages nor a unit's page. */
    private boolean sheetPage() {
        return menu.dcs() && tab == DcsView.Tab.FLOWSHEET && !open && !dcsUnit();
    }

    /** The Flowsheet page's panel data from the last view. */
    private ControlFlowsheetPage.Data sheetData() {
        return sheetData(faces());
    }

    private ControlFlowsheetPage.Data sheetData(List<DcsColumns.Face> faces) {
        return new ControlFlowsheetPage.Data(faces, alarms, recordedList, columns, converters);
    }

    /** The canvas inside the Flowsheet page's glass, as the well will give it. */
    private Rect sheetBox() {
        return com.wormzjl.icheme.client.gui.control.PlantGlass.sheet(frame);
    }

    /** Whether the Flowsheet page's panel shows: always in a wide window, else while something is picked. */
    private boolean sheetPanel() {
        return flowsheet.panel(width);
    }

    /** A console's page under its tab (brief 10): one row list an area of {@link #areas}. */
    private List<List<Column.Row>> dcsRows() {
        var m = GuiCanvas.measure(font);
        return switch (tab) {
            // The Flowsheet page (brief 13): the panel's rows over the glass; a controller's own pages (Open) and a column's or a
            // converter's page (Open page) across the page, each with its key back.
            case FLOWSHEET -> {
                var rows = new ArrayList<Column.Row>();
                if (open) {
                    rows.add(DcsColumns.back(T));
                    rows.addAll(right());
                } else if (dcsUnit()) {
                    rows.add(new Column.Buttons(List.of(new Column.Button("equipment:back", tr("control.dcs.back"), true, tr("control.dcs.equipment.back.hint")))));
                    rows.addAll(page.equals("column") ? columnPage() : converterPage());
                } else if (sheetPanel()) rows.addAll(flowsheet.rows(sheetData(), width < ControlFlowsheetPage.WIDE, m, T));
                yield List.of(rows);
            }
            case TAGS -> {
                int width = frame.wide().w();
                var shown = tagPage(m);
                table = shown.table();
                yield List.of(DcsColumns.tags(shown.view(), table, width, m, T));
            }
            case TRENDS -> {
                int width = frame.wide().w();
                if (picking && menu.player().mayBuild()) {
                    var shown = tagPage(m);
                    table = shown.table();
                    yield List.of(DcsColumns.picker(shown.view(), table, width, m, T));
                }
                trendTable = trendTable(trendCursor, m);
                boolean answered = !trendReply.isBlank() && submittedTrends.isEmpty();
                String status = !submittedTrends.isEmpty() ? tr("control.pending") : answered ? trendReply
                        : DcsColumns.trendStatus(plotted().size(), span.ordinal(), T);
                yield List.of(DcsColumns.trends(status, answered ? Palette.WARN : Palette.MUTED, span.ordinal(), plotted().size(),
                        selectedTrend >= 0 && selectedTrend < plotted().size(), menu.player().mayBuild(), trendTable,
                        DcsColumns.plotHeight(frame.height()), width, m, T));
            }
            case WALL -> List.of(wallPage.rows(frame.wide().w(), m, T));
        };
    }

    /** The areas of a console's page: the Flowsheet page's panel over its glass, else one across. */
    private List<Rect> areas() {
        return List.of(sheetPage() ? com.wormzjl.icheme.client.gui.control.PlantGlass.panelArea(sheetBox()) : frame.wide());
    }

    /** The door's scroll bar: the panel's on the plant sheet, else the frame's. */
    private int bar() {
        return sheetPage() ? com.wormzjl.icheme.client.gui.control.PlantGlass.panelBar(sheetBox()) : frame.bar();
    }

    private static ProgramUnits units() {
        return new ProgramUnits(ClientConfig.temperature(), ClientConfig.pressure(), ClientConfig.flowTime());
    }

    /** A reading's unit as a control signal's dimension, for the client's units. */
    private static Dimension dimension(String unit) {
        try {
            return switch (Sensor.Unit.valueOf(unit)) {
                case ABSOLUTE_PASCAL -> Dimension.PRESSURE;
                case KELVIN -> Dimension.TEMPERATURE;
                case KILOGRAM_PER_SECOND -> Dimension.MASS_FLOW;
                case CUBIC_METRE_PER_SECOND -> Dimension.VOLUME_FLOW;
                case METRE -> Dimension.LEVEL;
                case HEIGHT_PERCENT -> Dimension.LEVEL_SHARE;
                case REVOLUTIONS_PER_MINUTE -> Dimension.SPEED;
                case WATT -> Dimension.POWER;
                case FRACTION -> Dimension.FRACTION;
                case STATE -> Dimension.STATE;
                case INDEX -> Dimension.NUMBER;
            };
        } catch (IllegalArgumentException e) {
            return Dimension.NUMBER;
        }
    }

    private static Dimension dimensionNamed(String name) {
        try {
            return Dimension.valueOf(name);
        } catch (IllegalArgumentException e) {
            return Dimension.NUMBER;
        }
    }

    /** A signal's value as a faceplate shows it: in the client's unit, a state as On or Off. */
    private static String shown(double si, Dimension d, ProgramUnits u) {
        return d == Dimension.STATE ? tr(si != 0 ? "control.on" : "control.off") : ProgramUnits.number(u.display(si, d));
    }

    /** A draft's target as Hold at shows it: in the client's unit. */
    private static String holdText(Draft d) {
        try {
            return ProgramUnits.number(units().display(Double.parseDouble(d.target), dimension(d.unit.name())));
        } catch (NumberFormatException e) {
            return d.target;
        }
    }

    /** The controller a selector acts on: a Hand position's ({@code out1:<id>}, brief 15), else the selected one. */
    private UUID selectorLoop(Column.Selector spec) {
        return spec.key().startsWith("out1:") ? UUID.fromString(spec.key().substring(5)) : selected;
    }

    /** The listed row of controller {@code id}; else null. */
    private @Nullable CompoundTag row(UUID id) {
        for (var t : controllers) if (t.getUUID("id").equals(id)) return t;
        return null;
    }

    /** The handle kind a loop's manual output sets (brief 15): its held value's, else the handle its output resolves to; else null. */
    private static ControlOutput.@Nullable Kind handKind(Draft d, @Nullable CompoundTag row) {
        if (d.hand != null) return d.hand.kind();
        // A drafted output other than the one the row resolves: its handle is not known yet.
        if (row == null || d.output == 0 || row.getCompound("settings").getLong("output") != d.output) return null;
        try {
            return ControlOutput.Kind.valueOf(row.getString("handle"));
        } catch (IllegalArgumentException none) {
            return null;
        }
    }

    /** The output where it stands, as the faceplate's Output meter shows it in SI; else NaN (not known: a box's own page). */
    private static double standing(@Nullable CompoundTag row) {
        if (row == null || !row.getCompound("face").contains("output")) return Double.NaN;
        return row.getCompound("face").getCompound("output").getDouble("value");
    }

    /** A hand value as the Output entry shows it: in the client's unit, a closed reflux as ∞. */
    private static String handText(ControlSettings.Hand hand) {
        return hand.value() == Double.POSITIVE_INFINITY ? "∞" : ProgramUnits.number(units().display(hand.value(), hand.kind().dimension()));
    }

    /** The Output entry's text: as typed, else the held value, else the output where it stands, else empty. */
    private static String outText(Draft d, @Nullable CompoundTag row) {
        if (d.out != null) return d.out;
        if (d.hand != null) return handText(d.hand);
        var kind = handKind(d, row);
        double at = standing(row);
        if (kind == null || Double.isNaN(at)) return "";
        return at == Double.POSITIVE_INFINITY ? "∞" : ProgramUnits.number(units().display(at, kind.dimension()));
    }

    /**
     * A loop's manual output in Hand (brief 15) for its faceplate and its own page: its handle's unit, a state handle's two
     * positions and the one it holds (else stands at), and whether a hand value is held (as the server last sent it); null where
     * no handle is known.
     */
    private static ControlColumns.@Nullable Manual manual(Draft d, @Nullable CompoundTag row) {
        var kind = handKind(d, row);
        if (kind == null) return null;
        double at = d.hand != null ? d.hand.value() : standing(row);
        boolean held = row != null && row.getCompound("settings").contains("hand");
        return new ControlColumns.Manual(units().symbol(kind.dimension()), ControlColumns.positions(kind.name(), ControlPanelScreen::tr),
                !Double.isNaN(at) && at != 0 ? 1 : 0, held);
    }

    /**
     * The Loops page's faceplates, from the listed rows' {@code face} and the drafts: a program's entry and push; a loop's
     * reading, Hold at's unit, its switch as drafted, its meters in the client's units; the status as the box form shows it
     * (Pending while an edit waits, the answer of a refused one, else the controller's).
     */
    private List<DcsColumns.Face> faces() {
        var u = units();
        var out = new ArrayList<DcsColumns.Face>();
        for (var t : controllers) {
            var id = t.getUUID("id");
            var d = drafts.get(id);
            if (d == null) continue;
            String tag = t.getString("controllerId"), name = t.getCompound("settings").getString("name");
            if (name.isBlank()) name = tag;
            boolean pending = loopPending(id);
            String status = pending ? tr("control.pending") : !d.reply.isBlank() ? d.reply : t.getString("status");
            if (status.isBlank()) status = tr("control.waiting");
            int tone = DcsColumns.tone(status, pending);
            var face = t.getCompound("face");
            if (t.getBoolean("holdsProgram")) {
                var entry = face.contains("entry") ? face.getCompound("entry") : null;
                var dim = entry == null ? Dimension.NUMBER : dimensionNamed(entry.getString("dimension"));
                out.add(new DcsColumns.Program(id.toString(), name, tag, entry == null ? null : entry.getString("name"),
                        entry == null ? "" : shown(entry.getDouble("value"), dim, u), entry == null ? "" : u.symbol(dim),
                        face.contains("push") ? face.getCompound("push").getString("id") : null, status, tone));
                continue;
            }
            var unit = dimension(d.unit.name());
            var reads = face.contains("reads") ? face.getCompound("reads") : null;
            String reading = reads != null && !reads.getString("label").isBlank() ? reads.getString("label")
                    : tr(d.sensor == null ? "control.none" : "control.disconnected");
            String value = "—";
            if (reads != null && reads.getString("quality").equals("AVAILABLE")) {
                boolean second = reads.getString("secondUnit").equals(d.unit.name()) && reads.contains("secondary");
                value = shown(reads.getDouble(second ? "secondary" : "value"), unit, u);
            }
            var output = face.contains("output") ? face.getCompound("output") : null;
            var outDim = output == null ? null : dimensionNamed(output.getString("dimension"));
            out.add(new DcsColumns.Loop(id.toString(), name, tag, reading, null, u.symbol(unit), d.enabled, value,
                    output == null ? "—" : shown(output.getDouble("value"), outDim, u), outDim == null ? "" : u.symbol(outDim), status, tone,
                    manual(d, t)));
        }
        return out;
    }

    /** The readings the Trends page plots: those last sent while their edit waits, else the view's. */
    private List<UUID> plotted() {
        if (trendDraft != null) return trendDraft;
        var out = new ArrayList<UUID>();
        for (var r : tab == DcsView.Tab.FLOWSHEET ? recordedList : tags(trendView, "readings")) if (r.hasUUID("instance")) out.add(r.getUUID("instance"));
        return out;
    }

    /** The Trends table at point {@code cursor}, the page's width. */
    private DcsColumns.Table trendTable(int cursor, com.wormzjl.icheme.client.gui.common.kit.Measure m) {
        return DcsColumns.trendTable(pens(), cursor, tr(menu.player().mayBuild() ? "control.dcs.trends.empty.editor" : "control.dcs.trends.empty.reader"),
                DcsColumns.tableWidth(frame.wide().w()), m, T);
    }

    /** The plotted readings in the client's units, made again only when a view or the units change (a point's text each). */
    private List<DcsColumns.Pen> pens() {
        var u = units();
        if (pensFor == trendView && u.equals(pensUnits)) return pens;
        var out = new ArrayList<DcsColumns.Pen>();
        var lines = new ArrayList<TrendPlot.Line>();
        for (var r : tags(trendView, "readings")) {
            var colours = DcsColumns.TREND_COLOURS;
            var line = TrendReadings.line(r, colours.get(lines.size() % colours.size()), u, T);
            lines.add(line);
            var dim = dimension(r.getString("unit"));
            boolean state = r.getString("kind").equals("ALARM"), has = r.contains("value", Tag.TAG_DOUBLE);
            java.util.function.DoubleFunction<String> text = v -> state ? tr(v != 0 ? "control.dcs.raised" : "control.dcs.clear")
                    : (ProgramUnits.number(u.display(v, dim)) + " " + u.symbol(dim)).strip();
            var at = new ArrayList<String>();
            for (float v : line.points()) at.add(Float.isNaN(v) ? null : text.apply(v));
            String least = !r.contains("least") ? "—" : state ? text.apply(r.getFloat("least")) : ProgramUnits.number(u.display(r.getFloat("least"), dim));
            String most = !r.contains("most") ? "—" : state ? text.apply(r.getFloat("most")) : ProgramUnits.number(u.display(r.getFloat("most"), dim));
            String on = r.getString("on");
            boolean gone = !r.contains("id");
            out.add(new DcsColumns.Pen(gone ? "—" : r.getString("id"), gone ? tr("control.dcs.trends.gone") : r.getString("name"),
                    has ? text.apply(r.getDouble("value")) : "—", DcsView.signal(r), at, least, most, on.isBlank() ? tr("control.dcs.pipe") : on));
        }
        pensFor = trendView;
        pensUnits = u;
        pens = List.copyOf(out);
        trendLines = List.copyOf(lines);
        return pens;
    }

    /** Sends the console's readings {@code readings} (brief 11): pending until the server's answer, further edits taken meanwhile. */
    private void sendTrends(List<UUID> readings) {
        if (!menu.player().mayBuild()) return;
        long request = ++requestSequence;
        submittedTrends.add(request);
        trendDraft = List.copyOf(readings);
        trendReply = "";
        ControlNetwork.trends(menu.containerId, request, trendRevision, readings);
    }

    /** What decides the Trends page's rows and widgets: the cursor left out. */
    private String trendShape() {
        if (frame == null) return "";
        return span + ":" + picking + ":" + plotted() + ":" + selectedTrend + ":" + submittedTrends.isEmpty() + ":" + trendReply + ":"
                + tags(trendView, "readings").size() + ":" + trendTable(-1, GuiCanvas.measure(font)).height();
    }

    /** The Tags table's height at the page's width: the page keys under it stand where it ends. */
    private int tagShape() {
        return frame == null ? 0 : tagPage(GuiCanvas.measure(font)).table().height();
    }

    /** What the Tags page's text and wrapping depend on besides the view's tags. */
    private record TagInputs(ProgramUnits units, int kind, int page, int requested, int pages, int count, int total, int silent,
                             Set<UUID> plotted, int width, Measure measure, net.minecraft.locale.Language language) {
    }

    /** The Tags page and its table as made from {@code tags} and {@code inputs}. */
    private record TagPage(List<CompoundTag> tags, TagInputs inputs, DcsColumns.Tags view, DcsColumns.Table table) {
    }

    /** The Tags page and its table at the page's width, made again only when a view or an input changes (each row's text and wrapping). */
    private TagPage tagPage(Measure m) {
        var inputs = new TagInputs(units(), kind, tagPage, requestedTagPage, tagPages, tagCount, tagTotal, tagSilent,
                picking && tab == DcsView.Tab.TRENDS ? Set.copyOf(plotted()) : Set.of(), DcsColumns.tableWidth(frame.wide().w()), m,
                net.minecraft.locale.Language.getInstance());
        var last = tagPageShown;
        if (last != null && last.tags() == tagList && last.inputs().equals(inputs)) return last;
        var view = tagView(inputs.units(), inputs.plotted());
        return tagPageShown = new TagPage(tagList, inputs, view, DcsColumns.table(view, inputs.width(), m, T));
    }

    /** The Tags page as the last view gave it, in the units {@code u}, the readings in {@code plotted} marked; the kind key as the player pressed it. */
    private DcsColumns.Tags tagView(ProgramUnits u, Set<UUID> plotted) {
        var list = new ArrayList<DcsColumns.Tag>();
        for (var t : tagList) {
            boolean has = t.contains("value", Tag.TAG_DOUBLE);
            var dim = dimension(t.getString("unit"));
            String now = !has ? "—" : t.getString("kind").equals("ALARM") ? tr(t.getDouble("value") != 0 ? "control.dcs.raised" : "control.dcs.clear")
                    : (ProgramUnits.number(u.display(t.getDouble("value"), dim)) + " " + u.symbol(dim)).strip();
            String quality = t.getString("quality");
            boolean read = has && !quality.isEmpty(), held = read && t.getBoolean("stale");
            quality = tr("control.dcs.quality." + (!read ? "unavailable" : held ? "held" : quality.toLowerCase(Locale.ROOT)));
            var readers = t.getList("readBy", Tag.TAG_STRING).stream().map(Tag::getAsString).toList();
            String on = t.getString("on");
            boolean plottedHere = t.hasUUID("instance") && plotted.contains(t.getUUID("instance"));
            list.add(new DcsColumns.Tag(t.getString("id"), t.getString("name"), now, quality, DcsView.signal(t), on.isBlank() ? tr("control.dcs.pipe") : on,
                    readers.isEmpty() ? "—" : String.join(", ", readers), plottedHere || held));
        }
        return new DcsColumns.Tags(list, kind, tagPage, requestedTagPage, tagPages, tagCount, tagTotal, tagSilent);
    }

    /** Tells the server the pages the screen shows: a console's tab, kind, find text and Tags page with them. */
    private void browse() {
        if (menu.dcs()) {
            sentKind = kind;
            sentFind = find;
            boolean sheet = tab == DcsView.Tab.FLOWSHEET;
            ControlNetwork.browse(menu.containerId, requestedControllerPage, requestedDevicePage, tab.ordinal(), kind, find, requestedTagPage, span.ordinal(), picking,
                    pickedReading(), sheet ? flowsheet.pickedTile() : "", sheet ? flowsheet.pickedSlot() : "",
                    sheet ? flowsheet.pickedStream() : "");
        }
        else ControlNetwork.browse(menu.containerId, requestedControllerPage, requestedDevicePage);
    }

    /** Publishes the page the operator sees. No process data is requested by this packet. */
    private void publishDisplay() {
        var pick = tab == DcsView.Tab.FLOWSHEET ? flowsheet.picked() : null;
        var plotted = plotted();
        var trend = tab == DcsView.Tab.TRENDS && selectedTrend >= 0 && selectedTrend < plotted.size()
                ? plotted.get(selectedTrend) : restoredTrend;
        int firstTag = 0;
        if ((tab == DcsView.Tab.TAGS || picking) && tagBox != null && table != null) {
            int top = door.view().viewport().y() - tagBox.y();
            if (top > 0)
                for (int y = top; y < Math.min(top + 32, tagBox.h()); y++) {
                    int row = table.entryAt(0, y);
                    if (row < 0) continue;
                    firstTag = row;
                    break;
                }
        }
        var units = units();
        var shown = new DcsDisplay(tab, DcsView.TagKind.of(kind), find, requestedTagPage, span, picking, trend,
                tab == DcsView.Tab.FLOWSHEET ? flowsheet.displayFrame() : null,
                pick == null ? "" : pick.kind(), pick == null ? "" : pick.key(), pick == null ? "" : pick.slot(),
                firstTag, units.temperature(), units.pressure(), units.time());
        if (shown.equals(sentDisplay)) return;
        sentDisplay = shown;
        ControlNetwork.display(menu.containerId, shown);
    }

    /** The Flowsheet page's picked instrument, whose trend the view carries where the console records it; else null. */
    private @org.jetbrains.annotations.Nullable UUID pickedReading() {
        var p = flowsheet.picked();
        if (tab != DcsView.Tab.FLOWSHEET || p == null || !p.kind().equals("instrument")) return null;
        try {
            return UUID.fromString(p.key());
        } catch (IllegalArgumentException notAReading) {
            return null;
        }
    }

    private boolean loopPending(UUID target) {
        return submittedLoops.values().stream().anyMatch(request -> request.target().equals(target));
    }

    private void receiveCommandResults() {
        for (var result : menu.commands().take()) {
            if (program.answer(result)) continue;
            if (flowsheet.answer(result.sequence(), result.text(), ColumnCommands.APPLIED.equals(result.text()), GuiCanvas.measure(font))) continue;
            if (wallPage.answer(result.sequence(), result.text())) continue;
            if (submittedTrends.remove(result.sequence())) {
                if (!ColumnCommands.APPLIED.equals(result.text())) trendReply = result.text();
                if (submittedTrends.isEmpty()) trendDraft = null;
                continue;
            }
            var pressed = submittedPresses.remove(result.sequence());
            if (pressed != null) {
                var d = drafts.get(pressed);
                if (d != null && !ColumnCommands.APPLIED.equals(result.text())) d.reply = result.text();
                continue;
            }
            var loop = submittedLoops.remove(result.sequence());
            boolean applied = ColumnCommands.APPLIED.equals(result.text());
            if (loop != null) {
                var d = drafts.get(loop.target());
                if (d == null) continue;
                if (applied || ColumnCommands.CHANGED.equals(result.text())) d.revision = Math.max(d.revision, result.revision());
                if (!applied) d.reply = result.text();
                else if (d.lastRequest == result.sequence() && d.generation == loop.generation()) d.dirty = false;
                continue;
            }
            var sent = submittedConverters.remove(result.sequence());
            if (sent == null) continue;
            var editor = converterEditor(sent.target());
            if (!applied) editor.reply = result.text();
            else if (editor.lastForm == result.sequence() && editor.generation == sent.generation())
                sent.fields().forEach(editor.drafts::remove);
        }
    }

    private void receive() {
        if (sequence == menu.sequence()) return;
        sequence = menu.sequence();
        var view = menu.snapshot();
        if (menu.wallSettings()) {
            wallPage.receive(view);
            receiveCommandResults();
            return;
        }
        controllers = tags(view, "controllers");
        alarms = tags(view, "alarms");
        columns = tags(view, "columns");
        receiveColumns(view);
        if (columns.stream().noneMatch(c -> c.getLong("id") == column)) {
            column = 0;
            operation = null;
            if (page.equals("column")) page = "loop";
        } else operation = columnEditor(column).view;
        converters = tags(view, "converters");
        if (converters.stream().noneMatch(c -> c.getLong("id") == converter)) {
            converter = 0;
            if (page.equals("converter")) page = "loop";
        }
        controllerPage = view.getInt("controllerPage");
        controllerPages = Math.max(1, view.getInt("controllerPages"));
        // A console's Tags page as the server filtered and paged it, taken only where it was built for the kind and find
        // text last sent (a view built before the server took the last browse keeps the list shown); the tab, kind and find
        // text stay the player's. The totals do not depend on the filter.
        if (view.contains("tags") && DcsColumns.current(view.getInt("tagKind"), view.getString("tagFind"), sentKind, sentFind)) {
            tagList = tags(view, "tags");
            tagPage = view.getInt("tagPage");
            tagPages = Math.max(1, view.getInt("tagPages"));
            tagCount = view.getInt("tagCount");
        }
        if (view.contains("trends", Tag.TAG_COMPOUND)) {
            trendView = view.getCompound("trends");
            trendRevision = trendView.getLong("revision");
            var readings = plotted();
            if (restoredTrend != null) {
                selectedTrend = readings.indexOf(restoredTrend);
                restoredTrend = null;
            }
            if (selectedTrend >= readings.size()) selectedTrend = -1;
        }
        // The Flowsheet page (brief 13): the recorded readings, the console's revision, the plant and its values.
        if (view.contains("recorded", Tag.TAG_LIST)) recordedList = tags(view, "recorded");
        if (view.contains("trendRevision", Tag.TAG_LONG)) trendRevision = view.getLong("trendRevision");
        if (menu.dcs()) flowsheet.receive(view, GuiCanvas.measure(font));
        if (view.contains("tagTotal")) {
            tagTotal = view.getInt("tagTotal");
            tagSilent = view.getInt("tagSilent");
        }
        receiveCommandResults();
        for (var t : controllers) {
            var id = t.getUUID("id");
            var d = drafts.get(id);
            if (d != null && (d.dirty || loopPending(id))) continue;
            var updated = new Draft(ControlSettings.load(t.getCompound("settings")), t.getLong("revision"));
            if (d != null) updated.reply = d.reply;
            drafts.put(id, updated);
        }
        if (controllers.stream().noneMatch(t -> t.getUUID("id").equals(selected))) {
            selected = controllers.isEmpty() ? null : controllers.getFirst().getUUID("id");
            if (!page.equals("column") && !page.equals("converter")) page = "loop";
            open = false;
        }
        sendSelection();
        var row = selected();
        if (row != null) program.receive(selected, row);
    }

    /** A DCS tells the server the selected box when it changes (brief 5 item 23): only that box's row carries its program. */
    private void sendSelection() {
        if (!menu.dcs() || selected == null || selected.equals(sentSelection)) return;
        sentSelection = selected;
        ControlNetwork.selectBox(menu.containerId, selected);
    }

    @Override
    protected void init() {
        layout = ControlColumns.layout(width, height, menu.dcs());
        // A built-in controller's page opened from a console: its door leaves the row above the footer to Back to console.
        if (!menu.dcs() && com.wormzjl.icheme.client.gui.control.ConsoleReturn.console() != null && hostedPage()) layout = ControlColumns.backRoom(layout);
        if (menu.dcs()) {
            // A console follows the window in whole faceplate columns (brief 10); its tour reads the frame as a layout.
            frame = menu.wallSettings() ? DcsColumns.wallSettings(width, height)
                    : DcsColumns.frame(width, height, GuiCanvas.measure(font), T);
            layout = new ControlColumns.Layout(frame.width(), frame.height(), false, null, List.of(frame.wide()), frame.bar());
        }
        if (page.equals("program")) {
            var l = program.layout(width, height);
            imageWidth = l.w();
            imageHeight = l.h();
            super.init();
            receive();
            if (!page.equals("program")) {
                rebuildWidgets();
                return;
            }
            program.init(leftPos, topPos);
            addTourHelp();
            signature = signature();
            return;
        }
        imageWidth = layout.width();
        imageHeight = layout.height();
        if (layout.split() && page.equals("controllers")) page = "loop";
        super.init();
        receive();
        var rows = rows();
        var m = GuiCanvas.measure(font);
        if (sheetPage()) flowsheet.layout(sheetBox(), width >= ControlFlowsheetPage.WIDE);
        if (menu.dcs()) door.layout(areas(), bar(), rows, m);
        else if (layout.split()) door.layout(layout.areas(), layout.bar(), rows, m);
        else door.layout(layout.areas().getFirst(), rows.getFirst(), m);
        door.placeAll(rows, m);
        door.keep(
                this::field,
                (spec, slot) ->
                        addRenderableWidget(
                                SkinButton.of(spec, slot, this::act, ControlPanelScreen::skin)),
                (spec, slot) -> addRenderableWidget(RotarySwitchWidget.of(spec, slot, ControlPanelScreen::skin,
                        () -> loopPending(selectorLoop(spec)), this::act)));
        if (menu.dcs() && !menu.wallSettings()) {
            var tabs = DcsColumns.tabs(tab.ordinal(), T);
            for (int i = 0; i < tabs.size(); i++)
                addRenderableWidget(SkinButton.of(tabs.get(i), frame.tabs().get(i).moved(leftPos, topPos), this::act, ControlPanelScreen::skin));
        }
        if (sheetPage()) sheetWidgets();
        var selector = OperationColumn.dcsSelectorSlot(door.columns());
        if (selector != null) {
            String key = "gui.icheme." + OperationColumn.KEY;
            var widget = new RotarySwitchWidget(selector, Component.translatable(key + "group.control"),
                    Component.translatable(key + "off"), Component.translatable(key + "on"), Component.translatable(key + "group.control.hint"), ControlPanelScreen::skin,
                    this::columnSwitch,
                    () -> page.equals("column") && operation != null && menu.player().mayBuild(), on -> act(on ? "start" : "stop"));
            door.keep(addRenderableWidget(widget), selector);
        }
        if (layout.chooser() != null) {
            var r = layout.chooser();
            addRenderableWidget(
                    new SkinButton(
                            leftPos + r.x(),
                            topPos + r.y(),
                            r.w(),
                            r.h(),
                            Component.translatable(
                                    "gui.icheme.control."
                                            + (page.equals("controllers")
                                                    ? "back"
                                                    : "controllers")),
                            b -> act("controller_list"),
                            ControlPanelScreen::skin));
        }
        var footer = DialogColumns.footer(imageWidth, imageHeight, 2);
        // Back to console (brief 14, 6.3) on a built-in controller's page opened from a console.
        var consoleAt = com.wormzjl.icheme.client.gui.control.ConsoleReturn.console();
        if (consoleAt != null && !menu.dcs() && hostedPage()) {
            String text = tr("control.console.back");
            var at = com.wormzjl.icheme.client.gui.common.FluidGuiLayout.back(imageWidth, imageHeight, imageWidth - 10, imageWidth - 10, font.width(text));
            var back = new SkinButton(leftPos + at.x(), topPos + at.y(), at.w(), at.h(), Component.literal(text), b -> ControlNetwork.consoleBack(consoleAt), ControlPanelScreen::skin);
            back.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("gui.icheme.control.console.back.hint")));
            addRenderableWidget(back);
        }
        addRenderableWidget(
                new SkinButton(
                        leftPos + footer.get(0).x(),
                        topPos + footer.get(0).y(),
                        footer.get(0).w(),
                        footer.get(0).h(),
                        Component.translatable("gui.icheme.control.close"),
                        b -> onClose(),
                        ControlPanelScreen::skin));
        var apply =
                new SkinButton(
                                leftPos + footer.get(1).x(),
                                topPos + footer.get(1).y(),
                                footer.get(1).w(),
                                footer.get(1).h(),
                                Component.translatable("gui.icheme.control.apply"),
                                b -> apply(),
                                ControlPanelScreen::skin)
                        .primary(true);
        boolean consolePage = consolePage();
        var pickedNow = flowsheet.picked();
        apply.active = menu.player().mayBuild() && (consolePage ? tab == DcsView.Tab.FLOWSHEET && pickedNow != null && pickedNow.kind().equals("controller")
                : page.equals("converter") ? converterTag() != null
                : page.equals("column")
                ? operation != null && operation.editable()
                : draft() != null && !page.equals("controllers"));
        if (!menu.wallSettings()) addRenderableWidget(apply);
        addTourHelp();
        door.place(leftPos, topPos);
        signature = signature();
        // A kept tab other than the Flowsheet is told to the server once, so its first view is that tab's.
        if (tellKept) {
            tellKept = false;
            browse();
        }
    }

    private void addTourHelp() {
        var help = tour.key(ScreenTours.help(imageWidth).moved(leftPos, topPos), ControlPanelScreen::skin);
        if (help != null) addRenderableWidget(help);
    }

    private @Nullable SkinField streamName;

    /** The Flowsheet page's zoom keys, find entry and inline stream name editor. */
    private void sheetWidgets() {
        var box = sheetBox();
        var keys = ControlFlowsheetPage.zoomButtons(T);
        var at = ControlFlowsheetPage.zoomKeys(box);
        for (int i = 0; i < keys.size(); i++) addRenderableWidget(SkinButton.of(keys.get(i), at.get(i).moved(leftPos, topPos), this::act, ControlPanelScreen::skin));
        var at2 = com.wormzjl.icheme.client.gui.control.PlantGlass.findBox(box, sheetPanel(), ControlFlowsheetPage.FIND_W);
        if (!sheetPanel() && !flowsheet.pickedStream().isEmpty()) {
            var details = ControlFlowsheetPage.detailsBox(box, at2);
            if (details != null) {
                var action = new Column.Button("stream:details", tr("control.flowsheet.stream.details"), true,
                        tr("control.flowsheet.stream.details.hint"));
                addRenderableWidget(SkinButton.of(action, details.moved(leftPos, topPos), this::act, ControlPanelScreen::skin));
            }
        }
        if (at2 != null) {
            var r = at2.moved(leftPos, topPos);
            var entry = new SkinField(font, r.x(), r.y(), r.w(), r.h(), Component.literal(tr("control.dcs.find")), ControlPanelScreen::skin);
            entry.setMaxLength(DcsView.FIND_LIMIT);
            entry.setHint(Component.literal(tr("control.flowsheet.find.hint")));
            entry.setValue(flowsheet.find());
            entry.setResponder(flowsheet::typed);
            addRenderableWidget(entry);
        }
        streamName = null;
        var name = flowsheet.nameBox();
        if (name != null) {
            var r = name.moved(leftPos, topPos);
            var field = new SkinField(font, r.x(), r.y(), r.w(), r.h(),
                    Component.literal(tr("control.flowsheet.stream.rename")), ControlPanelScreen::skin);
            field.setMaxLength(com.wormzjl.icheme.runtime.control.ControlFacts.StreamStyle.MAX_NAME);
            field.setValue(flowsheet.draftName());
            field.setResponder(flowsheet::draftName);
            streamName = field;
            addRenderableWidget(field);
            setFocused(field);
        }
    }

    private String signature() {
        if (menu.wallSettings()) return wallPage.signature() + ":" + menu.player().mayBuild();
        var d = draft();
        return controllerPage
                + "/"
                + controllerPages
                + "/"
                + page
                + "/"
                + selected
                + "/"
                + controllers.stream()
                        .map(
                                t ->
                                        t.getUUID("id")
                                                + ":"
                                                + t.getLong("revision")
                                                + ":"
                                                + t.getInt("inputPage")
                                                + ":"
                                                + t.getInt("inputPages")
                                                + ":"
                                                + t.getInt("outputPage")
                                                + ":"
                                                + t.getInt("outputPages")
                                                + ":"
                                                + tags(t, "inputs").stream()
                                                        .map(x -> x.getUUID("id"))
                                                        .toList()
                                                + ":"
                                                + tags(t, "outputs").stream()
                                                        .map(x -> x.getLong("id"))
                                                        .toList()
                                                // A loop's manual output in Hand (brief 15): its handle and whether a value is held.
                                                + ":" + t.getString("handle")
                                                + ":" + t.getCompound("settings").contains("hand"))
                        .toList()
                + "/"
                + (d == null
                        ? ""
                        : d.enabled + ":" + d.sensor + ":" + d.output + ":" + d.unit + ":"
                                + d.action + ":" + (d.hand == null ? "" : d.hand.kind() + "=" + (d.hand.value() != 0)))
                + "/"
                + column
                + ":"
                + columns.stream().map(c -> c.getLong("id")).toList()
                + ":"
                + (operation == null ? "" : operation.editable() + ":" + OperationColumn.values(operation.setpoints(), ClientConfig.operationUnits()))
                + "/"
                + converter
                + ":"
                + converters.stream().map(c -> c.getLong("id")).toList()
                + "/" + (converterTag() == null ? "" : converterFields(converterTag()))
                + "/" + (converterTag() == null ? "" : converterMode(converterTag()))
                + "/" + converterPending() + "/" + loopPending(selected) + "/" + menu.player().mayBuild()
                + "/" + (page.equals("program") ? program.signature() : ControlProgramPage.runs(selected()) + ":" + program.simpleNote())
                + "/" + (menu.dcs() ? tab + ":" + open + ":" + kind + ":" + requestedTagPage + ":" + tagPage + ":" + tagPages
                        + ":" + (sheetPage() ? sheetPanel() + ":" + flowsheet.signature(sheetData(), width < ControlFlowsheetPage.WIDE, GuiCanvas.measure(font), T) : "") + ":" + (tab == DcsView.Tab.TAGS || picking ? tagShape() : "")
                        + ":" + (tab == DcsView.Tab.TRENDS ? trendShape() : "") : "");
    }

    private static List<Object> converterFields(CompoundTag view) {
        return List.of(view.getDouble("rate"), view.getDouble("deadband"), view.getList("thresholds", Tag.TAG_DOUBLE),
                view.getString("rule"), view.getString("fluid").isEmpty());
    }

    private AbstractWidget field(Column.Field f, Rect r) {
        if (menu.dcs() && f.key().equals("find")) {
            // A typed letter shows at once; the text is sent once it settles (containerTick), the list follows with the next view.
            var box = new SkinField(font, r.x(), r.y(), r.w(), r.h(), Component.literal(tr("control.dcs.find")), ControlPanelScreen::skin);
            box.setMaxLength(DcsView.FIND_LIMIT);
            box.setHint(Component.literal(tr("control.dcs.find.hint")));
            box.setValue(find);
            box.setResponder(v -> {
                if (v.equals(find)) return;
                find = v;
                requestedTagPage = 0;
                findTicks = 0;
            });
            return addRenderableWidget(box);
        }
        if (f.key().startsWith("out:")) {
            // A loop's Output in Hand (brief 15): typed in the client's unit, sent with Apply like Hold at.
            var id = UUID.fromString(f.key().substring(4));
            var d = drafts.get(id);
            var box = new SkinField(font, r.x(), r.y(), r.w(), r.h(), Component.literal(f.label()), ControlPanelScreen::skin);
            box.setMaxLength(32);
            box.setValue(d == null ? "" : outText(d, row(id)));
            box.setEditable(d != null && menu.player().mayBuild());
            if (d != null)
                box.setResponder(v -> {
                    if (v.equals(outText(d, row(id)))) return;
                    d.out = v;
                    d.changed();
                });
            return addRenderableWidget(box);
        }
        if (menu.dcs() && f.key().startsWith("hold:")) {
            var d = drafts.get(UUID.fromString(f.key().substring(5)));
            var box = new SkinField(font, r.x(), r.y(), r.w(), r.h(), Component.literal(f.label()), ControlPanelScreen::skin);
            box.setMaxLength(32);
            box.setValue(d == null ? "" : d.hold != null ? d.hold : holdText(d));
            box.setEditable(d != null && menu.player().mayBuild());
            if (d != null)
                box.setResponder(v -> {
                    if (v.equals(d.hold != null ? d.hold : holdText(d))) return;
                    d.hold = v;
                    d.changed();
                });
            return addRenderableWidget(box);
        }
        if (page.equals("converter") && converterTag() != null) {
            var box = new SkinField(font, r.x(), r.y(), r.w(), r.h(), Component.literal(f.label()), ControlPanelScreen::skin);
            box.setMaxLength(32);
            var editor = converterEditor(converter);
            box.setValue(editor.drafts.getOrDefault(f.key(), converterValues(converterTag()).getOrDefault(f.key(), "")));
            box.setResponder(v -> {
                editor.drafts.put(f.key(), v);
                editor.generation++;
            });
            return addRenderableWidget(box);
        }
        if (page.equals("column") && operation != null) {
            var box = new SkinField(font, r.x(), r.y(), r.w(), r.h(), Component.literal(f.label()), ControlPanelScreen::skin);
            box.setMaxLength(32);
            var drafts = columnEditor(column).drafts;
            box.setValue(drafts.getOrDefault(f.key(), OperationColumn.values(operation.setpoints(), ClientConfig.operationUnits()).getOrDefault(f.key(), "")));
            box.setResponder(v -> drafts.put(f.key(), v));
            return addRenderableWidget(box);
        }
        var d = draft();
        var box =
                new SkinField(
                        font,
                        r.x(),
                        r.y(),
                        r.w(),
                        r.h(),
                        Component.literal(f.key().equals("name") ? tr("control.name") : f.label()),
                        ControlPanelScreen::skin);
        box.setMaxLength(f.key().equals("name") ? 48 : 32);
        // A built-in controller's name entry hints its host's own label (brief 8), the name it shows while unnamed.
        var row = selected();
        if (f.key().equals("name") && row != null && row.contains("host")) box.setHint(Component.literal(row.getString("controllerId")));
        box.setValue(f.key().equals("name") ? d.name : d.target);
        box.setResponder(
                v -> {
                    if (f.key().equals("name")) d.name = v;
                    else d.target = v;
                    d.changed();
                });
        return addRenderableWidget(box);
    }

    private void act(String key) {
        if (handAct(key) || menu.dcs() && dcsAct(key)) {
            rebuildWidgets();
            return;
        }
        var d = draft();
        if (key.startsWith("controllers:") || key.startsWith("devices:")) {
            int direction = key.endsWith("next") ? 1 : -1;
            if (key.startsWith("controllers:")) {
                requestedControllerPage = Math.clamp(requestedControllerPage + direction, 0, controllerPages - 1);
                requestedDevicePage = 0;
            } else {
                var row = selected();
                if (row == null) return;
                int pages = Math.max(1, row.getInt(page.equals("input") ? "inputPages" : "outputPages"));
                requestedDevicePage = Math.clamp(Math.clamp(requestedDevicePage, 0, pages - 1) + direction, 0, pages - 1);
            }
            browse();
            rebuildWidgets();
            return;
        }
        if (key.startsWith("converter:")) {
            converter = Long.parseLong(key.substring(10));
            page = "converter";
        } else if (page.equals("converter") && key.startsWith("converter_mode:")) {
            if (converterTag() != null && menu.player().mayBuild()) {
                var mode = ConverterUnit.Mode.valueOf(key.substring(15).toUpperCase(Locale.ROOT));
                sendConverter(new ConverterCommands.Command(converter, ConverterCommands.Action.SET_MODE, mode, List.of()), Set.of());
            }
        } else if (key.startsWith("column:")) {
            column = Long.parseLong(key.substring(7));
            operation = columnEditor(column).view;
            page = "column";
            ControlNetwork.selectColumn(menu.containerId, column);
        } else if (page.equals("column") && (key.equals("start") || key.equals("stop"))) {
            if (operation != null && menu.player().mayBuild())
                sendColumn(key.equals("stop") ? ColumnCommands.Action.STOP : ColumnCommands.Action.START, List.of());
            return;
        } else if (key.startsWith("controller:")) {
            selected = UUID.fromString(key.substring(11));
            sendSelection();
            page = "loop";
        } else if (key.equals("controller_list")) {
            page = page.equals("controllers") ? "loop" : "controllers";
            door.reset();
        } else if (key.equals("input") || key.equals("output")) page = key;
        else if (key.equals("back")) page = "loop";
        else if (key.equals("page:program")) {
            if (selected() == null) return;
            page = "program";
            // A box with no program opens the form's loop from the form's own entries, applied or not.
            ControlSettings entered = null;
            if (d != null && d.dirty)
                try {
                    entered = d.settings();
                } catch (IllegalArgumentException invalid) {
                    // An entry that is no number: the saved settings stand.
                }
            program.opened(entered);
        } else if (key.equals("page:simple")) return;
        else if (key.equals("page:overview")) {
            overview();
            return;
        }
        else if (key.equals("on") || key.equals("off")) {
            if (d == null || !menu.player().mayBuild()) return;
            d.changed();
            d.enabled = key.equals("on");
            // Hand from Auto (brief 15): Apply holds the output where it stands (holdOutput, submit); Auto drops any held value.
            var row = selected();
            if (d.enabled || row != null && row.getCompound("settings").getBoolean("enabled")) {
                d.hand = null;
                d.out = null;
            }
        } else if (d != null) {
            d.changed();
            if (key.startsWith("sensor:")) {
                var prior = input();
                d.sensor = UUID.fromString(key.substring(7));
                var input = input();
                if (input != null
                        && (prior == null
                                || !prior.getString("kind").equals(input.getString("kind")))) {
                    boolean level = input.getString("kind").equals("LEVEL");
                    d.unit = Sensor.Unit.valueOf(input.getString(level ? "secondUnit" : "unit"));
                    d.target =
                            Double.toString(
                                    Math.max(0, input.getDouble(level ? "secondary" : "value")));
                }
                page = "loop";
            } else if (key.startsWith("device:")) {
                long chosen = Long.parseLong(key.substring(7));
                // A held value sets the handle of the output it was taken on.
                if (chosen != d.output) {
                    d.hand = null;
                    d.out = null;
                }
                d.output = chosen;
                page = "loop";
            } else if (key.equals("inlet") || key.equals("outlet"))
                d.action =
                        key.equals("inlet")
                                ? ControlSettings.Action.INLET
                                : ControlSettings.Action.OUTLET;
            else if (key.equals("primary") || key.equals("secondary")) {
                var in = input();
                if (in != null)
                    convert(
                            d,
                            in,
                            Sensor.Unit.valueOf(
                                    in.getString(key.equals("primary") ? "unit" : "secondUnit")));
            }
        }
        rebuildWidgets();
    }

    /**
     * A loop's manual output keys in Hand (brief 15), on a faceplate and on the own page: a state handle's position ({@code
     * out0:<id>}, {@code out1:<id>}) and Release ({@code release:<id>}), each that controller's edit sent at once; false for any
     * other key.
     */
    private boolean handAct(String key) {
        boolean position = key.startsWith("out0:") || key.startsWith("out1:");
        if (!position && !key.startsWith("release:")) return false;
        var id = UUID.fromString(key.substring(key.indexOf(':') + 1));
        var d = drafts.get(id);
        if (d == null || !menu.player().mayBuild() || d.enabled) return true;
        d.out = null;
        d.handSet = true;
        if (position) {
            var kind = handKind(d, row(id));
            if (kind == null) return true;
            d.hand = new ControlSettings.Hand(kind, key.startsWith("out1:") ? 1 : 0);
        } else d.hand = null;
        d.changed();
        submit(id);
        return true;
    }

    /**
     * A console's own keys (brief 10): the tabs, the kind keys, the Tags page's keys, Back, Open, a faceplate's Hand, Auto
     * and push key; false for any other key. Hand and Auto are that controller's settings edit, sent at once.
     */
    private boolean dcsAct(String key) {
        if (menu.wallSettings()) return wallPage.act(key);
        if (key.startsWith("tab:")) {
            tab = DcsView.Tab.valueOf(key.substring(4).toUpperCase(Locale.ROOT));
            sentDisplay = null;
            open = false;
            picking = false;
            page = "loop";
            door.reset();
            browse();
            return true;
        }
        if (sheetPage()) {
            if (key.equals("page")) {
                var unit = flowsheet.pageKey(sheetData());
                if (unit != null) {
                    act(unit);
                    door.reset();
                }
                return true;
            }
            if (flowsheet.act(key, sheetData(), GuiCanvas.measure(font))) return true;
        }
        if (key.startsWith("trends:span:")) {
            span = DcsView.Span.of(Integer.parseInt(key.substring(12)));
            browse();
            return true;
        }
        if (key.equals("trends:add") || key.equals("trends:back")) {
            picking = key.equals("trends:add") && menu.player().mayBuild() && plotted().size() < DcsColumns.TRENDS;
            door.reset();
            browse();
            return true;
        }
        if (key.equals("trends:show")) {
            var list = plotted();
            if (selectedTrend >= 0 && selectedTrend < list.size()) showOnSheet(list.get(selectedTrend));
            return true;
        }
        if (key.equals("trends:remove")) {
            var list = new ArrayList<>(plotted());
            if (selectedTrend >= 0 && selectedTrend < list.size()) {
                list.remove(selectedTrend);
                selectedTrend = -1;
                sendTrends(list);
            }
            return true;
        }
        if (key.startsWith("kind:")) {
            kind = Math.max(0, DcsColumns.KINDS.indexOf(key.substring(5)));
            requestedTagPage = 0;
            browse();
            return true;
        }
        if (key.startsWith("tags:")) {
            requestedTagPage = Math.clamp(Math.clamp(requestedTagPage, 0, tagPages - 1) + (key.endsWith("next") ? 1 : -1), 0, tagPages - 1);
            browse();
            return true;
        }
        if (key.equals("loops:back") || key.equals("equipment:back")) {
            open = false;
            page = "loop";
            door.reset();
            return true;
        }
        if (key.startsWith("open:")) {
            selected = UUID.fromString(key.substring(5));
            sendSelection();
            open = true;
            page = "loop";
            door.reset();
            return true;
        }
        if (key.startsWith("hand:") || key.startsWith("auto:")) {
            var id = UUID.fromString(key.substring(5));
            var d = drafts.get(id);
            if (d == null || !menu.player().mayBuild()) return true;
            d.enabled = key.startsWith("auto:");
            // Hand holds the output where it stands (brief 15, holdOutput in submit); Auto drops any held value.
            d.hand = null;
            d.out = null;
            d.changed();
            submit(id);
            return true;
        }
        if (key.startsWith("press:")) {
            var id = UUID.fromString(key.substring(6));
            var row = controllers.stream().filter(t -> t.getUUID("id").equals(id)).findFirst().orElse(null);
            if (row == null || !menu.player().mayBuild() || !row.getCompound("face").contains("push")) return true;
            long request = ++requestSequence;
            submittedPresses.put(request, id);
            ControlNetwork.press(menu.containerId, request, id, row.getCompound("face").getCompound("push").getString("id"));
            return true;
        }
        return false;
    }

    private void convert(Draft d, CompoundTag input, Sensor.Unit unit) {
        if (d.unit == unit) return;
        try {
            double value = Double.parseDouble(d.target);
            boolean toSecondary = unit.name().equals(input.getString("secondUnit"));
            double factor =
                    input.getString("kind").equals("LEVEL")
                            ? (input.getDouble("span") > 0
                                    ? 100 / input.getDouble("span")
                                    : Double.NaN)
                            : input.getDouble("value") == 0
                                    ? Double.NaN
                                    : input.getDouble("secondary") / input.getDouble("value");
            if (value != 0 && (!(factor > 0) || !Double.isFinite(factor))) {
                d.reply = tr("control.no_conversion");
                return;
            }
            d.target =
                    Double.toString(value == 0 ? 0 : toSecondary ? value * factor : value / factor);
            d.unit = unit;
        } catch (NumberFormatException incomplete) {
            d.reply = tr("control.invalid");
        }
    }

    private static double converterNumber(String text) {
        return Double.parseDouble(text.replace(",", "").strip());
    }

    private void apply() {
        if (!menu.player().mayBuild()) return;
        if (menu.dcs() && !dcsForm() && !dcsUnit()) {
            // The Flowsheet page sends every faceplate's edited entry (its panel shows one); the other pages edit nothing.
            if (tab == DcsView.Tab.FLOWSHEET) {
                for (var t : controllers) {
                    var id = t.getUUID("id");
                    var d = drafts.get(id);
                    if (d != null && d.dirty && !loopPending(id)) submit(id);
                }
                rebuildWidgets();
            }
            return;
        }
        if (page.equals("converter")) {
            var c = converterTag();
            if (c == null) return;
            var editor = converterEditor(converter);
            var drafts = editor.drafts;
            var values = new ArrayList<Double>();
            var fields = new HashSet<String>();
            boolean balance = converterMode(c) == ConverterUnit.Mode.BALANCE;
            try {
                var rate = drafts.get("converterRate");
                values.add(rate == null ? c.getDouble("rate") : ClientConfig.flowTime().perSecond(converterNumber(rate)));
                fields.add("converterRate");
                if (balance) {
                    var deadband = drafts.get("converterDeadband");
                    values.add(deadband == null ? c.getDouble("deadband") : converterNumber(deadband) / 100);
                    fields.add("converterDeadband");
                }
                var thresholds = c.getList("thresholds", Tag.TAG_DOUBLE);
                for (int i = 0; i < ConverterDoor.THRESHOLDS.size(); i++) {
                    var key = ConverterDoor.THRESHOLDS.get(i);
                    var entered = drafts.get(key);
                    values.add(entered == null ? (i < thresholds.size() ? thresholds.getDouble(i) : -1)
                            : entered.isBlank() ? -1 : converterNumber(entered) / 100);
                    fields.add(key);
                }
                var action = balance ? ConverterCommands.Action.APPLY_BALANCE : ConverterCommands.Action.APPLY;
                sendConverter(new ConverterCommands.Command(converter, action, null, values), fields);
            } catch (IllegalArgumentException invalid) {
                editor.reply = tr("control.invalid");
            }
            rebuildWidgets();
            return;
        }
        if (page.equals("column")) {
            if (operation == null || !operation.editable()) return;
            var editor = columnEditor(column);
            var values = OperationColumn.parse(operation.setpoints(), editor.drafts, ClientConfig.operationUnits());
            if (values == null) {
                editor.reply = tr("control.invalid");
                return;
            }
            sendColumn(ColumnCommands.Action.APPLY, values);
            return;
        }
        if (draft() == null || page.equals("controllers")) return;
        submit(selected);
        rebuildWidgets();
    }

    /**
     * Sends controller {@code id}'s drafted settings as its edit, pending until answered: a faceplate's Hold at first taken
     * into the target (in SI). Refused here, with the reply, where it is no number or the controller is on without its devices.
     */
    private void submit(UUID id) {
        var d = drafts.get(id);
        if (d == null) return;
        if (d.hold != null) {
            try {
                d.target = Double.toString(units().si(Double.parseDouble(d.hold.replace(",", "").strip()), dimension(d.unit.name())));
                d.hold = null;
            } catch (NumberFormatException invalid) {
                d.reply = tr("control.invalid");
                return;
            }
        }
        if (d.enabled && (d.sensor == null || d.output == 0)) {
            d.reply = tr("control.no_devices");
            return;
        }
        try {
            // The Output entry in Hand (brief 15): taken into the hand value, in SI; ∞ a closed reflux. Empty keeps the value held.
            if (d.out != null && !d.enabled) {
                String typed = d.out.replace(",", "").strip();
                if (!typed.isEmpty()) {
                    var kind = handKind(d, row(id));
                    if (kind == null) throw new IllegalArgumentException("No handle known");
                    d.hand = new ControlSettings.Hand(kind, typed.equals("∞") ? Double.POSITIVE_INFINITY : units().si(Double.parseDouble(typed), kind.dimension()));
                    d.handSet = true;
                }
                d.out = null;
            }
            var settings = d.settings();
            // Every edit of a loop left off keeps its output (holdOutput: from Auto the last write, in Hand the held value), but
            // Release and an edit that sets a hand value. The draft's held value from the view is not sent: the server keeps its own.
            boolean holdOutput = !d.enabled && !d.handSet;
            long request = ++requestSequence;
            d.lastRequest = request;
            d.reply = "";
            submittedLoops.put(request, new LoopSubmission(id, d.generation));
            ControlNetwork.edit(menu.containerId, request, id, d.revision, settings, holdOutput);
            d.handSet = false;
        } catch (IllegalArgumentException invalid) {
            d.reply = tr("control.invalid");
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        // One browse a burst of typing: the find text goes once it has stood unchanged a few ticks.
        if (menu.dcs() && (tab == DcsView.Tab.TAGS || picking) && DcsColumns.sendFind(find, ++findTicks, sentFind)) browse();
        if (sheetPage()) flowsheet.tick();
        if (consolePage() && tab != DcsView.Tab.WALL && menu.player().tickCount % 3 == 0) publishDisplay();
        var priorPage = page;
        var priorPanel = selected;
        long priorColumn = column, priorConverter = converter;
        receive();
        if (!signature.equals(signature())) {
            if (page.equals("program") && priorPage.equals(page)) program.rebuildKeepingEntry(this, this::rebuildWidgets);
            else if (priorPage.equals(page) && Objects.equals(priorPanel, selected)
                    && priorColumn == column && priorConverter == converter)
                door.rebuildKeepingEntry(this, this::rebuildWidgets);
            else rebuildWidgets();
        }
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float partial) {
        if (page.equals("program")) program.place(leftPos, topPos);
        else door.place(leftPos, topPos);
        // An open tour takes the pointer: the page under it shows no hover.
        int px = tour.pointer(x), py = tour.pointer(y);
        // The whole frame, widgets too, in one batch, as the simulator draws its own (finding C4): its fills go out in runs.
        GuiCanvas.of(g, font).batch(() -> super.render(g, px, py, partial));
        DoorInput.overlay(this, g, font, tour, hovered, x, y);
    }

    @Override
    protected void renderBg(GuiGraphics g, float p, int x, int y) {
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        skin().page(
                        new GuiCanvas(g, font, leftPos, topPos),
                        new Rect(0, 0, imageWidth, imageHeight));
        // The Flowsheet page's status line and glass under its widgets (the zoom keys, the find entry, the panel's keys).
        if (sheetPage())
            flowsheet.drawGlass(new GuiCanvas(g, font, leftPos, topPos), skin(), com.wormzjl.icheme.client.gui.control.PlantGlass.status(frame), com.wormzjl.icheme.client.gui.control.PlantGlass.glass(frame), sheetPanel(),
                    // The glass shows no controller's face.
                    sheetData(List.of()), T);
        g.pose().popPose();
    }

    @Override
    protected void renderLabels(GuiGraphics g, int x, int y) {
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        skin().title(canvas, 10, 10, font.plainSubstrByWidth(title.getString(), ScreenTours.titleRoom(imageWidth)));
        if (page.equals("program")) {
            hovered = program.draw(canvas, x - leftPos, y - topPos);
            return;
        }
        int mx = x - leftPos, my = y - topPos;
        boolean trends = menu.dcs() && tab == DcsView.Tab.TRENDS && !picking;
        if (!trends) trendCursor = -1;
        var measure = GuiCanvas.measure(font);
        door.placeAll(rows(), measure);
        hovered = door.draw(canvas, skin(), mx, my);
        if (sheetPage() && hovered == null && !overWidget(x, y)) hovered = flowsheet.portHover(mx, my, T);
        boolean tagsTable = menu.dcs() && (tab == DcsView.Tab.TAGS || picking);
        tagBox = null;
        if (tagsTable && table != null && !door.columns().isEmpty()) {
            var gap = DcsColumns.tableGap(door.column());
            if (gap != null) {
                canvas.clip(door.view().viewport());
                tagBox = skin().well(canvas, door.view().onScreen(gap.rect()));
                DcsColumns.draw(canvas, table, tagBox, 0);
                canvas.unclip();
                if (restoredFirstTag > 0) {
                    for (int lineY = 0; lineY < tagBox.h(); lineY++) {
                        if (table.entryAt(0, lineY) != restoredFirstTag) continue;
                        int shift = tagBox.y() + lineY - door.view().viewport().y();
                        if (shift > 0) door.view().scrollTo(door.view().offset() + shift);
                        restoredFirstTag = 0;
                        break;
                    }
                }
            }
        }
        // The Flowsheet page's picked instrument: its trend in the panel's gap.
        var picked = flowsheet.picked();
        if (sheetPage() && picked != null && picked.kind().equals("instrument") && !door.columns().isEmpty()) {
            var gaps = DcsColumns.gaps(door.column());
            if (!gaps.isEmpty()) {
                var viewport = door.view().viewport();
                canvas.clip(viewport);
                var well = skin().well(canvas, door.view().onScreen(gaps.getFirst().rect()));
                flowsheet.drawTrend(canvas, well, viewport, mx, my, units(), measure, T);
                canvas.unclip();
            }
        }
        if (sheetPage() && sheetPanel() && !flowsheet.pickedStream().isEmpty() && !door.columns().isEmpty()) {
            var gaps = DcsColumns.gaps(door.column());
            if (!gaps.isEmpty()) {
                var viewport = door.view().viewport();
                var slot = door.view().onScreen(gaps.getFirst().rect());
                if (slot.bottom() > viewport.y() && slot.y() < viewport.bottom()) {
                    canvas.clip(viewport);
                    flowsheet.drawComposition(canvas, skin().well(canvas, slot), measure, T);
                    canvas.unclip();
                }
            }
        }
        trendBox = null;
        if (trends && trendTable != null && !door.columns().isEmpty()) {
            var gaps = DcsColumns.gaps(door.column());
            if (gaps.size() == 2) {
                var viewport = door.view().viewport();
                canvas.clip(viewport);
                var well = skin().well(canvas, door.view().onScreen(gaps.get(0).rect()));
                var plot = TrendPlot.layout(well, trendLines, measure);
                var hover = viewport.contains(mx, my) ? plot.hover(mx, my, selectedTrend) : null;
                int sample = hover == null ? -1 : hover.sample();
                if (sample != trendCursor) {
                    // Cursor values change no column widths or row heights.
                    trendCursor = sample;
                    trendTable = trendTable(sample, measure);
                }
                int seconds = trendView.getInt("seconds");
                if (seconds <= 0) seconds = DcsColumns.SPAN_SECONDS.get(span.ordinal());
                int points = trendLines.isEmpty() ? 0 : trendLines.getFirst().points().length;
                String age = hover == null ? "" : TrendPlot.ago(TrendPlot.age(sample, points, seconds), T);
                plot.draw(canvas, TrendPlot.marks(seconds, T), selectedTrend, hover, age, viewport);
                trendBox = skin().well(canvas, door.view().onScreen(gaps.get(1).rect()));
                DcsColumns.draw(canvas, trendTable, trendBox, 0, selectedTrend);
                canvas.unclip();
            }
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (tour.mouseClicked(font, width, height, x, y)) return true;
        if (sheetPage() && streamName != null && !streamName.isMouseOver(x, y))
            flowsheet.finishName(true, GuiCanvas.measure(font));
        SkinField.clickOutside(this, x, y);
        if (page.equals("program")) {
            // The page's own parts first (the glass, the tiles, the panel's choices); its widgets through the screen.
            for (var child : children())
                if (child.isMouseOver(x, y)) return super.mouseClicked(x, y, button);
            return program.mouseClicked(x - leftPos, y - topPos, button) || super.mouseClicked(x, y, button);
        }
        // A choice first, then the door's bar: this screen's own order (DoorInput.press tries the bar first).
        double rx = x - leftPos, ry = y - topPos;
        if (button == 0 && (trendPress((int) Math.floor(rx), (int) Math.floor(ry)) || tagPress((int) Math.floor(rx), (int) Math.floor(ry)))) return true;
        if (button == 0) {
            var action = door.action(rx, ry);
            if (action != null) {
                act(action);
                return true;
            }
        }
        if (door.press(rx, ry, button)) return true;
        // The plant sheet: a press off the panel and off the widgets picks, pans or (an editor, on a tile) moves.
        if (sheetPage() && button == 0 && !overWidget(x, y) && !(sheetPanel() && com.wormzjl.icheme.client.gui.flowsheet.SimulatorFrame.panel(sheetBox()).contains(rx, ry))
                && flowsheet.press(rx, ry)) return true;
        return super.mouseClicked(x, y, button);
    }

    /**
     * A press on a table of the Trends page (brief 11): in the picker, a reading not yet plotted is added and the picker closes
     * (a plotted one does nothing); on the page, the row pressed is the one Remove takes.
     */
    private boolean overWidget(double x, double y) {
        for (var child : children()) if (child.isMouseOver(x, y)) return true;
        return false;
    }

    /** A press on a Tags row (brief 13): the Flowsheet page with that reading picked. */
    private boolean tagPress(int x, int y) {
        if (!menu.dcs() || tab != DcsView.Tab.TAGS || tagBox == null || table == null || !tagBox.contains(x, y) || !door.view().viewport().contains(x, y)) return false;
        int entry = table.entryAt(x - tagBox.x(), y - tagBox.y());
        if (entry < 0 || entry >= tagList.size() || !tagList.get(entry).hasUUID("instance")) return true;
        showOnSheet(tagList.get(entry).getUUID("instance"));
        return true;
    }

    /** Shows the Flowsheet page with reading {@code id} picked. */
    private void showOnSheet(UUID id) {
        tab = DcsView.Tab.FLOWSHEET;
        open = false;
        picking = false;
        page = "loop";
        door.reset();
        flowsheet.want(id.toString());
        browse();
        rebuildWidgets();
    }

    private boolean trendPress(int x, int y) {
        if (!menu.dcs() || tab != DcsView.Tab.TRENDS || !door.view().viewport().contains(x, y)) return false;
        if (picking && tagBox != null && table != null && tagBox.contains(x, y)) {
            int entry = table.entryAt(x - tagBox.x(), y - tagBox.y());
            if (entry < 0 || entry >= tagList.size() || !tagList.get(entry).hasUUID("instance")) return true;
            var id = tagList.get(entry).getUUID("instance");
            var list = new ArrayList<>(plotted());
            if (list.contains(id) || list.size() >= DcsColumns.TRENDS) return true;
            list.add(id);
            sendTrends(list);
            picking = false;
            door.reset();
            browse();
            return true;
        }
        if (!picking && trendBox != null && trendTable != null && trendBox.contains(x, y)) {
            int entry = trendTable.entryAt(x - trendBox.x(), y - trendBox.y());
            // A press chooses the row (brief 11), for Remove and Show on flowsheet.
            if (entry >= 0) selectedTrend = entry;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (page.equals("program")) return program.mouseDragged(x - leftPos, y - topPos, button, dx, dy) || super.mouseDragged(x, y, button, dx, dy);
        if (sheetPage() && flowsheet.drag(x - leftPos, y - topPos)) return true;
        return door.drag(y - topPos) || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (page.equals("program")) program.mouseReleased();
        door.release();
        if (sheetPage() && button == 0 && flowsheet.release(x - leftPos, y - topPos, net.minecraft.Util.getMillis(), GuiCanvas.measure(font))) return true;
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        if (page.equals("program")) return tour.isOpen() || program.mouseScrolled(x - leftPos, y - topPos, v) || super.mouseScrolled(x, y, h, v);
        if (sheetPage() && streamName != null) return true;
        if (sheetPage() && !tour.isOpen() && !(sheetPanel() && com.wormzjl.icheme.client.gui.flowsheet.SimulatorFrame.panel(sheetBox()).contains(x - leftPos, y - topPos))
                && flowsheet.wheel(v, x - leftPos, y - topPos)) return true;
        return DoorInput.wheel(tour, door, x, y, leftPos, topPos, v) || super.mouseScrolled(x, y, h, v);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        return tour.isOpen() || super.charTyped(c, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (tour.keyPressed(key)) return true;
        if (sheetPage() && streamName != null) {
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) return flowsheet.finishName(false, GuiCanvas.measure(font));
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER)
                return flowsheet.finishName(true, GuiCanvas.measure(font));
        }
        if (sheetPage() && !(getFocused() instanceof net.minecraft.client.gui.components.EditBox) && hasControlDown()) {
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_Z && flowsheet.routeHistory(false, GuiCanvas.measure(font))) return true;
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_Y && flowsheet.routeHistory(true, GuiCanvas.measure(font))) return true;
        }
        return ProcessUi.textKeyPressed(this, key, scan, mods)
                || page.equals("program") && program.keyPressed(key) || super.keyPressed(key, scan, mods);
    }
}
