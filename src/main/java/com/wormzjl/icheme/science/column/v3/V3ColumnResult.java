package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import java.util.Objects;
import java.util.List;
import java.util.Optional;

/** Immutable accepted scientific result with bounded physical inspection extracted at publication. */
public final class V3ColumnResult {
    private final V3ColumnProblem problem;
    private final V3InputDigest inputDigest;
    private final V3AcceptanceAudit acceptanceAudit;
    private final V3ConvergenceEvidence convergenceEvidence;
    private final List<V3ColumnStreamProperties> streams;
    private final String formulationRevision;
    private final V3ColumnDutyLedger dutyLedger;
    private final String datasetRevision;
    private final V3TrayHydraulicsSummary trayHydraulics;
    private final V3ColumnInspection inspection;
    /** Process-local accepted state used only as a warm seed for a later request; never serialized. */
    private V3NeuralSeed warmSeed;
    /** Null for a request without foaming, and on the result paths that carry no state. */
    private Foaming foaming;

    public Optional<V3ColumnInspection> inspection() { return Optional.ofNullable(inspection); }

    /** The identity of the property model that solved ({@link V3ColumnProperties#datasetRevision}); never reconstructed from a catalog. */
    public String datasetRevision() { return datasetRevision; }

    /** The full certificate; tests that need a result without a state state every field. */
    V3ColumnResult(V3ColumnProblem problem, V3InputDigest inputDigest, V3AcceptanceAudit acceptanceAudit,
            V3ConvergenceEvidence convergenceEvidence, List<V3ColumnStreamProperties> streams, String formulationRevision,
            String datasetRevision, V3ColumnDutyLedger dutyLedger, V3TrayHydraulicsSummary trayHydraulics, V3ColumnInspection inspection) {
        this.inspection = inspection;
        this.warmSeed = null;
        this.trayHydraulics = trayHydraulics;
        this.dutyLedger = dutyLedger;
        this.problem = Objects.requireNonNull(problem, "problem");
        this.datasetRevision = Objects.requireNonNull(datasetRevision, "datasetRevision");
        this.inputDigest = Objects.requireNonNull(inputDigest, "inputDigest");
        this.acceptanceAudit = Objects.requireNonNull(acceptanceAudit, "acceptanceAudit");
        this.convergenceEvidence = Objects.requireNonNull(convergenceEvidence, "convergenceEvidence");
        this.streams = List.copyOf(Objects.requireNonNull(streams, "streams"));
        this.formulationRevision = Objects.requireNonNull(formulationRevision, "formulationRevision");
        if (formulationRevision.isBlank() || formulationRevision.length() > 128) {
            throw new IllegalArgumentException("V3 result formulation revision is outside the bounded contract");
        }
        if (this.streams.size() > V3ColumnStreamProperties.MAX_STREAMS) {
            throw new IllegalArgumentException("V3 result exceeds the bounded accepted stream contract");
        }
        if (!acceptanceAudit.accepted() || !convergenceEvidence.satisfiesGates()) {
            throw new IllegalArgumentException("A V3 result requires a passing acceptance audit and convergence evidence");
        }
    }

    /**
     * Publishes the rigorously accepted final MESH state with its recomputed boundary duties, and the tray
     * hydraulics of a request that authored a column diameter (null otherwise).
     */
    static V3ColumnResult accepted(
            V3ColumnProblem problem, V3InputDigest inputDigest, V3AcceptanceAudit acceptanceAudit,
            V3ConvergenceEvidence convergenceEvidence, V3DryMeshState state, V3ColumnProperties thermo,
            String formulationRevision, V3ColumnDutyLedger dutyLedger, V3TrayHydraulicsSummary trayHydraulics) {
        V3ColumnResult result = new V3ColumnResult(problem, inputDigest, acceptanceAudit, convergenceEvidence,
                V3ColumnStreamProperties.fromAccepted(problem, state, thermo), formulationRevision, thermo.datasetRevision(),
                Objects.requireNonNull(dutyLedger, "dutyLedger"), trayHydraulics,
                V3ColumnInspection.fromAccepted(problem, state, acceptanceAudit));
        result.warmSeed = V3NeuralSeed.capture(problem, state, thermo.datasetRevision());
        if (problem.topology().hasLiquidPhase(problem.topology().condenserNode()) && acceptanceAudit.checks().stream().noneMatch(check -> check.hasFamily(V3AuditFamily.CONDENSER_PHASE))) {
            result.warmSeed = result.warmSeed.withDrumAsSolved();
        }
        if (problem.input().foaming() != null) result.foaming = Foaming.of(problem, state, thermo);
        return result;
    }

    /** This result under {@code audit}, which differs from its own in its notices alone. */
    V3ColumnResult withAudit(V3AcceptanceAudit audit) {
        V3ColumnResult result = new V3ColumnResult(problem, inputDigest, audit, convergenceEvidence, streams, formulationRevision, datasetRevision,
                dutyLedger, trayHydraulics, inspection == null ? null : new V3ColumnInspection(inspection.input(), inspection.nodes(), audit));
        result.warmSeed = warmSeed;
        result.foaming = foaming;
        return result;
    }

    /**
     * How the trays of a foaming solvent stood ({@link V3Foaming}): the tray of the lowest system factor, by the number the notices
     * give it, with that factor and its weighted oil in mg/kg, and the solvent that left with an absorber's treated gas, null for
     * none. {@code overhead_vapor} holds that solvent: it is stated apart as the column's entrainment loss. Where {@code workedOut}
     * is false the request brought no condensing oil and no carry-over of its absorber and the solve did not look for them: the oil
     * is the caller's alone, and a null solvent says nothing.
     */
    public record Foaming(int tray, double systemFactor, double oil, boolean workedOut, V3ColumnStreamProperties carriedOver) {
        private static Foaming of(V3ColumnProblem problem, V3DryMeshState state, V3ColumnProperties thermo) {
            V3ColumnInput input = problem.input();
            int worst = 1;
            for (int tray = 2; tray <= input.stageCount(); tray++) {
                if (input.foaming().systemFactor(tray) < input.foaming().systemFactor(worst)) worst = tray;
            }
            return new Foaming(input.trayNumber(worst), input.foaming().systemFactor(worst), input.foaming().oilOn(worst), input.foamingWorkedOut(),
                    V3ColumnStreamProperties.carriesOver(problem) ? V3ColumnStreamProperties.carryOver(problem, state, thermo) : null);
        }
    }

    /** Present exactly for a request that states its foaming. */
    public Optional<Foaming> foaming() {
        return Optional.ofNullable(foaming);
    }

    public V3ColumnProblem problem() {
        return problem;
    }

    /** Returns the process-local accepted state for a subsequent drifted request, when available. */
    public java.util.Optional<V3NeuralSeed> warmSeed() {
        return java.util.Optional.ofNullable(warmSeed);
    }

    public V3InputDigest inputDigest() {
        return inputDigest;
    }

    /** Revision used for this result's digest, including a cutoff-enabled request's untruncated retry. */
    public String formulationRevision() {
        return formulationRevision;
    }

    public V3AcceptanceAudit acceptanceAudit() {
        return acceptanceAudit;
    }

    public V3ConvergenceEvidence convergenceEvidence() {
        return convergenceEvidence;
    }

    /**
     * Relative convergence closure this result was accepted at.
     *
     * <p>Read from the certificate itself rather than stored twice: the closure a state was solved to is a
     * property of its final Newton step, and a second copy could disagree with the gate that admitted it.</p>
     */
    public double closureTolerance() {
        return convergenceEvidence.closureTolerance();
    }

    public List<V3ColumnStreamProperties> streams() {
        return streams;
    }

    /** Recomputed boundary duties; absent only on the result paths that carry no property model. */
    public Optional<V3ColumnDutyLedger> dutyLedger() {
        return Optional.ofNullable(dutyLedger);
    }

    /**
     * Tray hydraulics of the published pressure profile; present exactly for a request that authored a diameter.
     *
     * <p>The profile itself is {@code problem().nodePressuresPascal()}; this is the operator-facing reading of
     * it — total and mean drop, and how close the worst tray came to flooding.</p>
     */
    public Optional<V3TrayHydraulicsSummary> trayHydraulics() {
        return Optional.ofNullable(trayHydraulics);
    }
}
