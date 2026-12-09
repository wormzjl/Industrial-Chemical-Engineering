package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;

import java.util.ArrayList;
import java.util.List;

/**
 * The feeder screen's door (batch 2026-12-09-boiler-revision D8, the owner's pick A): a solid fire's three fuel slots and two
 * ash slots, the player's inventory and the fire's readings. The door is fixed, {@link #WIDTH} by {@link #HEIGHT}, because a
 * slot's place is fixed when the menu is built, on the server too; it fits the smallest window (320 by 240) less 8 px. Every
 * place is in door px from its top left. No Minecraft class: the menu, the screen, the gates and the render tool share it.
 */
public final class FeederLayout {
    private FeederLayout() {
    }

    public static final int WIDTH = 290, HEIGHT = 232;
    /** A slot's well: 18 px, its item 16 px drawn 1 px in. */
    public static final int SLOT = 18;
    /** The groups' top, under the title strip. */
    public static final int TOP = 30;
    /** The gap between two readings, so two-line labels read as one block each (main thread, 2026-12-09: 3 px or more). */
    public static final int ROW_GAP = 3;
    /** The inventory's label line; its grid starts {@link #LABEL} px under it, the hotbar {@link #HOTBAR_GAP} px under the grid. */
    public static final int INVENTORY = 139, LABEL = 11, HOTBAR_GAP = 4;
    public static final int FUEL = 3, ASH = 2;

    /** The Fuel group's frame and the Ash group's beside it. */
    public static final Rect FUEL_GROUP = new Rect(10, TOP, 66, 40), ASH_GROUP = new Rect(80, TOP, 48, 40);
    /** The readings' column: right of the Ash group to 10 px from the door's right. */
    public static final int READINGS_X = ASH_GROUP.right() + 6, READINGS_WIDTH = WIDTH - 10 - READINGS_X;
    /** The burning item's two lines, under the slot groups. */
    public static final int BURNING_X = 12, BURNING_Y = TOP + 48;

    /** Fuel slot {@code i}'s well. */
    public static Rect fuel(int i) {
        return new Rect(FUEL_GROUP.x() + 6 + i * SLOT, FUEL_GROUP.y() + 17, SLOT, SLOT);
    }

    /** Ash slot {@code i}'s well. */
    public static Rect ash(int i) {
        return new Rect(ASH_GROUP.x() + 6 + i * SLOT, ASH_GROUP.y() + 17, SLOT, SLOT);
    }

    /** The lamp under the fuel slot that burns next ({@code i}). */
    public static Rect lamp(int i) {
        var r = fuel(i);
        return new Rect(r.x() + 7, FUEL_GROUP.bottom() - 4, 4, 2);
    }

    /** The player's inventory slot {@code i} (0 to 26, three rows of nine; the game's slots 9 to 35). */
    public static Rect inventory(int i) {
        return new Rect(10 + (i % 9) * SLOT, INVENTORY + LABEL + (i / 9) * SLOT, SLOT, SLOT);
    }

    /** The hotbar's slot {@code i} (0 to 8). */
    public static Rect hotbar(int i) {
        return new Rect(10 + i * SLOT, INVENTORY + LABEL + 3 * SLOT + HOTBAR_GAP, SLOT, SLOT);
    }

    /** Every well, in the menu's slot order: the fuel slots, the ash slots, the inventory, the hotbar. */
    public static List<Rect> slots() {
        var out = new ArrayList<Rect>();
        for (int i = 0; i < FUEL; i++) out.add(fuel(i));
        for (int i = 0; i < ASH; i++) out.add(ash(i));
        for (int i = 0; i < 27; i++) out.add(inventory(i));
        for (int i = 0; i < 9; i++) out.add(hotbar(i));
        return out;
    }

    /**
     * What the readings show, formatted: the firing (% of the rating), the fuel left (h), the burning fuel's ash share (%) and
     * the ash pit's fill (%); a dash where the engine has none.
     */
    public record Input(String firing, String left, String ash, String pit) {
        public static final Input WAITING = new Input("—", "—", "—", "—");
    }

    /** {@code v}'s readings: the firing and the pit's fill in %, the fuel left in h, the ash share in %; dashes before the first view. */
    public static Input input(com.wormzjl.icheme.runtime.fluid.@org.jetbrains.annotations.Nullable FeederView v) {
        if (v == null) return Input.WAITING;
        return new Input(value(v.firing(), 100), value(v.secondsLeft(), 1 / 3600.), value(v.ashShare(), 100), value(v.pitFill(), 100));
    }

    /** A meter's value, {@code v} times {@code scale}: one decimal below 1000, whole from there; a dash for none. */
    static String value(Double v, double scale) {
        if (v == null) return "—";
        double x = v * scale;
        return Math.abs(x) >= 1000 ? String.format(java.util.Locale.ROOT, "%.0f", x) : com.wormzjl.icheme.client.gui.common.kit.Format.number(x);
    }

    /** The Fire group's readings, a {@link #ROW_GAP} between each two. Keys under {@code gui.icheme.fluid.}. */
    public static List<Column.Row> rows(Input in, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Reading("feeder:firing", t.get("feeder.firing"), in.firing(), "%", t.get("feeder.firing.hint")));
        rows.add(new Column.Gap(ROW_GAP));
        rows.add(new Column.Reading("feeder:left", t.get("feeder.left"), in.left(), "h", t.get("feeder.left.hint")));
        rows.add(new Column.Gap(ROW_GAP));
        rows.add(new Column.Reading("feeder:ash", t.get("feeder.ash"), in.ash(), "%", t.get("feeder.ash.hint")));
        rows.add(new Column.Gap(ROW_GAP));
        rows.add(new Column.Reading("feeder:pit", t.get("feeder.pit"), in.pit(), "%", t.get("feeder.pit.hint")));
        return List.of(new Column.Group(t.get("feeder.fire"), t.get("feeder.fire.hint"), rows));
    }

    /** The readings placed at their place on the door (offset by the door's {@code x}, {@code y}). */
    public static Column place(Input in, HeatControlColumn.Texts t, int x, int y, Measure m) {
        return Column.place(rows(in, t), x + READINGS_X, y + TOP, READINGS_WIDTH, m, Column.Metrics.COMPACT);
    }
}
