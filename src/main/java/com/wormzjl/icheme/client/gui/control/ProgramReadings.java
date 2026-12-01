package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import com.wormzjl.icheme.science.control.Wire;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * What a reading and a handle carry, as the Program page offers them (batch 2026-12-01-control-system, brief 5): a reading reads
 * in its unit's dimension, its second unit's, and as a plain number where its own is numeric, as the server reads a tag
 * ({@code ProgramRun.unit}). No Minecraft class.
 */
public final class ProgramReadings {
    private ProgramReadings() {}

    /** The dimension of a reading in {@code unit}: the server's {@code ControlTemplates.dimension}. */
    public static Dimension dimension(Sensor.Unit unit) {
        return switch (unit) {
            case ABSOLUTE_PASCAL -> Dimension.PRESSURE;
            case KELVIN -> Dimension.TEMPERATURE;
            case KILOGRAM_PER_SECOND -> Dimension.MASS_FLOW;
            case CUBIC_METRE_PER_SECOND -> Dimension.VOLUME_FLOW;
            case METRE -> Dimension.LEVEL;
            case HEIGHT_PERCENT -> Dimension.LEVEL_SHARE;
            case REVOLUTIONS_PER_MINUTE -> Dimension.SPEED;
            case STATE -> Dimension.STATE;
            case INDEX -> Dimension.NUMBER;
            case WATT -> Dimension.POWER;
            case FRACTION -> Dimension.FRACTION;
        };
    }

    /** The dimensions a reading in {@code unit} (and {@code second}, empty: none) offers; empty where the unit is unknown. */
    public static List<Dimension> offered(String unit, String second) {
        var out = new ArrayList<Dimension>();
        try {
            out.add(dimension(Sensor.Unit.valueOf(unit)));
        } catch (IllegalArgumentException unknown) {
            return List.of();
        }
        try {
            if (!second.isEmpty()) {
                var d = dimension(Sensor.Unit.valueOf(second));
                if (!out.contains(d)) out.add(d);
            }
        } catch (IllegalArgumentException unknown) {
            // A second unit the client does not know adds nothing.
        }
        if (out.getFirst().numeric() && !out.contains(Dimension.NUMBER)) out.add(Dimension.NUMBER);
        return List.copyOf(out);
    }

    /** A reading's ID, its label's first word ({@code L-0007} of {@code L-0007 Hot tank level}): what a tag block shows on the glass. */
    public static String id(String label) {
        var s = label.strip();
        int space = s.indexOf(' ');
        return space < 0 ? s : s.substring(0, space);
    }

    /** A handle kind's word key under {@code gui.icheme.}. */
    public static String kindKey(ControlOutput.Kind kind) {
        return ProgramPage.KEY + "output_kind." + kind.name().toLowerCase(Locale.ROOT);
    }

    /**
     * The catalog a draft is checked against before Apply: the readings the view lists ({@code listed}, in their offered
     * dimensions); a reading the page does not list now (another device page) in the dimension its block asks for, never a
     * template's part still to pick; the handles the draft's handle blocks name.
     */
    public static ProgramCompiler.Catalog catalog(Map<UUID, List<Dimension>> listed, ProgramDraft draft) {
        var readings = new HashMap<>(listed);
        for (var node : draft.nodes())
            if (node.block() instanceof Block.Tag t && !t.tag().equals(BlockKinds.UNPICKED) && !readings.containsKey(t.tag()))
                readings.put(t.tag(), List.of(t.dimension()));
        var handles = new HashMap<UUID, Dimension>();
        for (var node : draft.nodes()) if (node.handle() != null) handles.put(node.handle().id(), node.handle().dimension());
        return ProgramDraft.catalog(readings, handles);
    }

    /**
     * The dimension a pick of a reading offering {@code offered} gives tag block {@code t}: the one the block asks for (a
     * template's, or one chosen before) where the reading offers it and it is not a plain number, else the reading's own.
     */
    public static Dimension pickDimension(Block.Tag t, List<Dimension> offered) {
        if (offered.isEmpty()) return t.dimension();
        return offered.contains(t.dimension()) && t.dimension() != Dimension.NUMBER ? t.dimension() : offered.getFirst();
    }

    /**
     * The dimension block {@code id}'s first input carries in {@code draft}, or null where it has none or it is not known. Only
     * the blocks upstream of that input are compiled, and a reading the catalog does not know reads as its block asks: a
     * refusal elsewhere in the draft leaves the entry's unit known.
     */
    public static @Nullable Dimension in(ProgramDraft draft, String id, ProgramCompiler.Catalog catalog) {
        var wire = draft.into(id, 0);
        if (wire == null) return null;
        var upstream = new LinkedHashSet<String>();
        var open = new ArrayDeque<String>();
        open.add(wire.from());
        while (!open.isEmpty()) {
            var at = open.poll();
            if (!upstream.add(at)) continue;
            for (var w : draft.wires()) if (w.to().equals(at)) open.add(w.from());
        }
        var blocks = new ArrayList<Block>();
        for (var node : draft.nodes()) if (upstream.contains(node.id())) blocks.add(node.block());
        var wires = new ArrayList<Wire>();
        for (var w : draft.wires()) if (upstream.contains(w.to()) && upstream.contains(w.from())) wires.add(w);
        var lenient = new ProgramCompiler.Catalog() {
            @Override
            public Dimension tag(UUID tag, Dimension asked) {
                var known = catalog.tag(tag, asked);
                return known != null ? known : asked;
            }

            @Override
            public Dimension handle(UUID handle) {
                var known = catalog.handle(handle);
                return known != null ? known : Dimension.NUMBER;
            }
        };
        try {
            var compiled = ProgramCompiler.compile(new Program(blocks, wires), lenient);
            var list = compiled.program().blocks();
            for (int i = 0; i < list.size(); i++)
                if (list.get(i).id().equals(wire.from())) {
                    var outs = compiled.dimensions().get(i);
                    return wire.out() < outs.size() ? outs.get(wire.out()) : null;
                }
        } catch (ProgramCompiler.Refused refused) {
            // An upstream block refuses (an input unwired, a dimension mismatch): the entry's unit is not known yet.
        }
        return null;
    }

    /** Whether a reading block or a handle block picks with the reading picker (true) or the handle picker (false). */
    public static boolean readingPicker(Block block) {
        return block instanceof Block.Tag;
    }
}
