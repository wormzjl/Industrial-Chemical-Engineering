package com.wormzjl.icheme.science.catalyst;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A bed section's wear keeps to its pores: over 10 000 random steps the deposit
 * and the coke never fill more than the pore volume (the open volume stays at or above 0 to 1e-12 of the pore volume); a
 * deposit the pores cannot take stays in the oil; a burn takes the coke and the sulfide and never the metals.
 */
class WearTest {
    private static final CatalystCatalog CATALOG = MaterialCatalog.bundled().catalysts();
    private static final List<Wear.MetalClass> CLASSES = List.of(new Wear.MetalClass(Wear.Metal.VANADIUM, .4, 1.5e-9, false),
            new Wear.MetalClass(Wear.Metal.NICKEL, .2, 1.5e-9, false), new Wear.MetalClass(Wear.Metal.VANADIUM, .3, 5e-9, true),
            new Wear.MetalClass(Wear.Metal.NICKEL, .1, 5e-9, true));
    private static final Wear.Rate VANADIUM = new Wear.Rate(3.4e-5, 125520, 653.15), NICKEL = new Wear.Rate(2.2e-6, 125520, 653.15),
            ASPHALTENES = new Wear.Rate(3e-6, 160000, 653.15);

    private static Wear.Conditions conditions(Random random, double oil) {
        double kelvin = 600 + 120 * random.nextDouble();
        return new Wear.Conditions(kelvin, 2e-4 + 2e-3 * random.nextDouble(), .5 + .5 * random.nextDouble(), 1e3 + 1e5 * random.nextDouble(), oil,
                1 + 100 * random.nextDouble(), .4 * random.nextDouble(), 1e-3 * random.nextDouble(), VANADIUM, NICKEL, ASPHALTENES, 5e-9);
    }

    @Test void depositAndCokeNeverExceedThePoreVolume() {
        var random = new Random(20261212);
        var designs = List.copyOf(CATALOG.designs().values());
        for (int run = 0; run < 100; run++) {
            var pellet = Pellet.of(designs.get(run % designs.size()).design(), CATALOG);
            var state = CatalystState.fresh(1);
            for (int step = 0; step < 100; step++) {
                double[] metal = new double[CLASSES.size()];
                double oil = 10 + 2000 * random.nextDouble(), m = 1e-5 + 5e-4 * random.nextDouble();
                for (int q = 0; q < metal.length; q++) metal[q] = m * CLASSES.get(q).share();
                var c = conditions(random, oil);
                var pass = Wear.pass(pellet, state, CLASSES, metal, c);
                double laid = 0;
                for (int q = 0; q < metal.length; q++) {
                    assertTrue(pass.removed()[q] >= 0 && pass.removed()[q] <= metal[q] * (1 + 1e-12), "a class removes at most what it carries");
                    laid += pass.removed()[q] * oil;
                }
                assertTrue(laid * Wear.SULFIDE_VOLUME <= Math.max(0, Wear.open(pellet, state)) * (1 + 1e-12) + 1e-18, "the deposit fits the open pores");
                state = Wear.lay(pellet, state, CLASSES, pass, c);
                assertTrue(Wear.open(pellet, state) >= -1e-12 * pellet.poreVolume(), "run " + run + " step " + step + ": open volume " + Wear.open(pellet, state));
            }
        }
    }

    /** Without hydrogen the level has no bound: the pores still fill with the time constant of any coke, not in one step. */
    @Test void aBedWithoutHydrogenCokesTowardFullPores() {
        double open = 4e-4, full = .1 + open * Wear.COKE_DENSITY;
        for (double level : new double[] {1, 100, Double.POSITIVE_INFINITY}) {
            assertEquals(.1 + (full - .1) * (1 - Math.exp(-1 / CokeLaw.SLOW_HOURS)), CokeLaw.step(.1, level, 1, open), 1e-12, "level " + level);
            double coke = .1;
            for (int hour = 0; hour < 60; hour++) coke = CokeLaw.step(coke, level, 1, (full - coke) / Wear.COKE_DENSITY);
            assertEquals(full - (full - .1) * Math.exp(-1), coke, 1e-9, "the step's length does not count");
        }
        assertEquals(.1 + .2 * (1 - Math.exp(-1 / CokeLaw.SLOW_HOURS)), CokeLaw.step(.1, .3, 1, open), 1e-12, "a level the pores hold is met as before");
        assertEquals(.1, CokeLaw.step(.1, 1, 1, 0), 0, "full pores take none");
        assertTrue(CokeLaw.step(.1, .05, 1, 0) < .1, "and give some back where the level falls");
    }

    @Test void aDepositThePoresCannotTakeStaysInTheOil() {
        var pellet = Pellet.of(CATALOG.designs().get("residue_desulfurisation").design(), CATALOG);
        double open = pellet.poreVolume() * .001; // one thousandth left open
        double metalHeld = (pellet.poreVolume() - open) / Wear.SULFIDE_VOLUME;
        var state = new CatalystState(0, metalHeld / 4, metalHeld * 3 / 4, 0, 0, 0, 1, 1000);
        double[] metal = {1e-4, 5e-5, 1e-4, 5e-5};
        var c = new Wear.Conditions(673.15, 8.6e-4, 1, 1e5, 1e4, 20, .1, 1e-5, VANADIUM, NICKEL, ASPHALTENES, 5e-9);
        var pass = Wear.pass(pellet, state, CLASSES, metal, c);
        double laid = 0, carried = 0;
        for (int q = 0; q < metal.length; q++) { laid += pass.removed()[q]; carried += metal[q]; }
        assertEquals(open / Wear.SULFIDE_VOLUME / c.oil(), laid, 1e-12 * laid, "the deposit fills what is open and no more");
        assertTrue(laid < carried, "the rest stays in the oil");
        var after = Wear.lay(pellet, state, CLASSES, pass, c);
        assertEquals(0, Wear.open(pellet, after), 1e-12 * pellet.poreVolume());
        double carrier = Regeneration.freeCarrier(MaterialCatalog.bundled().reactions());
        assertTrue(Regeneration.plugged(pellet, after, carrier), "no open pore volume: plugged");
        assertTrue(Regeneration.spent(pellet, after, carrier), "no open pore volume and no coke to burn: spent");
    }

    /**
     * The plug rule (SPENT_RULE_REVIEW.md): the free carriers' diameter is the demetallation records' 1.5 nm; a mouth plugs at
     * that over {@link Regeneration#PLUG_RATIO} and not above it; a mouth plugged by its coke and deposit together is
     * plugged in service but not spent, since the shop's burn reopens it; a mouth the deposit alone narrows is spent.
     */
    @Test void aMouthPlugsAtTheCarriersOverTheRatioAndIsSpentOnlyWhereABurnCannotOpenIt() {
        double carrier = Regeneration.freeCarrier(MaterialCatalog.bundled().reactions());
        assertEquals(1.5e-9, carrier, 1e-21, "the demetallation records' carriers");
        assertEquals(0, Regeneration.freeCarrier(List.of()), "no record: no carrier, no plug by metals");
        var pellet = Pellet.of(CATALOG.designs().get("nickel_molybdenum_1994").design(), CATALOG);
        double meso = pellet.poreVolume() * (1 - pellet.macroporeShare()), share = .1, limit = carrier / Regeneration.PLUG_RATIO;
        // No coke: the deposit alone sets the mouth, at 1 % above and below the limit.
        for (double factor : new double[] {1.01, .99}) {
            double d = limit * factor, fill = 1 - (d / pellet.poreDiameter()) * (d / pellet.poreDiameter());
            double mouth = fill * share * meso / Wear.SULFIDE_VOLUME;
            var state = new CatalystState(0, 0, mouth, mouth, share, 0, 1, 1000);
            assertEquals(d, Activity.of(pellet, state).mouthPore(), 1e-6 * d);
            assertEquals(factor < 1, Regeneration.plugged(pellet, state, carrier), "deposit only, mouth " + d);
            assertEquals(factor < 1, Regeneration.spent(pellet, state, carrier), "deposit only: a burn opens nothing, mouth " + d);
        }
        // Coke takes half the mesopores and the deposit narrows the coked mouth to 1.5 nm: plugged, and the burn reopens it.
        double coke = meso / 2 * Wear.COKE_DENSITY, core = pellet.poreDiameter() * Math.sqrt(.5), fill = 1 - (carrier / core) * (carrier / core);
        double mouth = fill * share * (meso / 2) / Wear.SULFIDE_VOLUME;
        var coked = new CatalystState(coke, 0, mouth, mouth, share, 0, 1, 1000);
        assertEquals(carrier, Activity.of(pellet, coked).mouthPore(), 1e-6 * carrier);
        assertTrue(Regeneration.plugged(pellet, coked, carrier), "plugged in service");
        assertFalse(Regeneration.spent(pellet, coked, carrier), "the burn takes the coke and reopens the mouth");
        var burnt = Regeneration.burn(pellet, coked, Regeneration.SHOP_KELVIN, Regeneration.SHOP_HOURS).state();
        assertTrue(Activity.of(pellet, burnt).mouthPore() > 3 * limit, "the burnt mouth " + Activity.of(pellet, burnt).mouthPore());
    }

    @Test void aBurnTakesCokeAndSulfideNeverMetals() {
        var record = CATALOG.designs().get("nickel_molybdenum_1994");
        var chelated = new CatalystDesign(record.design().name(), record.design().form(), record.design().sizeMetres(), record.design().lengthRatio(),
                record.design().support(), record.design().poreVolume(), record.design().poreDiameterMetres(), record.design().macroporeShare(),
                record.design().loadings(), record.design().additives(), CatalystDesign.Preparation.CHELATED, record.design().zeolite(),
                record.design().delivery(), record.design().texture());
        var pellet = Pellet.of(chelated, CATALOG);
        var worn = new CatalystState(.15, .01, .03, .02, .4, .1, 1, 3000, 0, .3);
        var cool = Regeneration.burn(pellet, worn, 723.15, 24);
        assertEquals(0, cool.state().coke()); assertEquals(0, cool.state().hardened(), "the sites under hardened coke come back"); assertEquals(0, cool.state().sulfided());
        assertEquals(worn.nickel(), cool.state().nickel()); assertEquals(worn.vanadium(), cool.state().vanadium());
        assertEquals(worn.mouthMetal(), cool.state().mouthMetal()); assertEquals(worn.mouthShare(), cool.state().mouthShare());
        assertEquals(worn.sintered(), cool.state().sintered(), "under the support's limit (773.15 K) a burn does not sinter");
        assertEquals(worn.processHours(), cool.state().processHours());
        assertEquals(CatalystDesign.Preparation.STANDARD, cool.design().preparation(), "a chelated preparation is standard after a burn");
        var hot = Regeneration.burn(pellet, worn, 823.15, 24);
        assertTrue(hot.state().sintered() > worn.sintered(), "above the limit a burn sinters");
        assertEquals(worn.metal(), hot.state().metal());
        var again = Regeneration.burn(Pellet.of(hot.design(), CATALOG), hot.state(), 673.15, 24);
        assertEquals(hot.state().sintered(), again.state().sintered(), "sintering never reverses");
    }

    @Test void sulfidingTakesSulfurAndAHotGasWithoutItGivesItBack() {
        var design = CATALOG.designs().get("nickel_molybdenum_1994").design();
        double demand = Wear.sulfurByRole(design, CATALOG).total();
        assertEquals((2 * .149 / .14394 + .031 / .07469) * .032065, demand, 1e-15);
        var oxide = CatalystState.fresh(0);
        var cold = Wear.sulfide(oxide, demand, true, 473.15, 10);
        assertEquals(0, cold.state().sulfided(), "nothing under 230 C"); assertEquals(0, cold.sulfur());
        var hot = Wear.sulfide(oxide, demand, true, 593.15, 10);
        assertEquals(1 - Math.exp(-1), hot.state().sulfided(), 1e-12);
        assertEquals(hot.state().sulfided() * demand, hot.sulfur(), 1e-15);
        var lost = Wear.sulfide(hot.state(), demand, false, 593.15, 100);
        assertTrue(lost.state().sulfided() < hot.state().sulfided() && lost.sulfur() < 0);
    }
}
