package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.PipeObservation;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import java.util.List;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

class PlantStreamDetailsTest {
    private static final String KEY = "wire:17";
    private static final List<String> COMPONENTS = List.of("a", "b");
    private static final List<Double> WEIGHTS = List.of(0.010, 0.020);

    @Test
    void directionReversalsUseGrossTransportAndTheObservedDonorPressure() {
        var forward = new PipeTransfer.Stream(0.020, new double[][] {{2, 0}, {0, 0}, {0, 0}}, new double[3]);
        var reverse = new PipeTransfer.Stream(0.060, new double[][] {{0, 0}, {0, 0}, {0, 3}}, new double[3]);
        var transfer = new PipeTransfer(17, forward, reverse);
        var sample = PlantStreamDetails.sample(KEY, 120, 2, -0.020, observation(true, -0.020),
                transfer, COMPONENTS, WEIGHTS);

        assertEquals(KEY, sample.getString("key"));
        assertEquals("AVAILABLE", sample.getString("quality"));
        assertEquals(120, sample.getLong("tick"));
        assertEquals(0.040, sample.getDouble("massFlow"), 1e-12);
        assertEquals(2.5, sample.getDouble("molarFlow"), 1e-12);
        assertEquals(340, sample.getDouble("temperature"));
        assertEquals(250_000, sample.getDouble("pressure"));

        var composition = sample.getList("composition", Tag.TAG_COMPOUND);
        assertEquals(2, composition.size());
        assertEquals("a", composition.getCompound(0).getString("component"));
        assertEquals(0.40, composition.getCompound(0).getDouble("moleFraction"), 1e-12);
        assertEquals(0.25, composition.getCompound(0).getDouble("massFraction"), 1e-12);
        assertEquals("b", composition.getCompound(1).getString("component"));
        assertEquals(0.60, composition.getCompound(1).getDouble("moleFraction"), 1e-12);
        assertEquals(0.75, composition.getCompound(1).getDouble("massFraction"), 1e-12);
    }

    @Test
    void knownZeroFlowKeepsStaticPressureWithoutInventingTemperatureOrComposition() {
        var sample = PlantStreamDetails.sample(KEY, 120, 2, 0, observation(false, 0),
                null, COMPONENTS, WEIGHTS);

        assertEquals("NO_FLOW", sample.getString("quality"));
        assertTrue(sample.contains("massFlow"));
        assertEquals(0, sample.getDouble("massFlow"));
        assertEquals(300_000, sample.getDouble("pressure"));
        assertFalse(sample.contains("temperature"));
        assertFalse(sample.contains("molarFlow"));
        assertFalse(sample.contains("composition"));
    }

    @Test
    void missingAcceptedDataIsDistinctFromZeroFlow() {
        var sample = PlantStreamDetails.sample(KEY, 120, 2, Double.NaN, null, null, COMPONENTS, WEIGHTS);
        assertEquals(KEY, sample.getString("key"));
        assertEquals("UNAVAILABLE", sample.getString("quality"));
        assertFalse(sample.contains("tick"));
        assertFalse(sample.contains("massFlow"));
    }

    private static PipeObservation observation(boolean flowing, double signedRate) {
        return new PipeObservation(17, 300_000, 250_000, 0, 0, 800, 340, flowing,
                List.of(1.0), List.of(50_000.0), signedRate, 800);
    }
}
