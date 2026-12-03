package com.wormzjl.icheme.client.gui.tutorial.cards;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.control.ProgramDiagram;
import com.wormzjl.icheme.client.gui.control.ProgramDraft;
import com.wormzjl.icheme.client.gui.control.ProgramReadings;
import com.wormzjl.icheme.client.gui.control.ProgramTemplates;
import com.wormzjl.icheme.client.gui.control.ProgramUnits;
import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.control.Signal;
import com.wormzjl.icheme.science.control.Wire;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * The worked control cases of the Field Guide (batch 2026-12-01-control-system, brief 19; plan section 11): one card class, five
 * names. Each is the Program page's own diagram ({@link ProgramDiagram}) of one case's program, its readings and handles picked
 * with example ids, and the values of a real scan on its wires at two or three moments, chosen by a stepped slider. The draft is
 * built and compiled once, in the constructor, and each moment is one {@link Scan#run} on the moment's readings and the stated
 * answer of each {@code Hold}, its memory the one the moment before returned: only the blocks' arithmetic is computed, a hold's
 * answer is stated, not a law. Under the diagram, the moment's one sentence.
 */
public final class ControlCase implements Card {
    public static final String CASCADE = "control_cascade", RATIO = "control_ratio", OVERRIDE = "control_override", FILTER = "control_filter",
            COMPENSATED = "control_compensated";
    /** The five names, in the guide's order. */
    public static final List<String> NAMES = List.of(CASCADE, RATIO, OVERRIDE, FILTER, COMPENSATED);
    /** The slider's label, every case's. */
    public static final String MOMENT_KEY = "tutorial.icheme.card.control_case.moment";
    /** A scan's time, s (the control cadence). */
    static final double SCAN_SECONDS = 5;

    /** The example readings' ids, by label. */
    static final UUID FT_0001 = new UUID(19, 1), FT_0005 = new UUID(19, 5), PT_0003 = new UUID(19, 3), PT_0004 = new UUID(19, 4),
            PT_0009 = new UUID(19, 9), LT_0007 = new UUID(19, 7), TT_0012 = new UUID(19, 12), TT_0015 = new UUID(19, 15);
    static final Map<UUID, String> READINGS = Map.of(FT_0001, "FT-0001", FT_0005, "FT-0005", PT_0003, "PT-0003", PT_0004, "PT-0004",
            PT_0009, "PT-0009", LT_0007, "LT-0007", TT_0012, "TT-0012", TT_0015, "TT-0015");
    /** The example handles: control valves on mass flow, the filter's two pairs of shutoff valves. */
    static final ControlOutput FV_0002 = ControlOutput.of(2, ControlOutput.Kind.VALVE_MASS_FLOW), FV_0004 = ControlOutput.of(4, ControlOutput.Kind.VALVE_MASS_FLOW),
            FV_0005 = ControlOutput.of(5, ControlOutput.Kind.VALVE_MASS_FLOW), XV_0031 = ControlOutput.of(31, ControlOutput.Kind.VALVE_SWITCH),
            XV_0032 = ControlOutput.of(32, ControlOutput.Kind.VALVE_SWITCH);
    static final Map<Long, String> HOSTS = Map.of(2L, "FV-0002", 4L, "FV-0004", 5L, "FV-0005", 31L, "XV-0031", 32L, "XV-0032");

    /** One moment: the readings (SI, by reading) and each hold's stated answer (by block id, in the hold's own dimension). */
    public record Moment(Map<UUID, Double> readings, Map<String, Double> answers) {}

    private final String name;
    private final ProgramDraft draft;
    private final List<Moment> moments;
    private final List<Scan.Result> results = new ArrayList<>();

    /** The case named {@code name}: its draft built and compiled, its moments scanned in order. */
    public ControlCase(String name) {
        this.name = name;
        this.draft = draft(name);
        this.moments = moments(name);
        var compiled = ProgramCompiler.compile(draft.program(), catalog(draft));
        var memory = Scan.Memory.EMPTY;
        for (var moment : moments) {
            var result = Scan.run(compiled, inputs(moment), memory, SCAN_SECONDS);
            results.add(result);
            memory = result.memory();
        }
    }

    public String name() {
        return name;
    }

    public ProgramDraft draft() {
        return draft;
    }

    public List<Moment> moments() {
        return moments;
    }

    /** Each moment's scan, in order. */
    public List<Scan.Result> results() {
        return List.copyOf(results);
    }

    /** The draft of case {@code name}: a template's blocks, ids and places with its parts picked, or case 5's own. */
    static ProgramDraft draft(String name) {
        return switch (name) {
            case CASCADE -> roomy(ProgramTemplates.of(ProgramTemplates.Template.CASCADE, Map.of("pv", TT_0012, "flow", FT_0005), Map.of("out", FV_0005)));
            case RATIO -> spaced(ProgramTemplates.of(ProgramTemplates.Template.RATIO, Map.of("wild", FT_0001), Map.of("out", FV_0002)), RATIO_SPACING);
            case OVERRIDE -> roomy(ProgramTemplates.of(ProgramTemplates.Template.OVERRIDE, Map.of("level", LT_0007, "temp", TT_0012), Map.of("out", FV_0004)));
            case FILTER -> shifted(spaced(ProgramTemplates.of(ProgramTemplates.Template.FILTER, Map.of("p1", PT_0003, "p2", PT_0004), Map.of("vb", XV_0031, "va", XV_0032)), FILTER_SPACING), FILTER_ROOM);
            case COMPENSATED -> roomy(compensated());
            default -> throw new IllegalArgumentException("No control case " + name);
        };
    }

    /** The share of the filter template's spacing across the card: its blocks stand closer, so its diagram keeps its texts. */
    static final double FILTER_SPACING = .85;

    /** How much further right the filter's blocks stand after the template's spacing is shared: the pressures' values ("1.7000 bar")
     * find room before the subtraction, and the limit's before the comparison. */
    static final Map<String, Integer> FILTER_ROOM = Map.of("dp", 30, "lim", 30, "cmp", 80, "rst", 80, "lat", 80, "vb", 80, "inv", 80, "va", 80);

    /** {@code draft} with each block of {@code room} that much further right (the other places, blocks and wires unchanged). */
    static ProgramDraft shifted(ProgramDraft draft, Map<String, Integer> room) {
        var nodes = new ArrayList<ProgramDraft.Node>();
        for (var node : draft.nodes()) nodes.add(node.at(node.x() + room.getOrDefault(node.id(), 0), node.y()));
        return new ProgramDraft(draft.enabled(), nodes, draft.wires());
    }

    /** The share of the ratio template's spacing across the card: its blocks stand wider apart, so a flow's value ("144 000 kg/h") finds
     * room between them; at the template's own spacing the painter finds none and draws no value. */
    static final double RATIO_SPACING = 1.25;

    /** How much further right a case's valve handle stands than its template places it: a flow's value on the last wire
     * ("14 400 kg/h") finds room between the hold and the handle. */
    static final int HANDLE_ROOM = 30;

    /** {@code draft} with every handle block {@link #HANDLE_ROOM} further right (the other places, blocks and wires unchanged). */
    static ProgramDraft roomy(ProgramDraft draft) {
        var nodes = new ArrayList<ProgramDraft.Node>();
        for (var node : draft.nodes()) nodes.add(node.block() instanceof Block.Handle ? node.at(node.x() + HANDLE_ROOM, node.y()) : node);
        return new ProgramDraft(draft.enabled(), nodes, draft.wires());
    }

    /** {@code draft} with every block's x at {@code share} of its own (the template's places; its y, blocks and wires unchanged). */
    static ProgramDraft spaced(ProgramDraft draft, double share) {
        var nodes = new ArrayList<ProgramDraft.Node>();
        for (var node : draft.nodes()) nodes.add(node.at((int) Math.round(node.x() * share), node.y()));
        return new ProgramDraft(draft.enabled(), nodes, draft.wires());
    }

    /**
     * Case 5, the pressure-compensated tray temperature (plan section 11, case 3): the column's pressure through a straight line
     * is the tray hold's set point, T = 380 K + 3e-5 K/Pa × (P − 150 000 Pa); the hold writes the reflux valve's flow. Its blocks
     * stand as the cascade template spaces its own, the measured temperature above so that no two wires cross.
     */
    static ProgramDraft compensated() {
        var nodes = List.of(
                new ProgramDraft.Node(new Block.Tag("p", PT_0009, Dimension.PRESSURE), 0, 82, null),
                new ProgramDraft.Node(new Block.Linear("line", 3e-5, 375.5, Dimension.TEMPERATURE), 120, 70, null),
                new ProgramDraft.Node(new Block.Tag("pv", TT_0015, Dimension.TEMPERATURE), 120, 0, null),
                new ProgramDraft.Node(new Block.Hold("hold", Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Block.Hold.Action.AUTO, Dimension.MASS_FLOW), 240, 30, null),
                new ProgramDraft.Node(new Block.Handle("out", FV_0005.id(), Block.Handle.Fail.HOLD, 0), 350, 42, FV_0005));
        var wires = List.of(new Wire("p", 0, "line", 0), new Wire("pv", 0, "hold", 0), new Wire("line", 0, "hold", 1), new Wire("hold", 0, "out", 0));
        return new ProgramDraft(true, nodes, wires);
    }

    /** The moments of case {@code name}: readings in SI and each hold's stated answer (brief 19, section 4.3's table). */
    static List<Moment> moments(String name) {
        return switch (name) {
            case CASCADE -> List.of(
                    new Moment(Map.of(TT_0012, 350.0, FT_0005, 4.0), Map.of("outer", 4.0, "inner", 4.0)),
                    new Moment(Map.of(TT_0012, 352.0, FT_0005, 4.0), Map.of("outer", 4.6, "inner", 4.6)));
            case RATIO -> List.of(new Moment(Map.of(FT_0001, 40.0), Map.of()), new Moment(Map.of(FT_0001, 30.0), Map.of()));
            case OVERRIDE -> List.of(
                    new Moment(Map.of(LT_0007, 60.0, TT_0012, 340.0), Map.of("guard", 9.0, "main", 6.0)),
                    new Moment(Map.of(LT_0007, 22.0, TT_0012, 340.0), Map.of("guard", 2.5, "main", 6.0)));
            case FILTER -> List.of(
                    new Moment(Map.of(PT_0003, 320e3, PT_0004, 300e3), Map.of()),
                    new Moment(Map.of(PT_0003, 360e3, PT_0004, 300e3), Map.of()),
                    new Moment(Map.of(PT_0003, 320e3, PT_0004, 300e3), Map.of()));
            case COMPENSATED -> List.of(
                    new Moment(Map.of(PT_0009, 150e3, TT_0015, 380.0), Map.of("hold", 4.0)),
                    new Moment(Map.of(PT_0009, 170e3, TT_0015, 380.0), Map.of("hold", 3.7)));
            default -> throw new IllegalArgumentException("No control case " + name);
        };
    }

    /** The catalog the draft compiles against: its readings in the dimensions its tag blocks ask, its handles in theirs. */
    static ProgramCompiler.Catalog catalog(ProgramDraft draft) {
        var tags = new HashMap<UUID, List<Dimension>>();
        var handles = new HashMap<UUID, Dimension>();
        for (var node : draft.nodes()) {
            if (node.block() instanceof Block.Tag t) tags.put(t.tag(), List.of(t.dimension()));
            if (node.handle() != null) handles.put(node.handle().id(), node.handle().dimension());
        }
        return ProgramDraft.catalog(tags, handles);
    }

    /** What a moment's scan reads: its readings, and each hold's stated answer in the hold's dimension. */
    static Scan.Inputs inputs(Moment moment) {
        return new Scan.Inputs() {
            @Override
            public Signal tag(UUID tag, Dimension asked) {
                var v = moment.readings().get(tag);
                return v == null ? null : Signal.of(v, asked);
            }

            @Override
            public Scan.Regulator regulator() {
                return (block, pv, sp, cells) -> {
                    var answer = moment.answers().get(block.id());
                    return answer == null ? Scan.Regulated.refusal("NO ANSWER", block.out()) : Scan.Regulated.of(Signal.of(answer, block.out()));
                };
            }
        };
    }

    @Override
    public String captionKey() {
        return "tutorial.icheme.card." + name;
    }

    @Override
    public Control control() {
        return Control.SLIDER;
    }

    @Override
    public String controlKey() {
        return MOMENT_KEY;
    }

    /** A program's diagram takes the glass's whole width. */
    @Override
    public boolean wide() {
        return true;
    }

    @Override
    public int steps() {
        return moments.size();
    }

    @Override
    public List<String> textKeys() {
        var out = new ArrayList<String>();
        for (int i = 1; i <= moments.size(); i++) out.add(captionKey() + ".s" + i);
        return out;
    }

    /** The moment at the slider's {@code control}, from 0. */
    public int moment(double control) {
        return (int) Math.round(stepped(control) * (moments.size() - 1));
    }

    /** Moment {@code k}'s values by block id, as the diagram takes them. */
    public Map<String, List<ProgramDiagram.Value>> values(int k) {
        var out = new LinkedHashMap<String, List<ProgramDiagram.Value>>();
        for (var e : results.get(k).values().entrySet()) {
            var list = new ArrayList<ProgramDiagram.Value>();
            for (var s : e.getValue()) list.add(s == null ? null : new ProgramDiagram.Value(s.value(), s.good(), s.dimension()));
            out.put(e.getKey(), list);
        }
        return out;
    }

    /** The glass's words: the example ids, a handle by its host and the page's own kind word, a text under {@code gui.icheme.}. */
    static ProgramDiagram.Names names(Function<String, String> tr) {
        return new ProgramDiagram.Names() {
            @Override
            public String reading(UUID tag) {
                return READINGS.getOrDefault(tag, "?");
            }

            @Override
            public String handle(ControlOutput output) {
                return HOSTS.getOrDefault(output.host(), "?") + " " + text(ProgramReadings.kindKey(output.kind()));
            }

            @Override
            public String text(String key) {
                return tr.apply("gui.icheme." + key);
            }
        };
    }

    /** Where the card's parts stand in {@code area}: the diagram, fitted into its box, and the sentence's lines under it. */
    public record Layout(ProgramDiagram diagram, ProgramDiagram.Frame frame, Rect box, List<String> sentence, int sentenceY) {}

    /** The card's layout in {@code area} at moment {@code k}, in {@code units}. */
    public Layout layout(Rect area, Measure m, Function<String, String> tr, ProgramUnits units, int k) {
        var sentence = m.wrap(tr.apply(captionKey() + ".s" + (k + 1)), area.w() - 8);
        int sentenceY = area.bottom() - 2 - sentence.size() * Measure.LINE;
        var box = new Rect(area.x() + 2, area.y() + 2, area.w() - 4, Math.max(10, sentenceY - 4 - area.y() - 2));
        var diagram = new ProgramDiagram(new ProgramDiagram.Input(draft, draft, values(k), names(tr), units, Set.of(), null, null), m);
        return new Layout(diagram, fit(diagram.bounds(), box), box, sentence, sentenceY);
    }

    /** The frame that shows {@code sheet} (design px) whole in {@code box}, centred, never above zoom 1. */
    static ProgramDiagram.Frame fit(Rect sheet, Rect box) {
        int room = 4;
        double zoom = Math.min(1, Math.min((double) (box.w() - 2 * room) / sheet.w(), (double) (box.h() - 2 * room) / sheet.h()));
        int ox = (int) Math.round(box.x() + (box.w() - sheet.w() * zoom) / 2 - sheet.x() * zoom);
        int oy = (int) Math.round(box.y() + (box.h() - sheet.h() * zoom) / 2 - sheet.y() * zoom);
        return new ProgramDiagram.Frame(ox, oy, zoom);
    }

    @Override
    public void draw(Canvas c, Rect area, State state, Skin skin, Function<String, String> tr) {
        var l = layout(area, c.measure(), tr, state.units(), moment(state.control()));
        c.batch(() -> l.diagram().draw(c, l.frame()));
        for (int i = 0; i < l.sentence().size(); i++) c.text(l.sentence().get(i), area.x() + 4, l.sentenceY() + i * Measure.LINE, Palette.TEXT);
    }
}
