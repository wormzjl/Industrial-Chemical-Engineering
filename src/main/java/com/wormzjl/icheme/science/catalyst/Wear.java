package com.wormzjl.icheme.science.catalyst;

import com.wormzjl.icheme.science.math.DeterministicMath;
import java.util.List;
import java.util.Objects;

/**
 * One bed section's wear over one step (batch 2026-12-12-catalyst-records, K2.7; CATALYST_REACTOR_PLAN.md 3.3): the metals the oil
 * lays down, the asphaltenes it converts, the coke, sintering and sulfiding. The loop body of the law check's {@code life}
 * ({@code tools/catalyst-law/law.mjs}), pinned by its fixture's {@code wear} case. SI; no rounding (an item's state is
 * rounded by the item codec). The oil's viscosity and the rate constants are arguments: this class calls no property and
 * reads no record.
 *
 * <p>A step is {@link #pass} (what the bed section removes from the oil passing it, the deposit never above the open pore volume:
 * a metal the pores cannot take stays in the oil) followed by {@link #lay} (the state after the step).
 */
public final class Wear {
    private Wear() {}

    /** The metals' sulfides' volume per kg of metal, m³/kg: V2S3 and NiS at 3 g/cm³, V:Ni 3:1 (READ, Newson 1975: 0.615 cm³/g). */
    public static final double SULFIDE_VOLUME = .615e-3;
    /** Coke's density, kg/m³ (READ: Newson 1.0 g/cm³). */
    public static final double COKE_DENSITY = 1000;
    /** The least effectiveness a class's shell is counted with. */
    public static final double SHELL_FLOOR = 1e-3;
    /** The metals' and the asphaltenes' reference temperature, K (380 °C). */
    public static final double METALS_KELVIN = 653.15;
    /** Sulfiding starts above this temperature, K (about 230 °C, plan 3.3). */
    public static final double SULFIDING_KELVIN = 503.15;
    /** Sulfiding's time constant with hydrogen sulfide in the gas, and the loss's without it, h (stated, no source). */
    public static final double SULFIDING_HOURS = 10, UNSULFIDING_HOURS = 1000;
    /** Sintering above the limit temperature: the rate per 100 h for each 50 K above it, first order in what is unsintered (stated, no source). */
    public static final double SINTER_KELVIN = 50, SINTER_HOURS = 100;
    /** Sulfur's molar mass, kg/mol. */
    public static final double SULFUR = .032065;

    /** Nickel or vanadium. */
    public enum Metal { NICKEL, VANADIUM }

    /**
     * A class of metal carriers: its metal, its share of the oil's nickel and vanadium, its carriers' diameter (m), and whether
     * it is carried in the asphaltenes (then it leaves only as they convert, at the asphaltenes' rate).
     */
    public record MetalClass(Metal metal, double share, double diameter, boolean asphaltene) {
        public MetalClass { Objects.requireNonNull(metal); }
    }

    /**
     * A first-order constant at the reference temperature: m³ per kg of catalyst per s per unit of the pellet's
     * {@code demetallation} sites, with its activation energy (J/mol) and reference temperature (K).
     */
    public record Rate(double constant, double activation, double referenceKelvin) {
        /** The constant at {@code kelvin} on {@code sites}. */
        public double at(double kelvin, double sites) {
            return constant * DeterministicMath.exp(-activation / CokeLaw.GAS_CONSTANT * (1 / kelvin - 1 / referenceKelvin)) * sites;
        }
    }

    /**
     * What a bed section works on in a step: {@code kelvin}; the oil's {@code viscosity} (Pa s); the share of the rate a partly wetted
     * bed keeps ({@code wet}); the oil's {@code residence} on the bed section (kg of catalyst × s per m³ of oil); the kg of oil
     * per kg of the bed section's catalyst over the step ({@code oil}); the step's {@code hours}; the coke {@code cokeLevel} and its
     * {@code cokeReference} (kg/kg); the free metals' rates by metal ({@code vanadium}, {@code nickel}), the asphaltenes' rate
     * ({@code asphaltenes}) and their clusters' diameter (m).
     */
    public record Conditions(double kelvin, double viscosity, double wet, double residence, double oil, double hours, double cokeLevel,
                             double cokeReference, Rate vanadium, Rate nickel, Rate asphaltenes, double clusterDiameter) {}

    /**
     * What one step's oil left on the bed section: each class's metal removed (kg per kg of oil), its effectiveness (at least
     * {@link #SHELL_FLOOR}, at most 1), the share of the asphaltenes the bed section leaves in the oil, the activity it worked at.
     */
    public record Pass(double[] removed, double[] effectiveness, double asphaltenesLeft, Activity activity) {}

    /**
     * The bed section in {@code state} meeting oil whose classes carry {@code metal} (kg per kg of oil, by class). The deposit fits
     * in the open pore volume: where it would not, every class is scaled down alike and the rest stays in the oil.
     */
    public static Pass pass(Pellet pellet, CatalystState state, List<MetalClass> classes, double[] metal, Conditions c) {
        var activity = Activity.of(pellet, state, c.cokeReference());
        double kA = c.asphaltenes().at(c.kelvin(), activity.metalSites());
        double deA = PoreDiffusion.effective(PoreDiffusion.bulk(c.kelvin(), c.viscosity(), c.clusterDiameter()), pellet, c.clusterDiameter(), activity.mouthPore());
        double etA = PoreDiffusion.effectiveness(pellet, kA, deA);
        double asphaltenesLeft = DeterministicMath.exp(-kA * etA * c.wet() * c.residence());
        int n = classes.size();
        double[] removed = new double[n], shell = new double[n];
        double want = 0;
        for (int q = 0; q < n; q++) {
            var k = classes.get(q);
            double constant = k.asphaltene() ? kA : (k.metal() == Metal.VANADIUM ? c.vanadium() : c.nickel()).at(c.kelvin(), activity.metalSites());
            double de = PoreDiffusion.effective(PoreDiffusion.bulk(c.kelvin(), c.viscosity(), k.diameter()), pellet, k.diameter(), activity.mouthPore());
            double et = PoreDiffusion.effectiveness(pellet, constant, de);
            shell[q] = Math.min(1, Math.max(SHELL_FLOOR, et));
            removed[q] = et <= 0 ? 0 : metal[q] * (1 - DeterministicMath.exp(-constant * et * c.wet() * c.residence()));
            want += removed[q];
        }
        double room = Math.max(0, open(pellet, state)) / (SULFIDE_VOLUME * c.oil());
        if (want > room) for (int q = 0; q < n; q++) removed[q] = removed[q] * room / want;
        return new Pass(removed, shell, asphaltenesLeft, activity);
    }

    /**
     * The bed section's state after the step: the mouth layer's share set on the first step (the thinnest shell a class reaches);
     * each class's deposit laid over its own shell, the mouth layer taking its share of each; the metals by metal; the coke
     * toward its level, never above the open pore volume; the hours counted.
     */
    public static CatalystState lay(Pellet pellet, CatalystState state, List<MetalClass> classes, Pass pass, Conditions c) {
        double mouthShare = state.mouthShare();
        if (mouthShare == 0) { mouthShare = 1; for (double s : pass.effectiveness()) mouthShare = Math.min(mouthShare, s); }
        double mouth = state.mouthMetal(), nickel = state.nickel(), vanadium = state.vanadium();
        for (int q = 0; q < classes.size(); q++) {
            double laid = pass.removed()[q] * c.oil();
            mouth += laid * Math.min(1, mouthShare / pass.effectiveness()[q]);
            if (classes.get(q).metal() == Metal.NICKEL) nickel += laid; else vanadium += laid;
        }
        var laid = new CatalystState(state.coke(), nickel, vanadium, mouth, mouthShare, state.sintered(), state.sulfided(), state.processHours());
        double coke = CokeLaw.step(state.coke(), c.cokeLevel(), c.hours(), open(pellet, laid));
        return new CatalystState(coke, nickel, vanadium, mouth, mouthShare, state.sintered(), state.sulfided(), state.processHours() + c.hours());
    }

    /** A step: the bed section's state after it, what it removed, and what each class carries on (kg per kg of oil). */
    public record Step(CatalystState state, Pass pass, double[] notRemoved) {}

    /**
     * One step of the bed section in {@code state} meeting oil whose classes carry {@code metal}: {@link #pass} then {@link #lay}.
     * What the bed section did not remove (the oil's metal less the deposit, the pores' refusal included) is returned to carry on.
     */
    public static Step step(Pellet pellet, CatalystState state, List<MetalClass> classes, double[] metal, Conditions c) {
        var pass = pass(pellet, state, classes, metal, c);
        double[] left = new double[metal.length];
        for (int q = 0; q < metal.length; q++) left[q] = metal[q] - pass.removed()[q];
        return new Step(lay(pellet, state, classes, pass, c), pass, left);
    }

    /** The pore volume still open in {@code state}, m³/kg: the pellet's less the metals' sulfides and the coke. */
    public static double open(Pellet pellet, CatalystState state) {
        return pellet.poreVolume() - state.metal() * SULFIDE_VOLUME - state.coke() / COKE_DENSITY;
    }

    /**
     * Sintering over {@code hours} at {@code kelvin}: above the pellet's limit temperature the unsintered share falls first
     * order at (T − limit) / {@link #SINTER_KELVIN} per {@link #SINTER_HOURS}; never reversed.
     */
    public static CatalystState sinter(Pellet pellet, CatalystState state, double kelvin, double hours) {
        if (!(kelvin > pellet.limitKelvin())) return state;
        double left = (1 - state.sintered()) * DeterministicMath.exp(-(kelvin - pellet.limitKelvin()) / SINTER_KELVIN * hours / SINTER_HOURS);
        return new CatalystState(state.coke(), state.nickel(), state.vanadium(), state.mouthMetal(), state.mouthShare(), 1 - left, state.sulfided(), state.processHours());
    }

    /** A sulfided share change and the sulfur it took from the gas (kg per kg of catalyst; negative: given back). */
    public record Sulfiding(CatalystState state, double sulfur) {}

    /**
     * Sulfiding over {@code hours} at {@code kelvin}: above {@link #SULFIDING_KELVIN} with hydrogen sulfide in the gas the
     * sulfided share rises toward 1 with {@link #SULFIDING_HOURS}, taking {@link #sulfurDemand} per share; in hot gas without
     * it the share falls with {@link #UNSULFIDING_HOURS}, giving the sulfur back.
     */
    public static Sulfiding sulfide(CatalystState state, double sulfurDemand, boolean hydrogenSulfide, double kelvin, double hours) {
        if (!(kelvin > SULFIDING_KELVIN)) return new Sulfiding(state, 0);
        double share = hydrogenSulfide ? 1 - (1 - state.sulfided()) * DeterministicMath.exp(-hours / SULFIDING_HOURS)
                : state.sulfided() * DeterministicMath.exp(-hours / UNSULFIDING_HOURS);
        var next = new CatalystState(state.coke(), state.nickel(), state.vanadium(), state.mouthMetal(), state.mouthShare(), state.sintered(), share, state.processHours());
        return new Sulfiding(next, (share - state.sulfided()) * sulfurDemand);
    }

    /**
     * The sulfur a fully sulfided catalyst of {@code design} holds, kg per kg: two per base metal atom (MoS2, WS2) and one
     * per promoter atom (stated, no source: NiS and CoS taken for Ni3S2 and Co9S8). Noble metals hold none.
     */
    public static double sulfurDemand(CatalystDesign design, CatalystCatalog catalog) {
        double moles = 0;
        for (var loading : design.loadings()) {
            var phase = catalog.phases().get(loading.phase());
            if (phase == null) throw new IllegalArgumentException("phases: unknown catalyst phase " + loading.phase());
            moles += switch (phase.role()) {
                case BASE -> 2 * loading.massShare() / phase.molarMass();
                case PROMOTER -> loading.massShare() / phase.molarMass();
                case NOBLE -> 0;
            };
        }
        return moles * SULFUR;
    }
}
