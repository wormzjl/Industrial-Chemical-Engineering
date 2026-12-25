package com.wormzjl.icheme.science.adsorption;

import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** The steady cycles of the air cases against the law check's: small beds that drift for hundreds of cycles and jump along the drift. */
class SwingSteadyAirTest {
    static Stream<String> air() {
        return SwingSteadyTest.cases(true);
    }

    @ParameterizedTest @MethodSource("air") void theSteadyCycleIsReproduced(String name) {
        SwingSteadyTest.reproduced(name);
    }
}
