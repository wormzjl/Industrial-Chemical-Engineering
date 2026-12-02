package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Format;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.fluid.SubstationView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * An electrical substation's own page (batch 2026-12-01-control-system, brief 18, step 6), on the machine page's frame
 * ({@link MachineOverview#layout}): one Readings group on the door (stored energy, charge, power to the circuit), the
 * nameplate and the battery cabinets' charge on the glass, the status word on the message display. No entry and no switch,
 * so a reader and an editor see the same page. Minecraft-free, so the gates and the render tool place the rows the screen
 * draws.
 */
public final class SubstationColumn {
    /** The keys' prefix under {@code gui.icheme.}. */
    public static final String KEY = "substation.";
    /** Below this net power either way, W, the page reads IDLE. */
    public static final double IDLE = 1;

    private SubstationColumn() {
    }

    /** The status word on the message display: an alarm first (in this order), else which way the power goes. */
    public enum Status {
        NO_POWER, LEVEL_LOW, OVER_CAPACITY, CHARGING, DISCHARGING, IDLE;

        /** Whether it shows in the warning tone: the three alarms. */
        public boolean warns() {
            return ordinal() <= OVER_CAPACITY.ordinal();
        }

        public String key() {
            return KEY + "status." + name().toLowerCase(Locale.ROOT);
        }
    }

    public static Status status(SubstationView v) {
        if (v.noPower()) return Status.NO_POWER;
        if (v.levelLow()) return Status.LEVEL_LOW;
        if (v.overCapacity()) return Status.OVER_CAPACITY;
        if (v.power() >= IDLE) return Status.DISCHARGING;
        if (v.power() <= -IDLE) return Status.CHARGING;
        return Status.IDLE;
    }

    /** What the door shows, formatted: stored energy (MJ), charge (%), power to the circuit (kW); a dash for each before the first view. */
    public record Input(String stored, String charge, String power) {
        public static final Input WAITING = new Input("—", "—", "—");
    }

    public static Input input(@Nullable SubstationView v) {
        if (v == null) return Input.WAITING;
        return new Input(value(v.stored() / 1e6), value(100 * v.charge()), value(v.power() / 1000));
    }

    /**
     * A meter's value: one decimal below 1000, whole from there, so the largest substation's (189000 MJ, -630000 kW) stays
     * whole in its box.
     */
    static String value(double v) {
        return Math.abs(v) >= 1000 ? String.format(Locale.ROOT, "%.0f", v) : Format.number(v);
    }

    public static List<Column.Row> rows(Input in, HeatControlColumn.Texts t) {
        return List.of(new Column.Group(t.get(KEY + "readings"), null, List.of(
                new Column.Reading("meter:stored", t.get(KEY + "stored"), in.stored(), "MJ", t.get(KEY + "stored.hint")),
                new Column.Reading("meter:charge", t.get(KEY + "charge"), in.charge(), "%", t.get(KEY + "charge.hint")),
                new Column.Reading("meter:power", t.get(KEY + "power"), in.power(), "kW", t.get(KEY + "power.hint")))));
    }

    /** The nameplate on the glass, label and value: the rated power, the capacity and how long a full buffer carries the rated power. */
    public static List<String[]> nameplate(SubstationView v, HeatControlColumn.Texts t) {
        var lines = new ArrayList<String[]>();
        lines.add(new String[]{t.get(KEY + "rating"), Format.number(v.ratedPower() / 1e6) + " MW"});
        lines.add(new String[]{t.get(KEY + "capacity"), value(v.capacity() / 1e6) + " MJ"});
        lines.add(new String[]{t.get(KEY + "duration"), Format.number(v.capacity() / v.ratedPower() / 60) + " min"});
        return lines;
    }

    /**
     * The glass: three battery cabinets filled to the charge (in the warning tone while an alarm stands), and beside or
     * under them the nameplate; before the first view, the cabinets empty and nothing else.
     */
    public static void draw(Canvas canvas, MachineOverview.Layout layout, int offset, @Nullable SubstationView view, HeatControlColumn.Texts texts) {
        if (view == null) {
            canvas.batch(() -> cabinets(canvas, layout.viewport(), 0, Palette.LINE));
            return;
        }
        var diagram = layout.diagram().moved(0, -offset);
        var details = layout.details().moved(0, -offset);
        canvas.clip(layout.viewport());
        canvas.batch(() -> {
            if (diagram.y() == details.y()) canvas.vLine(diagram.right() + 5, diagram.y(), diagram.bottom(), Palette.LINE);
            else canvas.hLine(diagram.x(), diagram.right() - 1, diagram.bottom() + 5, Palette.LINE);
            cabinets(canvas, diagram, view.charge(), status(view).warns() ? Palette.WARN : Palette.ACCENT);
            MachineOverview.drawNameplate(canvas, details, nameplate(view, texts), texts.get(MachineColumn.KEY + "nameplate"));
        });
        canvas.unclip();
    }

    /** Three cabinets on a slab, centred in {@code box}, each filled from its foot to {@code charge} of its height. */
    static void cabinets(Canvas canvas, Rect box, double charge, int colour) {
        int w = 16, h = 40, gap = 5;
        int x = box.x() + box.w() / 2 - (3 * w + 2 * gap) / 2, y = box.y() + box.h() / 2 - h / 2;
        int fill = (int) Math.round((h - 4) * Math.clamp(charge, 0, 1));
        for (int i = 0; i < 3; i++) {
            int left = x + i * (w + gap);
            canvas.fill(left, y, left + w, y + h, Palette.PANEL);
            canvas.outline(left, y, w, h, Palette.MUTED);
            if (fill > 0) canvas.fill(left + 2, y + h - 2 - fill, left + w - 2, y + h - 2, colour);
        }
        canvas.fill(x - 6, y + h + 3, x + 3 * w + 2 * gap + 6, y + h + 6, Palette.LINE);
    }
}
