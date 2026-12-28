package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.ContentsTable;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.KeyStrip;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.fluid.state.ParticleSize;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * A stream's door (batch 2026-11-02-process-simulator, sheets 07, 08, 10). A feed is the Fluid Generator's page: set point, flow, phases; its Composition tab
 * defines relative fluid amounts and the Solids tab sets each particle grade's mass flow. A stream that a unit makes
 * shows read-only results. Copy and Paste use {@link SheetClipboard}.
 */
public final class StreamDoors {
    private StreamDoors() {
    }

    public static Door door(SheetContext x, String id, Door.View view) {
        var stream = x.editor().stream(id);
        return isFeed(stream) ? feed(x, stream, view) : product(x, stream, view);
    }

    public static boolean isFeed(@Nullable Flowsheet.Stream stream) {
        return stream != null && stream.feed() != null && stream.from() == null;
    }

    /**
     * The phase translation keys for Contents. The key of the phase that holds one dense fluid reads "Dense"
     * (S5 of batch 2026-11-15-supercritical-fluids).
     */
    private static List<String> phaseKeys(SheetContext x, Flowsheet.Stream stream) {
        var props = x.props(stream);
        int dense = props == null ? -1 : props.phases().dense();
        return List.of(dense == 0 ? "phase.dense" : "phase.organic", dense == 1 ? "phase.dense" : "phase.aqueous", dense == 2 ? "phase.dense" : "phase.gas", "phase.solid");
    }

    /**
     * The phase keys, then the phase's table: its components, or on the Solid key the solids the run carries (the owner,
     * 2026-11-04, "Fill Solid key, drop tab"). Until the player picks a key, the door shows the phase that holds the most (the
     * owner: OFFGAS, 99.6 % gas, opened on a trace liquid's composition; "The largest phase"). A stream that states its contents
     * (tags) has the whole stream's Contents under the table (the owner, 2026-11-22: "show the whole stream content below the
     * composition"), and a component row's hover names that carrier's own tags ({@link ContentsTable}). Where the rows are
     * taller than the glass, they scroll in the view's own bar. The keys stand in one row, or two by two where their names are wider.
     */
    static Door.Glass contents(SheetContext x, Flowsheet.Stream stream, Door.View view) {
        var keys = phaseKeys(x, stream);
        if (!view.phasePicked || view.phase >= keys.size()) view.phase = largest(x, stream);
        return new Door.Glass() {
            @Override public void draw(Canvas c, Skin skin, Rect box) {
                var below = below(box);
                var rows = placed(below, c.measure());
                var scroll = view.glass;
                scroll.layout(below, below.right() - ScrollView.BAR, rows.height());
                c.clip(below);
                rows.draw(c, below, scroll.offset());
                c.unclip();
                scroll.drawBar(c, skin);
            }

            @Override public @Nullable String hint(Rect box, double hx, double hy) {
                var below = below(box);
                if (!below.contains(hx, hy)) return null;
                return placed(below, x.m()).hintAt((int) Math.floor(hy - below.y()) + view.glass.offset());
            }

            private Rect below(Rect box) {
                int top = slots(box).getLast().rect().bottom() + 4;
                return new Rect(box.x(), top, box.w(), box.bottom() - top);
            }

            /** The rows on the glass, beside the bar where they are taller than it. */
            private Placed placed(Rect below, Measure m) {
                var rows = rows(x, stream, view.phase);
                var whole = rows.place(below.w(), m);
                return whole.height() > below.h() ? rows.place(below.w() - ScrollView.BAR - 2, m) : whole;
            }

            @Override public @Nullable ScrollView scroll() {
                return view.glass;
            }

            @Override public List<Door.Slot> slots(Rect box) {
                var full = keys.stream().map(key -> x.text(key)).toList();
                var brief = keys.stream().map(key -> key.equals("phase.aqueous") ? x.t().get("fluid.phase_short.1") : x.text(key)).toList();
                var names = full;
                var at = phaseSlots(box, names, x.m());
                if (at == null) at = phaseSlots(box, names = brief, x.m());
                if (at == null) {
                    int half = (box.w() - 3) / 2;
                    at = new ArrayList<>();
                    for (int i = 0; i < keys.size(); i++) at.add(new Rect(box.x() + i % 2 * (half + 3), box.y() + i / 2 * 19, half, 16));
                }
                var slots = new ArrayList<Door.Slot>();
                for (int i = 0; i < keys.size(); i++) {
                    String name = names.get(i);
                    slots.add(name.equals(full.get(i)) ? Door.Slot.key("phase/" + i, at.get(i), name, i == view.phase)
                            : new Door.Slot("phase/" + i, at.get(i), name, full.get(i), true, i == view.phase));
                }
                return slots;
            }
        };
    }

    /** The phase keys' places in one row of {@code box}, or null where their names do not fit one. */
    private static @Nullable List<Rect> phaseSlots(Rect box, List<String> names, Measure m) {
        var strip = new Rect(box.x(), box.y(), box.w(), 16);
        int[] widths = names.stream().mapToInt(m::width).toArray();
        var equal = KeyStrip.equal(strip, 3, widths);
        return equal != null ? equal : KeyStrip.byText(strip, 3, widths);
    }

    /** The glass's rows: the phase's (or the solids') table, then the whole stream's Contents, each row with its hover. */
    static Rows rows(SheetContext x, Flowsheet.Stream stream, int phase) {
        var u = x.units();
        var solved = x.solved(stream);
        var contents = StreamContents.contents(x.fluids().model(), solved);
        java.util.function.BiFunction<String, Object[], String> tr = (key, args) -> x.t().get("fluid." + key, args);
        var cells = new ArrayList<String[]>();
        var hints = new ArrayList<String>();
        var headings = new java.util.HashSet<Integer>();
        var groups = new java.util.HashSet<Integer>();
        headings.add(0);
        if (phase == 3) {
            for (var row : solidRows(x, solved)) {
                cells.add(row);
                hints.add("");
            }
        } else {
            cells.add(new String[]{x.text("label.component"), x.text("label.mole_percent"), u.molesUnit()});
            hints.add("");
            for (var part : StreamProps.parts(solved, x.fluids(), phase)) {
                if (part.percent() < .005) continue;
                cells.add(new String[]{part.name(), SheetUnits.number(2, part.percent()), u.moles(part.moles())});
                var hint = ContentsTable.carrierHint(contents, part.id(), part.name(), tr);
                hints.add(hint == null ? "" : hint);
            }
        }
        var rows = ContentsTable.rows(contents);
        if (!rows.isEmpty()) {
            headings.add(cells.size());
            cells.add(new String[]{tr.apply("contents_heading", new Object[0]), tr.apply("contents_value", new Object[0]), tr.apply("contents_unit", new Object[0])});
            hints.add(tr.apply(contents.stated() ? "contents.hint" : "contents.default_hint", new Object[0]));
            for (var row : rows) {
                if (row.heading()) groups.add(cells.size());
                cells.add(new String[]{tr.apply("contents_" + row.key(), new Object[0]), row.value(), row.unit()});
                hints.add(tr.apply("contents_" + row.key() + ".hint", new Object[0]));
            }
        }
        return new Rows(cells, hints, headings, groups);
    }

    /**
     * Rows of three cells on 12 px a line; a heading has its line under it, and a heading after the first a gap of {@link #HEADING_GAP}
     * above it; a group's heading row (the Contents' Oil and Free water) its name alone in the heading's colour.
     */
    record Rows(List<String[]> cells, List<String> hints, java.util.Set<Integer> headings, java.util.Set<Integer> groups) {
        static final int PITCH = 12, HEADING_GAP = 6, NUMBER = 60;

        /**
         * On a glass {@code width} px wide: the names beside two columns of {@link #NUMBER} px; where one is wider, the numbers take only their
         * own width and the names wrap; and where a word of one is wider still, every name stands across the glass over its numbers.
         */
        Placed place(int width, Measure m) {
            int[] widths = {width - 2 * NUMBER, NUMBER, NUMBER};
            if (widest(m, false) > widths[0] - 4)
                for (int i = 1; i < 3; i++) {
                    int column = i;
                    widths[i] = 8 + cells.stream().mapToInt(row -> m.width(row[column])).max().orElse(0);
                }
            widths[0] = width - widths[1] - widths[2];
            boolean over = widest(m, true) > widths[0] - 4;
            return new Placed(this, width, widths, over, cells.stream().map(row -> m.wrap(row[0], (over ? width : widths[0]) - 4)).toList());
        }

        /** The widest name, or word of one, px. */
        private int widest(Measure m, boolean word) {
            return cells.stream().flatMap(row -> word ? java.util.Arrays.stream(row[0].split(" ")) : java.util.stream.Stream.of(row[0])).mapToInt(m::width).max().orElse(0);
        }
    }

    /** {@link Rows} on a glass of one width: each column's px, whether the names stand over their numbers, and the lines of each name. */
    record Placed(Rows rows, int width, int[] widths, boolean over, List<List<String>> names) {
        private int lines(int row) {
            boolean numbers = !rows.cells.get(row)[1].isEmpty() || !rows.cells.get(row)[2].isEmpty();
            return names.get(row).size() + (over && numbers ? 1 : 0);
        }

        /** Row {@code row}'s text top from the table's top. */
        int top(int row) {
            int y = 2;
            for (int r = 1; r <= row; r++) y += Rows.PITCH * lines(r - 1) + (rows.headings.contains(r) ? Rows.HEADING_GAP : 0);
            return y;
        }

        int height() {
            return top(rows.cells.size()) + 2;
        }

        /** Whether a text is wider than its place on {@code m}: the gates' check. */
        boolean cut(Measure m) {
            for (int r = 0; r < names.size(); r++) {
                for (String line : names.get(r)) if (m.width(line) > (over ? width : widths[0]) - 4) return true;
                if (!String.join(" ", names.get(r)).equals(rows.cells.get(r)[0])) return true;
                for (int i = 1; i < 3; i++) if (m.width(rows.cells.get(r)[i]) > widths[i] - 4) return true;
            }
            return widths[0] < 0;
        }

        @Nullable String hintAt(int y) {
            for (int r = 0; r < names.size(); r++) {
                int top = top(r) - 1;
                if (y >= top && y < top + Rows.PITCH * lines(r)) return rows.hints.get(r).isEmpty() ? null : rows.hints.get(r);
            }
            return null;
        }

        void draw(Canvas c, Rect box, int offset) {
            var m = c.measure();
            boolean bands = false;
            for (int r = 0; r < names.size(); r++) bands |= !rows.headings.contains(r) && lines(r) > 1;
            int entry = 0;
            for (int r = 0; r < names.size(); r++) {
                int y = box.y() + top(r) - offset, bottom = y + Rows.PITCH * lines(r);
                boolean heading = rows.headings.contains(r), group = rows.groups.contains(r);
                entry = heading || group ? 0 : entry + 1;
                if (bottom < box.y()) continue;
                if (y >= box.bottom()) break;
                // Entries of more than one line are told apart: every second one lies on a band.
                if (bands && entry > 0 && entry % 2 == 0) c.fill(box.x() + 1, y - 1, box.x() + width - 1, bottom - 1, DialogColumns.BAND);
                int x = box.x() + 3, line = y;
                for (String name : names.get(r)) {
                    c.text(name, x, line, heading || group ? Palette.MUTED : Palette.TEXT);
                    line += Rows.PITCH;
                }
                int numbers = over ? line - Rows.PITCH * (lines(r) == names.get(r).size() ? 1 : 0) : y;
                x += widths[0];
                for (int i = 1; i < widths.length; i++) {
                    String cell = m.cut(rows.cells.get(r)[i], widths[i] - 4);
                    c.text(cell, x + widths[i] - 4 - m.width(cell), numbers, heading ? Palette.MUTED : Palette.ACCENT);
                    x += widths[i];
                }
                if (heading) c.hLine(box.x() + 2, box.x() + width - 2, bottom - 2, Palette.LINE);
            }
        }
    }

    /** The phase with the most moles: organic, aqueous or gas; Solid where the stream carries solids and no fluid; organic before a run. */
    private static int largest(SheetContext x, Flowsheet.Stream stream) {
        var props = x.props(stream);
        if (props == null) return 0;
        var p = props.phases();
        double[] shares = {p.organic(), p.aqueous(), p.gas()};
        int best = 0;
        for (int i = 1; i < shares.length; i++) if (shares[i] > shares[best]) best = i;
        if (shares[best] > 0) return best;
        var solved = x.solved(stream);
        return solved != null && !solved.solids().populations().isEmpty() ? 3 : 0;
    }

    /** The solids a solved stream carries: a crystal by its component's name, a custom solid by its id; size in µm, kg/s. */
    private static List<String[]> solidRows(SheetContext x, @Nullable FlowStream solved) {
        var rows = new ArrayList<String[]>();
        rows.add(new String[]{x.text("door.material"), x.text("door.size"), "kg/s"});
        if (solved == null) return rows;
        for (var p : solved.solids().populations()) {
            var crystal = p.material().crystal();
            String name = crystal == null ? p.material().id() : x.t().get("fluid.crystal_name", x.fluids().names().apply(crystal.component()));
            rows.add(new String[]{name, SheetUnits.number(0, p.size().diameterMetres() * 1e6) + " µm", SheetUnits.reading(2, p.massKg())});
        }
        return rows;
    }

    // ---- A feed ----

    private static double total(Flowsheet.Feed feed) {
        return SheetContext.total(feed);
    }

    /** The feed's Flow entry on the display key's basis; in Volume with no density, with a hover that says why it is blank. */
    static Column.Field flowEntry(SheetContext x, Flowsheet.Stream stream) {
        var entry = Door.entry("flow", x.text("door.flow"), x.units().flowUnit());
        return x.feedFlowKnown(stream) ? entry : new Column.Field(entry.key(), entry.label(), entry.unit(), x.text("door.volume_unknown"));
    }

    private static Door feed(SheetContext x, Flowsheet.Stream stream, Door.View view) {
        var feed = stream.feed();
        var u = x.units();
        var values = new LinkedHashMap<String, String>();
        var rows = new ArrayList<Column.Row>();
        Door.Glass glass;
        if (view.tab == 0) {
            rows.add(Door.name(x.text("door.name")));
            values.put("name", stream.name());
            rows.add(Door.group(x.text("door.group.set_point"), Door.entry("pressure", x.text("door.pressure"), u.pressure().symbol()), Door.entry("temperature", x.text("door.temperature"), u.temperature().symbol())));
            values.put("pressure", u.p(feed.pressure()));
            values.put("temperature", u.t(feed.temperature()));
            var props = x.props(stream);
            var flow = new ArrayList<Column.Row>(List.of(flowEntry(x, stream)));
            // A unit that sets this feed's flow (U1): the entry is its first guess, and the readings show the flow the run gave it.
            String setBy = setBy(x, stream);
            if (setBy != null) flow.add(new Column.Line(setBy, Palette.ACCENT));
            rows.add(Door.group(x.text("door.group.flow"), flow.toArray(Column.Row[]::new)));
            values.put("flow", x.feedFlow(stream));
            var crude = crude(x, stream, values);
            if (crude != null) rows.add(crude);
            rows.add(Door.phases(x.text("door.group.phases"), props == null ? StreamProps.Phases.NONE : props.phases(), x.t()));
            rows.add(Door.group(x.text("door.group.readings"), Door.meter(x.text("door.mass_flow"), props == null ? "" : u.tonnes(props.mass()), u.tonnesUnit()), Door.meter(x.text("door.density"), props == null ? "" : SheetUnits.number(1, props.density()), "kg/m³"),
                    Door.meter(x.text("door.mean_weight"), props == null ? "" : SheetUnits.number(1, props.weight()), "kg/kmol")));
            glass = contents(x, stream, view);
        } else if (view.tab == 1) {
            rows.add(Door.group(x.text("door.group.mixture"), new Column.Buttons(List.of(Door.key("templates", x.text("door.templates"), true, null), Door.key("save", x.text("file.save_as"), total(feed) > 0, x.text("hint.clipboard"))))));
            var held = SheetClipboard.held();
            boolean full = held != null;
            rows.add(Door.group(x.text("door.group.clipboard"), new Column.Line(full ? held.source() : x.text("door.clipboard_empty"), full ? Palette.ACCENT : Palette.MUTED), new Column.Line(full ? x.text("door.clipboard_holds", u.t(held.temperature()), u.temperature().symbol(), u.p(held.pressure()), u.pressure().symbol(), held.amounts().size()) : "", Palette.MUTED), new Column.Buttons(List.of(Door.key("copy", x.text("door.copy"), total(feed) > 0, null), Door.key("paste", x.text("door.paste"), true, x.text("door.hint_paste")))),
                    new Column.Buttons(List.of(Door.key("paste_state", x.text("door.paste_state"), true, x.text("door.hint_paste_state"))))));
            rows.add(Door.group(x.text("door.group.total"), Door.meter(x.text("door.parts"), Integer.toString(feed.amounts().size()), ""), Door.meter(x.text("door.share"), feed.amounts().isEmpty() ? "" : "100.0", "%")));
            var mixture = view.mixture.get(x.fluids(), feed);
            rows.add(Door.group(x.t().get("fluid.composition"), new Column.Buttons(List.of(
                    Door.position("mole_basis", x.t().get("fluid.mole_basis_short"), !mixture.mass()),
                    Door.position("mass_basis", x.t().get("fluid.mass_basis_short"), mixture.mass())))));
            glass = new FeedGlass(x, feed, view, false);
        } else {
            rows.add(Door.group(x.text("door.group.solids"), new Column.Line(feed.solids().isEmpty() ? x.text("door.no_solids") : x.text("door.solids_count", feed.solids().size()), Palette.MUTED)));
            glass = new FeedGlass(x, feed, view, true);
        }
        var status = view.said != null ? view.said : feedStatus(x, stream);
        return new Door(x.text("door.feed"), Door.tabs(view.tab, x.t().get("fluid.overview"), x.t().get("fluid.composition"), x.t().get("fluid.solids")), view.tab, status, Palette.ACCENT, false, List.of(rows), values, glass, List.of(), new Door.Actions() {
            @Override public void entry(String key, String text) {
                if (!x.editor().editable()) return;
                if (key.equals("add_part") || key.startsWith("part/")) {
                    var mixture = view.mixture.get(x.fluids(), x.editor().stream(stream.id()).feed());
                    if (key.equals("add_part")) mixture.add(Integer.parseInt(text));
                    else mixture.set(Integer.parseInt(key.substring(5)), text);
                    view.mixture.write(x, stream.id(), key.equals("add_part") ? null : "entry " + stream.id() + " " + key);
                } else if (key.equals("add_solid") || key.startsWith("solid/") || key.startsWith("rate/")) {
                    if (editSolids(x, stream.id(), key, text)) view.said = null;
                    else view.said = x.t().get("fluid.invalid_solid");
                } else writeFeed(x, stream.id(), key, text);
            }

            @Override public void button(String key) {
                if (view.press(key)) return;
                if (key.equals("mass_basis") || key.equals("mole_basis")) {
                    var mixture = view.mixture.get(x.fluids(), x.editor().stream(stream.id()).feed());
                    if (mixture.mass() != key.equals("mass_basis")) {
                        try {
                            mixture.toggleBasis();
                        } catch (IllegalArgumentException invalid) {
                            view.said = x.t().get("column.relative_amount.hint");
                        }
                    }
                } else if (key.startsWith("remove/part/") && x.editor().editable()) {
                    var mixture = view.mixture.get(x.fluids(), x.editor().stream(stream.id()).feed());
                    mixture.remove(Integer.parseInt(key.substring(12)));
                    view.mixture.write(x, stream.id(), null);
                } else if (key.startsWith("remove/solid/") && x.editor().editable()) {
                    editSolids(x, stream.id(), key, "");
                } else if (key.equals("copy")) view.said = copy(x, stream);
                else if (key.equals("paste")) view.said = paste(x, stream.id(), false);
                else if (key.equals("paste_state")) view.said = paste(x, stream.id(), true);
                else if (key.equals("crude/state")) {
                    var f = x.editor().stream(stream.id()).feed();
                    x.editor().setFeed(stream.id(), new Flowsheet.Feed(f.temperature(), f.pressure(), f.amounts(), f.solids(), f.unknown(), new Flowsheet.Crude(stream.name(), Map.of(), new com.google.gson.JsonObject())), "crude " + stream.id());
                }
            }
        });
    }

    /** What the last run says of a unit that set this feed's flow (U1's {@code flow.set_by}), without the stream's own name, or null where none did. */
    static @Nullable String setBy(SheetContext x, Flowsheet.Stream stream) {
        var results = x.state().results();
        if (results == null) return null;
        for (var note : NoteText.all(results.run()))
            if (note.key().equals("flow.set_by") && note.subject().equals(stream.id())) return x.text("flow.set_by", NoteText.subject(note.arguments().getFirst(), x.editor().sheet()));
        return null;
    }

    private static String feedStatus(SheetContext x, Flowsheet.Stream stream) {
        var feed = stream.feed();
        var u = x.units();
        var props = x.props(stream);
        String shown = x.feedFlow(stream), flow = (shown.isEmpty() ? "—" : shown) + " " + u.flowUnit(), t = u.t(feed.temperature()) + " " + u.temperature().symbol(), p = u.p(feed.pressure()) + " " + u.pressure().symbol();
        if (total(feed) == 0) return x.text("door.status.no_flow");
        return x.text("door.status.feed", props == null ? x.text("door.status.not_solved_short") : phaseName(x, props), flow, t, p);
    }

    /** One word for a stream's phases: "dense fluid" for one dense fluid ({@link StreamProps.Phases#denseFluid}, S5). */
    static String phaseName(SheetContext x, StreamProps props) {
        var p = props.phases();
        if (p.denseFluid()) return x.text("phase.dense_word");
        return p.gas() >= 100 ? x.text("phase.gas_word") : p.gas() > 0 ? x.text("phase.two_word") : x.text("phase.liquid_word");
    }

    /** What the feed's panel and door type, one path for both: a flow on the display key's basis goes back to moles in {@link SheetContext#feedMoles}. */
    static void writeFeed(SheetContext x, String id, String key, String text) {
        var stream = x.editor().stream(id);
        var feed = stream.feed();
        String step = "entry " + id + " " + key;
        if (key.equals("name")) {
            x.editor().rename(id, text);
            return;
        }
        if (key.startsWith("crude/")) {
            writeCrude(x, id, key.substring(6), text);
            return;
        }
        var value = SheetContext.number(text);
        if (value == null) return;
        var u = x.units();
        Flowsheet.Feed next;
        switch (key) {
            case "pressure" -> next = new Flowsheet.Feed(feed.temperature(), u.pressure().si(value), feed.amounts(), feed.solids(), feed.unknown(), feed.crude());
            case "temperature" -> next = new Flowsheet.Feed(u.temperature().si(value), feed.pressure(), feed.amounts(), feed.solids(), feed.unknown(), feed.crude());
            case "flow" -> {
                double wanted = x.feedMoles(stream, value);
                if (!(wanted >= 0)) return;
                double scale = wanted / total(feed);
                var amounts = new LinkedHashMap<String, Double>();
                for (var e : feed.amounts().entrySet()) amounts.put(e.getKey(), e.getValue() * scale);
                next = new Flowsheet.Feed(feed.temperature(), feed.pressure(), amounts, feed.solids(), feed.unknown(), feed.crude());
            }
            default -> { return; }
        }
        x.editor().setFeed(id, next, step);
    }

    /**
     * The feed's Crude group (WP8e, the owner's pick 1A): its label, then an LCD entry per whole-crude value an assay sheet
     * states ({@link CrudeEntries}), shown on the feed's present cuts; a feed that states no crude has a key that states one
     * (factors 1, no targets). None where the network's stock axis cannot be had.
     */
    private static Column.@Nullable Row crude(SheetContext x, Flowsheet.Stream stream, Map<String, String> values) {
        var axis = StreamContents.axis(x.fluids().model());
        if (axis == null) return null;
        var feed = stream.feed();
        if (feed.crude() == null)
            return Door.group(x.text("door.group.crude"), new Column.Line(x.text("door.crude.none"), Palette.MUTED),
                    new Column.Buttons(List.of(Door.key("crude/state", x.text("door.crude.state"), !x.editor().locked(), x.text("hint.crude_state")))));
        var moles = moles(x, feed);
        var reading = CrudeEntries.reading(axis, x.fluids().axis(), feed.crude(), moles);
        var rows = new ArrayList<Column.Row>(List.of(new Column.Paragraph(feed.crude().label(), Palette.TEXT)));
        rows.addAll(statedLines(x, feed.crude(), moles));
        for (var e : CrudeEntries.entries(axis)) {
            String key = "crude/" + e.tag();
            var entry = Door.entry(key, x.t().get("fluid.contents_" + e.name()), e.unit());
            rows.add(new Column.Field(entry.key(), entry.label(), entry.unit(), x.t().get("fluid.contents_" + e.name() + ".hint")));
            double v = CrudeEntries.value(reading, e);
            values.put(key, Double.isFinite(v) ? SheetUnits.number(e.digits(), v) : "");
        }
        return Door.group(x.text("door.group.crude"), rows.toArray(Column.Row[]::new));
    }

    /**
     * The lines under a crude's label for the tags it states per carrier (a pasted stream's own): how many it states, and how
     * many stated carriers the feed holds none of, which add nothing; short on the door, the sentence in each line's hover
     * (the latter names them). None where it states none.
     */
    static List<Column.Paragraph> statedLines(SheetContext x, Flowsheet.Crude crude, double[] moles) {
        if (crude.carriers().isEmpty()) return List.of();
        var axis = x.fluids().axis();
        var absent = new java.util.TreeSet<String>();
        for (var row : crude.carriers().values())
            for (var on : row.entrySet()) {
                int c = axis.indexOf(on.getKey());
                if (on.getValue() > 0 && (c < 0 || !(moles[c] > 0))) absent.add(on.getKey());
            }
        var lines = new ArrayList<Column.Paragraph>();
        lines.add(new Column.Paragraph(x.text("door.crude.carriers", crude.carriers().size()), Palette.MUTED, x.text("door.crude.carriers.hint")));
        if (!absent.isEmpty()) {
            var named = absent.stream().map(id -> x.fluids().names().apply(id)).toList();
            lines.add(new Column.Paragraph(x.text("door.crude.carriers_absent", absent.size()), Palette.MUTED, x.text("door.crude.carriers_absent.hint", String.join(", ", named))));
        }
        return lines;
    }

    /** A feed's moles on the axis, mol/s. */
    private static double[] moles(SheetContext x, Flowsheet.Feed feed) {
        var axis = x.fluids().axis();
        var out = new double[axis.size()];
        for (var e : feed.amounts().entrySet()) {
            int i = axis.indexOf(e.getKey());
            if (i >= 0) out[i] = e.getValue();
        }
        return out;
    }

    /** A whole-crude value typed on the feed's Crude group: its factor or target solved on the feed's present cuts ({@link CrudeEntries#typed}). */
    private static void writeCrude(SheetContext x, String id, String tag, String text) {
        var feed = x.editor().stream(id).feed();
        var value = SheetContext.number(text);
        var axis = StreamContents.axis(x.fluids().model());
        if (value == null || feed.crude() == null || axis == null) return;
        for (var e : CrudeEntries.entries(axis)) {
            if (!e.tag().equals(tag)) continue;
            var next = CrudeEntries.typed(axis, x.fluids().axis(), feed.crude(), moles(x, feed), e, value);
            if (!next.equals(feed.crude())) x.editor().setFeed(id, new Flowsheet.Feed(feed.temperature(), feed.pressure(), feed.amounts(), feed.solids(), feed.unknown(), next), "entry " + id + " crude/" + tag);
            return;
        }
    }

    /** Edits the existing per-grade mass flows without converting them through a carrier density. */
    private static boolean editSolids(SheetContext x, String id, String key, String text) {
        var feed = x.editor().stream(id).feed();
        var grades = new ArrayList<>(feed.solids());
        String step = null;
        if (key.equals("add_solid")) {
            String material = FeedGlass.solidMaterials(x).get(Integer.parseInt(text));
            grades.add(new Flowsheet.Solid(material, "100", 0));
        } else if (key.startsWith("remove/")) {
            grades.remove(Integer.parseInt(key.substring(13)));
        } else {
            int index = Integer.parseInt(key.substring(key.indexOf('/') + 1));
            var old = grades.get(index);
            if (key.startsWith("solid/")) {
                String diameter = text.strip();
                try {
                    ParticleSize.micrometres(diameter);
                } catch (IllegalArgumentException invalid) {
                    return false;
                }
                grades.set(index, new Flowsheet.Solid(old.material(), diameter, old.massFlow(), old.unknown()));
            } else {
                var rate = SheetContext.number(text);
                if (rate == null || rate < 0) return false;
                grades.set(index, new Flowsheet.Solid(old.material(), old.micrometres(), rate, old.unknown()));
            }
            step = "entry " + id + " " + key;
        }
        x.editor().setFeed(id, new Flowsheet.Feed(feed.temperature(), feed.pressure(), feed.amounts(), grades, feed.unknown(), feed.crude()), step);
        return true;
    }

    /**
     * Loads a stream template as a paste ({@link SheetClipboard#paste}): its mixture at its own flow or the feed's (100 kmol/h with none yet), its T and P where it has them;
     * a component the sheet does not hold stays out, and the rest take the whole flow.
     */
    public static void template(SheetContext x, String id, FileColumns.StreamTemplate template) {
        var held = new SheetClipboard.Held(template.name(), template.amounts(), template.temperature(), template.pressure());
        var pasted = SheetClipboard.paste(held, x.editor().stream(id).feed(), x.fluids().axis(), template.flow(), true);
        x.editor().setFeed(id, pasted.feed(), null);
    }

    /** Puts a stream on the clipboard, and its JSON on the system clipboard, and says what went: a feed as set, any other as solved. */
    public static @Nullable String copy(SheetContext x, Flowsheet.Stream stream) {
        var u = x.units();
        var solved = x.solved(stream);
        boolean set = stream.feed() != null && stream.from() == null;
        if (!set && solved == null) return null;
        var held = set ? SheetClipboard.feed(x.text("door.clipboard_stream", stream.name()), stream.feed()) : SheetClipboard.stream(x.text("door.clipboard_stream", stream.name()), solved, x.fluids().axis())
                .withTags(SheetClipboard.tags(StreamContents.contents(x.fluids().model(), solved)));
        SheetClipboard.copy(held, SheetClipboard.json(held, order(x.fluids().axis())));
        return x.text("door.copied", held.amounts().size(), u.t(held.temperature()), u.temperature().symbol(), u.p(held.pressure()), u.pressure().symbol());
    }

    /** The sheet's component order: its axis, then any other id by name. */
    static java.util.Comparator<String> order(List<String> axis) {
        return java.util.Comparator.<String>comparingInt(id -> axis.contains(id) ? axis.indexOf(id) : Integer.MAX_VALUE).thenComparing(java.util.Comparator.naturalOrder());
    }

    /**
     * Lays the clipboard on a feed ({@link SheetClipboard#pasting}: the system clipboard's JSON, else the last copy in the
     * game), and says what happened: what it placed, where it came from, and what it could not place, by name; or that the
     * clipboard holds no composition, or JSON it cannot read.
     */
    private static @Nullable String paste(SheetContext x, String id, boolean conditions) {
        var taken = SheetClipboard.pasting(x.text("door.clipboard_text"));
        if (taken.refused()) return x.text("door.paste_refused");
        var held = taken.held();
        if (held == null) return x.text("door.paste_none");
        var pasted = SheetClipboard.paste(held, x.editor().stream(id).feed(), x.fluids().axis(), conditions);
        if (!x.editor().setFeed(id, pasted.feed(), null)) return null;
        String said = x.text(conditions ? "door.pasted_state" : "door.pasted", pasted.placed(), held.source());
        if (pasted.left().isEmpty()) return said;
        var left = new ArrayList<String>();
        for (var component : pasted.left()) left.add(x.fluids().names().apply(component));
        return said + " " + x.text("door.paste_left", String.join(", ", left));
    }

    // ---- A stream a unit makes ----

    private static @Nullable String from(SheetContext x, Flowsheet.Stream stream) {
        if (stream.from() == null) return null;
        var unit = x.editor().unit(stream.from().unit());
        return unit == null ? null : x.text("door.status.from", unit.name(), Door.lower(portName(x, x.role(stream.from(), false))));
    }

    /** A port's name for the player. */
    public static String portName(SheetContext x, String port) {
        return PortHover.name(x.t(), port);
    }

    private static Door product(SheetContext x, Flowsheet.Stream stream, Door.View view) {
        var u = x.units();
        var p = x.props(stream);
        var rows = new ArrayList<Column.Row>();
        rows.add(Door.name(x.text("door.name")));
        rows.add(Door.group(x.text("door.group.conditions"), Door.meter(x.text("door.pressure"), p == null ? "" : u.p(p.pressure()), u.pressure().symbol()), Door.meter(x.text("door.temperature"), p == null ? "" : u.t(p.temperature()), u.temperature().symbol())));
        rows.add(Door.group(x.text("door.group.flow"), Door.meter(x.text("door.mole_flow"), p == null ? "" : u.moles(p.moles()), u.molesUnit()), Door.meter(x.text("door.mass_flow"), p == null ? "" : u.tonnes(p.mass()), u.tonnesUnit()),
                Door.meter(x.text("door.liquid_volume"), p == null ? "" : SheetUnits.reading(1, u.time().display(p.liquidVolume())), u.time().unit("m³"))));
        rows.add(Door.phases(x.text("door.group.phases"), p == null ? StreamProps.Phases.NONE : p.phases(), x.t()));
        rows.add(Door.group(x.text("door.group.readings"), Door.meter(x.text("door.density"), p == null ? "" : SheetUnits.number(1, p.density()), "kg/m³"), Door.meter(x.text("door.viscosity"), p == null ? "" : SheetUnits.number(2, p.liquidMu() * 1e3), "mPa s"),
                Door.meter(x.text("door.mean_weight"), p == null ? "" : SheetUnits.number(1, p.weight()), "kg/kmol"), Door.meter(x.text("door.enthalpy"), p == null ? "" : SheetUnits.number(1, p.enthalpy() / 1e3), "kJ/kg")));
        String origin = from(x, stream);
        String status = view.said != null ? view.said : p == null ? x.text("door.status.not_solved") : origin == null ? x.text("door.status.open") : origin;
        boolean wired = stream.to() != null;
        return new Door(x.text(wired ? "door.stream" : "door.product"), List.of(), 0, status, p == null ? Palette.MUTED : Palette.ACCENT, false, List.of(rows), Map.of("name", stream.name()),
                contents(x, stream, view), List.of(Door.key("copy", x.text("door.copy"), p != null, x.text("hint.clipboard"))), new Door.Actions() {
            @Override public void entry(String key, String text) {
                if (key.equals("name")) x.editor().rename(stream.id(), text);
            }

            @Override public void button(String key) {
                if (!view.press(key) && key.equals("copy")) view.said = copy(x, stream);
            }
        });
    }
}
