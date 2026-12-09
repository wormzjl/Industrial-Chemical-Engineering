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
        return of(spec, reading, scaleKg, held, null, -1);
    }

    /**
     * As {@link #of(FluidDeviceSpec, BoilerOperation.Reading, double, FluidView.BoilerHeld)}, with the drum's contents
     * {@code contents} (mol per component on the world list, the unit's {@code BoilerUnit.contents()}; null for none) and the
     * water's place {@code water} on that list: the page's inventory, the water split into liquid and steam by the cycle's
     * closure (its liquid and vapour mass), every other component in the liquid.
     */
    public static FluidView.Boiler of(FluidDeviceSpec spec, BoilerOperation.Reading reading, double scaleKg, FluidView.BoilerHeld held,
                                      double[] contents, int water) {
        return of(spec, reading, scaleKg, held, contents, water, null);
    }

    /** As above, with the heater's supply {@code supply} (a shell boiler's slot, fuel flow or store; null for none). */
    public static FluidView.Boiler of(FluidDeviceSpec spec, BoilerOperation.Reading reading, double scaleKg, FluidView.BoilerHeld held,
                                      double[] contents, int water, FluidView.BoilerSupply supply) {
        var b = spec == null ? null : spec.boiler();
        if (b == null) return null;
        var geometry = spec.geometry();
        double height = geometry.height();
        double levelSet = geometry.heightAt(reading != null && reading.levelVolume() > 0 ? reading.levelVolume() : BoilerLaws.level(geometry));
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
                scale, scale / b.area(), resistance, alarms, held, inventory(reading, contents, water), supply,
                // A fitted safety valve's flow at the last cycle (D4), none without a valve.
                spec.relief() > 0 && reading != null ? finite(reading.relief()) : null);
    }

    /** The drum's {@code contents} split by {@code reading}'s closure; null before the first cycle or with no contents. */
    static FluidView.BoilerInventory inventory(BoilerOperation.Reading reading, double[] contents, int water) {
        if (reading == null || contents == null) return null;
        double total = reading.liquidMass() + reading.vapourMass();
        double share = total > 0 ? reading.liquidMass() / total : reading.liquidVolume() > 0 ? 1 : 0;
        var liquid = new double[contents.length];
        var vapour = new double[contents.length];
        for (int i = 0; i < contents.length; i++) {
            double n = Double.isFinite(contents[i]) ? Math.max(0, contents[i]) : 0;
            if (i == water) {
                liquid[i] = share * n;
                vapour[i] = n - liquid[i];
            } else liquid[i] = n;
        }
        return new FluidView.BoilerInventory(liquid, vapour);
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
