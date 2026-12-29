package com.wormzjl.icheme.science.reactor;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.Cracking;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code science/reactor}'s pure laws against the law check's fixture (batch 2026-12-11-catalyst-trickle-bed, K3 part 1), at a
 * relative 1e-9 (the fixture is JavaScript's {@code Math}; this code is {@code DeterministicMath}): the cases {@code hydraulics},
 * {@code kernel} (rates and rows), {@code sulfurTerms} (the pellet factors from the case {@code pellets}, the law constants from
 * the bundled {@code desulfurisation_refractory} record) and {@code saturation}'s {@code capacity} and {@code equilibrium}; the
 * Henry constants of the cases' stated properties; the kernel's rows summing to 1 to the bit and closing the carbon. The fixture
 * is the byte-for-byte copy of {@code tools/catalyst-law/catalyst-law.json} in {@code science/catalyst}'s resource folder.
 */
class BedFixtureTest {
    /** The law check's fixture, read by its full path (the copy {@code science/catalyst}'s test reads too). */
    static final String FIXTURE = "/com/wormzjl/icheme/science/catalyst/catalyst-law.json";
    private static final JsonObject LAW = read();
    private static final JsonObject CASES = LAW.getAsJsonObject("cases");
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String PACKAGE = "icheme:refinery";
    /** The law check's units against SI: mol/cm³ to mol/m³, cm³/(g s) to m³/(kg s). */
    private static final double PER_CUBIC_CENTIMETRE = 1e6, CUBIC_CENTIMETRE_PER_GRAM = 1e-3;
    /** Hydrogen's molar mass as the records' profile takes it (tools/crude-grades/content-profile.mjs), kg/mol. */
    private static final double HYDROGEN_MOLAR_MASS = .002016;

    private static JsonObject read() {
        try (InputStream in = BedFixtureTest.class.getResourceAsStream(FIXTURE)) {
            return JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in, FIXTURE), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) { throw new AssertionError(e); }
    }
    private static void near(double expected, double actual, String what) {
        assertEquals(expected, actual, 1e-9 * Math.abs(expected) + 1e-300, what);
    }
    /** Mohanty, Saraf and Kunzru 1991's product form, held in the tests only (production cracks with Stangeland's form). */
    static final StangelandKernel.Form MOHANTY = new StangelandKernel.Form(229.5, 2.5, 50);

    /** Mohanty, Saraf and Kunzru 1991's rate (eq. 9) of a cut boiling at {@code boilingKelvin}, relative: 1.00 at the 638 K cut; 0 below 127 °C. Tests only. */
    static double mohantyRate(double boilingKelvin) {
        double t = boilingKelvin - 273.15;
        if (t < 127) return 0;
        return .494 + .52e-2 * t - 2.185e-5 * t * t + .312e-7 * t * t * t;
    }
    private static double d(JsonObject o, String key) { return o.get(key).getAsDouble(); }
    private static double[] array(JsonArray a) {
        var out = new double[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsDouble();
        return out;
    }
    private static Reaction.Catalytic law(String id) {
        return (Reaction.Catalytic) CATALOG.reaction(id).orElseThrow().law();
    }

    @Test void theTwoBedsHydraulicsAreTheLawChecks() {
        var beds = CASES.getAsJsonArray("hydraulics");
        assertEquals(2, beds.size());
        for (int b = 0; b < beds.size(); b++) {
            var in = beds.get(b).getAsJsonObject().getAsJsonObject("in"); var out = beds.get(b).getAsJsonObject().getAsJsonObject("out");
            assertEquals(BedHydraulics.SURFACE_TENSION, d(in, "sigma"), "the law check's surface tension");
            var flow = BedHydraulics.trickle(d(in, "L"), d(in, "G"), d(in, "rhoL"), d(in, "muL"), d(in, "rhoG"), d(in, "sigma"), d(in, "dp"), d(in, "void"));
            near(d(out, "dpdz"), flow.pressureGradient(), "bed " + b + " dP/dz");
            near(d(out, "sat"), flow.liquidSaturation(), "bed " + b + " saturation");
            near(d(out, "wet"), flow.wetting(), "bed " + b + " wetting");
            var same = BedHydraulics.of(d(in, "L"), d(in, "G"), d(in, "rhoL"), d(in, "muL"), d(in, "rhoG"), 1e-5, d(in, "sigma"), d(in, "dp"), d(in, "void"));
            assertEquals(flow, same, "both phases flowing: the trickle-bed form");
        }
    }

    private static List<StangelandKernel.Cut> fixtureCuts() {
        var k = CASES.getAsJsonObject("kernel");
        double[] tb = array(k.getAsJsonArray("tb")), lo = array(k.getAsJsonArray("lo")), hi = array(k.getAsJsonArray("hi"));
        var cuts = new ArrayList<StangelandKernel.Cut>();
        for (int i = 0; i < tb.length; i++) cuts.add(new StangelandKernel.Cut(tb[i] + 273.15, lo[i] + 273.15, hi[i] + 273.15));
        return cuts;
    }

    @Test void theCutsRangesFromTheRecordsAreTheLawChecks() {
        var k = CASES.getAsJsonObject("kernel");
        double[] tb = array(k.getAsJsonArray("tb")), lo = array(k.getAsJsonArray("lo")), hi = array(k.getAsJsonArray("hi"));
        var pack = CATALOG.requirePackage(PACKAGE);
        int n = tb.length;
        double[] boiling = new double[n]; Double[] lower = new Double[n], upper = new Double[n];
        for (int i = 0; i < n; i++) {
            String id = String.format("crude_pc%02d", i + 1);
            boiling[i] = pack.properties().stream().filter(p -> p.component().equals(id)).findFirst().orElseThrow().normalBoilingPoint();
            lower[i] = CATALOG.name(id).lowerKelvin(); upper[i] = CATALOG.name(id).upperKelvin();
        }
        assertNull(lower[0], "crude_pc01 is open below");
        assertNull(upper[n - 1], "crude_pc12 is open above");
        var cuts = StangelandKernel.cuts(boiling, lower, upper);
        for (int i = 0; i < n; i++) {
            near(tb[i], cuts.get(i).boilingKelvin() - 273.15, "tb " + i);
            near(lo[i], cuts.get(i).lowerKelvin() - 273.15, "lo " + i);
            near(hi[i], cuts.get(i).upperKelvin() - 273.15, "hi " + i);
        }
    }

    @Test void theKernelsRatesAndRowsAreTheLawChecksAndEachRowSumsToOne() {
        var cuts = fixtureCuts();
        var sets = CASES.getAsJsonObject("kernel").getAsJsonArray("sets");
        assertEquals(3, sets.size());
        int rows = 0, none = 0;
        for (var element : sets) {
            var set = element.getAsJsonObject();
            String form = set.get("form").getAsString();
            var kernelForm = form.equals("mohanty") ? MOHANTY : StangelandKernel.Form.STANGELAND;
            double b = d(set, "B"), c = d(set, "C");
            double[] rate = array(set.getAsJsonArray("rate"));
            var products = set.getAsJsonArray("products");
            for (int j = 0; j < cuts.size(); j++) {
                String at = form + " B " + b + " C " + c + " cut " + j;
                double r = form.equals("mohanty") ? mohantyRate(cuts.get(j).boilingKelvin()) : StangelandKernel.stangelandRate(d(set, "A"), cuts.get(j).boilingKelvin());
                near(rate[j], r, at + " rate");
                var p = products.get(j).getAsJsonObject();
                double[] cut = array(p.getAsJsonArray("cut"));
                var row = StangelandKernel.row(cuts, j, b, c, kernelForm);
                if (row.isEmpty()) {
                    assertEquals(1, d(p, "kept"), at + ": no row, the law check keeps it whole");
                    assertEquals(0, d(p, "c4"), at); assertEquals(0, d(p, "c5"), at);
                    for (double x : cut) assertEquals(0, x, at);
                    none++;
                    continue;
                }
                var got = row.get();
                near(d(p, "c4"), got.entry(0), at + " butanes");
                near(d(p, "c5"), got.entry(1), at + " pentanes");
                near(d(p, "kept"), got.kept(), at + " kept");
                for (int i = 0; i < cut.length; i++) near(cut[i], got.cuts()[i], at + " to cut " + i);
                assertEquals(1.0, got.total(), at + ": the row sums to 1 to the bit");
                for (int k = 0; k < got.entries(); k++) assertTrue(got.entry(k) >= 0, at + " entry " + k);
                rows++;
            }
        }
        assertTrue(rows > 20 && none > 0, rows + " rows, " + none + " cuts too light");
    }

    @Test void theKernelsHydrogenClosesTheCarbon() {
        var cuts = fixtureCuts();
        var species = CATALOG.crackingSpecies(PACKAGE);
        double[] share = new double[cuts.size()];
        for (int i = 0; i < share.length; i++) share[i] = hydrogenShare(species, String.format("crude_pc%02d", i + 1));
        double butanes = hydrogenShare(species, "N-butane"), pentanes = hydrogenShare(species, "N-pentane");
        for (int j = 0; j < cuts.size(); j++) {
            var row = StangelandKernel.row(cuts, j, 0, .8, StangelandKernel.Form.STANGELAND);
            if (row.isEmpty()) continue;
            var r = row.get();
            double g = r.hydrogenPerKilogram(share[j], new double[]{butanes, pentanes}, share);
            double products = r.entry(0) * butanes + r.entry(1) * pentanes;
            for (int i = 0; i < share.length; i++) products += r.cuts()[i] * share[i];
            products /= 1 - r.kept();
            assertEquals(1 - share[j], (1 + g) * (1 - products), 1e-14, "cut " + j + ": the products of a kilogram cracked hold its carbon");
            assertTrue(g > 0, "cut " + j + ": lighter products take hydrogen");
        }
    }

    private static double hydrogenShare(List<Cracking.Species> species, String id) {
        var s = species.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow(() -> new AssertionError("no species " + id));
        double h = s.hydrogen() * 1.008, c = s.carbon() * 12.011;
        return h / (c + h);
    }

    @Test void theSulfurTermsAreTheLawChecks() {
        var law = law("desulfurisation_refractory");
        var pellets = CASES.getAsJsonObject("pellets");
        double referenceSites = d(pellets.getAsJsonObject("reference").getAsJsonObject("out"), "sites");
        double termUnit = DeterministicMath.pow(1 / PER_CUBIC_CENTIMETRE, law.hydrogenOrder());
        var cases = CASES.getAsJsonArray("sulfurTerms");
        assertEquals(48, cases.size());
        for (var element : cases) {
            var c = element.getAsJsonObject();
            var out = pellets.getAsJsonObject(c.get("pellet").getAsString()).getAsJsonObject("out");
            double t = d(c, "T");
            String at = c.get("pellet").getAsString() + " at " + t + " K, " + d(c, "cH2") + " and " + d(c, "cH2S") + " mol/cm3";
            double term = RateTerms.sulfurHydrogen(BedKinetics.Row.of(law), t, d(c, "cH2") * PER_CUBIC_CENTIMETRE, d(c, "cH2S") * PER_CUBIC_CENTIMETRE, d(out, "kH2S"));
            near(d(c, "direct"), term * termUnit, at + " direct route's terms");
            near(d(c, "hydrogenation"), term * termUnit, at + " hydrogenation route's terms");
            near(d(c, "arrhenius"), RateTerms.arrhenius(law.activationJoulePerMole(), law.referenceKelvin(), t), at + " Arrhenius");
            double rate = RateTerms.classRate(BedKinetics.Row.of(law), t, d(out, "sites") / referenceSites, d(out, "direct"), d(out, "hydrogenation"), term, term);
            near(d(c, "refractory"), rate / CUBIC_CENTIMETRE_PER_GRAM, at + " refractory class's rate");
        }
    }

    @Test void saturationsCapacityAndEquilibriumAreTheLawChecks() {
        var saturation = CASES.getAsJsonObject("saturation");
        var species = CATALOG.crackingSpecies(PACKAGE);
        var capacity = saturation.getAsJsonArray("capacity");
        var names = CATALOG.conservedComponents(PACKAGE);
        var saturable = CATALOG.saturableHydrogen(PACKAGE);
        assertEquals(12, capacity.size());
        for (var element : capacity) {
            var c = element.getAsJsonObject(); String id = c.get("id").getAsString();
            var s = species.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
            // The law check's capacity form (K0.6, a fit), held here only: production reads the records' saturable_hydrogen.
            double share = Math.min(1, Math.max(0, .4 * (2.2 - s.hydrogen() / s.carbon())));
            double molesPerKilogram = .5 * share * (s.carbon() / s.molarMass());
            near(d(c, "fa"), share, id + " aromatic share");
            near(d(c, "carbon"), s.carbon() / s.molarMass(), id + " carbon, mol/kg");
            near(d(c, "capacity"), molesPerKilogram, id + " capacity, mol/kg");
            // The records hold it in kg of hydrogen per kg, to six digits.
            double record = saturable[names.indexOf(id)], fixture = d(c, "capacity") * HYDROGEN_MOLAR_MASS;
            assertEquals(fixture, record, 1e-5 * fixture, id + " saturable_hydrogen against the law check's capacity");
        }
        var law = law("saturation").saturation().orElseThrow();
        var equilibrium = saturation.getAsJsonArray("equilibrium");
        assertEquals(9, equilibrium.size());
        for (var element : equilibrium) {
            var c = element.getAsJsonObject();
            near(d(c, "share"), RateTerms.saturationShare(law, d(c, "T"), d(c, "pH2") * 1e6), "equilibrium at " + d(c, "T") + " K and " + d(c, "pH2") + " MPa");
        }
    }

    /** What aromatics, nitrogen and ammonia leave of the hydrogenation sites, and a cut's rate through the pellet's pores, on either side of the first step's end. */
    @Test void saturationsSitesAndStepsAreTheLawChecks() {
        var law = law("saturation");
        var steps = law.saturation().orElseThrow();
        double atom = .014007;
        var sites = CASES.getAsJsonObject("saturation").getAsJsonArray("sites");
        assertEquals(4, sites.size());
        for (var element : sites) {
            var c = element.getAsJsonObject();
            near(d(c, "free"), RateTerms.nitrogenInhibition(law.nitrogenConstant(), RateTerms.ammoniaWeight(law), d(c, "nitrogen"), d(c, "ammonia") / atom, atom, 1,
                    steps.aromaticsConstant() * d(c, "capacity") * HYDROGEN_MOLAR_MASS), "the sites free at " + c);
        }
        var rates = CASES.getAsJsonObject("saturation").getAsJsonArray("rates");
        assertEquals(36, rates.size());
        for (var element : rates) {
            var c = element.getAsJsonObject();
            var pellet = com.wormzjl.icheme.science.catalyst.CatalystLawFixtureTest.pellet(c.get("pellet").getAsString());
            double size = d(c, "size") * 1e-9, volume = 999 * d(c, "sg") / (pellet.bulkDensity() * d(c, "rhoL"));
            double got = BedKinetics.saturation(steps, d(c, "k") / 3600, volume, d(c, "share"), d(c, "held"), pellet, bulk -> com.wormzjl.icheme.science.catalyst.PoreDiffusion.effective(bulk, pellet, size, pellet.poreDiameter()),
                    new BedKinetics.Liquid(d(c, "T"), d(c, "muL"), 1, 0, 1), size);
            near(d(c, "rate"), got * 3600, c.toString());
        }
    }

    /** At the first step's end the rate has no jump: a millionth of a share either side moves it by as much. */
    @Test void saturationsRateIsContinuousWhereTheFirstStepEnds() {
        var steps = law("saturation").saturation().orElseThrow();
        var pellet = com.wormzjl.icheme.science.catalyst.CatalystLawFixtureTest.pellet("reference");
        var liquid = new BedKinetics.Liquid(650, 3e-4, 1, 0, 1);
        java.util.function.DoubleUnaryOperator rate = held -> BedKinetics.saturation(steps, 2e-3, 2e-3, .8, held, pellet, bulk -> com.wormzjl.icheme.science.catalyst.PoreDiffusion.effective(bulk, pellet, 1e-9, pellet.poreDiameter()), liquid, 1e-9);
        double end = steps.firstStepShare(), at = rate.applyAsDouble(end);
        assertTrue(at > 0, "the later steps go on");
        assertEquals(at, rate.applyAsDouble(end - 1e-6), 2.1e-9, "below its end");
        assertEquals(at, rate.applyAsDouble(end + 1e-6), 2.1e-9, "above it");
        assertEquals(0, rate.applyAsDouble(.8), 0, "at the equilibrium");
        assertEquals(0, rate.applyAsDouble(.9), 0, "over it no step runs back");
    }

    /** Each fixture case's stated properties: the Henry constants from its specific gravity, liquid density and temperature. */
    @Test void theCasesHenryConstantsAreKorstenAndHoffmannsAsTheLawCheckReadsThem() {
        record Stated(String name, JsonObject properties, double kelvin) {}
        var cases = new ArrayList<Stated>();
        var plug = CASES.getAsJsonObject("sulfurPlug");
        cases.add(new Stated("sulfurPlug", plug.getAsJsonObject("properties"), d(plug.getAsJsonObject("op"), "T")));
        var nitrogen = CASES.getAsJsonObject("nitrogenPlug");
        for (String k : List.of("diesel", "residue")) cases.add(new Stated("nitrogenPlug." + k, nitrogen.getAsJsonObject(k).getAsJsonObject("properties"), d(nitrogen.getAsJsonObject(k).getAsJsonObject("op"), "T")));
        for (String k : List.of("residueZone", "bedCut", "standingRun", "wear")) cases.add(new Stated(k, CASES.getAsJsonObject(k).getAsJsonObject("properties"), d(CASES.getAsJsonObject(k).getAsJsonObject("op"), "T")));
        var sat = CASES.getAsJsonObject("saturation");
        cases.add(new Stated("saturation.plug", sat.getAsJsonObject("plug").getAsJsonObject("properties"), d(sat.getAsJsonObject("plug").getAsJsonObject("op"), "T")));
        var off = sat.getAsJsonObject("plugOffReference");
        cases.add(new Stated("saturation.plugOffReference", off.getAsJsonObject("properties"), d(off.getAsJsonObject("op"), "T")));
        cases.add(new Stated("saturation.plugOffReference reference", off.getAsJsonObject("referenceProperties"), d(LAW.getAsJsonObject("constants").getAsJsonObject("SAT"), "T0")));
        for (var c : cases) {
            var p = c.properties; double t = c.kelvin, sg = d(p, "sg"), rho = d(p, "rhoL");
            near(d(p, "henryH2"), Solubility.henry(Solubility.hydrogenLambda(t, sg), rho), c.name + " hydrogen's Henry constant");
            near(d(p, "henryH2S"), Solubility.henry(Solubility.hydrogenSulfideLambda(t), rho), c.name + " hydrogen sulfide's Henry constant");
            assertEquals(t > 653.15 || sg > .97, Solubility.outside(t, sg), c.name + " notice");
        }
        assertTrue(Solubility.outside(673.15, .9), "above 380 C: a notice");
        assertFalse(Solubility.outside(618.15, .85), "a diesel at 345 C: inside");
    }
}
