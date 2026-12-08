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

    @Test
    void directionReversalsReadTheNetTransportAndTheObservedDonorPressure() {
        var forward = new PipeTransfer.Stream(0.020, new double[][] {{2, 0}, {0, 0}, {0, 0}}, new double[3]);
        var reverse = new PipeTransfer.Stream(0.060, new double[][] {{0, 0}, {0, 0}, {0, 3}}, new double[3]);
        var transfer = new PipeTransfer(17, forward, reverse);
        var sample = PlantStreamDetails.sample(KEY, 2, -0.020, observation(true, -0.020),
                transfer, COMPONENTS);

        assertEquals(KEY, sample.getString("key"));
        assertEquals("AVAILABLE", sample.getString("quality"));
        assertFalse(sample.contains("tick"), "no reader takes the tick (D13)");
        // D11: |0.020 - 0.060| kg over 2 s, the interval's accepted average flow; |2 - 3| mol over 2 s.
        assertEquals(0.020, sample.getDouble("massFlow"), 1e-12);
        assertEquals(0.5, sample.getDouble("molarFlow"), 1e-12);
        assertEquals(340, sample.getDouble("temperature"));
        assertEquals(250_000, sample.getDouble("pressure"));

        var composition = sample.getList("composition", Tag.TAG_COMPOUND);
        assertEquals(2, composition.size());
        assertEquals("a", composition.getCompound(0).getString("component"));
        assertEquals(0.40, composition.getCompound(0).getDouble("moleFraction"), 1e-12);
        assertFalse(composition.getCompound(0).contains("massFraction"), "no reader takes the mass fraction (D13)");
        assertEquals("b", composition.getCompound(1).getString("component"));
        assertEquals(0.60, composition.getCompound(1).getDouble("moleFraction"), 1e-12);
    }

    @Test
    void aFlowThatReversesWithinTheIntervalCountsOnceAsAMeterReadsIt() {
        // D11: 3 kg forward and 1 kg back over one 1 s interval is 2 kg/s net, not 4 kg/s of gross transport.
        var forward = new PipeTransfer.Stream(3, new double[][] {{300, 0}, {0, 0}, {0, 0}}, new double[3]);
        var reverse = new PipeTransfer.Stream(1, new double[][] {{100, 0}, {0, 0}, {0, 0}}, new double[3]);
        var sample = PlantStreamDetails.sample(KEY, 1, 2, observation(true, 2), new PipeTransfer(17, forward, reverse), COMPONENTS);
        assertEquals("AVAILABLE", sample.getString("quality"));
        assertEquals(2, sample.getDouble("massFlow"), 1e-12);
        assertEquals(200, sample.getDouble("molarFlow"), 1e-12);
        // Equal transport both ways: no net flow, as a meter reads it.
        var balanced = PlantStreamDetails.sample(KEY, 1, 0, observation(true, 0), new PipeTransfer(17, forward, forward), COMPONENTS);
        assertEquals("NO_FLOW", balanced.getString("quality"));
        assertEquals(0, balanced.getDouble("massFlow"));
    }

    @Test
    void knownZeroFlowKeepsStaticPressureWithoutInventingTemperatureOrComposition() {
        var sample = PlantStreamDetails.sample(KEY, 2, 0, observation(false, 0),
                null, COMPONENTS);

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
        var sample = PlantStreamDetails.sample(KEY, 2, Double.NaN, null, null, COMPONENTS);
        assertEquals(KEY, sample.getString("key"));
        assertEquals("UNAVAILABLE", sample.getString("quality"));
        assertFalse(sample.contains("massFlow"));
    }

    private static PipeObservation observation(boolean flowing, double signedRate) {
        return new PipeObservation(17, 300_000, 250_000, 0, 0, 800, 340, flowing,
                List.of(1.0), List.of(50_000.0), signedRate, 800);
    }
}
