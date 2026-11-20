package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Shared Overview layout for constructed drums and storage vessels. */
public final class VesselOverview {
    public static final int BODY_TOP = 76;
    private static final int EDGE = 8;
    private static final int GAP = 5;

    private VesselOverview() {}

    public static boolean supports(EquipmentShape.Kind kind) {
        return kind == EquipmentShape.Kind.DRUM || kind == EquipmentShape.Kind.TANK || kind == EquipmentShape.Kind.SPHERE;
    }

    public record Layout(Rect readings, Rect figure, Rect composition, @Nullable Rect vesselTab, @Nullable Rect readingsTab) {
        public boolean compact() { return vesselTab != null; }
    }

    public static Layout layout(int width, int height) {
        int bottom = Math.max(BODY_TOP, height - 51);
        int bodyHeight = bottom - BODY_TOP;
        if (width < 424) {
            int sideWidth = 111;
            var side = new Rect(EDGE, BODY_TOP + 18, sideWidth, Math.max(0, bodyHeight - 18));
            var composition = new Rect(side.right() + GAP, BODY_TOP, width - side.right() - GAP - EDGE, bodyHeight);
            return new Layout(side, side, composition, new Rect(EDGE, BODY_TOP, 54, 15), new Rect(65, BODY_TOP, 54, 15));
        }
        var readings = new Rect(EDGE, BODY_TOP, 124, bodyHeight);
        int figureWidth = 120 + Math.min(48, Math.max(0, width - 464) / 3);
        var figure = new Rect(readings.right() + GAP, BODY_TOP, figureWidth, bodyHeight);
        var composition = new Rect(figure.right() + GAP, BODY_TOP, width - figure.right() - GAP - EDGE, bodyHeight);
        return new Layout(readings, figure, composition, null, null);
    }

    /** The left pane groups have a stable order while live values and draft controls change. */
    public static List<Column.Row> rows(DeviceMeters meters, List<Column.Row> accessories,
                                        @Nullable DeviceColumn.Wall wall, HeatControlColumn.Texts texts) {
        var rows = new ArrayList<Column.Row>();
        var readings = new ArrayList<Column.Row>();
        for (var meter : meters.meters()) {
            String key = switch (meter.key()) {
                case "temperature" -> "overview.temperature_short";
                case "top_pressure" -> "overview.top_pressure_short";
                case "bottom_pressure" -> "overview.base_pressure_short";
                default -> null;
            };
            if (key != null) readings.add(new Column.Reading("reading:" + meter.key(), texts.get(key),
                    meter.value(), meter.unit(), meter.hint()));
        }
        rows.add(new Column.Group(texts.get("device_group.readings"), null, readings));
        rows.addAll(accessories);
        var integrity = meters.data().view().integrity();
        if (wall != null && integrity != null) {
            var base = DeviceColumn.integrity(wall, texts.get("overview.corrosion"), "wall:", texts);
            var condition = new ArrayList<Column.Row>(base.rows());
            condition.removeFirst();
            condition.add(1, new Column.Reading("wall:used", texts.get("overview.wall_used"),
                    DeviceMeters.value(100 * integrity.usedShare()), "%", texts.get("overview.wall_used.hint")));
            rows.add(new Column.Group(base.title(), base.hint(), condition));
        }
        if (!meters.carried().isEmpty()) rows.add(DeviceColumn.carryOver(meters.carried(), texts));
        return List.copyOf(rows);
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
