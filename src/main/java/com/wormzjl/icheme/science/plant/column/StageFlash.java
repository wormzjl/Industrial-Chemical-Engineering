package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * The flashes of a passing cycle ({@link ColumnCycle.Stage}) in the network's own model, so a product's energy is what its line reads. The feed flashes at the
 * top's pressure with its own heat. Its vapour is cooled to the condenser's temperature, or leaves as it is where nothing cools it. A state the model gives no
 * flash for is all liquid.
 *
 * @param top       Pa at the column's top
 * @param bottom    Pa at the bottoms
 * @param condenser the condenser's set temperature, K; 0 where the column has no condenser or its table gives it no duty
 * @param near      K the feed is thought to stand at, where the search starts
 * @param ions      what of the feed came as ions, which stay in the water at the price they came at; null for none
 */
public record StageFlash(FluidThermodynamics thermo, double top, double bottom, double condenser, double near, @Nullable Account ions) implements ColumnCycle.Flash {
    /** The search for a boiling point: its first step up, the temperature it ends at, and how near it comes, K. */
    private static final double STEP = 20, MOST = 1000, NEAR = .01;

    @Override
    public ColumnCycle.Stage stage(Account feed) {
        int m = feed.moles().length;
        var in = ions == null ? feed : feed.less(ions);
        if (!(in.total() > 0)) return ColumnCycle.Stage.liquid(m);
        try {
            var zone = thermo.equilibriumPH(near, top, in.energy(), in.moles(), () -> { });
            if (zone == null || !(total(zone.vaporAmounts()) > 0)) return ColumnCycle.Stage.liquid(m);
            double[] none = new double[m];
            return over(zone.temperature(), phase(zone.temperature(), zone.vaporAmounts(), none, none));
        } catch (RuntimeException refused) {
            return ColumnCycle.Stage.liquid(m);
        }
    }

    /** {@code rises}, a vapour at {@code kelvin}, cooled to the condenser's temperature, or as it is where nothing cools it. */
    private ColumnCycle.Stage over(double kelvin, Account rises) {
        double[] none = new double[rises.moles().length];
        var empty = Account.empty(none.length);
        if (!(condenser > 0 && kelvin > condenser)) return new ColumnCycle.Stage(rises, empty, empty, 0);
        var drum = thermo.flashTP(condenser, top, rises.moles(), () -> { });
        Account gas = phase(condenser, drum.vaporAmounts(), none, none), oil = phase(condenser, none, drum.liquidAmounts(), none), water = phase(condenser, none, none, drum.aqueousAmounts());
        return new ColumnCycle.Stage(gas, water, oil, Math.max(0, rises.energy() - gas.energy() - oil.energy() - water.energy()));
    }

    @Override
    public ColumnCycle.Stage rises(Account store) {
        int m = store.moles().length;
        try {
            var sump = thermo.equilibriumPH(near, bottom, store.energy(), store.moles(), () -> { });
            if (sump == null) return ColumnCycle.Stage.liquid(m);
            sump = thermo.folded(sump);
            double[] none = new double[m], vapour = sump.vaporAmounts();
            if (!(total(vapour) > 0)) return ColumnCycle.Stage.liquid(m);
            return over(sump.temperature(), new Account(vapour, thermo.state(sump.temperature(), bottom, vapour, none, none).enthalpy()));
        } catch (RuntimeException refused) {
            return ColumnCycle.Stage.liquid(m);
        }
    }

    @Override
    public double boiling(double[] liquid) {
        try {
            double low = condenser > 0 ? condenser : near;
            if (!boils(liquid, low)) {
                // Up in doubling steps to a temperature it boils at, then between the two.
                double high = low;
                for (double step = STEP; high < MOST; step *= 2) {
                    high = Math.min(MOST, low + step);
                    if (boils(liquid, high)) break;
                    low = high;
                }
                while (high - low > NEAR) {
                    double middle = .5 * (low + high);
                    if (boils(liquid, middle)) high = middle;
                    else low = middle;
                }
            }
            return thermo.flashTP(low, bottom, liquid.clone(), () -> { }).enthalpy();
        } catch (RuntimeException refused) {
            return Double.NaN;
        }
    }

    private boolean boils(double[] liquid, double kelvin) {
        return total(thermo.flashTP(kelvin, bottom, liquid.clone(), () -> { }).vaporAmounts()) > 0;
    }

    private Account phase(double kelvin, double[] vapour, double[] oil, double[] water) {
        double[] n = new double[vapour.length];
        for (int i = 0; i < n.length; i++) n[i] = vapour[i] + oil[i] + water[i];
        return total(n) > 0 ? new Account(n, thermo.state(kelvin, top, vapour, oil, water).enthalpy()) : Account.empty(n.length);
    }

    private static double total(double[] n) {
        return Arrays.stream(n).sum();
    }
}
