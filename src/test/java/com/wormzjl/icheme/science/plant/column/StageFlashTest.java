package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A passing column's one stage in the network's model: what of a start's feed goes up, what falls into the boot and what may stand in a sump. */
class StageFlashTest {
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final double TOP = 1.6e5, BOTTOM = 2e5, DRUM = 313.15;

    private static double[] moles(Map<String, Double> feed) {
        double[] n = new double[MODEL.componentCount()];
        feed.forEach((id, x) -> n[MODEL.components().indexOf(id)] = x);
        return n;
    }

    /** {@code feed} at {@code kelvin} and 6 bar. */
    private static Account at(Map<String, Double> feed, double kelvin) {
        double[] n = moles(feed);
        return new Account(n, MODEL.flashTP(kelvin, 6e5, n.clone(), () -> { }).enthalpy());
    }

    private static double vapour(double kelvin, double pascal, double[] n) {
        return Arrays.stream(MODEL.flashTP(kelvin, pascal, n.clone(), () -> { }).vaporAmounts()).sum() / Arrays.stream(n).sum();
    }

    /** What the stage leaves the sump, its moles and heat. */
    private static Account down(Account feed, ColumnCycle.Stage stage) {
        double[] n = feed.moles();
        double joule = feed.energy() - stage.cooled();
        for (var part : new Account[] {stage.gas(), stage.water(), stage.liquid()}) {
            for (int i = 0; i < n.length; i++) n[i] -= part.moles()[i];
            joule -= part.energy();
        }
        for (double x : n) assertTrue(x > -1e-9, "no more leaves than came");
        return new Account(Arrays.stream(n).map(x -> Math.max(0, x)).toArray(), joule);
    }

    private static final Map<String, Double> WET = Map.of("Hydrogen", 1.0, "HydrogenSulfide", .2, "Water", 3.0, "N-pentane", 10.0, "N-hexane", 20.0, "crude_pc07", 60.0);

    /** A hot feed with water and hydrogen: the hydrogen leaves by the gas, the water stands in the boot, and what goes down is a liquid at the bottoms' pressure too. */
    @Test
    void aHotWetFeedLeavesALiquidInTheSump() {
        var feed = at(WET, 480);
        var stage = new StageFlash(MODEL, TOP, BOTTOM, DRUM, 480, null).stage(feed);
        int hydrogen = MODEL.components().indexOf("Hydrogen"), water = MODEL.components().indexOf("Water");
        assertTrue(stage.gas().moles()[hydrogen] > .95, () -> "hydrogen up " + stage.gas().moles()[hydrogen]);
        assertTrue(stage.water().moles()[water] > 2.4, () -> "water in the boot " + stage.water().moles()[water]);
        assertTrue(stage.liquid().total() > 0 && stage.cooled() > 0);
        var sump = down(feed, stage);
        var state = MODEL.equilibriumPH(480, BOTTOM, sump.energy(), sump.moles(), () -> { });
        assertEquals(0, Arrays.stream(state.vaporAmounts()).sum(), 1e-9 * sump.total(), () -> "liquid alone at " + state.temperature() + " K");
        assertTrue(state.temperature() > 440, () -> "it stays hot: " + state.temperature() + " K");
    }

    /** A cold dry feed is a liquid: all of it goes down at its own heat, as it always did. */
    @Test
    void aColdDryFeedGoesDownWhole() {
        var feed = at(Map.of("N-hexane", 20.0, "crude_pc07", 60.0), 300);
        var stage = new StageFlash(MODEL, TOP, BOTTOM, DRUM, 300, null).stage(feed);
        assertEquals(0, stage.gas().total() + stage.water().total() + stage.liquid().total() + stage.cooled(), 0);
    }

    /** Without a condenser the vapour leaves as it is. */
    @Test
    void withoutACondenserTheVapourLeavesHot() {
        var feed = at(WET, 480);
        var stage = new StageFlash(MODEL, TOP, BOTTOM, 0, 480, null).stage(feed);
        assertEquals(0, stage.cooled(), 0);
        assertEquals(0, stage.water().total() + stage.liquid().total(), 0);
        assertTrue(stage.gas().moles()[MODEL.components().indexOf("Water")] > 2.5);
    }

    /** What came as ions is no gas. */
    @Test
    void ionsStayInTheWater() {
        var feed = at(Map.of("Water", 100.0, "HydrogenSulfide", 2.0), 370);
        double[] bound = moles(Map.of("HydrogenSulfide", 2.0));
        var ions = new Account(bound, 2 * -2e4);
        var stage = new StageFlash(MODEL, TOP, BOTTOM, 0, 370, ions).stage(feed.plus(new Account(new double[bound.length], ions.energy())));
        assertEquals(0, stage.gas().moles()[MODEL.components().indexOf("HydrogenSulfide")], 0);
    }

    /** A liquid stands at its boiling point just under where it gives vapour. */
    @Test
    void theBoilingPointIsWhereTheFirstVapourComes() {
        double[] n = moles(Map.of("N-hexane", 20.0, "crude_pc07", 60.0));
        double joule = new StageFlash(MODEL, TOP, BOTTOM, DRUM, 400, null).boiling(n);
        var state = MODEL.equilibriumPH(400, BOTTOM, joule, n, () -> { });
        assertEquals(0, vapour(state.temperature() - .01, BOTTOM, n), 0);
        assertTrue(vapour(state.temperature() + .05, BOTTOM, n) > 0, () -> "boils just over " + state.temperature() + " K");
        assertArrayEquals(moles(Map.of("N-hexane", 20.0, "crude_pc07", 60.0)), n, 0, "the search leaves what it was given");
    }

    /**
     * A fractionator's sump that kept the free water of a cold start: 26 t of oil at 578 K and 1.7 bar, 25 kg of water. The oil holds some of it dissolved at its boiling point; the rest
     * leaves as steam and stands in the boot, and the store is a liquid, colder by the heat of it.
     */
    @Test
    void freeWaterBoilsOutOfAHotSump() {
        double kelvin = 578, pascal = 1.7e5;
        int water = MODEL.components().indexOf("Water");
        double[] oil = moles(Map.of("crude_pc09", 40_000.0, "crude_pc10", 30_000.0)), wet = moles(Map.of("Water", 1_390.0));
        var hot = new Account(oil, MODEL.flashTP(kelvin, pascal, oil.clone(), () -> { }).enthalpy());
        var store = hot.plus(new Account(wet, MODEL.flashTP(350, pascal, wet.clone(), () -> { }).enthalpy()));
        var flash = new StageFlash(MODEL, 1.6e5, pascal, DRUM, 500, null);
        var before = MODEL.equilibriumPH(500, pascal, store.energy(), store.moles(), () -> { });
        assertTrue(Arrays.stream(before.vaporAmounts()).sum() > 0, "it boils");
        var up = flash.rises(store);
        var stays = down(store, up);
        var after = MODEL.equilibriumPH(500, pascal, stays.energy(), stays.moles(), () -> { });
        assertEquals(0, Arrays.stream(after.vaporAmounts()).sum(), 1e-9 * stays.total(), () -> "liquid alone at " + after.temperature() + " K");
        assertEquals(0, Arrays.stream(after.aqueousAmounts()).sum(), 0, "and no free water");
        assertTrue(up.water().moles()[water] > .3 * 1_390, () -> "water in the boot " + up.water().moles()[water]);
        assertEquals(before.temperature(), after.temperature(), .01, "at the temperature its steam left it at");
        assertTrue(after.temperature() < kelvin - .5, () -> "colder by the heat of it: " + after.temperature() + " K");
        assertTrue(up.cooled() > 0);
        // Once settled it stands.
        var again = flash.rises(stays);
        assertEquals(0, again.gas().total() + again.water().total() + again.liquid().total(), 1e-6 * stays.total());
        // What the oil alone holds is a liquid, and nothing leaves it.
        var dry = new Account(oil, MODEL.flashTP(kelvin - 20, pascal, oil.clone(), () -> { }).enthalpy());
        assertEquals(0, flash.rises(dry).gas().total() + flash.rises(dry).water().total() + flash.rises(dry).liquid().total() + flash.rises(dry).cooled(), 0);
    }
}
