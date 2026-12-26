package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import static com.wormzjl.icheme.science.column.v3.V3SolveReport.terminalFailure;

/**
 * The checks a request passes before any solve: the request-only gates that type it
 * {@code INFEASIBLE_SPECIFICATION} from the specification alone, and the typed refusals they build.
 *
 * <p>Moved out of {@link V3ColumnCalculator} unchanged (batch 2026-11-13-codebase-review, D-C1). Nothing here
 * reads a solve's state: the gates read the request, and the cooling bound one feed flash of it. The calculator
 * calls {@link #requestOnlyAdmission} on the classical route, and the liquid-supply screen and the cooling bound
 * directly on the learned route; its {@code requestOnlyAdmission} is an alias for the offline tools.</p>
 */
final class V3Admission {
    private V3Admission() {}

    /**
     * The verdict of the request-only admission, naming the gate that typed the request.
     *
     * <p>{@code gate} is {@code null} exactly when {@code failure} is, i.e. when the request is admitted.</p>
     */
    record RequestAdmission(String gate, V3ColumnOutcome.Failure failure) {
        /** The gate names published by {@link #requestOnlyAdmission}, in the order the solver applies them. */
        static final String TOTAL_DRAW_AT_LEAST_TOTAL_FEED = "totalDrawAtLeastTotalFeed";
        static final String LIQUID_SUPPLY_SCREEN = "liquidSupplyScreen";
        static final String STATIC_COOLING_ADMISSION = "staticCoolingAdmission";
        static final String SUMP_BOILING_ADMISSION = "sumpBoilingAdmission";
        static final String ABSORBER_FEEDS = "absorberFeeds";

        static final RequestAdmission ADMITTED = new RequestAdmission(null, null);

        /** Whether the request is typed {@code INFEASIBLE_SPECIFICATION} from the specification alone. */
        boolean typed() {
            return failure != null;
        }
    }

    /**
     * Every gate that types a request {@code INFEASIBLE_SPECIFICATION} from the specification alone.
     *
     * <p>This is the whole of the solver's request-only admission and the only place it is evaluated: the
     * ordinary {@code calculate} path calls exactly this method, so an offline population screen that calls it
     * reproduces production's verdict by construction rather than by a second implementation that can drift.
     * The gates run in the order a request meets them:</p>
     *
     * <ol>
     *   <li>{@code totalDraw >= totalFeed}, the column's overall material balance;</li>
     *   <li>{@link V3LiquidSupplyScreen}, the same balance per tray, at the authored calibrated ratio;</li>
     *   <li>{@link #staticCoolingAdmission}, the necessary bound on authored pumparound cooling;</li>
     *   <li>{@link #sumpBoilingAdmission}, the least reboiler duty of a column with chemistry;</li>
     *   <li>{@link #absorberFeeds}, the solvent and the gas of a column without condenser and reboiler.</li>
     * </ol>
     *
     * <p>No solve, continuation or Newton step is performed. The first two gates read nothing but the request;
     * the others evaluate one feed flash, and answer {@code ADMITTED} when the property package is
     * unavailable, so a caller never gets a cooling verdict it could not compute. The state-dependent heat
     * bounds are deliberately absent: they are measured on a continuation state and publish
     * {@code NONCONVERGENCE}. See {@code PathDependentHeatBound}.</p>
     *
     * @throws IllegalArgumentException if the screen ratio is nonfinite or outside [0, 1]
     */
    static RequestAdmission requestOnlyAdmission(V3ColumnInput input, double liquidSupplyScreenRatio) {
        return requestOnlyAdmission(input, liquidSupplyScreenRatio, V3ColumnProperties::of);
    }

    /** {@link #requestOnlyAdmission(V3ColumnInput, double)} on the property model of the caller's chain. */
    static RequestAdmission requestOnlyAdmission(V3ColumnInput input, double liquidSupplyScreenRatio,
            Function<V3ColumnInput, V3ColumnProperties> model) {
        Objects.requireNonNull(input, "input");
        V3LiquidSupplyScreen.requireRatio(liquidSupplyScreenRatio);
        double totalDraw = input.sideDraws().stream().mapToDouble(V3SideDrawSpec::molarFlowMolPerSecond).sum();
        double totalFeed = java.util.Arrays.stream(input.totalFeedFlowsMolPerSecond()).sum();
        if (totalDraw >= totalFeed) {
            return new RequestAdmission(RequestAdmission.TOTAL_DRAW_AT_LEAST_TOTAL_FEED,
                    terminalFailure(V3SolverFailureCode.INFEASIBLE_SPECIFICATION,
                            "V3 total side draw rate must be less than the feed rate",
                            V3ColumnOutcome.DRAW_BALANCE_PATH + input.sideDraws().size(), List.of()));
        }
        // Generalises the gate above from the column's total balance to each tray's own liquid supply, on the
        // same request-only terms and still before any flash or property evaluation.
        V3ColumnOutcome.Failure unsuppliedDraws = liquidSupplyScreen(input, liquidSupplyScreenRatio);
        if (unsuppliedDraws != null) return new RequestAdmission(RequestAdmission.LIQUID_SUPPLY_SCREEN, unsuppliedDraws);
        V3ColumnOutcome.Failure inadmissibleCooling = staticCoolingAdmission(input, model);
        if (inadmissibleCooling != null) {
            return new RequestAdmission(RequestAdmission.STATIC_COOLING_ADMISSION, inadmissibleCooling);
        }
        V3ColumnOutcome.Failure coldSump = sumpBoilingAdmission(input, model);
        if (coldSump != null) return new RequestAdmission(RequestAdmission.SUMP_BOILING_ADMISSION, coldSump);
        V3ColumnOutcome.Failure oneSided = absorberFeeds(input, model);
        if (oneSided != null) return new RequestAdmission(RequestAdmission.ABSORBER_FEEDS, oneSided);
        return RequestAdmission.ADMITTED;
    }

    /**
     * Refuses a column without condenser and reboiler that has no tray, or lacks its liquid or its gas: nothing else brings a liquid to the top
     * tray or a vapour to the sump. Null when admitted or when the properties are unavailable.
     */
    static V3ColumnOutcome.Failure absorberFeeds(V3ColumnInput input, Function<V3ColumnInput, V3ColumnProperties> model) {
        if (!input.absorber()) return null;
        if (input.stageCount() < 1) {
            return terminalFailure(V3SolverFailureCode.INFEASIBLE_SPECIFICATION, "V3 absorber has no tray", "admission/absorber-feeds", List.of());
        }
        double liquid = 0.0, vapor = 0.0;
        try {
            V3ColumnProperties thermo = model.apply(input);
            V3ColumnProblem problem = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.VAPOR_ONLY);
            for (V3FeedSpec feed : input.feeds()) {
                double share = V3ProcessFeeds.flash(problem, thermo, feed).vaporFraction();
                if (feed.stageNumber() == 1) liquid += feed.totalMolPerSecond() * (1.0 - share);
                if (feed.stageNumber() == problem.topology().reboilerNode()) vapor += feed.totalMolPerSecond() * share;
            }
        } catch (V3ThermoException | IllegalArgumentException unavailableProperties) {
            return null;
        }
        if (liquid > 0.0 && vapor > 0.0) return null;
        return terminalFailure(V3SolverFailureCode.INFEASIBLE_SPECIFICATION, liquid > 0.0
                        ? "V3 absorber has no gas: the feed under its last tray brings no vapor"
                        : "V3 absorber has no solvent: the feed on its top tray brings no liquid",
                "admission/absorber-feeds", List.of());
    }

    /**
     * Request-only liquid-supply screen, evaluated before any flash or property evaluation.
     *
     * <p>Returns {@code null} when the request is admitted. A published failure reports zero Newton
     * iterations on the admission path, because none were spent: the statistic is a few dozen floating-point
     * operations on the authored draws, feed, steam, reflux and pumparound duties. See
     * {@link V3LiquidSupplyScreen} for the two tiers and for what "calibrated" does and does not claim.</p>
     */
    static V3ColumnOutcome.Failure liquidSupplyScreen(V3ColumnInput input, double liquidSupplyScreenRatio) {
        V3LiquidSupplyScreen.Verdict verdict = V3LiquidSupplyScreen.evaluate(input);
        if (verdict == V3LiquidSupplyScreen.Verdict.NONE) return null;
        // The measured wet-tray startup envelope does not cover the dry upper section of a zero-reflux
        // column. Its exact liquid-supply bound still applies; the newly supported topology is solved.
        if (!V3Reflux.of(input).returnsLiquid()) liquidSupplyScreenRatio = 0.0;
        if (!verdict.fires(liquidSupplyScreenRatio)) return null;
        return terminalFailure(V3SolverFailureCode.INFEASIBLE_SPECIFICATION,
                V3LiquidSupplyScreen.detail(verdict, liquidSupplyScreenRatio),
                V3ColumnOutcome.LIQUID_SUPPLY_PATH + input.sideDraws().size(), List.of());
    }

    /**
     * Refuses a column with chemistry whose reboiler cannot bring the feed to its boiling point at the sump
     * ({@link V3HeatFeasibility#sumpBoiling}): no vapour rises and nothing is stripped. Stage heaters are credited; a column
     * with steam feeds or side draws is not judged, since its sump gets other heat or less liquid. Null when admitted or when
     * the properties are unavailable.
     */
    static V3ColumnOutcome.Failure sumpBoilingAdmission(V3ColumnInput input, Function<V3ColumnInput, V3ColumnProperties> model) {
        if (input.chemistry() == null || input.absorber() || !input.steamFeeds().isEmpty() || !input.sideDraws().isEmpty()) return null;
        double duty = V3ContinuationLadder.reboilerDutyWatts(input);
        V3HeatFeasibility.SumpBoiling needed;
        try {
            needed = V3HeatFeasibility.sumpBoiling(input, model.apply(input));
        } catch (V3ThermoException | IllegalArgumentException unavailableProperties) {
            return null;
        }
        if (!(duty + V3HeatFeasibility.heatingCreditWatts(input) < needed.watts())) return null;
        return terminalFailure(V3SolverFailureCode.INFEASIBLE_SPECIFICATION, V3HeatFeasibility.sumpBoilingDetail(input, duty, needed),
                V3ColumnOutcome.SUMP_BOILING_PATH, List.of());
    }

    /**
     * Necessary static bound on the authored cooling, evaluated with one feed flash before any solve.
     *
     * <p>Returns {@code null} when the input is admissible or when the property package is unavailable; in the
     * latter case the ordinary admission path publishes the typed property failure instead.</p>
     *
     * <p>The bound is on the <em>net</em> authored heat: an authored stage heater adds enthalpy the coolers
     * below it can remove again, so its duty is credited to the heat-free column's budget. Without that
     * credit a cooler paired with an equal heater — no net stage heat anywhere — is rejected here.</p>
     */
    static V3ColumnOutcome.Failure staticCoolingAdmission(V3ColumnInput input, Function<V3ColumnInput, V3ColumnProperties> model) {
        if (input.pumparounds().isEmpty()) return null;
        double cooling = -V3PumparoundSpec.totalCoolingWatts(input);
        if (!(cooling > 0.0)) return null;
        double heating = V3HeatFeasibility.heatingCreditWatts(input);
        double available;
        try {
            available = V3HeatFeasibility.availableCoolingWatts(input, model.apply(input));
        } catch (V3ThermoException | IllegalArgumentException unavailableProperties) {
            return null;
        }
        if (!Double.isFinite(available) || cooling <= available + heating) return null;
        return terminalFailure(V3SolverFailureCode.INFEASIBLE_SPECIFICATION,
                V3HeatFeasibility.staticAdmissionDetail(cooling, available, heating),
                V3ColumnOutcome.STATIC_COOLING_PATH + input.pumparounds().size(), List.of());
    }
}
