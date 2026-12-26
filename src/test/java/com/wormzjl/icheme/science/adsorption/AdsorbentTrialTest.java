package com.wormzjl.icheme.science.adsorption;

import com.google.gson.JsonElement;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.wormzjl.icheme.science.adsorption.SwingLaw.d;
import static org.junit.jupiter.api.Assertions.*;

/** The process records' pilot trials (batch 2026-12-25-pressure-swing-adsorption, C): what they run on is the law check's cases, and so is what they give. */
class AdsorbentTrialTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    /** The law check's case of each process. */
    private static final Map<String, String> CASES = Map.of("hydrogen_purification", "h2_carbon", "oxygen_from_air", "o2_13x", "nitrogen_from_air", "n2_cms");
    private static final String[] SUFFIXES = {"_short", "", "_long"};

    private static AdsorptionProcess process(String id) {
        return CATALOG.adsorbents().processes().get(id);
    }

    @Test void everyProcessRunsOnItsLawCheckCase() {
        assertEquals(CASES.keySet(), CATALOG.adsorbents().processes().keySet());
        CASES.forEach((id, name) -> {
            for (int s = 0; s < SUFFIXES.length; s++) {
                String at = name + SUFFIXES[s];
                var c = SwingLaw.aCase(at);
                var in = AdsorbentTrial.inputs(process(id), AdsorbentTrial.STEP_SCALES.get(s));
                assertEquals(c.getAsJsonArray("compounds").asList().stream().map(JsonElement::getAsString).toList(), in.compounds(), at);
                assertEquals(SwingLaw.light(c), in.light(), at);
                assertEquals(SwingLaw.settings(c), in.settings(), at);
                var feed = SwingLaw.feed(c);
                assertEquals(feed.flow(), in.feed().flow(), at);
                assertArrayEquals(feed.shares(), in.feed().shares(), at);
                assertEquals(feed.kelvin(), in.feed().kelvin(), at);
                assertEquals(d(c, "diameter"), in.diameter(), at);
                assertEquals(d(c, "height"), in.height(), at);
            }
        });
        assertEquals(1, AdsorbentTrial.STEP_SCALES.get(AdsorbentTrial.RECORD));
    }

    /** On the material package's own heat capacities, not the case's rounded ones. */
    @ParameterizedTest @CsvSource({"hydrogen_purification", "oxygen_from_air", "nitrogen_from_air"})
    void aTrialGivesTheLawChecksPurityAndRecovery(String id) {
        String network = FluidMaterialCatalog.networkPackage(CATALOG);
        var process = process(id);
        var out = MaterialRuntime.with(CATALOG, network, () -> AdsorbentTrial.run(process, CATALOG.adsorbents().adsorbents().get(process.adsorbent()), 1,
                AdsorbentTrial.Properties.of(FluidThermodynamics.forNetwork(CATALOG, network), () -> {
                }), () -> {
                }));
        var read = SwingLaw.aCase(CASES.get(id)).getAsJsonObject("steady").getAsJsonObject("readings");
        assertTrue(out.settled(), id);
        assertEquals(d(read, "purity"), out.purity(), 1e-3, id + " purity");
        assertEquals(d(read, "recovery"), out.recovery(), 1e-3, id + " recovery");
        assertEquals(d(read, "product") / d(read, "feed"), out.productShare(), 1e-3, id + " product share");
        assertEquals(d(read, "speed"), out.speed(), 1e-9, id + " speed");
        assertEquals(1, java.util.Arrays.stream(out.tailShares()).sum(), 1e-12, id + " tail");
        assertEquals(process.trial().adsorptionSeconds(), out.seconds());
    }

    @Test void aCheckpointThatThrowsStopsTheTrial() {
        var process = process("oxygen_from_air");
        var c = SwingLaw.aCase("o2_13x");
        var gases = new AdsorbentBed.Gases(SwingLaw.array(c, "heatCapacity"), SwingLaw.array(c, "molarMass"), SwingLaw.array(c, "viscosity"));
        var cycles = new AtomicInteger();
        assertThrows(CancellationException.class, () -> AdsorbentTrial.run(process, CATALOG.adsorbents().adsorbents().get(process.adsorbent()), 1, (compounds, shares, kelvin, pascal) -> gases, () -> {
            if (cycles.incrementAndGet() == 4) throw new CancellationException();
        }));
        assertEquals(4, cycles.get());
    }
}
