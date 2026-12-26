package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.flowsheet.SheetTags;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.solute.SourWaterLaw;
import com.wormzjl.icheme.science.solute.SourWaterLaw.Species;
import com.wormzjl.icheme.science.solute.Speciation;
import com.wormzjl.icheme.science.solute.TagModel;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Hydrogen sulfide's ionisation in free water (batch 2026-12-25-amine-absorption, W1) against {@link SourWaterLaw} at the same
 * totals and the same Henry constants, alone, with ammonia and with hydrogen chloride; then one vessel through
 * {@link SoluteExchange} and one sheet drum through {@link SheetTags#speciate}.
 *
 * <p>The differences and their causes. The record's one slope gives 0.81 to 1.00 of Edwards' constant from 25 to 120 °C, so
 * hydrogen sulfide alone ionises 0.90 to 1.00 of the law's share. The ammonia record (Sander) gives 0.98 of Edwards' at 25 °C and
 * 0.83 at 110 °C. Both leave a little more of the pair molecular: the two fugacities are 1.07 of the law's at 40 °C and 1.12 to
 * 1.13 at 110 °C. The game's pH is on molality, the law's on activity: 0.07 to 0.25 lower in a strong sour water.</p>
 */
class SourWaterSpeciationTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "HydrogenSulfide", "Ammonia"));
    private static final TagModel TAGS = MODEL.tagModel();
    private static final int SULFIDE = MODEL.components().indexOf("HydrogenSulfide"), AMMONIA = MODEL.components().indexOf("Ammonia"), WATER = MODEL.componentCount() - 1;

    private static Reaction.Ionisation law(String id) { return (Reaction.Ionisation) CATALOG.reaction(id).orElseThrow().law(); }

    /** Ions in mol, the pH and the two fugacities, Pa. */
    private record Answer(double ammonium, double bisulfide, double chloride, double pH, double ammoniaPascal, double sulfidePascal) {}

    /** The game's speciation of 1 kg of water, the gases at Edwards' Henry constants; the law's own answer in {@code edwards}. */
    private static Answer solve(SourWaterLaw.State edwards, double celsius, double nitrogen, double sulfur, double chlorine) {
        double t = celsius + 273.15;
        var henry = new SourWaterLaw.State();
        SourWaterLaw.solve(t, 1, 1, 0, henry);
        double ammonia = henry.ammoniaPascal / henry.molality(Species.AMMONIA), sulfide = henry.hydrogenSulfidePascal / henry.molality(Species.HYDROGEN_SULFIDE);
        var r = Speciation.solve(List.of(new Speciation.Species(law("ammonia_ionisation"), nitrogen, ammonia), new Speciation.Species(law("hydrogen_sulfide_ionisation"), sulfur, sulfide),
                new Speciation.Species(law("hydrogen_chloride_ionisation"), chlorine, 1e3)), law("water_ionisation"), 1, 0, t);
        SourWaterLaw.solve(t, nitrogen, sulfur, 0, chlorine, 0, edwards);
        var ions = r.ions();
        return new Answer(ions[0], ions[1], ions[2], r.pH(), (nitrogen - ions[0]) * ammonia, (sulfur - ions[1]) * sulfide);
    }

    private static double molalPh(SourWaterLaw.State state) { return -Math.log10(state.molality(Species.HYDROGEN_ION)); }

    /** (a) Alone it hardly ionises: 0.03 to 0.6 % of it, at pH 3.2 to 4.5. */
    @Test void aloneItHardlyIonises() {
        var edwards = new SourWaterLaw.State();
        for (double celsius : new double[]{25, 60, 90, 120}) for (double molal : new double[]{.01, .1, 1}) {
            var a = solve(edwards, celsius, 0, molal, 0);
            String at = celsius + " C, " + molal + " mol/kg";
            assertTrue(a.bisulfide / molal > 3e-4 && a.bisulfide / molal < 6e-3, at + ": " + a.bisulfide / molal);
            // The share goes as the root of the constant: 0.81 of it at worst.
            assertEquals(1, a.bisulfide / edwards.molality(Species.BISULFIDE), .1, at + ": the ions");
            assertEquals(molalPh(edwards), a.pH, .05, at + ": the pH");
        }
        assertEquals(1, solve(edwards, 25, 0, .1, 0).bisulfide / edwards.molality(Species.BISULFIDE), 1e-3, "at the record's reference");
    }

    /** (b) With ammonia, mole for mole, each neutralises the other: the pH, the ion shares and the pressures over a sour water. */
    @Test void ammoniaAndItNeutraliseEachOther() {
        var edwards = new SourWaterLaw.State();
        for (double celsius : new double[]{40, 110}) for (double molal : new double[]{.05, .3, 1}) {
            var a = solve(edwards, celsius, molal, molal, 0);
            String at = celsius + " C, " + molal + " mol/kg";
            System.out.printf(Locale.ROOT, "W1 pair %s: ammonium %.4f (law %.4f), bisulfide %.4f (%.4f), pH %.3f (%.3f, on molality %.3f), NH3 %.1f Pa (%.3f of the law's), H2S %.0f Pa (%.3f)%n", at,
                    a.ammonium / molal, edwards.molality(Species.AMMONIUM) / molal, a.bisulfide / molal, edwards.molality(Species.BISULFIDE) / molal, a.pH, edwards.pH, molalPh(edwards),
                    a.ammoniaPascal, a.ammoniaPascal / edwards.ammoniaPascal, a.sulfidePascal, a.sulfidePascal / edwards.hydrogenSulfidePascal);
            assertTrue(a.ammonium / molal > (celsius == 40 ? .9 : .7), at + ": ammonium");
            assertEquals(a.ammonium, a.bisulfide, 1e-3 * molal, at + ": one for one");
            assertEquals(edwards.molality(Species.AMMONIUM), a.ammonium, .03 * molal, at + ": the ammonium");
            assertEquals(edwards.molality(Species.BISULFIDE), a.bisulfide, .03 * molal, at + ": the bisulfide");
            assertEquals(molalPh(edwards), a.pH, .025, at + ": the pH");
            double most = celsius == 40 ? 1.08 : 1.14;
            assertTrue(a.ammoniaPascal > edwards.ammoniaPascal && a.ammoniaPascal < most * edwards.ammoniaPascal, at + ": ammonia " + a.ammoniaPascal);
            assertTrue(a.sulfidePascal > edwards.hydrogenSulfidePascal && a.sulfidePascal < most * edwards.hydrogenSulfidePascal, at + ": hydrogen sulfide " + a.sulfidePascal);
        }
    }

    /** (c) Hydrogen chloride takes the ammonium first: the bisulfide falls by the chloride and the hydrogen sulfide's pressure rises. */
    @Test void chlorideTakesTheAmmoniumFirst() {
        var edwards = new SourWaterLaw.State();
        for (double celsius : new double[]{40, 110}) {
            var without = solve(edwards, celsius, .3, .3, 0);
            var last = without;
            for (double chlorine : new double[]{.02, .1, .25}) {
                var a = solve(edwards, celsius, .3, .3, chlorine);
                String at = celsius + " C, chloride " + chlorine;
                assertTrue(a.chloride > .98 * chlorine, at + ": the acid is ions");
                assertEquals(a.ammonium - a.chloride, a.bisulfide, 1e-4, at + ": the bisulfide has the ammonium the chloride leaves");
                assertTrue(a.bisulfide < last.bisulfide && a.pH < last.pH && a.sulfidePascal > last.sulfidePascal && a.ammoniaPascal < last.ammoniaPascal, at);
                assertTrue(a.ammoniaPascal < 1.5 * edwards.ammoniaPascal && a.sulfidePascal < 1.15 * edwards.hydrogenSulfidePascal, at + ": against the law");
                last = a;
            }
        }
    }

    private static double[] sour(double molal) {
        var moles = new double[WATER + 1];
        moles[WATER] = 100 / MODEL.molecularWeight(WATER);
        moles[SULFIDE] = moles[AMMONIA] = 100 * molal;
        moles[MODEL.components().indexOf("Nitrogen")] = 5;
        return moles;
    }

    private static int tag(String id) {
        for (int t = 0; t < TAGS.tagCount(); t++) if (TAGS.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }

    /**
     * (d) and (e) A vessel of 100 kg of water with 1 mol/kg of each at 40 °C: 93 % of both on the water as tags, nitrogen and
     * sulfur the same to rounding, the pressures those of the law with the cubic's own solubility (hydrogen sulfide 1.2 of the
     * law's). A second start moves nothing.
     */
    @Test void aVesselHoldsItsSourWaterAsIons() {
        double t = 313.15;
        var moles = sour(1);
        var state = MODEL.flashTP(t, 2e6, moles, NOOP);
        var plain = new PassiveNetwork.Reservoir(1, 0, state);
        var node = new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, plain.inventory().withTags(TAGS.defaults(moles)));
        var graph = SoluteExchange.exchange(new PassiveNetwork(List.of(node), List.of()), MODEL, NOOP).graph();
        var after = graph.reservoirs().getFirst();
        var held = after.inventory();
        double bisulfide = held.tags().get(tag("bisulfide"), WATER) / .032065, ammonium = held.tags().get(tag("ammonium"), WATER) / .014007;
        assertEquals(.9306, bisulfide / 100, .002);
        assertEquals(.9306, ammonium / 100, .002);
        assertEquals(100, held.moles()[SULFIDE] + bisulfide, 1e-12 * 100, "sulfur");
        assertEquals(100, held.moles()[AMMONIA] + ammonium, 1e-12 * 100, "nitrogen");
        assertEquals(held.tags().total(tag("bisulfide")), held.tags().get(tag("bisulfide"), WATER), 0, "on the water alone");
        var edwards = new SourWaterLaw.State();
        SourWaterLaw.solve(t, 1, 1, 0, edwards);
        double sulfide = held.moles()[SULFIDE] * SoluteExchange.fugacityPerMole(MODEL, after.state(), SULFIDE), ammonia = held.moles()[AMMONIA] * SoluteExchange.fugacityPerMole(MODEL, after.state(), AMMONIA);
        assertEquals(1.198, sulfide / edwards.hydrogenSulfidePascal, .01, "hydrogen sulfide over the water");
        assertEquals(.942, ammonia / edwards.ammoniaPascal, .01, "ammonia over the water");
        var again = SoluteExchange.exchange(graph, MODEL, NOOP).graph().reservoirs().getFirst().inventory();
        assertEquals(held.moles()[SULFIDE], again.moles()[SULFIDE], 1e-3 * held.moles()[SULFIDE], "steady");
    }

    /** (d) and (e) The same water in a sheet's drum: the world's law on the held stream, the mass it turned to ions booked. */
    @Test void aSheetDrumHoldsItsSourWaterAsIons() {
        var thermo = new FlowThermo(MODEL, CATALOG, "icheme:refinery", NOOP);
        var moles = sour(1);
        var state = MODEL.flashTP(313.15, 2e6, moles, NOOP);
        var held = new FlowStream(313.15, 2e6, moles, state.enthalpy(), thermo.atTemperature(313.15, 2e6, moles, com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY).mass(), state, TAGS.defaults(moles));
        var report = new Report();
        var out = SheetTags.speciate(thermo, held, report);
        double bisulfide = out.tags().get(tag("bisulfide"), WATER) / .032065, ammonium = out.tags().get(tag("ammonium"), WATER) / .014007;
        assertEquals(.9306, bisulfide / 100, .002);
        assertEquals(100, out.amounts()[SULFIDE] + bisulfide, 1e-12 * 100, "sulfur");
        assertEquals(100, out.amounts()[AMMONIA] + ammonium, 1e-12 * 100, "nitrogen");
        assertEquals(bisulfide * MODEL.molecularWeight(SULFIDE) + ammonium * MODEL.molecularWeight(AMMONIA), report.massOut(), 1e-9, "the fluid's mass that became ions");
        assertEquals(7.6, report.readings().get(SheetTags.PH), .1, "the pH");
    }
}
