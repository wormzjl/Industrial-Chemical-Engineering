package com.wormzjl.icheme.science.column.v3;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import com.wormzjl.icheme.science.masstransfer.FoamingLaw;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** A foaming solvent in a column (package F1a of batch 2026-12-25-amine-absorption): the recycle gas on MDEA unless said. */
class V3FoamingTest {
    private static final V3Foaming CLEAN = solvent(0, 0, 0, 0), DIRTY = solvent(1000, 0.8, 0.5, 200);

    private static V3Foaming solvent(double oil, double salts, double degraded, double solids) {
        return new V3Foaming(oil, salts, degraded, solids, FoamingLaw.ABSORBER, true);
    }

    /** At 1.4 m the last tray is at 67 % of flood. The clean solvent's factor makes that 74 % and moves nothing else but 0.6 g/s carried over. */
    @Test
    void aCleanSolventOnlyReadsNearerToFlood() {
        var bare = solve(V3AbsorberTestInputs.recycleGas(0), 1.4, null);
        var clean = solve(V3AbsorberTestInputs.recycleGas(0), 1.4, CLEAN);
        assertTrue(bare.success().result().foaming().isEmpty());
        assertNull(bare.foaming());
        assertEquals(0.666, flood(bare), 0.005);
        assertEquals(flood(bare) / 0.90, flood(clean), 1e-4);
        assertEquals(bare.success().result().trayHydraulics().orElseThrow().totalPressureDropPascal(),
                clean.success().result().trayHydraulics().orElseThrow().totalPressureDropPascal(), 1);
        assertEquals(6.35e-4, clean.success().result().foaming().orElseThrow().carriedOver().massFlowKgPerSecond(), 0.3e-4);
        assertFalse(notices(clean).contains("foaming"));
        assertCloses(clean);
    }

    /** The same column on a dirty solvent floods: its trays hold more liquid, 1.5 % of the gas's mass is solvent, and the notices say why. */
    @Test
    void aDirtySolventFloodsIt() {
        var clean = solve(V3AbsorberTestInputs.recycleGas(0), 1.4, CLEAN);
        var dirty = solve(V3AbsorberTestInputs.recycleGas(0), 1.4, DIRTY);
        var foaming = dirty.success().result().foaming().orElseThrow();
        assertEquals(0.594, foaming.systemFactor(), 0.001);
        assertEquals(1.119, flood(dirty), 0.01);
        assertTrue(dirty.success().result().trayHydraulics().orElseThrow().totalPressureDropPascal()
                > 1.8 * clean.success().result().trayHydraulics().orElseThrow().totalPressureDropPascal());
        double carried = foaming.carriedOver().massFlowKgPerSecond();
        assertEquals(0.0148, carried / overhead(dirty).massFlowKgPerSecond(), 0.001);
        assertEquals(List.of("overhead_vapor", "bottoms_liquid"), dirty.success().result().streams().stream().map(V3ColumnStreamProperties::streamId).toList());
        assertTrue(notices(dirty).contains("tray pressure drop is too high: tray 10 is at 112% of flood"), () -> notices(dirty));
        assertTrue(notices(dirty).contains("foaming: tray 10 is at 112% of flood on a system factor of 0.59, 0.90 when clean (oil 1000 mg/kg"), () -> notices(dirty));
        assertCloses(dirty);
    }

    /**
     * Hexane in the gas at 60 °C and 50 bar condenses on the colder trays over it. It stays in the gas; its liquid, a fifth of its
     * mass, foams the solvent the more the colder the tray, and the last solve moved no tray's factor by 0.01.
     */
    @Test
    void oilThatCondensesInsideFoamsTheSolvent() {
        var hexane = solve(withOil("N-hexane", 20), 1.3, CLEAN);
        var loads = hexane.profile().input().foaming().condensingOil();
        assertEquals(10, loads.size());
        assertEquals(0, loads.getLast(), "none on the hottest tray");
        assertEquals(2288, loads.get(1), 40);
        assertEquals(loads.get(1), hexane.success().result().foaming().orElseThrow().oil(), 1e-9);
        for (int tray = 0; tray < 10; tray++) assertEquals(loads.get(tray), hexane.foaming().condensingOil().get(tray), 0.02 * 2288);
        int place = hexane.profile().input().componentBasis().componentIds().indexOf("N-hexane");
        double[] top = hexane.profile().vapor()[0];
        assertTrue(top[place] > 19.5, () -> "hexane in the treated gas " + top[place]);
        assertTrue(notices(hexane).contains("foaming: tray"), () -> notices(hexane));
        assertCloses(hexane);
        // Warmer solvent than the gas's dew point drops nothing.
        assertTrue(solve(withOil("N-hexane", 1), 1.3, CLEAN).foaming().condensingOil().stream().allMatch(load -> load == 0));
    }

    /**
     * Flue gas with 2 mol/s of a cut that boils at 432 K, on trays authored without a pressure drop. The trays drop 17 kPa, and the oil
     * condenses at the foot of the column at the pressure there, not at the top's 2 bar.
     */
    @Test
    void oilCondensesAtThePressureTheTraysMake() {
        var input = V3AbsorberTestInputs.flueGas();
        var axis = new ArrayList<>(input.componentBasis().componentIds());
        axis.add("crude_pc03");
        double[] gas = Arrays.copyOf(input.furtherFeeds().getFirst().flows(), axis.size());
        gas[axis.size() - 1] = 2;
        var solved = solve(V3AbsorberTestInputs.absorber(new V3ComponentBasis(axis), Arrays.copyOf(input.feedComponentMolarFlowsMolPerSecond(), axis.size()), 45, gas, 40,
                20, 2, 0, input.chemistry()), 1.3, CLEAN);
        var problem = solved.success().result().problem();
        double load = solved.foaming().condensingOil().getLast(), foot = problem.nodePressurePascal(20);
        assertTrue(foot > 2.12e5, "Pa at the foot " + foot);
        assertTrue(load > 50, "mg/kg " + load);
        assertEquals(load, footLoad(solved, foot), 0.1 * load);
        assertEquals(0, footLoad(solved, 2e5));
    }

    /** The oil's load on the last tray, a fifth of its mass per kg of solvent, from the cubic's split at this pressure. */
    private static double footLoad(V3AbsorberEfficiencies.Solved solved, double pascal) {
        var profile = V3AbsorberEfficiencies.Profile.of(solved.profile());
        double[] vapor = solved.profile().vapor()[20], liquid = solved.profile().liquid()[20];
        int oil = vapor.length - 1;
        double dropped = profile.thermo().oilFromGas(solved.profile().temperatures()[20], pascal, vapor, profile.thermo().newWorkspace())[oil];
        double solvent = 0;
        for (int c = 0; c < liquid.length; c++) solvent += liquid[c] * profile.thermo().componentMolecularWeightKgPerMol(c);
        return 1e6 * 0.2 * dropped * profile.thermo().componentMolecularWeightKgPerMol(oil) / solvent;
    }

    /** A tray whose gas the cubic does not split counts no oil and is named; the efficiencies are the profile's and the passes go on. */
    @Test
    void aFlashThatFailsCountsNoOil() {
        var whole = solve(withOil("N-hexane", 20), 1.3, CLEAN);
        var calls = new AtomicInteger();
        var solved = new AtomicReference<V3AbsorberEfficiencies.Solved>();
        // Every reading asks its trays from the top: the third fails.
        assertInstanceOf(V3ColumnOutcome.Success.class, V3AbsorberEfficiencies.solve(whole.profile().input().copy().trayEfficiencies(null).foaming(CLEAN).build(),
                V3SolveControl.UNBOUNDED, solved, V3AbsorberEfficiencies::of, (thermo, kelvin, pascal, vapor, workspace) -> {
                    if (calls.getAndIncrement() % 10 == 2) throw new V3ThermoException(V3ThermoException.Code.FLASH_NONCONVERGENCE, null, "no split");
                    return thermo.oilFromGas(kelvin, pascal, vapor, workspace);
                }));
        assertTrue(solved.get().passes() > 1);
        assertEquals(0, solved.get().foaming().condensingOil().get(2));
        assertEquals(whole.foaming().condensingOil().get(1), solved.get().foaming().condensingOil().get(1), 20);
        assertEquals(whole.implied().at(5, 0), solved.get().implied().at(5, 0), 0.01);
        assertTrue(notices(solved.get()).contains("Warning: the flash for the oil that condenses on tray 3 failed, and none is counted there: no split"), () -> notices(solved.get()));
        assertTrue(notices(solved.get()).contains("foaming: tray"), () -> notices(solved.get()));
    }

    /** Oil that comes and goes from one reading to the next: the fifth solve stands and says what still moves; both older warnings keep their place. */
    @Test
    void foamingThatDoesNotSettleSaysSo() {
        var calls = new AtomicInteger();
        var solved = new AtomicReference<V3AbsorberEfficiencies.Solved>();
        assertInstanceOf(V3ColumnOutcome.Success.class, V3AbsorberEfficiencies.solve(withOil("N-hexane", 20).copy().diameter(1.2).foaming(solvent(300, 0, 0, 0)).build(),
                V3SolveControl.UNBOUNDED, solved, V3AbsorberEfficiencies::of, (thermo, kelvin, pascal, vapor, workspace) -> {
                    double[] liquid = new double[vapor.length];
                    if (calls.getAndIncrement() / 10 % 2 == 1) liquid[vapor.length - 1] = 0.1 * vapor[vapor.length - 1];
                    return liquid;
                }));
        assertEquals(V3AbsorberEfficiencies.MAXIMUM_PASSES, solved.get().passes());
        assertTrue(notices(solved.get()).contains("Warning: the foaming has not settled: the last of 5 solves still moves a tray's system factor by 0."), () -> notices(solved.get()));
        assertTrue(notices(solved.get()).contains("tray pressure drop is too high") && notices(solved.get()).contains("foaming: tray"), () -> notices(solved.get()));
    }

    /** A request with its own efficiencies is solved once: its result says that no profile gave its condensing oil and carry-over. */
    @Test
    void whatWasNotWorkedOutIsNotNone() {
        var first = solve(V3AbsorberTestInputs.recycleGas(0), 1.4, DIRTY);
        assertTrue(first.success().result().foaming().orElseThrow().workedOut());
        assertEquals(1, first.success().result().foaming().orElseThrow().tray());
        for (var foaming : List.of(DIRTY, first.foaming())) {
            var once = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithAcceptedProfile(
                    first.profile().input().withFoaming(foaming), V3SolveControl.UNBOUNDED, seed -> { })).result();
            boolean brought = foaming != DIRTY;
            assertEquals(brought, once.foaming().orElseThrow().workedOut());
            assertEquals(brought, once.foaming().orElseThrow().carriedOver() != null);
            assertEquals(!brought, String.join("\n", once.acceptanceAudit().advisoryEvidence()).contains(
                    "Warning: foaming: the oil that condenses inside and the solvent carried over are not worked out in this solve"));
        }
    }

    /** A regenerator that floods by its foam alone and whose condenser idles says all three. Trays count from its condenser. */
    @Test
    void aRegeneratorsNoticesKeepTheirPlace() {
        var input = V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 373.15, 16, 3, 2e5, 7.5e6).copy().diameter(1.6)
                .specification(new V3ColumnSpecification.CondenserOutletTemperature(393.15)).foaming(new V3Foaming(3000, 1, 0, 0, FoamingLaw.REGENERATOR, true)).build();
        var result = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithAcceptedProfile(input, V3SolveControl.UNBOUNDED, seed -> { })).result();
        var bare = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithAcceptedProfile(input.withFoaming(null), V3SolveControl.UNBOUNDED, seed -> { })).result();
        String notices = String.join("\n", result.acceptanceAudit().advisoryEvidence());
        int tray = result.trayHydraulics().orElseThrow().maximumFloodTray() + 1;
        assertFalse(bare.trayHydraulics().orElseThrow().floods());
        assertTrue(notices.contains("tray pressure drop is too high: tray " + tray + " is at"), notices);
        assertTrue(notices.contains("foaming: tray " + tray + " is at"), notices);
        assertTrue(notices.contains("Warning: the condenser takes no duty at its set temperature"), notices);
        assertTrue(result.foaming().orElseThrow().workedOut());
        assertTrue(result.foaming().orElseThrow().tray() >= 2, "tray 1 is the condenser");
        // The froth's head raises the drop of its flooded trays, at a low pressure where it tells.
        assertTrue(result.trayHydraulics().orElseThrow().totalPressureDropPascal() > 1.1 * bare.trayHydraulics().orElseThrow().totalPressureDropPascal());
    }

    /** At 105 % of flood foam makes 0.35 kPa of liquid 0.82; the gas is still what the trays cannot pass. */
    @Test
    void aFoamingTrayIsJudgedOnItsCleanHead() {
        var input = V3AbsorberTestInputs.recycleGas(0).copy().diameter(1.4).build();
        var summary = new V3TrayHydraulicsSummary(1.4, 14_000, 1_500, 1.05, 10, false, 0, 600, 350 * FoamingLaw.liquidHead(1.05));
        assertFalse(summary.vaporLimited());
        assertTrue(V3TrayHydraulics.floodingWarning(summary, input.withFoaming(DIRTY)).contains("tray 10 is at 105% of flood (drop 1.42 kPa: dry 0.60, liquid 0.82 kPa); the vapor load"));
        assertTrue(V3TrayHydraulics.floodingWarning(summary, input).contains("the liquid load"));
    }

    /** A solve that ends on a carried draw names it, as it does a side draw. */
    @Test
    void aFailureNamesTheCarriedSolvent() {
        var solved = solve(V3AbsorberTestInputs.recycleGas(0), 1.4, DIRTY);
        var problem = V3ColumnProblemResolver.resolve(solved.profile().input(), solved.profile().branch());
        var state = solved.profile().stateFor(problem);
        assertTrue(V3SolveReport.sideDrawDiagnostic(problem, state, 10).startsWith("; solvent carried over on authored tray 1 requests "));
        assertEquals(problem.liquidWithdrawalFraction(state, 1), V3SolveReport.withdrawal(problem, state), 1e-15);
        assertTrue(V3SolveReport.withdrawal(problem, state) > 0);
    }

    /** Hydrocarbons from C5 and cuts weigh, aromatics whole; nothing the solvent or its gases are made of does. */
    @Test
    void whatCountsAsOil() {
        var components = List.of("Water", "Methyldiethanolamine", "MethyldiethanolamineCarbonDioxide", "Ethanol", "HydrogenSulfide", "Methane", "N-butane",
                "N-pentane", "Cyclohexane", "Benzene", "crude_pc02", "crude_pc05");
        assertEquals(List.of(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.2, 0.2, 1.0, 0.2, 1.0),
                Arrays.stream(V3FoamingProfile.weights(MaterialRuntime.current(), V3AmineTestInputs.PACKAGE_ID, components)).boxed().toList());
    }

    /** A regenerator takes the caller's oil alone and carries nothing out: its condenser returns it. A stripper of sour water is asked with its one factor. */
    @Test
    void aColumnWithACondenserKeepsItsSolvent() {
        var input = V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, 0.45, 0, 373.15, 16, 3, 2e5, 7.5e6).copy().diameter(2).build();
        var foaming = new V3Foaming(500, 0, 0, 0, FoamingLaw.REGENERATOR, true);
        var bare = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithAcceptedProfile(input, V3SolveControl.UNBOUNDED, seed -> {})).result();
        var foamed = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithAcceptedProfile(input.withFoaming(foaming), V3SolveControl.UNBOUNDED, seed -> {})).result();
        assertEquals(0.95 - 0.40 * FoamingLaw.foam(500, 0, 0, 0), foamed.foaming().orElseThrow().systemFactor(), 1e-12);
        assertNull(foamed.foaming().orElseThrow().carriedOver());
        assertTrue(foamed.trayHydraulics().orElseThrow().maximumFloodFraction() > 1.2 * bare.trayHydraulics().orElseThrow().maximumFloodFraction());
        assertEquals(0.60, new V3Foaming(0, 0, 0, 0, FoamingLaw.SOUR_WATER_STRIPPER, true).systemFactor(1));
        assertThrows(IllegalArgumentException.class, () -> input.withFoaming(foaming.with(List.of(), 1)));
    }

    /** The record is one solvent's, of a column with chemistry, and each of its numbers is part of the request's identity. */
    @Test
    void theRecordIsPartOfTheRequest() {
        var input = V3AbsorberTestInputs.recycleGas(0).copy().diameter(1.4).build();
        assertThrows(IllegalArgumentException.class, () -> V3AbsorberTestInputs.oil().withFoaming(CLEAN));
        assertThrows(IllegalArgumentException.class, () -> input.withFoaming(CLEAN.with(List.of(1.0), 0)));
        assertThrows(IllegalArgumentException.class, () -> solvent(-1, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> solvent(Double.NaN, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new V3Foaming(0, 0, 0, 0, 0.4, true));
        var loads = new ArrayList<Double>(java.util.Collections.nCopies(10, 0.0));
        loads.set(9, 100.0);
        var requests = new ArrayList<>(List.of(input, input.withFoaming(CLEAN), input.withFoaming(solvent(1, 0, 0, 0)), input.withFoaming(solvent(0, 1, 0, 0)),
                input.withFoaming(solvent(0, 0, 1, 0)), input.withFoaming(solvent(0, 0, 0, 1)), input.withFoaming(new V3Foaming(0, 0, 0, 0, 0.95, true)),
                input.withFoaming(new V3Foaming(0, 0, 0, 0, 0.90, false)), input.withFoaming(CLEAN.with(loads, 0)), input.withFoaming(CLEAN.with(List.of(), 1))));
        assertEquals(requests.size(), requests.stream().distinct().count());
        assertEquals(requests.size(), requests.stream().map(request -> V3InputDigest.of(V3ColumnProblemResolver.resolve(request, V3CondenserPhaseBranch.VAPOR_ONLY),
                "f", "p", "a").hexadecimalSha256()).distinct().count());
        assertEquals(input, input.withFoaming(CLEAN).withFoaming(null));
        assertNotEquals(input, input.withFoaming(CLEAN));
        assertEquals(List.of(0.0, 100.0), input.withFoaming(CLEAN.with(loads, 0)).copy().stages(2).build().foaming().condensingOil());
    }

    /**
     * Three solvents and gases at 60, 80 and 100 % of clean flood on every mix of oil, salts, degraded amine and solids: each solves
     * and closes, and no cause ever lowers the percent of flood or the solvent carried over. Once the top tray floods, what it throws up is held
     * (the chart ends there), and the higher pressure of the flooded trays, which leaves it a little less liquid, takes up to 0.06 % off.
     * What a solve lets go is the profile's before it, so the last one may read a flood a hundredth lower: 0.9996 on a tray held at the chart's end.
     */
    @Test
    void theGamesFoamingSolventsSolveTheSweep() {
        double[] oils = {0, 300, 1000, 3000}, salts = {0, 1, 2}, degraded = {0, 1}, solids = {0, 100, 400};
        var names = List.of("MDEA", "MEA", "hexane");
        var bases = List.of(V3AbsorberTestInputs.recycleGas(30), V3AbsorberTestInputs.flueGas(), withOil("N-hexane", 12));
        var failures = new ArrayList<String>();
        var passes = new TreeMap<Integer, Integer>();
        int cases = 0;
        for (int b = 0; b < bases.size(); b++) for (double target : new double[] {0.6, 0.8, 1.0}) {
            // The clean flood goes with the area; the drop it depends on is settled in a second reading.
            double diameter = 2;
            for (int k = 0; k < 3; k++) diameter *= Math.sqrt(flood(solve(bases.get(b), diameter, null)) / target);
            double[][][][][] seen = new double[oils.length][salts.length][degraded.length][solids.length][];
            for (int o = 0; o < oils.length; o++) for (int s = 0; s < salts.length; s++) for (int d = 0; d < degraded.length; d++) for (int x = 0; x < solids.length; x++) {
                cases++;
                String name = names.get(b) + " at " + target + ": oil " + oils[o] + ", salts " + salts[s] + ", degraded " + degraded[d] + ", solids " + solids[x];
                var reference = new AtomicReference<V3AbsorberEfficiencies.Solved>();
                var outcome = V3AbsorberEfficiencies.solve(bases.get(b).copy().diameter(diameter).foaming(solvent(oils[o], salts[s], degraded[d], solids[x])).build(),
                        V3SolveControl.UNBOUNDED, reference);
                if (!(outcome instanceof V3ColumnOutcome.Success)) {
                    failures.add(name + ": " + outcome);
                    continue;
                }
                passes.merge(reference.get().passes(), 1, Integer::sum);
                if (reference.get().passes() == V3AbsorberEfficiencies.MAXIMUM_PASSES || !carryStands(reference.get())) failures.add(name + ": not settled");
                double[] now = {flood(reference.get()), reference.get().success().result().foaming().orElseThrow().carriedOver().massFlowKgPerSecond(), topFlood(reference.get())};
                seen[o][s][d][x] = now;
                for (double[] less : new double[][] {o > 0 ? seen[o - 1][s][d][x] : null, s > 0 ? seen[o][s - 1][d][x] : null,
                        d > 0 ? seen[o][s][d - 1][x] : null, x > 0 ? seen[o][s][d][x - 1] : null}) {
                    if (less == null) continue;
                    if (now[0] < less[0]) failures.add(name + ": flood " + now[0] + " under " + less[0]);
                    if (now[1] < less[1] * (1 - (less[2] >= .99 ? 1e-3 : 1e-6))) failures.add(name + ": carried " + now[1] + " under " + less[1]);
                }
            }
        }
        System.out.println("F1a sweep: " + cases + " foaming absorbers, passes " + passes + ", " + failures.size() + " failures");
        assertTrue(failures.isEmpty(), () -> String.join("\n", failures));
    }

    private static V3ColumnInput withOil(String oil, double molPerSecond) {
        var input = V3AbsorberTestInputs.recycleGas(0);
        var axis = new ArrayList<>(input.componentBasis().componentIds());
        axis.add(oil);
        double[] gas = new double[axis.size()];
        for (int c = 0; c < axis.size() - 1; c++) gas[c] = input.furtherFeeds().getFirst().componentMolarFlowsMolPerSecond().get(c);
        gas[axis.size() - 1] = molPerSecond;
        return V3AbsorberTestInputs.absorber(new V3ComponentBasis(axis), Arrays.copyOf(input.feedComponentMolarFlowsMolPerSecond(), axis.size()), 50, gas, 60, 10, 50,
                V3AbsorberTestInputs.DROP, input.chemistry());
    }

    private static V3AbsorberEfficiencies.Solved solve(V3ColumnInput input, double diameter, V3Foaming foaming) {
        var solved = new AtomicReference<V3AbsorberEfficiencies.Solved>();
        assertInstanceOf(V3ColumnOutcome.Success.class, V3AbsorberEfficiencies.solve(input.copy().diameter(diameter).foaming(foaming).build(),
                V3SolveControl.UNBOUNDED, solved));
        return solved.get();
    }

    private static double flood(V3AbsorberEfficiencies.Solved solved) {
        return solved.success().result().trayHydraulics().orElseThrow().maximumFloodFraction();
    }

    /** Whether the solvent the last solve let go is what its own profile carries over: within 5 % of it, or 1e-4 of the gas's mass. */
    private static boolean carryStands(V3AbsorberEfficiencies.Solved solved) {
        var carried = solved.success().result().foaming().orElseThrow().carriedOver();
        double used = carried.molarFlowMolPerSecond(), moved = Math.abs(solved.foaming().carriedOverMolPerSecond() - used);
        return moved <= 0.05 * Math.max(used, solved.foaming().carriedOverMolPerSecond())
                || moved * carried.massFlowKgPerSecond() / used <= 1.01e-4 * overhead(solved).massFlowKgPerSecond();
    }

    private static double topFlood(V3AbsorberEfficiencies.Solved solved) {
        var input = solved.profile().input();
        var problem = V3ColumnProblemResolver.resolve(input, solved.profile().branch());
        var top = V3TrayHydraulics.traffic(problem, solved.profile().stateFor(problem), V3ColumnProperties.of(input))[1];
        return V3TrayHydraulics.ofDiameter(input.columnDiameterMetres()).terms(top, input.topPressurePascal()).floodFraction();
    }

    private static V3ColumnStreamProperties overhead(V3AbsorberEfficiencies.Solved solved) {
        return solved.success().result().streams().getFirst();
    }

    private static String notices(V3AbsorberEfficiencies.Solved solved) {
        var evidence = solved.success().result().acceptanceAudit().advisoryEvidence();
        assertTrue(evidence.size() <= V3AcceptanceAudit.MAXIMUM_EVIDENCE);
        return String.join("\n", evidence);
    }

    /** Feeds and products alone: each component, the mass and the enthalpy, the overhead as its gas and the carried solvent it holds. */
    private static void assertCloses(V3AbsorberEfficiencies.Solved solved) {
        var input = solved.profile().input();
        var result = solved.success().result();
        var thermo = V3ColumnProperties.of(input);
        var top = overhead(solved);
        var bottom = result.streams().getLast();
        var carried = result.foaming().orElseThrow().carriedOver();
        double[] feed = input.totalFeedFlowsMolPerSecond();
        double mass = 0;
        for (int c = 0; c < feed.length; c++) {
            assertEquals(feed[c], moles(top)[c] + moles(bottom)[c], 1e-7 * Math.max(feed[c], 1e-3), "component " + c);
            mass += feed[c] * thermo.componentMolecularWeightKgPerMol(c);
        }
        assertEquals(mass, top.massFlowKgPerSecond() + bottom.massFlowKgPerSecond(), 1e-7 * mass);
        double[] gas = solved.profile().vapor()[0];
        for (int c = 0; c < gas.length; c++) assertEquals(gas[c] + moles(carried)[c], moles(top)[c], 1e-9 * Math.max(1, gas[c]));
        assertEquals(1 - carried.molarFlowMolPerSecond() / top.molarFlowMolPerSecond(), top.vaporMoleFraction(), 1e-9);
        double in = 0, scale = 0;
        for (var fed : input.feeds()) {
            double[] flows = fed.flows();
            double pascal = result.problem().nodePressurePascal(fed.stageNumber());
            double watts = Arrays.stream(flows).sum() * thermo.flashTP(fed.temperatureKelvin(), pascal, flows, thermo.newWorkspace()).molarEnthalpyJoulesPerMol();
            in += watts;
            scale += Math.abs(watts);
        }
        double out = watts(thermo, top.temperatureKelvin(), top.pressurePascal(), gas, Root.VAPOR) + watts(thermo, top.temperatureKelvin(), top.pressurePascal(), moles(carried), Root.LIQUID)
                + watts(thermo, bottom.temperatureKelvin(), bottom.pressurePascal(), moles(bottom), Root.LIQUID);
        assertEquals(in, out, 1e-7 * scale);
    }

    private static double watts(V3ColumnProperties thermo, double kelvin, double pascal, double[] flows, Root phase) {
        return Arrays.stream(flows).sum() * thermo.molarEnthalpy(kelvin, pascal, flows, phase, thermo.newWorkspace());
    }

    private static double[] moles(V3ColumnStreamProperties stream) {
        return stream.moleFractions().stream().mapToDouble(part -> part.moleFraction() * stream.molarFlowMolPerSecond()).toArray();
    }
}
