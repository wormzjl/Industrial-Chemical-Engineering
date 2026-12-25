package com.wormzjl.icheme.science.column.v3.thermo;

import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.solute.BoundGas;
import com.wormzjl.icheme.science.solute.SourWaterLaw;
import com.wormzjl.icheme.science.solute.SourWaterLaw.Species;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * The property model of a sour water stripper (package C2b of batch 2026-12-25-amine-absorption, plan D8). Its axis holds
 * apparent components: water, the totals of ammonia, hydrogen sulfide and carbon dioxide, each as a molecule and its ions
 * together, and other gases.
 *
 * <p>{@link SourWaterLaw} gives the three gases' fugacities, with the request's strong ions. The true composition holds the water,
 * the gases' molecules and the rest; the ions are no component of the cubic: they carry no enthalpy and no volume and do not
 * thin the water, as the network holds a sour water, whose ions are tags. So the heat of ionisation is in no balance (about 4 %
 * of a stripper's duty). The law's pressure of carbon dioxide is twice the measured one; it is taken and not claimed.</p>
 */
public final class V3SourWaterProperties extends V3AqueousProperties {
    /** Identifies the split of {@link #split} beside the law's own constants. */
    static final String REVISION = "sour-water-apparent-r1";
    private static final double WATER_KG_PER_MOL = 0.0180153;
    /** A gas below this molality is read there: its coefficient stays finite. */
    private static final double TRACE = 1.0e-14;
    /** The law is checked on Edwards' solutions of 5 to 9 mol of ammonia per kg of water; over this a liquid gets a notice. */
    private static final double DATA_MOLALITY = 10.0;
    /** Water is at least this share of the liquid: a cold drum's holds tens of moles of ammonium bisulfide per kg. */
    private static final double AQUEOUS = 0.2;
    /** The gas per mole of water in the liquid a mostly gaseous feed is started from. */
    private static final double STARTING_GAS = 0.1;

    private final V3Chemistry.SourWater strong;
    /** Axis places of the three gases; -1 for one the axis lacks. */
    private final int ammonia, hydrogenSulfide, carbonDioxide;
    private final String datasetRevision;

    private V3SourWaterProperties(V3PengRobinsonThermo inner, V3ComponentBasis basis, V3Chemistry.SourWater strong) {
        super(inner, basis, null, List.of("Ammonia", "HydrogenSulfide", "CarbonDioxide"), "sour water", AQUEOUS);
        this.strong = strong;
        List<String> axis = basis.componentIds();
        ammonia = axis.indexOf("Ammonia");
        hydrogenSulfide = axis.indexOf("HydrogenSulfide");
        carbonDioxide = axis.indexOf("CarbonDioxide");
        datasetRevision = inner.datasetRevision() + ";" + REVISION + ":" + SourWaterLaw.REVISION;
    }

    /**
     * The model of {@code input}, whose chemistry is sour water, on the current catalog: the input's package reduced to the axis,
     * with cubic water where the package does not name water.
     *
     * @throws IllegalArgumentException when the axis cannot run the chemistry, or the package lacks a component
     */
    public static V3SourWaterProperties of(V3ColumnInput input) {
        V3Chemistry chemistry = Objects.requireNonNull(input.chemistry(), "chemistry");
        chemistry.requireAxis(input.componentBasis());
        MaterialCatalog catalog = MaterialRuntime.current();
        List<String> held = new ArrayList<>(input.componentBasis().componentIds());
        if (!catalog.requirePackage(input.packageId()).components().contains("Water")) held.remove("Water");
        MaterialCatalog view = catalog.restrict(input.packageId(), held).withWater(input.packageId());
        return new V3SourWaterProperties(V3PengRobinsonThermo.onCatalog(view, input.packageId()), input.componentBasis(), chemistry.sourWater());
    }

    private static final class SourScratch extends Scratch {
        private final SourWaterLaw.State law = new SourWaterLaw.State();
        /** Of the last liquid: the water the law read, kg, and the gases' molalities as it read them. */
        private double kilograms, ammonia, hydrogenSulfide, carbonDioxide;

        private SourScratch(V3SourWaterProperties owner) { super(owner); }
    }

    @Override Scratch newScratch() { return new SourScratch(this); }

    @Override public String datasetRevision() { return datasetRevision; }

    @Override public boolean outsideDataRange(double temperatureKelvin, double pressurePascal) {
        return inner.outsideDataRange(temperatureKelvin, pressurePascal)
                || temperatureKelvin < SourWaterLaw.MINIMUM_KELVIN || temperatureKelvin > SourWaterLaw.MAXIMUM_KELVIN;
    }

    @Override public String liquidNotice(double temperatureKelvin, double[] publicLiquidFlows, V3ThermoWorkspace workspace) {
        SourScratch scratch = (SourScratch) scratch(workspace);
        split(temperatureKelvin, publicLiquidFlows, Arrays.stream(publicLiquidFlows).sum(), scratch);
        if (scratch.kilograms > publicLiquidFlows[water] * WATER_KG_PER_MOL) return "holds too little water for the chemistry of sour water";
        double greatest = Math.max(scratch.ammonia, Math.max(scratch.hydrogenSulfide, scratch.carbonDioxide));
        return scratch.law.outsideRange || greatest > DATA_MOLALITY ? "holds a liquid outside the data of sour water's chemistry" : null;
    }

    @Override void split(double temperature, double[] x, double total, Scratch into) {
        SourScratch scratch = (SourScratch) into;
        double greatest = Math.max(amount(x, ammonia), Math.max(amount(x, hydrogenSulfide), amount(x, carbonDioxide)));
        double kilograms = scratch.kilograms = Math.max(Math.max(x[water], BoundGas.MINIMUM_WATER_FRACTION * total) * WATER_KG_PER_MOL,
                greatest / BoundGas.MAXIMUM_GAS_MOLALITY);
        scratch.ammonia = molality(x, ammonia, kilograms);
        scratch.hydrogenSulfide = molality(x, hydrogenSulfide, kilograms);
        scratch.carbonDioxide = molality(x, carbonDioxide, kilograms);
        SourWaterLaw.State law = scratch.law;
        SourWaterLaw.solve(temperature, scratch.ammonia, scratch.hydrogenSulfide, scratch.carbonDioxide, strong.strongAnion(), strong.strongCation(), law);
        if (!law.converged) {
            throw new V3ThermoException(V3ThermoException.Code.DOMAIN, Root.LIQUID, "V3 sour water chemistry does not settle for this liquid");
        }
        double[] amounts = scratch.amounts;
        Arrays.fill(amounts, 0.0);
        for (int component = 0; component < x.length; component++) amounts[innerIndex[component]] = x[component];
        molecular(amounts, x, ammonia, law.molality(Species.AMMONIA) / scratch.ammonia);
        molecular(amounts, x, hydrogenSulfide, law.molality(Species.HYDROGEN_SULFIDE) / scratch.hydrogenSulfide);
        molecular(amounts, x, carbonDioxide, law.molality(Species.CARBON_DIOXIDE) / scratch.carbonDioxide);
    }

    private static double amount(double[] x, int gas) { return gas < 0 ? 0.0 : x[gas]; }

    private static double molality(double[] x, int gas, double kilograms) { return gas < 0 ? 0.0 : Math.max(x[gas] / kilograms, TRACE); }

    private void molecular(double[] amounts, double[] x, int gas, double share) {
        if (gas >= 0) amounts[innerIndex[gas]] = x[gas] * share;
    }

    /** The law's fugacity over the mole fraction it was read at and the pressure. */
    @Override double lawCoefficient(int component, double pressure, Scratch into) {
        SourScratch scratch = (SourScratch) into;
        SourWaterLaw.State law = scratch.law;
        double fugacity = component == ammonia ? law.ammoniaPascal : component == hydrogenSulfide ? law.hydrogenSulfidePascal : law.carbonDioxidePascal;
        double molality = component == ammonia ? scratch.ammonia : component == hydrogenSulfide ? scratch.hydrogenSulfide : scratch.carbonDioxide;
        return DeterministicMath.log(fugacity / (molality * scratch.kilograms * pressure));
    }

    @Override double freeAmineShare(Scratch scratch) { throw new IllegalStateException("sour water holds no amine"); }

    @Override double startingGas(double[] overall) { return STARTING_GAS * overall[water]; }
}
