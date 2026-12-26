package com.wormzjl.icheme.science.column.v3.thermo;

import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.solute.AmineLaw;
import com.wormzjl.icheme.science.solute.AmineLaw.Species;
import com.wormzjl.icheme.science.solute.BoundGas;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * The property model of an aqueous amine column (package C2 of batch 2026-12-25-amine-absorption, plan D3). Its axis holds
 * apparent components: water, one amine, the total carbon dioxide, the total hydrogen sulfide and other gases.
 *
 * <p>{@link BoundGas} splits each acid gas into its molecular and its bound part by {@link AmineLaw}, which gives its fugacity. In
 * the true composition the bound part stands as the amine's two bound compounds, the ones the network's streams carry. The heat
 * of absorption is the difference between the bound compounds' enthalpy and their parts'; none is added.</p>
 *
 * <p>Above the law's interaction cap (9.0, 6.35 and 8.40 mol of MEA, DEA and MDEA per kg of water) its fugacities are
 * continuous and their slope in the amine is not: a difference taken across the cap mixes the two slopes.</p>
 */
public final class V3AmineProperties extends V3AqueousProperties {
    /** Identifies the split of {@link BoundGas} and the law's reading beside the law's own parameters. */
    static final String REVISION = "amine-apparent-r2";
    /**
     * The largest node pressure of a column, Pa: over every loop of a hydrotreater or hydrocracker. The solvent's own fugacities take
     * no pressure term: at 145 bar the acid gas over a solvent reads about a fifth low (an estimate from 35 cm3/mol of dissolved gas).
     */
    private static final double MAXIMUM_PASCAL = 2.0e7;
    /** The acid gas per amine in the liquid a mostly gaseous feed is started from. */
    private static final double SPLIT_LOADING = 0.5;
    /** Water and amine are at least this share of the liquid. */
    private static final double AQUEOUS = 0.5;

    private final AmineLaw.Amine law;
    private final double strongAnionPerAmine;
    /** Axis places of the two acid gases; -1 for one the axis lacks. */
    private final int carbonDioxide, hydrogenSulfide;
    /** Inner places of the two bound compounds. */
    private final int boundCarbonDioxide, boundHydrogenSulfide;
    private final String datasetRevision;

    private V3AmineProperties(V3PengRobinsonThermo inner, V3ComponentBasis basis, V3Chemistry chemistry) {
        super(inner, basis, chemistry.amineId(), List.of("CarbonDioxide", "HydrogenSulfide"), "amine", AQUEOUS);
        this.law = law(chemistry.amineId());
        this.strongAnionPerAmine = chemistry.strongAnionPerAmine();
        List<String> axis = basis.componentIds(), held = inner.componentBasis().componentIds();
        carbonDioxide = axis.indexOf("CarbonDioxide");
        hydrogenSulfide = axis.indexOf("HydrogenSulfide");
        boundCarbonDioxide = place(held, V3Chemistry.boundCarbonDioxide(chemistry.amineId()));
        boundHydrogenSulfide = place(held, V3Chemistry.boundHydrogenSulfide(chemistry.amineId()));
        datasetRevision = inner.datasetRevision() + ";" + REVISION + ":" + law.id() + "@" + law.revision() + "+" + AmineLaw.SHARED_REVISION;
    }

    /**
     * The model of {@code input}, which has a chemistry, on the current catalog: the input's package reduced to the axis and
     * the amine's two bound compounds, with cubic water where the package does not name water.
     *
     * @throws IllegalArgumentException when the axis cannot run the chemistry, or the package lacks a component or a bound
     *         compound
     */
    public static V3AmineProperties of(V3ColumnInput input) {
        V3Chemistry chemistry = Objects.requireNonNull(input.chemistry(), "chemistry");
        chemistry.requireAxis(input.componentBasis());
        MaterialCatalog catalog = MaterialRuntime.current();
        MaterialCatalog view = catalog.restrict(input.packageId(), held(catalog, input)).withWater(input.packageId());
        return new V3AmineProperties(V3PengRobinsonThermo.onCatalog(view, input.packageId()), input.componentBasis(), chemistry);
    }

    /** What the model of {@code input} takes from its package on {@code catalog}: the axis, without water the package does not name, and the amine's two bound compounds. */
    private static List<String> held(MaterialCatalog catalog, V3ColumnInput input) {
        String amine = input.chemistry().amineId();
        List<String> held = new ArrayList<>(input.componentBasis().componentIds());
        if (!catalog.requirePackage(input.packageId()).components().contains("Water")) held.remove("Water");
        held.add(V3Chemistry.boundCarbonDioxide(amine));
        held.add(V3Chemistry.boundHydrogenSulfide(amine));
        return held;
    }

    /** Whether the package of {@code input}, which has an amine chemistry, holds on {@code catalog} every compound its model takes; {@link #of} throws where it does not. */
    public static boolean covers(MaterialCatalog catalog, V3ColumnInput input) {
        return catalog.requirePackage(input.packageId()).components().containsAll(held(catalog, input));
    }

    private static AmineLaw.Amine law(String amineId) {
        AmineLaw.Amine law = BoundGas.amine(amineId);
        if (law == null) throw new IllegalArgumentException("V3 chemistry has no law for the amine " + amineId);
        return law;
    }

    private static final class AmineScratch extends Scratch {
        private final BoundGas.State split = new BoundGas.State();

        private AmineScratch(V3AmineProperties owner) { super(owner); }
    }

    private static BoundGas.State state(Scratch scratch) { return ((AmineScratch) scratch).split; }

    @Override Scratch newScratch() { return new AmineScratch(this); }
    @Override public String datasetRevision() { return datasetRevision; }
    /** Absorbers and their flash are proven to 20 MPa; the cubic alone stops at its package's own limit. */
    @Override public double maximumPressurePascal() { return Math.max(inner.maximumPressurePascal(), MAXIMUM_PASCAL); }

    @Override public boolean outsideDataRange(double temperatureKelvin, double pressurePascal) {
        return inner.outsideDataRange(temperatureKelvin, pressurePascal)
                || temperatureKelvin < AmineLaw.MINIMUM_KELVIN || temperatureKelvin > AmineLaw.MAXIMUM_KELVIN;
    }

    @Override public String liquidNotice(double temperatureKelvin, double[] publicLiquidFlows, V3ThermoWorkspace workspace) {
        Scratch scratch = scratch(workspace);
        double total = Arrays.stream(publicLiquidFlows).sum();
        split(temperatureKelvin, publicLiquidFlows, total, scratch);
        if (state(scratch).littleWater()) return "holds too little water for the amine's chemistry";
        return state(scratch).outsideRange() ? "holds a liquid outside the data of the amine's chemistry" : null;
    }

    /** The amine of the chemistry. */
    public AmineLaw.Amine amine() {
        return law;
    }

    /** The molecular amine per mole of amine in a liquid of these flows on the public axis: what a gas reacts with. */
    public double molecularAmineShare(double temperatureKelvin, double[] publicLiquidFlows, V3ThermoWorkspace workspace) {
        Scratch scratch = scratch(workspace);
        split(temperatureKelvin, publicLiquidFlows, Arrays.stream(publicLiquidFlows).sum(), scratch);
        return state(scratch).law().molality(Species.AMINE) * state(scratch).waterKilograms() / publicLiquidFlows[amine];
    }

    /**
     * The liquid, mol/s on the public axis, that a gas of these flows drops beside the solvent: the cubic's split of the gas
     * without its water and amine, at the pressure the rest of it has. All zeros where it drops none.
     */
    public double[] oilFromGas(double temperatureKelvin, double pressurePascal, double[] publicVaporFlows, V3ThermoWorkspace workspace) {
        Scratch scratch = scratch(workspace);
        double[] dry = new double[scratch.amounts.length], liquid = new double[publicVaporFlows.length];
        double all = 0.0, held = 0.0;
        for (int component = 0; component < publicVaporFlows.length; component++) {
            all += publicVaporFlows[component];
            if (component == water || component == amine) continue;
            held += publicVaporFlows[component];
            dry[innerIndex[component]] = publicVaporFlows[component];
        }
        if (!(held > 0.0)) return liquid;
        V3FlashResult split = inner.flashTP(temperatureKelvin, pressurePascal * held / all, dry, scratch.inner);
        double[] composition = split.liquidComposition();
        for (int component = 0; component < liquid.length; component++) {
            if (composition.length > 0) liquid[component] = (1.0 - split.vaporFraction()) * held * composition[innerIndex[component]];
        }
        return liquid;
    }

    @Override void split(double temperature, double[] x, double total, Scratch scratch) {
        BoundGas.State state = state(scratch);
        BoundGas.splitWithTraces(law, temperature, x[water], x[amine], carbonDioxide < 0 ? BoundGas.ABSENT : x[carbonDioxide],
                hydrogenSulfide < 0 ? BoundGas.ABSENT : x[hydrogenSulfide], strongAnionPerAmine, BoundGas.MINIMUM_WATER_FRACTION * total, state);
        if (!state.settled()) {
            throw new V3ThermoException(V3ThermoException.Code.DOMAIN, Root.LIQUID, "V3 amine chemistry does not settle for this liquid");
        }
        double[] amounts = scratch.amounts;
        Arrays.fill(amounts, 0.0);
        for (int component = 0; component < x.length; component++) amounts[innerIndex[component]] = x[component];
        amounts[innerIndex[amine]] = state.freeAmine();
        if (carbonDioxide >= 0) {
            amounts[boundCarbonDioxide] = state.boundCarbonDioxide();
            amounts[innerIndex[carbonDioxide]] = state.molecularCarbonDioxide();
        }
        if (hydrogenSulfide >= 0) {
            amounts[boundHydrogenSulfide] = state.boundHydrogenSulfide();
            amounts[innerIndex[hydrogenSulfide]] = state.molecularHydrogenSulfide();
        }
    }

    /** The law's fugacity over the mole fraction it was read at and the pressure. */
    @Override double lawCoefficient(int component, double pressure, Scratch scratch) {
        BoundGas.State split = state(scratch);
        double fugacity = component == carbonDioxide ? split.law().carbonDioxidePascal : split.law().hydrogenSulfidePascal;
        double molality = component == carbonDioxide ? split.carbonDioxideMolality() : split.hydrogenSulfideMolality();
        return DeterministicMath.log(fugacity / (molality * split.waterKilograms() * pressure));
    }

    @Override double freeAmineShare(Scratch scratch) { return state(scratch).freeAmineShare(); }

    @Override double startingGas(double[] overall) { return SPLIT_LOADING * overall[amine]; }
}

