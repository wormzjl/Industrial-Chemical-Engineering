package com.wormzjl.icheme.science.adsorption;

import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** The steady cycles of oxygen by a vacuum swing and of nitrogen from air, against the law check's. */
class SwingSteadySlowTest {
    static boolean has(String name) {
        return name.startsWith("n2_") || name.equals("o2_vacuum");
    }

    static Stream<String> cases() {
        return SwingLaw.cases().filter(SwingSteadySlowTest::has);
    }

    @ParameterizedTest @MethodSource("cases") void theSteadyCycleIsReproduced(String name) {
        SwingSteadyTest.reproduced(name);
    }
}
