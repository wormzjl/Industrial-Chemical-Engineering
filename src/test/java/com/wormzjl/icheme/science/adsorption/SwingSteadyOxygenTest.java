package com.wormzjl.icheme.science.adsorption;

import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** The steady cycles of oxygen from air over the atmosphere, against the law check's: small beds that drift for hundreds of cycles and jump along the drift. */
class SwingSteadyOxygenTest {
    static boolean has(String name) {
        return name.startsWith("o2_13x");
    }

    static Stream<String> cases() {
        return SwingLaw.cases().filter(SwingSteadyOxygenTest::has);
    }

    @ParameterizedTest @MethodSource("cases") void theSteadyCycleIsReproduced(String name) {
        SwingSteadyTest.reproduced(name);
    }
}
