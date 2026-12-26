package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.flowsheet.SheetTags;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.SourWaterLaw;
import com.wormzjl.icheme.science.solute.TagModel;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A sour water in a vessel through {@link SoluteExchange} and in a sheet's drum through {@link SheetTags#speciate}, against {@link SourWaterLaw} at the
 * same totals (batch 2026-12-25-amine-absorption, W1 and stage A2). The law itself is held to Edwards' data by {@code AqueousLawTest}; what
 * is left here is the vessel's own: each molecule at the cubic's fugacity, 1.03 of the law's for ammonia and 0.94 for hydrogen sulfide.
 */
class SourWaterSpeciationTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "HydrogenSulfide", "Ammonia"));
    private static final TagModel TAGS = MODEL.tagModel();
    private static final int SULFIDE = MODEL.components().indexOf("HydrogenSulfide"), AMMONIA = MODEL.components().indexOf("Ammonia"), WATER = MODEL.componentCount() - 1;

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
     * (d) and (e) A vessel of 100 kg of water with 1 mol/kg of each at 40 °C: 95 % of both on the water as tags, nitrogen and
     * sulfur the same to rounding. {@code SourWaterLaw}'s pressures at 1 mol/kg are 1.04 of the law's. A second start moves nothing.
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
        assertEquals(.9472, bisulfide / 100, .002);
        assertEquals(.9472, ammonium / 100, .002);
        assertEquals(100, held.moles()[SULFIDE] + bisulfide, 1e-12 * 100, "sulfur");
        assertEquals(100, held.moles()[AMMONIA] + ammonium, 1e-12 * 100, "nitrogen");
        assertEquals(held.tags().total(tag("bisulfide")), held.tags().get(tag("bisulfide"), WATER), 0, "on the water alone");
        var edwards = new SourWaterLaw.State();
        SourWaterLaw.solve(t, 1, 1, 0, edwards);
        double sulfide = held.moles()[SULFIDE] * SoluteExchange.fugacityPerMole(MODEL, after.state(), SULFIDE), ammonia = held.moles()[AMMONIA] * SoluteExchange.fugacityPerMole(MODEL, after.state(), AMMONIA);
        assertEquals(.913, sulfide / edwards.hydrogenSulfidePascal, .01, "hydrogen sulfide over the water");
        assertEquals(1.004, ammonia / edwards.ammoniaPascal, .01, "ammonia over the water");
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
        var out = SheetTags.speciate(thermo, "drum", held, report);
        double bisulfide = out.tags().get(tag("bisulfide"), WATER) / .032065, ammonium = out.tags().get(tag("ammonium"), WATER) / .014007;
        assertEquals(.9472, bisulfide / 100, .002);
        assertEquals(100, out.amounts()[SULFIDE] + bisulfide, 1e-12 * 100, "sulfur");
        assertEquals(100, out.amounts()[AMMONIA] + ammonium, 1e-12 * 100, "nitrogen");
        assertEquals(bisulfide * MODEL.molecularWeight(SULFIDE) + ammonium * MODEL.molecularWeight(AMMONIA), report.massOut(), 1e-9, "the fluid's mass that became ions");
        assertEquals(7.852, report.readings().get(SheetTags.PH), .01, "the pH, on activity");
    }
}
