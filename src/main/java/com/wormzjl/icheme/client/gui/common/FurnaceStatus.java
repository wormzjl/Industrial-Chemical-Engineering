package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import java.util.function.DoubleSupplier;
import org.jetbrains.annotations.Nullable;

/** The furnace headline from the accepted burner and radiant outlet readings. */
public final class FurnaceStatus {
    private static final String KEY = "overview.furnace.status.";

    private FurnaceStatus() {}

    public record Reading(String text, boolean warning) {}

    /** A malformed draft can be left unsubmitted while the operator stops the burners. */
    public static double targetForApply(DoubleSupplier draft, boolean on, double accepted) {
        try {
            double target = draft.getAsDouble();
            if (Double.isFinite(target) && target > 0) return target;
            throw new IllegalArgumentException("Invalid burner target");
        } catch (IllegalArgumentException invalid) {
            if (on) throw invalid;
            return accepted;
        }
    }

    public static @Nullable Reading read(FluidView view, boolean acceptedOn, TemperatureUnit unit, HeatControlColumn.Texts texts) {
        var heat = view.heat();
        var fuel = heat == null ? null : heat.fuel();
        if (fuel != null) {
            for (var alarm : fuel.alarms()) {
                String key = switch (alarm) {
                    case "NO POWER" -> "no_power";
                    case "NO FUEL" -> "no_fuel";
                    case "LOW FUEL" -> "low_fuel";
                    case "FUEL NOT COMBUSTIBLE" -> "bad_fuel";
                    default -> null;
                };
                if (key != null) return new Reading(texts.get(KEY + key), true);
            }
        }

        String status = view.status();
        if (status.contains("HELD") || status.contains("ERROR") || status.contains("UNBOUND")) return null;
        if (!acceptedOn) return new Reading(texts.get("heat_status.burners_out"), false);
        if (fuel == null) return null;
        if (fuel.firedWatt() == 0) return new Reading(texts.get(KEY + "enabled"), false);
        var outlet = FurnaceOverview.port(view, Role.RADIANT_OUTLET);
        if (outlet != null && outlet.massFlow() > 0 && outlet.temperature() != null && heat.setPoint() != null) {
            double shortfall = heat.setPoint() - outlet.temperature();
            if (shortfall >= .05) {
                return new Reading(texts.get(KEY + "shortfall", DeviceMeters.quantity(shortfall, unit.symbol())), true);
            }
        }
        return new Reading(texts.get(KEY + "firing"), false);
    }
}
