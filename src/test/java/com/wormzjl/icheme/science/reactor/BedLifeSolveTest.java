package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.CokeLaw;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.reactor.BedSolvePlugTest.AXIS;
import static com.wormzjl.icheme.science.reactor.FixedPlug.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link BedLife} looping {@link BedSolve} against the law check's {@code standingRun} through the harness (K3 part 2, the main
 * thread's decision 4): the residue on pellet B, one zone of one state (the owner, 2026-12-12; the fixture's {@code slices} 1), steps of 20 h to 2000 h, the isothermal thermo at the
 * case's properties. The harness runs at the solve's wetting (the law check's {@code o.wet}): the bed's hydraulics wet the
 * residue's pellets about half, which the law check's life does not count. The metal, coke and mouth-pore columns at the
 * solve's band; the sulfur and nitrogen columns measured at each mark (both on the zone's one state; the gas's hydrogen falls
 * along the bed in the solve only).
 */
class BedLifeSolveTest {
    private static final double[] MARKS = {0, 100, 500, 1000, 2000};

    @Test void theLifeOnTheSolveIsTheHarnessesWithinItsBand() {
        var c = CASES.getAsJsonObject("standingRun");
        var feed = Feed.of(c.getAsJsonObject("feed"));
        var op = Op.of(c.getAsJsonObject("op"));
        var properties = Properties.of(c.getAsJsonObject("properties"));
        var cokeReference = Properties.of(c.getAsJsonObject("cokeReferenceProperties"));
        var metals = metalClasses(c.getAsJsonArray("classes"));
        int slices = c.get("slices").getAsInt();
        double stepHours = d(c, "stepHours");
        double catalyst = 2000; // kg: the bed of the twenty items of 100 kg this test first held
        String pelletName = c.get("pellet").getAsString();
        var design = new ReactorDesign(1, List.of(new ReactorDesign.Zone(7, Optional.of(design(pelletName)), catalyst)), List.of(), List.of(),
                new ReactorDesign.Sets(op.pascal(), new double[0]));
        var catalysts = BedSolve.Catalysts.of(design, CATALYSTS);
        Pellet pellet = catalysts.pellets().get(0).orElseThrow();
        double oil = op.lhsv() * 999 * properties.gravity() * (catalyst / pellet.bulkDensity()) / 3600;
        var jsonCase = new BedSolvePlugTest.JsonCase(feed, op, properties, pelletName, metals);
        var streams = BedSolvePlugTest.streams(feed, op, properties, oil, metals);
        var thermo = new IsothermalBedThermo(AXIS, op.kelvin(), properties.density(), properties.viscosity(), 30, 1.6e-5, BedSolvePlugTest.cutDensity());
        var cuts = BedSolve.Cuts.of(CATALOG, PACKAGE, AXIS);
        List<Reaction> records = BedSolvePlugTest.records("desulfurisation_easy", "desulfurisation_hindered", "desulfurisation_refractory", "desulfurisation_bound",
                "denitrogenation", "denitrogenation_bound", "demetallation_vanadium", "demetallation_nickel", "asphaltene_conversion");
        double[] wetting = {Double.NaN};
        BedLife.Solve solve = (t, states, mark) -> {
            var inputs = new BedSolve.Inputs(design, catalysts, records, AXIS, cuts, states, streams[0], streams[1], List.of(), stepHours);
            var outcome = BedSolve.solve(inputs, thermo, () -> { });
            if (outcome instanceof BedSolve.Refused r) throw new AssertionError("refused at " + t + " h: " + r.reason());
            var solved = (BedSolve.Solved) outcome;
            wetting[0] = solved.table().zones().get(0).wetting();
            return new BedLife.Solved(solved.passes(), solved.conditions(), solved.classes(), solved.readings());
        };
        var level = cokeLevel(feed, pellet, op, properties, cokeReference);
        var pellets = new ArrayList<Pellet>();
        var start = new ArrayList<CatalystState>();
        pellets.add(pellet);
        start.add(new CatalystState(CokeLaw.start(level.level()), 0, 0, 0, 0, 0, 1, 0));
        assertEquals(1, slices, "the harness's bed is one state, as the solve's zone");
        var life = BedLife.run(pellets, start, solve, MARKS[MARKS.length - 1], stepHours, MARKS, com.wormzjl.icheme.science.catalyst.Regeneration.freeCarrier(records));
        var harness = FixedPlug.life(feed, pellet, op.with(op.mode(), wetting[0]), properties, cokeReference, metals, slices, stepHours, MARKS[MARKS.length - 1], MARKS);
        assertEquals(MARKS.length, life.rows().size());
        for (var row : life.rows()) System.out.printf("BITS life row at %s h: %08x%n", row.hours(), BedBits.of(row));
        for (int k = 0; k < MARKS.length; k++) {
            var a = life.rows().get(k);
            var b = harness.rows().get(k);
            System.out.printf("BAND hour %5.0f: sulfur %.5f / %.5f, nitrogen %.5f / %.5f, metals %.5f / %.5f, nickel %.5f / %.5f, vanadium %.5f / %.5f, asphaltenes %.5f / %.5f,"
                            + " sites %.5f / %.5f, metal mean %.6f / %.6f, top %.6f / %.6f, coke %.6f / %.6f, mouth pore %.4f / %.4f nm; wetting %.3f%n",
                    MARKS[k], a.readings().sulfur(), b.readings().sulfur(), a.readings().nitrogen(), b.readings().nitrogen(), a.readings().metals(), b.readings().metals(),
                    a.readings().nickel(), b.readings().nickel(), a.readings().vanadium(), b.readings().vanadium(), a.readings().asphaltenes(), b.readings().asphaltenes(),
                    a.meanSiteActivity(), b.meanSiteActivity(), a.metalAverage(), b.metalAverage(), a.metalTopZone(), b.metalTopZone(), a.cokeAverage(), b.cokeAverage(),
                    a.mouthPoreTopZone() * 1e9, b.mouthPoreTopZone() * 1e9, wetting[0]);
            // the wear's columns: within 2 % (measured: coke +1.4 %, the rest within 0.6 %; the gas's hydrogen falls along the bed in
            // the solve and raises the coke's level, which covers the metals' sites)
            String at = "hour " + MARKS[k];
            near(b.readings().metals(), a.readings().metals(), .02, at + " metals");
            near(b.readings().nickel(), a.readings().nickel(), .02, at + " nickel");
            near(b.readings().vanadium(), a.readings().vanadium(), .02, at + " vanadium");
            near(b.readings().asphaltenes(), a.readings().asphaltenes(), .02, at + " asphaltenes");
            near(b.meanSiteActivity(), a.meanSiteActivity(), .02, at + " mean site activity");
            near(b.metalAverage(), a.metalAverage(), .02, at + " metal, mean");
            near(b.metalTopZone(), a.metalTopZone(), .02, at + " metal, top");
            near(b.cokeAverage(), a.cokeAverage(), .02, at + " coke");
            near(b.mouthPoreTopZone(), a.mouthPoreTopZone(), .02, at + " mouth pore, top");
            // sulfur and nitrogen in -ln(1 - x): both on the zone's one state; the gas's hydrogen falls in the solve only.
            // Measured at 20 slices: sulfur -1.5 % to 0.0 %, nitrogen -3.9 % to -2.1 %.
            near(Math.log(1 - b.readings().sulfur()), Math.log(1 - a.readings().sulfur()), .03, at + " sulfur, -ln(1 - x)");
            near(Math.log(1 - b.readings().nitrogen()), Math.log(1 - a.readings().nitrogen()), .05, at + " nitrogen, -ln(1 - x)");
        }
        assertNotNull(jsonCase);
    }

    private static void near(double expected, double actual, double relative, String what) {
        assertEquals(expected, actual, relative * Math.abs(expected) + 1e-12, what);
    }
}
