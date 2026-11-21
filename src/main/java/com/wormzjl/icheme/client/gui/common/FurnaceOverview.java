package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.HeatSides.Side;
import com.wormzjl.icheme.science.fluid.network.Burners;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/** The furnace Overview's shared burner controls and readings by coil. */
public final class FurnaceOverview {
    private static final String KEY = "overview.furnace.";
    private static final int FIGURE_WIDTH = 88;
    private static final int UNIT_WIDTH = 36;
    private static final String UNAVAILABLE = "—";

    private FurnaceOverview() {}

    /** The selector follows the player's draft while measurements follow the published view. */
    public record Controls(boolean canEdit, boolean powerOn, TemperatureUnit temperatureUnit) {}

    public static VesselOverview.Layout layout(int width, int height) {
        return VesselOverview.layout(width, height, FIGURE_WIDTH);
    }

    /** The published port with this physical role, whichever coil opened the screen. */
    public static @Nullable FluidView.Port port(@Nullable FluidView view, Role role) {
        return view == null || view.heat() == null ? null : view.heat().port(role.name());
    }

    public static List<Column.Row> rows(@Nullable FluidView view, Controls controls, PressureUnit pressure,
                                         FlowRateUnit flow, HeatControlColumn.Texts texts) {
        var radiantInlet = port(view, Role.RADIANT_INLET);
        var radiantOutlet = port(view, Role.RADIANT_OUTLET);
        var convectionInlet = port(view, Role.CONVECTION_INLET);
        var convectionOutlet = port(view, Role.CONVECTION_OUTLET);
        var heat = view == null ? null : view.heat();
        var radiant = heat == null ? null : heat.coil(Side.RADIANT.name());
        var convection = heat == null ? null : heat.coil(Side.CONVECTION.name());
        var fuel = heat == null ? null : heat.fuel();
        var temperature = controls.temperatureUnit();
        boolean radiantSampled = radiantInlet != null || radiantOutlet != null;
        boolean convectionSampled = convectionInlet != null || convectionOutlet != null;
        return VesselOverview.alignedUnits(List.of(
                burners(controls, texts),
                new Column.Group(texts.get(KEY + "key_data"), null, List.of(
                        temperature("radiant_outlet", radiantOutlet, temperature, texts),
                        temperature("radiant_inlet", radiantInlet, temperature, texts),
                        temperature("convection_inlet", convectionInlet, temperature, texts),
                        temperature("convection_outlet", convectionOutlet, temperature, texts))),
                new Column.Group(texts.get(KEY + "coil_duty"), null, List.of(
                        power("radiant:duty", texts.get(KEY + "radiant_duty"),
                                radiantSampled && radiant != null ? radiant.heatWatt() : null, texts.get("duty.heated")),
                        power("convection:duty", texts.get(KEY + "convection_duty"),
                                convectionSampled && convection != null ? convection.heatWatt() : null, texts.get("duty.heated")),
                        power("radiant:limit", texts.get("duty_available"),
                                radiantSampled && radiant != null ? radiant.maximumWatt() : null, texts.get("duty_available.hint")))),
                combustion(fuel, flow, pressure, texts),
                new Column.Group(texts.get(KEY + "hydraulics"), texts.get(KEY + "pressure_drop.hint"), List.of(
                        pressureDrop(Side.RADIANT, radiantInlet, radiantOutlet, pressure, texts),
                        pressureDrop(Side.CONVECTION, convectionInlet, convectionOutlet, pressure, texts))),
                new Column.Group(texts.get(KEY + "fouling"), texts.get("fouling_rf.hint"), List.of(
                        fouling(Side.RADIANT, radiant, texts),
                        fouling(Side.CONVECTION, convection, texts))),
                new Column.Group(texts.get("overview.corrosion"), texts.get("wall_left.hint"), List.of(
                        wall(Side.RADIANT, wall(view, Side.RADIANT, radiant), texts),
                        wall(Side.CONVECTION, wall(view, Side.CONVECTION, convection), texts)))), UNIT_WIDTH);
    }

    private static Column.Group burners(Controls controls, HeatControlColumn.Texts texts) {
        String title = texts.get("heat_acting.burners");
        var selector = new Column.Selector(title,
                new Column.Button("power:off", texts.get("heat_switch.off"), controls.canEdit() && controls.powerOn(),
                        texts.get("heat_switch.burners_off.hint"), !controls.powerOn()),
                new Column.Button("power:on", texts.get("heat_switch.on"), controls.canEdit() && !controls.powerOn(),
                        texts.get("heat_switch.burners_on.hint"), controls.powerOn()));
        var target = new Column.Field("temperature", texts.get(KEY + "radiant_target"),
                controls.temperatureUnit().symbol(), texts.get("radiant_outlet_target"));
        return new Column.Group(title, texts.get("heat_acting.burners.hint"), List.of(selector, target));
    }

    private static Column.Reading temperature(String key, @Nullable FluidView.Port port, TemperatureUnit unit,
                                               HeatControlColumn.Texts texts) {
        Double kelvin = port == null || port.massFlow() == 0 ? null : port.temperature();
        return new Column.Reading("reading:" + key, texts.get(KEY + key),
                kelvin == null ? UNAVAILABLE : DeviceMeters.value(unit.display(kelvin)), unit.symbol(), null);
    }

    private static Column.Reading power(String key, String label, @Nullable Double watts, String hint) {
        return new Column.Reading(key, label, watts == null ? UNAVAILABLE : DeviceMeters.value(watts / 1000), "kW", hint);
    }

    private static Column.Group combustion(@Nullable FluidView.Fuel fuel, FlowRateUnit flow, PressureUnit pressure,
                                             HeatControlColumn.Texts texts) {
        String fuelFlow = fuel == null ? UNAVAILABLE : DeviceMeters.value(flow.display(fuel.massFlow()));
        String fuelHint = fuel == null ? null : texts.get("fuel_flow.hint", DeviceMeters.quantity(fuel.heatingValue() / 1e6, "MJ/kg"));
        return new Column.Group(texts.get(KEY + "combustion"), null, List.of(
                power("combustion:fired", texts.get(KEY + "actual_firing"), fuel == null ? null : fuel.firedWatt(),
                        texts.get(KEY + "firing.hint")),
                power("combustion:requested", texts.get(KEY + "requested_firing"), fuel == null ? null : fuel.askedWatt(),
                        texts.get(KEY + "requested_firing.hint")),
                new Column.Reading("combustion:flow", texts.get("fuel_flow"), fuelFlow, flow.unit("kg"), fuelHint),
                power("combustion:fan_power", texts.get(KEY + "combustion_fan_power"), fuel == null ? null : fuel.fanWatt(),
                        texts.get("burner_fans.hint")),
                bufferCharge(fuel == null ? null : fuel.bufferPressure(), pressure, texts)));
    }

    private static Column.Reading bufferCharge(@Nullable Double pascals, PressureUnit unit, HeatControlColumn.Texts texts) {
        String charge = UNAVAILABLE;
        String hint = null;
        if (pascals != null) {
            double fill = Burners.RESERVE_FILL_PRESSURE;
            double minimum = Burners.PRESSURE;
            charge = DeviceMeters.value(100 * Math.max(0, (pascals - minimum) / (fill - minimum)));
            hint = texts.get(KEY + "buffer_charge.hint", unit.format(pascals), unit.format(fill), unit.format(minimum));
        }
        return new Column.Reading("combustion:buffer_charge", texts.get(KEY + "buffer_charge"), charge, "%", hint);
    }

    private static Column.Reading pressureDrop(Side side, @Nullable FluidView.Port inlet, @Nullable FluidView.Port outlet,
                                                PressureUnit unit, HeatControlColumn.Texts texts) {
        Double pin = inlet == null ? null : inlet.pressure();
        Double pout = outlet == null ? null : outlet.pressure();
        String drop = pin == null || pout == null ? UNAVAILABLE : unit.number(pin - pout);
        String section = side.name().toLowerCase(Locale.ROOT);
        return new Column.Reading(section + ":drop", texts.get("heat_side." + section), drop, unit.symbol(),
                texts.get(KEY + "pressure_drop.hint"));
    }

    private static Column.Reading fouling(Side side, @Nullable FluidView.Coil coil, HeatControlColumn.Texts texts) {
        String section = side.name().toLowerCase(Locale.ROOT);
        Double resistance = coil == null ? null : coil.fouling();
        return new Column.Reading(section + ":deposit", texts.get("heat_side." + section),
                resistance == null ? UNAVAILABLE : DeviceMeters.value(resistance * 1000), "m²K/kW", texts.get("fouling_rf.hint"));
    }

    private static @Nullable FluidView.Integrity wall(@Nullable FluidView view, Side side, @Nullable FluidView.Coil coil) {
        if (view != null && view.heat() != null && view.heat().side().equals(side.name())) return view.integrity();
        return coil == null ? null : coil.wall();
    }

    private static Column.Reading wall(Side side, @Nullable FluidView.Integrity wall, HeatControlColumn.Texts texts) {
        String section = side.name().toLowerCase(Locale.ROOT);
        String left = wall == null ? UNAVAILABLE : DeviceMeters.value(100 * (1 - Math.clamp(wall.usedShare(), 0, 1)));
        String hint = texts.get("wall_left.hint");
        if (wall != null) {
            String rate = DeviceMeters.value(wall.rate());
            String life = wall.lifePlaySeconds() == null ? UNAVAILABLE : DeviceMeters.value(wall.lifePlaySeconds() / 60);
            hint += "\n" + texts.get(KEY + "wall.hint", rate, life);
        }
        return new Column.Reading(section + ":wall:left", texts.get("heat_side." + section), left, "%", hint);
    }
}
