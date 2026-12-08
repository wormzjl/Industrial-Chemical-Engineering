package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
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
    private static final String UNAVAILABLE = "—";

    private CoolingOverview() {}

    public record AirControls(boolean canEdit, boolean powerOn, String temperatureUnit) {}

    /**
     * A tower's Water treatment input (steam generation batch, WP8): whether the player edits the blowdown target, and the
     * alarm words of the tower's last decision, already in the player's language.
     */
    public record WaterControls(boolean canEdit, List<String> alarms) {
        public WaterControls {
            alarms = List.copyOf(alarms);
        }
    }

    /** The tower's blowdown target entry, mg/kg. */
    public static final String TOWER_TDS = "tower_tds";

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
                                        @Nullable DeviceColumn.TowerControl tower, @Nullable DeviceColumn.Wall wall,
                                        HeatControlColumn.Texts texts) {
        return rows(kind, meters, air, tower, wall, null, texts);
    }

    public static List<Column.Row> rows(Kind kind, DeviceMeters meters, @Nullable AirControls air,
                                        @Nullable DeviceColumn.TowerControl tower, @Nullable DeviceColumn.Wall wall,
                                        @Nullable WaterControls water, HeatControlColumn.Texts texts) {
        var rows = new ArrayList<Column.Row>();
        var view = meters.data().view();
        boolean airCooler = kind == Kind.AIR_COOLER;
        boolean induced = kind == Kind.INDUCED_DRAFT_COOLING_TOWER;
        if (airCooler && air != null) rows.add(airControls(air, texts));
        if (induced) rows.addAll(DeviceColumn.towerControl(tower, texts));
        // The water treatment's entry stands above every live row (the conditional other losses meter included), so no
        // reading moves it.
        var treatment = airCooler || view.tower() == null ? null : view.tower().water();
        if (treatment != null && water != null) rows.add(water(treatment, water, meters.flowRateUnit(), texts));
        if (airCooler) {
            rows.add(airKeyData(meters, texts));
        } else {
            rows.add(thermal(meters, texts));
            rows.add(basin(meters, texts));
        }

        var readings = new ArrayList<Column.Row>();
        var accepted = meters.meters();
        if (airCooler) {
            addReading(readings, accepted, "duty", "heat_target.duty", "kW", texts);
            addReading(readings, accepted, "pressure_drop", "pressure_drop", meters.pressureUnit().symbol(), texts);
        } else {
            String flowUnit = meters.flowRateUnit().unit("kg");
            addReading(readings, accepted, "tower_cooling_duty", "heat_target.duty", "kW", texts);
            addReading(readings, accepted, "tower_evaporation", "tower_evaporation", flowUnit, texts);
            if (accepted.stream().anyMatch(meter -> meter.key().equals("tower_other_losses"))) {
                addReading(readings, accepted, "tower_other_losses", "tower_other_losses", flowUnit, texts);
            }
        }
        rows.add(new Column.Group(texts.get("device_group.readings"), null, readings));

        var heat = view.heat();
        if (airCooler) {
            rows.add(fans(heat == null ? null : heat.fans(), heat == null ? null : heat.fanPowerWatt(), meters.power(), texts));
            if (heat != null && heat.fouling() != null) rows.add(deposit(heat.fouling(), texts));
        } else if (induced) {
            var rates = view.tower() == null ? null : view.tower().rates();
            rows.add(fans(rates == null ? null : rates.fill().speed(), rates == null ? null : rates.fill().fanPowerWatt(),
                    meters.power(), texts));
        }
        if (wall != null && view.integrity() != null) {
            rows.add(VesselOverview.corrosion(wall, 100 * view.integrity().usedShare(), texts));
        }
        return VesselOverview.alignedUnits(rows);
    }

    /**
     * The Water treatment group: the blowdown target (an editor's entry, else its meter), the controller's line while a plan
     * holds another, the basin's dissolved solids, the makeup and the blowdown of the last cycle, then the alarms. The entry
     * stands first, so the readings and the alarm lines never move it.
     */
    private static Column.Group water(FluidView.TowerWater treatment, WaterControls in, FlowRateUnit unit,
                                      HeatControlColumn.Texts texts) {
        var rows = new ArrayList<Column.Row>();
        String label = texts.get("device_field." + TOWER_TDS), hint = texts.get("device_field." + TOWER_TDS + ".hint");
        rows.add(in.canEdit() ? new Column.Field(TOWER_TDS, label, "mg/kg", hint)
                : new Column.Reading("meter:" + TOWER_TDS, label, DeviceMeters.value(1e6 * treatment.target()), "mg/kg", hint));
        if (treatment.held() != null) rows.add(ControllerHeld.row(DeviceMeters.value(1e6 * treatment.held()) + " mg/kg", texts));
        String flow = unit.unit("kg");
        rows.add(new Column.Reading("reading:tower_dissolved_solids", texts.get(KEY + "dissolved_solids"),
                treatment.tds() == null ? UNAVAILABLE : DeviceMeters.value(1e6 * treatment.tds()), "mg/kg",
                texts.get(KEY + "dissolved_solids.hint")));
        rows.add(new Column.Reading("reading:tower_makeup", texts.get(KEY + "makeup"),
                treatment.makeup() == null ? UNAVAILABLE : DeviceMeters.value(unit.display(treatment.makeup())), flow,
                texts.get(KEY + "makeup.hint")));
        rows.add(new Column.Reading("reading:tower_blowdown", texts.get(KEY + "blowdown"),
                treatment.blowdown() == null ? UNAVAILABLE : DeviceMeters.value(unit.display(treatment.blowdown())), flow,
                texts.get(KEY + "blowdown.hint")));
        for (var alarm : in.alarms()) rows.add(new Column.Paragraph(alarm, com.wormzjl.icheme.client.gui.common.kit.Palette.RED, null));
        return new Column.Group(texts.get(KEY + "water_treatment"), texts.get(KEY + "water_treatment.hint"), rows);
    }

    private static Column.Group airKeyData(DeviceMeters meters, HeatControlColumn.Texts texts) {
        var view = meters.data().view();
        var unit = meters.temperatureUnit();
        var inlet = airPort(view, Role.PROCESS_INLET);
        var outlet = airPort(view, Role.PROCESS_OUTLET);
        var pressureUnit = meters.pressureUnit();
        var inletPressure = inlet == null ? null : inlet.pressure();
        return new Column.Group(texts.get(KEY + "key_data"), null, List.of(
                temperature("inlet_temperature", KEY + "inlet_temperature", flowingTemperature(inlet), unit, texts),
                temperature("outlet_temperature", KEY + "outlet_temperature", flowingTemperature(outlet), unit, texts),
                // The process stream's flow beside its temperatures (owner, 2026-12-01).
                processFlow(inlet != null ? inlet : outlet, meters.flowRateUnit(), texts),
                new Column.Reading("reading:inlet_pressure", texts.get(KEY + "inlet_pressure"),
                        inletPressure == null ? UNAVAILABLE : pressureUnit.number(inletPressure), pressureUnit.symbol(), null)));
    }

    private static Column.Group thermal(DeviceMeters meters, HeatControlColumn.Texts texts) {
        var view = meters.data().view();
        var unit = meters.temperatureUnit();
        boolean sampled = view.intervalSeconds() > 0;
        var rates = !sampled || view.tower() == null ? null : view.tower().rates();
        Double cooled = rates == null || rates.inletFlow() == 0 ? null : rates.fill().outletTemperature();
        var inventory = sampled ? view.state() : null;
        var inlet = sampled ? towerInlet(view) : null;
        return new Column.Group(texts.get(KEY + "thermal"), null, List.of(
                temperature("inlet_temperature", "inlet_temperature", flowingTemperature(inlet), unit, texts),
                temperature("fill_outlet_temperature", KEY + "fill_outlet_temperature", cooled, unit, texts),
                temperature("tower_basin_temperature", "tower_basin_temperature",
                        inventory == null ? null : inventory.temperature(), unit, texts)));
    }

    private static Column.Group basin(DeviceMeters meters, HeatControlColumn.Texts texts) {
        var view = meters.data().view();
        var unit = meters.flowRateUnit();
        var basin = view.intervalSeconds() > 0 ? view.tank() : null;
        String fill = basin == null ? UNAVAILABLE : DeviceMeters.value(100 * basin.level(view.state()) / basin.levelHeight());
        return new Column.Group(texts.get(KEY + "basin"), null, List.of(
                new Column.Reading("reading:basin_fill", texts.get(KEY + "basin_fill"), fill, "%", null),
                basinFlow("inlet_flow", view, PhasePort.SPRAY, unit, texts),
                basinFlow("outlet_flow", view, PhasePort.LIQUID, unit, texts)));
    }

    /** The signed connection rate is outward from the basin. The spray inlet reads positive into the tower. */
    private static Column.Reading basinFlow(String key, FluidView view, PhasePort port, FlowRateUnit unit,
                                           HeatControlColumn.Texts texts) {
        String value = UNAVAILABLE;
        if (view.intervalSeconds() > 0) {
            var rate = view.outlets().stream().filter(outlet -> outlet.port() == port)
                    .mapToDouble(FluidView.Outlet::massFlow).reduce(Double::sum);
            if (rate.isPresent()) {
                double outward = rate.getAsDouble();
                double actual = port == PhasePort.SPRAY ? 0.0 - outward : outward;
                value = DeviceMeters.value(unit.display(actual));
            }
        }
        return new Column.Reading("reading:" + key, texts.get(KEY + key), value, unit.unit("kg"), null);
    }

    private static @Nullable FluidView.Port towerInlet(FluidView view) {
        if (view.tank() == null) return null;
        for (var nozzle : view.tank().nozzles()) {
            var sample = nozzle.entering();
            if (sample != null && sample.role().equals(PhasePort.SPRAY.name())) return sample;
        }
        return null;
    }

    private static Column.Reading processFlow(@Nullable FluidView.Port port, FlowRateUnit unit, HeatControlColumn.Texts texts) {
        return new Column.Reading("reading:flow", texts.get("overview.flow_rate"),
                port == null ? UNAVAILABLE : DeviceMeters.value(unit.display(Math.abs(port.massFlow()))), unit.unit("kg"),
                texts.get("overview.flow_rate.hint"));
    }

    private static @Nullable Double flowingTemperature(@Nullable FluidView.Port port) {
        return port == null || port.massFlow() == 0 ? null : port.temperature();
    }

    private static Column.Reading temperature(String key, String label, @Nullable Double kelvin, TemperatureUnit unit,
                                              HeatControlColumn.Texts texts) {
        return new Column.Reading("reading:" + key, texts.get(label),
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
        // Switched on, the cooler holds its outlet temperature (owner, 2026-12-03: no Control mode group, no fixed fan speed).
        if (in.powerOn())
            rows.add(new Column.Field("heatTemperature", texts.get(KEY + "outlet_temperature_set"), in.temperatureUnit(), null));
        return new Column.Group(title, null, rows);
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
        return new Column.Group(texts.get("heat_acting.fans"), null, readings);
    }

    private static Column.Group deposit(double fouling, HeatControlColumn.Texts texts) {
        var resistance = new Column.Reading("fouling:rf", texts.get("fouling_rf"), DeviceMeters.value(fouling * 1000),
                "m²K/kW", texts.get("fouling_rf.hint"));
        return new Column.Group(texts.get(KEY + "fouling"), texts.get("heat_group.deposit.hint"), List.of(resistance));
    }
}
