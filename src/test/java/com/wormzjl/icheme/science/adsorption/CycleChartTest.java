package com.wormzjl.icheme.science.adsorption;

import com.wormzjl.icheme.science.adsorption.CycleChart.Phase;
import java.util.List;
import org.junit.jupiter.api.Test;

import static com.wormzjl.icheme.science.adsorption.SwingLaw.d;
import static org.junit.jupiter.api.Assertions.*;

/** The step chart against the law check's, and the steps of a cycle. */
class CycleChartTest {
    @Test void theBedCountsAreTheLawChecks() {
        assertEquals(11, SwingLaw.entries("chart").count());
        SwingLaw.entries("chart").forEach(e -> {
            int beds = Integer.parseInt(e.getKey());
            assertEquals(d(e.getValue().getAsJsonObject(), "adsorbing"), CycleChart.adsorbing(beds), beds + " beds");
            assertEquals(d(e.getValue().getAsJsonObject(), "mostEqualizations"), CycleChart.mostEqualizations(beds), beds + " beds");
        });
    }

    @Test void theStepsFillTheCycle() {
        for (int beds = 2; beds <= 12; beds++) for (int e = 0; e <= CycleChart.mostEqualizations(beds); e++) {
            var steps = CycleChart.steps(beds, e, 150);
            String what = beds + " beds, " + e + " equalizations";
            double at = 0;
            for (var step : steps) {
                assertEquals(at, step.start(), 1e-9, what);
                assertTrue(step.seconds() > 0, what);
                at += step.seconds();
            }
            assertEquals(CycleChart.cycleSeconds(beds, e, 150), at, 1e-9, what);
            var phases = steps.stream().map(CycleChart.Step::phase).toList();
            assertEquals(beds >= 3, phases.contains(Phase.PROVIDE_PURGE), what);
            assertEquals(beds >= 3, phases.contains(Phase.FINAL_FILL), what);
        }
    }

    @Test void theStepsComeInTheCyclesOrder() {
        assertEquals(List.of(Phase.ADSORPTION, Phase.EQUALIZATION_GIVEN, Phase.PROVIDE_PURGE, Phase.EQUALIZATION_GIVEN, Phase.BLOWDOWN, Phase.PURGE, Phase.EQUALIZATION_RECEIVED,
                Phase.EQUALIZATION_RECEIVED, Phase.FINAL_FILL), CycleChart.steps(4, 2, 150).stream().map(CycleChart.Step::phase).toList());
        assertEquals(List.of(0, 0, 0, 1, 0, 0, 1, 0, 0), CycleChart.steps(4, 2, 150).stream().map(CycleChart.Step::index).toList());
        assertEquals(List.of(Phase.ADSORPTION, Phase.PROVIDE_PURGE, Phase.BLOWDOWN, Phase.PURGE, Phase.FINAL_FILL), CycleChart.steps(4, 0, 150).stream().map(CycleChart.Step::phase).toList());
        assertEquals(List.of(Phase.ADSORPTION, Phase.EQUALIZATION_GIVEN, Phase.BLOWDOWN, Phase.PURGE, Phase.EQUALIZATION_RECEIVED), CycleChart.steps(2, 1, 150).stream().map(CycleChart.Step::phase).toList());
    }

    @Test void theLargestStepIsTheLawChecks() {
        SwingLaw.cases().forEach(name -> assertEquals(d(SwingLaw.aCase(name), "maximumStep"), CycleChart.largestStep(SwingLaw.settings(SwingLaw.aCase(name)).adsorptionSeconds()), name));
    }

    @Test void settingsOutsideTheChartAreRefused() {
        assertDoesNotThrow(() -> new SwingSettings(4, 2, 150, 0, 2e6, 1e5));
        assertThrows(IllegalArgumentException.class, () -> new SwingSettings(1, 0, 150, 1, 2e6, 1e5));
        assertThrows(IllegalArgumentException.class, () -> new SwingSettings(4, 3, 150, 1, 2e6, 1e5));
        assertThrows(IllegalArgumentException.class, () -> new SwingSettings(4, -1, 150, 1, 2e6, 1e5));
        assertThrows(IllegalArgumentException.class, () -> new SwingSettings(4, 2, 0, 1, 2e6, 1e5));
        assertThrows(IllegalArgumentException.class, () -> new SwingSettings(4, 2, 150, -1, 2e6, 1e5));
        assertThrows(IllegalArgumentException.class, () -> new SwingSettings(4, 2, 150, 1, 1e5, 1e5));
        assertThrows(IllegalArgumentException.class, () -> new SwingSettings(4, 2, 150, 1, 1e5, 0));
    }
}
