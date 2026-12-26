package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Equipment Overview layout and the vessel readings and accessories. */
public final class VesselOverview {
    public static final int BODY_TOP = 76;
    private static final int EDGE = 8;
    private static final int GAP = 5;
    /**
     * The readings' width where the three panes stand side by side: beside its bar, a label has 68 px, so "temperature" and
     * "Through-flow" stand whole beside their boxes (owner, 2026-12-25: "Sweep other GUI and apply fix accordingly").
     */
    static final int READINGS_WIDTH = 166;
    private static final int COMPACT_READINGS_WIDTH = 124;
    /** The three panes stand side by side from this width and a figure's on; a narrower screen shows two, with tabs. */
    static final int PANES = 331;
    /** The composition glass's least width beside two panes: a narrower one breaks a number such as 441.900 over two lines. */
    static final int COMPOSITION_LEAST = 136;
    static final int FIGURE_WIDTH = 114;
    /**
     * A shell boiler's and a steam kettle's figure, px (batch 2026-12-09-boiler-revision, D5, decision B): the elevation is
     * long and low, and the composition's compact form takes the 18 px it gives up at 464 px.
     */
    static final int BOILER_FIGURE_WIDTH = 132;
    /** Fits full-size unit fragments such as kmol and /min. */
    private static final int UNIT_WIDTH = 24;

    private VesselOverview() {}

    /** The vessels this Overview draws: the drum, the storage tank, the sphere and the desalter (owner, 2026-12-01). */
    public static boolean supports(EquipmentShape.Kind kind) {
        return kind == EquipmentShape.Kind.DRUM || kind == EquipmentShape.Kind.TANK || kind == EquipmentShape.Kind.SPHERE
                || kind == EquipmentShape.Kind.DESALTER;
    }

    public record Layout(Rect readings, Rect figure, Rect composition, @Nullable Rect vesselTab, @Nullable Rect readingsTab) {
        public boolean compact() { return vesselTab != null; }
    }

    public static Layout layout(int width, int height) {
        return layout(width, height, FIGURE_WIDTH);
    }

    /** A shell boiler's or a steam kettle's Overview: its wider figure ({@link #BOILER_FIGURE_WIDTH}). */
    public static Layout boiler(int width, int height) {
        return layout(width, height, BOILER_FIGURE_WIDTH);
    }

    static Layout layout(int width, int height, int figureBaseWidth) {
        return layout(width, height, figureBaseWidth, COMPACT_READINGS_WIDTH);
    }

    static Layout layout(int width, int height, int figureBaseWidth, int compactReadingsWidth) {
        int bottom = Math.max(BODY_TOP, height - 51);
        int bodyHeight = bottom - BODY_TOP;
        if (width < PANES + figureBaseWidth) {
            var side = new Rect(EDGE, BODY_TOP + 18, compactReadingsWidth, Math.max(0, bodyHeight - 18));
            var composition = new Rect(side.right() + GAP, BODY_TOP, width - side.right() - GAP - EDGE, bodyHeight);
            int tabGap = 3;
            int vesselWidth = (side.w() - tabGap) / 2;
            var vessel = new Rect(side.x(), BODY_TOP, vesselWidth, 15);
            var readings = new Rect(vessel.right() + tabGap, BODY_TOP, side.right() - vessel.right() - tabGap, 15);
            return new Layout(side, side, composition, vessel, readings);
        }
        int readingsWidth = READINGS_WIDTH + Math.min(16, Math.max(0, width - 464) / 8);
        var readings = new Rect(EDGE, BODY_TOP, readingsWidth, bodyHeight);
        int figureWidth = figureBaseWidth + Math.min(48, Math.max(0, width - 464) / 3);
        var figure = new Rect(readings.right() + GAP, BODY_TOP, figureWidth, bodyHeight);
        var composition = new Rect(figure.right() + GAP, BODY_TOP, width - figure.right() - GAP - EDGE, bodyHeight);
        return new Layout(readings, figure, composition, null, null);
    }

    /** The left pane groups have a stable order while live values and draft controls change. */
    public static List<Column.Row> rows(DeviceMeters meters, List<Column.Row> accessories,
                                        @Nullable DeviceColumn.Wall wall, HeatControlColumn.Texts texts) {
        return rows(meters, List.of(), List.of(), accessories, List.of(), wall, texts);
    }

    /**
     * A desalter's pane (owner, 2026-12-01: "Remove the desalting section", the controls and the readings "shouldn't be put
     * together", "put corrosion section to the bottom"): its valves' set points lead under Controls, then the Readings with
     * the interface it reads, its relief valve, the field's Power, the gas–liquid separation and the Corrosion. The salt in
     * and out is read on the crude streams' Contents.
     */
    public static List<Column.Row> desalter(DeviceMeters meters, List<Column.Row> controls, String interfaceHeight,
                                            List<Column.Row> accessories, @Nullable DeviceColumn.Power power,
                                            @Nullable DeviceColumn.Wall wall, HeatControlColumn.Texts texts) {
        var level = new Column.Reading("reading:interface", texts.get("interface_reading"), interfaceHeight, "m",
                texts.get("interface_reading.hint"));
        return rows(meters, controls, List.of(level), accessories,
                power == null ? List.of() : List.of(DeviceColumn.power(power, texts)), wall, texts);
    }

    private static List<Column.Row> rows(DeviceMeters meters, List<Column.Row> lead, List<Column.Row> moreReadings,
                                         List<Column.Row> accessories, List<Column.Row> plant,
                                         @Nullable DeviceColumn.Wall wall, HeatControlColumn.Texts texts) {
        var rows = new ArrayList<Column.Row>(lead);
        var readings = new ArrayList<Column.Row>();
        // Labels spelled out (owner, 2026-12-01: "shouldn't use simplifications in GUI"): the meters' own.
        for (var meter : meters.meters())
            if (List.of("temperature", "top_pressure", "bottom_pressure").contains(meter.key()))
                readings.add(new Column.Reading("reading:" + meter.key(), texts.get(meter.key()), meter.value(), meter.unit(), meter.hint()));
        readings.addAll(moreReadings);
        rows.add(new Column.Group(texts.get("device_group.readings"), null, readings));
        rows.addAll(accessories);
        rows.addAll(plant);
        var carried = meters.carried();
        rows.addAll(DeviceColumn.carryOver(carried, texts));
        var integrity = meters.data().view().integrity();
        if (wall != null && integrity != null) {
            rows.add(corrosion(wall, 100 * integrity.usedShare(), texts));
        }
        return alignedUnits(rows);
    }

    static Column.Group corrosion(DeviceColumn.Wall wall, double usedPercent, HeatControlColumn.Texts texts) {
        var base = DeviceColumn.integrity(wall, texts.get("overview.corrosion"), "wall:", texts);
        var condition = new ArrayList<>(base.rows());
        condition.removeFirst();
        condition.add(1, new Column.Reading("wall:used", texts.get("overview.wall_used"),
                DeviceMeters.value(usedPercent), "%", texts.get("overview.wall_used.hint")));
        return new Column.Group(base.title(), base.hint(), condition);
    }

    public static List<Column.Row> alignedUnits(List<Column.Row> rows) {
        return rows.stream().map(row -> row instanceof Column.Group group
                ? new Column.Group(group.title(), group.hint(), group.rows(), UNIT_WIDTH, true) : row).toList();
    }

    /** Keep the pressure on Readings and the independent settings under their own plates. */
    public static List<Column.Row> accessories(boolean canEdit, @Nullable Double blanketPressure, @Nullable Double reliefPressure,
                                                 @Nullable com.wormzjl.icheme.runtime.fluid.FluidView.Relief relief,
                                                 com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit pressureUnit,
                                                 com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit time,
                                                 HeatControlColumn.Texts texts) {
        List<Column.Row> blanketRows = List.of();
        if (blanketPressure != null) {
            var group = (Column.Group) DeviceColumn.blanketValve(canEdit, pressureUnit.symbol(), pressureUnit.number(blanketPressure), "—", texts).getFirst();
            String details = texts.get("accessory.blanket.pad", pressureUnit.number(blanketPressure), pressureUnit.symbol())
                    + "\n" + texts.get("accessory.blanket.vent",
                    pressureUnit.number(com.wormzjl.icheme.science.fluid.network.GasBlanket.ventPressure(blanketPressure)), pressureUnit.symbol())
                    + "\n" + texts.get("accessory.blanket.supply");
            blanketRows = List.of(new Column.Group(group.title(), details, List.of(group.rows().getFirst())));
        }
        List<Column.Row> safetyRows = List.of();
        if (reliefPressure != null) {
            var group = (Column.Group) DeviceColumn.reliefValve(canEdit, pressureUnit.symbol(), pressureUnit.number(reliefPressure),
                    null, relief == null ? "—" : DeviceMeters.value(time.display(relief.massFlow())), time.unit("kg"),
                    relief != null && relief.open(), texts).getFirst();
            var items = new ArrayList<Column.Row>(group.rows());
            if (relief == null) items.removeLast();
            safetyRows = List.of(new Column.Group(group.title(), texts.get("accessory.relief.hint") + "\n"
                    + texts.get("accessory.relief.note"), items));
        }
        return DeviceColumn.accessories(blanketRows, safetyRows);
    }
}
