package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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

    /** The dimension block {@code id}'s first input carries in {@code draft}, or null where it has none or the draft does not compile. */
    public static @Nullable Dimension in(ProgramDraft draft, String id, ProgramCompiler.Catalog catalog) {
        var wire = draft.into(id, 0);
        if (wire == null) return null;
        try {
            var compiled = ProgramCompiler.compile(draft.program(), catalog);
            var blocks = compiled.program().blocks();
            for (int i = 0; i < blocks.size(); i++)
                if (blocks.get(i).id().equals(wire.from())) {
                    var outs = compiled.dimensions().get(i);
                    return wire.out() < outs.size() ? outs.get(wire.out()) : null;
                }
        } catch (ProgramCompiler.Refused refused) {
            // Not known until the draft compiles.
        }
        return null;
    }

    /** Whether a reading block or a handle block picks with the reading picker (true) or the handle picker (false). */
    public static boolean readingPicker(Block block) {
        return block instanceof Block.Tag;
    }
}
