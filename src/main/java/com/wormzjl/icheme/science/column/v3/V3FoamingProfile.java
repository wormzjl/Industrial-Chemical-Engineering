package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.thermo.V3AmineProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import com.wormzjl.icheme.science.masstransfer.FoamingLaw;
import com.wormzjl.icheme.science.material.Eppr78Groups;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What a worked-out state of an amine absorber says of its own foaming ({@link V3Foaming}): the oil that each tray's gas would
 * drop, and the solvent the top tray's gas carries over. The oil stays in the solve's vapour (plan S14): the state holds it as a
 * gas, and only the foam counts it.
 *
 * @param foaming the request's foaming with both, for the next solve
 * @param unsplit a warning that names a tray whose gas the cubic did not split, which counts no condensing oil; null for none
 */
record V3FoamingProfile(V3Foaming foaming, String unsplit) {
    /** The liquid a gas drops at a temperature and a pressure ({@link V3AmineProperties#oilFromGas}). */
    @FunctionalInterface
    interface OilSplit {
        double[] of(V3AmineProperties thermo, double kelvin, double pascal, double[] vapor, V3ThermoWorkspace workspace);
    }

    /** The families of the groups a hydrocarbon is made of. */
    private static final Set<String> HYDROCARBON = Set.of("alkanes", "aromatics", "naphthenes", "alkenes", "alkynes");

    /** Of an accepted absorber with foaming, at the pressures its efficiencies are read at. */
    static V3FoamingProfile of(V3AbsorberEfficiencies.Profile profile, OilSplit split) {
        V3ColumnInput input = profile.problem().input();
        V3FoamingProfile oil = condensingOil(profile, split);
        V3Foaming loaded = oil.foaming();
        V3TrayHydraulics.Tray top = profile.traffic()[1].on(loaded.systemFactor(input.chemistry(), 1));
        double pascal = profile.pressures()[1];
        double share = FoamingLaw.carriedShare(profile.hydraulics().terms(top, pascal).floodFraction(), V3TrayHydraulics.flowParameter(top, pascal), loaded.mistPad());
        return new V3FoamingProfile(loaded.with(loaded.condensingOil(), share * V3SideDrawSpec.liquidTotal(profile.state(), 1)), oil.unsplit());
    }

    private static V3FoamingProfile condensingOil(V3AbsorberEfficiencies.Profile profile, OilSplit split) {
        V3ColumnProblem problem = profile.problem();
        V3DryMeshState state = profile.state();
        V3AmineProperties thermo = profile.thermo();
        String unsplit = null;
        V3ColumnInput input = problem.input();
        double[] weights = weights(MaterialRuntime.current(), input.packageId(), input.componentBasis().componentIds());
        double[] vapor = new double[weights.length];
        V3ThermoWorkspace workspace = thermo.newWorkspace();
        List<Double> loads = new ArrayList<>(problem.topology().trayCount());
        for (int tray = 1; tray <= problem.topology().trayCount(); tray++) {
            double solvent = 0.0, held = 0.0;
            for (int c = 0; c < state.componentCount(); c++) {
                int place = problem.activeComponentBasis().publicIndex(c);
                vapor[place] = state.vaporFlow(tray, c);
                solvent += state.liquidFlow(tray, c) * thermo.componentMolecularWeightKgPerMol(place);
                held += weights[place] * vapor[place];
            }
            double oil = 0.0;
            if (held > 0.0) {
                try {
                    double[] liquid = split.of(thermo, state.temperatureKelvin(tray), profile.pressures()[tray], vapor, workspace);
                    for (int c = 0; c < liquid.length; c++) oil += weights[c] * liquid[c] * thermo.componentMolecularWeightKgPerMol(c);
                } catch (V3ThermoException refused) {
                    if (unsplit == null) unsplit = "Warning: the flash for the oil that condenses on tray " + input.trayNumber(tray)
                            + " failed, and none is counted there: " + V3SolveReport.boundedSummary(refused.getMessage());
                }
            }
            loads.add(1.0e6 * oil / solvent);
        }
        return new V3FoamingProfile(input.foaming().with(loads, 0.0), unsplit);
    }

    /**
     * {@link FoamingLaw#oilWeight} of each component of a package; 0 for what is no hydrocarbon. A hydrocarbon has E-PPR78 groups
     * of those families alone; a crude cut has no groups in any scheme, as have only gases beside it.
     */
    static double[] weights(MaterialCatalog catalog, String packageId, List<String> components) {
        MaterialCatalog.Package held = catalog.requirePackage(packageId);
        double[] weights = new double[components.size()];
        for (int c = 0; c < weights.length; c++) {
            String id = components.get(c);
            int place = held.components().indexOf(id);
            if (id.equals("Water") || place < 0 || held.properties().get(place) == null) continue;
            var schemes = catalog.groupCounts(packageId, id);
            var groups = schemes.get(Eppr78Groups.SCHEME);
            Set<String> families = groups == null ? Set.of() : groups.counts().keySet().stream().map(group -> Eppr78Groups.require(group).family()).collect(Collectors.toSet());
            if (groups == null ? !schemes.isEmpty() : !HYDROCARBON.containsAll(families)) continue;
            boolean aromatic = families.contains("aromatics");
            weights[c] = FoamingLaw.oilWeight(held.properties().get(place).normalBoilingPoint(), aromatic);
        }
        return weights;
    }
}
