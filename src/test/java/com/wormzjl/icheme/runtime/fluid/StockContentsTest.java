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
    /** An all-liquid stock of {@code n} (its oil liquid's moles all but the water) with {@code waterKg} of free water. */
    private static StockContents.Stock stock(TagSet tags, double[] n, double waterKg, double kw) {
        double oil = 0;for (int c = 0; c < n.length; c++) if (c != MODEL.tagModel().water()) oil += n[c];
        double water = n[MODEL.tagModel().water()];
        return new StockContents.Stock(tags, n, oil, 1, water, waterKg, kw);
    }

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
        for (int c = 0; c < x.length; c++) if (AXIS.oil()[c]) assertTrue(AXIS.standardDensity()[c] > 0, MODEL.components().get(c) + ": a standard density");
    }

    /** The medium crude reads its assay's targets; nickel and vanadium (no target) the whole crude's mass-weighted contents. */
    @Test
    void theMediumCrudeReadsItsAssaysTargets() {
        var n = crude(0);var r = StockContents.of(AXIS, stock(tags(n), n, 0, Double.NaN));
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
        // Salt in PTB on the oil's standard volume: the chlorine over the volume by hand, from the catalog's densities.
        double standard = 0;var rho = FluidWorldAuthority.standardLiquidDensities(CATALOG, PACKAGE);
        for (int c = 0; c < n.length; c++) if (c != MODEL.tagModel().water()) standard += n[c] * MODEL.tagModel().molarMassAt(c) / rho[c];
        double ptb = chlorine * 1e-6 * oil / standard / StockContents.CHLORINE_PER_PTB;
        assertEquals(ptb, r.salt(), 1e-9 * ptb, "salt, PTB");
        assertEquals(1.7307e-3, StockContents.CHLORINE_PER_PTB, 1e-7, "plan 5.1's 1.73 mg of Cl per litre");
        System.out.printf(Locale.ROOT, "WP9P1_MEDIUM sulfur %.4f wt%% nickel %.3f vanadium %.3f mg/kg asphaltenes %.3f resins %.3f wt%% hydrolysable %.3f mg/kg acid %.4f mg KOH/g salt %.3f PTB (standard density %.1f kg/m3)%n",
                r.sulfur(), r.nickel(), r.vanadium(), r.asphaltenes(), r.resins(), r.hydrolysableChloride(), r.acidNumber(), r.salt(), oil / standard);
    }

    @Test
    void waterBesideTheOilLeavesItsNumbersAlone() {
        var dry = crude(0);var wet = crude(1000);
        var a = StockContents.of(AXIS, stock(tags(dry), dry, 0, Double.NaN));
        var b = StockContents.of(AXIS, stock(tags(wet), wet, 1000 * MODEL.tagModel().molarMassAt(MODEL.tagModel().water()), AXIS.kw(298.15)));
        assertEquals(.5, wet[MODEL.tagModel().water()] / Arrays.stream(wet).sum(), 1e-12, "half its moles are water");
        for (var pair : new double[][]{{a.sulfur(), b.sulfur()}, {a.nickel(), b.nickel()}, {a.vanadium(), b.vanadium()}, {a.asphaltenes(), b.asphaltenes()},
                {a.resins(), b.resins()}, {a.salt(), b.salt()}, {a.hydrolysableChloride(), b.hydrolysableChloride()}, {a.acidNumber(), b.acidNumber()}})
            assertEquals(pair[0], pair[1], 1e-12 * Math.abs(pair[0]));
        assertEquals(7, b.ph(), .01, "neutral water");
    }

    /** Water alone: the pH alone; the plan's 7.4 cases on the law's acid side, as the wall's digest reads them. */
    @Test
    void waterAloneReadsItsPhAlone() {
        double kw = AXIS.kw(298.15);int water = MODEL.tagModel().water();double perKg = 1 / MODEL.tagModel().molarMassAt(water);
        // At exact neutralisation the acid side reads 7.00; the full speciation gives 5.90 there (plan 7.4: about 1.3e-6
        // mol/kg of the ammonia stays molecular). The page shows the wall's pH (owner, 2026-11-18: "Keep wall's pH").
        double[][] cases = {{.00274, 0, 2.56}, {.00274, .00137, 2.86}, {.00274, .00274, 7.00}};
        for (var k : cases) {
            var n = new double[MODEL.componentCount()];n[water] = perKg;n[component("HydrogenChloride")] = k[0];n[component("Ammonia")] = k[1];
            var r = StockContents.of(AXIS, new StockContents.Stock(null, n, 0, 0, perKg, 1, kw));
            assertNotNull(r);
            assertTrue(Double.isNaN(r.sulfur()) && Double.isNaN(r.salt()) && Double.isNaN(r.nickel()), "no oil: no oil rows");
            assertFalse(r.oil());assertFalse(r.stated());
            assertEquals(k[2], r.ph(), .01, "hydrogen chloride " + k[0] + " ammonia " + k[1] + " mol in 1 kg");
        }
        // The same acid as its ion: an account counts with the compound.
        var n = new double[MODEL.componentCount()];n[water] = perKg;
        var kg = new double[MODEL.tagModel().tagCount()][MODEL.tagModel().carrierCount()];kg[tag("acid_chloride")][water] = .00274 * MODEL.tagModel().tags().get(tag("acid_chloride")).molarMass();
        assertEquals(2.56, StockContents.of(AXIS, new StockContents.Stock(MODEL.tagModel().set(kg), n, 0, 0, perKg, 1, kw)).ph(), .01, "the ion tag alone");
        // A debt on the account (negative ions in transit) still reads: 0.00274 mol of compound less 0.001 mol owed.
        n[component("HydrogenChloride")] = .00274;kg[tag("acid_chloride")][water] = -.001 * MODEL.tagModel().tags().get(tag("acid_chloride")).molarMass();
        double ph = StockContents.of(AXIS, new StockContents.Stock(MODEL.tagModel().set(kg), n, 0, 0, perKg, 1, kw)).ph();
        assertEquals(-Math.log10(.00174), ph, .01, "the debt is taken off the compound");
        assertNull(StockContents.of(AXIS, new StockContents.Stock(null, new double[MODEL.componentCount()], 0, 0, 0, 0, kw)), "nothing held: none");
    }

    @Test
    void aStockWithoutTagsReadsItsDefaultContents() {
        var n = crude(0);
        var none = StockContents.of(AXIS, stock(null, n, 0, Double.NaN));
        var defaults = StockContents.of(AXIS, stock(MODEL.tagModel().defaults(n), n, 0, Double.NaN));
        assertFalse(none.stated());assertTrue(defaults.stated());
        assertEquals(defaults.sulfur(), none.sulfur(), 0);assertEquals(defaults.nickel(), none.nickel(), 0);assertEquals(defaults.salt(), none.salt(), 0);
        assertTrue(none.sulfur() > 0, "the default profile carries sulfur");
    }

    @Test
    void aTagMissingFromTheAxisReadsNothingAndThrowsNothing() {
        var a = AXIS;
        var lacking = new StockContents.Axis(a.tags(), a.oil(), a.standardDensity(), -1, a.nickel(), a.vanadium(), a.asphaltenes(), a.resins(), -1, -1, a.hydrolysable(), a.fines(), a.acid(), -1, -1, -1, -1, -1);
        var n = crude(0);var r = StockContents.of(lacking, stock(tags(n), n, 0, Double.NaN));
        assertTrue(Double.isNaN(r.sulfur()) && Double.isNaN(r.cracked()) && Double.isNaN(r.salt()));
        assertTrue(r.nickel() > 0);
        var wet = crude(1000);
        assertTrue(Double.isNaN(StockContents.of(lacking, stock(tags(wet), wet, 18, AXIS.kw(298.15))).ph()), "no acid, base or caustic on the axis: no pH");
    }

    /** Salt in PTB against a hand value: 50 PTB of chlorine on one cut of an oil of 1 m3, with no standard density (the stock's own volume). */
    @Test
    void saltInPtbAgainstAHandValue() {
        var a = AXIS;var noDensity = new double[a.standardDensity().length];Arrays.fill(noDensity, Double.NaN);
        var own = new StockContents.Axis(a.tags(), a.oil(), noDensity, a.sulfur(), a.nickel(), a.vanadium(), a.asphaltenes(), a.resins(), a.cracked(), a.salt(), a.hydrolysable(),
                a.fines(), a.acid(), a.acidCompound(), a.acidIon(), a.baseCompound(), a.baseIon(), a.caustic());
        int cut = component("crude_pc10");var n = new double[MODEL.componentCount()];n[cut] = 1000;
        var kg = new double[MODEL.tagModel().tagCount()][MODEL.tagModel().carrierCount()];
        kg[tag("salt")][cut] = 40 * StockContents.CHLORINE_PER_PTB;kg[tag("hydrolysable_chloride")][cut] = 10 * StockContents.CHLORINE_PER_PTB;
        var r = StockContents.of(own, new StockContents.Stock(MODEL.tagModel().set(kg), n, 1000, 1, 0, 0, Double.NaN));
        assertEquals(50, r.salt(), 1e-9, "50 PTB on the stock's own 1 m3");
        double standard = 1000 * MODEL.tagModel().molarMassAt(cut) / AXIS.standardDensity()[cut];
        assertEquals(50 / standard, StockContents.of(AXIS, new StockContents.Stock(MODEL.tagModel().set(kg), n, 1000, 1, 0, 0, Double.NaN)).salt(), 1e-9, "on its standard volume");
    }

    /** A vessel of the medium crude: its view reads the same numbers; hot, its PTB stays on the standard volume. */
    @Test
    void aVesselOfTheMediumCrudePublishesItsContents() {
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
            double own = node.state().labelVolume(FluidThermodynamics.OIL);double standard = 0;var n = node.inventory().moles();
            for (int c = 0; c < n.length; c++) if (AXIS.oil()[c]) standard += n[c] * MODEL.tagModel().molarMassAt(c) / AXIS.standardDensity()[c];
            System.out.printf(Locale.ROOT, "WP9P1_VESSEL %.2f K: salt %.3f PTB on the standard volume %.6f m3; the oil liquid's own volume %.6f m3 (%.1f %% more): %.3f PTB on it%n",
                    kelvin, view.salt(), standard, own, 100 * (own / standard - 1), view.salt() * standard / own);
        }
        assertNull(TankOutlets.contents(AXIS, PassiveNetwork.emptyVessel(1, 64, 25, 5, MODEL)), "an empty vessel: none");
        assertNull(TankOutlets.contents(null, PassiveNetwork.emptyVessel(1, 64, 25, 5, MODEL)), "no axis: none");
        var gas = new PassiveNetwork.Reservoir(1, 0, MODEL.initialNitrogenCharge(1, 298.15, 101325, () -> {}));
        assertNull(TankOutlets.contents(AXIS, gas), "neither an oil liquid nor free water: none");
    }
    /**
     * WP9 P4: a generator's view reads its own fixed node: the medium crude's preset shows its assay (the page's rows: sulfur
     * 1.50 wt%, nickel 15.0 and vanadium 40.0 mg/kg, asphaltenes 4.00 wt%, salt 45.7 PTB) on the state its spec was flashed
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
        assertEquals(java.util.List.of("1.50", "15.0", "40.0", "4.00", "45.7"), java.util.List.of(shown.apply(view.sulfur(), 2), shown.apply(view.nickel(), 1),
                shown.apply(view.vanadium(), 1), shown.apply(view.asphaltenes(), 2), shown.apply(view.salt(), 1)), "the assay as the page shows it");
        var x = new double[MODEL.componentCount()];x[MODEL.tagModel().water()] = 1;
        var water = TankOutlets.contents(AXIS, new FluidDeviceSpec(1, 298.15, 101325, x).initialize(device, MODEL, () -> {}));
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
}
