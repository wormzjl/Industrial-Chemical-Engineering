package com.wormzjl.icheme.science.catalyst;

import com.wormzjl.icheme.science.math.DeterministicMath;
import java.util.List;
import java.util.Objects;

/**
 * One bed section's wear over one step (batch 2026-12-12-catalyst-records, K2.7; CATALYST_REACTOR_PLAN.md 3.3): the metals the oil
 * lays down, the asphaltenes it converts, the coke, sintering and sulfiding. The loop body of the law check's {@code life}
 * ({@code tools/catalyst-law/law.mjs}), pinned by its fixture's {@code wear} case. SI; no rounding (an item carries its
 * slice's state exact). The oil's viscosity and the rate constants are arguments: this class calls no property and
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
     * toward its level, never above the open pore volume; the hours counted. The deposit is held to the pore volume open in
     * {@code state} at this step's own oil: {@code pass} may have been made for less oil or an earlier state (final review
     * FR-22), and what the pores cannot take is not laid.
     */
    public static CatalystState lay(Pellet pellet, CatalystState state, List<MetalClass> classes, Pass pass, Conditions c) {
        double mouthShare = state.mouthShare();
        if (mouthShare == 0) { mouthShare = 1; for (double s : pass.effectiveness()) mouthShare = Math.min(mouthShare, s); }
        double mouth = state.mouthMetal(), nickel = state.nickel(), vanadium = state.vanadium();
        double want = 0;
        for (double removed : pass.removed()) want += removed * c.oil();
        double room = Math.max(0, open(pellet, state)) / SULFIDE_VOLUME, fits = want > room ? room / want : 1;
        for (int q = 0; q < classes.size(); q++) {
            double laid = pass.removed()[q] * c.oil() * fits;
            mouth += laid * Math.min(1, mouthShare / pass.effectiveness()[q]);
            if (classes.get(q).metal() == Metal.NICKEL) nickel += laid; else vanadium += laid;
        }
        var laid = new CatalystState(state.coke(), nickel, vanadium, mouth, mouthShare, state.sintered(), state.sulfided(), state.processHours(), state.reduced());
        double coke = CokeLaw.step(state.coke(), c.cokeLevel(), c.hours(), open(pellet, laid));
        return new CatalystState(coke, nickel, vanadium, mouth, mouthShare, state.sintered(), state.sulfided(), state.processHours() + c.hours(), state.reduced());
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
        return new CatalystState(state.coke(), state.nickel(), state.vanadium(), state.mouthMetal(), state.mouthShare(), 1 - left, state.sulfided(), state.processHours(), state.reduced());
    }

    /** A sulfided share change and the sulfur it took from the gas (kg per kg of catalyst; negative: given back). */
    public record Sulfiding(CatalystState state, double sulfur) {}

    /**
     * Sulfiding over {@code hours} at {@code kelvin}: above {@link #SULFIDING_KELVIN} with hydrogen sulfide in the gas the
     * sulfided share rises toward 1 with {@link #SULFIDING_HOURS}, taking {@link #sulfurDemand} per share; in hot gas without
     * it the share falls with {@link #UNSULFIDING_HOURS}, giving the sulfur back and leaving the metal reduced
     * ({@link CatalystState#sulfidedTo}).
     */
    public static Sulfiding sulfide(CatalystState state, double sulfurDemand, boolean hydrogenSulfide, double kelvin, double hours) {
        if (!(kelvin > SULFIDING_KELVIN)) return new Sulfiding(state, 0);
        double share = hydrogenSulfide ? 1 - (1 - state.sulfided()) * DeterministicMath.exp(-hours / SULFIDING_HOURS)
                : state.sulfided() * DeterministicMath.exp(-hours / UNSULFIDING_HOURS);
        return new Sulfiding(state.sulfidedTo(share), (share - state.sulfided()) * sulfurDemand);
    }

    /**
     * The sulfur a fully sulfided catalyst of {@code design} holds, kg per kg: two per base metal atom (MoS2, WS2) and one
     * per promoter atom (stated, no source: NiS and CoS taken for Ni3S2 and Co9S8). Noble metals hold none.
     */
    public static double sulfurDemand(CatalystDesign design, CatalystCatalog catalog) {
        return sulfurByRole(design, catalog).total();
    }

    /** The sulfur a fully sulfided catalyst holds, kg per kg, on its base metal ({@code base}) and on its promoter ({@code promoter}). */
    public record SulfurHeld(double base, double promoter) {
        public double total() { return base + promoter; }
    }

    /** {@link #sulfurDemand} by role: the base metal's sulfur and the promoter's. */
    public static SulfurHeld sulfurByRole(CatalystDesign design, CatalystCatalog catalog) {
        double base = 0, promoter = 0;
        for (var loading : design.loadings()) {
            var phase = catalog.phases().get(loading.phase());
            if (phase == null) throw new IllegalArgumentException("phases: unknown catalyst phase " + loading.phase());
            switch (phase.role()) {
                case BASE -> base += 2 * loading.massShare() / phase.molarMass();
                case PROMOTER -> promoter += loading.massShare() / phase.molarMass();
                case NOBLE -> { }
            }
        }
        return new SulfurHeld(base * SULFUR, promoter * SULFUR);
    }

    /** Hydrogen's, oxygen's and carbon's atomic masses, kg/mol: the bookkeeping's (sulfur's is {@link #SULFUR}). */
    public static final double HYDROGEN_ATOM = .001008, OXYGEN_ATOM = .015999, CARBON_ATOM = .012011;

    /**
     * A conversion of a zone's catalyst for the ledger (W3.5, W3.6): {@code made} the gases made, mol by compound id, signed
     * (consumed below 0); {@code solid} the change of the catalyst's own mass, kg (coke and sulfur leaving below 0, the oxide's
     * oxygen arriving above 0), so the gases' mass made plus {@code solid} is 0.
     */
    public record Conversion(java.util.Map<String, Double> made, double solid) {
        public Conversion { made = java.util.Map.copyOf(made); }
    }

    /**
     * The gases of sulfiding a zone of {@code catalystKilograms} from the sulfided share {@code from} to {@code to}, its full
     * sulfur {@code held}. A rise turns the oxides to sulfides: on the base metal MoO3 + 2 H2S + H2 → MoS2 + 3 H2O (per sulfur
     * atom one hydrogen sulfide and half a hydrogen taken, one and a half water made, one and a half oxygen atoms leaving the
     * solid); on the promoter NiO + H2S → NiS + H2O. A fall in hot gas without hydrogen sulfide gives the sulfur back as
     * hydrogen sulfide on hydrogen (S + H2 → H2S per atom), the metal left reduced; the base and promoter fall alike.
     */
    public static Conversion sulfiding(SulfurHeld held, double from, double to, double catalystKilograms) {
        double d = to - from;
        var made = new java.util.TreeMap<String, Double>();
        if (d == 0 || catalystKilograms == 0) return new Conversion(made, 0);
        double base = held.base() * catalystKilograms * d / SULFUR, promoter = held.promoter() * catalystKilograms * d / SULFUR;
        double solid;
        if (d > 0) {
            made.put("HydrogenSulfide", -(base + promoter));
            made.put("Hydrogen", -.5 * base);
            made.put("Water", 1.5 * base + promoter);
            solid = (base + promoter) * SULFUR - (1.5 * base + promoter) * OXYGEN_ATOM;
        } else {
            double s = -(base + promoter);
            made.put("Hydrogen", -s);
            made.put("HydrogenSulfide", s);
            solid = -s * SULFUR;
        }
        return new Conversion(made, solid);
    }

    /**
     * {@link #sulfiding(SulfurHeld, double, double, double)} of a zone in {@code from}, its sulfided share moved to {@code to}
     * (its state then {@link CatalystState#sulfidedTo}). A rise takes the reduced metal first: Mo + 2 H2S → MoS2 + 2 H2 and
     * Ni + H2S → NiS + H2, per sulfur atom one hydrogen sulfide taken and one hydrogen made, no water and no oxygen, since a
     * strip left the metal with none (final review FR-15); the oxide after it, as there.
     */
    public static Conversion sulfiding(SulfurHeld held, CatalystState from, double to, double catalystKilograms) {
        double metal = Math.min(from.reduced(), to - from.sulfided());
        if (!(metal > 0) || catalystKilograms == 0) return sulfiding(held, from.sulfided(), to, catalystKilograms);
        double sulfur = held.total() * catalystKilograms * metal / SULFUR;
        // all of the rise on reduced metal: no oxide part at all, not a rounding of one
        double oxide = to - from.sulfided() - metal;
        var rest = oxide > 0 ? sulfiding(held, 0, oxide, catalystKilograms) : new Conversion(java.util.Map.of(), 0);
        var made = new java.util.TreeMap<>(rest.made());
        made.merge("HydrogenSulfide", -sulfur, Double::sum);
        made.merge("Hydrogen", sulfur, Double::sum);
        return new Conversion(made, rest.solid() + sulfur * SULFUR);
    }

    /** A zone's step: its state after it, and the gases its sulfiding took or gave ({@link #sulfiding}). */
    public record ZoneStep(CatalystState state, Conversion sulfiding) {}

    /**
     * One zone of {@code catalystKilograms}, one step of the unit's cadence (W3.4 to W3.6, for {@code ReactorOperation}):
     * {@code pass} and {@code solved} are the zone's from the cycle's bed solve (its deposit rates, made for {@code solved.hours()});
     * the step lasts {@code hours} process hours, the oil scaled to it. The metals and the coke laid ({@link #lay}), then
     * sintering ({@link #sinter}) and sulfiding ({@link #sulfide}) at the zone's temperature {@code solved.kelvin()}, with
     * {@code hydrogenSulfide} in the gas or not.
     */
    public static ZoneStep zoneStep(Pellet pellet, CatalystState state, List<MetalClass> classes, Pass pass, Conditions solved, double hours,
                                    boolean hydrogenSulfide, SulfurHeld held, double catalystKilograms) {
        if (!(hours >= 0) || !(solved.hours() > 0)) throw new IllegalArgumentException("zone step: hours at least 0 on a solve of hours above 0");
        var c = solved;
        if (hours != solved.hours()) {
            double scale = hours / solved.hours();
            c = new Conditions(c.kelvin(), c.viscosity(), c.wet(), c.residence(), c.oil() * scale, hours, c.cokeLevel(), c.cokeReference(), c.vanadium(), c.nickel(),
                    c.asphaltenes(), c.clusterDiameter());
        }
        var laid = lay(pellet, state, classes, pass, c);
        var sintered = sinter(pellet, laid, c.kelvin(), hours);
        var sulfided = sulfide(sintered, held.total(), hydrogenSulfide, c.kelvin(), hours);
        return new ZoneStep(sulfided.state(), sulfiding(held, sintered, sulfided.state().sulfided(), catalystKilograms));
    }
}
