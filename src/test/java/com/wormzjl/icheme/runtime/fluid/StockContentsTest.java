package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.StockContents;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.science.solute.TagUnits;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A stock's contents as numbers (batch 2026-11-16-solute-reaction-system, WP9 P1): {@link StockContents} on the network
 * model's tag axis, and a vessel's view ({@link TankOutlets#contents}). The medium crude reads its assay's own targets; water
 * leaves the oil's numbers alone; the free water's pH is the wall digest's acid side law.
 */
class StockContentsTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String PACKAGE = FluidMaterialCatalog.networkPackage(CATALOG);
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final StockContents.Axis AXIS = FluidWorldAuthority.contentsAxis(CATALOG, MODEL);
    private static final String CRUDE = "icheme:medium_crude";

    private static int tag(String id) { int t = MODEL.tagModel().indexOf(id); assertTrue(t >= 0, id); return t; }
    private static int component(String name) { int c = MODEL.components().indexOf(name); assertTrue(c >= 0, name); return c; }
    private static double target(String key) {
        return com.google.gson.JsonParser.parseString(CATALOG.resources().get("data/icheme/materials/assays/medium_crude.json")).getAsJsonObject()
                .getAsJsonObject("content").getAsJsonObject("targets").get(key).getAsDouble();
    }
    private static FluidPresetCatalog.Preset preset() {
        return FluidPresetCatalog.resolve(CATALOG).stream().filter(p -> p.id().equals(CRUDE)).findFirst().orElseThrow();
    }
    /** 1 000 mol of the medium crude's preset, then {@code water} mol of water. */
    private static double[] crude(double water) {
        var x = preset().moleFractions();var n = new double[MODEL.componentCount()];
        for (int c = 0; c < x.length; c++) n[c] = 1000 * x[c];
        n[MODEL.tagModel().water()] += water;
        return n;
    }
    /** The assay's contents on {@code moles}: kg of each tag on each carrier. */
    private static TagSet tags(double[] moles) {
        var content = CATALOG.assayContent(PACKAGE, CRUDE).orElseThrow().contents();var axis = MODEL.tagModel();
        var kg = new double[axis.tagCount()][axis.carrierCount()];
        for (int t = 0; t < kg.length; t++) for (int c = 0; c < kg[t].length; c++) kg[t][c] = content[t][c] * moles[c] * axis.molarMassAt(c);
        return axis.set(kg);
    }
    private static double oilKg(double[] n) {
        double kg = 0;for (int c = 0; c < n.length; c++) if (c != MODEL.tagModel().water()) kg += n[c] * MODEL.tagModel().molarMassAt(c);
        return kg;
    }
    /** An all-liquid stock of {@code n} at 25 °C: its water is its free water with the acid and the base in it, the rest its oil. */
    private static StockContents.Stock stock(TagSet tags, double[] n) { return stock(tags, n, 298.15); }
    private static StockContents.Stock stock(TagSet tags, double[] n, double kelvin) {
        double[] oil = n.clone(), aqueous = new double[n.length];
        for (int c : new int[]{MODEL.tagModel().water(), AXIS.acidCompound(), AXIS.baseCompound()}) { aqueous[c] = n[c]; oil[c] = 0; }
        int water = MODEL.tagModel().water();
        double ph = READER.pH(n, oil, aqueous, READER.tags(MODEL.tagModel()).ions(tags, 1), n[water] * MODEL.tagModel().molarMassAt(water), kelvin, 1e5);
        return new StockContents.Stock(tags, n, oil, aqueous, ph);
    }
    private static final com.wormzjl.icheme.science.aqueous.WaterReader READER = com.wormzjl.icheme.science.aqueous.WaterReader.of(CATALOG.aqueous(), MODEL.components());
    /** {@code node} with its water read, as the engine leaves it with an interval. */
    private static PassiveNetwork.Reservoir read(PassiveNetwork.Reservoir node) { return node.withPH(com.wormzjl.icheme.science.fluid.network.WaterReadings.of(node, MODEL)); }

    @Test
    void theAxisIsTheNetworkModelsWithItsOilAndItsAcidAndBase() {
        assertNotNull(AXIS);
        assertEquals(CATALOG.conservedComponents(PACKAGE), MODEL.components(), "the model's list is the package's conserved order");
        var x = preset().moleFractions();
        for (int c = 0; c < x.length; c++) if (x[c] > 0) assertTrue(AXIS.oil()[c], MODEL.components().get(c) + ": a crude carrier is oil");
        assertFalse(AXIS.oil()[MODEL.tagModel().water()]);
        assertFalse(AXIS.oil()[component("HydrogenChloride")]);assertFalse(AXIS.oil()[component("Ammonia")]);
        assertEquals(component("HydrogenChloride"), AXIS.acidCompound());assertEquals(component("Ammonia"), AXIS.baseCompound());
        assertEquals(tag("acid_chloride"), AXIS.acidIon());assertEquals(tag("ammonium"), AXIS.baseIon());assertEquals(tag("caustic"), AXIS.caustic());
    }

    /** The medium crude reads its assay's targets; nickel and vanadium (no target) the whole crude's mass-weighted contents. */
    @Test
    void theMediumCrudeReadsItsAssaysTargets() {
        var n = crude(0);var r = StockContents.of(AXIS, stock(tags(n), n));
        assertNotNull(r);assertTrue(r.stated());assertTrue(Double.isNaN(r.ph()), "no free water: no pH");
        assertEquals(target("sulfur_mass_percent"), r.sulfur(), 1e-9 * r.sulfur(), "sulfur, wt%");
        assertEquals(target("resins_mass_percent"), r.resins(), 1e-9 * r.resins(), "resins, wt%");
        assertEquals(target("asphaltenes_mass_percent"), r.asphaltenes(), 1e-9 * r.asphaltenes(), "asphaltenes, wt%");
        double chlorine = target("chloride_mg_per_kg");
        assertEquals(chlorine * target("hydrolysable_share"), r.hydrolysableChloride(), 1e-9 * chlorine, "hydrolysable chloride, mg Cl/kg");
        var content = CATALOG.assayContent(PACKAGE, CRUDE).orElseThrow().contents();double oil = oilKg(n);
        for (String id : new String[]{"nickel", "vanadium"}) {
            double kg = 0;for (int c = 0; c < n.length; c++) kg += content[tag(id)][c] * n[c] * MODEL.tagModel().molarMassAt(c);
            double expected = 1e6 * kg / oil;
            assertEquals(expected, id.equals("nickel") ? r.nickel() : r.vanadium(), 1e-9 * expected, id + ", mg/kg");
            assertTrue(expected > 1 && expected < 400, id + " " + expected);
        }
        // Salt in mg of sodium chloride per kg of oil: the assay's 91 mg of Cl per kg (salt and hydrolysable chloride) times
        // 58.443 / 35.453, 150.0 mg/kg; no density enters.
        double salt = chlorine * 58.443 / 35.453;
        assertEquals(salt, r.salt(), 1e-9 * salt, "salt, mg NaCl/kg");
        assertEquals(150.0, r.salt(), .05, "the medium crude's 91 mg of Cl per kg as sodium chloride");
        System.out.printf(Locale.ROOT, "WP9P1_MEDIUM sulfur %.4f wt%% nickel %.3f vanadium %.3f mg/kg asphaltenes %.3f resins %.3f wt%% hydrolysable %.3f mg/kg acid %.4f mg KOH/g salt %.3f mg NaCl/kg (chlorine %.6g kg/kg)%n",
                r.sulfur(), r.nickel(), r.vanadium(), r.asphaltenes(), r.resins(), r.hydrolysableChloride(), r.acidNumber(), r.salt(), r.salt() / 1e6 * 35.453 / 58.443);
    }

    @Test
    void waterBesideTheOilLeavesItsNumbersAlone() {
        var dry = crude(0);var wet = crude(1000);
        var a = StockContents.of(AXIS, stock(tags(dry), dry));
        var b = StockContents.of(AXIS, stock(tags(wet), wet));
        assertEquals(.5, wet[MODEL.tagModel().water()] / Arrays.stream(wet).sum(), 1e-12, "half its moles are water");
        for (var pair : new double[][]{{a.sulfur(), b.sulfur()}, {a.nickel(), b.nickel()}, {a.vanadium(), b.vanadium()}, {a.asphaltenes(), b.asphaltenes()},
                {a.resins(), b.resins()}, {a.salt(), b.salt()}, {a.hydrolysableChloride(), b.hydrolysableChloride()}, {a.acidNumber(), b.acidNumber()}})
            assertEquals(pair[0], pair[1], 1e-12 * Math.abs(pair[0]));
        assertEquals(7, b.ph(), .01, "neutral water");
    }

    /** Water alone: the pH alone; the plan's 7.4 cases by the one water chemistry, as the wall's digest reads them. */
    @Test
    void waterAloneReadsItsPhAlone() {
        int water = MODEL.tagModel().water();double perKg = 1 / MODEL.tagModel().molarMassAt(water);
        // On the hydrogen ion's activity: 0.025 over the logarithm of its molality. At exact neutralisation a millionth of the
        // ammonia stays molecular: 5.93.
        double[][] cases = {{.00274, 0, 2.585}, {.00274, .00137, 2.886}, {.00274, .00274, 5.926}};
        for (var k : cases) {
            var n = new double[MODEL.componentCount()];n[water] = perKg;n[component("HydrogenChloride")] = k[0];n[component("Ammonia")] = k[1];
            var r = StockContents.of(AXIS, stock(null, n));
            assertNotNull(r);
            assertTrue(Double.isNaN(r.sulfur()) && Double.isNaN(r.salt()) && Double.isNaN(r.nickel()), "no oil: no oil rows");
            assertFalse(r.oil());assertFalse(r.stated());
            assertEquals(k[2], r.ph(), .01, "hydrogen chloride " + k[0] + " ammonia " + k[1] + " mol in 1 kg");
        }
        // The same acid as its ion: an account counts with the compound.
        var n = new double[MODEL.componentCount()];n[water] = perKg;
        var kg = new double[MODEL.tagModel().tagCount()][MODEL.tagModel().carrierCount()];kg[tag("acid_chloride")][water] = .00274 * MODEL.tagModel().tags().get(tag("acid_chloride")).molarMass();
        assertEquals(2.585, StockContents.of(AXIS, stock(MODEL.tagModel().set(kg), n)).ph(), .01, "the ion tag alone");
        // A debt on the account (negative ions in transit) still reads: 0.00274 mol of compound less 0.001 mol owed.
        n[component("HydrogenChloride")] = .00274;kg[tag("acid_chloride")][water] = -.001 * MODEL.tagModel().tags().get(tag("acid_chloride")).molarMass();
        double ph = StockContents.of(AXIS, stock(MODEL.tagModel().set(kg), n)).ph();
        assertEquals(2.778, ph, .01, "the debt is taken off the compound");
        assertNull(StockContents.of(AXIS, stock(null, new double[MODEL.componentCount()])), "nothing held: none");
    }

    @Test
    void aStockWithoutTagsReadsItsDefaultContents() {
        var n = crude(0);
        var none = StockContents.of(AXIS, stock(null, n));
        var defaults = StockContents.of(AXIS, stock(MODEL.tagModel().defaults(n), n));
        assertFalse(none.stated());assertTrue(defaults.stated());
        assertEquals(defaults.sulfur(), none.sulfur(), 0);assertEquals(defaults.nickel(), none.nickel(), 0);assertEquals(defaults.salt(), none.salt(), 0);
        assertTrue(none.sulfur() > 0, "the default profile carries sulfur");
        // Nitrogen: the tag's kg on the oil cuts over the oil's kg, in wt%.
        var tags = MODEL.tagModel().defaults(n);double kg = 0;
        for (int c = 0; c < AXIS.oil().length; c++) if (AXIS.oil()[c]) kg += tags.get(AXIS.nitrogen(), c);
        assertTrue(kg > 0, "the default profile carries nitrogen");
        assertEquals(100 * kg / StockContents.oilKg(AXIS, n), none.nitrogen(), 1e-12);
        assertEquals(none.nitrogen(), FluidView.Contents.of(none).nitrogen(), 0);
    }

    /** The oil's hydrogen atoms per carbon atom: its formulas' from five carbons up, more by the hydrogen a catalyst gave it, no change for a gas over it. */
    @Test
    void theHydrogenToCarbonRatioCountsTheOilsAtomsAndTheHydrogenItTook() {
        var n = crude(0);double c = 0, h = 0, kg = 0;int cut = -1, gas = -1;
        for (int i = 0; i < n.length; i++) {
            c += n[i] * AXIS.carbon()[i];h += n[i] * AXIS.hydrogen()[i];
            if (AXIS.carbon()[i] > 0 && n[i] > 0) { cut = i;kg += n[i] * AXIS.tags().molarMassAt(i); }
            if (AXIS.oil()[i] && AXIS.carbon()[i] == 0) gas = i;
        }
        var plain = StockContents.of(AXIS, stock(null, n));
        assertEquals(h / c, plain.hydrogenCarbon(), 1e-12);
        assertTrue(plain.hydrogenCarbon() > 1.3 && plain.hydrogenCarbon() < 2.3, "a crude's: " + plain.hydrogenCarbon());
        // 0.5 % of hydrogen by mass on the oil, and a gas of one to four carbons over it.
        var held = MODEL.tagModel().defaults(n).kg();held[tag("hydrogen_taken")][cut] += .005 * kg;held[tag("hydrogen_given")][cut] += .001 * kg;
        var rich = StockContents.of(AXIS, stock(MODEL.tagModel().set(held), n));
        assertEquals((h + .004 * kg / .001008) / c, rich.hydrogenCarbon(), 1e-9, "hydrogen taken counts, hydrogen given is taken off");
        assertTrue(gas >= 0);var over = n.clone();over[gas] += 10;
        assertEquals(plain.hydrogenCarbon(), StockContents.of(AXIS, stock(null, over)).hydrogenCarbon(), 1e-12, "a gas over the oil changes nothing");
    }

    @Test
    void aTagMissingFromTheAxisReadsNothingAndThrowsNothing() {
        var a = AXIS;
        var lacking = new StockContents.Axis(a.tags(), a.oil(), -1, a.nickel(), a.vanadium(), a.asphaltenes(), a.resins(), -1, -1, a.hydrolysable(), a.fines(), a.acid(), -1, -1, -1, -1, -1,
                -1, -1, -1, a.carbon(), a.hydrogen(), -1, -1);
        var n = crude(0);var r = StockContents.of(lacking, stock(tags(n), n));
        assertTrue(Double.isNaN(r.sulfur()) && Double.isNaN(r.cracked()) && Double.isNaN(r.salt()));
        assertTrue(r.nickel() > 0);
        var wet = crude(1000);
        var water = StockContents.of(lacking, stock(tags(wet), wet));
        assertTrue(Double.isNaN(water.waterAcid()) && Double.isNaN(water.waterBase()) && Double.isNaN(water.waterCaustic()), "no acid, base or caustic on the axis: no rows");
        assertEquals(7, water.ph(), .01, "the water reads its pH all the same");
    }

    /**
     * Salt against a hand value: 40 mg of Cl per kg as salt and 10 as hydrolysable chloride on one cut, 50 mg of Cl per kg,
     * read as 50 x 58.443 / 35.453 = 82.42 mg of sodium chloride per kg of oil.
     */
    @Test
    void saltInMgOfSodiumChloridePerKgAgainstAHandValue() {
        int cut = component("crude_pc10");var n = new double[MODEL.componentCount()];n[cut] = 1000;
        double oil = StockContents.oilKg(AXIS, n);
        var kg = new double[MODEL.tagModel().tagCount()][MODEL.tagModel().carrierCount()];
        kg[tag("salt")][cut] = 40e-6 * oil;kg[tag("hydrolysable_chloride")][cut] = 10e-6 * oil;
        var r = StockContents.of(AXIS, stock(MODEL.tagModel().set(kg), n));
        assertEquals(50 * 58.443 / 35.453, r.salt(), 1e-9, "50 mg of Cl per kg as sodium chloride");
        assertEquals(82.42, r.salt(), .005);
    }

    /** A vessel of the medium crude: its view reads the same numbers; hot, its salt is the same (no density enters). */
    @Test
    void aVesselOfTheMediumCrudePublishesItsContents() {
        double cold = Double.NaN;
        for (double kelvin : new double[]{300, 523.15}) {
            var spec = new FluidDeviceSpec(1, kelvin, 100e5, preset().moleFractions()).withContents(preset().contents());
            var device = PhysicalFluidTopology.Device.builder(1, new PhysicalFluidTopology.Position("minecraft:overworld", 0, 64, 0), TopologyCompiler.Kind.GENERATOR,
                    PhysicalFluidTopology.Direction.EAST, new PipeResistance.Geometry(1, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Passive()).build();
            PassiveNetwork.Reservoir node = spec.initialize(device, MODEL, () -> {});
            assertNotNull(node.inventory().tags(), "the generator states the preset's contents");
            var vessel = new PassiveNetwork.Reservoir(1, 0, node.state(), PassiveNetwork.NodeKind.RESERVOIR, node.inventory());
            var view = TankOutlets.contents(AXIS, vessel);
            assertNotNull(view);assertTrue(view.stated());assertNull(view.ph(), "no free water");
            assertEquals(target("sulfur_mass_percent"), view.sulfur(), 1e-9 * view.sulfur(), kelvin + " K: sulfur");
            if (Double.isNaN(cold)) cold = view.salt();
            else assertEquals(cold, view.salt(), 1e-9 * cold, kelvin + " K: the salt per kg of oil, as cold");
            System.out.printf(Locale.ROOT, "WP9P1_VESSEL %.2f K: salt %.3f mg NaCl/kg%n", kelvin, view.salt());
        }
        assertNull(TankOutlets.contents(AXIS, PassiveNetwork.emptyVessel(1, 64, 25, 5, MODEL)), "an empty vessel: none");
        assertNull(TankOutlets.contents(null, PassiveNetwork.emptyVessel(1, 64, 25, 5, MODEL)), "no axis: none");
        var gas = new PassiveNetwork.Reservoir(1, 0, MODEL.initialNitrogenCharge(1, 298.15, 101325, () -> {}));
        assertNull(TankOutlets.contents(AXIS, gas), "neither an oil liquid nor free water: none");
    }
    /**
     * WP9 P4: a generator's view reads its own fixed node: the medium crude's preset shows its assay (the page's rows: sulfur
     * 1.50 wt%, nickel 15.0 and vanadium 40.0 mg/kg, asphaltenes 4.00 wt%, salt 150.0 mg/kg) on the state its spec was flashed
     * to; water alone reads its pH alone, as a vessel of water does; a generator of gas reads none (its key off).
     */
    @Test
    void aGeneratorShowsWhatItMakes() {
        var device = PhysicalFluidTopology.Device.builder(1, new PhysicalFluidTopology.Position("minecraft:overworld", 0, 64, 0), TopologyCompiler.Kind.GENERATOR,
                PhysicalFluidTopology.Direction.EAST, new PipeResistance.Geometry(1, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Passive()).build();
        var crude = new FluidDeviceSpec(1, 300, 5e5, preset().moleFractions()).withContents(preset().contents()).initialize(device, MODEL, () -> {});
        var view = TankOutlets.contents(AXIS, crude);
        assertNotNull(view);assertTrue(view.stated());assertNull(view.ph(), "no free water");
        java.util.function.BiFunction<Double, Integer, String> shown = (v, d) -> String.format(Locale.ROOT, "%." + d + "f", v);
        assertEquals(java.util.List.of("1.50", "15.0", "40.0", "4.00", "150.0"), java.util.List.of(shown.apply(view.sulfur(), 2), shown.apply(view.nickel(), 1),
                shown.apply(view.vanadium(), 1), shown.apply(view.asphaltenes(), 2), shown.apply(view.salt(), 1)), "the assay as the page shows it");
        var x = new double[MODEL.componentCount()];x[MODEL.tagModel().water()] = 1;
        var water = TankOutlets.contents(AXIS, read(new FluidDeviceSpec(1, 298.15, 101325, x).initialize(device, MODEL, () -> {})));
        assertNull(TankOutlets.contents(AXIS, new FluidDeviceSpec(1, 298.15, 101325, x).initialize(device, MODEL, () -> {})).ph(), "none before the engine read it");
        assertNotNull(water);assertNull(water.sulfur());assertEquals(7.0, water.ph(), 0.01, "pure water at 25 °C");
        assertFalse(water.stated(), "no preset: its default contents");
        var gas = new double[MODEL.componentCount()];gas[component("Nitrogen")] = 1;
        assertNull(TankOutlets.contents(AXIS, new FluidDeviceSpec(1, 298.15, 101325, gas).initialize(device, MODEL, () -> {})), "a gas: none, the key off");
    }
    /**
     * Each carrier's own tags (the composition's hover and the copy, CONTENTS_DISPLAY_REVIEW.md): kg of each tag per kg of its
     * carrier, named by component id; summed back over the oil's carriers they give the whole stream's sulfur exactly. Account
     * tags stay out. Without the component names, no carriers.
     */
    @Test
    void eachCarriersOwnTagsSumToTheWholeStreams() {
        var device = PhysicalFluidTopology.Device.builder(1, new PhysicalFluidTopology.Position("minecraft:overworld", 0, 64, 0), TopologyCompiler.Kind.GENERATOR,
                PhysicalFluidTopology.Direction.EAST, new PipeResistance.Geometry(1, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Passive()).build();
        var crude = new FluidDeviceSpec(1, 300, 5e5, preset().moleFractions()).withContents(preset().contents()).initialize(device, MODEL, () -> {});
        assertTrue(TankOutlets.contents(AXIS, crude).carriers().isEmpty(), "no names, no carriers");
        var view = TankOutlets.contents(AXIS, crude, MODEL.components());
        assertFalse(view.carriers().isEmpty());
        var model = MODEL.tagModel();var moles = crude.inventory().moles();
        double sulfurKg = 0, oilKg = 0;
        for (int c = 0; c < moles.length; c++) {
            if (!AXIS.oil()[c]) continue;
            double kg = Math.max(0, moles[c]) * model.molarMassAt(c);
            oilKg += kg;
            var carrier = view.carrier(MODEL.components().get(c));
            if (carrier != null) sulfurKg += carrier.kgPerKg("sulfur") * kg;
        }
        assertEquals(view.sulfur(), 100 * sulfurKg / oilKg, 1e-6 * view.sulfur(), "the cuts' own sulfur sums to the stream's");
        for (var carrier : view.carriers())
            for (var tag : carrier.tags()) assertFalse(model.accountAt(model.indexOf(tag.id())), tag.id() + ": an account tag");
    }

    /**
     * A vessel's leaving stream carries the stock's tags by the engine's donor rule (TankOutlets.leaving, the contents
     * display): a bound tag at the stock's own kg per kg of each carrier whatever phase the stream draws; a dissolved tag with
     * the carrier's liquid alone, so a gas draw carries none. The medium crude held at 600 K and 2 bar, in two phases.
     */
    @Test
    void aLeavingStreamCarriesTheStocksTagsByTheDonorRule() {
        var device = PhysicalFluidTopology.Device.builder(1, new PhysicalFluidTopology.Position("minecraft:overworld", 0, 64, 0), TopologyCompiler.Kind.GENERATOR,
                PhysicalFluidTopology.Direction.EAST, new PipeResistance.Geometry(1, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Passive()).build();
        var stock = new FluidDeviceSpec(1, 600, 2e5, preset().moleFractions()).withContents(preset().contents()).initialize(device, MODEL, () -> {});
        var names = MODEL.components();
        var whole = TankOutlets.contents(AXIS, stock, names);
        var state = stock.state();
        var oil = state.liquidAmountsView().clone();var aq = state.aqueousAmountsView().clone();var gas = state.vaporAmountsView().clone();
        double gasMoles = 0;for (double n : gas) gasMoles += n;
        assertTrue(gasMoles > 0, "the stock holds vapour at 600 K");
        int n = names.size();
        var liquidRows = new double[3][n];var gasRows = new double[3][n];
        for (int c = 0; c < n; c++) {liquidRows[0][c] = 1e-3 * oil[c];liquidRows[1][c] = 1e-3 * aq[c];gasRows[2][c] = 1e-3 * gas[c];}
        var liquid = TankOutlets.leaving(AXIS, stock, new FluidView.Port("LIQUID", 600.0, 2e5, 1, liquidRows, new double[]{1e-3, 0, 0}), names);
        var vapour = TankOutlets.leaving(AXIS, stock, new FluidView.Port("VAPOR", 600.0, 2e5, 1, gasRows, new double[]{0, 0, 1e-2}), names);
        assertNotNull(liquid);
        int checked = 0;
        for (var carrier : whole.carriers()) {
            double sulfur = carrier.kgPerKg("sulfur");
            if (!(sulfur > 0)) continue;
            int c = names.indexOf(carrier.component());
            if (oil[c] > 0) {assertEquals(sulfur, liquid.carrier(carrier.component()).kgPerKg("sulfur"), 1e-12 * sulfur, carrier.component() + ": bound, the stock's own");checked++;}
            if (vapour != null && gas[c] > 0 && vapour.carrier(carrier.component()) != null)
                assertEquals(sulfur, vapour.carrier(carrier.component()).kgPerKg("sulfur"), 1e-12 * sulfur, carrier.component() + ": bound, in the gas too");
        }
        assertTrue(checked > 0, "the cuts carry sulfur");
        if (vapour != null) for (var carrier : vapour.carriers())
            assertEquals(0, carrier.kgPerKg("salt"), 0, carrier.component() + ": a dissolved tag stays with the liquid");
        double salt = 0;for (var carrier : liquid.carriers()) salt += carrier.kgPerKg("salt");
        assertTrue(salt > 0, "the liquid draw carries the salt");
    }

    /**
     * A junction's buffer stands on another amount than its property state (PassiveNetwork.mintedJunction: the state's
     * composition at the buffer's mass), and its tags stand on the buffer. The stream it gives reads the same contents as the
     * same stream from a vessel of that state: the crude's own salt, not the salt times the buffer over the state (a
     * candidate for the 213 196.7 mg/kg the owner read on the desalter's page, 2026-12-07; not confirmed there).
     */
    @Test
    void aStreamFromAJunctionReadsItsBuffersContentsNotTheBufferOverItsState() {
        var device = PhysicalFluidTopology.Device.builder(1, new PhysicalFluidTopology.Position("minecraft:overworld", 0, 64, 0), TopologyCompiler.Kind.GENERATOR,
                PhysicalFluidTopology.Direction.EAST, new PipeResistance.Geometry(1, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Passive()).build();
        var vessel = new FluidDeviceSpec(1, 600, 2e5, preset().moleFractions()).withContents(preset().contents()).initialize(device, MODEL, () -> {});
        var names = MODEL.components();
        var state = vessel.state();
        double buffer = 1421.2;
        var moles = vessel.inventory().moles().clone();
        for (int c = 0; c < moles.length; c++) moles[c] *= buffer;
        var kg = vessel.inventory().tags().kg();
        for (var row : kg) for (int c = 0; c < row.length; c++) row[c] *= buffer;
        var junction = new PassiveNetwork.Reservoir(2, 0, state, PassiveNetwork.NodeKind.JUNCTION,
                new PassiveNetwork.Inventory(state.volume(), moles, buffer * vessel.inventory().internalEnergy()).withTags(MODEL.tagModel().set(kg)));
        var oil = state.liquidAmountsView();var aq = state.aqueousAmountsView();
        int n = names.size();
        var rows = new double[3][n];
        for (int c = 0; c < n; c++) {rows[0][c] = 1e-3 * oil[c];rows[1][c] = 1e-3 * aq[c];}
        var port = new FluidView.Port("LIQUID", 600.0, 2e5, 1, rows, new double[]{1e-3, 0, 0});
        var fromVessel = TankOutlets.leaving(AXIS, vessel, port, names);
        var fromJunction = TankOutlets.leaving(AXIS, junction, port, names);
        assertNotNull(fromVessel);
        assertNotNull(fromJunction);
        assertTrue(fromVessel.salt() > 0 && fromVessel.sulfur() > 0, "the liquid draw carries salt and sulfur");
        assertEquals(fromVessel.salt(), fromJunction.salt(), 1e-9 * fromVessel.salt(), "salt, mg of sodium chloride per kg of oil");
        assertEquals(fromVessel.sulfur(), fromJunction.sulfur(), 1e-9 * fromVessel.sulfur(), "sulfur, wt%");
        System.out.printf(Locale.ROOT, "junction stream contents: salt %.4f mg/kg (vessel %.4f), sulfur %.4f wt%% (vessel %.4f)%n",
                fromJunction.salt(), fromVessel.salt(), fromJunction.sulfur(), fromVessel.sulfur());
    }

    /**
     * A junction's own Contents reads its free water's pH on the buffer's water, as it reads the acid on the buffer: acid
     * water in a junction reads the pH the same water reads in a vessel, not log10(buffer over state) below it.
     */
    @Test
    void aJunctionsWaterReadsItsPhOnItsBuffer() {
        int water = MODEL.tagModel().water();
        var n = new double[MODEL.componentCount()];
        n[water] = 1 / MODEL.tagModel().molarMassAt(water);n[component("HydrogenChloride")] = .00274;
        var state = MODEL.flashTP(298.15, 2e5, n, () -> {});
        var vessel = new PassiveNetwork.Reservoir(1, 0, state);
        double buffer = 1421.2;
        var moles = vessel.inventory().moles().clone();
        for (int c = 0; c < moles.length; c++) moles[c] *= buffer;
        var junction = new PassiveNetwork.Reservoir(2, 0, state, PassiveNetwork.NodeKind.JUNCTION,
                new PassiveNetwork.Inventory(state.volume(), moles, buffer * vessel.inventory().internalEnergy()));
        var inVessel = TankOutlets.contents(AXIS, read(vessel));
        var inJunction = TankOutlets.contents(AXIS, read(junction));
        assertNotNull(inVessel);
        assertNotNull(inJunction);
        assertEquals(2.585, inVessel.ph(), .01, "0.00274 mol of hydrogen chloride in 1 kg of water");
        assertEquals(inVessel.ph(), inJunction.ph(), 1e-9, "the junction's water reads the vessel's pH");
    }

    /**
     * Package A (batch 2026-12-07-contents-readings): the free water's rows, mg per kg of the free water, and its pH from the
     * same amounts. Salt: 2.0e-3 kg of salt and 0.4e-3 kg of hydrolysable chloride (as Cl) on the water in 1 kg of free water,
     * 1e6 x 2.4e-3 x 58.443 / 35.453 = 3 956.3 mg of sodium chloride per kg. Hydrogen chloride: 0.00274 mol in 1 kg, 1e6 x
     * 0.036461 x 0.00274 = 99.90 mg/kg at pH 2.59; with 0.001 mol owed on the ion account, 0.00174 mol, 63.44 mg/kg at pH
     * 2.78. An oil alone reads none of the four.
     */
    @Test
    void theFreeWatersRowsReadMgPerKgOfWaterAndItsPhFollowsFromThem() {
        var model = MODEL.tagModel();int water = model.water();double perKg = 1 / model.molarMassAt(water);
        var n = new double[MODEL.componentCount()];n[water] = perKg;
        var kg = new double[model.tagCount()][model.carrierCount()];
        kg[tag("salt")][water] = 2.0e-3;kg[tag("hydrolysable_chloride")][water] = .4e-3;
        var salted = StockContents.of(AXIS, stock(model.set(kg), n));
        assertNotNull(salted);assertTrue(salted.water());assertFalse(salted.oil());
        assertEquals(1e6 * 2.4e-3 * 58.443 / 35.453, salted.waterSalt(), 1e-9, "the water's salt as sodium chloride");
        assertEquals(3956.3, salted.waterSalt(), .05);
        assertEquals(0, salted.waterAcid(), 0, "no acid");assertEquals(7, salted.ph(), .01, "neutral");
        assertTrue(Double.isNaN(salted.salt()), "no oil: no oil salt");
        // The acid as its compound: 99.90 mg/kg, pH 2.59.
        n[component("HydrogenChloride")] = .00274;
        var acid = StockContents.of(AXIS, stock(null, n));
        assertEquals(1e6 * model.molarMassAt(component("HydrogenChloride")) * .00274, acid.waterAcid(), 1e-9, "hydrogen chloride, mg/kg");
        assertEquals(99.90, acid.waterAcid(), .005);
        assertEquals(2.585, acid.ph(), .01);
        assertEquals(0, acid.waterBase(), 0);
        // A debt on the ion account is taken off the compound: 0.00174 mol, 63.44 mg/kg, pH 2.76.
        var debt = new double[model.tagCount()][model.carrierCount()];
        debt[tag("acid_chloride")][water] = -.001 * model.tags().get(tag("acid_chloride")).molarMass();
        var owed = StockContents.of(AXIS, stock(model.set(debt), n));
        assertEquals(63.44, owed.waterAcid(), .005, "the debt off the compound");
        assertEquals(2.778, owed.ph(), .01);
        assertEquals(-Math.log10(owed.waterAcid() / 1e6 / model.molarMassAt(component("HydrogenChloride"))), owed.ph() - .0187, .001, "the pH follows from the row and the hydrogen ion's activity");
        // An oil alone: none of the four.
        var oil = crude(0);
        var dry = StockContents.of(AXIS, stock(tags(oil), oil));
        assertTrue(Double.isNaN(dry.waterSalt()) && Double.isNaN(dry.waterAcid()) && Double.isNaN(dry.waterBase()) && Double.isNaN(dry.waterCaustic()), "an oil alone: no water rows");
        assertFalse(dry.water());
        // The copies keep every field but the one they set.
        assertFalse(owed.asDefault().stated());assertEquals(owed.waterAcid(), owed.asDefault().waterAcid(), 0);
    }

    /**
     * WP1 (batch 2026-12-04-steam-generation, plan 3.1): the free water's hardness, dissolved salts, total dissolved solids and
     * conductivity, per kg of the free water. 1 kg of water with 1.1e-4 kg of hardness, 1.1e-4 kg of dissolved salts, 2.0e-4 kg
     * of salt and 0.5e-4 kg of hydrolysable chloride (both as Cl): hardness 110 and dissolved salts 110 mg/kg; TDS
     * 110 + 110 + 1e6 x 2.5e-4 x 58.443 / 35.453 = 632.12 mg/kg (both chlorine tags times 1.648); conductivity TDS / 0.7 =
     * 903.02 µS/cm. Without hardness or salts (a pure water) the four read 0; an oil alone reads none of them.
     */
    @Test
    void theFreeWatersHardnessDissolvedSaltsTdsAndConductivity() {
        var model = MODEL.tagModel();int water = model.water();double perKg = 1 / model.molarMassAt(water);
        assertEquals(tag("hardness"), AXIS.hardness());assertEquals(tag("dissolved_salts"), AXIS.dissolvedSalts());
        var n = new double[MODEL.componentCount()];n[water] = perKg;
        var kg = new double[model.tagCount()][model.carrierCount()];
        kg[tag("hardness")][water] = 1.1e-4;kg[tag("dissolved_salts")][water] = 1.1e-4;kg[tag("salt")][water] = 2.0e-4;kg[tag("hydrolysable_chloride")][water] = .5e-4;
        var r = StockContents.of(AXIS, stock(model.set(kg), n));
        assertNotNull(r);assertTrue(r.water());
        // Plan 3.1a: the hardness is bicarbonate alkalinity; the salts are neutral. 110 mg/kg reads 8.28 at 25 C.
        assertEquals(8.283, r.ph(), .005, "110 mg/kg of hardness");
        assertTrue(Double.isNaN(StockContents.of(AXIS, stock(model.set(kg), n, Double.NaN)).ph()), "without its temperature: no pH");
        assertEquals(110, r.waterHardness(), 1e-9);assertEquals(110, r.waterDissolvedSalts(), 1e-9);
        assertEquals(1.648, TagUnits.SODIUM_CHLORIDE_PER_CHLORINE, .0005, "sodium chloride over chlorine");
        assertEquals(110 + 110 + 1e6 * 2.5e-4 * 58.443 / 35.453, r.waterTds(), 1e-9, "the salt row joins: both chlorine tags as sodium chloride");
        assertEquals(632.12, r.waterTds(), .005);
        assertEquals(r.waterSalt() + r.waterHardness() + r.waterDissolvedSalts(), r.waterTds(), 1e-9, "the total is the salt, hardness and dissolved salts rows");
        assertEquals(r.waterTds() / .7, r.waterConductivity(), 1e-9);assertEquals(903.02, r.waterConductivity(), .005);
        // Twice the water, the same tags: half of each reading.
        n[water] = 2 * perKg;
        var diluted = StockContents.of(AXIS, stock(model.set(kg), n));
        assertEquals(r.waterTds() / 2, diluted.waterTds(), 1e-9);assertEquals(55, diluted.waterHardness(), 1e-9);
        // Pure water: the four at 0.
        n[water] = perKg;
        var pure = StockContents.of(AXIS, stock(null, n));
        assertEquals(6.999168, pure.ph(), 1e-6, "a water that holds nothing: half of the record's pKw at 25 °C");
        assertEquals(0, pure.waterHardness(), 0);assertEquals(0, pure.waterDissolvedSalts(), 0);assertEquals(0, pure.waterTds(), 0);assertEquals(0, pure.waterConductivity(), 0);
        // An oil alone: none of them.
        var oil = crude(0);
        var dry = StockContents.of(AXIS, stock(tags(oil), oil));
        assertTrue(Double.isNaN(dry.waterHardness()) && Double.isNaN(dry.waterDissolvedSalts()) && Double.isNaN(dry.waterTds()) && Double.isNaN(dry.waterConductivity()));
        // The copies keep them.
        assertEquals(r.waterHardness(), r.asDefault().waterHardness(), 0);
        // The view: each a number, the four on the composition card's free water group.
        var view = FluidView.Contents.of(r);
        assertEquals(110, view.waterHardness(), 1e-9);assertEquals(632.12, view.waterTds(), .005);assertEquals(903.02, view.waterConductivity(), .005);
    }

    /**
     * Package B (CONTENTS_READINGS_REVIEW.md, F5): a wet vessel's water outlet carries the ions its water holds. A vessel of
     * 1 kg of water with 0.00274 mol of acid held as the ion account {@code acid_chloride} on the water: an aqueous draw
     * reads the vessel's pH, 2.59, as the tag pass moves the account with the free water (scope FREE), not near 7.
     */
    @Test
    void aWetVesselsWaterOutletReadsTheVesselsPh() {
        var model = MODEL.tagModel();int water = model.water();
        var n = new double[MODEL.componentCount()];
        n[water] = 1 / model.molarMassAt(water);
        var state = MODEL.flashTP(298.15, 2e5, n, () -> {});
        var kg = new double[model.tagCount()][model.carrierCount()];
        kg[tag("acid_chloride")][water] = .00274 * model.tags().get(tag("acid_chloride")).molarMass();
        var plain = new PassiveNetwork.Reservoir(1, 0, state);
        var vessel = new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, plain.inventory().withTags(model.set(kg)));
        vessel = read(vessel);
        var aq = state.aqueousAmountsView();
        assertTrue(aq[water] > 0, "the vessel holds free water");
        var names = MODEL.components();
        var rows = new double[3][names.size()];
        for (int c = 0; c < rows[1].length; c++) rows[1][c] = 1e-3 * aq[c];
        var outlet = TankOutlets.leaving(AXIS, vessel, new FluidView.Port("LIQUID", 298.15, 2e5, 1e-3, rows, new double[]{0, 1e-6, 0}), names);
        var inVessel = TankOutlets.contents(AXIS, vessel);
        assertNotNull(outlet);
        assertNotNull(inVessel);
        assertEquals(2.585, inVessel.ph(), .01, "0.00274 mol of acid as its ion in 1 kg of water");
        assertEquals(inVessel.ph(), outlet.ph(), .01, "the water outlet reads the vessel's pH");
        for (var carrier : outlet.carriers())
            for (var tag : carrier.tags()) assertFalse(model.accountAt(model.indexOf(tag.id())), tag.id() + ": an account tag stays out of the carriers");
    }
}
