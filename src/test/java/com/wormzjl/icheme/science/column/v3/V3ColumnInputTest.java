package com.wormzjl.icheme.science.column.v3;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class V3ColumnInputTest {
    @Test
    void inputDefensivelyCopiesMutableFeedAndSpecificationRepresentations() {
        double[] feed = {40.0, 60.0};
        List<V3ColumnSpecification> specifications = new ArrayList<>(specifications(4.17));
        V3ColumnInput input = V3TestInputs.dry(V3ColumnInput.SCHEMA_VERSION, "test:ideal_binary", "test:baseline",
                basis(), feed, 450.0, 4, 2, 250_000.0, 750.0, specifications);

        feed[0] = 0.0;
        specifications.clear();
        double[] returnedFeed = input.feedComponentMolarFlowsMolPerSecond();
        returnedFeed[1] = 0.0;

        assertArrayEquals(new double[] {40.0, 60.0}, input.feedComponentMolarFlowsMolPerSecond());
        assertEquals(3, input.specifications().size());
        assertThrows(UnsupportedOperationException.class,
                () -> input.specifications().add(new V3ColumnSpecification.ReboilerDuty(1.0)));
    }

    @Test
    void resolutionGeneratesTheOnlyPermittedPressureProfileAndDigestIsStable() {
        V3ColumnProblem problem = V3ColumnProblemResolver.resolve(input(4.17), V3CondenserPhaseBranch.TWO_PHASE);
        V3InputDigest first = V3InputDigest.of(problem, "mesh-v1", "ideal-v1", "m0-v1");
        V3InputDigest same = V3InputDigest.of(problem, "mesh-v1", "ideal-v1", "m0-v1");
        V3InputDigest changed = V3InputDigest.of(problem, "mesh-v2", "ideal-v1", "m0-v1");

        assertArrayEquals(new double[] {250_000.0, 250_000.0, 250_750.0, 251_500.0, 252_250.0, 252_250.0},
                problem.nodePressuresPascal());
        assertEquals(first, same);
        assertNotEquals(first, changed);
        assertEquals(64, first.hexadecimalSha256().length());
    }

    @Test
    void resolverRejectsUnsupportedSchemaAndFeedBelowTheLastTray() {
        V3ColumnInput unsupportedSchema = V3TestInputs.dry(2, "test:ideal_binary", "test:baseline", basis(),
                new double[] {40.0, 60.0}, 450.0, 4, 2, 250_000.0, 750.0, specifications(4.17));
        V3ColumnInput invalidFeedTray = V3TestInputs.dry(V3ColumnInput.SCHEMA_VERSION, "test:ideal_binary",
                "test:baseline", basis(), new double[] {40.0, 60.0}, 450.0, 4, 6, 250_000.0, 750.0,
                specifications(4.17));

        assertThrows(IllegalArgumentException.class,
                () -> V3ColumnProblemResolver.resolve(unsupportedSchema, V3CondenserPhaseBranch.TWO_PHASE));
        assertThrows(IllegalArgumentException.class,
                () -> V3ColumnProblemResolver.resolve(invalidFeedTray, V3CondenserPhaseBranch.TWO_PHASE));
    }

    /** A list of one feed is the request it was: its digest, its hash and its text; a second feed changes all three. */
    @Test
    void furtherFeedsAppendToTheDigestAndStayInsideTheColumn() {
        V3ColumnInput one = input(4.17);
        V3ColumnInput none = one.withFurtherFeeds(List.of());
        var feed = new V3FeedSpec(5, 500.0, one.feedComponentMolarFlowsMolPerSecond());
        V3ColumnInput two = one.withFurtherFeeds(List.of(feed));
        assertEquals(one, none);
        assertEquals(one.hashCode(), none.hashCode());
        assertEquals(one.toString(), none.toString());
        assertEquals("01b75de7b9cf025b539686a42860cf132d67033ce0d37803243fd4fd2ffcd74f", digest(one), "the digest before the feeds were a list");
        assertNotEquals(digest(one), digest(two));
        assertNotEquals(digest(two), digest(one.withFurtherFeeds(List.of(new V3FeedSpec(5, 501.0, feed.flows())))));
        assertNotEquals(digest(two), digest(one.withFurtherFeeds(List.of(feed.atStage(4)))));
        assertNull(one.beyondThePlantForm());
        assertEquals("second process feed", two.beyondThePlantForm());
        assertThrows(IllegalArgumentException.class, () -> V3ColumnProblemResolver.validateInput(one.withFurtherFeeds(List.of(feed.atStage(6)))));
        assertThrows(IllegalArgumentException.class, () -> one.withFurtherFeeds(List.of(new V3FeedSpec(3, 500.0, new double[] {1.0}))));
        assertThrows(IllegalArgumentException.class, () -> new V3FeedSpec(0, 500.0, new double[] {1.0}));
        assertThrows(IllegalArgumentException.class, () -> new V3FeedSpec(1, 500.0, new double[] {0.0}));
    }

    /** Tray efficiencies and the absorber are in the digest, the hash and the text of a request that has them, and in no other's. */
    @Test
    void efficienciesAndTheAbsorberAreOutsideThePlantForm() {
        V3ColumnInput plain = input(4.17);
        V3ColumnInput given = plain.withTrayEfficiencies(V3TrayEfficiencies.uniform(List.of("methane"), 4, 0.8));
        assertEquals(plain, given.withTrayEfficiencies(null));
        assertEquals(plain.hashCode(), given.withTrayEfficiencies(null).hashCode());
        assertNotEquals(plain, given);
        assertNotEquals(digest(plain), digest(given));
        assertNotEquals(digest(given), digest(plain.withTrayEfficiencies(V3TrayEfficiencies.uniform(List.of("methane"), 4, 0.7))));
        assertNotEquals(digest(given), digest(plain.withTrayEfficiencies(V3TrayEfficiencies.uniform(List.of("n-pentane"), 4, 0.8))));
        assertEquals("tray efficiency", given.beyondThePlantForm());
        assertEquals(8, given.copy().stages(8).build().trayEfficiencies().trays().size(), "a grid of other trays keeps them by height");
        assertThrows(IllegalArgumentException.class, () -> plain.withTrayEfficiencies(V3TrayEfficiencies.uniform(List.of("methane"), 3, 0.8)));
        assertThrows(IllegalArgumentException.class, () -> plain.withTrayEfficiencies(V3TrayEfficiencies.uniform(List.of("water"), 4, 0.8)));
        assertThrows(IllegalArgumentException.class, () -> V3TrayEfficiencies.uniform(List.of("methane"), 4, 1.1));

        V3ColumnInput absorber = plain.copy().specifications(List.of(new V3ColumnSpecification.Absorber())).build();
        assertEquals("no condenser or reboiler", absorber.beyondThePlantForm());
        assertTrue(V3ColumnProblemResolver.resolve(absorber, V3CondenserPhaseBranch.VAPOR_ONLY).degreeOfFreedomLedger().isValid());
        assertThrows(IllegalArgumentException.class, () -> V3ColumnProblemResolver.resolve(absorber, V3CondenserPhaseBranch.TWO_PHASE));
        assertThrows(IllegalArgumentException.class, () -> V3ColumnProblemResolver.resolve(absorber.copy().specifications(
                List.of(new V3ColumnSpecification.Absorber(), new V3ColumnSpecification.ReboilerDuty(0))).build(), V3CondenserPhaseBranch.VAPOR_ONLY));
        assertThrows(IllegalArgumentException.class, () -> absorber.copy().sideDraws(List.of(new V3SideDrawSpec(2, 1.0))).build());
        assertThrows(IllegalArgumentException.class, () -> absorber.copy().specification(new V3ColumnSpecification.ReboilerDuty(1.0)), "an absorber sets no quantity");
        assertNotEquals(digest(plain), V3InputDigest.of(V3ColumnProblemResolver.resolve(absorber, V3CondenserPhaseBranch.VAPOR_ONLY), "f", "p", "a").hexadecimalSha256());
    }

    private static String digest(V3ColumnInput input) {
        return V3InputDigest.of(V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.TWO_PHASE), "f", "p", "a").hexadecimalSha256();
    }

    @Test
    void outcomeContractNeverPermitsAFailedAcceptanceAuditToPublishSuccess() {
        V3AcceptanceAudit failed = new V3AcceptanceAudit(List.of(
                V3AcceptanceAudit.Check.fail("EQUILIBRIUM", 1.0, 1.0e-8, "fixture failure")));
        V3SolverDiagnostics diagnostics = new V3SolverDiagnostics(
                0, 0, 1, 0, 1.0, 1.0, "fixture", List.of(), failed, V3ConvergenceEvidence.unavailable());

        assertFalse(failed.accepted());
        assertThrows(IllegalArgumentException.class,
                () -> V3TestInputs.stateless(
                        inputProblem(), new V3InputDigest("0".repeat(64)), failed, V3ConvergenceEvidence.unavailable()));
        V3AcceptanceAudit passed = new V3AcceptanceAudit(List.of(
                V3AcceptanceAudit.Check.pass("EQUILIBRIUM", 0.0, 1.0e-8, "fixture pass")));
        V3ConvergenceEvidence oversizedFinalStep = new V3ConvergenceEvidence(true, 1.0e-13, 1.0e-7, 0.0, 0.0, V3ConvergenceEvidence.MAXIMUM_LOG_FLOW_CHANGE);
        assertThrows(IllegalArgumentException.class,
                () -> V3TestInputs.stateless(
                        inputProblem(), new V3InputDigest("0".repeat(64)), passed, oversizedFinalStep));
        V3ColumnOutcome.Failure failure = new V3ColumnOutcome.Failure(
                V3SolverFailureCode.NONCONVERGENCE, "fixture failure", diagnostics);
        assertFalse(failure.isSuccess());
    }

    private static V3ColumnProblem inputProblem() {
        return V3ColumnProblemResolver.resolve(input(4.17), V3CondenserPhaseBranch.TWO_PHASE);
    }

    private static V3ColumnInput input(double refluxRatio) {
        return V3TestInputs.dry(V3ColumnInput.SCHEMA_VERSION, "test:ideal_binary", "test:baseline", basis(),
                new double[] {40.0, 60.0}, 450.0, 4, 2, 250_000.0, 750.0, specifications(refluxRatio));
    }

    private static V3ComponentBasis basis() {
        return new V3ComponentBasis(List.of("methane", "n-pentane"));
    }

    private static List<V3ColumnSpecification> specifications(double refluxRatio) {
        return List.of(new V3ColumnSpecification.CondenserOutletTemperature(332.15),
                new V3ColumnSpecification.OrganicRefluxRatio(refluxRatio),
                new V3ColumnSpecification.ReboilerDuty(8_000_000.0));
    }
}
