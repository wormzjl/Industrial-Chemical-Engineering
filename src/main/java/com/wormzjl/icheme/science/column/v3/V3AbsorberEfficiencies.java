package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.aqueous.AqueousPlan;
import com.wormzjl.icheme.science.aqueous.AqueousRecords;
import com.wormzjl.icheme.science.column.v3.thermo.V3AqueousProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import com.wormzjl.icheme.science.masstransfer.TrayRateLaw;
import com.wormzjl.icheme.science.material.DiluteVaporViscosity;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.IntStream;

/**
 * The tray efficiencies of the gases that water trays take up or give off as ions (plan D6 of batch
 * 2026-12-25-amine-absorption; for any water since S54): {@link TrayRateLaw} on every tray of a profile. An absorber's solves are here, a
 * boiled column's in {@link V3RatedTrays}. They are inputs of a solve, never its unknowns:
 * {@link #solve} takes them from the seed, solves, takes them from that profile and solves again until the treated gas stands. A
 * running column brings those of its last profile ({@link Solved#implied}) and solves until its trays stand on their own ({@link #solveOn}); both run
 * through {@link V3AbsorberRun}.
 *
 * <p>A request that states its foaming ({@link V3Foaming}) rides on the same solves: each takes the oil that condenses on its
 * trays and the solvent its gas carries over from the profile before ({@link V3FoamingProfile}). The rate law reads the clean
 * tray's clear liquid.</p>
 *
 * <p>What the law asks and where it is from: areas, weir and clear liquid from the column's {@link V3TrayHydraulics} at its
 * diameter; flows, loadings and partial pressures from the profile; the liquid's density and its molecular amine from the
 * column's property model; the gas's density from the model's own vapour. The column has no gas viscosity: it is the network's
 * ({@link DiluteVaporViscosity}) on the same package. The diffusion volume of the gas is Fuller's, by moles
 * ({@link MaterialCatalog.FluidData.DiffusionVolumes}).</p>
 */
final class V3AbsorberEfficiencies {
    private static final double GAS_CONSTANT = 8.314462618;
    /** A first solve ends when neither acid gas in the treated gas moves by this share between two passes, or after so many. */
    static final double SETTLED = 0.05;
    static final int MAXIMUM_PASSES = 5;
    /**
     * A running column's solve stands on its efficiencies where none is this far from the one its own profile implies. Over
     * 756 steps of the solvent or the gas (47 to 145 bar without and 5 to 70 bar with carbon dioxide, three amines, 6 to 20 trays) one 0.0075 off
     * left the treated gas's acid gas up to 5 % from its end, and one 0.005 off up to 2.7 %.
     */
    static final double SETTLED_EFFICIENCY = 0.005;
    /**
     * With foaming a first solve also ends only when no tray's system factor moves by the first, and the carried solvent moves by
     * less than {@link #SETTLED} of itself or by less than the second of the treated gas's mass.
     */
    static final double SETTLED_FACTOR = 0.01, SETTLED_CARRIED = 1.0e-4;

    private V3AbsorberEfficiencies() {}

    /**
     * A solved absorber: its request holds the efficiencies it was solved with, {@code implied} are those of its own profile,
     * {@code passes} the solves it took and {@code moved} the share by which the last one moved the treated gas's acid gas (the
     * larger of the two; NaN where no profile stood before). {@code foaming} is what the profile implies of the request's foaming,
     * null for one without: a running column brings it to its next solve with {@code implied}. {@code settled} is false where another
     * solve of the same request would move the result.
     */
    record Solved(V3ColumnOutcome.Success success, V3NeuralSeed profile, V3TrayEfficiencies implied, int passes, double moved, V3Foaming foaming, boolean settled) {
        /** This as the last word on its request: what another solve would bring is not to be had. */
        private Solved standing(String notice) {
            return new Solved(success.withNotice(notice), profile, implied, passes, moved, foaming, true);
        }

        V3TrayEfficiencies used() {
            return profile.input().trayEfficiencies();
        }
    }

    /** An accepted state of a column on water trays with a diameter, at the pressures its own traffic marches: all its readings take these. */
    record Profile(V3ColumnProblem problem, V3DryMeshState state, V3AqueousProperties thermo, V3TrayHydraulics hydraulics,
            V3TrayHydraulics.Tray[] traffic, double[] pressures) {
        /** @throws IllegalArgumentException when the profile is of no column on water trays with a diameter */
        static Profile of(V3NeuralSeed seed) {
            if (refusal(seed.input()) != null) throw new IllegalArgumentException(refusal(seed.input()));
            V3ColumnProblem problem = V3ColumnProblemResolver.resolve(seed.input(), seed.branch());
            return of(problem, seed.stateFor(problem), (V3AqueousProperties) V3ColumnProperties.of(seed.input()));
        }

        private static Profile of(V3ColumnProblem problem, V3DryMeshState state, V3AqueousProperties thermo) {
            V3TrayHydraulics hydraulics = V3TrayHydraulics.ofDiameter(problem.input().columnDiameterMetres());
            V3TrayHydraulics.Tray[] traffic = V3TrayHydraulics.traffic(problem, state, thermo);
            return new Profile(problem, state, thermo, hydraulics, traffic, hydraulics.march(problem, traffic));
        }
    }

    /**
     * Solves {@code input}, which has no efficiencies, from those of its seed, each pass on the efficiencies of the one before,
     * until the treated gas's carbon dioxide and hydrogen sulfide each move by less than {@link #SETTLED} and, with foaming, no
     * tray's system factor moves by {@link #SETTLED_FACTOR} and the carried solvent stands ({@link #SETTLED_CARRIED}). If the last of
     * {@link #MAXIMUM_PASSES} still moves more, its result stands with a notice that names the figure; so does an accepted pass
     * whose profile the rate law refuses, on the efficiencies it was solved with, and one after which a pass fails. A tray whose
     * condensing oil the cubic does not split off counts none, with a notice. All passes read one catalog.
     *
     * <p>Every refusal is a typed failure: a request that is no absorber on water trays with a diameter, one that has efficiencies (it is
     * solved by the calculator, once), one the admission refuses, a seed that gives no efficiencies, and a first pass that fails.</p>
     */
    static V3ColumnOutcome solve(V3ColumnInput input, V3SolveControl control, AtomicReference<Solved> solved) {
        return solve(input, control, solved, V3AbsorberEfficiencies::of, V3AqueousProperties::oilFromGas);
    }

    /** {@link #solve(V3ColumnInput, V3SolveControl, AtomicReference)} on the caller's readings of an accepted profile. */
    static V3ColumnOutcome solve(V3ColumnInput input, V3SolveControl control, AtomicReference<Solved> solved,
            Function<Profile, V3TrayEfficiencies> implied, V3FoamingProfile.OilSplit split) {
        return MaterialRuntime.pinned(input.packageId(), () -> solveInCatalog(input, control, solved, implied, split, null, null, MAXIMUM_PASSES));
    }

    /**
     * Solves {@code input}, which has no efficiencies, from those that the accepted profile {@code last} of a like request
     * implies; the foaming of {@code input} holds that profile's condensing oil and carry-over. It starts warm from the profile and goes on, each
     * pass on the efficiencies of the one before, until it is settled or {@link #MAXIMUM_PASSES} are taken: the first pass alone still has the trays
     * of the state before, and read 23 % off after an outage (batch 2026-12-25-amine-absorption). A small drift takes one. An unsettled
     * answer is no fault here and gets no notice: {@link Solved#settled} says it. The change of the treated gas is in the first pass also that of the request
     * and says nothing of the answer, so it is settled where the efficiencies it took are those its profile implies ({@link #SETTLED_EFFICIENCY}) and its
     * foaming stands; one whose profile the rate law refuses is not.
     */
    static V3ColumnOutcome solveOn(V3ColumnInput input, V3NeuralSeed last, V3TrayEfficiencies efficiencies, V3SolveControl control, AtomicReference<Solved> solved) {
        return solveOn(input, last, efficiencies, control, solved, V3AbsorberEfficiencies::of, MAXIMUM_PASSES);
    }

    /** {@link #solveOn(V3ColumnInput, V3NeuralSeed, V3TrayEfficiencies, V3SolveControl, AtomicReference)} on the caller's reading of the accepted profile, in {@code most} passes at the most. */
    static V3ColumnOutcome solveOn(V3ColumnInput input, V3NeuralSeed last, V3TrayEfficiencies efficiencies, V3SolveControl control, AtomicReference<Solved> solved,
            Function<Profile, V3TrayEfficiencies> implied, int most) {
        return MaterialRuntime.pinned(input.packageId(), () -> solveInCatalog(input, control, solved, implied, V3AqueousProperties::oilFromGas,
                last, efficiencies, most));
    }

    private static V3ColumnOutcome solveInCatalog(V3ColumnInput input, V3SolveControl control, AtomicReference<Solved> solved,
            Function<Profile, V3TrayEfficiencies> implied, V3FoamingProfile.OilSplit split, V3NeuralSeed start, V3TrayEfficiencies taken, int most) {
        String refusal = !input.absorber() ? "V3 first solve is for an absorber" : refusal(input) != null ? refusal(input)
                : input.trayEfficiencies() != null ? "V3 first solve finds the tray efficiencies: a request that has them is solved once, by the calculator" : null;
        if (refusal != null) return V3SolveReport.terminalFailure(V3SolverFailureCode.INVALID_INPUT, refusal, "input", List.of());
        var admission = V3Admission.requestOnlyAdmission(input, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO);
        if (admission.typed()) return admission.failure();
        V3TrayEfficiencies efficiencies = taken;
        try {
            if (efficiencies == null) efficiencies = ofTheSeed(input);
        } catch (InitializationFailure | V3ThermoException | IllegalArgumentException refused) {
            return V3SolveReport.terminalFailure(V3SolverFailureCode.INITIALIZATION_FAILURE,
                    "The seed gives no tray efficiencies: " + V3SolveReport.boundedSummary(refused.getMessage()), "initialization", List.of());
        }
        V3Foaming foaming = input.foaming();
        V3NeuralSeed profile = start;
        Solved last = null;
        String unsplit = null;
        for (int pass = 1; ; pass++) {
            V3ColumnOutcome outcome = V3ColumnCalculator.calculateWithStrategy(
                    input.copy().trayEfficiencies(efficiencies).foaming(foaming).build(), control,
                    V3SolveStrategy.DRIFT_SPEC, profile, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO);
            if (outcome instanceof V3ColumnOutcome.Failure failure && last != null) {
                solved.set(last.standing(String.format(Locale.ROOT, "Warning: solve %d, on what the profile of solve %d implies, failed (%s). "
                        + "This is solve %d, on the tray efficiencies, foaming and carried solvent it took", pass, pass - 1, failure.code(), pass - 1)));
                return solved.get().success();
            }
            if (!(outcome instanceof V3ColumnOutcome.Success success)) return outcome;
            V3NeuralSeed before = profile;
            profile = success.result().warmSeed().orElseThrow();
            double moved = before == null ? Double.NaN : moved(before, profile), derated = 0.0, carried = 0.0, apart = 0.0;
            if (unsplit != null) success = success.withNotice(unsplit);
            try {
                Profile reading = Profile.of(profile);
                V3TrayEfficiencies own = implied.apply(reading);
                if (foaming != null) {
                    V3FoamingProfile next = V3FoamingProfile.of(reading, split);
                    derated = derated(input, foaming, next.foaming());
                    carried = carriedMoved(reading, foaming.carriedOverMolPerSecond(), next.foaming().carriedOverMolPerSecond());
                    foaming = next.foaming();
                    if (unsplit == null && next.unsplit() != null) success = success.withNotice(next.unsplit());
                    unsplit = next.unsplit();
                }
                if (start != null) apart = apart(efficiencies, own);
                efficiencies = own;
            } catch (V3ThermoException | IllegalArgumentException refused) {
                success = success.withNotice("Warning: the tray efficiencies stand as this solve took them, since its profile gives none: "
                        + V3SolveReport.boundedSummary(refused.getMessage()));
                solved.set(new Solved(success, profile, efficiencies, pass, moved, foaming, start == null));
                return success;
            }
            boolean settled = (start == null ? moved < SETTLED : apart < SETTLED_EFFICIENCY) && derated < SETTLED_FACTOR && carried < SETTLED;
            last = new Solved(success, profile, efficiencies, pass, moved, foaming, settled);
            if (!settled && pass < most) continue;
            if (start != null) {
                solved.set(last);
                return success;
            }
            if (!(moved < SETTLED)) success = success.withNotice(String.format(Locale.ROOT, "Warning: the tray efficiencies have not settled: "
                    + "the last of %d solves still moved the treated gas's acid gas by %.0f %%", pass, 100.0 * moved));
            else if (!settled) success = success.withNotice(String.format(Locale.ROOT, "Warning: the foaming has not settled: "
                    + "the last of %d solves still moves a tray's system factor by %.2f and the solvent carried over by %.0f %%", pass, derated, 100.0 * carried));
            solved.set(new Solved(success, profile, efficiencies, pass, moved, foaming, settled));
            return success;
        }
    }

    /** The change of the carried solvent, by its own size; 0 where it is under {@link #SETTLED_CARRIED} of the treated gas's mass. */
    private static double carriedMoved(Profile profile, double before, double after) {
        double moved = Math.abs(after - before);
        V3TrayHydraulics.Tray top = profile.traffic()[1];
        double kilograms = moved * top.liquidMassFlowKgPerSecond() / V3SideDrawSpec.liquidTotal(profile.state(), 1);
        return kilograms < SETTLED_CARRIED * top.vaporMassFlowKgPerSecond() ? 0.0 : moved / Math.max(before, after);
    }

    /** The largest change of a tray's system factor between two readings of one request's foaming. */
    private static double derated(V3ColumnInput input, V3Foaming before, V3Foaming after) {
        double moved = 0.0;
        for (int tray = 1; tray <= input.stageCount(); tray++) {
            moved = Math.max(moved, Math.abs(after.systemFactor(tray) - before.systemFactor(tray)));
        }
        return moved;
    }

    /** The largest difference of an efficiency between two sets of one column. */
    static double apart(V3TrayEfficiencies taken, V3TrayEfficiencies implied) {
        double apart = 0.0;
        for (int tray = 1; tray <= taken.trays().size(); tray++) {
            for (int gas = 0; gas < taken.componentIds().size(); gas++) apart = Math.max(apart, Math.abs(taken.at(tray, gas) - implied.at(tray, gas)));
        }
        return apart;
    }

    private static V3TrayEfficiencies ofTheSeed(V3ColumnInput input) {
        V3ColumnProperties thermo = V3ColumnProperties.of(input);
        V3ColumnProblem problem = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.VAPOR_ONLY);
        return of(Profile.of(problem, V3AbsorberRoute.seed(problem, thermo), (V3AqueousProperties) thermo));
    }

    /** The largest relative change of an acid gas in the treated gas between two profiles; one that appears or goes has moved by all of it. */
    private static double moved(V3NeuralSeed before, V3NeuralSeed after) {
        List<String> axis = after.input().componentBasis().componentIds();
        AqueousPlan plan = MaterialRuntime.current().aqueousPlan(axis);
        double[] from = before.vapor()[0], to = after.vapor()[0];
        double moved = 0.0;
        for (int c = 0; c < axis.size(); c++) {
            if (plan.masterOf(axis.get(c)) >= 0 && plan.absorption(plan.masterOf(axis.get(c))) != null && from[c] != to[c]) moved = Math.max(moved, from[c] > 0.0 ? Math.abs(to[c] / from[c] - 1.0) : 1.0);
        }
        return moved;
    }

    /**
     * The efficiencies that an accepted profile of a column on water trays implies: what a running column brings to its next cycle.
     *
     * @throws IllegalArgumentException when the profile is of no column on water trays with a diameter, or the rate law refuses a tray
     */
    static V3TrayEfficiencies of(V3NeuralSeed profile) {
        return of(Profile.of(profile));
    }

    static V3TrayEfficiencies of(Profile profile) {
        V3ColumnProblem problem = profile.problem();
        V3DryMeshState state = profile.state();
        V3AqueousProperties model = profile.thermo();
        V3TrayHydraulics hydraulics = profile.hydraulics();
        V3TrayHydraulics.Tray[] traffic = profile.traffic();
        double[] pressures = profile.pressures();
        List<String> axis = problem.input().componentBasis().componentIds(), gases = new ArrayList<>();
        int water = axis.indexOf("Water");
        int[] amines = rated(axis);
        AqueousPlan plan = MaterialRuntime.current().aqueousPlan(axis);
        // Every gas the water takes up: those that react at a rate, those that do at once, and those the gas film alone holds back.
        for (int kind = 0; kind < 3; kind++) for (String id : axis) {
            int m = plan.masterOf(id);
            if (m < 0 || plan.stays(m)) continue;
            var by = plan.absorption(m);
            if (kind == (by == null ? 2 : by.atOnce() ? 1 : 0)) gases.add(id);
        }
        int count = gases.size();
        int[] places = gases.stream().mapToInt(axis::indexOf).toArray(), masters = gases.stream().mapToInt(plan::masterOf).toArray();
        double[] amineMasses = Arrays.stream(amines).mapToDouble(model::componentMolecularWeightKgPerMol).toArray();
        double waterMass = model.componentMolecularWeightKgPerMol(water);
        Gas gas = new Gas(problem.input(), model);
        V3ThermoWorkspace workspace = model.newWorkspace();
        TrayRateLaw.Tray tray = new TrayRateLaw.Tray();
        TrayRateLaw.State law = new TrayRateLaw.State();
        tray.amines = Arrays.stream(amines).mapToObj(c -> plan.rate(plan.masterOf(axis.get(c)))).toArray(AqueousRecords.Rate[]::new);
        tray.massFraction = new double[amines.length];
        tray.free = new double[amines.length];
        tray.protonated = new double[amines.length];
        tray.gases = Arrays.stream(masters).mapToObj(plan::absorption).toArray(AqueousRecords.Absorption[]::new);
        tray.kilogramsPerMole = Arrays.stream(places).mapToDouble(model::componentMolecularWeightKgPerMol).toArray();
        tray.diffusionVolume = Arrays.stream(places).mapToDouble(c -> gas.volumes[c]).toArray();
        tray.partialPressure = new double[count];
        tray.henry = new double[count];
        tray.loading = new double[count];
        tray.molecule = new double[count];
        tray.ionised = new double[count];
        tray.bubblingArea = hydraulics.bubblingArea();
        tray.weirLength = hydraulics.weirLengthMetres();
        tray.weirHeight = V3TrayHydraulics.WEIR_HEIGHT_METRES;
        tray.freeArea = V3TrayHydraulics.HOLE_AREA_FRACTION;
        double[][] values = new double[problem.topology().trayCount()][gases.size()];
        double[] liquid = new double[axis.size()], vapor = new double[axis.size()];
        for (int node = 1; node <= values.length; node++) {
            for (int c = 0; c < state.componentCount(); c++) {
                liquid[problem.activeComponentBasis().publicIndex(c)] = state.liquidFlow(node, c);
                vapor[problem.activeComponentBasis().publicIndex(c)] = state.vaporFlow(node, c);
            }
            V3TrayHydraulics.Tray flows = traffic[node];
            double vaporMoles = flows.vaporMolarFlowMolPerSecond();
            tray.temperature = state.temperatureKelvin(node);
            tray.pressure = pressures[node];
            tray.clearLiquid = V3TrayHydraulics.clearLiquidMetres(hydraulics.terms(flows.on(Double.NaN), pressures[node]), flows);
            tray.liquidDensity = flows.liquidDensityKgPerCubicMetre();
            tray.liquidFlow = flows.liquidMassFlowKgPerSecond() / tray.liquidDensity;
            tray.gasFlow = vaporMoles * GAS_CONSTANT * tray.temperature / tray.pressure
                    * model.fugacity(tray.temperature, tray.pressure, vapor, Root.VAPOR, workspace).compressibilityFactor();
            tray.gasDensity = flows.vaporMassFlowKgPerSecond() / tray.gasFlow;
            tray.gasViscosity = gas.viscosity(tray.temperature, vapor);
            tray.gasMolarMass = flows.vaporMassFlowKgPerSecond() / vaporMoles;
            tray.gasDiffusionVolume = gas.diffusionVolume(vapor);
            double kilograms = 0.0, moles = 0.0;
            for (int a = 0; a < amines.length; a++) {
                kilograms += liquid[amines[a]] * amineMasses[a];
                moles += liquid[amines[a]];
            }
            kilograms += liquid[water] * waterMass;
            var forms = model.forms(tray.temperature, liquid, workspace);
            tray.hydroxide = forms.hydroxide() / tray.liquidFlow;
            for (int a = 0; a < amines.length; a++) {
                tray.massFraction[a] = liquid[amines[a]] * amineMasses[a] / kilograms;
                tray.free[a] = forms.molecule()[amines[a]] * liquid[amines[a]] / tray.liquidFlow;
                tray.protonated[a] = forms.protonated()[amines[a]] * liquid[amines[a]] / tray.liquidFlow;
            }
            for (int g = 0; g < count; g++) {
                int c = places[g];
                tray.partialPressure[g] = vapor[c] / vaporMoles * tray.pressure;
                if (tray.gases[g] == null) continue;
                double molecule = forms.molecule()[c];
                tray.henry[g] = plan.henry(masters[g], tray.temperature);
                // What the bases hold: the gas that stands as its molecule is the water's.
                tray.loading[g] = moles == 0.0 ? 0.0 : liquid[c] * (1.0 - molecule) / moles;
                tray.molecule[g] = molecule * liquid[c] / tray.liquidFlow;
                tray.ionised[g] = (1.0 - molecule) / molecule;
            }
            TrayRateLaw.solve(tray, law);
            for (int g = 0; g < count; g++) values[node - 1][g] = law.gas(g).efficiency;
        }
        return V3TrayEfficiencies.of(gases, values);
    }

    /** Why the law has nothing to work on in this request; null where it has. */
    private static String refusal(V3ColumnInput input) {
        return !served(input) || !input.usesTrayHydraulics() ? "V3 tray efficiencies need trays that hold water and a diameter" : null;
    }

    /** Whether the law reads the trays of {@code input}: water, whatever stands in it, and a gas that it takes up as an ion. An oil's trays are equilibrium trays. */
    static boolean served(V3ColumnInput input) {
        AqueousPlan plan = input.chemistry() == null ? null : MaterialRuntime.current().aqueousPlan(input.componentBasis().componentIds());
        return plan != null && input.componentBasis().componentIds().stream().anyMatch(id -> plan.masterOf(id) >= 0 && !plan.stays(plan.masterOf(id)));
    }

    /** The places on {@code axis} of the bases with rates. */
    private static int[] rated(List<String> axis) {
        AqueousPlan plan = MaterialRuntime.current().aqueousPlan(axis);
        return plan == null ? new int[0] : IntStream.range(0, axis.size()).filter(c -> plan.masterOf(axis.get(c)) >= 0 && plan.rate(plan.masterOf(axis.get(c))) != null).toArray();
    }

    /** The gas's viscosity and diffusion volume from its flows on the column's axis. */
    private static final class Gas {
        private final DiluteVaporViscosity viscosity;
        private final int[] place;
        private final double[] amounts, volumes;

        Gas(V3ColumnInput input, V3ColumnProperties model) {
            MaterialCatalog catalog = MaterialRuntime.current();
            viscosity = new DiluteVaporViscosity(catalog, input.packageId());
            List<String> axis = viscosity.axis(), held = input.componentBasis().componentIds();
            amounts = new double[axis.size()];
            place = held.stream().mapToInt(axis::indexOf).toArray();
            volumes = new double[held.size()];
            var diffusion = catalog.fluidData().diffusionVolumes();
            for (int c = 0; c < volumes.length; c++) volumes[c] = diffusion.of(held.get(c), catalog.idealGasElements(held.get(c)).orElse(null), model.componentMolecularWeightKgPerMol(c));
        }

        double viscosity(double kelvin, double[] vapor) {
            for (int c = 0; c < vapor.length; c++) amounts[place[c]] = vapor[c];
            return viscosity.of(kelvin, amounts);
        }

        double diffusionVolume(double[] vapor) {
            double total = 0.0, sum = 0.0;
            for (int c = 0; c < vapor.length; c++) {
                total += vapor[c];
                sum += vapor[c] * volumes[c];
            }
            return sum / total;
        }
    }
}
