package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.masstransfer.FoamingLaw;
import com.wormzjl.icheme.science.math.DeterministicMath;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Flow-dependent sieve-tray pressure drop, evaluated on an accepted MESH state.
 *
 * <p>The column's own solved traffic is the information source: the vapour and liquid leaving each tray are set
 * by the material and energy balances and barely move when the pressure profile changes, so one march followed by
 * at most one warm correction closes the hydraulic loop (see {@code TRAY_PRESSURE_METHOD_REVIEW}). Nothing here
 * touches the solver: the profile is resolved into the problem before a solve and frozen for its length.</p>
 *
 * <p>The model is a sieve tray: an orifice dry drop, the Bennett, Agrawal and Cook (1983) clear-liquid height, a
 * bubble-formation residual and the Fair flooding fraction in the Lygeros-Magoulas fit. Every geometric parameter
 * except the column diameter is a fixed tray preset; the diameter is the single authored input.</p>
 */
public final class V3TrayHydraulics {
    /** Identifies the correlation and its frozen tray preset in the digest of a hydraulics-bearing request. */
    public static final String CORRELATION_REVISION = "v3-sieve-tray-bennett-r1";

    /** Fraction of the column cross-section taken by one downcomer; two of them bound the bubbling area. */
    public static final double DOWNCOMER_AREA_FRACTION = 0.10;
    /** Perforated fraction of the bubbling area. */
    static final double HOLE_AREA_FRACTION = 0.10;
    static final double WEIR_HEIGHT_METRES = 0.05;
    /** Weir length as a fraction of the diameter, for a downcomer of the fraction above. */
    static final double WEIR_LENGTH_RATIO = 0.726;
    /** Liebson-type orifice coefficient for a 10 % perforated tray of thickness ratio about 0.4. */
    static final double ORIFICE_COEFFICIENT = 0.78;
    static final double HOLE_DIAMETER_METRES = 0.0127;
    static final double SURFACE_TENSION_NEWTON_PER_METRE = 0.02;
    static final double TRAY_SPACING_METRES = 0.6;

    private static final double GAS_CONSTANT_JOULE_PER_MOL_KELVIN = 8.314462618;
    private static final double STANDARD_GRAVITY = 9.80665;
    private static final double WATER_MOLECULAR_WEIGHT_KG_PER_MOL = 0.01801528;
    private static final double WATER_LIQUID_DENSITY_KG_PER_CUBIC_METRE = 1000.0;
    /** For a tray whose liquid vanished; it only keeps the correlation finite on an empty tray. */
    private static final double EMPTY_TRAY_LIQUID_DENSITY = 700.0;
    /** The per-tray fixed point contracts at about {@code dry drop / P}; the cap is a guard, never a budget. */
    private static final int MARCH_ITERATIONS = 50;
    private static final double MARCH_TOLERANCE_PASCAL = 1.0e-4;

    private final double diameterMetres;

    private V3TrayHydraulics(double diameterMetres) {
        this.diameterMetres = diameterMetres;
    }

    /**
     * Sieve-tray hydraulics for one authored column diameter.
     *
     * @throws IllegalArgumentException if the diameter is not finite and positive
     */
    public static V3TrayHydraulics ofDiameter(double diameterMetres) {
        if (!Double.isFinite(diameterMetres) || diameterMetres <= 0.0) {
            throw new IllegalArgumentException("V3 tray hydraulics require a finite positive column diameter");
        }
        return new V3TrayHydraulics(diameterMetres);
    }

    /** Total, bubbling and net areas, and the weir length, of the authored diameter. */
    double area() {
        return Math.PI * diameterMetres * diameterMetres / 4.0;
    }

    double bubblingArea() {
        return (1.0 - 2.0 * DOWNCOMER_AREA_FRACTION) * area();
    }

    double netArea() {
        return (1.0 - DOWNCOMER_AREA_FRACTION) * area();
    }

    double weirLengthMetres() {
        return WEIR_LENGTH_RATIO * diameterMetres;
    }

    /**
     * The traffic leaving one tray, in the units the correlation consumes.
     *
     * <p>Water is accounted exactly as the solver does: the vapour carries the authored steam fed at or below this
     * tray plus the free water that left the tray above, and the liquid carries this tray's own falling free water.
     * Water a carry-over tray one sends to the drum is in neither: it does not cross the weir, and its vapour
     * carries the rest of the steam.</p>
     *
     * <p>{@code systemFactor} derates a tray whose liquid foams ({@link V3Foaming}): NaN, that of the shorter constructor, is a
     * tray that is not asked whether it does.</p>
     */
    public record Tray(
            double vaporMolarFlowMolPerSecond,
            double vaporMassFlowKgPerSecond,
            double temperatureKelvin,
            double liquidMassFlowKgPerSecond,
            double liquidDensityKgPerCubicMetre,
            double freeWaterMolarFlowMolPerSecond,
            double systemFactor) {
        public Tray(double vaporMolarFlowMolPerSecond, double vaporMassFlowKgPerSecond, double temperatureKelvin,
                double liquidMassFlowKgPerSecond, double liquidDensityKgPerCubicMetre, double freeWaterMolarFlowMolPerSecond) {
            this(vaporMolarFlowMolPerSecond, vaporMassFlowKgPerSecond, temperatureKelvin, liquidMassFlowKgPerSecond,
                    liquidDensityKgPerCubicMetre, freeWaterMolarFlowMolPerSecond, Double.NaN);
        }

        /** This traffic on a tray of another system factor. */
        Tray on(double systemFactor) {
            return new Tray(vaporMolarFlowMolPerSecond, vaporMassFlowKgPerSecond, temperatureKelvin, liquidMassFlowKgPerSecond,
                    liquidDensityKgPerCubicMetre, freeWaterMolarFlowMolPerSecond, systemFactor);
        }
    }

    /** One tray's pressure-drop split and its fraction of the flooding limit: Fair's, times the system factor of a tray that has one. */
    public record Terms(double dryPascal, double liquidPascal, double residualPascal, double floodFraction) {
        public double totalPascal() {
            return dryPascal + liquidPascal + residualPascal;
        }
    }

    /**
     * Extracts the per-tray traffic of an accepted state.
     *
     * <p>Index {@code j} of the result is the traffic leaving tray {@code j}; the condenser and reboiler entries
     * are absent, because the N-1 tray intervals are the only places a tray pressure drop exists. The liquid's density is
     * the property model's own: the hydraulics have no component constants of their own.</p>
     */
    public static Tray[] traffic(V3ColumnProblem problem, V3DryMeshState state, V3ColumnProperties thermo) {
        Objects.requireNonNull(problem, "problem");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(thermo, "thermo");
        V3ColumnTopology topology = problem.topology();
        V3Foaming foaming = problem.input().foaming();
        Tray[] trays = new Tray[topology.nodeCount()];
        V3ThermoWorkspace workspace = thermo.newWorkspace();
        double[] liquidFlows = new double[problem.input().componentBasis().componentCount()];
        for (int tray = 1; tray <= topology.trayCount(); tray++) {
            double water = problem.waterVaporFlow(state, tray);
            double vaporMoles = 0.0;
            double vaporMass = 0.0;
            double liquidMass = 0.0;
            for (int component = 0; component < state.componentCount(); component++) {
                int publicComponent = problem.activeComponentBasis().publicIndex(component);
                double molecularWeight = thermo.componentMolecularWeightKgPerMol(publicComponent);
                double vapor = state.vaporFlow(tray, component);
                double liquid = state.liquidFlow(tray, component);
                vaporMoles += vapor;
                vaporMass += vapor * molecularWeight;
                liquidMass += liquid * molecularWeight;
                liquidFlows[publicComponent] = liquid;
            }
            trays[tray] = new Tray(
                    vaporMoles + water,
                    vaporMass + water * WATER_MOLECULAR_WEIGHT_KG_PER_MOL,
                    state.temperatureKelvin(tray),
                    liquidMass,
                    liquidMass > 0.0 ? thermo.liquidDensityKgPerCubicMetre(state.temperatureKelvin(tray), liquidFlows, workspace)
                            : EMPTY_TRAY_LIQUID_DENSITY,
                    problem.fallingFreeWaterMolPerSecond(state, tray),
                    foaming == null ? Double.NaN : foaming.systemFactor(problem.input().chemistry(), tray));
        }
        return trays;
    }

    /**
     * The most free water the vapour leaving a tray can lift to the tray above as entrained liquid, in mol/s.
     *
     * <p>Game-level form (E31): the vapour lifts at most its own mass of liquid at flood, and in proportion to its
     * flood fraction below it, so the limit is {@code f * G / M_water}. It is built only from the Fair flooding
     * fraction this tray already reports, whose Souders-Brown capacity is the vapour velocity that suspends a
     * droplet, and it falls to zero with the vapour load: a slow, oversized column cannot carry water over.</p>
     */
    public double entrainmentLimitMolPerSecond(Tray tray, double pressurePascal) {
        return terms(tray, pressurePascal).floodFraction() * tray.vaporMassFlowKgPerSecond()
                / WATER_MOLECULAR_WEIGHT_KG_PER_MOL;
    }

    /**
     * The carry-over warning: which tray, the water it sends to the drum, the limit its vapour can lift, and what to do.
     *
     * <p>Like flooding, it is never a typed failure (owner decision E31, 2026-11-05): the column is published.</p>
     */
    public String carryOverWarning(int trayNode, double carriedMolPerSecond, double limitMolPerSecond,
            double floodFraction) {
        return String.format(Locale.ROOT,
                "tray %d carries %.1f kmol/h of free water over to the condenser drum, above the %.1f kmol/h its "
                        + "vapor can lift at %.0f%% of flood in a %.1f m column; warm the top (less top cooling or a "
                        + "warmer condenser) or cut the stripping steam",
                trayNode + 1, carriedMolPerSecond * 3.6, limitMolPerSecond * 3.6, 100.0 * floodFraction,
                diameterMetres);
    }

    /**
     * The pressure-drop split of one tray at one pressure.
     *
     * <p>The dry term is an orifice drop on the ideal-gas vapour density, so it scales as {@code 1/P}: evaluating
     * it at the pressure being marched rather than at the solved state's pressure is what removes the dominant
     * feedback analytically. The clear-liquid height falls as the vapour load rises through the Bennett aeration
     * factor, which is why the total is far flatter than a squared-velocity model and the fixed point benign.</p>
     *
     * <p>On a tray with a system factor the fraction of flood is the clean one over it, and near flood the froth holds more
     * liquid ({@link FoamingLaw#liquidHead}).</p>
     */
    public Terms terms(Tray tray, double pressurePascal) {
        double liquidDensity = tray.liquidDensityKgPerCubicMetre();
        double liquidVolumeFlow = tray.liquidMassFlowKgPerSecond() / liquidDensity
                + tray.freeWaterMolarFlowMolPerSecond() * WATER_MOLECULAR_WEIGHT_KG_PER_MOL
                / WATER_LIQUID_DENSITY_KG_PER_CUBIC_METRE;
        boolean hasVapor = tray.vaporMolarFlowMolPerSecond() > 0.0;
        double vaporDensity = vaporDensity(tray, pressurePascal);
        double vaporVolumeFlow = hasVapor ? tray.vaporMassFlowKgPerSecond() / vaporDensity : 0.0;
        double densityDifference = Math.max(1.0, liquidDensity - vaporDensity);
        double bubblingVelocity = vaporVolumeFlow / bubblingArea();
        double capacityFactor = bubblingVelocity * Math.sqrt(vaporDensity / densityDifference);
        double aeration = DeterministicMath.exp(-12.55 * DeterministicMath.pow(capacityFactor, 0.91));
        double crestCoefficient = 0.501 + 0.438 * DeterministicMath.exp(-137.8 * WEIR_HEIGHT_METRES);
        double clearLiquidHeight = liquidVolumeFlow > 0.0 ? aeration * (WEIR_HEIGHT_METRES + crestCoefficient
                * DeterministicMath.pow(liquidVolumeFlow / (weirLengthMetres() * aeration), 2.0 / 3.0)) : 0.0;
        double holeVelocity = bubblingVelocity / HOLE_AREA_FRACTION;
        double dry = vaporDensity * holeVelocity * holeVelocity / (2.0 * ORIFICE_COEFFICIENT * ORIFICE_COEFFICIENT);
        double bubbleDiameter = 1.27 * DeterministicMath.cbrt(HOLE_DIAMETER_METRES * SURFACE_TENSION_NEWTON_PER_METRE
                / (STANDARD_GRAVITY * densityDifference));
        double residual = 6.0 * SURFACE_TENSION_NEWTON_PER_METRE / bubbleDiameter;
        double flowParameter = flowParameter(tray, pressurePascal);
        double capacityParameter = (0.0105 + 8.127e-4 * DeterministicMath.pow(TRAY_SPACING_METRES * 1000.0, 0.755)
                * DeterministicMath.exp(-1.463 * DeterministicMath.pow(flowParameter, 0.842)))
                * DeterministicMath.pow(SURFACE_TENSION_NEWTON_PER_METRE / 0.02, 0.2);
        double flood = (vaporVolumeFlow / netArea())
                / (capacityParameter * Math.sqrt(Math.max(1.0e-9, densityDifference / vaporDensity)));
        double liquid = liquidDensity * STANDARD_GRAVITY * clearLiquidHeight;
        if (!Double.isNaN(tray.systemFactor())) {
            flood /= tray.systemFactor();
            liquid *= FoamingLaw.liquidHead(flood);
        }
        return new Terms(dry, liquid, liquidVolumeFlow > 0.0 ? residual : 0.0, flood);
    }

    private static double vaporDensity(Tray tray, double pressurePascal) {
        return tray.vaporMolarFlowMolPerSecond() > 0.0
                ? tray.vaporMassFlowKgPerSecond() * pressurePascal
                        / (tray.vaporMolarFlowMolPerSecond() * GAS_CONSTANT_JOULE_PER_MOL_KELVIN
                                * tray.temperatureKelvin())
                : 1.0;
    }

    /** Fair's flow parameter of a tray, {@code (L/G) sqrt(rho_G/rho_L)}; 1 without vapour. */
    static double flowParameter(Tray tray, double pressurePascal) {
        return tray.vaporMassFlowKgPerSecond() > 0.0
                ? (tray.liquidMassFlowKgPerSecond()
                        + tray.freeWaterMolarFlowMolPerSecond() * WATER_MOLECULAR_WEIGHT_KG_PER_MOL)
                        / tray.vaporMassFlowKgPerSecond()
                        * Math.sqrt(vaporDensity(tray, pressurePascal) / tray.liquidDensityKgPerCubicMetre())
                : 1.0;
    }

    /** The clear liquid on a tray's bubbling area, m, that {@code terms} of a tray without a system factor takes its liquid drop from. */
    static double clearLiquidMetres(Terms terms, Tray tray) {
        return terms.liquidPascal() / (tray.liquidDensityKgPerCubicMetre() * STANDARD_GRAVITY);
    }

    /** The total pressure drop of one tray at one pressure. */
    public double dropPascal(Tray tray, double pressurePascal) {
        return terms(tray, pressurePascal).totalPascal();
    }

    /**
     * Marches the pressure-consistent profile down the column from the authored top pressure.
     *
     * <p>Each of the N-1 tray intervals is a scalar fixed point solved at its own lower-tray pressure. The
     * condenser shares the top tray's pressure and the sump shares the bottom tray's, exactly as the uniform
     * profile does, so the marched profile is interchangeable with the authored one everywhere downstream.</p>
     */
    public double[] march(V3ColumnProblem problem, Tray[] trays) {
        Objects.requireNonNull(problem, "problem");
        Objects.requireNonNull(trays, "trays");
        V3ColumnTopology topology = problem.topology();
        if (trays.length != topology.nodeCount()) {
            throw new IllegalArgumentException("V3 tray traffic does not match the resolved topology");
        }
        double top = problem.input().topPressurePascal();
        double[] pressures = new double[topology.nodeCount()];
        pressures[topology.condenserNode()] = top;
        pressures[1] = top;
        for (int tray = 2; tray <= topology.trayCount(); tray++) {
            double above = pressures[tray - 1];
            double pressure = above + dropPascal(trays[tray], above);
            for (int iteration = 0; iteration < MARCH_ITERATIONS; iteration++) {
                double next = above + dropPascal(trays[tray], pressure);
                boolean converged = Math.abs(next - pressure) < MARCH_TOLERANCE_PASCAL;
                pressure = next;
                if (converged) break;
            }
            pressures[tray] = pressure;
        }
        pressures[topology.reboilerNode()] = pressures[topology.trayCount()];
        return pressures;
    }

    /** Total drop across the N-1 tray intervals of a profile. */
    public static double totalDropPascal(V3ColumnTopology topology, double[] pressures) {
        return topology.trayCount() < 2 ? 0.0 : pressures[topology.trayCount()] - pressures[1];
    }

    /**
     * Relative disagreement between a profile in use and the profile its own traffic asks for.
     *
     * <p>Normalised on the marched total, so the authored 0 Pa nominal of the shipped presets reports a
     * mismatch of 1 rather than dividing by zero.</p>
     */
    public static double totalDropMismatch(V3ColumnTopology topology, double[] used, double[] marched) {
        double marchedDrop = totalDropPascal(topology, marched);
        if (!Double.isFinite(marchedDrop) || marchedDrop <= 0.0) return 0.0;
        return Math.abs(totalDropPascal(topology, used) - marchedDrop) / marchedDrop;
    }

    /** Whether a marched profile is finite, positive, ordered, and inside the property package's envelope. */
    public static boolean isAdmissible(V3ColumnTopology topology, double[] pressures, V3ColumnProperties thermo) {
        double previous = 0.0;
        for (double pressure : pressures) {
            if (!Double.isFinite(pressure) || pressure <= 0.0
                    || pressure < thermo.minimumPressurePascal() || pressure > thermo.maximumPressurePascal()) {
                return false;
            }
        }
        for (int tray = 1; tray <= topology.trayCount(); tray++) {
            if (pressures[tray] < previous) return false;
            previous = pressures[tray];
        }
        return true;
    }

    /** Halfway between two profiles; the fallback step of a correction that refused the full one. */
    public static double[] halfway(V3ColumnTopology topology, double[] from, double[] to) {
        double[] half = from.clone();
        for (int tray = 2; tray <= topology.trayCount(); tray++) {
            half[tray] = from[tray] + 0.5 * (to[tray] - from[tray]);
        }
        half[topology.reboilerNode()] = half[topology.trayCount()];
        return half;
    }

    /**
     * Summarises a hydraulic profile for publication and finds the tray closest to flooding.
     *
     * @param correctionApplied whether the published state was re-solved on this profile
     * @param residualMismatch the disagreement left between the published profile and this state's own march
     */
    public V3TrayHydraulicsSummary summarise(V3ColumnProblem problem, Tray[] trays, double[] pressures,
            boolean correctionApplied, double residualMismatch) {
        V3ColumnTopology topology = problem.topology();
        double worstFlood = 0.0;
        int worstTray = 1;
        Terms worstTerms = terms(trays[1], pressures[1]);
        worstFlood = worstTerms.floodFraction();
        for (int tray = 2; tray <= topology.trayCount(); tray++) {
            Terms candidate = terms(trays[tray], pressures[tray]);
            if (candidate.floodFraction() > worstFlood) {
                worstFlood = candidate.floodFraction();
                worstTray = tray;
                worstTerms = candidate;
            }
        }
        double total = totalDropPascal(topology, pressures);
        int intervals = Math.max(1, topology.trayCount() - 1);
        // The dry part of the total, over the same N-1 intervals the total spans (a running column scales it by the square
        // of its vapour's speed, batch 2026-11-10-column-failure-modes, W3.3); never more than the total.
        double dry = 0.0;
        for (int tray = 2; tray <= topology.trayCount(); tray++) dry += terms(trays[tray], pressures[tray]).dryPascal();
        return new V3TrayHydraulicsSummary(diameterMetres, total, total / intervals, worstFlood, worstTray,
                correctionApplied, residualMismatch, worstTerms.dryPascal(), worstTerms.liquidPascal(), Math.min(dry, total));
    }

    /**
     * What a request with foaming is told: the tray nearest to flood of those that the solvent brings above
     * {@link FoamingLaw#ONSET} of it, with what foams it, and whether the solve lacks a part of the foaming.
     */
    List<String> foamingNotices(V3ColumnInput input, Tray[] trays, double[] pressures) {
        V3Foaming foaming = input.foaming();
        if (foaming == null) return List.of();
        List<String> notices = new ArrayList<>();
        if (!input.foamingWorkedOut()) notices.add("foaming: the oil that condenses inside and the solvent carried over are not worked out in this solve");
        int worst = 0;
        double highest = FoamingLaw.ONSET;
        for (int tray = 1; tray <= input.stageCount(); tray++) {
            double flood = terms(trays[tray], pressures[tray]).floodFraction();
            if (!(trays[tray].systemFactor() < foaming.cleanFactor()) || !(flood > highest)) continue;
            highest = flood;
            worst = tray;
        }
        if (worst > 0) notices.add(String.format(Locale.ROOT, "foaming: tray %d is at %.0f%% of flood on a system factor of %.2f, %.2f when clean "
                + "(oil %.0f mg/kg, salts %.2f wt%%, degraded amine %.2f wt%%, solids %.0f mg/kg)", input.trayNumber(worst), 100.0 * highest,
                trays[worst].systemFactor(), foaming.cleanFactor(), foaming.oilOn(worst), foaming.salts(), foaming.degradedAmine(), foaming.solids()));
        return notices;
    }

    /**
     * The flooding warning: which tray, how far past the limit, what its drop is made of, why, and what to do.
     *
     * <p>Flooding is never a typed failure. The column is published and the operator is told the cause, because
     * the two remedies — a wider column, or less traffic — are both authored choices the calculator cannot make.
     * The dominant term names the cause: an orifice drop above the froth head is a vapour load the perforations
     * cannot pass, and a dominant weir-crest head is a liquid load the downcomer and weir cannot pass.</p>
     */
    public static String floodingWarning(V3TrayHydraulicsSummary summary) {
        return floodingWarning(summary, summary.maximumFloodTray() + 1, summary.vaporLimited());
    }

    /** The same of one request. The head of a foaming tray is its foam's too, so the load is judged on what it was without. */
    static String floodingWarning(V3TrayHydraulicsSummary summary, V3ColumnInput input) {
        double foam = input.foaming() == null ? 1.0 : FoamingLaw.liquidHead(summary.maximumFloodFraction());
        return floodingWarning(summary, input.trayNumber(summary.maximumFloodTray()),
                summary.worstTrayDryPascal() >= summary.worstTrayLiquidPascal() / foam);
    }

    private static String floodingWarning(V3TrayHydraulicsSummary summary, int tray, boolean vaporLimited) {
        return String.format(Locale.ROOT,
                "tray pressure drop is too high: tray %d is at %.0f%% of flood (drop %.2f kPa: dry %.2f, liquid %.2f kPa); "
                        + "the %s load is too high "
                        + "for a %.1f m column; widen the column, or cut feed, steam, reboiler duty or reflux",
                tray, 100.0 * summary.maximumFloodFraction(),
                (summary.worstTrayDryPascal() + summary.worstTrayLiquidPascal()) / 1000.0,
                summary.worstTrayDryPascal() / 1000.0, summary.worstTrayLiquidPascal() / 1000.0,
                vaporLimited ? "vapor" : "liquid", summary.columnDiameterMetres());
    }
}
