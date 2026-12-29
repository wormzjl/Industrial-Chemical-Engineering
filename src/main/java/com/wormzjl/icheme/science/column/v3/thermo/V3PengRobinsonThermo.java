package com.wormzjl.icheme.science.column.v3.thermo;

import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import com.wormzjl.icheme.science.thermo.TangentPlaneStability;
import com.wormzjl.icheme.science.thermo.TraceTruncationPolicy;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel;
import java.util.Objects;

/** Immutable V3 hydrocarbon PR78 façade backed by a solve-local one-way property-session adapter. */
public final class V3PengRobinsonThermo implements V3ColumnProperties, V3ThermoDerivatives {
    /** Datum of the registered standard liquid densities (60 F), used by the Rackett temperature scaling. */
    private static final double STANDARD_DENSITY_TEMPERATURE_KELVIN = 288.706;
    private static final Runnable NO_CHECKPOINT = () -> { };
    private final V3PengRobinsonSession session;

    private V3PengRobinsonThermo(V3PengRobinsonSession session) {
        this.session = Objects.requireNonNull(session, "session");
    }

    /** Resolves one registered hydrocarbon package while preserving its declared public component order. */
    public static V3PengRobinsonThermo fromRegisteredPackage(String packageId) {
        return new V3PengRobinsonThermo(V3PengRobinsonSession.registeredPackage(packageId));
    }

    /** The model of package {@code packageId} on {@code catalog}, a view that need not be the current one. */
    static V3PengRobinsonThermo onCatalog(com.wormzjl.icheme.science.material.MaterialCatalog catalog, String packageId) {
        return new V3PengRobinsonThermo(V3PengRobinsonSession.onCatalog(catalog, packageId));
    }

    public String packageId() {
        return session.packageId();
    }

    @Override
    public String datasetRevision() {
        return session.datasetRevision();
    }

    /**
     * The column's identity of package {@code packageId} on {@code catalog}, which {@link #datasetRevision} of a thermo built
     * there returns: the one statement seeds, digests and published results are keyed on (F1 of batch
     * 2026-11-13-codebase-review).
     */
    public static String columnIdentity(com.wormzjl.icheme.science.material.MaterialCatalog catalog, String packageId) {
        return V3CatalogPropertyPackage.identity(catalog, packageId);
    }

    /** Returns immutable, non-blocking dataset evidence for audits and solver diagnostics. */
    @Override
    public java.util.List<String> advisoryEvidence() {
        return session.advisoryEvidence();
    }

    /** Data-range status only; evaluations continue within the numerical box. */
    @Override
    public boolean outsideDataRange(double temperatureKelvin, double pressurePascal) {
        return session.outsideDataRange(temperatureKelvin, pressurePascal);
    }

    /** Returns the inclusive lower absolute-pressure bound declared by the selected property package. */
    @Override
    public double minimumPressurePascal() {
        return session.minimumPressurePascal();
    }

    /** Returns the inclusive upper absolute-pressure bound declared by the selected property package. */
    @Override
    public double maximumPressurePascal() {
        return session.maximumPressurePascal();
    }

    /** Resolves the registered dry-hydrocarbon assay without exposing mutable property-package data. */
    public V3CrudeFeed crudeFeed(String assayId) {
        return session.crudeFeed(assayId);
    }

    /** Returns the registered public-axis molecular weight used for accepted mass-composition reporting. */
    @Override
    public double componentMolecularWeightKgPerMol(int publicComponent) {
        return session.componentMolecularWeightKgPerMol(publicComponent);
    }

    /**
     * {@link #rackettDensityKgPerCubicMetre} of the registered standard densities (their volumes add) on Kay's-rule
     * pseudocritical properties. Only the tray hydraulics read it: no equilibrium, enthalpy or flash path does.
     */
    @Override
    public double liquidDensityKgPerCubicMetre(double temperatureKelvin, double[] publicLiquidFlows, V3ThermoWorkspace workspace) {
        requireWorkspace(workspace);
        double moles = 0.0, mass = 0.0, volume = 0.0, criticalTemperature = 0.0, acentricFactor = 0.0;
        for (int component = 0; component < publicLiquidFlows.length; component++) {
            double liquid = publicLiquidFlows[component];
            double molecularWeight = componentMolecularWeightKgPerMol(component);
            moles += liquid;
            mass += liquid * molecularWeight;
            volume += liquid * molecularWeight / componentStandardLiquidDensityKgPerCubicMetre(component);
            criticalTemperature += liquid * componentCriticalTemperatureKelvin(component);
            acentricFactor += liquid * componentAcentricFactor(component);
        }
        if (!(volume > 0.0)) throw new IllegalArgumentException("V3 liquid density needs a liquid");
        return rackettDensityKgPerCubicMetre(mass / volume, criticalTemperature / moles, acentricFactor / moles, temperatureKelvin);
    }

    /** Rackett temperature scaling of a standard liquid density. */
    public static double rackettDensityKgPerCubicMetre(double standardDensityKgPerCubicMetre, double criticalTemperatureKelvin,
            double acentricFactor, double temperatureKelvin) {
        double rackettCompressibility = 0.29056 - 0.08775 * acentricFactor;
        double standardReduced = Math.min(0.98, STANDARD_DENSITY_TEMPERATURE_KELVIN / criticalTemperatureKelvin);
        double reduced = Math.min(0.98, temperatureKelvin / criticalTemperatureKelvin);
        return standardDensityKgPerCubicMetre * DeterministicMath.pow(rackettCompressibility,
                DeterministicMath.pow(1.0 - standardReduced, 2.0 / 7.0) - DeterministicMath.pow(1.0 - reduced, 2.0 / 7.0));
    }

    public double componentCriticalTemperatureKelvin(int publicComponent) {
        return session.componentCriticalTemperatureKelvin(publicComponent);
    }

    public double componentCriticalPressurePascal(int publicComponent) {
        return session.componentCriticalPressurePascal(publicComponent);
    }

    public double[][] binaryInteractions() {
        double[][] source = session.binaryInteractions();
        double[][] copy = new double[source.length][];
        for (int row = 0; row < source.length; row++) copy[row] = source[row].clone();
        return copy;
    }

    public double idealGasMolarEnthalpy(double temperatureKelvin, double[] normalizedComposition) {
        return session.idealGasMolarEnthalpy(temperatureKelvin, normalizedComposition);
    }

    public double componentAcentricFactor(int publicComponent) {
        return session.componentAcentricFactor(publicComponent);
    }

    public double componentStandardLiquidDensityKgPerCubicMetre(int publicComponent) {
        return session.componentStandardLiquidDensityKgPerCubicMetre(publicComponent);
    }

    @Override
    public V3ComponentBasis componentBasis() {
        return session.componentBasis();
    }

    @Override
    public V3ThermoWorkspace newWorkspace() {
        return new V3ThermoWorkspace(session);
    }

    @Override
    public V3FugacityResult fugacity(
            double temperatureKelvin, double pressurePascal, double[] composition, Root phase,
            V3ThermoWorkspace workspace) {
        phase = Objects.requireNonNull(phase, "phase");
        normalizeInto(composition, workspace.normalizedOverall, workspace);
        evaluateInto(temperatureKelvin, pressurePascal, workspace.normalizedOverall, phase, workspace);
        return new V3FugacityResult(phase, workspace.prSession.logFugacityCoefficients(phase),
                workspace.prSession.compressibilityFactor(phase), phaseMolarEnthalpy(temperatureKelvin,
                workspace.normalizedOverall, phase, workspace), workspace.prSession.physicalRootCount(phase),
                workspace.prSession.rootSeparation(phase));
    }

    /**
     * Differentiates exactly what {@link #fugacity} evaluates, on the same root and the same normalisation.
     *
     * <p>The composition is normalised first, as it is there, so the returned mole-number derivatives are on
     * the one-mole basis {@link V3FugacityDerivatives} documents. The ideal-gas halves of the two enthalpy
     * quantities are added here rather than in the kernel because they belong to the property package's
     * component data, not to the equation of state: the phase heat capacity is the mixture ideal-gas capacity
     * plus the residual one, and a partial molar enthalpy is the pure-component ideal-gas enthalpy plus the
     * partial molar residual enthalpy.</p>
     */
    @Override
    public V3FugacityDerivatives fugacityDerivatives(
            double temperatureKelvin, double pressurePascal, double[] composition, Root phase,
            V3ThermoWorkspace workspace) {
        phase = Objects.requireNonNull(phase, "phase");
        requireWorkspace(workspace);
        normalizeInto(composition, workspace.normalizedOverall, workspace);
        session.evaluateDerivatives(temperatureKelvin, pressurePascal, workspace.normalizedOverall, phase,
                workspace.prSession);
        PengRobinsonKernel.Derivatives derivatives = workspace.prSession.derivativesOf(phase);
        double[] partialMolar = derivatives.partialMolarResidualEnthalpy();
        for (int component = 0; component < partialMolar.length; component++) {
            partialMolar[component] += session.componentIdealGasEnthalpy(component, temperatureKelvin);
        }
        return new V3FugacityDerivatives(phase, derivatives.evaluation().logFugacityCoefficients(),
                derivatives.dLogPhiDt(), derivatives.dLogPhiDn(),
                session.idealGasMolarEnthalpy(temperatureKelvin, workspace.normalizedOverall)
                        + derivatives.evaluation().residualEnthalpyJoulesPerMol(),
                session.idealGasMolarHeatCapacity(temperatureKelvin, workspace.normalizedOverall)
                        + derivatives.dResidualEnthalpyDt(),
                partialMolar);
    }

    @Override
    public double molarEnthalpy(
            double temperatureKelvin, double pressurePascal, double[] composition, Root phase,
            V3ThermoWorkspace workspace) {
        phase = Objects.requireNonNull(phase, "phase");
        normalizeInto(composition, workspace.normalizedOverall, workspace);
        evaluateInto(temperatureKelvin, pressurePascal, workspace.normalizedOverall, phase, workspace);
        return phaseMolarEnthalpy(temperatureKelvin, workspace.normalizedOverall, phase, workspace);
    }

    @Override
    public V3FlashResult flashTP(
            double temperatureKelvin, double pressurePascal, double[] overallComposition, V3ThermoWorkspace workspace) {
        normalizeInto(overallComposition, workspace.normalizedOverall, workspace);
        return V3FeedFlash.resolve(this, temperatureKelvin, pressurePascal, workspace);
    }

    /**
     * Opts into reference-validated phase truncation. The existing four-argument method remains
     * unrestricted for independent audits. Zero cutoff follows exactly that original numerical path.
     */
    public V3FlashResult flashTP(double temperatureKelvin, double pressurePascal, double[] overallComposition,
                                 TraceTruncationPolicy policy, V3ThermoWorkspace workspace) {
        return flashTP(temperatureKelvin, pressurePascal, overallComposition, policy, workspace, NO_CHECKPOINT);
    }

    /**
     * Caller-confined, bounded phase truncation with cooperative cancellation checkpoints.
     * A failed unrestricted reference or a cancellation is never converted into approximate success.
     * Returned evidence distinguishes disabled/identity/reduced/fallback paths and counts their iterations.
     */
    @Override
    public V3FlashResult flashTP(double temperatureKelvin, double pressurePascal, double[] overallComposition,
                                 TraceTruncationPolicy policy, V3ThermoWorkspace workspace, Runnable checkpoint) {
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(checkpoint, "checkpoint");
        normalizeInto(overallComposition, workspace.normalizedOverall, workspace);
        // Preserve callback provenance even if a caller happens to throw the same exception
        // type as an EOS failure. It must not become an approximate-solve fallback.
        Runnable guardedCheckpoint = () -> {
            try {
                checkpoint.run();
            } catch (V3ThermoException callbackFailure) {
                throw new FlashCheckpointFailure(callbackFailure);
            }
        };
        try {
            return V3TruncatedFlash.resolve(this, temperatureKelvin, pressurePascal, workspace, policy, guardedCheckpoint);
        } catch (FlashCheckpointFailure callbackFailure) {
            throw callbackFailure.original;
        }
    }

    private static final class FlashCheckpointFailure extends RuntimeException {
        private final V3ThermoException original;

        private FlashCheckpointFailure(V3ThermoException original) {
            super(null, original, false, false);
            this.original = original;
        }
    }

    void evaluateInto(
            double temperatureKelvin, double pressurePascal, double[] normalizedComposition, Root phase,
            V3ThermoWorkspace workspace) {
        requireWorkspace(workspace);
        session.evaluate(temperatureKelvin, pressurePascal, normalizedComposition, phase, workspace.prSession);
    }

    void wilsonK(double temperatureKelvin, double pressurePascal, double[] output, V3ThermoWorkspace workspace) {
        requireWorkspace(workspace);
        if (output.length != componentBasis().componentCount()) {
            throw new IllegalArgumentException("V3 Wilson K workspace dimension differs from the component basis");
        }
        session.wilsonK(temperatureKelvin, pressurePascal, output);
    }

    /** The ratios the feed flash starts from ({@link V3FeedFlash}). */
    @Override
    public double[] wilsonRatios(double temperatureKelvin, double pressurePascal, V3ThermoWorkspace workspace) {
        double[] ratios = new double[componentBasis().componentCount()];
        wilsonK(temperatureKelvin, pressurePascal, ratios, workspace);
        return ratios;
    }

    double logFugacityCoefficient(Root phase, int component, V3ThermoWorkspace workspace) {
        requireWorkspace(workspace);
        return workspace.prSession.logFugacityCoefficient(phase, component);
    }

    /** The equilibrium engine's stability test of the workspace's normalised feed on the column's kernel. */
    TangentPlaneStability.Result feedStability(double temperatureKelvin, double pressurePascal, V3ThermoWorkspace workspace) {
        requireWorkspace(workspace);
        return session.stability(temperatureKelvin, pressurePascal, workspace.normalizedOverall, workspace.prSession);
    }

    /**
     * The equilibrium engine's split of the workspace's normalised feed ({@link V3FeedEngine#split}) into the workspace's
     * liquid and vapour compositions.
     *
     * @return the split, or null where the package has no engine or the engine answers no split
     */
    V3FeedEngine.Split engineSplit(double temperatureKelvin, double pressurePascal, V3ThermoWorkspace workspace) {
        requireWorkspace(workspace);
        V3FeedEngine engine;
        try {
            engine = session.feedEngine();
        } catch (IllegalArgumentException unavailable) {
            return null;
        }
        if (engine == null) return null;
        return engine.split(temperatureKelvin, pressurePascal, workspace.normalizedOverall, workspace.liquidComposition,
                workspace.vaporComposition, workspace.prSession.engineWorkspace(engine));
    }

    /** The compressibility factor of the last {@link #evaluateInto} on {@code phase} in {@code workspace}. */
    double compressibilityFactor(Root phase, V3ThermoWorkspace workspace) {
        requireWorkspace(workspace);
        return workspace.prSession.compressibilityFactor(phase);
    }

    /** The phase traits of the last {@link #evaluateInto} on {@code phase} in {@code workspace}, at its state. */
    com.wormzjl.icheme.science.thermo.PhaseTraits phaseTraits(
            Root phase, double temperatureKelvin, double pressurePascal, V3ThermoWorkspace workspace) {
        requireWorkspace(workspace);
        return workspace.prSession.traits(phase, temperatureKelvin, pressurePascal);
    }

    double phaseMolarEnthalpy(
            double temperatureKelvin, double[] normalizedComposition, Root phase, V3ThermoWorkspace workspace) {
        requireWorkspace(workspace);
        return session.idealGasMolarEnthalpy(temperatureKelvin, normalizedComposition)
                + workspace.prSession.residualEnthalpyJoulesPerMol(phase);
    }

    private void normalizeInto(double[] composition, double[] output, V3ThermoWorkspace workspace) {
        requireWorkspace(workspace);
        if (composition == null || composition.length != output.length) {
            throw new IllegalArgumentException("V3 hydrocarbon composition dimension differs from the component basis");
        }
        double total = 0.0;
        for (double value : composition) {
            if (!Double.isFinite(value) || value < 0.0) {
                throw new IllegalArgumentException("V3 hydrocarbon composition must be finite and nonnegative");
            }
            total += value;
        }
        if (!Double.isFinite(total) || total <= 0.0) {
            throw new IllegalArgumentException("V3 hydrocarbon composition has no material");
        }
        for (int component = 0; component < output.length; component++) output[component] = composition[component] / total;
    }

    private void requireWorkspace(V3ThermoWorkspace workspace) {
        workspace = Objects.requireNonNull(workspace, "workspace");
        workspace.requireOwner(session);
    }
}
