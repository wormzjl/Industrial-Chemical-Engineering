package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.BoilerLaws;

import java.util.List;

/**
 * A boiler unit's page (steam generation batch, WP8): its facts and its last cycle's reading as {@link FluidView.Boiler}.
 * Cached data only; nothing is solved. One page serves every boiler kind: a fired or electric drum, a kettle in steam
 * service and a shell boiler.
 */
public final class BoilerView {
    private BoilerView() {}

    /**
     * The page of a boiler whose facts are {@code spec}, from {@code reading} ({@link BoilerOperation#reading}, null before
     * the first cycle), the scale its unit holds, {@code scaleKg} (a fact, saved), and with {@code held} what a controller
     * holds of its sets (null for nothing). Null for no boiler.
     */
    public static FluidView.Boiler of(FluidDeviceSpec spec, BoilerOperation.Reading reading, double scaleKg, FluidView.BoilerHeld held) {
        var b = spec == null ? null : spec.boiler();
        if (b == null) return null;
        var geometry = spec.geometry();
        double height = geometry.height();
        double levelSet = reading != null && reading.levelVolume() > 0 ? geometry.heightAt(reading.levelVolume()) : BoilerLaws.LEVEL_SHARE * height;
        boolean fired = b.heater().fired();
        Double pressure = null, temperature = null, level = null, steam = null, feed = null, blowdown = null, firing = null, tds = null, hardness = null, metal = null;
        if (reading != null) {
            pressure = positive(reading.pressure());
            temperature = positive(reading.temperature());
            level = Double.isFinite(reading.liquidVolume()) ? geometry.heightAt(Math.clamp(reading.liquidVolume(), 0, geometry.capacity())) : null;
            steam = finite(reading.steam());
            feed = finite(reading.feed());
            blowdown = finite(reading.blowdown());
            firing = fired ? finite(reading.firing()) : null;
            tds = finite(reading.tds());
            hardness = finite(reading.hardness());
            metal = fired ? finite(reading.metalTemperature()) : null;
        }
        double scale = Double.isFinite(scaleKg) ? Math.max(0, scaleKg) : 0;
        double resistance = BoilerLaws.resistance(scale, b.area());
        var alarms = reading == null ? List.<String>of()
                : reading.alarms().stream().sorted().map(Enum::name).toList();
        return new FluidView.Boiler(b.heater().name(), b.delivery(), b.set(), b.high(), b.tds(), b.limit(), height, levelSet,
                pressure, temperature, level, steam, feed, blowdown, firing, tds, hardness, metal,
                scale, scale / b.area(), resistance, alarms, held);
    }

    /** {@code value} where it is a finite reading above 0 (a pressure, a temperature), else null. */
    private static Double positive(double value) {
        return Double.isFinite(value) && value > 0 ? value : null;
    }

    /** {@code value} where it is a finite reading at or above 0, else null. */
    private static Double finite(double value) {
        return Double.isFinite(value) && value >= 0 ? value : null;
    }
}
