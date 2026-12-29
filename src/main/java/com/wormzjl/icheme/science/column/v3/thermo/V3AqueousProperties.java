package com.wormzjl.icheme.science.column.v3.thermo;

import com.wormzjl.icheme.science.aqueous.AqueousLaw;
import com.wormzjl.icheme.science.aqueous.AqueousPlan;
import com.wormzjl.icheme.science.aqueous.AqueousState;
import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import com.wormzjl.icheme.science.thermo.TraceTruncationPolicy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * The property model of a column whose trays hold water (batch 2026-12-25-amine-absorption, UNIFIED_AQUEOUS_A3_DESIGN.md): an
 * amine solution, a sour water, both at once, or water alone. Its axis holds apparent components: water, all of each compound
 * the water chemistry reads, and other gases. What reacts is worked out from that list ({@link AqueousPlan}); no compound is
 * named here.
 *
 * <p>Vapour: the PR78 model of the package. Liquid: {@link AqueousLaw} gives the fugacity of every gas it knows and splits it into
 * its molecule, what stands bound to an amine and its other ions ({@link #split}). Every other component's fugacity, the
 * enthalpy, the root and the density are the PR78 model's on the true composition: the molecules and the bound compounds the
 * network's streams carry. The heat of absorption is the difference between the bound compounds' enthalpy and their parts'; none
 * is added. Ions no amine pairs are no component of the cubic: they carry no enthalpy and no volume and do not thin the water,
 * as the network holds them as tags (S42; about 4 % of a sour water stripper's duty). A fugacity coefficient is per apparent mole fraction, {@code ln phi_i = ln(f_i / (x_i
 * P))}, and the enthalpy per apparent mole, so the column's equations are those of any other model. As on every column the
 * cubic's enthalpy stands without the network's correction of water to the steam tables ({@code WaterShare}: 69 to 82 J per mole
 * of liquid water, 40 to 120 °C).</p>
 *
 * <p>Above an amine's interaction cap (9.0, 6.35 and 8.40 mol of MEA, DEA and MDEA per kg of water) the law's fugacities are
 * continuous and their slope in the amine is not: a difference taken across the cap mixes the two slopes.</p>
 *
 * <p>A liquid whose speciation the law does not settle is a {@link V3ThermoException}, a rejected trial of the caller, never a
 * value.</p>
 *
 * <p>No derivatives: the block Jacobian probes the model. The model holds no mutable state; the scratch is in the workspace.</p>
 */
public final class V3AqueousProperties implements V3ColumnProperties {
    /** Identifies the split beside the records' own revisions. */
    static final String REVISION = "aqueous-apparent-r1";
    private static final double WATER_KG_PER_MOL = 0.0180153;
    /**
     * The largest node pressure of a column, Pa: over every loop of a hydrotreater or hydrocracker. The water's own fugacities take
     * no pressure term: at 145 bar the acid gas over a solvent reads about a fifth low (an estimate from 35 cm3/mol of dissolved gas).
     */
    private static final double MAXIMUM_PASCAL = 2.0e7;
    /** Water and amines are at least this share of the liquid: a cold drum's holds tens of moles of ammonium bisulfide per kg. */
    private static final double AQUEOUS = 0.2;
    /**
     * The least water the law reads: this share of the liquid's moles, and so much that nothing it reads is over this molality, mol/kg. A
     * guard, far past any solution's data: over the saturation of ammonium bisulfide a drum at 30 °C reads 104.
     */
    private static final double MINIMUM_WATER_FRACTION = 1.0e-6, MAXIMUM_MOLALITY = 400.0;
    /** A compound of the law below this molality, a gas below this share of the amines, is read there: its coefficient stays finite. */
    private static final double TRACE = 1.0e-14;
    /** The gas per mole of amine and per mole of water in the liquid a mostly gaseous feed is started from. */
    private static final double GAS_PER_AMINE = 0.5, GAS_PER_WATER = 0.1;
    /** The flash: its closure in ln K, the one it accepts where rounding stops it, its iterations and its largest step. */
    private static final double FLASH_CLOSURE = 1.0e-12, FLASH_STALLED_CLOSURE = 1.0e-11, FLASH_MAXIMUM_STEP = 4.0;
    private static final int FLASH_ITERATIONS = 80, FLASH_HALVINGS = 12, FLASH_STALLS = 3, FLASH_SUBSTITUTIONS = 8;
    private static final double FLASH_DIFFERENCE = 1.0e-6;
    /** A first phase that exceeds one by less than this is at the edge of the band, where the split may settle without it. */
    private static final double FLASH_EDGE = 1.0e-6;
    /**
     * A compressibility factor under which a phase that is half water and amine or more is no vapour but the cubic's own liquid water: at
     * most 0.3 up to 300 bar, where a gas so wet, which stands under 8 bar at 140 °C, has over 0.9.
     */
    private static final double DENSE = 0.5;
    /** Two phases whose compositions are nowhere further apart than this, in ln K, are one. */
    private static final double COLLAPSED = 1.0e-5;
    /** The most gas a first solution is started with. */
    private static final double STARTING_SHARE = 0.5;
    /** The pressure a solution's first vapour is asked at where it has none at its own, by the solution's partial pressures. */
    private static final double OVER_THE_BUBBLE = 2.0;

    private final V3PengRobinsonThermo inner;
    private final V3ComponentBasis basis;
    /** Each axis component's place in the inner model's list. */
    private final int[] innerIndex;
    private final int water;
    /** What the water reads, on the inner model's list; null for a water that holds nothing the records name. */
    private final AqueousPlan plan;
    /** By axis component: its master's place in the plan, or -1; and by master the component. */
    private final int[] master, component;
    /** By axis component: an amine, which stands in the water, and a gas whose fugacity is the law's. */
    private final boolean[] amine, gas;
    private final V3Chemistry strong;
    private final String datasetRevision;

    private V3AqueousProperties(V3PengRobinsonThermo inner, V3ComponentBasis basis, AqueousPlan plan, V3Chemistry strong) {
        this.inner = inner;
        this.basis = basis;
        this.plan = plan;
        this.strong = strong;
        List<String> axis = basis.componentIds(), held = inner.componentBasis().componentIds();
        innerIndex = axis.stream().mapToInt(id -> place(held, id)).toArray();
        water = axis.indexOf(AqueousPlan.WATER);
        master = axis.stream().mapToInt(id -> plan == null ? -1 : plan.masterOf(id)).toArray();
        component = new int[plan == null ? 0 : plan.size()];
        amine = new boolean[axis.size()];
        gas = new boolean[axis.size()];
        for (int c = 0; c < master.length; c++) if (master[c] >= 0) {
            component[master[c]] = c;
            amine[c] = plan.stays(master[c]);
            gas[c] = !amine[c];
        }
        datasetRevision = inner.datasetRevision() + ";" + REVISION + (plan == null ? "" : ":" + plan.revision());
    }

    /**
     * The model of {@code input}, whose trays hold water, on the current catalog: the input's package reduced to the axis and to
     * what its amines bind, with cubic water where the package does not name water.
     *
     * @throws IllegalArgumentException when the axis is no water's, or the package lacks a component or a bound compound
     */
    public static V3AqueousProperties of(V3ColumnInput input) {
        V3Chemistry chemistry = Objects.requireNonNull(input.chemistry(), "chemistry");
        V3Chemistry.requireAxis(input.componentBasis());
        MaterialCatalog catalog = MaterialRuntime.current();
        MaterialCatalog view = catalog.restrict(input.packageId(), held(catalog, input)).withWater(input.packageId());
        V3PengRobinsonThermo inner = V3PengRobinsonThermo.onCatalog(view, input.packageId());
        return new V3AqueousProperties(inner, input.componentBasis(), catalog.aqueousPlan(inner.componentBasis().componentIds()), chemistry);
    }

    /** What the model of {@code input} takes from its package on {@code catalog}: the axis, without water the package does not name, and what its amines bind of its gases. */
    private static List<String> held(MaterialCatalog catalog, V3ColumnInput input) {
        List<String> axis = input.componentBasis().componentIds(), held = new ArrayList<>(axis);
        if (!catalog.requirePackage(input.packageId()).components().contains(AqueousPlan.WATER)) held.remove(AqueousPlan.WATER);
        var records = catalog.aqueous();
        var all = new java.util.LinkedHashSet<>(axis);
        records.close(all, records.amines().stream().flatMap(amine -> records.bound(amine).stream()).toList());
        for (String id : all) if (!axis.contains(id)) held.add(id);
        return held;
    }

    /** Whether the package of {@code input}, whose trays hold water, holds on {@code catalog} every compound its model takes; {@link #of} throws where it does not. */
    public static boolean covers(MaterialCatalog catalog, V3ColumnInput input) {
        return catalog.requirePackage(input.packageId()).components().containsAll(held(catalog, input));
    }

    private static int place(List<String> held, String id) {
        int place = held.indexOf(id);
        if (place < 0) throw new IllegalArgumentException("V3 chemistry: the package holds no " + id);
        return place;
    }

    /**
     * The true amounts of a liquid of apparent amounts {@code x} (any basis; {@code total} their sum) into the scratch, on
     * the inner list: the molecules, the free amines and the bound compounds. A trace the law reads at more than there is binds
     * in proportion to what there is, and what it does not bind stays a molecule.
     *
     * @throws V3ThermoException where the law does not settle
     */
    private void split(double temperature, double[] x, double total, Scratch scratch) {
        double[] amounts = scratch.amounts;
        Arrays.fill(amounts, 0.0);
        for (int c = 0; c < x.length; c++) amounts[innerIndex[c]] = x[c];
        if (plan == null) return;
        double greatest = 0.0;
        for (int c : component) greatest = Math.max(greatest, x[c]);
        double kilograms = scratch.kilograms = Math.max(Math.max(x[water], MINIMUM_WATER_FRACTION * total) * WATER_KG_PER_MOL, greatest / MAXIMUM_MOLALITY);
        double[] totals = scratch.totals;
        double amines = 0.0;
        for (int m = 0; m < totals.length; m++) if (amine[component[m]]) amines += totals[m] = Math.max(x[component[m]] / kilograms, TRACE);
        for (int m = 0; m < totals.length; m++) if (gas[component[m]]) totals[m] = Math.max(x[component[m]] / kilograms, TRACE * Math.max(amines, 1.0));
        double per = V3Chemistry.holds(amines, 1.0);
        AqueousState law = scratch.law;
        AqueousLaw.solve(plan, temperature, totals, null, strong.strongAnion() * per, strong.strongCation() * per, law);
        if (!law.converged) throw new V3ThermoException(V3ThermoException.Code.DOMAIN, Root.LIQUID, "V3 water chemistry does not settle for this liquid");
        for (int m = 0; m < totals.length; m++) amounts[innerIndex[component[m]]] = x[component[m]] / totals[m] * law.molecular(m);
        for (int g = 0; g < totals.length; g++) for (int a = 0; a < totals.length; a++) {
            double held = law.bound(g, a);
            if (!(held > 0.0)) continue;
            double ofGas = held * (x[component[g]] / totals[g]), ofAmine = held * (x[component[a]] / totals[a]), both = Math.min(ofGas, ofAmine);
            amounts[plan.bound(g, a)] += both;
            amounts[innerIndex[component[g]]] += ofGas - both;
            amounts[innerIndex[component[a]]] += ofAmine - both;
        }
    }

    /** ln phi of a gas of the law in the last split liquid, per apparent mole fraction: its fugacity over the mole fraction it was read at and the pressure. */
    private double lawCoefficient(int c, double pressure, Scratch scratch) {
        int m = master[c];
        return DeterministicMath.log(scratch.law.pressure(m) / (scratch.totals[m] * scratch.kilograms * pressure));
    }

    /** The law's gas, mol, in the liquid that a mostly gaseous feed of these amounts is started from. */
    private double startingGas(double[] overall) {
        return GAS_PER_AMINE * (waterAndAmine(overall) - overall[water]) + GAS_PER_WATER * overall[water];
    }

    private double waterAndAmine(double[] amounts) {
        double sum = amounts[water];
        for (int c = 0; c < amine.length; c++) if (amine[c]) sum += amounts[c];
        return sum;
    }

    private boolean isGas(int c) { return gas[c]; }

    @Override public String datasetRevision() { return datasetRevision; }

    @Override public boolean outsideDataRange(double temperatureKelvin, double pressurePascal) {
        return inner.outsideDataRange(temperatureKelvin, pressurePascal)
                || plan != null && (temperatureKelvin < plan.minimumKelvin() || temperatureKelvin > plan.maximumKelvin());
    }

    @Override public String liquidNotice(double temperatureKelvin, double[] publicLiquidFlows, V3ThermoWorkspace workspace) {
        if (plan == null) return null;
        Scratch scratch = scratch(workspace);
        split(temperatureKelvin, publicLiquidFlows, Arrays.stream(publicLiquidFlows).sum(), scratch);
        if (scratch.kilograms > publicLiquidFlows[water] * WATER_KG_PER_MOL) return "holds too little water for its chemistry";
        return scratch.law.outsideRange ? "holds a liquid outside the data of its water's chemistry" : null;
    }

    /** The molecule of each component the law reads, per mole of all its forms, in a liquid of these flows on the public axis; 1 for every other. */
    public double[] moleculeShares(double temperatureKelvin, double[] publicLiquidFlows, V3ThermoWorkspace workspace) {
        Scratch scratch = scratch(workspace);
        split(temperatureKelvin, publicLiquidFlows, Arrays.stream(publicLiquidFlows).sum(), scratch);
        double[] shares = new double[master.length];
        for (int c = 0; c < shares.length; c++) shares[c] = master[c] < 0 ? 1.0 : scratch.law.molecule(master[c]) / scratch.totals[master[c]];
        return shares;
    }

    /**
     * What a tray's rate law asks of a liquid: by component of the public axis, the molecule and the ion with one more proton, each per mole of all its
     * forms (1 and 0 for one the law does not read); and the water's own anion, mol/s.
     */
    public record Forms(double[] molecule, double[] protonated, double hydroxide) {}

    public Forms forms(double temperatureKelvin, double[] publicLiquidFlows, V3ThermoWorkspace workspace) {
        double[] molecule = moleculeShares(temperatureKelvin, publicLiquidFlows, workspace), protonated = new double[molecule.length];
        Scratch scratch = scratch(workspace);
        for (int m = 0; m < scratch.totals.length; m++) {
            int ion = plan.protonated(m);
            if (ion >= 0) protonated[component[m]] = scratch.law.molality(ion) / scratch.totals[m];
        }
        int anion = plan.waterAnion();
        return new Forms(molecule, protonated, anion < 0 ? 0.0 : scratch.law.molality(anion) * scratch.kilograms);
    }

    /** Whether the component at {@code c} is an amine: a base that stands in the water alone. */
    public boolean amine(int c) { return amine[c]; }

    /**
     * The liquid, mol/s on the public axis, that a gas of these flows drops beside the solvent: the cubic's split of the gas
     * without its water and amines, at the pressure the rest of it has. All zeros where it drops none.
     */
    public double[] oilFromGas(double temperatureKelvin, double pressurePascal, double[] publicVaporFlows, V3ThermoWorkspace workspace) {
        Scratch scratch = scratch(workspace);
        double[] dry = new double[scratch.amounts.length], liquid = new double[publicVaporFlows.length];
        double all = 0.0, held = 0.0;
        for (int c = 0; c < publicVaporFlows.length; c++) {
            all += publicVaporFlows[c];
            if (c == water || amine[c]) continue;
            held += publicVaporFlows[c];
            dry[innerIndex[c]] = publicVaporFlows[c];
        }
        if (!(held > 0.0)) return liquid;
        V3FlashResult split = inner.flashTP(temperatureKelvin, pressurePascal * held / all, dry, scratch.inner);
        double[] composition = split.liquidComposition();
        for (int c = 0; c < liquid.length; c++) {
            if (composition.length > 0) liquid[c] = (1.0 - split.vaporFraction()) * held * composition[innerIndex[c]];
        }
        return liquid;
    }

    /** One model's scratch. */
    static final class Scratch {
        private final V3AqueousProperties owner;
        final V3ThermoWorkspace inner;
        /** The true amounts of the last liquid, and a normalised composition, on the inner list. */
        private final double[] amounts, normalized;
        /** Of the last liquid: the law's answer, the molalities by master it was asked, and the water it read, kg. */
        private final AqueousState law = new AqueousState();
        private final double[] totals;
        private double kilograms;

        private Scratch(V3AqueousProperties owner) {
            this.owner = owner;
            this.inner = owner.inner.newWorkspace();
            this.amounts = new double[owner.inner.componentBasis().componentCount()];
            this.normalized = new double[amounts.length];
            this.totals = new double[owner.component.length];
        }
    }

    @Override public List<String> advisoryEvidence() { return inner.advisoryEvidence(); }
    @Override public double minimumPressurePascal() { return inner.minimumPressurePascal(); }
    /** Water trays and their flash are proven to 20 MPa; the cubic alone stops at its package's own limit. */
    @Override public double maximumPressurePascal() { return Math.max(inner.maximumPressurePascal(), MAXIMUM_PASCAL); }
    @Override public V3ComponentBasis componentBasis() { return basis; }
    @Override public V3ThermoWorkspace newWorkspace() { return new V3ThermoWorkspace(new Scratch(this), basis.componentCount()); }

    @Override public double componentMolecularWeightKgPerMol(int publicComponent) {
        return inner.componentMolecularWeightKgPerMol(innerIndex[publicComponent]);
    }

    /** Evaluates the inner model on a normalised apparent composition; returns the true moles per apparent mole. */
    private double evaluate(double temperature, double pressure, double[] x, Root phase, Scratch scratch) {
        double[] amounts = scratch.amounts, normalized = scratch.normalized;
        if (phase == Root.LIQUID) {
            split(temperature, x, 1.0, scratch);
        } else {
            Arrays.fill(amounts, 0.0);
            for (int component = 0; component < x.length; component++) amounts[innerIndex[component]] = x[component];
        }
        double moles = 0.0;
        for (double amount : amounts) moles += amount;
        for (int component = 0; component < normalized.length; component++) normalized[component] = amounts[component] / moles;
        inner.evaluateInto(temperature, pressure, normalized, phase, scratch.inner);
        return moles;
    }

    /** ln phi of the last {@link #evaluate}, per apparent mole fraction. */
    private double logFugacityCoefficient(int component, double pressure, double moles, Root phase, Scratch scratch) {
        if (phase == Root.LIQUID && isGas(component)) return lawCoefficient(component, pressure, scratch);
        double value = inner.logFugacityCoefficient(phase, innerIndex[component], scratch.inner);
        if (phase == Root.VAPOR) return value;
        value -= DeterministicMath.log(moles);
        // An amine's fugacity is that of what no gas binds, a strong acid's salt with it.
        return amine[component] ? value + DeterministicMath.log(scratch.law.molecular(master[component]) / scratch.totals[master[component]]) : value;
    }

    @Override public V3FugacityResult fugacity(double temperatureKelvin, double pressurePascal, double[] composition, Root phase,
            V3ThermoWorkspace workspace) {
        phase = Objects.requireNonNull(phase, "phase");
        Scratch scratch = scratch(workspace);
        normalize(composition, workspace.normalizedOverall);
        double moles = evaluate(temperatureKelvin, pressurePascal, workspace.normalizedOverall, phase, scratch);
        double[] logFugacity = workspace.logK;
        for (int component = 0; component < logFugacity.length; component++) {
            logFugacity[component] = logFugacityCoefficient(component, pressurePascal, moles, phase, scratch);
        }
        var root = scratch.inner.prSession;
        return new V3FugacityResult(phase, logFugacity, root.compressibilityFactor(phase),
                moles * inner.phaseMolarEnthalpy(temperatureKelvin, scratch.normalized, phase, scratch.inner),
                root.physicalRootCount(phase), root.rootSeparation(phase));
    }

    @Override public double molarEnthalpy(double temperatureKelvin, double pressurePascal, double[] composition, Root phase,
            V3ThermoWorkspace workspace) {
        phase = Objects.requireNonNull(phase, "phase");
        Scratch scratch = scratch(workspace);
        normalize(composition, workspace.normalizedOverall);
        double moles = evaluate(temperatureKelvin, pressurePascal, workspace.normalizedOverall, phase, scratch);
        return moles * inner.phaseMolarEnthalpy(temperatureKelvin, scratch.normalized, phase, scratch.inner);
    }

    @Override public double liquidDensityKgPerCubicMetre(double temperatureKelvin, double[] publicLiquidFlows, V3ThermoWorkspace workspace) {
        Scratch scratch = scratch(workspace);
        split(temperatureKelvin, publicLiquidFlows, Arrays.stream(publicLiquidFlows).sum(), scratch);
        return inner.liquidDensityKgPerCubicMetre(temperatureKelvin, scratch.amounts, scratch.inner);
    }

    /** The truncated flash is the PR78 model's alone; a chemistry column never asks a cutoff. */
    @Override public V3FlashResult flashTP(double temperatureKelvin, double pressurePascal, double[] overallComposition,
            TraceTruncationPolicy policy, V3ThermoWorkspace workspace, Runnable checkpoint) {
        if (policy.cutoffMoleFraction() != 0.0) throw new IllegalArgumentException("V3 chemistry takes no stage-trace cutoff");
        checkpoint.run();
        return flashTP(temperatureKelvin, pressurePascal, overallComposition, workspace);
    }

    /**
     * The split of a mixture at a temperature and a pressure on this model's own fugacities. A phase is known by its role: the
     * liquid is the aqueous one, whose coefficients come from the chemistry, the vapour the other one, whose coefficients are the
     * cubic's at its own composition; which root the cubic returns decides nothing. A feed of less than {@link #AQUEOUS} water and amine
     * is therefore no liquid, and one of more, at a density of water ({@link #DENSE}), no vapour.
     *
     * <p>The feed is a liquid where the first vapour over it ({@code y ~ z K}, solved on its own composition) sums to less than
     * one, a vapour where the first liquid under it ({@code x ~ z / K}) does; between them the split is Newton on ln K, whose
     * vapour share is the Rachford-Rice root held between 0 and 1. A split that settles without one of its phases is that phase's
     * test. A first phase that ends on the feed's own composition is no phase. Nothing else decides a phase: a mixture on which no
     * test settles is refused. Newton rather than substitution: a rich solution's fugacities rise with up to the eighth power of its loading, and substitution
     * then diverges. A feed without water and amine is a vapour and asks nothing of the law. The model has one liquid: a feed's
     * oil is split off before it.</p>
     *
     * @throws V3ThermoException for a mixture of amine without water, which has no chemistry, and for one no start solves
     */
    @Override public V3FlashResult flashTP(double temperatureKelvin, double pressurePascal, double[] overallComposition,
            V3ThermoWorkspace workspace) {
        Scratch scratch = scratch(workspace);
        double[] overall = new double[basis.componentCount()];
        normalize(overallComposition, overall);
        if (!(overall[water] > 0.0) && waterAndAmine(overall) > 0.0) {
            throw new V3ThermoException(V3ThermoException.Code.DOMAIN, Root.LIQUID, "V3 water chemistry needs water: this mixture holds none");
        }
        return new Flash(temperatureKelvin, pressurePascal, overall, scratch).solve();
    }

    /**
     * Equations {@code u = g(u)} in the logarithms {@code u} of one number a component: the residual {@code g(u) - u} into
     * {@code out}, its largest entry back.
     */
    private interface Equations {
        double residual(double[] u, double[] out);
    }

    /** One flash; its arrays hold the fed components alone, except the two phases, which are on the axis. */
    private final class Flash {
        private final double temperature, pressure;
        private final double[] overall;
        private final Scratch scratch;
        private final int[] fed;
        private final double[] liquid, vapor, normal, logLiquid, logVapor, logFeed, k;
        private double vaporFraction;
        private int iterations;
        /** The water and amine a split's liquid keeps on its way; a second round lets it pass through less. */
        private double leastSolvent;
        /** Whether a split settled without its liquid, or without its vapour. */
        private boolean driedUp, dissolved;
        private V3ThermoException refused;

        private Flash(double temperature, double pressure, double[] overall, Scratch scratch) {
            this.temperature = temperature;
            this.pressure = pressure;
            this.overall = overall;
            this.scratch = scratch;
            this.fed = java.util.stream.IntStream.range(0, overall.length).filter(c -> overall[c] > 0.0).toArray();
            this.liquid = new double[overall.length];
            this.vapor = new double[overall.length];
            this.normal = new double[overall.length];
            this.logLiquid = new double[fed.length];
            this.logVapor = new double[fed.length];
            this.logFeed = new double[fed.length];
            this.k = new double[fed.length];
            for (int i = 0; i < fed.length; i++) logFeed[i] = DeterministicMath.log(overall[fed[i]]);
        }

        private V3FlashResult solve() {
            double solvent = waterAndAmine(overall);
            if (!(solvent > 0.0)) return onePhase(Root.VAPOR);
            FirstPhase bubble = firstVapour();
            boolean mayBeLiquid = solvent >= AQUEOUS;
            if (mayBeLiquid && (bubble.found ? bubble.sum <= 1.0 : standsOverItsBubble())) return onePhase(Root.LIQUID);
            FirstPhase drop = firstLiquid();
            if (drop.found && drop.sum <= 1.0) return onePhase(Root.VAPOR);
            List<double[]> starts = starts(drop, bubble);
            for (double least : new double[] {AQUEOUS, 0.0}) {
                leastSolvent = least;
                for (double[] start : starts) if (split(start.clone())) return result();
            }
            // A split that settled with one phase is the answer where the other's test did not settle or found it at the edge.
            if (driedUp && (!drop.found || drop.sum < 1.0 + FLASH_EDGE)) return onePhase(Root.VAPOR);
            if (mayBeLiquid && dissolved && (!bubble.found || bubble.sum < 1.0 + FLASH_EDGE)) return onePhase(Root.LIQUID);
            throw new V3ThermoException(V3ThermoException.Code.FLASH_NONCONVERGENCE, null, "V3 water flash did not converge", refused);
        }

        /** The starts of a split, each the split's own near its end of the band: the nearer end first, those of {@link #firstSolution} last. */
        private List<double[]> starts(FirstPhase drop, FirstPhase bubble) {
            List<double[]> starts = new ArrayList<>(), late = drop.solution ? new ArrayList<>() : starts;
            if (drop.found) late.add(drop.logRatios);
            if (bubble.found) starts.add(drop.found && bubble.sum < drop.sum ? 0 : starts.size(), bubble.logRatios);
            // Far inside the band the other phase's own composition is nearer than its fugacities.
            if (drop.found) late.add(drop.composed);
            if (bubble.found) starts.add(bubble.composed);
            try {
                starts.add(ofASplit());
            } catch (V3ThermoException noStart) {
                refused = noStart;
            }
            if (late != starts) starts.addAll(late);
            return starts;
        }

        /**
         * The first phase of the other kind beside the feed: its amounts {@code W} solve {@code ln W_i + ln phi_i(W) = ln z_i +
         * ln phi_i(z)} and their sum says whether it forms. {@code found} is false where the trial does not settle or ends on the
         * feed itself. {@code logRatios} are ln K of the feed and those amounts, {@code composed}
         * of the feed and the phase's composition; {@code solution} marks one of {@link Flash#firstSolution}.
         */
        private record FirstPhase(boolean found, double sum, double[] logRatios, double[] composed, boolean solution) {
            private static final FirstPhase NONE = new FirstPhase(false, Double.NaN, null, null, false);
        }

        /**
         * Whether a feed over which {@link #firstVapour} does not settle stands over its bubble pressure. At a high pressure a solution of
         * little gas has no vapour: it would be steam, which is there a liquid. The test is then asked at {@link #OVER_THE_BUBBLE} times the
         * solution's partial pressures over an ideal gas, where that is less than the feed's: a solution over which no vapour forms there is
         * a liquid, and more pressure keeps it one.
         */
        private boolean standsOverItsBubble() {
            double partial = 0.0;
            for (int i = 0; i < fed.length; i++) partial += overall[fed[i]] * DeterministicMath.exp(logLiquid[i]) * pressure;
            if (!(OVER_THE_BUBBLE * partial < pressure)) return false;
            FirstPhase lower = new Flash(temperature, OVER_THE_BUBBLE * partial, overall, scratch).firstVapour();
            return lower.found && lower.sum <= 1.0;
        }

        /** The first vapour over the feed as a liquid, from the law's fugacities over an ideal gas. */
        private FirstPhase firstVapour() {
            Arrays.fill(logLiquid, Double.NaN);
            try {
                coefficients(overall, Root.LIQUID, logLiquid);
            } catch (V3ThermoException noLiquid) {
                refused = noLiquid;
                return FirstPhase.NONE;
            }
            double[] start = new double[fed.length];
            for (int i = 0; i < start.length; i++) start[i] = logFeed[i] + logLiquid[i];
            return firstPhase(start, logLiquid.clone(), vapor, Root.VAPOR, logVapor);
        }

        /** The first liquid under the feed as a vapour, from the feed's water and amine with as much gas as a solution holds. */
        private FirstPhase firstLiquid() {
            double[] fixed, start = new double[fed.length];
            try {
                coefficients(overall, Root.VAPOR, logVapor);
                fixed = logVapor.clone();
                double[] solvent = solvent();
                coefficients(solvent, Root.LIQUID, logLiquid);
                double[] normal = new double[solvent.length];
                normalize(solvent, normal);
                double dissolved = 0.0;
                for (int i = 0; i < start.length; i++) if (fed[i] == water) dissolved = logFeed[i] + fixed[i] - logLiquid[i] - DeterministicMath.log(normal[water]);
                for (int i = 0; i < start.length; i++) {
                    boolean held = normal[fed[i]] > 0.0 && isGas(fed[i]);
                    start[i] = held ? dissolved + DeterministicMath.log(normal[fed[i]]) : logFeed[i] + fixed[i] - logLiquid[i];
                }
            } catch (V3ThermoException noStart) {
                refused = noStart;
                return FirstPhase.NONE;
            }
            FirstPhase drop = firstPhase(start.clone(), fixed, liquid, Root.LIQUID, logLiquid);
            return drop.found ? drop : firstSolution(start, fixed);
        }

        /**
         * The first liquid where {@link #firstLiquid} does not settle. Under a gas far drier than its dew point that one holds gas at the
         * feed's fugacity over the sum: past any solution, where the law and the cubic jump. This one holds the gas at the feed's own
         * fugacity, and its water and its amine have the feed's over one common number, the sum back. It is the least of the liquid's
         * distance from the feed's tangent plane per mole of water and amine, not per mole of all, and the two have one sign.
         */
        private FirstPhase firstSolution(double[] start, double[] fixed) {
            Equations equations = (u, out) -> {
                if (!(solution(u) > 0.0)) return Double.POSITIVE_INFINITY;
                coefficients(liquid, Root.LIQUID, logLiquid);
                return largest(out, i -> logFeed[i] + fixed[i] - logLiquid[i] - u[i]);
            };
            double gas = 0.0;
            for (int i = 0; i < start.length; i++) if (!isSolvent(fed[i])) gas += DeterministicMath.exp(start[i]);
            double less = DeterministicMath.log(Math.min(1.0, STARTING_SHARE / gas));
            for (int i = 0; i < start.length; i++) if (!isSolvent(fed[i])) start[i] += less;
            try {
                if (!newton(start, equations)) return FirstPhase.NONE;
            } catch (V3ThermoException unavailable) {
                refused = unavailable;
                return FirstPhase.NONE;
            }
            double share = solution(start), sum = 0.0, apart = 0.0;
            if (share < AQUEOUS) return FirstPhase.NONE;
            for (int i = 0; i < start.length; i++) if (isSolvent(fed[i])) sum += DeterministicMath.exp(start[i]);
            sum /= share;
            double[] ratios = new double[fed.length], composed = new double[fed.length];
            for (int i = 0; i < ratios.length; i++) {
                ratios[i] = logFeed[i] - start[i];
                composed[i] = isSolvent(fed[i]) ? ratios[i] + DeterministicMath.log(sum) : ratios[i];
                apart = Math.max(apart, Math.abs(composed[i]));
            }
            return apart < COLLAPSED ? FirstPhase.NONE : new FirstPhase(true, sum, ratios, composed, true);
        }

        /**
         * The liquid whose gases have the mole fractions {@code exp(u)} and whose rest is water and amine in the ratio of theirs; that
         * rest back, not above 0 where the gases leave none.
         */
        private double solution(double[] u) {
            double gas = 0.0, solvent = 0.0;
            for (int i = 0; i < u.length; i++) {
                liquid[fed[i]] = DeterministicMath.exp(u[i]);
                if (isSolvent(fed[i])) solvent += liquid[fed[i]]; else gas += liquid[fed[i]];
            }
            double share = 1.0 - gas;
            for (int component : fed) if (isSolvent(component)) liquid[component] *= share / solvent;
            return share;
        }

        private boolean isSolvent(int component) { return component == water || amine[component]; }

        private FirstPhase firstPhase(double[] amounts, double[] fixed, double[] composition, Root phase, double[] coefficients) {
            Equations equations = (u, out) -> {
                trial(u, composition);
                coefficients(composition, phase, coefficients);
                return largest(out, i -> logFeed[i] + fixed[i] - coefficients[i] - u[i]);
            };
            try {
                if (!newton(amounts, equations)) return FirstPhase.NONE;
            } catch (V3ThermoException unavailable) {
                refused = unavailable;
                return FirstPhase.NONE;
            }
            double sign = phase == Root.VAPOR ? 1.0 : -1.0, apart = 0.0, sum = 0.0;
            double[] ratios = new double[fed.length];
            for (int i = 0; i < ratios.length; i++) {
                sum += DeterministicMath.exp(amounts[i]);
                ratios[i] = sign * (amounts[i] - logFeed[i]);
                apart = Math.max(apart, Math.abs(ratios[i]));
            }
            double shift = sign * DeterministicMath.log(sum);
            return apart < COLLAPSED ? FirstPhase.NONE
                    : new FirstPhase(true, sum, ratios, Arrays.stream(ratios).map(ratio -> ratio - shift).toArray(), false);
        }

        /** The composition of the amounts {@code exp(u)}. */
        private void trial(double[] u, double[] composition) {
            double greatest = Double.NEGATIVE_INFINITY;
            for (double value : u) greatest = Math.max(greatest, value);
            for (int i = 0; i < u.length; i++) composition[fed[i]] = DeterministicMath.exp(Math.max(u[i] - greatest, -600.0));
            normalize(composition, composition);
        }

        /** The feed's water and amine with as much of the law's gases as a solution holds. */
        private double[] solvent() {
            double[] solvent = new double[overall.length];
            double kept = keptGas();
            for (int c = 0; c < solvent.length; c++) if (isSolvent(c)) solvent[c] = overall[c]; else if (isGas(c)) solvent[c] = kept * overall[c];
            return solvent;
        }

        private double keptGas() {
            double held = 0.0;
            for (int c = 0; c < overall.length; c++) if (isGas(c)) held += overall[c];
            return Math.min(1.0, startingGas(overall) / Math.max(held, Double.MIN_NORMAL));
        }

        /**
         * ln K of a split whose liquid is {@link #solvent} and whose vapour is the rest of the gas: the law's gases take the K of
         * that split, the others their K over that liquid.
         */
        private double[] ofASplit() {
            double[] solvent = solvent();
            double kept = keptGas(), held = Arrays.stream(solvent).sum();
            coefficients(solvent, Root.LIQUID, logLiquid);
            // The vapour is read without the feed's water, with which a wet feed at a high pressure is no vapour.
            double[] rest = overall.clone();
            for (int component : fed) if (isSolvent(component)) rest[component] = 0.0; else if (isGas(component)) rest[component] -= solvent[component];
            coefficients(Arrays.stream(rest).sum() > 0.0 ? rest : overall, Root.VAPOR, logVapor);
            double[] u = new double[fed.length];
            for (int i = 0; i < fed.length; i++) {
                u[i] = isGas(fed[i]) && kept > 0.0 && kept < 1.0 ? DeterministicMath.log((1.0 - kept) / kept * held / (1.0 - held)) : logLiquid[i] - logVapor[i];
            }
            return u;
        }

        /** The split from {@code u = ln K}; false where it does not settle, ends with both phases on the feed or with only one phase. */
        private boolean split(double[] u) {
            Equations equations = (at, out) -> {
                phases(at);
                // The liquid is the aqueous one: a step to a gas in its place is refused.
                if (waterAndAmine(liquid) < leastSolvent) return Double.POSITIVE_INFINITY;
                coefficients(liquid, Root.LIQUID, logLiquid);
                coefficients(vapor, Root.VAPOR, logVapor);
                return largest(out, i -> logLiquid[i] - logVapor[i] - at[i]);
            };
            try {
                if (!newton(u, equations)) return false;
            } catch (V3ThermoException unavailable) {
                refused = unavailable;
                return false;
            }
            double apart = 0.0;
            for (double value : u) apart = Math.max(apart, Math.abs(value));
            if (apart < COLLAPSED || waterAndAmine(liquid) < AQUEOUS) return false;
            driedUp |= vaporFraction == 1.0;
            dissolved |= vaporFraction == 0.0;
            return vaporFraction > 0.0 && vaporFraction < 1.0;
        }

        private double largest(double[] out, java.util.function.IntToDoubleFunction entry) {
            double largest = 0.0;
            for (int i = 0; i < out.length; i++) {
                out[i] = entry.applyAsDouble(i);
                largest = Double.isFinite(out[i]) ? Math.max(largest, Math.abs(out[i])) : Double.POSITIVE_INFINITY;
            }
            return largest;
        }

        /** Newton from {@code u}, which it moves; false where it stalls above the closure. */
        private boolean newton(double[] u, Equations equations) {
            int n = fed.length;
            double[] residual = new double[n], trial = new double[n], next = new double[n];
            double norm = equations.residual(u, residual);
            if (!Double.isFinite(norm)) return false;
            int stalls = 0;
            for (int iteration = 1; iteration <= FLASH_ITERATIONS; iteration++) {
                if (norm <= FLASH_CLOSURE) return true;
                iterations++;
                double[][] matrix = new double[n][n + 1];
                for (int j = 0; j < n; j++) {
                    System.arraycopy(u, 0, trial, 0, n);
                    double difference = FLASH_DIFFERENCE;
                    trial[j] += difference;
                    // A probe over the edge of the phase says nothing of the slope: it goes the other way.
                    if (!Double.isFinite(equations.residual(trial, next))) {
                        difference = -FLASH_DIFFERENCE;
                        trial[j] = u[j] + difference;
                        if (!Double.isFinite(equations.residual(trial, next))) return false;
                    }
                    for (int i = 0; i < n; i++) matrix[i][j] = (next[i] - residual[i]) / difference;
                }
                for (int i = 0; i < n; i++) matrix[i][n] = -residual[i];
                double[] step = eliminate(matrix);
                double longest = 0.0;
                for (double value : step) longest = Math.max(longest, Math.abs(value));
                if (!Double.isFinite(longest)) return false;
                double fraction = Math.min(1.0, FLASH_MAXIMUM_STEP / Math.max(longest, Double.MIN_NORMAL));
                boolean lower = false;
                for (int halving = 0; halving <= FLASH_HALVINGS && !lower; halving++, fraction *= 0.5) {
                    for (int i = 0; i < n; i++) trial[i] = u[i] + fraction * step[i];
                    double trialNorm;
                    try {
                        trialNorm = equations.residual(trial, next);
                    } catch (V3ThermoException outside) {
                        continue;
                    }
                    if (!(trialNorm < norm)) continue;
                    lower = true;
                    norm = trialNorm;
                    System.arraycopy(trial, 0, u, 0, n);
                    System.arraycopy(next, 0, residual, 0, n);
                }
                if (lower) continue;
                norm = equations.residual(u, residual);
                if (norm <= FLASH_STALLED_CLOSURE) return true;
                if (++stalls > FLASH_STALLS) return false;
                // The cubic's root appears or goes between two compositions there, and no step lowers the residual across the jump:
                // a few substitutions, which ask nothing of the slope, cross it.
                for (int pass = 0; pass < FLASH_SUBSTITUTIONS; pass++) {
                    for (int i = 0; i < n; i++) u[i] += Math.clamp(residual[i], -FLASH_MAXIMUM_STEP, FLASH_MAXIMUM_STEP);
                    norm = equations.residual(u, residual);
                    if (!Double.isFinite(norm)) return false;
                }
            }
            return norm <= FLASH_STALLED_CLOSURE;
        }

        private void coefficients(double[] composition, Root phase, double[] out) {
            normalize(composition, normal);
            double moles = evaluate(temperature, pressure, normal, phase, scratch);
            if (phase == Root.VAPOR && waterAndAmine(normal) >= AQUEOUS && scratch.inner.prSession.compressibilityFactor(phase) < DENSE) {
                throw new V3ThermoException(V3ThermoException.Code.DOMAIN, Root.VAPOR, "V3 water flash: a vapour as dense as water");
            }
            for (int i = 0; i < out.length; i++) out[i] = logFugacityCoefficient(fed[i], pressure, moles, phase, scratch);
        }

        private void phases(double[] u) {
            double atLiquid = -1.0, atVapor = 1.0;
            for (int i = 0; i < u.length; i++) {
                k[i] = DeterministicMath.exp(Math.clamp(u[i], -600.0, 600.0));
                atLiquid += overall[fed[i]] * k[i];
                atVapor -= overall[fed[i]] / k[i];
            }
            boolean mostlyVapor = split(0.5, false) > 0.0;
            double share = atLiquid <= 0.0 || atVapor >= 0.0 ? 0.0 : share(mostlyVapor);
            if (atLiquid <= 0.0) mostlyVapor = false; else if (atVapor >= 0.0) mostlyVapor = true;
            vaporFraction = mostlyVapor ? 1.0 - share : share;
            for (int i = 0; i < u.length; i++) {
                liquid[fed[i]] = overall[fed[i]] / (mostlyVapor ? k[i] + share * (1.0 - k[i]) : 1.0 + share * (k[i] - 1.0));
                vapor[fed[i]] = k[i] * liquid[fed[i]];
            }
            normalize(liquid, liquid);
            normalize(vapor, vapor);
        }

        /** Rachford and Rice's sum at a share of the liquid or of the vapour: vapour's fractions less the liquid's. */
        private double split(double share, boolean ofLiquid) {
            double value = 0.0;
            for (int i = 0; i < k.length; i++) value += overall[fed[i]] * (k[i] - 1.0) / (ofLiquid ? k[i] + share * (1.0 - k[i]) : 1.0 + share * (k[i] - 1.0));
            return value;
        }

        /**
         * The share of the smaller phase, the root of {@link #split}: Newton inside a bracket, to rounding. The smaller one, since a
         * dry gas's drop is a millionth of it and holds all its amine: one less the vapour's share would lose its digits.
         */
        private double share(boolean ofLiquid) {
            double low = 0.0, high = 0.5, share = 0.25;
            for (int iteration = 0; iteration < 200; iteration++) {
                double value = 0.0, slope = 0.0;
                for (int i = 0; i < k.length; i++) {
                    double shift = ofLiquid ? 1.0 - k[i] : k[i] - 1.0, term = shift / ((ofLiquid ? k[i] : 1.0) + share * shift);
                    value += overall[fed[i]] * term;
                    slope -= overall[fed[i]] * term * term;
                }
                if (value > 0.0) low = share; else high = share;
                double newton = share - value / slope, next = newton > low && newton < high ? newton : 0.5 * (low + high);
                if (Math.abs(next - share) <= 1.0e-16 * share) return next;
                share = next;
            }
            return share;
        }

        private V3FlashResult onePhase(Root phase) {
            vaporFraction = phase == Root.VAPOR ? 1.0 : 0.0;
            System.arraycopy(overall, 0, phase == Root.VAPOR ? vapor : liquid, 0, overall.length);
            return result();
        }

        private V3FlashResult result() {
            double liquidEnthalpy = vaporFraction == 1.0 ? 0.0 : enthalpy(liquid, Root.LIQUID);
            double vaporEnthalpy = vaporFraction == 0.0 ? 0.0 : enthalpy(vapor, Root.VAPOR);
            if (vaporFraction == 0.0) return V3FlashResult.liquid(iterations, liquid, liquidEnthalpy, "water flash: liquid");
            if (vaporFraction == 1.0) return V3FlashResult.vapor(iterations, vapor, vaporEnthalpy, "water flash: vapor");
            return V3FlashResult.twoPhase(iterations, vaporFraction, liquid, vapor,
                    (1.0 - vaporFraction) * liquidEnthalpy + vaporFraction * vaporEnthalpy, "water flash: two phases");
        }

        private double enthalpy(double[] composition, Root phase) {
            double moles = evaluate(temperature, pressure, composition, phase, scratch);
            return moles * inner.phaseMolarEnthalpy(temperature, scratch.normalized, phase, scratch.inner);
        }
    }

    /** Gauss elimination with row pivots of an n by n + 1 matrix; entries that are not finite reach the caller as such. */
    private static double[] eliminate(double[][] a) {
        int n = a.length;
        for (int column = 0; column < n; column++) {
            int pivot = column;
            for (int row = column + 1; row < n; row++) if (Math.abs(a[row][column]) > Math.abs(a[pivot][column])) pivot = row;
            double[] swap = a[column];
            a[column] = a[pivot];
            a[pivot] = swap;
            for (int row = column + 1; row < n; row++) {
                double factor = a[row][column] / a[column][column];
                for (int entry = column; entry <= n; entry++) a[row][entry] -= factor * a[column][entry];
            }
        }
        double[] solution = new double[n];
        for (int row = n - 1; row >= 0; row--) {
            double value = a[row][n];
            for (int column = row + 1; column < n; column++) value -= a[row][column] * solution[column];
            solution[row] = value / a[row][row];
        }
        return solution;
    }

    private static void normalize(double[] composition, double[] output) {
        if (composition == null || composition.length != output.length) {
            throw new IllegalArgumentException("V3 composition dimension differs from the component basis");
        }
        double total = 0.0;
        for (double value : composition) {
            if (!Double.isFinite(value) || value < 0.0) throw new IllegalArgumentException("V3 composition must be finite and nonnegative");
            total += value;
        }
        if (!Double.isFinite(total) || total <= 0.0) throw new IllegalArgumentException("V3 composition has no material");
        for (int component = 0; component < output.length; component++) output[component] = composition[component] / total;
    }

    final Scratch scratch(V3ThermoWorkspace workspace) {
        Scratch scratch = Objects.requireNonNull(workspace, "workspace").aqueous;
        if (scratch == null || scratch.owner != this) throw new IllegalArgumentException("V3 thermodynamic workspace belongs to another model");
        return scratch;
    }
}
