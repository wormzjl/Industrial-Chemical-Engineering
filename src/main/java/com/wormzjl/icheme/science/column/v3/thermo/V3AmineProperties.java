package com.wormzjl.icheme.science.column.v3.thermo;

import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.solute.AmineLaw;
import com.wormzjl.icheme.science.solute.AmineLaw.Species;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import com.wormzjl.icheme.science.thermo.TraceTruncationPolicy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * The property model of an aqueous amine column (package C2 of batch 2026-12-25-amine-absorption, plan D3). Its axis holds
 * apparent components: water, one amine, the total carbon dioxide, the total hydrogen sulfide and other gases.
 *
 * <p>Vapour: the PR78 model of the package. Liquid: {@link AmineLaw} splits each acid gas into its molecular and its bound
 * part and gives its fugacity; every other component's fugacity, the enthalpy, the root and the density are the PR78 model's
 * on the true composition, where the bound part stands as the amine's two bound compounds, the ones the network's streams
 * carry. A fugacity coefficient is per apparent mole fraction, {@code ln phi_i = ln(f_i / (x_i P))}, and the enthalpy per
 * apparent mole, so the column's equations are those of any other model. The heat of absorption is the difference between the
 * bound compounds' enthalpy and their parts'; none is added. As on every column the cubic's enthalpy stands without the
 * network's correction of water to the steam tables ({@code WaterShare}: 69 to 82 J per mole of liquid water, 40 to 120 °C).</p>
 *
 * <p>A liquid whose speciation the law does not settle is a {@link V3ThermoException}, a rejected trial of the caller, never a
 * value. Above the law's interaction cap (9.0, 6.35 and 8.40 mol of MEA, DEA and MDEA per kg of water) its fugacities are
 * continuous and their slope in the amine is not: a difference taken across the cap mixes the two slopes.</p>
 *
 * <p>No derivatives: the block Jacobian probes the model. The model holds no mutable state; the scratch is in the workspace.</p>
 */
public final class V3AmineProperties implements V3ColumnProperties {
    /** Identifies the split of {@link #split} and the law's reading beside the law's own parameters. */
    static final String REVISION = "amine-apparent-r1";
    private static final double WATER_KG_PER_MOL = 0.0180153;
    /**
     * The least water the law reads: this mole fraction, and so much that a gas is at most this molality, ten times what any
     * solution holds (the interactions grow with the molality without bound). Under it the state gets a notice.
     */
    static final double MINIMUM_WATER_FRACTION = 1.0e-6, MAXIMUM_GAS_MOLALITY = 100.0;
    /** A gas below this share of the amine, and an amine below this molality, is read there: their coefficients stay finite. */
    private static final double TRACE = 1.0e-14;
    /** The flash: its closure in ln K, the one it accepts where rounding stops it, its iterations and its largest step. */
    private static final double FLASH_CLOSURE = 1.0e-12, FLASH_STALLED_CLOSURE = 1.0e-11, FLASH_MAXIMUM_STEP = 4.0;
    private static final int FLASH_ITERATIONS = 80, FLASH_HALVINGS = 12;
    private static final double FLASH_DIFFERENCE = 1.0e-6;
    /** The acid gas per amine in the liquid of the flash's second start. */
    private static final double SPLIT_LOADING = 0.5;

    private final V3PengRobinsonThermo inner;
    private final AmineLaw.Amine law;
    private final double strongAnionPerAmine;
    private final V3ComponentBasis basis;
    /** Each axis component's place in the inner model's list. */
    private final int[] innerIndex;
    /** Axis places of the four reacting components; -1 for a gas the axis lacks. */
    private final int water, amine, carbonDioxide, hydrogenSulfide;
    /** Inner places of the two bound compounds. */
    private final int boundCarbonDioxide, boundHydrogenSulfide;
    private final String datasetRevision;

    private V3AmineProperties(V3PengRobinsonThermo inner, V3ComponentBasis basis, V3Chemistry chemistry) {
        this.inner = inner;
        this.basis = basis;
        this.law = law(chemistry.amineId());
        this.strongAnionPerAmine = chemistry.strongAnionPerAmine();
        List<String> axis = basis.componentIds(), held = inner.componentBasis().componentIds();
        innerIndex = axis.stream().mapToInt(id -> place(held, id)).toArray();
        water = axis.indexOf("Water");
        amine = axis.indexOf(chemistry.amineId());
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
        boolean namesWater = catalog.requirePackage(input.packageId()).components().contains("Water");
        List<String> held = new ArrayList<>(input.componentBasis().componentIds());
        if (!namesWater) held.remove("Water");
        held.add(V3Chemistry.boundCarbonDioxide(chemistry.amineId()));
        held.add(V3Chemistry.boundHydrogenSulfide(chemistry.amineId()));
        MaterialCatalog view = catalog.restrict(input.packageId(), held).withWater(input.packageId());
        return new V3AmineProperties(V3PengRobinsonThermo.onCatalog(view, input.packageId()), input.componentBasis(), chemistry);
    }

    private static AmineLaw.Amine law(String amineId) {
        return switch (amineId) {
            case "Monoethanolamine" -> AmineLaw.MEA;
            case "Diethanolamine" -> AmineLaw.DEA;
            case "Methyldiethanolamine" -> AmineLaw.MDEA;
            default -> throw new IllegalArgumentException("V3 chemistry has no law for the amine " + amineId);
        };
    }

    private static int place(List<String> held, String id) {
        int place = held.indexOf(id);
        if (place < 0) throw new IllegalArgumentException("V3 chemistry: the package holds no " + id);
        return place;
    }

    /** The scratch of one solve: the inner model's workspace, the law's state and the compositions on the inner list. */
    static final class Scratch {
        private final V3AmineProperties owner;
        final V3ThermoWorkspace inner;
        final AmineLaw.State state = new AmineLaw.State();
        /** The true amounts of the last liquid, and a normalised composition, on the inner list. */
        final double[] amounts, normalized;
        /** Of the last liquid: the share of the amine that is free, and each gas's molality as the law read it. */
        double freeAmineShare, carbonMolality, sulfurMolality, waterKilograms;

        private Scratch(V3AmineProperties owner) {
            this.owner = owner;
            this.inner = owner.inner.newWorkspace();
            this.amounts = new double[owner.inner.componentBasis().componentCount()];
            this.normalized = new double[amounts.length];
        }
    }

    @Override public String datasetRevision() { return datasetRevision; }
    @Override public List<String> advisoryEvidence() { return inner.advisoryEvidence(); }
    @Override public double minimumPressurePascal() { return inner.minimumPressurePascal(); }
    @Override public double maximumPressurePascal() { return inner.maximumPressurePascal(); }
    @Override public V3ComponentBasis componentBasis() { return basis; }
    @Override public V3ThermoWorkspace newWorkspace() { return new V3ThermoWorkspace(new Scratch(this), basis.componentCount()); }

    @Override public double componentMolecularWeightKgPerMol(int publicComponent) {
        return inner.componentMolecularWeightKgPerMol(innerIndex[publicComponent]);
    }

    @Override public boolean outsideDataRange(double temperatureKelvin, double pressurePascal) {
        return inner.outsideDataRange(temperatureKelvin, pressurePascal)
                || temperatureKelvin < AmineLaw.MINIMUM_KELVIN || temperatureKelvin > AmineLaw.MAXIMUM_KELVIN;
    }

    @Override public String liquidNotice(double temperatureKelvin, double[] publicLiquidFlows, V3ThermoWorkspace workspace) {
        Scratch scratch = scratch(workspace);
        double total = Arrays.stream(publicLiquidFlows).sum();
        split(temperatureKelvin, publicLiquidFlows, total, scratch);
        if (scratch.waterKilograms > publicLiquidFlows[water] * WATER_KG_PER_MOL) return "holds too little water for the amine's chemistry";
        return scratch.state.outsideRange ? "holds a liquid outside the data of the amine's chemistry" : null;
    }

    /**
     * The true amounts of a liquid of apparent amounts {@code x} (any basis; {@code total} their sum) into the scratch, on
     * the inner list: the one conversion between the axis and the network's compounds.
     *
     * <p>With {@code s = (AmH + AmCOO) / (AmH + AmCOO + H)} the bound carbon dioxide is {@code s (HCO3 + CO3 + AmCOO)}, the
     * bound sulfide {@code s HS} and the free amine {@code Am + s (AmCOO + CO3 + OH + strong anion)}; the charge balance
     * makes the free and the bound amine the whole of it. No term is a difference, so none is ever negative, and an ion that
     * only the hydrogen ion balances (a gas in water without amine) counts as molecular gas. {@code s} is 1 to about 1e-8
     * wherever there is amine.</p>
     */
    private void split(double temperature, double[] x, double total, Scratch scratch) {
        double gases = Math.max(carbonDioxide < 0 ? 0.0 : x[carbonDioxide], hydrogenSulfide < 0 ? 0.0 : x[hydrogenSulfide]);
        double kilograms = Math.max(Math.max(x[water], MINIMUM_WATER_FRACTION * total) * WATER_KG_PER_MOL, gases / MAXIMUM_GAS_MOLALITY);
        double amineTotal = Math.max(x[amine] / kilograms, TRACE), trace = TRACE * Math.max(amineTotal, 1.0);
        double carbon = carbonDioxide < 0 ? 0.0 : Math.max(x[carbonDioxide] / kilograms, trace);
        double sulfur = hydrogenSulfide < 0 ? 0.0 : Math.max(x[hydrogenSulfide] / kilograms, trace);
        double strongAnion = strongAnionPerAmine * amineTotal;
        AmineLaw.State state = scratch.state;
        AmineLaw.solve(law, temperature, amineTotal, carbon, sulfur, strongAnion, state);
        if (!state.converged) {
            throw new V3ThermoException(V3ThermoException.Code.DOMAIN, Root.LIQUID, "V3 amine chemistry does not settle for this liquid");
        }

        double paired = state.molality(Species.PROTONATED_AMINE) + state.molality(Species.CARBAMATE);
        double hydrogen = state.molality(Species.HYDROGEN_ION), s = paired / (paired + hydrogen), rest = hydrogen / (paired + hydrogen);
        double carbamate = state.molality(Species.CARBAMATE), carbonate = state.molality(Species.CARBONATE);
        double carbonIons = state.molality(Species.BICARBONATE) + carbonate + carbamate, sulfurIons = state.molality(Species.BISULFIDE);
        scratch.freeAmineShare = (state.molality(Species.AMINE)
                + s * (carbamate + carbonate + state.molality(Species.HYDROXIDE) + strongAnion)) / amineTotal;
        scratch.carbonMolality = carbon;
        scratch.sulfurMolality = sulfur;
        scratch.waterKilograms = kilograms;

        double[] amounts = scratch.amounts;
        Arrays.fill(amounts, 0.0);
        for (int component = 0; component < x.length; component++) amounts[innerIndex[component]] = x[component];
        amounts[innerIndex[amine]] = x[amine] * scratch.freeAmineShare;
        if (carbonDioxide >= 0) {
            double gas = x[carbonDioxide] / carbon;
            amounts[boundCarbonDioxide] = gas * s * carbonIons;
            amounts[innerIndex[carbonDioxide]] = gas * (state.molality(Species.CARBON_DIOXIDE) + rest * carbonIons);
        }
        if (hydrogenSulfide >= 0) {
            double gas = x[hydrogenSulfide] / sulfur;
            amounts[boundHydrogenSulfide] = gas * s * sulfurIons;
            amounts[innerIndex[hydrogenSulfide]] = gas * (state.molality(Species.HYDROGEN_SULFIDE) + rest * sulfurIons);
        }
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
        if (phase == Root.LIQUID) {
            if (component == carbonDioxide) return gas(scratch.state.carbonDioxidePascal, scratch.carbonMolality, pressure, scratch);
            if (component == hydrogenSulfide) return gas(scratch.state.hydrogenSulfidePascal, scratch.sulfurMolality, pressure, scratch);
        }
        double value = inner.logFugacityCoefficient(phase, innerIndex[component], scratch.inner);
        if (phase == Root.VAPOR) return value;
        value -= DeterministicMath.log(moles);
        return component == amine ? value + DeterministicMath.log(scratch.freeAmineShare) : value;
    }

    /** The law's fugacity over the mole fraction it was read at and the pressure. */
    private static double gas(double fugacity, double molality, double pressure, Scratch scratch) {
        return DeterministicMath.log(fugacity / (molality * scratch.waterKilograms * pressure));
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
     * The split of a mixture at a temperature and a pressure on this model's own fugacities: Newton on ln K, whose vapour
     * share is the Rachford-Rice root held between 0 and 1. A share of 0 with {@code sum z K <= 1} is a liquid, a share of 1
     * with {@code sum z / K <= 1} a vapour. Newton rather than substitution: a rich solution's fugacities rise with up to the
     * eighth power of its loading, and substitution then diverges. It starts from the K of the feed taken as the
     * liquid; where Newton stalls or the law refuses a liquid, from those of a lean liquid, then from the split a mostly gaseous
     * feed makes, whose liquid the law accepts ({@code Flash.ofASplit}).
     *
     * @throws V3ThermoException for a mixture without water, which has no chemistry, and for one no start solves
     */
    @Override public V3FlashResult flashTP(double temperatureKelvin, double pressurePascal, double[] overallComposition,
            V3ThermoWorkspace workspace) {
        Scratch scratch = scratch(workspace);
        double[] overall = new double[basis.componentCount()];
        normalize(overallComposition, overall);
        if (!(overall[water] > 0.0)) {
            throw new V3ThermoException(V3ThermoException.Code.DOMAIN, Root.LIQUID, "V3 amine chemistry needs water: this mixture holds none");
        }
        V3ThermoException failure = null;
        for (int start = 0; start < 3; start++) {
            try {
                Flash flash = new Flash(temperatureKelvin, pressurePascal, overall, scratch);
                double[] volatilities = start == 0 ? flash.volatilities(overall) : start == 1 ? flash.ofALeanLiquid() : flash.ofASplit();
                if (flash.solve(volatilities)) return flash.result();
            } catch (V3ThermoException unavailable) {
                failure = unavailable;
            }
        }
        throw new V3ThermoException(V3ThermoException.Code.FLASH_NONCONVERGENCE, null, "V3 amine flash did not converge", failure);
    }

    /** One flash; its arrays hold the fed components alone, except the two phases, which are on the axis. */
    private final class Flash {
        private final double temperature, pressure;
        private final double[] overall;
        private final Scratch scratch;
        private final int[] fed;
        private final double[] liquid, vapor, logLiquid, logVapor, k;
        private double vaporFraction;
        private int iterations;

        private Flash(double temperature, double pressure, double[] overall, Scratch scratch) {
            this.temperature = temperature;
            this.pressure = pressure;
            this.overall = overall;
            this.scratch = scratch;
            this.fed = java.util.stream.IntStream.range(0, overall.length).filter(c -> overall[c] > 0.0).toArray();
            this.liquid = new double[overall.length];
            this.vapor = new double[overall.length];
            this.logLiquid = new double[fed.length];
            this.logVapor = new double[fed.length];
            this.k = new double[fed.length];
        }

        /** ln K of the feed's water and amine with a ten-thousandth of its gas: the start of a feed that is mostly vapour. */
        private double[] ofALeanLiquid() {
            double[] lean = overall.clone();
            for (int component = 0; component < lean.length; component++) if (component != water && component != amine) lean[component] *= 1.0e-4;
            return volatilities(lean);
        }

        /**
         * ln K of a split: the liquid is the water and the amine with acid gas up to half a mole per mole of amine, the rest of
         * the gas is vapour. The acid gases take the K of that split, the others their K over that liquid.
         */
        private double[] ofASplit() {
            double[] solvent = new double[overall.length];
            solvent[water] = overall[water];
            solvent[amine] = overall[amine];
            double gases = acidGas(overall), kept = Math.min(1.0, SPLIT_LOADING * overall[amine] / Math.max(gases, Double.MIN_NORMAL));
            for (int gas : new int[] {carbonDioxide, hydrogenSulfide}) if (gas >= 0) solvent[gas] = kept * overall[gas];
            double held = Arrays.stream(solvent).sum();
            double[] u = volatilities(solvent);
            for (int i = 0; i < fed.length; i++) {
                boolean acid = fed[i] == carbonDioxide || fed[i] == hydrogenSulfide;
                if (acid && kept > 0.0 && kept < 1.0) u[i] = DeterministicMath.log((1.0 - kept) / kept * held / (1.0 - held));
            }
            return u;
        }

        private double acidGas(double[] x) {
            return (carbonDioxide < 0 ? 0.0 : x[carbonDioxide]) + (hydrogenSulfide < 0 ? 0.0 : x[hydrogenSulfide]);
        }

        /** ln K of {@code solvent}, of any total, against the feed as a vapour. */
        private double[] volatilities(double[] solvent) {
            double[] liquidStart = new double[solvent.length];
            normalize(solvent, liquidStart);
            coefficients(liquidStart, Root.LIQUID, logLiquid);
            coefficients(overall, Root.VAPOR, logVapor);
            double[] u = new double[fed.length];
            for (int i = 0; i < u.length; i++) u[i] = logLiquid[i] - logVapor[i];
            return u;
        }

        /** Newton on ln K from {@code u}, which it moves; false where it stalls above the closure. */
        private boolean solve(double[] u) {
            int n = fed.length;
            double[] residual = new double[n], trial = new double[n], next = new double[n];
            double norm = residual(u, residual);
            for (iterations = 1; iterations <= FLASH_ITERATIONS; iterations++) {
                if (norm <= FLASH_CLOSURE) return true;
                double[][] matrix = new double[n][n + 1];
                for (int j = 0; j < n; j++) {
                    System.arraycopy(u, 0, trial, 0, n);
                    trial[j] += FLASH_DIFFERENCE;
                    residual(trial, next);
                    for (int i = 0; i < n; i++) matrix[i][j] = (next[i] - residual[i]) / FLASH_DIFFERENCE;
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
                        trialNorm = residual(trial, next);
                    } catch (V3ThermoException outside) {
                        continue;
                    }
                    if (!(trialNorm < norm)) continue;
                    lower = true;
                    norm = trialNorm;
                    System.arraycopy(trial, 0, u, 0, n);
                    System.arraycopy(next, 0, residual, 0, n);
                }
                if (!lower) {
                    norm = residual(u, residual);
                    return norm <= FLASH_STALLED_CLOSURE;
                }
            }
            return false;
        }

        /** {@code ln phi^L(x) - ln phi^V(y) - u} on the phases {@code u = ln K} gives; its largest entry. */
        private double residual(double[] u, double[] out) {
            phases(u);
            coefficients(liquid, Root.LIQUID, logLiquid);
            coefficients(vapor, Root.VAPOR, logVapor);
            double largest = 0.0;
            for (int i = 0; i < out.length; i++) {
                out[i] = logLiquid[i] - logVapor[i] - u[i];
                largest = Double.isFinite(out[i]) ? Math.max(largest, Math.abs(out[i])) : Double.POSITIVE_INFINITY;
            }
            return largest;
        }

        private void coefficients(double[] composition, Root phase, double[] out) {
            double moles = evaluate(temperature, pressure, composition, phase, scratch);
            for (int i = 0; i < out.length; i++) out[i] = logFugacityCoefficient(fed[i], pressure, moles, phase, scratch);
        }

        private void phases(double[] u) {
            double atLiquid = -1.0, atVapor = 1.0;
            for (int i = 0; i < u.length; i++) {
                k[i] = DeterministicMath.exp(Math.clamp(u[i], -600.0, 600.0));
                atLiquid += overall[fed[i]] * k[i];
                atVapor -= overall[fed[i]] / k[i];
            }
            vaporFraction = atLiquid <= 0.0 ? 0.0 : atVapor >= 0.0 ? 1.0 : share();
            for (int i = 0; i < u.length; i++) {
                double z = overall[fed[i]];
                liquid[fed[i]] = vaporFraction == 1.0 ? z / k[i] : z / (1.0 + vaporFraction * (k[i] - 1.0));
                vapor[fed[i]] = vaporFraction == 1.0 ? z : k[i] * liquid[fed[i]];
            }
            normalize(liquid, liquid);
            normalize(vapor, vapor);
        }

        /** The Rachford-Rice root between 0 and 1: Newton inside a bracket, to rounding. */
        private double share() {
            double low = 0.0, high = 1.0, share = 0.5;
            for (int iteration = 0; iteration < 200; iteration++) {
                double value = 0.0, slope = 0.0;
                for (int i = 0; i < k.length; i++) {
                    double shift = k[i] - 1.0, term = shift / (1.0 + share * shift);
                    value += overall[fed[i]] * term;
                    slope -= overall[fed[i]] * term * term;
                }
                if (value > 0.0) low = share; else high = share;
                double newton = share - value / slope, next = newton > low && newton < high ? newton : 0.5 * (low + high);
                if (next == share || Math.abs(next - share) <= 1.0e-17) return next;
                share = next;
            }
            return share;
        }

        private V3FlashResult result() {
            double liquidEnthalpy = vaporFraction == 1.0 ? 0.0 : enthalpy(liquid, Root.LIQUID);
            double vaporEnthalpy = vaporFraction == 0.0 ? 0.0 : enthalpy(vapor, Root.VAPOR);
            if (vaporFraction == 0.0) return V3FlashResult.liquid(iterations, liquid, liquidEnthalpy, "amine flash: liquid");
            if (vaporFraction == 1.0) return V3FlashResult.vapor(iterations, vapor, vaporEnthalpy, "amine flash: vapor");
            return V3FlashResult.twoPhase(iterations, vaporFraction, liquid, vapor,
                    (1.0 - vaporFraction) * liquidEnthalpy + vaporFraction * vaporEnthalpy, "amine flash: two phases");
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

    private Scratch scratch(V3ThermoWorkspace workspace) {
        Scratch scratch = Objects.requireNonNull(workspace, "workspace").amine;
        if (scratch == null || scratch.owner != this) throw new IllegalArgumentException("V3 thermodynamic workspace belongs to another model");
        return scratch;
    }
}
