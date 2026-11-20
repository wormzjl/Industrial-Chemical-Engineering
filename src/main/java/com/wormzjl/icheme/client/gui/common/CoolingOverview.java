package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** The cooling equipment Overview's operator controls and accepted readings. */
public final class CoolingOverview {
    private static final String KEY = "overview.cooling.";
    private static final int FIGURE_WIDTH = 88;
    /** Fits kg/min and m²K/kW and keeps the same value slot in each group. */
    private static final int UNIT_WIDTH = 36;
    private static final String UNAVAILABLE = "—";

    private CoolingOverview() {}

    public record AirControls(boolean canEdit, boolean powerOn, HeatUnit.Mode mode, String temperatureUnit) {}

    public record TowerControls(boolean canEdit, boolean targetTemperature, String temperatureUnit) {}

    public static boolean supports(Kind kind) {
        return kind == Kind.AIR_COOLER || kind.coolingTower();
    }

    public static VesselOverview.Layout layout(int width, int height) {
        return VesselOverview.layout(width, height, FIGURE_WIDTH);
    }

    /** The coolers' process port as published for the completed interval, including accepted zero flow. */
    public static @Nullable FluidView.Port airPort(@Nullable FluidView view, Role role) {
        return view == null || view.intervalSeconds() <= 0 || view.heat() == null ? null : view.heat().port(role.name());
    }

    public static List<Column.Row> rows(Kind kind, DeviceMeters meters, @Nullable AirControls air,
                                        @Nullable TowerControls tower, @Nullable DeviceColumn.Wall wall,
                                        HeatControlColumn.Texts texts) {
        var rows = new ArrayList<Column.Row>();
        var view = meters.data().view();
        boolean airCooler = kind == Kind.AIR_COOLER;
        boolean induced = kind == Kind.INDUCED_DRAFT_COOLING_TOWER;
        rows.add(temperatures(airCooler, meters, texts));
        if (airCooler && air != null) rows.add(airControls(air, texts));
        if (induced && tower != null) rows.add(towerControls(tower, texts));

        var readings = new ArrayList<Column.Row>();
        var accepted = meters.meters();
        if (airCooler) {
            addReading(readings, accepted, "duty", "tower_cooling_duty", "kW", texts);
            addReading(readings, accepted, "pressure_drop", "pressure_drop", meters.pressureUnit().symbol(), texts);
        } else {
            String flowUnit = meters.flowRateUnit().unit("kg");
            addReading(readings, accepted, "tower_cooling_duty", "tower_cooling_duty", "kW", texts);
            addReading(readings, accepted, "tower_return", "tower_return", flowUnit, texts);
            addReading(readings, accepted, "tower_evaporation", "tower_evaporation", flowUnit, texts);
            if (accepted.stream().anyMatch(meter -> meter.key().equals("tower_other_losses"))) {
                addReading(readings, accepted, "tower_other_losses", "tower_other_losses", flowUnit, texts);
            }
            addReading(readings, accepted, "bottom_pressure", "overview.base_pressure_short", meters.pressureUnit().symbol(), texts);
        }
        rows.add(new Column.Group(texts.get("device_group.readings"), null, readings));

        var heat = view.heat();
        if (airCooler) {
            rows.add(fans(heat == null ? null : heat.fans(), heat == null ? null : heat.fanPowerWatt(), meters.power(), texts));
            if (heat != null && heat.fouling() != null) rows.add(deposit(heat.fouling(), air != null && air.canEdit(), texts));
        } else if (induced) {
            var rates = view.tower() == null ? null : view.tower().rates();
            rows.add(fans(rates == null ? null : rates.fill().speed(), rates == null ? null : rates.fill().fanPowerWatt(),
                    meters.power(), texts));
        }
        if (wall != null && view.integrity() != null) {
            rows.add(VesselOverview.corrosion(wall, 100 * view.integrity().usedShare(), texts));
        }
        return VesselOverview.alignedUnits(rows, UNIT_WIDTH);
    }

    private static Column.Group temperatures(boolean airCooler, DeviceMeters meters, HeatControlColumn.Texts texts) {
        var view = meters.data().view();
        var unit = meters.temperatureUnit();
        var inlet = airCooler ? airPort(view, Role.PROCESS_INLET) : towerPort(view, true);
        var outlet = airCooler ? airPort(view, Role.PROCESS_OUTLET) : towerPort(view, false);
        var rows = new ArrayList<Column.Row>();
        rows.add(temperature("inlet_temperature", "inlet_temperature", flowingTemperature(inlet), unit, texts));
        rows.add(temperature("outlet_temperature", "outlet_temperature", flowingTemperature(outlet), unit, texts));
        if (!airCooler) {
            var rates = view.tower() == null ? null : view.tower().rates();
            Double fillOutlet = rates == null || rates.inletFlow() == 0 ? null : rates.fill().outletTemperature();
            rows.add(temperature("fill_outlet_temperature", "fill_outlet_temperature", fillOutlet, unit, texts));
            rows.add(temperature("tower_basin_temperature", "basin_temperature",
                    view.state() == null ? null : view.state().temperature(), unit, texts));
        }
        return new Column.Group(texts.get(KEY + "temperatures"), null, rows);
    }

    /** Each tower has one spray inlet and one liquid outlet, including a bank of induced-draft cells. */
    private static @Nullable FluidView.Port towerPort(FluidView view, boolean inlet) {
        if (view.tank() == null) return null;
        String role = (inlet ? PhasePort.SPRAY : PhasePort.LIQUID).name();
        for (var nozzle : view.tank().nozzles()) {
            var sample = inlet ? nozzle.entering() : nozzle.leaving();
            if (sample != null && sample.role().equals(role)) return sample;
        }
        return null;
    }

    private static @Nullable Double flowingTemperature(@Nullable FluidView.Port port) {
        return port == null || port.massFlow() == 0 ? null : port.temperature();
    }

    private static Column.Reading temperature(String key, String label, @Nullable Double kelvin, TemperatureUnit unit,
                                              HeatControlColumn.Texts texts) {
        return new Column.Reading("reading:" + key, texts.get(KEY + label),
                kelvin == null ? UNAVAILABLE : DeviceMeters.value(unit.display(kelvin)), unit.symbol(), null);
    }

    private static Column.Group airControls(AirControls in, HeatControlColumn.Texts texts) {
        String title = texts.get("heat_group.control");
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Selector(title,
                new Column.Button("power:off", texts.get("heat_switch.off"), in.canEdit() && in.powerOn(),
                        texts.get("heat_switch.fans_off.hint"), !in.powerOn()),
                new Column.Button("power:on", texts.get("heat_switch.on"), in.canEdit() && !in.powerOn(),
                        texts.get("heat_switch.fans_on.hint"), in.powerOn())));
        if (in.powerOn()) {
            boolean temperature = in.mode() == HeatUnit.Mode.OUTLET_TEMPERATURE;
            boolean manual = in.mode() == HeatUnit.Mode.OFF;
            rows.add(new Column.Choice(texts.get("heat_target.outlet_temperature"),
                    texts.get("heat_target.outlet_temperature.hint", texts.get("heat_acting.louvers")),
                    temperature, in.canEdit() ? "target:outlet_temperature" : null));
            rows.add(new Column.Choice(texts.get("heat_target.fan_speed"), texts.get("heat_target.fan_speed.hint"),
                    manual, in.canEdit() ? "target:fan_speed" : null));
            if (temperature) {
                rows.add(new Column.Field("heatTemperature", texts.get(KEY + "outlet_temperature_set"), in.temperatureUnit(), null));
            } else if (manual) {
                rows.add(new Column.Field("fans", texts.get(KEY + "fan_speed_set"), "%", null));
            } else if (in.mode() == HeatUnit.Mode.DUTY) {
                rows.add(new Column.Paragraph(texts.get(KEY + "legacy_duty"), Palette.MUTED));
            }
        }
        return new Column.Group(title, null, rows);
    }

    private static Column.Group towerControls(TowerControls in, HeatControlColumn.Texts texts) {
        boolean target = in.targetTemperature();
        return new Column.Group(texts.get("tower_control"), null, List.of(
                new Column.Choice(texts.get(KEY + "tower_manual"), null, !target, in.canEdit() ? "tower:manual" : null),
                new Column.Choice(texts.get(KEY + "tower_auto"), null, target, in.canEdit() ? "tower:auto" : null),
                new Column.Field(target ? "towerTemperature" : "towerSpeed",
                        texts.get(KEY + (target ? "fill_temperature_set" : "fan_speed_set")),
                        target ? in.temperatureUnit() : "%", null)));
    }

    private static void addReading(List<Column.Row> rows, List<DeviceColumn.Meter> accepted, String key, String label,
                                   String unit, HeatControlColumn.Texts texts) {
        var meter = accepted.stream().filter(item -> item.key().equals(key)).findFirst().orElse(null);
        rows.add(new Column.Reading("reading:" + key, texts.get(label), meter == null ? UNAVAILABLE : meter.value(),
                unit, meter == null ? null : meter.hint()));
    }

    private static Column.Group fans(@Nullable Double speed, @Nullable Double fanWatt, @Nullable DeviceColumn.Power power,
                                      HeatControlColumn.Texts texts) {
        var readings = new ArrayList<Column.Row>();
        readings.add(new Column.Reading("reading:fan_speed_actual", texts.get(KEY + "fan_speed_actual"),
                speed == null ? UNAVAILABLE : DeviceMeters.value(100 * speed), "%", null));
        String fanPowerHint = texts.get(KEY + "fan_power.hint");
        if (power != null) {
            fanPowerHint += "\n" + texts.get(KEY + "fan_power.electric", power.draw(), power.perTick());
        }
        readings.add(new Column.Reading("reading:fan_power", texts.get("fan_power"),
                fanWatt == null ? UNAVAILABLE : DeviceMeters.value(fanWatt / 1000), "kW", fanPowerHint));
        // Keep the cleaning button in place when an electric store starts publishing.
        readings.add(new Column.Reading("power:store", texts.get("power_store"),
                power == null || power.store() == null ? UNAVAILABLE : power.store(), "%", texts.get("power_store.hint")));
        return new Column.Group(texts.get("heat_acting.fans"), null, readings);
    }

    private static Column.Group deposit(double fouling, boolean canEdit, HeatControlColumn.Texts texts) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Reading("fouling:rf", texts.get("fouling_rf"), DeviceMeters.value(fouling * 1000),
                "m²K/kW", texts.get("fouling_rf.hint")));
        if (canEdit) {
            rows.add(new Column.Buttons(List.of(new Column.Button("clean", texts.get("clean"), true, texts.get(KEY + "clean.hint")))));
        }
        return new Column.Group(texts.get("heat_group.deposit"), texts.get("heat_group.deposit.hint"), rows);
    }
}
