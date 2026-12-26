package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.Regeneration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.reactor.FixedPlug.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Naphthenic acids over a bed's catalyst (batch 2026-12-25-acid-removal), on the engine's thermo with every bundled record: the
 * bed of US patent 6,063,266 (a crude of acid number 2.6 on nickel-molybdenum at 230 °C, 20 bar, one volume an hour), new and as
 * its catalyst ages; what the catalyst's metals, its sulfiding and its coke do to it; and a diesel's ordinary bed, which leaves none.
 */
class AcidRemovalTest {
    private static final EngineBedThermo THERMO = new EngineBedThermo(FluidTestSupport.model(CATALOG, PACKAGE).island(BedSolvePlugTest.AXIS.components()));
    private static final BedTable.Axis AXIS = THERMO.axis(CATALOG.tags());
    private static final int ACID = AXIS.tag("acid"), SULFUR = AXIS.tag("sulfur"), WATER = AXIS.components().indexOf("Water");
    private static final double HEIGHT = 7, DIAMETER = 1;

    /** A bed's run: the solve, the acid number and the shares of the sulfur and nitrogen left, and the cycle's result at the table's own inlet. */
    private record Run(BedSolve.Solved solved, double acid, double sulfurLeft, BedCycle.CycleResult cycle, double acidIn) {
        /** The apparent first-order extent, {@code ln(in / out)}. */
        double extent() {
            return Math.log(acidIn / acid);
        }
    }

    /** The law check's acid crude: the medium crude's cuts and contents with an acid number of 2.6, on the engine's axis. */
    private static BedStream crude(double kilograms) {
        var c = CASES.getAsJsonObject("acidPlug").getAsJsonObject("feed");
        var plug = BedSolvePlugTest.streams(Feed.of(c), new Op(600, 1e6, 1e6, 1, 0, "three", 1), Properties.of(CASES.getAsJsonObject("acidPlug").getAsJsonObject("properties")), kilograms, null)[0];
        double[] w = array(c.getAsJsonArray("w")), acid = array(c.getAsJsonArray("acid"));
        var out = BedStream.empty(AXIS.components().size(), AXIS.tags().size());
        for (int i = 0; i < 12; i++) {
            int j = AXIS.components().indexOf(BedSolvePlugTest.AXIS.components().get(i));
            out.moles()[j] = plug.moles()[i];
            for (int t = 0; t < AXIS.tags().size(); t++) out.tags()[t][j] = plug.tags()[BedSolvePlugTest.AXIS.tag(AXIS.tags().get(t))][i];
            out.tags()[ACID][j] = kilograms * w[i] * acid[i] * 1e-3;
        }
        return out;
    }

    /** {@code catalyst} in {@code state} filling the bed, on {@code oil} (per kg) at one volume of oil {@code space} times an hour, held at {@code kelvin}. */
    private static Run run(CatalystDesign catalyst, CatalystState state, java.util.function.DoubleFunction<BedStream> oil, double kelvin, double pascal, double space, double gasToOil) {
        double bulk = Pellet.of(catalyst, CATALYSTS).bulkDensity(), kilograms = ReactorDesign.capacityKilograms(HEIGHT, DIAMETER, bulk);
        var design = new ReactorDesign(DIAMETER, List.of(new ReactorDesign.Zone(HEIGHT, Optional.of(catalyst), kilograms)), List.of(), List.of(), new ReactorDesign.Sets(pascal, new double[0]));
        double density = THERMO.standardDensity(oil.apply(1).moles()), volume = space * kilograms / bulk / 3600;
        var feed = oil.apply(volume * density);
        var gas = BedStream.empty(AXIS.components().size(), AXIS.tags().size());
        gas.moles()[AXIS.hydrogen()] = gasToOil * volume / NORMAL_CUBIC_METRE;
        var held = new BedSolveAnchorsTest.Isothermal(THERMO, kelvin);
        var outcome = BedSolve.solve(new BedSolve.Inputs(design, BedSolve.Catalysts.of(design, CATALYSTS), CATALOG.catalyticReactions(), AXIS, BedSolve.Cuts.of(CATALOG, PACKAGE, AXIS),
                List.of(state), feed, gas, List.of(), 20), held, () -> { });
        if (outcome instanceof BedSolve.Refused r) fail("refused at " + kelvin + " K: " + r.reason());
        var solved = (BedSolve.Solved) outcome;
        var cycle = BedCycle.step(solved.table(), new BedCycle.Taken(feed, gas, BedStream.empty(AXIS.components().size(), AXIS.tags().size()), 1), 1e12, design);
        double cuts = 0;
        for (int i : AXIS.cutIndices()) cuts += cycle.effluent().moles()[i] * AXIS.molarMass(i);
        return new Run(solved, cycle.effluent().tag(ACID) / cuts * 1e3, cycle.effluent().tag(SULFUR) / feed.tag(SULFUR), cycle, feed.tag(ACID) / (volume * density) * 1e3);
    }

    private static Run patent(CatalystDesign catalyst, CatalystState state) {
        return run(catalyst, state, AcidRemovalTest::crude, 503.15, 2e6, 1, 200);
    }

    private static CatalystDesign bundled(String id) {
        return CATALYSTS.designs().get(id).design();
    }

    /** {@code catalyst} with its nickel as cobalt, oxide for oxide. */
    private static CatalystDesign cobalt(CatalystDesign d) {
        var loadings = d.loadings().stream().map(l -> l.phase().equals("nickel") ? new CatalystDesign.Loading("cobalt", l.massShare()) : l).toList();
        return new CatalystDesign(d.name(), d.form(), d.sizeMetres(), d.lengthRatio(), d.support(), d.poreVolume(), d.poreDiameterMetres(), d.macroporeShare(), loadings, d.additives(),
                d.preparation(), d.zeolite(), d.delivery(), d.texture());
    }

    /** {@code state}'s catalyst with the coke at the level the bed gives it. */
    private static CatalystState coked(Run fresh) {
        return new CatalystState(fresh.solved().conditions().getFirst().cokeLevel(), 0, 0, 0, 0, 0, 1, 240);
    }

    /**
     * The patent's bed. Its Table 2 reads 0.1 on day 1 and 0.2 from day 10 to day 95; its Table 1 0.15, with 4572 mg/kg of sulfur in and out.
     * The books: two waters and three hydrogens a group gone.
     */
    @Test void thePatentsBedTakesTheAcidsAndKeepsThemOutAsItAges() {
        var design = bundled("residue_desulfurisation");
        var pellet = Pellet.of(design, CATALYSTS);
        var fresh = patent(design, CatalystState.fresh(1));
        assertEquals(2.6, fresh.acidIn(), 1e-9);
        var line = new StringBuilder();
        var left = new ArrayList<Double>();
        BedLife.Solve solve = (hours, states, mark) -> {
            var r = patent(design, states.getFirst());
            left.add(r.acid());
            line.append(String.format(Locale.ROOT, " day %.0f %.3f (coke %.3f, sulfur left %.3f);", hours / 24, r.acid(), states.getFirst().coke(), r.sulfurLeft()));
            var s = r.solved();
            return new BedLife.Solved(s.passes(), s.conditions(), s.classes(), s.readings());
        };
        BedLife.run(List.of(pellet), List.of(CatalystState.fresh(1)), solve, 95 * 24, 120, new double[0], Regeneration.freeCarrier(CATALOG.catalyticReactions()));
        System.out.println("BAND the patent's acid crude at 230 C, 20 bar:" + line);
        double lined = left.get(left.size() / 2), last = left.getLast();
        assertTrue(fresh.acid() > .03 && fresh.acid() < .2, "a new catalyst (0.1 on day 1): " + fresh.acid());
        assertTrue(lined > .1 && lined < .35, "lined out (0.2 measured): " + lined);
        assertTrue(last < 1.3 * lined, "steady to day 95: " + last);
        assertTrue(fresh.sulfurLeft() > .8, "the sulfur mostly stays at 230 C: " + fresh.sulfurLeft());
        var c = fresh.cycle();
        double groups = (c.intake().tag(ACID) - c.effluent().tag(ACID)) / AXIS.tagMolarMass(ACID);
        assertEquals(2 * groups, c.made()[WATER], 1e-9 * groups, "two waters a group");
        assertEquals(c.intake().moles()[WATER] + c.made()[WATER], c.effluent().moles()[WATER], 1e-12 * c.made()[WATER], "and they leave with the effluent");
    }

    /** The acids go on the catalyst's own sites: its hydrogenation function, as far as it is sulfided and free of coke. */
    @Test void theCatalystSetsTheRate() {
        var design = bundled("residue_desulfurisation");
        var fresh = patent(design, CatalystState.fresh(1));
        var oxide = patent(design, CatalystState.fresh(0));
        assertEquals(oxide.acidIn(), oxide.acid(), 1e-3, "an oxide takes none");
        assertEquals(0, oxide.cycle().made()[WATER], "and makes no water");
        var half = patent(design, CatalystState.fresh(.5));
        var coked = patent(design, coked(fresh));
        var withCobalt = patent(cobalt(design), CatalystState.fresh(1));
        var residue = patent(bundled("nickel_molybdenum_residue"), CatalystState.fresh(1));
        System.out.printf(Locale.ROOT, "BAND ln(in/out) at 230 C, 20 bar: nickel %.2f, half sulfided %.2f, coked %.2f, cobalt %.2f, residue catalyst %.2f%n", fresh.extent(), half.extent(),
                coked.extent(), withCobalt.extent(), residue.extent());
        // first order on the sites: half the sites give between half (no diffusion limit) and 0.71 (all of it) of the extent
        for (var r : List.of(half, withCobalt)) assertTrue(r.extent() > .48 * fresh.extent() && r.extent() < .72 * fresh.extent(), r.extent() + " of " + fresh.extent());
        assertTrue(coked.extent() > .6 * fresh.extent() && coked.extent() < .95 * fresh.extent(), "coke covers a part: " + coked.extent());
    }

    /** An ordinary diesel hydrotreater, 340 °C, 60 bar, 1.5 volumes an hour: no acid leaves it, on nickel or cobalt. */
    @Test void aHydrotreaterLeavesNoAcid() {
        com.wormzjl.icheme.science.material.MaterialRuntime.with(CATALOG, PACKAGE, () -> {
            var bed = CatalystTrial.bed(CATALOG, PACKAGE);
            assertEquals(AXIS.components(), bed.axis().components());
            for (String id : List.of("nickel_molybdenum_1994", "cobalt_molybdenum_1994")) {
                var r = run(bundled(id), CatalystState.fresh(1), kg -> CatalystTrial.oil(CatalystTrial.Feed.DIESEL, bed, kg), 613.15, 6e6, 1.5, 250);
                System.out.printf(Locale.ROOT, "BAND diesel at 340 C on %s: acid number %.3f to %.1e, sulfur left %.3f%n", id, r.acidIn(), r.acid(), r.sulfurLeft());
                assertTrue(r.acidIn() > .05, "the diesel brings acids: " + r.acidIn());
                assertTrue(r.acid() < 1e-3 * r.acidIn(), id + ": " + r.acid());
            }
            return null;
        });
    }
}
