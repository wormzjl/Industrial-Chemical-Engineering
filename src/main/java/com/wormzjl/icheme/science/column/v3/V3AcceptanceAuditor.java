package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.math.DeterministicMath;

import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoModel;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3FeedPhase;
import com.wormzjl.icheme.science.column.v3.thermo.V3FugacityResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3FlashResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3WaterProperties;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Recomputes dry physical acceptance from a candidate state; it never accepts a solver-cached residual vector. */
final class V3AcceptanceAuditor {
    private static final double EQUILIBRIUM_LIMIT = 1.0e-8;
    /** Absolute phase-flow fraction tolerance; this verifies a solved split and never waives an appearing phase. */
    private static final double CONDENSER_PHASE_SPLIT_LIMIT = 1.0e-8;
    /** Two phases are one fluid where no mole fraction, compressibility or enthalpy tells them apart by more than this share ({@link #apart}, {@link #oneRoot}). */
    static final double ONE_FLUID = 1.0e-7;
    private static final double TRUNCATION_DEFECT_BUDGET = 8.0;

    private final V3ColumnProblem problem;
    private final V3ColumnProperties thermo;
    private final double feedMolarEnthalpyJoulesPerMol;
    private final double closureTolerance;

    V3AcceptanceAuditor(V3ColumnProblem problem, V3ColumnProperties thermo, double feedMolarEnthalpyJoulesPerMol) {
        this(problem, thermo, feedMolarEnthalpyJoulesPerMol, V3ConvergenceEvidence.MAXIMUM_LOG_FLOW_CHANGE);
    }

    /**
     * Audits against the convergence closure the candidate was solved to.
     *
     * <p>Only the limits that are closure statements move with it: the three residual row families (local
     * component balance, equilibrium, tray energy: the Newton stop bounds every scaled row by the closure, D4 of
     * batch 2026-11-13-codebase-review), the condenser phase split, and the two independently recomputed energy
     * closures. The two truncation defect budgets are mass budgets of the flow floor, not of the Newton stop, and
     * keep theirs.</p>
     */
    V3AcceptanceAuditor(
            V3ColumnProblem problem, V3ColumnProperties thermo, double feedMolarEnthalpyJoulesPerMol,
            double closureTolerance) {
        this.problem = Objects.requireNonNull(problem, "problem");
        this.thermo = Objects.requireNonNull(thermo, "thermo");
        if (!problem.input().componentBasis().equals(thermo.componentBasis()) || !Double.isFinite(feedMolarEnthalpyJoulesPerMol)) {
            throw new IllegalArgumentException("V3 acceptance auditor does not match its problem and thermodynamic model");
        }
        this.feedMolarEnthalpyJoulesPerMol = feedMolarEnthalpyJoulesPerMol;
        this.closureTolerance = V3ConvergenceEvidence.requireClosure(closureTolerance);
    }

    /** The residual families' and the condenser split's limit: the frozen absolute floor, loosened only by an authored closure (D4). */
    private double closureLimit() {
        return Math.max(EQUILIBRIUM_LIMIT, closureTolerance);
    }

    /** The residual evaluator's own energy row scale, {@code max(1, F_total * 1e5 W)}. */
    private double energyScale() {
        return Math.max(1.0, problem.activeComponentBasis().totalFeedFlowMolPerSecond() * 100_000.0);
    }

    V3AcceptanceAudit audit(V3DryMeshState state, V3ThermoWorkspace workspace, V3SolveControl control) {
        state = Objects.requireNonNull(state, "state");
        workspace = Objects.requireNonNull(workspace, "workspace");
        control = Objects.requireNonNull(control, "control");
        control.checkpoint();
        V3MeshResidualEvaluator evaluator = new V3MeshResidualEvaluator(problem, thermo, feedMolarEnthalpyJoulesPerMol);
        V3MeshResidual residual = evaluator.evaluate(state, workspace);
        control.checkpoint();
        List<V3AcceptanceAudit.Check> checks = new ArrayList<>();
        checks.add(finitenessAndTopology(state));
        if (problem.hasSideDraws()) checks.add(sideDrawSplit(state));
        if (problem.hasSteamFeeds()) {
            checks.add(waterProfile(state));
            checks.add(waterBalance(state));
            checks.add(waterDewPoint(state));
            if (problem.carriedOverWaterMolPerSecond(state) > 0.0) checks.add(carryOver(state));
            if (problem.topology().condenserPhaseBranch() == V3CondenserPhaseBranch.TWO_PHASE
                    && problem.hasFreeWaterCondenser()) {
                checks.add(freeWaterSplit(state));
            }
        }
        checks.add(maximumFamily(residual, V3DegreeOfFreedomLedger.EquationFamily.COMPONENT_MATERIAL_BALANCE,
                V3AuditFamily.LOCAL_COMPONENT_BALANCE, closureLimit()));
        checks.add(maximumFamily(residual, V3DegreeOfFreedomLedger.EquationFamily.VAPOR_LIQUID_EQUILIBRIUM,
                V3AuditFamily.EQUILIBRIUM, closureLimit()));
        checks.add(maximumFamily(residual, V3DegreeOfFreedomLedger.EquationFamily.ENERGY_BALANCE,
                V3AuditFamily.ENERGY_BALANCE, closureLimit()));
        checks.add(interiorPhaseIdentity(state, workspace, control));
        if (problem.truncationSupport().truncatedPointCount() > 0) checks.add(truncationMassDefect(state));
        if (problem.truncationSupport().onePhasePointCount() > 0) {
            checks.add(phaseTruncationDefect(state, workspace));
        }
        control.checkpoint();
        if (problem.topology().condenserPhaseBranch() == V3CondenserPhaseBranch.LIQUID_ONLY) {
            checks.add(liquidCondenserPhase(state, workspace));
        } else if (problem.topology().condenserPhaseBranch() == V3CondenserPhaseBranch.TWO_PHASE) {
            checks.add(twoPhaseCondenserSplit(state, workspace));
        }
        // The whole-column boundary closure guards the stage-heat sign and, on a wet column, the steam
        // enthalpy in against the water leaving tray one. The condenser node is closed by definition in
        // that sum, so its water outlets are guarded separately against the published condenser duty.
        // A feed beside the first enters the trays' rows by its own flash, so it is guarded there as well.
        if (problem.hasPumparounds() || problem.hasSteamFeeds() || !problem.input().furtherFeeds().isEmpty()) {
            checks.add(globalEnergyBalance(state, evaluator, workspace));
        }
        if (problem.hasSteamFeeds()) {
            checks.add(condenserEnergyBalance(problem, thermo, state, workspace,
                    V3ColumnDutyLedger.condenserDutyWatts(problem, state, evaluator, workspace), closureTolerance));
        }
        control.checkpoint();
        List<String> advisoryEvidence = thermo.advisoryEvidence();
        for (int node = 0; node < state.nodeCount(); node++) {
            if (thermo.outsideDataRange(state.temperatureKelvin(node), problem.nodePressurePascal(node))) {
                advisoryEvidence = V3AcceptanceAudit.with(advisoryEvidence,
                        "Warning: tray " + problem.input().trayNumber(node) + " uses continued properties outside the package data range");
                break;
            }
        }
        advisoryEvidence = withLiquidNotice(advisoryEvidence, state, workspace);
        if (problem.hasSteamFeeds()) advisoryEvidence = withSteamContinuationAdvisory(advisoryEvidence, state);
        if (problem.hasPumparounds()) advisoryEvidence = withCooledTrayAdvisory(advisoryEvidence, state);
        advisoryEvidence = withWetTrayAdvisory(advisoryEvidence, state);
        if (returnsRefluxFreeWater(problem)) advisoryEvidence = withRefluxFreeWaterAdvisory(advisoryEvidence, state);
        advisoryEvidence = withCheckWarnings(advisoryEvidence, checks);
        return new V3AcceptanceAudit(checks, advisoryEvidence);
    }

    /**
     * Independently closes the whole-column energy balance from boundary streams only.
     *
     * <p>The prescribed stage heat is re-expanded from the authored input with the documented sign, so a
     * residual assembled with the opposite sign cannot pass here: the row-residual {@code ENERGY_BALANCE}
     * check would be consistently wrong on both sides of every tray equation and could not detect it.</p>
     *
     * <p>On a wet column the same closure carries the authored steam enthalpy in against the water leaving
     * tray one, so a dropped or double-counted tray or sump water term fails here. It does not guard the
     * condenser side: the condenser duty is defined as that node's closure, so the condenser outlets are
     * added inside the duty and subtracted again as products and cancel exactly. That side is covered by
     * {@link #condenserEnergyBalance}.</p>
     */
    private V3AcceptanceAudit.Check globalEnergyBalance(
            V3DryMeshState state, V3MeshResidualEvaluator evaluator, V3ThermoWorkspace workspace) {
        V3ColumnTopology topology = problem.topology();
        double[] liquidEnergy = new double[topology.nodeCount()];
        double[] vaporEnergy = new double[topology.nodeCount()];
        double carriedOver = 0.0;
        for (int node = 0; node < topology.nodeCount(); node++) {
            V3MeshResidualEvaluator.LocalNodeTerms terms = evaluator.localTerms(state, node, workspace);
            liquidEnergy[node] = terms.liquidPhaseEnergy();
            vaporEnergy[node] = terms.vaporPhaseEnergy();
            if (node == 1 && problem.carriedOverWaterMolPerSecond(state) > 0.0) carriedOver = terms.freeWaterPhaseEnergy();
        }
        double[] stageHeat = V3PumparoundSpec.nodeDutyWatts(problem.input(), topology);
        double stageHeatTotal = 0.0;
        for (double duty : stageHeat) stageHeatTotal += duty;
        double freeWater = V3ColumnDutyLedger.freeWaterEnergyWatts(problem, state);
        double condenser = liquidEnergy[0] + vaporEnergy[0] + freeWater - vaporEnergy[1];
        // Free water returned with the reflux leaves the drum for tray one: an internal stream, in the duty only.
        if (returnsRefluxFreeWater(problem)) condenser += independentRefluxFreeWaterWatts(problem, state);
        // Water carried over from tray one leaves the trays as liquid and reaches the drum beside the vapour.
        if (carriedOver != 0.0) condenser -= carriedOver;
        double reflux = V3Reflux.of(problem.input()).returnedFraction();
        double feed = V3ProcessFeeds.enthalpyWatts(problem, thermo, feedMolarEnthalpyJoulesPerMol);
        double reboiler = V3ColumnDutyLedger.reboilerDutyWatts(problem);
        double steam = V3ColumnDutyLedger.steamEnthalpyWatts(problem);
        double distillate = (1.0 - reflux) * liquidEnergy[0];
        double bottoms = liquidEnergy[topology.reboilerNode()];
        double sideDraws = 0.0;
        for (V3SideDrawSpec draw : problem.input().liquidDraws()) {
            sideDraws += V3SideDrawSpec.withdrawal(state, draw.trayNumber(), draw.molarFlowMolPerSecond()).fraction()
                    * liquidEnergy[draw.trayNumber()];
        }
        double closure = feed + reboiler + steam + stageHeatTotal + condenser
                - distillate - vaporEnergy[0] - freeWater - sideDraws - bottoms;
        double largest = 0.0;
        for (double term : new double[] {feed, reboiler, steam, stageHeatTotal, condenser, distillate,
                vaporEnergy[0], freeWater, sideDraws, bottoms}) {
            largest = Math.max(largest, Math.abs(term));
        }
        // The boundary closure is the sum of the tray closures, so an authored convergence closure of tau on
        // every one of the nodeCount energy rows admits up to nodeCount * tau * (the row scale) here.
        double limit = Math.max(Math.max(1.0, 1.0e-6 * largest),
                topology.nodeCount() * closureTolerance * energyScale());
        double magnitude = Math.abs(closure);
        String detail = String.format(Locale.ROOT,
                "fresh boundary closure %.6g W; condenser=%.6g W, stage heat=%.6g W", closure, condenser, stageHeatTotal);
        return Double.isFinite(magnitude) && magnitude <= limit
                ? V3AcceptanceAudit.Check.pass(V3AuditFamily.GLOBAL_ENERGY_BALANCE, magnitude, limit, detail)
                : V3AcceptanceAudit.Check.fail(V3AuditFamily.GLOBAL_ENERGY_BALANCE,
                        Double.isFinite(magnitude) ? magnitude : Double.MAX_VALUE, limit, detail);
    }

    /**
     * Independently closes the condenser node and compares the result with the published condenser duty.
     *
     * <p>Every term is rebuilt from the authored input, the candidate state, and direct property calls: the
     * hydrocarbon outlets and the arriving tray-one vapor use {@link V3ThermoModel#molarEnthalpy} on the
     * candidate flows, the water arriving at the condenser is the authored steam total, and the vapor and
     * free-water outlets come from the auditor's own regime split. Water a carry-over tray one sends to the drum
     * arrives as liquid water at tray one's temperature and pressure instead of as steam. Nothing here reuses the residual
     * evaluator's condenser terms, so a condenser vapor outlet that drops or double-counts the water it
     * publishes fails this check instead of silently shifting the duty the ledger reports.</p>
     */
    static V3AcceptanceAudit.Check condenserEnergyBalance(
            V3ColumnProblem problem, V3ThermoModel thermo, V3DryMeshState state, V3ThermoWorkspace workspace,
            double publishedCondenserWatts, double closureTolerance) {
        V3ConvergenceEvidence.requireClosure(closureTolerance);
        V3ColumnTopology topology = problem.topology();
        int condenser = topology.condenserNode();
        double outletTemperature = state.temperatureKelvin(condenser);
        double liquidOut = topology.hasLiquidPhase(condenser)
                ? hydrocarbonPhaseEnergyWatts(problem, thermo, state, condenser, true, workspace) : 0.0;
        double vaporOut = topology.hasVaporPhase(condenser)
                ? hydrocarbonPhaseEnergyWatts(problem, thermo, state, condenser, false, workspace) : 0.0;
        IndependentWaterSplit water = independentCondenserWaterSplit(problem, state);
        double outletPressure = problem.nodePressurePascal(condenser);
        double waterVaporOut = V3WaterProperties.steamEnthalpyRate(outletTemperature, outletPressure,
                water.vaporFlowMolPerSecond(), topology.hasVaporPhase(condenser)
                        ? V3WetTraySet.hydrocarbonVaporTotal(state, condenser) : 0.0);
        double freeWaterOut = water.freeWaterFlowMolPerSecond() == 0.0 ? 0.0
                : water.freeWaterFlowMolPerSecond() * V3WaterProperties.liquidMolarEnthalpy(outletTemperature, outletPressure);
        double arrivingWater = authoredWaterAtCondenser(problem);
        // A carry-over tray one (E31) delivers part of that water as entrained liquid at its own temperature.
        double carried = problem.carriedOverWaterMolPerSecond(state);
        double vaporIn = hydrocarbonPhaseEnergyWatts(problem, thermo, state, 1, false, workspace)
                + V3WaterProperties.steamEnthalpyRate(state.temperatureKelvin(1), problem.nodePressurePascal(1),
                        carried == 0.0 ? arrivingWater : arrivingWater - carried, V3WetTraySet.hydrocarbonVaporTotal(state, 1));
        if (carried != 0.0) {
            vaporIn += carried * V3WaterProperties.liquidMolarEnthalpy(state.temperatureKelvin(1), problem.nodePressurePascal(1));
        }
        double expected = liquidOut + vaporOut + waterVaporOut + freeWaterOut - vaporIn;
        // Free water returned with the reflux leaves the drum as liquid at its outlet temperature.
        if (returnsRefluxFreeWater(problem)) expected += independentRefluxFreeWaterWatts(problem, state);
        double largest = 0.0;
        for (double term : new double[] {liquidOut, vaporOut, waterVaporOut, freeWaterOut, vaporIn, publishedCondenserWatts}) {
            largest = Math.max(largest, Math.abs(term));
        }
        // One node's closure, so one tau of its own largest term rather than the whole-column sum.
        double limit = Math.max(Math.max(1.0, 1.0e-6 * largest), closureTolerance * largest);
        double magnitude = Math.abs(expected - publishedCondenserWatts);
        String detail = String.format(Locale.ROOT,
                "fresh condenser-node closure %.6g W vs published %.6g W; water vapor out=%.6g W, free water out=%.6g W",
                expected, publishedCondenserWatts, waterVaporOut, freeWaterOut);
        return Double.isFinite(magnitude) && magnitude <= limit
                ? V3AcceptanceAudit.Check.pass(V3AuditFamily.CONDENSER_ENERGY_BALANCE, magnitude, limit, detail)
                : V3AcceptanceAudit.Check.fail(V3AuditFamily.CONDENSER_ENERGY_BALANCE,
                        Double.isFinite(magnitude) ? magnitude : Double.MAX_VALUE, limit, detail);
    }

    /**
     * A trivial same-root split satisfies fugacity equality but is not two distinct phases. A tray whose liquid and vapour
     * are one fluid on one root is refused whatever a flash of that fluid says: where the fluid is one phase, the tray is at
     * or above its mixture's critical point; where it splits in two, the tray is not at equilibrium and the solver has found
     * the trivial root (fault 2 of batch 2026-12-23-test-world-hydroprocessing).
     */
    V3AcceptanceAudit.Check interiorPhaseIdentity(
            V3DryMeshState state, V3ThermoWorkspace workspace, V3SolveControl control) {
        return interiorPhaseIdentity(state, workspace, control, true);
    }

    /**
     * The same check, where {@code refuseSplittingFluid} false passes a collapsed tray whose fluid a flash splits in two: the
     * continuation ladder's seed rule ({@link V3ContinuationLadder#projectedSeedOrPrevious}), which projects such a seed
     * rather than keep it, since the projection may separate the tray. That rule also keeps its limit of 1e-7 at every
     * closure.
     */
    V3AcceptanceAudit.Check interiorPhaseIdentity(
            V3DryMeshState state, V3ThermoWorkspace workspace, V3SolveControl control, boolean refuseSplittingFluid) {
        // One fluid at the solve's own closure: at a loose one its phases differ by as much as its equations are left open.
        double alike = refuseSplittingFluid ? Math.max(ONE_FLUID, closureLimit()) : ONE_FLUID;
        for (int node = 1; node < state.nodeCount(); node++) {
            control.checkpoint();
            double liquidTotal = 0.0, vaporTotal = 0.0;
            for (int c = 0; c < state.componentCount(); c++) {
                liquidTotal += state.liquidFlow(node, c);
                vaporTotal += state.vaporFlow(node, c);
            }
            if (!(liquidTotal > 0.0 && vaporTotal > 0.0)) continue;
            double water = problem.waterVaporFlow(state, node);
            double hydrocarbonShare = vaporTotal / (vaporTotal + water);
            double[] x = new double[problem.input().componentBasis().componentCount()];
            double[] y = new double[x.length];
            for (int c = 0; c < state.componentCount(); c++) {
                int index = problem.activeComponentBasis().publicIndex(c);
                x[index] = state.liquidFlow(node, c) / liquidTotal;
                y[index] = state.vaporFlow(node, c) / vaporTotal;
            }
            double distance = apart(x, y, hydrocarbonShare);
            if (distance > Math.max(ONE_FLUID, closureLimit())) continue;
            double t = state.temperatureKelvin(node), p = problem.nodePressurePascal(node);
            V3FugacityResult liquid = thermo.fugacity(t, p, x, Root.LIQUID, workspace);
            V3FugacityResult vapor = thermo.fugacity(t, p, y, Root.VAPOR, workspace);
            double separation = Math.abs(liquid.compressibilityFactor() - vapor.compressibilityFactor());
            if (oneRoot(liquid, vapor, alike)) {
                double[] overall = new double[x.length];
                for (int c = 0; c < x.length; c++) overall[c] = (liquidTotal * x[c] + vaporTotal * y[c]) / (liquidTotal + vaporTotal);
                V3FlashResult flash = thermo.flashTP(t, p, overall, workspace);
                control.checkpoint();
                if (flash.phase() == V3FeedPhase.TWO_PHASE) {
                    if (!refuseSplittingFluid) continue;
                    return V3AcceptanceAudit.Check.fail(V3AuditFamily.INTERIOR_PHASE_IDENTITY, 1.0, 0.0,
                            trivialRootText(node, flash.vaporFraction(), distance, separation));
                }
                return V3AcceptanceAudit.Check.fail(V3AuditFamily.INTERIOR_PHASE_IDENTITY, 1.0, 0.0,
                        interiorPhaseIdentityText(node, flash.detail(), distance, separation));
            }
        }
        return V3AcceptanceAudit.Check.pass(V3AuditFamily.INTERIOR_PHASE_IDENTITY, 0.0, 0.0,
                "no interior liquid/vapor pair collapses to the same composition and EOS root");
    }

    /** The largest difference between a liquid's mole fraction and its vapour's, the oil in that vapour being {@code hydrocarbonShare} of it, or the water's share where that is larger. */
    static double apart(double[] liquid, double[] vapor, double hydrocarbonShare) {
        double distance = 1.0 - hydrocarbonShare;
        for (int c = 0; c < liquid.length; c++) distance = Math.max(distance, Math.abs(liquid[c] - hydrocarbonShare * vapor[c]));
        return distance;
    }

    /** Whether a liquid and a vapour of one composition stand on one root of the equation of state, to {@code alike}. */
    static boolean oneRoot(V3FugacityResult liquid, V3FugacityResult vapor, double alike) {
        if (!(Math.abs(liquid.compressibilityFactor() - vapor.compressibilityFactor())
                <= alike * Math.max(liquid.compressibilityFactor(), vapor.compressibilityFactor()))) return false;
        double enthalpyScale = Math.max(1.0, Math.max(Math.abs(liquid.molarEnthalpyJoulesPerMol()), Math.abs(vapor.molarEnthalpyJoulesPerMol())));
        return !(Math.abs(liquid.molarEnthalpyJoulesPerMol() - vapor.molarEnthalpyJoulesPerMol()) > alike * enthalpyScale);
    }

    /**
     * The text of a tray whose liquid and vapour are one fluid (batch 2026-11-15-supercritical-fluids, D2): a capability
     * limit of a stage model with two phases, so it names the cause and what the player changes. The overall flash's
     * detail says which one-phase answer it is.
     */
    static String interiorPhaseIdentityText(int node, String flashDetail, double distance, double separation) {
        return "tray " + (node + 1) + " has no liquid and vapour to separate: it is at or above its mixture's critical point"
                + " (" + flashDetail + "); lower the pressure or change the cut; x-y=" + distance
                + ", Z separation=" + separation;
    }

    /**
     * The text of a tray whose liquid and vapour are one fluid though a flash of that fluid at the tray's temperature and
     * pressure splits it in two (vapour fraction {@code vaporFraction}): not a capability limit but a trivial root, a state
     * that closes the equations without separating anything. The start is refused and the solve goes on to its next rung.
     */
    static String trivialRootText(int node, double vaporFraction, double distance, double separation) {
        return String.format(Locale.ROOT, "tray %d holds the same fluid as liquid and vapour, though this fluid splits in two"
                + " at the tray's temperature and pressure (vapour fraction %.4g): a trivial root, not a separated tray;"
                + " x-y=%s, Z separation=%s", node + 1, vaporFraction, distance, separation);
    }

    /** Total hydrocarbon phase enthalpy rate of one node from a direct property call on the candidate flows. */
    private static double hydrocarbonPhaseEnergyWatts(
            V3ColumnProblem problem, V3ThermoModel thermo, V3DryMeshState state, int node, boolean liquid,
            V3ThermoWorkspace workspace) {
        V3ActiveComponentBasis active = problem.activeComponentBasis();
        double[] composition = new double[active.publicBasis().componentCount()];
        double total = 0.0;
        for (int component = 0; component < state.componentCount(); component++) {
            double flow = liquid ? state.liquidFlow(node, component) : state.vaporFlow(node, component);
            composition[active.publicIndex(component)] = flow;
            total += flow;
        }
        if (!(total > 0.0) || !Double.isFinite(total)) return 0.0;
        for (int component = 0; component < composition.length; component++) composition[component] /= total;
        return total * thermo.molarEnthalpy(state.temperatureKelvin(node), problem.nodePressurePascal(node),
                composition, liquid ? Root.LIQUID : Root.VAPOR, workspace);
    }

    /** Advisory only: a cooled tray that condenses nearly all of its arriving vapor is at its physical cap. */
    /** The property model's notice of the first tray whose liquid it has one for ({@link V3ColumnProperties#liquidNotice}). */
    private List<String> withLiquidNotice(List<String> advisoryEvidence, V3DryMeshState state, V3ThermoWorkspace workspace) {
        double[] liquid = new double[problem.input().componentBasis().componentCount()];
        for (int node = 0; node < state.nodeCount(); node++) {
            double total = 0.0;
            for (int component = 0; component < state.componentCount(); component++) {
                total += liquid[problem.activeComponentBasis().publicIndex(component)] = state.liquidFlow(node, component);
            }
            String notice = total > 0.0 ? thermo.liquidNotice(state.temperatureKelvin(node), liquid, workspace) : null;
            if (notice == null) continue;
            return V3AcceptanceAudit.with(advisoryEvidence, "Warning: tray " + problem.input().trayNumber(node) + " " + notice);
        }
        return advisoryEvidence;
    }

    /**
     * One notice where the state carries steam past the water data (F3 of batch 2026-11-13-codebase-review): the steam's
     * enthalpy is continued at its end heat capacity above the data's top temperature and below the triple point, its
     * saturation pressure is Wagner-Pruss continued below the triple point. A notice, never a hold (AGENTS.md, thermo validity).
     */
    private List<String> withSteamContinuationAdvisory(List<String> advisoryEvidence, V3DryMeshState state) {
        var water = com.wormzjl.icheme.science.material.MaterialRuntime.water();
        for (int node = 0; node < state.nodeCount(); node++) {
            double temperature = state.temperatureKelvin(node);
            if (!V3WaterProperties.steamContinued(water, temperature)) continue;
            double steam;
            try {
                steam = problem.waterVaporFlow(state, node);
            } catch (IllegalArgumentException invalidSplit) {
                continue; // the water checks above report a split that is not one
            }
            if (!(steam > 0.0)) continue;
            return V3AcceptanceAudit.with(advisoryEvidence, String.format(Locale.ROOT, "Warning: the steam on tray %d at %.1f K uses water properties continued "
                    + "past their data (%.2f to %.0f K)", node + 1, temperature, water.triplePoint(), water.maximumTemperature()));
        }
        return advisoryEvidence;
    }

    private List<String> withCooledTrayAdvisory(List<String> advisoryEvidence, V3DryMeshState state) {
        int cappedTray = 0;
        double smallestRatio = Double.MAX_VALUE;
        for (int tray = 1; tray <= problem.topology().trayCount(); tray++) {
            if (problem.stageHeatWatts(tray) >= 0.0) continue;
            double entering = hydrocarbonVaporTotal(state, tray + 1);
            if (!(entering > 0.0)) continue;
            double ratio = hydrocarbonVaporTotal(state, tray) / entering;
            if (ratio < smallestRatio) {
                smallestRatio = ratio;
                cappedTray = tray;
            }
        }
        if (cappedTray == 0) return advisoryEvidence;
        return V3AcceptanceAudit.with(advisoryEvidence, String.format(Locale.ROOT, smallestRatio < 1.0e-3
                        ? "cooled tray %d is condensation-capped: vapor leaving/entering %.4g"
                        : "smallest cooled-tray vapor leaving/entering ratio: tray %d at %.4g",
                cappedTray + 1, smallestRatio));
    }

    private V3AcceptanceAudit.Check waterProfile(V3DryMeshState state) {
        V3ColumnTopology topology = problem.topology();
        double[] expected = new double[topology.nodeCount()];
        double cumulative = 0.0;
        for (int node = topology.reboilerNode(); node >= 1; node--) {
            for (V3SteamFeedSpec feed : problem.input().steamFeeds()) {
                if (feed.stageNumber() == node) cumulative += feed.molarFlowMolPerSecond();
            }
            expected[node] = cumulative;
        }
        // Free water returned with the reflux is fed to tray one as liquid.
        if (returnsRefluxFreeWater(problem)) expected[1] += problem.input().refluxFreeWaterMolPerSecond();
        double maximum = 0.0;
        for (int node = 1; node <= topology.reboilerNode(); node++) {
            maximum = Math.max(maximum, relativeDifference(expected[node], problem.waterVaporFlowMolPerSecond(node)));
        }
        double waterAtCondenser = expected[1];
        IndependentWaterSplit split = independentCondenserWaterSplit(state);
        double waterSlip = split.vaporFlowMolPerSecond();
        double freeWater = split.freeWaterFlowMolPerSecond();
        maximum = Math.max(maximum, relativeDifference(waterAtCondenser, returnsRefluxFreeWater(problem)
                ? waterSlip + freeWater + split.refluxFreeWaterMolPerSecond() : waterSlip + freeWater));
        return maximum <= 1.0e-12
                ? V3AcceptanceAudit.Check.pass(V3AuditFamily.WATER_PROFILE, maximum, 1.0e-12,
                        "known free-water profile and overhead split recomputed from authored steam feeds")
                : V3AcceptanceAudit.Check.fail(V3AuditFamily.WATER_PROFILE, maximum, 1.0e-12,
                        "known free-water profile or overhead split differs from authored steam feeds");
    }

    /**
     * The water dew point, read against the regime each node actually claims.
     *
     * <p>A <em>dry</em> node claims its vapour is not saturated, so its saturation ratio must not exceed one.
     * A <em>wet</em> tray claims the opposite — that its vapour sits exactly on the saturation line and the
     * surplus water has left as an aqueous liquid — so its ratio must equal one to the convergence closure
     * <em>and</em> its free water must be strictly positive. Both are reported on one scale: a dry node's
     * value is its ratio against a limit of one, a wet tray's is its deviation from one divided by the same
     * closure, so a value above one is a violation either way.</p>
     *
     * <p>The two regimes are ranked separately even though they share a scale, because they have different
     * severities: an inconsistent <em>wet</em> tray is a rejection, a supersaturated <em>dry</em> stage is only
     * a warning. Folding both into one worst node let a large dry ratio outrank a failing wet tray and turn the
     * whole check into that dry tray's warning, losing the wet-set failure entirely.</p>
     */
    V3AcceptanceAudit.Check waterDewPoint(V3DryMeshState state) {
        V3ColumnTopology topology = problem.topology();
        double maximum = 0.0;
        int emptyWetTray = -1;
        double worstWet = 0.0;
        int worstWetNode = -1;
        double worstWetPartialPressure = 0.0;
        double worstDry = 0.0;
        int worstDryNode = -1;
        double worstDryPartialPressure = 0.0;
        boolean dryValid = true;
        for (int node = 1; node <= topology.reboilerNode(); node++) {
            double water = problem.waterVaporFlow(state, node);
            if (water == 0.0 || state.temperatureKelvin(node) >= 640.0) continue;
            boolean wet = problem.isWetTray(node);
            if (wet && !(state.freeWaterFlow(node) > 0.0)) emptyWetTray = node;
            double value;
            double partialPressure = 0.0;
            try {
                double hydrocarbon = hydrocarbonVaporTotal(state, node);
                partialPressure = problem.nodePressurePascal(node) * water / (hydrocarbon + water);
                double ratio = partialPressure / V3WaterProperties.saturationPressurePascal(state.temperatureKelvin(node));
                value = wet ? Math.abs(ratio - 1.0) / closureLimit() : ratio;
                if (value > maximum) maximum = value;
            } catch (IllegalArgumentException invalidTemperature) {
                // A temperature outside the water correlation is as inconsistent as an unsatisfied ratio.
                value = Double.MAX_VALUE;
                maximum = Double.MAX_VALUE;
            }
            // A non-finite value cannot be ranked, so it enters as the largest violation there is.
            double rank = Double.isFinite(value) ? value : Double.MAX_VALUE;
            if (wet) {
                if (rank > 1.0 && rank > worstWet) {
                    worstWet = rank;
                    worstWetNode = node;
                    worstWetPartialPressure = partialPressure;
                }
            } else {
                dryValid &= rank <= 1.0;
                if (rank > worstDry) {
                    worstDry = rank;
                    worstDryNode = node;
                    worstDryPartialPressure = partialPressure;
                }
            }
        }
        if (emptyWetTray >= 0) {
            return V3AcceptanceAudit.Check.fail(V3AuditFamily.WATER_DEW_POINT, maximum, 1.0,
                    "tray " + (emptyWetTray + 1) + " is in the free-water set but sheds no free water");
        }
        // A wet tray that is not on the saturation line is a claim the state does not support, whatever any dry
        // stage reports; its own normalized error is what the check publishes.
        if (worstWetNode >= 0) {
            return V3AcceptanceAudit.Check.fail(V3AuditFamily.WATER_DEW_POINT, worstWet, 1.0,
                    waterDewPointDetail(state, worstWetNode, worstWetPartialPressure));
        }
        if (dryValid) {
            return V3AcceptanceAudit.Check.pass(V3AuditFamily.WATER_DEW_POINT, maximum, 1.0,
                    problem.hasWetTrays()
                            ? "every dry stage is above the free-water dew point and every wet tray sits on it"
                            : "all water-bearing stages remain above the free-water dew point");
        }
        // A dry stage below its water dew point is an operating condition the column can be in, not a modelling
        // failure: the steam-laden vapour is supersaturated there and water will condense on the tray. The column
        // is published, and the condition is reported as a warning (see withCheckWarnings).
        return V3AcceptanceAudit.Check.pass(V3AuditFamily.WATER_DEW_POINT, worstDry, 1.0,
                "warning: " + waterDewPointDetail(state, worstDryNode, worstDryPartialPressure));
    }

    /** Names the stage, its temperature and the water dew point it sits below, in the units the operator authors. */
    private String waterDewPointDetail(V3DryMeshState state, int node, double partialPressurePascal) {
        if (node < 0) return "water would condense on a stage that carries no free-water phase";
        String stage = "tray " + (node + 1) + (node == problem.topology().reboilerNode() ? " (reboiler)" : "");
        if (problem.isWetTray(node)) {
            return String.format(Locale.ROOT,
                    "%s carries free water but its vapor is not on the water saturation line", stage);
        }
        String dewPoint;
        try {
            dewPoint = String.format(Locale.ROOT, "%.1f C",
                    V3WaterProperties.saturationTemperatureKelvin(partialPressurePascal) - 273.15);
        } catch (IllegalArgumentException outOfRange) {
            dewPoint = "its water dew point";
        }
        return String.format(Locale.ROOT,
                "%s at %.1f C is below the water dew point %s (steam partial pressure %.1f kPa) without a free-water "
                        + "phase; the free-water tray set did not admit it",
                stage, state.temperatureKelvin(node) - 273.15, dewPoint, partialPressurePascal / 1000.0);
    }

    /**
     * Closes the column's water balance node by node and at its boundary, independently of the evaluator.
     *
     * <p>Every node's water in — vapour from below, free water from above, authored steam — must equal its
     * water out, and the total steam fed must equal what the condenser publishes plus whatever free water
     * leaves with the bottoms (always zero: the sump is never wet). Both closures are relative to the total
     * steam. This is what would catch a wet tray whose free water was created or destroyed rather than
     * circulated, which no other check can see.</p>
     *
     * <p>The drum closes too: tray one's vapour water plus the water it carries over (E31) must equal the drum's
     * vapour and decanted outlets, so carried water that was lost or counted twice between tray one and the drum
     * fails here.</p>
     */
    private V3AcceptanceAudit.Check waterBalance(V3DryMeshState state) {
        V3ColumnTopology topology = problem.topology();
        double totalSteam = authoredSteam(problem);
        if (!(totalSteam > 0.0)) {
            return V3AcceptanceAudit.Check.pass(V3AuditFamily.WATER_BALANCE, 0.0, 1.0e-8, "no authored steam to balance");
        }
        double maximum = 0.0;
        for (int node = 1; node <= topology.reboilerNode(); node++) {
            double vaporIn = node < topology.reboilerNode() ? problem.waterVaporFlow(state, node + 1) : 0.0;
            double freeWaterIn = node >= 2 ? problem.fallingFreeWaterMolPerSecond(state, node - 1) : 0.0;
            double in = vaporIn + freeWaterIn + problem.nodeSteamFeedMolPerSecond(node);
            // Tray one also receives the free water returned with the reflux, as liquid.
            if (node == 1 && returnsRefluxFreeWater(problem)) in += problem.input().refluxFreeWaterMolPerSecond();
            double out = problem.waterVaporFlow(state, node) + problem.freeWaterFlowMolPerSecond(state, node);
            maximum = Math.max(maximum, Math.abs(in - out) / totalSteam);
        }
        V3ColumnProblem.WaterCondenserSplit split = problem.waterCondenserSplit(state);
        double carried = problem.carriedOverWaterMolPerSecond(state);
        if (carried != 0.0 || returnsRefluxFreeWater(problem)) {
            double drumIn = problem.waterVaporFlow(state, 1) + carried;
            double drumOut = split.vaporFlowMolPerSecond() + split.freeWaterFlowMolPerSecond();
            if (returnsRefluxFreeWater(problem)) drumOut += split.refluxFreeWaterMolPerSecond();
            maximum = Math.max(maximum, Math.abs(drumIn - drumOut) / totalSteam);
        }
        double bottomsFreeWater = problem.freeWaterFlowMolPerSecond(state, topology.reboilerNode());
        double leaving = split.vaporFlowMolPerSecond() + split.freeWaterFlowMolPerSecond() + bottomsFreeWater;
        maximum = Math.max(maximum, Math.abs(totalSteam - leaving) / totalSteam);
        String detail = String.format(Locale.ROOT,
                "steam in %.6g kmol/h; overhead vapor %.6g, decanted %.6g, bottoms free water %.6g kmol/h",
                totalSteam * 3.6, split.vaporFlowMolPerSecond() * 3.6, split.freeWaterFlowMolPerSecond() * 3.6,
                bottomsFreeWater * 3.6);
        if (carried != 0.0) detail += String.format(Locale.ROOT, "; carried over from tray 2 %.6g kmol/h", carried * 3.6);
        if (returnsRefluxFreeWater(problem)) {
            detail += String.format(Locale.ROOT, "; returned with the reflux %.6g kmol/h",
                    split.refluxFreeWaterMolPerSecond() * 3.6);
        }
        return Double.isFinite(maximum) && maximum <= 1.0e-8
                ? V3AcceptanceAudit.Check.pass(V3AuditFamily.WATER_BALANCE, maximum, 1.0e-8, detail)
                : V3AcceptanceAudit.Check.fail(V3AuditFamily.WATER_BALANCE,
                        Double.isFinite(maximum) ? maximum : Double.MAX_VALUE, 1.0e-8, detail);
    }

    /**
     * Publishes each passing check that carries a warning — a dry stage below its water dew point, water carried
     * over above the entrainment limit — as advisory evidence that names the tray; it never rejects the column.
     */
    private List<String> withCheckWarnings(List<String> advisoryEvidence, List<V3AcceptanceAudit.Check> checks) {
        for (V3AcceptanceAudit.Check check : checks) {
            if (!check.passed() || !check.detail().startsWith("warning: ")) continue;
            advisoryEvidence = V3AcceptanceAudit.with(advisoryEvidence, "Warning: " + check.detail().substring("warning: ".length()));
        }
        return advisoryEvidence;
    }

    /**
     * Condenser carry-over (E31): tray one sends its free water to the drum as entrained liquid.
     *
     * <p>Always a passing check: the carried water is a result the operator reads, not an acceptance condition.
     * With a column diameter the vapour can lift only so much ({@link V3TrayHydraulics#entrainmentLimitMolPerSecond}
     * on tray one's own traffic at its pressure, the same terms the published hydraulics read there); in
     * prescribed-drop mode there are no hydraulics and the carry-over is unlimited. Above the limit the column is
     * still published, with a warning that names the tray, the carried water and the limit.</p>
     */
    V3AcceptanceAudit.Check carryOver(V3DryMeshState state) {
        double carried = problem.carriedOverWaterMolPerSecond(state);
        String reading = String.format(Locale.ROOT,
                "tray 2 carries %.1f kmol/h of free water over to the condenser drum", carried * 3.6);
        if (!problem.input().usesTrayHydraulics()) {
            return V3AcceptanceAudit.Check.pass(V3AuditFamily.CARRY_OVER, 0.0, 0.0,
                    reading + "; no entrainment limit without a column diameter");
        }
        V3TrayHydraulics hydraulics = V3TrayHydraulics.ofDiameter(problem.input().columnDiameterMetres());
        V3TrayHydraulics.Tray trayOne = V3TrayHydraulics.traffic(problem, state, thermo)[1];
        double pressure = problem.nodePressurePascal(1);
        double flood = hydraulics.terms(trayOne, pressure).floodFraction();
        double limit = hydraulics.entrainmentLimitMolPerSecond(trayOne, pressure);
        double value = limit > 0.0 && Double.isFinite(limit) ? carried / limit : Double.MAX_VALUE;
        double reported = Double.isFinite(limit) && limit >= 0.0 ? limit : 0.0;
        if (value <= 1.0) {
            return V3AcceptanceAudit.Check.pass(V3AuditFamily.CARRY_OVER, value, 1.0, reading + String.format(Locale.ROOT,
                    ", %.0f%% of the %.1f kmol/h its vapor can lift at %.0f%% of flood", 100.0 * value,
                    reported * 3.6, 100.0 * flood));
        }
        // The consequence of carry-over above the limit, in one place. Owner decision E31 (2026-11-05, option (a)):
        // publish with a warning. The rejected option (b), a flooding failure, would be Check.fail on this line.
        return V3AcceptanceAudit.Check.pass(V3AuditFamily.CARRY_OVER, value, 1.0,
                "warning: " + hydraulics.carryOverWarning(1, carried, reported, flood));
    }

    /** Advisory only: the free water the drum returns with the reflux, beside the water it decants as product. */
    private List<String> withRefluxFreeWaterAdvisory(List<String> advisoryEvidence, V3DryMeshState state) {
        V3ColumnProblem.WaterCondenserSplit split = problem.waterCondenserSplit(state);
        return V3AcceptanceAudit.with(advisoryEvidence, String.format(Locale.ROOT, "free water returned with the reflux: %.1f kmol/h; decanted product: %.1f kmol/h",
                split.refluxFreeWaterMolPerSecond() * 3.6, split.freeWaterFlowMolPerSecond() * 3.6));
    }

    /** Advisory only: which trays carry a free-water phase and how much water they circulate. */
    private List<String> withWetTrayAdvisory(List<String> advisoryEvidence, V3DryMeshState state) {
        return problem.hasWetTrays() ? V3AcceptanceAudit.with(advisoryEvidence, problem.wetTraySet().event(state)) : advisoryEvidence;
    }

    private V3AcceptanceAudit.Check freeWaterSplit(V3DryMeshState state) {
        V3ColumnProblem.WaterCondenserSplit split = problem.waterCondenserSplit(state);
        double freeWater = split.freeWaterFlowMolPerSecond();
        double total = problem.waterVaporFlowMolPerSecond(1);
        double fraction = total > 0.0 ? freeWater / total : 0.0;
        if (freeWater > 0.0 && Double.isFinite(freeWater)) {
            return V3AcceptanceAudit.Check.pass(V3AuditFamily.FREE_WATER_SPLIT, fraction, 0.0,
                    returnsRefluxFreeWater(problem) ? String.format(Locale.ROOT,
                            "saturated condenser drum decants a positive free-water boot: %.6g kmol/h product, %.6g kmol/h"
                                    + " returned with the reflux", freeWater * 3.6, split.refluxFreeWaterMolPerSecond() * 3.6)
                            : "saturated condenser drum decants a positive free-water boot");
        }
        if (Double.isFinite(freeWater) && Double.isFinite(split.vaporFlowMolPerSecond())
                && split.vaporFlowMolPerSecond() >= total) {
            return V3AcceptanceAudit.Check.pass(V3AuditFamily.FREE_WATER_SPLIT, 0.0, 0.0,
                    "available steam is insufficient to saturate the overhead; all water remains in mixed vapor");
        }
        return V3AcceptanceAudit.Check.fail(V3AuditFamily.FREE_WATER_SPLIT, !Double.isFinite(freeWater) ? Double.MAX_VALUE
                : Math.max(0.0, -freeWater) / Math.max(1.0, total), 0.0,
                "condenser water split is not a finite, nonnegative vapor/free-water allocation");
    }

    private V3AcceptanceAudit.Check sideDrawSplit(V3DryMeshState state) {
        double maximum = 0.0;
        boolean valid = true;
        for (V3SideDrawSpec draw : problem.input().liquidDraws()) {
            try {
                V3SideDrawSpec.Withdrawal withdrawal = V3SideDrawSpec.withdrawal(
                        state, draw.trayNumber(), draw.molarFlowMolPerSecond());
                valid &= withdrawal.liquidTotalMolPerSecond() > draw.molarFlowMolPerSecond();
                maximum = Math.max(maximum, withdrawal.fraction());
            } catch (IllegalArgumentException invalidSplit) {
                valid = false;
                maximum = Double.MAX_VALUE;
            }
        }
        return valid ? V3AcceptanceAudit.Check.pass(V3AuditFamily.SIDE_DRAW_SPLIT, maximum, 1.0, "all side draws leave positive liquid downflow")
                : V3AcceptanceAudit.Check.fail(V3AuditFamily.SIDE_DRAW_SPLIT, maximum, 1.0, "side draw exhausts the tray liquid; positive downflow required");
    }

    private V3AcceptanceAudit.Check finitenessAndTopology(V3DryMeshState state) {
        boolean valid = true;
        for (int node = 0; node < state.nodeCount(); node++) {
            valid &= Double.isFinite(state.temperatureKelvin(node)) && state.temperatureKelvin(node) > 0.0;
            for (int component = 0; component < state.componentCount(); component++) {
                // Absent is absent whether the support removed one phase of the point or the whole point:
                // the flow must be an exact zero, never a small positive number standing in for one.
                valid &= problem.hasVaporUnknown(node, component)
                        ? Double.isFinite(state.vaporFlow(node, component)) && state.vaporFlow(node, component) > 0.0
                        : state.vaporFlow(node, component) == 0.0;
                valid &= problem.hasLiquidUnknown(node, component)
                        ? Double.isFinite(state.liquidFlow(node, component)) && state.liquidFlow(node, component) > 0.0
                        : state.liquidFlow(node, component) == 0.0;
            }
        }
        double value = valid ? 0.0 : 1.0;
        return valid ? V3AcceptanceAudit.Check.pass(V3AuditFamily.FINITE_TOPOLOGY, value, 0.0, "all active flows and topology phases are finite")
                : V3AcceptanceAudit.Check.fail(V3AuditFamily.FINITE_TOPOLOGY, value, 0.0, "candidate violates a finite flow or absent-phase invariant");
    }

    /** Recomputes the carried sink edges from the candidate, never from a solver-cached defect or a new mask. */
    private V3AcceptanceAudit.Check truncationMassDefect(V3DryMeshState state) {
        double totalFeed = problem.activeComponentBasis().totalFeedFlowMolPerSecond();
        double reflux = V3Reflux.of(problem.input()).returnedFraction();
        double fraction = 0.0;
        for (V3TruncationSupport.SinkEdge edge : problem.truncationSupport().sinkEdges()) {
            double flow = switch (edge.kind()) {
                case VAPOR_TO_ABOVE -> state.vaporFlow(edge.sourceNode(), edge.component());
                case LIQUID_TO_BELOW -> (1.0 - problem.liquidWithdrawalFraction(state, edge.sourceNode()))
                        * state.liquidFlow(edge.sourceNode(), edge.component());
                case REFLUX_TO_TRAY_ONE -> reflux * state.liquidFlow(edge.sourceNode(), edge.component());
            };
            fraction += flow / totalFeed;
        }
        // Two independent budgets: the authored mole-fraction cutoff, and the always-on relative flow floor
        // whose omitted material is bounded by one component floor per sink edge.
        double limit = TRUNCATION_DEFECT_BUDGET * problem.truncationSupport().cutoffMoleFraction()
                + problem.truncationSupport().floorDefectBoundFraction();
        return fraction >= 0.0 && fraction <= limit
                ? V3AcceptanceAudit.Check.pass(V3AuditFamily.TRUNCATION_MASS_DEFECT, fraction, limit, "fresh sink-edge defect as a fraction of authored feed")
                : V3AcceptanceAudit.Check.fail(V3AuditFamily.TRUNCATION_MASS_DEFECT, Double.isFinite(fraction) ? Math.max(0.0, fraction) : Double.MAX_VALUE,
                        limit, "sink-edge defect is negative or exceeds the stage-trace mass budget");
    }

    /**
     * Bounds what a one-phase point approximates away, recomputed from the candidate.
     *
     * <p>A one-phase point loses no mass: its material row conserves the component into the phase that is
     * present, so it has no sink edge and the {@code TRUNCATION_MASS_DEFECT} budget says nothing about it.
     * What it does assume is that the absent phase would carry nothing worth solving for, and the quantity
     * that makes that true or false is the flow the equilibrium row would have given it,
     * {@code v* = K_c (V/L) l} for a liquid-only point and {@code l* = v L / (K_c V)} for a vapour-only one; a row with an
     * efficiency also passes on the vapour from below ({@link V3StageEquilibriumRatios.Node}).
     * The reinsertion rule restores a phase once that reaches {@link V3TruncationSupport#FLOOR_REINSERTION_FACTOR}
     * floors, so a published state cannot exceed it by more than the roundoff slack.</p>
     */
    private V3AcceptanceAudit.Check phaseTruncationDefect(V3DryMeshState state, V3ThermoWorkspace workspace) {
        V3TruncationSupport support = problem.truncationSupport();
        double limit = support.phaseDefectBoundFraction();
        double worst = 0.0;
        V3StageEquilibriumRatios equilibrium = V3StageEquilibriumRatios.of(problem, thermo, state, workspace);
        for (int node = 0; node < state.nodeCount(); node++) {
            V3StageEquilibriumRatios.Node ratios = equilibrium.node(node);
            for (int component = 0; component < state.componentCount(); component++) {
                V3TruncationSupport.PointPhases point = support.pointPhases(node, component);
                if (!point.isOnePhase()) continue;
                if (ratios == null) {
                    return V3AcceptanceAudit.Check.fail(V3AuditFamily.PHASE_TRUNCATION_DEFECT, Double.MAX_VALUE, limit,
                            "candidate has no evaluable equilibrium ratio for a one-phase stage point");
                }
                double below = node + 1 < state.nodeCount() ? state.vaporFlow(node + 1, component) : 0.0;
                double implied = point == V3TruncationSupport.PointPhases.LIQUID_ONLY
                        ? ratios.impliedVaporFlowMolPerSecond(component, state.liquidFlow(node, component), below)
                        : ratios.impliedLiquidFlowMolPerSecond(component, state.vaporFlow(node, component), below);
                double scale = problem.activeComponentBasis().flowScale(component);
                worst = Math.max(worst, scale > 0.0 ? implied / scale : Double.MAX_VALUE);
            }
        }
        return Double.isFinite(worst) && worst >= 0.0 && worst <= limit
                ? V3AcceptanceAudit.Check.pass(V3AuditFamily.PHASE_TRUNCATION_DEFECT, worst, limit,
                        "largest equilibrium-implied absent-phase flow as a fraction of its component feed")
                : V3AcceptanceAudit.Check.fail(V3AuditFamily.PHASE_TRUNCATION_DEFECT,
                        Double.isFinite(worst) ? Math.max(0.0, worst) : Double.MAX_VALUE, limit,
                        "a one-phase stage point implies more absent-phase flow than the reinsertion threshold");
    }

    private V3AcceptanceAudit.Check liquidCondenserPhase(V3DryMeshState state, V3ThermoWorkspace workspace) {
        int node = problem.topology().condenserNode();
        double[] liquid = new double[problem.input().componentBasis().componentCount()];
        for (int component = 0; component < state.componentCount(); component++) {
            liquid[problem.activeComponentBasis().publicIndex(component)] = state.liquidFlow(node, component);
        }
        V3FeedPhase phase = problem.hasSteamFeeds()
                ? independentCondenserFlash(state, liquid, liquid, liquid, workspace).phase()
                : thermo.flashTP(state.temperatureKelvin(node), problem.nodePressurePascal(node), liquid, workspace).phase();
        return phase == V3FeedPhase.LIQUID
                ? V3AcceptanceAudit.Check.pass(V3AuditFamily.CONDENSER_PHASE, 0.0, 0.0,
                        "water-adjusted outlet TP flash confirms liquid only")
                : V3AcceptanceAudit.Check.fail(V3AuditFamily.CONDENSER_PHASE, 1.0, 0.0,
                        "water-adjusted outlet TP flash requires a vapor phase");
    }

    /** Independently flashes the solved combined outlets and compares their component phase split. */
    private V3AcceptanceAudit.Check twoPhaseCondenserSplit(V3DryMeshState state, V3ThermoWorkspace workspace) {
        int node = problem.topology().condenserNode();
        int publicComponents = problem.input().componentBasis().componentCount();
        double[] liquid = new double[publicComponents];
        double[] vapor = new double[publicComponents];
        double total = 0.0;
        double vaporTotal = 0.0;
        for (int component = 0; component < state.componentCount(); component++) {
            int publicComponent = problem.activeComponentBasis().publicIndex(component);
            liquid[publicComponent] = state.liquidFlow(node, component);
            vapor[publicComponent] = state.vaporFlow(node, component);
            total += liquid[publicComponent] + vapor[publicComponent];
            vaporTotal += vapor[publicComponent];
        }
        if (!(total > 0.0) || !Double.isFinite(total) || !Double.isFinite(vaporTotal)) {
            return V3AcceptanceAudit.Check.fail(V3AuditFamily.CONDENSER_PHASE, 1.0, closureLimit(),
                    "combined condenser outlet has no finite positive total flow");
        }
        double[] overall = new double[publicComponents];
        for (int component = 0; component < publicComponents; component++) {
            overall[component] = (liquid[component] + vapor[component]) / total;
        }
        IndependentCondenserFlash flash = independentCondenserFlash(state, overall, liquid, vapor, workspace);
        if (!flash.converged()) {
            return fallbackTwoPhaseCondenserPhase(state, overall, workspace);
        }
        if (flash.phase() != V3FeedPhase.TWO_PHASE) {
            return V3AcceptanceAudit.Check.fail(V3AuditFamily.CONDENSER_PHASE, 1.0, closureLimit(),
                    "combined outlet TP flash is " + flash.phase() + ", not two-phase");
        }
        double[] flashLiquid = flash.liquidComposition();
        double[] flashVapor = flash.vaporComposition();
        if (flashLiquid.length != publicComponents || flashVapor.length != publicComponents) {
            return V3AcceptanceAudit.Check.fail(V3AuditFamily.CONDENSER_PHASE, 1.0, closureLimit(),
                    "combined outlet TP flash has a different component basis");
        }
        double beta = flash.vaporFraction();
        double maximum = Math.abs(vaporTotal / total - beta);
        for (int component = 0; component < publicComponents; component++) {
            maximum = Math.max(maximum, Math.abs(liquid[component] / total - (1.0 - beta) * flashLiquid[component]));
            maximum = Math.max(maximum, Math.abs(vapor[component] / total - beta * flashVapor[component]));
        }
        String detail = "fresh water-adjusted scaled-K combined-outlet flash; beta=" + beta;
        return maximum <= closureLimit()
                ? V3AcceptanceAudit.Check.pass(V3AuditFamily.CONDENSER_PHASE, maximum, closureLimit(), detail)
                : V3AcceptanceAudit.Check.fail(V3AuditFamily.CONDENSER_PHASE, maximum, closureLimit(), detail);
    }

    /**
     * The primary scaled-K split check can become ill-conditioned on a trace-heavy VLE state.
     * This fallback still independently flashes the combined outlet at the hydrocarbon partial
     * pressure; fresh component-equilibrium and material checks remain mandatory audit gates.
     */
    private V3AcceptanceAudit.Check fallbackTwoPhaseCondenserPhase(
            V3DryMeshState state, double[] overall, V3ThermoWorkspace workspace) {
        int condenser = problem.topology().condenserNode();
        IndependentWaterSplit water = independentCondenserWaterSplit(state);
        double hydrocarbon = hydrocarbonVaporTotal(state, condenser);
        double totalPressure = problem.nodePressurePascal(condenser);
        double hydrocarbonPressure;
        if (hydrocarbon > 0.0) {
            hydrocarbonPressure = totalPressure * hydrocarbon / (hydrocarbon + water.vaporFlowMolPerSecond());
        } else if (water.freeWaterFlowMolPerSecond() > 0.0) {
            hydrocarbonPressure = totalPressure - V3WaterProperties.saturationPressurePascal(state.temperatureKelvin(condenser));
        } else {
            hydrocarbonPressure = Double.NaN;
        }
        if (!Double.isFinite(hydrocarbonPressure) || hydrocarbonPressure <= 0.0) {
            return V3AcceptanceAudit.Check.fail(V3AuditFamily.CONDENSER_PHASE, 1.0, closureLimit(),
                    "water-adjusted fallback condenser pressure is not finite and positive");
        }
        V3FlashResult flash = thermo.flashTP(state.temperatureKelvin(condenser), hydrocarbonPressure, overall, workspace);
        return flash.phase() == V3FeedPhase.TWO_PHASE
                ? V3AcceptanceAudit.Check.pass(V3AuditFamily.CONDENSER_PHASE, 0.0, closureLimit(),
                        "independent water-adjusted TP phase fallback; component split separately audited")
                : V3AcceptanceAudit.Check.fail(V3AuditFamily.CONDENSER_PHASE, 1.0, closureLimit(),
                        "water-adjusted fallback TP flash is " + flash.phase() + ", not two-phase");
    }

    /**
     * Independently re-derives the authored water allocation for WATER_PROFILE. This deliberately
     * does not call the problem split helper: that helper is part of the numerical formulation
     * under audit.
     */
    private IndependentWaterSplit independentCondenserWaterSplit(V3DryMeshState state) {
        return independentCondenserWaterSplit(problem, state);
    }

    private static IndependentWaterSplit independentCondenserWaterSplit(V3ColumnProblem problem, V3DryMeshState state) {
        double arrivingWater = authoredWaterAtCondenser(problem);
        int condenser = problem.topology().condenserNode();
        return switch (problem.waterCondenserRegime()) {
            case NONE -> new IndependentWaterSplit(0.0, 0.0);
            case ALL_VAPOR -> new IndependentWaterSplit(arrivingWater, 0.0);
            case FREE_WATER -> {
                double vaporWater = problem.topology().condenserPhaseBranch() == V3CondenserPhaseBranch.TWO_PHASE
                        ? Math.min(arrivingWater, independentWaterSlipCoefficient(problem)
                                * hydrocarbonVaporTotal(state, condenser)) : 0.0;
                double returned = problem.input().refluxFreeWaterMolPerSecond();
                yield returnsRefluxFreeWater(problem)
                        ? new IndependentWaterSplit(vaporWater, arrivingWater - vaporWater - returned, returned)
                        : new IndependentWaterSplit(vaporWater, arrivingWater - vaporWater);
            }
        };
    }

    /**
     * Fresh hydrocarbon-only flash using the solver's published wet-equilibrium contract:
     * K_hc is evaluated from full-pressure hydrocarbon fugacities then divided by 1-y(H2O).
     * This deliberately does not use a solver residual, cached flash, or the problem split helper.
     */
    private IndependentCondenserFlash independentCondenserFlash(
            V3DryMeshState state, double[] overall, double[] liquidGuess, double[] vaporGuess,
            V3ThermoWorkspace workspace) {
        int condenser = problem.topology().condenserNode();
        if (!problem.hasSteamFeeds()) {
            V3FlashResult dryFlash = thermo.flashTP(state.temperatureKelvin(condenser),
                    problem.nodePressurePascal(condenser), overall, workspace);
            return new IndependentCondenserFlash(dryFlash.phase(), dryFlash.vaporFraction(), dryFlash.liquidComposition(),
                    dryFlash.vaporComposition(), true);
        }
        double totalHydrocarbon = hydrocarbonTotal(state, condenser);
        double arrivingWater = authoredWaterAtCondenser();
        if (!(totalHydrocarbon > 0.0) || !Double.isFinite(totalHydrocarbon)
                || !(arrivingWater > 0.0) || !Double.isFinite(arrivingWater)) {
            return IndependentCondenserFlash.unavailable(overall.length);
        }
        if (problem.waterCondenserRegime() == V3ColumnProblem.WaterCondenserRegime.FREE_WATER) {
            double saturationFraction = V3WaterProperties.saturationPressurePascal(state.temperatureKelvin(condenser))
                    / problem.nodePressurePascal(condenser);
            IndependentCondenserFlash saturated = flashAtWaterMoleFraction(
                    state, overall, liquidGuess, vaporGuess, saturationFraction, workspace);
            if (!saturated.converged()) return saturated;
            double requiredVaporWater = saturationFraction / (1.0 - saturationFraction)
                    * phaseFraction(saturated) * totalHydrocarbon;
            if (arrivingWater >= requiredVaporWater) return saturated;
            return waterLimitedFlash(state, overall, liquidGuess, vaporGuess, arrivingWater, totalHydrocarbon,
                    saturationFraction, saturated, workspace);
        }
        return waterLimitedFlash(state, overall, liquidGuess, vaporGuess, arrivingWater, totalHydrocarbon,
                1.0, null, workspace);
    }

    private IndependentCondenserFlash flashAtWaterMoleFraction(
            V3DryMeshState state, double[] overall, double[] liquidGuess, double[] vaporGuess,
            double waterMoleFraction, V3ThermoWorkspace workspace) {
        overall = normalized(overall);
        if (overall == null) return IndependentCondenserFlash.unavailable(liquidGuess.length);
        int condenser = problem.topology().condenserNode();
        double totalPressure = problem.nodePressurePascal(condenser);
        if (!Double.isFinite(waterMoleFraction) || waterMoleFraction < 0.0 || waterMoleFraction >= 1.0) {
            return IndependentCondenserFlash.unavailable(overall.length);
        }
        double vaporScale = 1.0 - waterMoleFraction;
        double[] liquid = normalized(liquidGuess);
        double[] vapor = normalized(vaporGuess);
        if (liquid == null || vapor == null) return IndependentCondenserFlash.unavailable(overall.length);
        for (int iteration = 0; iteration < 256; iteration++) {
            V3FugacityResult liquidFugacity = thermo.fugacity(state.temperatureKelvin(condenser), totalPressure,
                    liquid, Root.LIQUID, workspace);
            V3FugacityResult vaporFugacity = thermo.fugacity(state.temperatureKelvin(condenser), totalPressure,
                    vapor, Root.VAPOR, workspace);
            // One composition on one root says nothing of a vapour, though every ratio below would be 1/vaporScale. Whether this
            // fluid splits is the plain flash's to say, at the hydrocarbons' own pressure, as on a tray (interiorPhaseIdentity).
            if (iteration == 0 && apart(liquid, vapor, 1.0) <= ONE_FLUID && oneRoot(liquidFugacity, vaporFugacity, ONE_FLUID)) {
                V3FlashResult own = thermo.flashTP(state.temperatureKelvin(condenser), totalPressure * vaporScale, overall, workspace);
                if (own.phase() != V3FeedPhase.TWO_PHASE) {
                    return new IndependentCondenserFlash(own.phase(), own.vaporFraction(), own.liquidComposition(), own.vaporComposition(), true);
                }
                liquid = normalized(own.liquidComposition());
                vapor = normalized(own.vaporComposition());
                if (liquid == null || vapor == null) return IndependentCondenserFlash.unavailable(overall.length);
                continue;
            }
            double[] kValues = new double[overall.length];
            for (int component = 0; component < kValues.length; component++) {
                kValues[component] = DeterministicMath.exp(liquidFugacity.logFugacityCoefficient(component)
                        - vaporFugacity.logFugacityCoefficient(component)) / vaporScale;
                if (!Double.isFinite(kValues[component]) || kValues[component] <= 0.0) {
                    return IndependentCondenserFlash.unavailable(overall.length);
                }
            }
            double fAtZero = rachfordRice(overall, kValues, 0.0);
            double fAtOne = rachfordRice(overall, kValues, 1.0);
            if (!Double.isFinite(fAtZero) || !Double.isFinite(fAtOne)) {
                return IndependentCondenserFlash.unavailable(overall.length);
            }
            if (fAtZero <= 0.0) return new IndependentCondenserFlash(V3FeedPhase.LIQUID, 0.0, liquid, new double[0], true);
            if (fAtOne >= 0.0) return new IndependentCondenserFlash(V3FeedPhase.VAPOR, 1.0, new double[0], vapor, true);
            double lower = 0.0;
            double upper = 1.0;
            for (int bisection = 0; bisection < 80; bisection++) {
                double middle = (lower + upper) * 0.5;
                if (rachfordRice(overall, kValues, middle) > 0.0) lower = middle;
                else upper = middle;
            }
            double vaporFraction = (lower + upper) * 0.5;
            double[] nextLiquid = new double[overall.length];
            double[] nextVapor = new double[overall.length];
            for (int component = 0; component < overall.length; component++) {
                nextLiquid[component] = overall[component] / (1.0 + vaporFraction * (kValues[component] - 1.0));
                nextVapor[component] = kValues[component] * nextLiquid[component];
            }
            // Full substitution can oscillate for a heavy hydrocarbon mixture diluted by a large
            // fixed water vapor fraction. Damping remains independent of the MESH residual while
            // converging the same full-pressure scaled-K fixed point.
            nextLiquid = normalized(blend(liquid, nextLiquid, 0.35));
            nextVapor = normalized(blend(vapor, nextVapor, 0.35));
            if (nextLiquid == null || nextVapor == null) return IndependentCondenserFlash.unavailable(overall.length);
            double change = 0.0;
            for (int component = 0; component < overall.length; component++) {
                // A component below the published phase-split tolerance cannot affect the
                // independent outlet check, but its normalized trace composition can oscillate.
                if (overall[component] <= CONDENSER_PHASE_SPLIT_LIMIT) continue;
                change = Math.max(change, Math.abs(nextLiquid[component] - liquid[component]));
                change = Math.max(change, Math.abs(nextVapor[component] - vapor[component]));
            }
            liquid = nextLiquid;
            vapor = nextVapor;
            if (change <= CONDENSER_PHASE_SPLIT_LIMIT) {
                return new IndependentCondenserFlash(V3FeedPhase.TWO_PHASE, vaporFraction, liquid, vapor, true);
            }
        }
        return IndependentCondenserFlash.unavailable(overall.length);
    }

    /** Solves the water-limited alternative, in which every mole of fed steam leaves with the overhead vapor. */
    private IndependentCondenserFlash waterLimitedFlash(
            V3DryMeshState state, double[] overall, double[] liquidGuess, double[] vaporGuess,
            double arrivingWater, double totalHydrocarbon, double saturationLimit,
            IndependentCondenserFlash saturated, V3ThermoWorkspace workspace) {
        int condenser = problem.topology().condenserNode();
        double beta = hydrocarbonVaporTotal(state, condenser) / totalHydrocarbon;
        if (!Double.isFinite(beta) || beta <= 0.0) beta = 0.05;
        double waterMoleFraction = arrivingWater / (arrivingWater + beta * totalHydrocarbon);
        if (waterMoleFraction >= saturationLimit && saturated != null) return saturated;
        for (int iteration = 0; iteration < 64; iteration++) {
            IndependentCondenserFlash flash = flashAtWaterMoleFraction(
                    state, overall, liquidGuess, vaporGuess, waterMoleFraction, workspace);
            if (!flash.converged()) return flash;
            beta = phaseFraction(flash);
            if (beta <= 1.0e-12) return flash;
            double nextWaterFraction = arrivingWater / (arrivingWater + beta * totalHydrocarbon);
            if (nextWaterFraction >= saturationLimit && saturated != null) return saturated;
            if (Math.abs(nextWaterFraction - waterMoleFraction) <= 1.0e-11) return flash;
            waterMoleFraction = 0.5 * (waterMoleFraction + nextWaterFraction);
        }
        return IndependentCondenserFlash.unavailable(overall.length);
    }

    private static double phaseFraction(IndependentCondenserFlash flash) {
        return switch (flash.phase()) {
            case LIQUID -> 0.0;
            case TWO_PHASE -> flash.vaporFraction();
            case VAPOR -> 1.0;
        };
    }

    private static double rachfordRice(double[] overall, double[] kValues, double vaporFraction) {
        double value = 0.0;
        for (int component = 0; component < overall.length; component++) {
            double shift = kValues[component] - 1.0;
            value += overall[component] * shift / (1.0 + vaporFraction * shift);
        }
        return value;
    }

    private static double[] normalized(double[] values) {
        double total = 0.0;
        for (double value : values) total += value;
        if (!Double.isFinite(total) || total <= 0.0) return null;
        double[] normalized = new double[values.length];
        for (int index = 0; index < values.length; index++) normalized[index] = values[index] / total;
        return normalized;
    }

    private static double[] blend(double[] current, double[] target, double fraction) {
        double[] result = new double[current.length];
        for (int index = 0; index < result.length; index++) {
            result[index] = current[index] + fraction * (target[index] - current[index]);
        }
        return result;
    }

    private static double independentWaterSlipCoefficient(V3ColumnProblem problem) {
        int condenser = problem.topology().condenserNode();
        double temperature = condenserTemperatureKelvin(problem);
        double waterFraction = V3WaterProperties.saturationPressurePascal(temperature)
                / problem.nodePressurePascal(condenser);
        return waterFraction / (1.0 - waterFraction);
    }

    private static double condenserTemperatureKelvin(V3ColumnProblem problem) {
        return problem.input().specifications().stream()
                .filter(V3ColumnSpecification.CondenserOutletTemperature.class::isInstance)
                .map(V3ColumnSpecification.CondenserOutletTemperature.class::cast).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "V3 acceptance audit requires a condenser-temperature specification")).kelvin();
    }

    private double authoredWaterAtCondenser() {
        return authoredWaterAtCondenser(problem);
    }

    /**
     * The water that reaches the drum, from the authored input: the steam, and the free water returned with the
     * reflux, which comes back up through tray one.
     */
    private static double authoredWaterAtCondenser(V3ColumnProblem problem) {
        double steam = authoredSteam(problem);
        return returnsRefluxFreeWater(problem) ? steam + problem.input().refluxFreeWaterMolPerSecond() : steam;
    }

    private static double authoredSteam(V3ColumnProblem problem) {
        return problem.input().steamFeeds().stream().mapToDouble(V3SteamFeedSpec::molarFlowMolPerSecond).sum();
    }

    private static boolean returnsRefluxFreeWater(V3ColumnProblem problem) {
        return problem.input().refluxFreeWaterMolPerSecond() > 0.0;
    }

    /** The returned free water's enthalpy rate from the input and the drum's state, without the problem's helper. */
    private static double independentRefluxFreeWaterWatts(V3ColumnProblem problem, V3DryMeshState state) {
        int condenser = problem.topology().condenserNode();
        return problem.input().refluxFreeWaterMolPerSecond() * V3WaterProperties.liquidMolarEnthalpy(
                state.temperatureKelvin(condenser), problem.nodePressurePascal(condenser));
    }

    private static double hydrocarbonVaporTotal(V3DryMeshState state, int node) {
        double total = 0.0;
        for (int component = 0; component < state.componentCount(); component++) total += state.vaporFlow(node, component);
        return total;
    }

    private static double hydrocarbonTotal(V3DryMeshState state, int node) {
        double total = 0.0;
        for (int component = 0; component < state.componentCount(); component++) {
            total += state.liquidFlow(node, component) + state.vaporFlow(node, component);
        }
        return total;
    }

    private static double relativeDifference(double left, double right) {
        return Math.abs(left - right) / Math.max(1.0, Math.max(Math.abs(left), Math.abs(right)));
    }

    private record IndependentWaterSplit(
            double vaporFlowMolPerSecond, double freeWaterFlowMolPerSecond, double refluxFreeWaterMolPerSecond) {
        IndependentWaterSplit(double vaporFlowMolPerSecond, double freeWaterFlowMolPerSecond) {
            this(vaporFlowMolPerSecond, freeWaterFlowMolPerSecond, 0.0);
        }
    }

    private record IndependentCondenserFlash(
            V3FeedPhase phase, double vaporFraction, double[] liquidComposition, double[] vaporComposition, boolean converged) {
        private static IndependentCondenserFlash unavailable(int componentCount) {
            return new IndependentCondenserFlash(V3FeedPhase.LIQUID, 0.0, new double[componentCount],
                    new double[componentCount], false);
        }
    }

    private static V3AcceptanceAudit.Check maximumFamily(
            V3MeshResidual residual, V3DegreeOfFreedomLedger.EquationFamily family, V3AuditFamily auditFamily, double limit) {
        double maximum = 0.0;
        boolean found = false;
        for (int row = 0; row < residual.size(); row++) {
            if (residual.equation(row).family() != family) continue;
            found = true;
            maximum = Math.max(maximum, Math.abs(residual.scaledValue(row)));
        }
        if (!found) return V3AcceptanceAudit.Check.fail(auditFamily, 1.0, limit, "required dry acceptance family is absent");
        return maximum <= limit ? V3AcceptanceAudit.Check.pass(auditFamily, maximum, limit, "fresh residual recomputation")
                : V3AcceptanceAudit.Check.fail(auditFamily, maximum, limit, "fresh residual recomputation exceeded its limit");
    }
}
