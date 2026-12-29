package com.wormzjl.icheme.science.column.v3;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3FlashResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3FugacityDerivatives;
import com.wormzjl.icheme.science.column.v3.thermo.V3FugacityResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoDerivatives;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import com.wormzjl.icheme.science.thermo.TraceTruncationPolicy;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * The column on a property model that is not the PR78 class (package C1 of batch 2026-12-25-amine-absorption): the route reads
 * its model through {@link V3ColumnProperties} alone. A decorator that forwards every call gives the plain model's state bits,
 * digest and streams; one that hides the derivatives solves on the finite-difference probes and is accepted.
 */
class V3ColumnPropertiesTest {
    /** The closure of the strict route; the products of two accepted states of one request agree to a multiple of it. */
    private static final double PRODUCT_AGREEMENT = 1e-6;

    private record Solved(V3ColumnOutcome.Success success, V3NeuralSeed profile) {}

    @Test
    void theFactoryAnswersThePr78ModelOfTheInputsPackage() {
        var input = V3TestInputs.mediumCrudeDry();
        in(MaterialRuntime.current(), input, () -> {
            var model = V3ColumnProperties.of(input);
            assertInstanceOf(V3PengRobinsonThermo.class, model);
            assertEquals(V3PengRobinsonThermo.columnIdentity(MaterialRuntime.current(), input.packageId()), model.datasetRevision());
            return null;
        });
    }

    /** The published identity is the solving model's: for PR78 the package's own column identity, as before the interface. */
    @Test
    void aResultCarriesTheIdentityOfTheModelThatSolvedIt() {
        var input = V3AqueousColumnTest.rectifier();
        assertEquals(V3PengRobinsonThermo.columnIdentity(V3AqueousColumnTest.VIEW, input.packageId()),
                plain(V3AqueousColumnTest.VIEW, input).success().result().datasetRevision());
        var renamed = on(V3AqueousColumnTest.VIEW, input, model -> new Forwarding(model, new AtomicInteger()) {
            @Override public String datasetRevision() { return "another-model"; }
        });
        assertEquals("another-model", renamed.success().result().datasetRevision());
    }

    /**
     * The PR78 liquid density is the tray hydraulics' own of before the interface had one, bit for bit: standard volumes
     * and critical properties summed over the public axis, and the Rackett scaling from 60 F.
     */
    @Test
    void theLiquidDensityOfTheCrudeTraysIsTheHydraulicsFormerValueBitForBit() {
        for (var input : List.of(V3TestInputs.mediumCrudeInput(), V3TestInputs.mediumCrudeDry())) {
            in(MaterialRuntime.current(), input, () -> {
                var model = V3PengRobinsonThermo.fromRegisteredPackage(input.packageId());
                double[] feed = input.feedComponentMolarFlowsMolPerSecond();
                double[] flows = new double[feed.length];
                for (int tray = 1; tray <= input.stageCount(); tray++) {
                    double kelvin = 380.0 + 260.0 * tray / input.stageCount();
                    double moles = 0, mass = 0, volume = 0, critical = 0, acentric = 0;
                    for (int c = 0; c < feed.length; c++) {
                        flows[c] = feed[c] / (1.0 + c * (double) tray / feed.length);
                        double weight = model.componentMolecularWeightKgPerMol(c);
                        moles += flows[c];
                        mass += flows[c] * weight;
                        volume += flows[c] * weight / model.componentStandardLiquidDensityKgPerCubicMetre(c);
                        critical += flows[c] * model.componentCriticalTemperatureKelvin(c);
                        acentric += flows[c] * model.componentAcentricFactor(c);
                    }
                    critical /= moles;
                    acentric /= moles;
                    double former = mass / volume * DeterministicMath.pow(0.29056 - 0.08775 * acentric,
                            DeterministicMath.pow(1.0 - Math.min(0.98, 288.706 / critical), 2.0 / 7.0)
                                    - DeterministicMath.pow(1.0 - Math.min(0.98, kelvin / critical), 2.0 / 7.0));
                    assertEquals(Double.doubleToRawLongBits(former),
                            Double.doubleToRawLongBits(model.liquidDensityKgPerCubicMetre(kelvin, flows, model.newWorkspace())));
                }
                return null;
            });
        }
    }

    @Test
    void aForwardingModelSolvesTheMediumCrudeBitForBit() {
        assertForwards(MaterialRuntime.current(), V3TestInputs.mediumCrudeInput(), true);
    }

    @Test
    void aForwardingModelSolvesTheDryCrudeBitForBit() {
        assertForwards(MaterialRuntime.current(), V3TestInputs.mediumCrudeDry(), true);
    }

    /** A column this small (under 96 coordinates) takes the whole-system finite-difference Jacobian on every step. */
    @Test
    void aForwardingModelSolvesTheWaterAndEthanolColumnBitForBit() {
        assertForwards(V3AqueousColumnTest.VIEW, V3AqueousColumnTest.rectifier(), false);
    }

    @Test
    void aModelWithoutDerivativesSolvesTheMediumCrude() {
        assertSolvesByProbes(MaterialRuntime.current(), V3TestInputs.mediumCrudeInput());
    }

    @Test
    void aModelWithoutDerivativesSolvesTheDryCrude() {
        assertSolvesByProbes(MaterialRuntime.current(), V3TestInputs.mediumCrudeDry());
    }

    @Test
    void aModelWithoutDerivativesSolvesTheWaterAndEthanolColumn() {
        assertSolvesByProbes(V3AqueousColumnTest.VIEW, V3AqueousColumnTest.rectifier());
    }

    private static void assertForwards(MaterialCatalog catalog, V3ColumnInput input, boolean localBlocks) {
        Solved plain = plain(catalog, input);
        var calls = new AtomicInteger();
        var evaluations = new AtomicInteger();
        Solved forwarded = on(catalog, input, model -> new Differentiating(model, evaluations, calls));
        assertTrue(evaluations.get() > 0, "the solve reads the decorator's fugacities");
        assertEquals(localBlocks, calls.get() > 0, "the local block Jacobian reads the decorator's derivatives");
        assertEquals(plain.success().result().inputDigest(), forwarded.success().result().inputDigest());
        assertEquals(plain.success().result().streams(), forwarded.success().result().streams());
        assertEquals(plain.success().diagnostics(), forwarded.success().diagnostics());
        assertBits(plain.profile().liquid(), forwarded.profile().liquid());
        assertBits(plain.profile().vapor(), forwarded.profile().vapor());
        assertBits(new double[][] {plain.profile().temperatures(), plain.profile().freeWater()},
                new double[][] {forwarded.profile().temperatures(), forwarded.profile().freeWater()});
    }

    private static void assertSolvesByProbes(MaterialCatalog catalog, V3ColumnInput input) {
        Solved plain = plain(catalog, input);
        var evaluations = new AtomicInteger();
        Solved probed = on(catalog, input, model -> {
            var hidden = new Forwarding(model, evaluations);
            assertFalse(hidden instanceof V3ThermoDerivatives);
            return hidden;
        });
        assertTrue(evaluations.get() > 0, "the solve reads the decorator's fugacities");
        assertTrue(probed.success().result().acceptanceAudit().accepted());
        var expected = plain.success().result().streams();
        var actual = probed.success().result().streams();
        assertEquals(expected.stream().map(V3ColumnStreamProperties::streamId).toList(),
                actual.stream().map(V3ColumnStreamProperties::streamId).toList());
        double feed = java.util.Arrays.stream(input.feedComponentMolarFlowsMolPerSecond()).sum();
        for (int s = 0; s < expected.size(); s++) {
            var a = expected.get(s);
            var b = actual.get(s);
            assertEquals(a.temperatureKelvin(), b.temperatureKelvin(), PRODUCT_AGREEMENT * a.temperatureKelvin(), a.streamId());
            for (int c = 0; c < a.moleFractions().size(); c++) {
                assertEquals(a.moleFractions().get(c).moleFraction() * a.molarFlowMolPerSecond(),
                        b.moleFractions().get(c).moleFraction() * b.molarFlowMolPerSecond(), PRODUCT_AGREEMENT * feed,
                        a.streamId() + " " + a.moleFractions().get(c).componentId());
            }
        }
    }

    /** The strict route on the input's own model, with its accepted profile. */
    private static Solved plain(MaterialCatalog catalog, V3ColumnInput input) {
        var profile = new AtomicReference<V3NeuralSeed>();
        return solved(in(catalog, input, () -> V3ColumnCalculator.calculateWithAcceptedProfile(input, V3SolveControl.UNBOUNDED, profile::set)), profile);
    }

    private static Solved on(MaterialCatalog catalog, V3ColumnInput input, java.util.function.UnaryOperator<V3ColumnProperties> decorator) {
        var profile = new AtomicReference<V3NeuralSeed>();
        return solved(in(catalog, input, () -> V3ColumnCalculator.calculate(input, V3SolveControl.UNBOUNDED, profile::set,
                decorator.apply(V3ColumnProperties.of(input)))), profile);
    }

    private static <T> T in(MaterialCatalog catalog, V3ColumnInput input, java.util.function.Supplier<T> body) {
        return MaterialRuntime.with(catalog, input.packageId(), body);
    }

    private static Solved solved(V3ColumnOutcome outcome, AtomicReference<V3NeuralSeed> profile) {
        return new Solved(assertInstanceOf(V3ColumnOutcome.Success.class, outcome, outcome::toString), profile.get());
    }

    private static void assertBits(double[][] expected, double[][] actual) {
        assertEquals(expected.length, actual.length);
        for (int i = 0; i < expected.length; i++) {
            assertArrayEquals(java.util.Arrays.stream(expected[i]).mapToLong(Double::doubleToRawLongBits).toArray(),
                    java.util.Arrays.stream(actual[i]).mapToLong(Double::doubleToRawLongBits).toArray(), "row " + i);
        }
    }

    /** Forwards every call, its fugacities counted; it has no derivatives, whatever the inner model has. */
    static class Forwarding implements V3ColumnProperties {
        final V3ColumnProperties inner;
        private final AtomicInteger evaluations;

        Forwarding(V3ColumnProperties inner, AtomicInteger evaluations) {
            this.inner = inner;
            this.evaluations = evaluations;
        }

        @Override public V3ComponentBasis componentBasis() { return inner.componentBasis(); }
        /** The inner model's own workspace: it asserts its workspace's owner. */
        @Override public V3ThermoWorkspace newWorkspace() { return inner.newWorkspace(); }
        @Override public V3FugacityResult fugacity(double t, double p, double[] x, Root phase, V3ThermoWorkspace w) {
            evaluations.incrementAndGet();
            return inner.fugacity(t, p, x, phase, w);
        }
        @Override public double molarEnthalpy(double t, double p, double[] x, Root phase, V3ThermoWorkspace w) { return inner.molarEnthalpy(t, p, x, phase, w); }
        @Override public V3FlashResult flashTP(double t, double p, double[] z, V3ThermoWorkspace w) { return inner.flashTP(t, p, z, w); }
        @Override public V3FlashResult flashTP(double t, double p, double[] z, TraceTruncationPolicy policy, V3ThermoWorkspace w, Runnable checkpoint) {
            return inner.flashTP(t, p, z, policy, w, checkpoint);
        }
        @Override public double[] wilsonRatios(double t, double p, V3ThermoWorkspace w) { return inner.wilsonRatios(t, p, w); }
        @Override public String datasetRevision() { return inner.datasetRevision(); }
        @Override public List<String> advisoryEvidence() { return inner.advisoryEvidence(); }
        @Override public boolean outsideDataRange(double t, double p) { return inner.outsideDataRange(t, p); }
        @Override public double minimumPressurePascal() { return inner.minimumPressurePascal(); }
        @Override public double maximumPressurePascal() { return inner.maximumPressurePascal(); }
        @Override public double componentMolecularWeightKgPerMol(int c) { return inner.componentMolecularWeightKgPerMol(c); }
        @Override public double liquidDensityKgPerCubicMetre(double t, double[] flows, V3ThermoWorkspace w) { return inner.liquidDensityKgPerCubicMetre(t, flows, w); }
    }

    /** {@link Forwarding} with the inner model's derivatives, counted. */
    private static final class Differentiating extends Forwarding implements V3ThermoDerivatives {
        private final AtomicInteger calls;

        Differentiating(V3ColumnProperties inner, AtomicInteger evaluations, AtomicInteger calls) {
            super(inner, evaluations);
            this.calls = calls;
        }

        @Override public V3FugacityDerivatives fugacityDerivatives(double t, double p, double[] x, Root phase, V3ThermoWorkspace w) {
            calls.incrementAndGet();
            return ((V3ThermoDerivatives) inner).fugacityDerivatives(t, p, x, phase, w);
        }
    }
}
