package com.wormzjl.icheme.science.column.v3;

import java.util.Objects;

/** A V3 solve either exposes an accepted immutable result or a bounded typed failure. */
public sealed interface V3ColumnOutcome permits V3ColumnOutcome.Success, V3ColumnOutcome.Failure {
    /**
     * The solve paths of the three bounds on authored pumparound cooling, each followed by the pumparound count: the
     * static admission ({@link V3Admission#staticCoolingAdmission}, the heat the feed, reboiler and steam bring), the base
     * condenser duty and a tray's condensation cap (both {@link PathDependentHeatBound}, read on the continuation path).
     */
    String STATIC_COOLING_PATH = "input/heat-", CONDENSER_BOUND_PATH = "cold/heat-condenser-bound/heat-", CONDENSATION_CAP_PATH = "cold/heat-cap/heat-";

    /** The solve paths of the two admission gates on the side draws against the liquid the request can bring to their trays ({@link V3Admission}), each followed by the draw count. */
    String DRAW_BALANCE_PATH = "input/draws-", LIQUID_SUPPLY_PATH = "input/liquid-supply-";

    /** The solve path of the admission gate on a reboiler too small to boil a solvent with chemistry ({@link V3Admission#sumpBoilingAdmission}). */
    String SUMP_BOILING_PATH = "input/sump-boiling";

    V3SolverDiagnostics diagnostics();

    default boolean isSuccess() {
        return this instanceof Success;
    }

    record Success(V3ColumnResult result, V3SolverDiagnostics diagnostics) implements V3ColumnOutcome {
        public Success {
            result = Objects.requireNonNull(result, "result");
            diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
            if (!result.acceptanceAudit().accepted() || !diagnostics.acceptanceAudit().accepted()
                    || !result.acceptanceAudit().equals(diagnostics.acceptanceAudit())
                    || !result.convergenceEvidence().satisfiesGates()
                    || !diagnostics.convergenceEvidence().satisfiesGates()
                    || !result.convergenceEvidence().equals(diagnostics.convergenceEvidence())) {
                throw new IllegalArgumentException("A V3 success requires matching passing acceptance and convergence evidence");
            }
        }

        /** This success with one more notice in its audit. */
        Success withNotice(String notice) {
            V3AcceptanceAudit audit = result.acceptanceAudit().withNotice(notice);
            V3SolverDiagnostics d = diagnostics;
            return new Success(result.withAudit(audit), new V3SolverDiagnostics(d.initializerIterations(), d.newtonIterations(), d.residualEvaluations(),
                    d.linearSolves(), d.maximumScaledResidual(), d.finalStepNorm(), d.solvePath(), d.events(), audit, d.convergenceEvidence(), d.closureTolerance()));
        }
    }

    /**
     * @param withdrawal the largest share of its tray's liquid a side draw asks in the state the solve ended on; 0 where the solve
     *                   ended before its draws stood, or has none
     */
    record Failure(V3SolverFailureCode code, String summary, V3SolverDiagnostics diagnostics, double withdrawal)
            implements V3ColumnOutcome {
        /** A failure before any side draw stood. */
        public Failure(V3SolverFailureCode code, String summary, V3SolverDiagnostics diagnostics) {
            this(code, summary, diagnostics, 0);
        }

        public Failure {
            code = Objects.requireNonNull(code, "code");
            summary = Objects.requireNonNull(summary, "summary");
            diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
            if (summary.isBlank() || summary.length() > 512) {
                throw new IllegalArgumentException("V3 failure summary is blank or exceeds the bounded contract");
            }
        }

        /**
         * Whether the same request at lower side draws may solve: an admission gate found them over the liquid that can reach
         * their trays, or the solve ended with them standing. A solve that ended before they stood fails at any draws.
         */
        public boolean drawBound() {
            String path = diagnostics.solvePath();
            return withdrawal > 0 || path.startsWith(DRAW_BALANCE_PATH) || path.startsWith(LIQUID_SUPPLY_PATH);
        }

        /**
         * Whether the solve stopped on a bound of its authored pumparound cooling against the column's own heat (the three
         * paths above): the same request at lower pumparound duties may solve. Every other failure answers false.
         */
        public boolean coolingBound() {
            String path = diagnostics.solvePath();
            return code == V3SolverFailureCode.INFEASIBLE_SPECIFICATION && path.startsWith(STATIC_COOLING_PATH)
                    || code == V3SolverFailureCode.NONCONVERGENCE && (path.startsWith(CONDENSER_BOUND_PATH) || path.startsWith(CONDENSATION_CAP_PATH));
        }
    }
}
