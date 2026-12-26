package com.wormzjl.icheme.science.reaction;

import java.util.*;

/**
 * A transformation record (kind {@code reactions}, batch 2026-11-16-solute-reaction-system, plan 7.1, WP4a): what it uses
 * and makes, by tag id with mass ratios in kg per kg of the first used tag, its rate law, the window it acts in and the
 * sites it acts at. Pure: no Minecraft type, no catalog; the catalog checks the tag ids against its tag axis.
 *
 * <p>Heat (plan 8.6, decisions D-r8 and D-r11): a record's {@code enthalpy} is {@code none}, or
 * {@code enthalpyJoulePerKg}, J taken out of the stock per kg of its first made tag where that tag becomes its solid
 * ({@code SoluteExchange}, WP4c; positive is endothermic). The tag pass books no heat.</p>
 */
public record Reaction(String id, String revision, String source, List<Use> uses, List<Make> makes, Law law, Window window, Set<Site> sites,
                       double enthalpyJoulePerKg) {
    public static final String ID_PATTERN = "[a-z][a-z0-9_]{0,63}";

    /** A record whose {@code enthalpy} is {@code none}. */
    public Reaction(String id, String revision, String source, List<Use> uses, List<Make> makes, Law law, Window window, Set<Site> sites) {
        this(id, revision, source, uses, makes, law, window, sites, 0);
    }

    public Reaction {
        if (!Double.isFinite(enthalpyJoulePerKg)) throw new IllegalArgumentException("enthalpy.joule_per_kg_made: must be finite, got " + enthalpyJoulePerKg);
        if (enthalpyJoulePerKg != 0 && (makes == null || makes.isEmpty())) throw new IllegalArgumentException("enthalpy: a heat per kg made needs a made tag");
        Objects.requireNonNull(id); Objects.requireNonNull(revision); Objects.requireNonNull(source); Objects.requireNonNull(law); Objects.requireNonNull(window);
        if (!id.matches(ID_PATTERN)) throw new IllegalArgumentException("id: expected " + ID_PATTERN + ", got " + id);
        uses = List.copyOf(uses); makes = List.copyOf(makes); sites = Set.copyOf(sites);
        // The speciation law moves no tag through the tag pass: its compound and ion are named in the law (WP4b-1).
        boolean ionisation = law instanceof Ionisation;
        if (ionisation && !makes.isEmpty()) throw new IllegalArgumentException("makes: an ionisation law makes no tags, got " + makes.size());
        // A salt's equilibrium (WP4d-1) uses its two gases' accounts, one mole of each, and makes no tag.
        if (law instanceof Equilibrium && !makes.isEmpty()) throw new IllegalArgumentException("makes: an equilibrium law makes no tags, got " + makes.size());
        // A compound's account (WPK-2) uses its one account tag and makes none: a vessel settles it into the compound.
        if (law instanceof Account && !makes.isEmpty()) throw new IllegalArgumentException("makes: an account law makes no tags, got " + makes.size());
        // A step of the combustion mechanism (CK-1) names its species in its law: it uses and makes no tag.
        boolean kinetic = law instanceof Kinetic;
        if (kinetic && !makes.isEmpty()) throw new IllegalArgumentException("makes: a kinetic law makes no tags, got " + makes.size());
        // The thermal cracking law (T1) names its compounds in its law: it uses and makes no tag.
        boolean cracking = law instanceof Cracking;
        if (cracking && !makes.isEmpty()) throw new IllegalArgumentException("makes: a cracking law makes no tags, got " + makes.size());
        // A catalytic law (K1) names its tags and compound in its law: it uses and makes none through the tag pass, and it
        // acts at the catalyst bed alone. Thermal cracking runs there too, as in every hot place, where its law states the
        // heat of the hydrogen it takes.
        boolean catalytic = law instanceof Catalytic;
        if (catalytic && !makes.isEmpty()) throw new IllegalArgumentException("makes: a catalytic law makes no tags, got " + makes.size());
        boolean bed = sites.contains(Site.CATALYST_BED);
        if (catalytic ? !bed || sites.size() != 1 : bed && !cracking)
            throw new IllegalArgumentException("sites: a catalytic law acts at catalyst_bed alone, and of the others only a cracking law acts there");
        if (law instanceof Cracking c && bed != c.heatJoulePerMoleHydrogen() > 0)
            throw new IllegalArgumentException("sites: a cracking law acts at catalyst_bed exactly where it states heat_joule_per_mole_hydrogen");
        // The amine's thermal loss (batch 2026-12-25-amine-absorption, L1) names its compound in its law and makes one tag of it,
        // kg for kg; a column's bottom runs it.
        boolean degradation = law instanceof Degradation;
        if (degradation && (makes.size() != 1 || makes.getFirst().ratio() != 1 || makes.getFirst().placement() != Placement.SAME))
            throw new IllegalArgumentException("makes: a degradation law makes one tag, kg for kg, on the same liquid");
        if (degradation && !sites.equals(Set.of(Site.COLUMN_BOTTOM))) throw new IllegalArgumentException("sites: a degradation law acts at column_bottom alone");
        int expected = ionisation || kinetic || cracking || catalytic || degradation ? 0 :law instanceof Equilibrium || law instanceof Transfer transfer && transfer.limit().isEmpty() ? 2 : 1;
        if (uses.size() != expected) throw new IllegalArgumentException("uses: a " + law.name() + " law uses " + expected + " tag" + (expected == 1 ? "" : "s") + ", got " + uses.size());
        if (expected > 0 && uses.getFirst().ratio() != 1) throw new IllegalArgumentException("uses: the first used tag's ratio is 1 (ratios are kg per kg of it), got " + uses.getFirst().ratio());
        var seen = new HashSet<String>();
        for (var use : uses) if (!seen.add(use.tag())) throw new IllegalArgumentException("uses: tag " + use.tag() + " twice");
        for (var make : makes) if (!seen.add(make.tag())) throw new IllegalArgumentException("makes: tag " + make.tag() + " is used or made twice");
        if (sites.isEmpty()) throw new IllegalArgumentException("sites: at least one site");
    }

    /** A used tag and its ratio, kg per kg of the first used tag. */
    public record Use(String tag, double ratio) {
        public Use {
            Objects.requireNonNull(tag);
            if (!(ratio > 0) || Double.isInfinite(ratio)) throw new IllegalArgumentException("ratio: must be finite and above 0, got " + ratio);
        }
    }

    /** Where a made tag sits (decision D-r7). */
    public enum Placement {
        /** On the carrier the first used tag sat on. */
        SAME,
        /** On the node's water if its scope holds any, else on its lightest cut that holds liquid (plan 8.2). */
        WATER_ELSE_LIGHTEST_CUT
    }

    /** A made tag, its ratio in kg per kg of the first used tag, and its placement. */
    public record Make(String tag, double ratio, Placement placement) {
        public Make {
            Objects.requireNonNull(tag); Objects.requireNonNull(placement);
            if (!(ratio > 0) || Double.isInfinite(ratio)) throw new IllegalArgumentException("ratio: must be finite and above 0, got " + ratio);
        }
    }

    /** The equipment classes a transformation acts at (plan 7.2). */
    public enum Site {
        VESSEL, HEAT_SIDE, COLUMN_BOTTOM,
        /** A trickle bed's catalyst (K1): a {@link Catalytic} law, or the oil's thermal {@link Cracking}, acts there, and the reactor's cycle runs it (K3, W2). */
        CATALYST_BED
    }

    /**
     * The window (decision D-r5): the temperature at or above {@code minimumKelvin} (0: none) and the phases that must be
     * present. {@code Reactions} (WP4b) evaluates it on a site's last committed state; the tag pass never reads it.
     */
    public record Window(double minimumKelvin, boolean oil, boolean freeWater, boolean gas, boolean freeWaterForbidden) {
        public Window {
            if (!(minimumKelvin >= 0) || Double.isInfinite(minimumKelvin)) throw new IllegalArgumentException("minimum_kelvin: must be finite and not negative, got " + minimumKelvin);
            if (freeWater && freeWaterForbidden) throw new IllegalArgumentException("free_water: required or forbidden, not both");
        }
        /** A window that forbids no phase ({@code freeWaterForbidden} false: WP4d-1 added it). */
        public Window(double minimumKelvin, boolean oil, boolean freeWater, boolean gas) { this(minimumKelvin, oil, freeWater, gas, false); }
    }

    /**
     * What a column's bottoms wait hot (batch 2026-12-25-amine-absorption, L1): {@code sump} s at the sump's normal level and
     * {@code kettles} s in the pools of the reboiler's kettles; {@code wear} the seconds of wear one second of the process counts for
     * (a year over the corrosion year's process hours).
     */
    public record Hold(double sump, double kettles, double wear) {
        public Hold {
            if (!(sump >= 0) || !(kettles >= 0) || !(wear > 0) || Double.isInfinite(sump + kettles + wear)) throw new IllegalArgumentException("Invalid hold " + sump + " s, " + kettles + " s, " + wear);
        }
    }

    /**
     * The rate law: one of three (plan 7.1), or the speciation law {@link Ionisation} (plan 7.4), a salt's
     * {@link Equilibrium} (plan 7.5) or a compound's {@link Account} (WPK-2), which are no rates.
     */
    public sealed interface Law permits FirstOrder, Transfer, ThresholdDeposit, Ionisation, Equilibrium, Account, Kinetic, Cracking, Catalytic, Degradation {
        /** The law's JSON name. */
        String name();

        /** The seconds of {@code hold} this law acts for in a column's bottom: those in the sump. */
        default double seconds(Hold hold) { return hold.sump(); }
    }

    /**
     * {@code kinetic} (batch 2026-11-16-solute-reaction-system, CK-1, COMBUSTION_PLAN.md section 3): a step of the combustion
     * and gasification mechanism, read by {@code science.combustion.Mechanism}; no site's term, no tag pass and no heat read
     * it. Its species are component ids with their stoichiometric coefficients (products above 0).
     *
     * <ul>
     * <li>A {@link Phase#GAS} step: {@code rate = constant T^temperatureExponent exp(-activationKelvin / T) Π c^order},
     * mol/(m³ s), a concentration in mol/m³; a reversible step runs backward at the same constant over its equilibrium
     * constant. {@code fittedFromKelvin}: the lowest temperature of the source's fit (a notice below it). One branch.
     * {@code mechanism} (T4; JSON {@code mechanism}, default {@code combustion}): {@link Mechanism#COMBUSTION} a step of the
     * combustion and gasification mechanism, {@link Mechanism#CRACKING} a light compound's thermal cracking step, which a hot
     * coil's plug marches ({@code science.reaction.CrackingPlug}) and no combustion reader sees.</li>
     * <li>A {@link Phase#SURFACE} step on the solid {@code solid} (one carbon per mole, not among the species):
     * {@code rate = constant exp(-activationKelvin / T) max(0, p - p*)}, mol of carbon per m² of exposed surface and second,
     * {@code p} the {@code driving} compound's partial pressure in bar, {@code p*} 0 unless {@code reversible}. Its one or
     * two branches: with two, the first takes {@code b / (1 + b)} of the rate, {@code b = branchConstant exp(-branchKelvin / T)}.</li>
     * </ul>
     */
    public record Kinetic(Phase phase, String solid, List<List<Species>> branches, double constant, double temperatureExponent, double activationKelvin,
                          List<Order> orders, boolean reversible, double fittedFromKelvin, String driving, double branchConstant, double branchKelvin,
                          Mechanism mechanism) implements Law {
        public enum Phase { GAS, SURFACE }
        /** Which set of steps a record belongs to (T4): saved by name, {@code combustion} where a record states none. */
        public enum Mechanism { COMBUSTION, CRACKING }
        /** A combustion step (the records before T4). */
        public Kinetic(Phase phase, String solid, List<List<Species>> branches, double constant, double temperatureExponent, double activationKelvin,
                       List<Order> orders, boolean reversible, double fittedFromKelvin, String driving, double branchConstant, double branchKelvin) {
            this(phase, solid, branches, constant, temperatureExponent, activationKelvin, orders, reversible, fittedFromKelvin, driving, branchConstant, branchKelvin, Mechanism.COMBUSTION);
        }
        /** Whether this is a combustion step. */
        public boolean combustion() { return mechanism == Mechanism.COMBUSTION; }
        /** A species and its stoichiometric coefficient, mol per mole of the step (of carbon, on a surface). */
        public record Species(String compound, double coefficient) {
            public Species {
                if (compound == null || compound.isEmpty()) throw new IllegalArgumentException("compound: a component id");
                if (!Double.isFinite(coefficient) || coefficient == 0) throw new IllegalArgumentException("coefficient: finite and not 0, got " + coefficient);
            }
        }
        /** A reactant's order in a gas step's rate. */
        public record Order(String compound, double order) {
            public Order {
                if (!(order > 0) || Double.isInfinite(order)) throw new IllegalArgumentException("order: above 0 and finite, got " + order);
            }
        }
        public Kinetic {
            Objects.requireNonNull(phase); Objects.requireNonNull(mechanism);
            if (mechanism == Mechanism.CRACKING && phase != Phase.GAS) throw new IllegalArgumentException("mechanism: a cracking step is a gas step");
            branches = branches.stream().map(List::copyOf).toList(); orders = List.copyOf(orders);
            if (!(constant > 0) || Double.isInfinite(constant)) throw new IllegalArgumentException((phase == Phase.GAS ? "pre_exponential" : "rate_mol_per_m2_second_bar") + ": above 0 and finite, got " + constant);
            if (!(activationKelvin > 0) || Double.isInfinite(activationKelvin)) throw new IllegalArgumentException("activation_kelvin: above 0 and finite, got " + activationKelvin);
            if (!Double.isFinite(temperatureExponent)) throw new IllegalArgumentException("temperature_exponent: finite, got " + temperatureExponent);
            if (branches.isEmpty() || branches.stream().anyMatch(List::isEmpty)) throw new IllegalArgumentException("species: at least one species");
            for (var branch : branches) {
                var seen = new HashSet<String>();
                for (var s : branch) if (!seen.add(s.compound())) throw new IllegalArgumentException("species: " + s.compound() + " twice");
            }
            if (phase == Phase.GAS) {
                if (solid != null) throw new IllegalArgumentException("solid: only a surface step names a solid");
                if (branches.size() != 1) throw new IllegalArgumentException("branches: only a surface step has branches");
                if (driving != null) throw new IllegalArgumentException("driving: only a surface step has a driving compound");
                if (!(fittedFromKelvin > 0) || Double.isInfinite(fittedFromKelvin)) throw new IllegalArgumentException("fitted_from_kelvin: above 0 and finite, got " + fittedFromKelvin);
                var seen = new HashSet<String>();
                for (var o : orders) {
                    if (!seen.add(o.compound())) throw new IllegalArgumentException("orders: " + o.compound() + " twice");
                    if (branches.getFirst().stream().noneMatch(s -> s.compound().equals(o.compound()) && s.coefficient() < 0))
                        throw new IllegalArgumentException("orders: " + o.compound() + " is no reactant");
                }
            } else {
                if (solid == null || solid.isEmpty()) throw new IllegalArgumentException("solid: a surface step names its solid");
                if (!orders.isEmpty()) throw new IllegalArgumentException("orders: a surface step is first order in its driving compound");
                if (temperatureExponent != 0) throw new IllegalArgumentException("temperature_exponent: a surface step has none");
                if (branches.size() > 2) throw new IllegalArgumentException("branches: one or two, got " + branches.size());
                if (branches.size() == 2 && (!(branchConstant > 0) || Double.isInfinite(branchConstant) || !(branchKelvin > 0) || Double.isInfinite(branchKelvin)))
                    throw new IllegalArgumentException("branch_ratio: pre_exponential and activation_kelvin above 0 and finite");
                // The driving compound is each branch's one gas reactant (p* is its pressure at equilibrium).
                for (var branch : branches) for (var s : branch)
                    if (s.coefficient() < 0 && !s.compound().equals(driving)) throw new IllegalArgumentException("driving: " + driving + " is no reactant, or " + s.compound() + " is a second one");
                for (var branch : branches) if (branch.stream().noneMatch(s -> s.compound().equals(driving) && s.coefficient() < 0)) throw new IllegalArgumentException("driving: " + driving + " is no reactant");
            }
        }
        @Override public String name() { return "kinetic"; }
    }

    /**
     * {@code degradation} (batch 2026-12-25-amine-absorption, L1; {@code LOSS_CORROSION_SOURCES.md}, law 1): an amine lost for good in
     * hot solvent, in proportion to the carbon dioxide it holds; hydrogen sulfide alone degrades nothing. The compound
     * {@code amine} becomes the record's one made tag, kg for kg. No tag pass and no site term reads it: a column's bottom runs
     * it in its own cycle, on the hot liquid of its sump and its reboiler's kettles, on the wear's clock.
     *
     * <p>The share lost per second is {@code ratePerSecond exp(-activationKelvin (1/T - 1/referenceKelvin)) min(a, loadingCap)
     * C^concentrationOrder}: {@code a} mol of carbon dioxide per mol of amine, {@code C} the amine's mol per litre
     * ({@code loadingCap} infinite for none).</p>
     */
    public record Degradation(String amine, double ratePerSecond, double referenceKelvin, double activationKelvin, double loadingCap,
                              int concentrationOrder) implements Law {
        public Degradation {
            if (amine == null || amine.isEmpty()) throw new IllegalArgumentException("amine: a component id");
            if (!(ratePerSecond > 0) || Double.isInfinite(ratePerSecond)) throw new IllegalArgumentException("rate_per_second: must be finite and above 0, got " + ratePerSecond);
            if (!(referenceKelvin > 0) || Double.isInfinite(referenceKelvin)) throw new IllegalArgumentException("reference_kelvin: must be finite and above 0, got " + referenceKelvin);
            if (!(activationKelvin > 0) || Double.isInfinite(activationKelvin)) throw new IllegalArgumentException("activation_kelvin: must be finite and above 0, got " + activationKelvin);
            if (!(loadingCap > 0)) throw new IllegalArgumentException("loading_cap: must be above 0, got " + loadingCap);
            if (concentrationOrder != 0 && concentrationOrder != 1) throw new IllegalArgumentException("concentration_order: 0 or 1, got " + concentrationOrder);
        }
        @Override public String name() { return "degradation"; }
        @Override public double seconds(Hold hold) { return (hold.sump() + hold.kettles()) * hold.wear(); }
        /** The share of the amine lost in {@code seconds} at {@code kelvin}, {@code loading} and {@code molPerLitre}, 0 to 1. */
        public double lost(double kelvin, double loading, double molPerLitre, double seconds) {
            if (!(kelvin > 0) || !(loading > 0) || !(molPerLitre > 0) || !(seconds > 0)) return 0;
            double k = ratePerSecond * com.wormzjl.icheme.science.math.DeterministicMath.exp(-activationKelvin * (1 / kelvin - 1 / referenceKelvin))
                    * Math.min(loading, loadingCap) * (concentrationOrder == 1 ? molPerLitre : 1);
            return passage(k, seconds);
        }
    }

    /**
     * {@code cracking} (batch 2026-11-16-solute-reaction-system, T1, THERMAL_CRACKING_PLAN.md section 5): thermal cracking of
     * the petroleum cuts, first order in the cut's oil. {@link Cracking} in this package is its pure table; no site's term, no
     * tag pass and no exchange read the law yet (T2).
     *
     * <ul>
     * <li>{@code kRef(n) = max(0, (n - 1)(linear n + offset))}, 1/s at {@code referenceKelvin}, {@code n} the carbon number
     * (Voge and Good's form); the rate of a cut is {@code scale kRef(n) kept exp(-activationKelvin (1/T - 1/referenceKelvin))}.</li>
     * <li>One kg cracked makes {@code gasShare} kg of the {@code gas} compounds by their shares and the rest over the carbon
     * numbers 5 to {@code n - 1} with weight {@code j^sizeExponent}, on {@code lightestLiquid} and the cuts.</li>
     * <li>Heat: {@code heatJoulePerMoleMade} J taken per mole of molecules made (endothermic above 0).</li>
     * <li>On a sulfided catalyst under hydrogen ({@link Site#CATALYST_BED}) each bond that breaks is saturated at once: a mole of
     * hydrogen from the gas per mole of molecules made, each gas compound leaving as its {@link Gas#saturated}, and
     * {@code heatJoulePerMoleHydrogen} J released per mole of it, the hydrogenation's less {@code heatJoulePerMoleMade} (0: the
     * law does not act there).</li>
     * </ul>
     */
    public record Cracking(double linear, double offset, double referenceKelvin, double activationKelvin, double scale, double gasShare,
                           double sizeExponent, List<Gas> gas, String lightestLiquid, double heatJoulePerMoleMade, double heatJoulePerMoleHydrogen) implements Law {
        /** The sum of the gas shares is 1 within this. */
        public static final double SHARE_SUM = 1e-12;
        /** A gas compound, its share of the gas by mass, and the compound it becomes where hydrogen and a catalyst saturate it (itself, where it is saturated). */
        public record Gas(String compound, double share, String saturated) {
            public Gas {
                if (compound == null || compound.isEmpty()) throw new IllegalArgumentException("compound: a component id");
                if (!(share > 0) || Double.isInfinite(share)) throw new IllegalArgumentException("share: must be finite and above 0, got " + share);
                if (saturated == null || saturated.isEmpty()) throw new IllegalArgumentException("saturated: a component id");
            }
            /** A compound that hydrogen leaves as it is. */
            public Gas(String compound, double share) { this(compound, share, compound); }
        }
        /** A law that does not act on a catalyst. */
        public Cracking(double linear, double offset, double referenceKelvin, double activationKelvin, double scale, double gasShare,
                        double sizeExponent, List<Gas> gas, String lightestLiquid, double heatJoulePerMoleMade) {
            this(linear, offset, referenceKelvin, activationKelvin, scale, gasShare, sizeExponent, gas, lightestLiquid, heatJoulePerMoleMade, 0);
        }
        public Cracking {
            gas = List.copyOf(gas);
            if (!Double.isFinite(linear)) throw new IllegalArgumentException("size_rate.linear: must be finite, got " + linear);
            if (!Double.isFinite(offset)) throw new IllegalArgumentException("size_rate.offset: must be finite, got " + offset);
            if (!(referenceKelvin > 0) || Double.isInfinite(referenceKelvin)) throw new IllegalArgumentException("reference_kelvin: must be finite and above 0, got " + referenceKelvin);
            if (!(activationKelvin > 0) || Double.isInfinite(activationKelvin)) throw new IllegalArgumentException("activation_kelvin: must be finite and above 0, got " + activationKelvin);
            if (!(scale > 0) || Double.isInfinite(scale)) throw new IllegalArgumentException("scale: must be finite and above 0, got " + scale);
            if (!(gasShare >= 0 && gasShare <= 1)) throw new IllegalArgumentException("gas_share: must be in 0 to 1, got " + gasShare);
            if (!Double.isFinite(sizeExponent)) throw new IllegalArgumentException("size_exponent: must be finite, got " + sizeExponent);
            if (!Double.isFinite(heatJoulePerMoleMade)) throw new IllegalArgumentException("heat_joule_per_mole_made: must be finite, got " + heatJoulePerMoleMade);
            if (!(heatJoulePerMoleHydrogen >= 0) || Double.isInfinite(heatJoulePerMoleHydrogen)) throw new IllegalArgumentException("heat_joule_per_mole_hydrogen: must be finite and not negative, got " + heatJoulePerMoleHydrogen);
            if (lightestLiquid == null || lightestLiquid.isEmpty()) throw new IllegalArgumentException("lightest_liquid: a component id");
            if (gas.isEmpty()) throw new IllegalArgumentException("gas: at least one compound");
            var seen = new HashSet<String>(); double sum = 0;
            for (var g : gas) { if (!seen.add(g.compound())) throw new IllegalArgumentException("gas: " + g.compound() + " twice"); sum += g.share(); }
            if (!seen.add(lightestLiquid)) throw new IllegalArgumentException("lightest_liquid: " + lightestLiquid + " is also a gas compound");
            if (Math.abs(sum - 1) > SHARE_SUM) throw new IllegalArgumentException("gas: the shares sum to 1, got " + sum);
        }
        @Override public String name() { return "cracking"; }
        /** {@code kRef(n)}, 1/s at the reference temperature, before the scale and the kept share. */
        public double kRef(double carbon) { return Math.max(0, (carbon - 1) * (linear * carbon + offset)); }
        /** {@code exp(-activationKelvin (1/T - 1/referenceKelvin))}. */
        public double arrhenius(double kelvin) {
            if (!(kelvin > 0)) throw new IllegalArgumentException("temperature: must be above 0 K, got " + kelvin);
            return com.wormzjl.icheme.science.math.DeterministicMath.exp(-activationKelvin * (1 / kelvin - 1 / referenceKelvin));
        }
    }

    /**
     * {@code catalytic} (batch 2026-12-12-catalyst-records, K1; CATALYST_REACTOR_PLAN.md section 4.1): a reaction on a
     * trickle bed's catalyst, run by the reactor's cycle (K3, W2) at {@link Site#CATALYST_BED} alone. No island, tag pass,
     * plan or site term reads it. Pure data; every number SI.
     *
     * <ul>
     * <li>{@code consumes}: the tag the reaction removes (absent for {@link Family#HYDROCRACKING}, which moves a cut's oil);
     * {@code part}: one of its part tags, or absent for what the parts leave. {@code makes}: the compound it frees
     * (hydrogen sulfide, ammonia, water), or absent; how many molecules of it a unit leaves as is the family's ({@link Family#products}).</li>
     * <li>The rate per kg of catalyst on the reference catalyst's sites ({@code referenceCatalyst}, a design id), first order
     * in what it consumes: {@code constant exp(-activation/R (1/T - 1/referenceKelvin)) C_H2^hydrogenOrder /
     * (1 + K_H2S C_H2S (hydrogenReferenceConcentration / C_H2)^ratioPower)^2}, the concentrations dissolved, mol/m³;
     * {@code K_H2S = hydrogenSulfideConstant exp(hydrogenSulfideHeat/R (1/T - 1/hydrogenSulfideReferenceKelvin))}, m³/mol,
     * none where it is 0. The constant's unit: m³/(kg s) (m³/mol)^hydrogenOrder for the sulfur, nitrogen, acid, metal and
     * asphaltene families; 1/s at unit space velocity on the reference bed for {@link Family#SATURATION}, relative to the
     * dissolved hydrogen at {@link Saturation#referenceHydrogenPascal}; kg of oil per kg of catalyst per second for the
     * reference cut of {@link Family#HYDROCRACKING}. {@code nitrogenConstant}: the acid function's {@code 1 / (1 + K N)}, per
     * kg/kg of organic nitrogen (0: none).</li>
     * <li>{@code directShare}: the direct route's share of the rate on the reference catalyst (the rest by hydrogenation).
     * {@code size}: the reacting molecule, the cut's own or a fixed diameter.</li>
     * <li>Hydrogen: {@code hydrogenPerUnit} mol per mol of what is consumed, or by route {@code hydrogenDirect} and
     * {@code hydrogenHydrogenation} weighted by the routes' rates; what {@code makes} keeps goes into it, the rest into
     * {@code hydrogen_taken}. {@code heatJoulePerMoleHydrogen}: released per mole of hydrogen taken.</li>
     * <li>{@code bound} ({@link Family#DESULFURISATION} with no part, or {@link Family#DENITROGENATION}): the sulfur or nitrogen its
     * holders hold, up to a capacity.
     * {@code becomes} and {@code carried} ({@link Family#ASPHALTENE_CONVERSION}): the tag the consumed tag turns into, and the
     * tags laid down on the catalyst where it converts. {@code saturation} and {@code kernel}: their families' own terms.</li>
     * </ul>
     */
    public record Catalytic(Family family, Optional<String> consumes, Optional<String> part, Optional<String> makes, double directShare,
                            double constant, double referenceKelvin, double activationJoulePerMole,
                            double hydrogenOrder, double hydrogenReferenceConcentration, double ratioPower,
                            double hydrogenSulfideConstant, double hydrogenSulfideReferenceKelvin, double hydrogenSulfideHeat,
                            double nitrogenConstant, Size size, double hydrogenPerUnit, double hydrogenDirect, double hydrogenHydrogenation,
                            double heatJoulePerMoleHydrogen, String referenceCatalyst,
                            Optional<Bound> bound, Optional<String> becomes, List<String> carried, Optional<Saturation> saturation, Optional<Kernel> kernel) implements Law {
        /** What a catalytic record does. Saved by name nowhere yet; JSON its name in lower case. */
        public enum Family {
            /** A sulfur atom leaves as one hydrogen sulfide. */
            DESULFURISATION(1),
            /** A nitrogen atom leaves as one ammonia. */
            DENITROGENATION(1),
            DEMETALLATION(0), ASPHALTENE_CONVERSION(0), SATURATION(0), HYDROCRACKING(0),
            /** An acid group leaves its two oxygens as two waters: RCOOH + 3 H2 → RCH3 + 2 H2O. */
            DEOXYGENATION(2);

            /** The molecules of the compound made that one unit of the consumed tag (an atom, an acid group) leaves as; 0 for a family that frees no compound. */
            public final int products;

            Family(int products) {
                this.products = products;
            }

            /** Whether the family takes an atom or a group out of the oil as a compound: its classes march and cycle alike. */
            public boolean freesCompound() {
                return products > 0;
            }
        }

        /** The reacting molecule: the cut's own ({@code ownMolecule}) or a fixed diameter in metres. */
        public record Size(boolean ownMolecule, double diameterMetres) {
            public Size {
                if (ownMolecule ? diameterMetres != 0 : !(diameterMetres > 0) || Double.isInfinite(diameterMetres))
                    throw new IllegalArgumentException("size: the cut's own molecule, or a diameter_metres above 0 and finite");
            }
            public static Size own() { return new Size(true, 0); }
            public static Size fixed(double metres) { return new Size(false, metres); }
        }

        /** The bound class: {@code capacity} kg of the consumed tag per kg of the {@code holders} tags together, at most the cut's own. */
        public record Bound(double capacity, List<String> holders) {
            public Bound {
                holders = List.copyOf(holders);
                if (!(capacity > 0) || Double.isInfinite(capacity)) throw new IllegalArgumentException("bound.capacity: above 0 and finite, got " + capacity);
                if (holders.isEmpty() || Set.copyOf(holders).size() != holders.size() || holders.stream().anyMatch(h -> h == null || h.isEmpty()))
                    throw new IllegalArgumentException("bound.holders: one or more different tags");
            }
        }

        /**
         * Saturation's equilibrium: the saturated share {@code y} of the capacity at {@code y / (1 - y) = K f^power}, {@code K}
         * such that it is a half at {@code halfKelvin} and the hydrogen fugacity {@code halfFugacityPascal}, falling with
         * {@code heatJoulePerMoleHydrogen} per mole of hydrogen ({@code K f^n = exp(n dH/R (1/T - 1/Thalf)) (f/fhalf)^n});
         * {@code taken}, the tag that holds the hydrogen; the rate's dissolved hydrogen is relative to the same oil's dissolved
         * hydrogen under {@code referenceHydrogenPascal} of hydrogen at the law's reference temperature (not the sulfur law's fixed
         * {@code hydrogenReferenceConcentration}).
         */
        public record Saturation(double power, double heatJoulePerMoleHydrogen, double halfKelvin, double halfFugacityPascal, double referenceHydrogenPascal, String taken) {
            public Saturation {
                if (!(power > 0) || Double.isInfinite(power)) throw new IllegalArgumentException("saturation.power: above 0 and finite, got " + power);
                if (!(heatJoulePerMoleHydrogen > 0) || Double.isInfinite(heatJoulePerMoleHydrogen)) throw new IllegalArgumentException("saturation.heat_joule_per_mole_hydrogen: above 0 and finite, got " + heatJoulePerMoleHydrogen);
                if (!(halfKelvin > 0) || Double.isInfinite(halfKelvin)) throw new IllegalArgumentException("saturation.half_kelvin: above 0 and finite, got " + halfKelvin);
                if (!(halfFugacityPascal > 0) || Double.isInfinite(halfFugacityPascal)) throw new IllegalArgumentException("saturation.half_fugacity_pascal: above 0 and finite, got " + halfFugacityPascal);
                if (!(referenceHydrogenPascal > 0) || Double.isInfinite(referenceHydrogenPascal)) throw new IllegalArgumentException("saturation.reference_hydrogen_pascal: above 0 and finite, got " + referenceHydrogenPascal);
                if (taken == null || taken.isEmpty()) throw new IllegalArgumentException("saturation.taken: a tag");
            }
        }

        /**
         * Hydrocracking's kernel (Stangeland 1974, eqs. 4 to 8): its rate curve over the boiling point and the product shares
         * take {@code A}, {@code B}, {@code C} from the catalyst's acid support; the record's constant is the rate of the cut
         * boiling at {@code referenceBoilingKelvin}. {@code ammoniaWeight}: the share of the ammonia's nitrogen that counts
         * against the acid function beside the organic nitrogen. {@code lightEnd}: the compounds the kernel's butanes, its lightest
         * product, are made of, by mass (acid cracking makes propane and butanes, most of them isobutane).
         */
        public record Kernel(double referenceBoilingKelvin, double ammoniaWeight, List<Cracking.Gas> lightEnd) {
            public Kernel {
                lightEnd = List.copyOf(lightEnd);
                var seen = new HashSet<String>(); double sum = 0;
                for (var g : lightEnd) { if (!seen.add(g.compound())) throw new IllegalArgumentException("kernel.light_end: " + g.compound() + " twice"); sum += g.share(); }
                if (Math.abs(sum - 1) > Cracking.SHARE_SUM) throw new IllegalArgumentException("kernel.light_end: the shares sum to 1, got " + sum);
                if (!(referenceBoilingKelvin > 0) || Double.isInfinite(referenceBoilingKelvin)) throw new IllegalArgumentException("kernel.reference_boiling_kelvin: above 0 and finite, got " + referenceBoilingKelvin);
                if (!(ammoniaWeight >= 0 && ammoniaWeight <= 1)) throw new IllegalArgumentException("kernel.ammonia_weight: in 0 to 1, got " + ammoniaWeight);
            }
        }

        public Catalytic {
            Objects.requireNonNull(family); Objects.requireNonNull(consumes); Objects.requireNonNull(part); Objects.requireNonNull(makes);
            Objects.requireNonNull(size); Objects.requireNonNull(bound); Objects.requireNonNull(becomes); Objects.requireNonNull(saturation); Objects.requireNonNull(kernel);
            carried = List.copyOf(carried);
            if (referenceCatalyst == null || referenceCatalyst.isEmpty()) throw new IllegalArgumentException("reference_catalyst: a catalyst design id");
            if (consumes.isPresent() == (family == Family.HYDROCRACKING)) throw new IllegalArgumentException("consumes: a tag for every family but hydrocracking, which consumes none");
            if (part.isPresent() && consumes.isEmpty()) throw new IllegalArgumentException("part: only with a consumed tag");
            for (var name : List.of(consumes, part, makes, becomes)) if (name.isPresent() && name.get().isEmpty()) throw new IllegalArgumentException("consumes, part, makes, becomes: not empty");
            if (!(directShare >= 0 && directShare <= 1)) throw new IllegalArgumentException("direct_share: in 0 to 1, got " + directShare);
            if (!(constant > 0) || Double.isInfinite(constant)) throw new IllegalArgumentException("constant: above 0 and finite, got " + constant);
            if (!(referenceKelvin > 0) || Double.isInfinite(referenceKelvin)) throw new IllegalArgumentException("reference_kelvin: above 0 and finite, got " + referenceKelvin);
            if (!(activationJoulePerMole >= 0) || Double.isInfinite(activationJoulePerMole)) throw new IllegalArgumentException("activation_joule_per_mole: not negative and finite, got " + activationJoulePerMole);
            if (!(hydrogenOrder >= 0) || Double.isInfinite(hydrogenOrder)) throw new IllegalArgumentException("hydrogen_order: not negative and finite, got " + hydrogenOrder);
            if (!(ratioPower >= 0) || Double.isInfinite(ratioPower)) throw new IllegalArgumentException("ratio_power: not negative and finite, got " + ratioPower);
            if (!(hydrogenSulfideConstant >= 0) || Double.isInfinite(hydrogenSulfideConstant)) throw new IllegalArgumentException("hydrogen_sulfide_constant: not negative and finite, got " + hydrogenSulfideConstant);
            if (hydrogenSulfideConstant > 0) {
                if (!(hydrogenSulfideReferenceKelvin > 0) || Double.isInfinite(hydrogenSulfideReferenceKelvin)) throw new IllegalArgumentException("hydrogen_sulfide_reference_kelvin: above 0 and finite with a constant, got " + hydrogenSulfideReferenceKelvin);
                if (!Double.isFinite(hydrogenSulfideHeat)) throw new IllegalArgumentException("hydrogen_sulfide_heat: finite, got " + hydrogenSulfideHeat);
                if (!(hydrogenReferenceConcentration > 0) || Double.isInfinite(hydrogenReferenceConcentration)) throw new IllegalArgumentException("hydrogen_reference_concentration: above 0 and finite with a hydrogen sulfide term, got " + hydrogenReferenceConcentration);
            } else if (hydrogenSulfideReferenceKelvin != 0 || hydrogenSulfideHeat != 0 || ratioPower != 0 || hydrogenReferenceConcentration != 0)
                throw new IllegalArgumentException("hydrogen_sulfide_constant: 0 needs no reference, heat, ratio power or hydrogen reference");
            if (!(nitrogenConstant >= 0) || Double.isInfinite(nitrogenConstant)) throw new IllegalArgumentException("nitrogen_constant: not negative and finite, got " + nitrogenConstant);
            for (double h : new double[]{hydrogenPerUnit, hydrogenDirect, hydrogenHydrogenation, heatJoulePerMoleHydrogen})
                if (!(h >= 0) || Double.isInfinite(h)) throw new IllegalArgumentException("hydrogen_per_unit, hydrogen_direct, hydrogen_hydrogenation, heat_joule_per_mole_hydrogen: not negative and finite");
            if (hydrogenPerUnit > 0 && (hydrogenDirect > 0 || hydrogenHydrogenation > 0)) throw new IllegalArgumentException("hydrogen_per_unit: either one value or one per route, not both");
            if ((hydrogenDirect > 0) != (hydrogenHydrogenation > 0)) throw new IllegalArgumentException("hydrogen_direct, hydrogen_hydrogenation: both or neither");
            if (bound.isPresent() && (family != Family.DESULFURISATION && family != Family.DENITROGENATION || part.isPresent()))
                throw new IllegalArgumentException("bound: only a desulfurisation or denitrogenation record of no part");
            boolean asphaltene = family == Family.ASPHALTENE_CONVERSION;
            if (becomes.isPresent() != asphaltene) throw new IllegalArgumentException("becomes: exactly for asphaltene_conversion");
            if (!asphaltene && !carried.isEmpty()) throw new IllegalArgumentException("carried: only for asphaltene_conversion");
            if (Set.copyOf(carried).size() != carried.size() || carried.stream().anyMatch(c -> c == null || c.isEmpty())) throw new IllegalArgumentException("carried: different tags");
            if (saturation.isPresent() != (family == Family.SATURATION)) throw new IllegalArgumentException("saturation: exactly for saturation");
            if (kernel.isPresent() != (family == Family.HYDROCRACKING)) throw new IllegalArgumentException("kernel: exactly for hydrocracking");
        }
        @Override public String name() { return "catalytic"; }
    }

    /**
     * {@code account} (batch 2026-11-16-solute-reaction-system, WPK-2): the record's one used tag is the account of the
     * compound {@code compound} (a component id), kg at the tag's molar mass, a debt below 0. A vessel settles it into the
     * compound at an interval's start ({@code SoluteExchange}); no site's term, no tag pass and no heat read it.
     */
    public record Account(String compound) implements Law {
        public Account {
            if (compound == null || compound.isEmpty()) throw new IllegalArgumentException("compound: an account names its compound");
        }
        @Override public String name() { return "account"; }
    }

    /** The limit of an at-once transfer with one used tag (decision D-r9): {@code factor} kg of the used tag per kg of {@code tag} stay. */
    public record Limit(String tag, double factor) {
        public Limit {
            Objects.requireNonNull(tag);
            if (!(factor > 0) || Double.isInfinite(factor)) throw new IllegalArgumentException("factor: must be finite and above 0, got " + factor);
        }
    }

    /** {@code first_order}: {@code k(T) = rate * exp(-activation * (1/T - 1/reference))} in 1/s. */
    public record FirstOrder(double ratePerSecond, double referenceKelvin, double activationKelvin) implements Law {
        public FirstOrder {
            if (!(ratePerSecond > 0) || Double.isInfinite(ratePerSecond)) throw new IllegalArgumentException("rate_per_second: must be finite and above 0, got " + ratePerSecond);
            if (!(referenceKelvin > 0) || Double.isInfinite(referenceKelvin)) throw new IllegalArgumentException("reference_kelvin: must be finite and above 0, got " + referenceKelvin);
            if (!(activationKelvin >= 0) || Double.isInfinite(activationKelvin)) throw new IllegalArgumentException("activation_kelvin: must be finite and not negative, got " + activationKelvin);
        }
        @Override public String name() { return "first_order"; }
        /** The rate constant at {@code kelvin}, 1/s. */
        public double k(double kelvin) {
            if (!(kelvin > 0)) throw new IllegalArgumentException("temperature: must be above 0 K, got " + kelvin);
            return ratePerSecond * com.wormzjl.icheme.science.math.DeterministicMath.exp(-activationKelvin * (1 / kelvin - 1 / referenceKelvin));
        }
        /** The rate constant of a passage over its inlet, middle and outlet temperature: the Simpson mean of the three (plan 7.2). */
        public double k(double inlet, double middle, double outlet) { return (k(inlet) + 4 * k(middle) + k(outlet)) / 6; }
    }

    /**
     * What an at-once transfer with a limit takes (decision D-r9): the used tag's amount above {@code factor} times the limit
     * tag's, {@code max(0, used - factor * limitTag)}.
     */
    public static double excess(double used, double limitTag, double factor) {
        return Math.max(0, used - factor * limitTag);
    }

    /** What a passage converts of what it carries (plan 7.2, decision D-r2): {@code 1 - exp(-k * tau)}. */
    public static double passage(double k, double tau) {
        if (!(k >= 0) || !(tau >= 0) || Double.isInfinite(k) || Double.isInfinite(tau)) throw new IllegalArgumentException("passage: k and tau must be finite and not negative, got " + k + ", " + tau);
        return -com.wormzjl.icheme.science.math.DeterministicMath.expm1(-k * tau);
    }

    /**
     * {@code transfer}, at once: with two used tags (decision D-r6) the smaller by the ratio becomes the product where both
     * meet; with one used tag and a {@code limit} (decision D-r9) its excess over the limit does.
     */
    public record Transfer(boolean atOnce, Optional<Limit> limit) implements Law {
        public Transfer {
            Objects.requireNonNull(limit);
            if (!atOnce) throw new IllegalArgumentException("at_once: a transfer acts at once in this batch");
        }
        /** An at-once transfer of two used tags. */
        public Transfer(boolean atOnce) { this(atOnce, Optional.empty()); }
        @Override public String name() { return "transfer"; }
    }

    /**
     * {@code threshold_deposit} (plan 8.4 with its revision notes; WP4s, owner's S1 to S7 of 2026-11-17): a heat side's deposit
     * grows at {@code dRf/dt = s p max(0, F - R)} m2K/W per process second, {@code F = deposition Re^reynolds Pr^prandtl
     * exp(-activation / T)} the formation and {@code R = removal tau_w} the removal by the flow's wall shear. {@code Re} and
     * {@code tau_w} are taken on a reference bore of {@code referenceBoreMetres} whatever the tube (S1), on the bulk state of
     * the side's hotter end (S4); {@code p} is the crude's factor ({@link #factor}, S3); {@code s = fittedProcessHours /
     * fouling.asymptoteProcessHours} ({@link #scale}, S2): the constants are fitted so that the medium crude at 623.15 K and
     * 1 m/s reaches {@code FOULED} in {@code fittedProcessHours}.
     */
    public record ThresholdDeposit(double deposition, double reynoldsExponent, double prandtlExponent, double activationKelvin, double removalPerPascal,
                                   double referenceBoreMetres, double factorReference, double factorMinimum, double factorMaximum, double fittedProcessHours) implements Law {
        /** The Reynolds number below which the Fanning factor is laminar, {@code 16 / Re}. */
        public static final double LAMINAR_BELOW = 2300;
        public ThresholdDeposit {
            if (!(deposition > 0) || Double.isInfinite(deposition)) throw new IllegalArgumentException("deposition: must be finite and above 0, got " + deposition);
            if (!Double.isFinite(reynoldsExponent)) throw new IllegalArgumentException("reynolds_exponent: must be finite");
            if (!Double.isFinite(prandtlExponent)) throw new IllegalArgumentException("prandtl_exponent: must be finite");
            if (!(activationKelvin >= 0) || Double.isInfinite(activationKelvin)) throw new IllegalArgumentException("activation_kelvin: must be finite and not negative, got " + activationKelvin);
            if (!(removalPerPascal >= 0) || Double.isInfinite(removalPerPascal)) throw new IllegalArgumentException("removal_per_pascal: must be finite and not negative, got " + removalPerPascal);
            if (!(referenceBoreMetres > 0) || Double.isInfinite(referenceBoreMetres)) throw new IllegalArgumentException("reference_bore_metres: must be finite and above 0, got " + referenceBoreMetres);
            if (!(factorReference > 0) || Double.isInfinite(factorReference)) throw new IllegalArgumentException("factor_reference: must be finite and above 0, got " + factorReference);
            if (!(factorMinimum >= 0) || !(factorMaximum >= factorMinimum) || Double.isInfinite(factorMaximum)) throw new IllegalArgumentException("factor_minimum, factor_maximum: 0 <= minimum <= maximum, finite, got " + factorMinimum + ", " + factorMaximum);
            if (!(fittedProcessHours > 0) || Double.isInfinite(fittedProcessHours)) throw new IllegalArgumentException("fitted_process_hours: must be finite and above 0, got " + fittedProcessHours);
        }
        @Override public String name() { return "threshold_deposit"; }
        /** The formation {@code F = deposition Re^a Pr^b exp(-activation / T)}, m2K/W per second at {@code p} 1 and {@code s} 1. */
        public double formation(double reynolds, double prandtl, double kelvin) {
            if (!(reynolds > 0) || !(prandtl > 0) || !(kelvin > 0)) throw new IllegalArgumentException("threshold deposit: Re, Pr and T above 0");
            return deposition * com.wormzjl.icheme.science.math.DeterministicMath.pow(reynolds, reynoldsExponent) * com.wormzjl.icheme.science.math.DeterministicMath.pow(prandtl, prandtlExponent) * com.wormzjl.icheme.science.math.DeterministicMath.exp(-activationKelvin / kelvin);
        }
        /** The removal {@code R = removal tau_w}, m2K/W per second at {@code p} 1 and {@code s} 1. */
        public double removal(double wallShearPascal) {
            if (!(wallShearPascal >= 0)) throw new IllegalArgumentException("wall shear: must not be negative, got " + wallShearPascal);
            return removalPerPascal * wallShearPascal;
        }
        /** The law's numbers at a state: {@code Re}, {@code Pr} and {@code tau_w} on the reference bore, the formation and the removal. */
        public record Terms(double reynolds, double prandtl, double wallShear, double formation, double removal) {
            /** The deposit part of what forms, {@code max(0, F - R) / F}. */
            public double depositShare() { return formation > 0 ? Math.max(0, formation - removal) / formation : 0; }
        }
        /**
         * The terms of an oil liquid of {@code density} kg/m3, {@code viscosity} Pa s, {@code heatCapacity} J/kgK and
         * {@code conductivity} W/mK flowing at {@code speed} m/s at {@code kelvin}: {@code Re = rho v D / mu}, {@code Pr = cp mu /
         * k}, {@code tau_w = f rho v^2 / 2} with the smooth tube's Fanning factor on the same {@code Re} ({@code 0.079 Re^-0.25}
         * from {@link #LAMINAR_BELOW}, {@code 16 / Re} below), {@code D} the reference bore.
         */
        public Terms terms(double density, double speed, double viscosity, double heatCapacity, double conductivity, double kelvin) {
            if (!(density > 0) || !(speed > 0) || !(viscosity > 0) || !(heatCapacity > 0) || !(conductivity > 0) || !(kelvin > 0))
                throw new IllegalArgumentException("threshold deposit: density, speed, viscosity, heat capacity, conductivity and T above 0");
            double re = density * speed * referenceBoreMetres / viscosity, pr = heatCapacity * viscosity / conductivity;
            double fanning = re >= LAMINAR_BELOW ? .079 * com.wormzjl.icheme.science.math.DeterministicMath.pow(re, -.25) : 16 / re, shear = fanning * density * speed * speed / 2;
            return new Terms(re, pr, shear, formation(re, pr, kelvin), removal(shear));
        }
        /**
         * The crude's factor {@code p} (S3, S7): {@code (asphaltenes + cores) / factorReference} between {@code factorMinimum}
         * and {@code factorMaximum}, kg per kg of the oil liquid; 0 for an oil that holds none of the resins, the asphaltenes
         * and the cores (a clean distillate does not coke).
         */
        public double factor(double resins, double asphaltenes, double cores) {
            if (!(resins > 0) && !(asphaltenes > 0) && !(cores > 0)) return 0;
            double share = Math.max(0, asphaltenes) + Math.max(0, cores);
            return Math.min(factorMaximum, Math.max(factorMinimum, share / factorReference));
        }
        /** The rate's scale {@code s = fittedProcessHours / asymptoteProcessHours} (S2): a shorter fouling time fouls faster. */
        public double scale(double asymptoteProcessHours) {
            if (!(asymptoteProcessHours > 0) || Double.isInfinite(asymptoteProcessHours)) throw new IllegalArgumentException("fouling time: must be finite and above 0, got " + asymptoteProcessHours);
            return fittedProcessHours / asymptoteProcessHours;
        }
        /** The deposit's growth, m2K/W per process second: {@code s p max(0, F - R)}. */
        public double rate(double scale, double factor, Terms terms) {
            return scale * factor * Math.max(0, terms.formation() - terms.removal());
        }
    }

    /**
     * The speciation law of a volatile acid or base in free water, or of water itself (plan 7.4, WP4b-1 of batch
     * 2026-11-16-solute-reaction-system): an equilibrium, not a rate. {@code constant(T) = constantAtReference exp(slopeKelvin
     * (1/T - 1/referenceKelvin))}. {@link Kind#ACID}: {@code K = gamma^2 h m / f}, mol^2 kg^-2 atm^-1; {@link Kind#BASE}:
     * {@code K = m / (h f)}, atm^-1; {@link Kind#WATER}: {@code K = h oh}, mol^2 kg^-2, with no volatile and no ion, never
     * strong. {@code h} and {@code m} in mol per kg of free water, {@code f} the compound's fugacity in atm. The volatile
     * ({@code volatileId}, the JSON {@code volatile}) is a compound; the ion a tag, an anion for an acid and a cation for a
     * base. {@code strong}: the holdup is solved whenever the volatile or its ion is present. {@code bromley}: Bromley's B for
     * an acid's activity coefficient (absent: 1). The tag pass, its plan and {@code Reactions} skip it: it uses and makes no tag.
     */
    public record Ionisation(Kind kind, String volatileId, String ion, double constantAtReference, double referenceKelvin, double slopeKelvin,
                             boolean strong, OptionalDouble bromley) implements Law {
        /** What the constant relates. */
        public enum Kind { ACID, BASE, WATER }
        public Ionisation {
            Objects.requireNonNull(kind); Objects.requireNonNull(bromley);
            if (!(constantAtReference > 0) || Double.isInfinite(constantAtReference)) throw new IllegalArgumentException("constant_at_reference: must be finite and above 0, got " + constantAtReference);
            if (!(referenceKelvin > 0) || Double.isInfinite(referenceKelvin)) throw new IllegalArgumentException("reference_kelvin: must be finite and above 0, got " + referenceKelvin);
            if (!Double.isFinite(slopeKelvin)) throw new IllegalArgumentException("slope_kelvin: must be finite, got " + slopeKelvin);
            if (kind == Kind.WATER) {
                if (volatileId != null) throw new IllegalArgumentException("volatile: water's own product names no volatile");
                if (ion != null) throw new IllegalArgumentException("ion: water's own product names no ion");
                if (strong) throw new IllegalArgumentException("strong: water's own product is never strong");
            } else {
                if (volatileId == null || volatileId.isEmpty()) throw new IllegalArgumentException("volatile: an " + kindName(kind) + " names its compound");
                if (ion == null || ion.isEmpty()) throw new IllegalArgumentException("ion: an " + kindName(kind) + " names its ion tag");
            }
            if (bromley.isPresent() && (kind != Kind.ACID || !Double.isFinite(bromley.getAsDouble())))
                throw new IllegalArgumentException("bromley: a finite B, for an acid only");
        }
        private static String kindName(Kind kind) { return kind == Kind.ACID ? "acid" : "base"; }
        @Override public String name() { return "ionisation"; }
        /** The constant at {@code kelvin}. */
        public double constant(double kelvin) {
            return constantAtReference * com.wormzjl.icheme.science.math.DeterministicMath.exp(slopeKelvin * (1 / kelvin - 1 / referenceKelvin));
        }
    }

    /**
     * {@code equilibrium} (plan 7.5, WP4d-1 of batch 2026-11-16-solute-reaction-system): a salt in equilibrium with its two
     * gases, {@code NH3 + HCl = NH4Cl(s)}. {@code constant(T) = exp(intercept - slopeKelvin / T)}, bar^2, the product of the
     * two gases' partial pressures over the solid; {@code saltMolarMass} kg/mol, {@code saltDensity} kg/m3 and
     * {@code solubilityKgPerKgWater} the salt's. Its record uses the two accounts (a base's ion and an acid's, one mole of
     * each per mole of salt) and makes no tag. No site applies it yet: the tag pass, its plan, {@code Reactions} and
     * {@link #order} skip it ({@link SaltEquilibrium} is its pure law).
     */
    public record Equilibrium(double intercept, double slopeKelvin, double saltMolarMass, double saltDensity, double solubilityKgPerKgWater,
                              String solidMaterial, String solidSizeMicrometres) implements Law {
        /** A salt with no solid in a vessel (the law before WP4d-4). */
        public Equilibrium(double intercept, double slopeKelvin, double saltMolarMass, double saltDensity, double solubilityKgPerKgWater) {
            this(intercept, slopeKelvin, saltMolarMass, saltDensity, solubilityKgPerKgWater, null, null);
        }
        public Equilibrium {
            // WP4d-4: the solid a vessel's salt is, its material id and particle size text; both or neither.
            if ((solidMaterial == null) != (solidSizeMicrometres == null) || solidMaterial != null && (solidMaterial.isEmpty() || solidSizeMicrometres.isEmpty()))
                throw new IllegalArgumentException("solid: a material and a size, both or neither");
            if (!Double.isFinite(intercept)) throw new IllegalArgumentException("intercept: must be finite, got " + intercept);
            if (!(slopeKelvin > 0) || Double.isInfinite(slopeKelvin)) throw new IllegalArgumentException("slope_kelvin: must be finite and above 0, got " + slopeKelvin);
            if (!(saltMolarMass > 0) || Double.isInfinite(saltMolarMass)) throw new IllegalArgumentException("salt_molar_mass_kg_per_mol: must be finite and above 0, got " + saltMolarMass);
            if (!(saltDensity > 0) || Double.isInfinite(saltDensity)) throw new IllegalArgumentException("salt_density_kg_per_m3: must be finite and above 0, got " + saltDensity);
            if (!(solubilityKgPerKgWater >= 0) || Double.isInfinite(solubilityKgPerKgWater)) throw new IllegalArgumentException("solubility_kg_per_kg_water: must be finite and not negative, got " + solubilityKgPerKgWater);
        }
        @Override public String name() { return "equilibrium"; }
        /** The constant at {@code kelvin}, bar^2. */
        public double constant(double kelvin) {
            if (!(kelvin > 0)) throw new IllegalArgumentException("temperature: must be above 0 K, got " + kelvin);
            return com.wormzjl.icheme.science.math.DeterministicMath.exp(intercept - slopeKelvin / kelvin);
        }
    }

    /**
     * The order in which the tag pass solves the tags of {@code tagIds} (decision D-r3): every tag after each tag it is made
     * from by one of {@code reactions}, ties in the order of {@code tagIds}. A record naming a tag outside {@code tagIds}, or a
     * cycle (a tag made, through the records, from itself) is refused.
     */
    public static int[] order(List<Reaction> reactions, List<String> tagIds) {
        int n = tagIds.size();
        var index = new HashMap<String, Integer>();
        for (int t = 0; t < n; t++) index.put(tagIds.get(t), t);
        var after = new ArrayList<List<Integer>>();
        for (int t = 0; t < n; t++) after.add(new ArrayList<>());
        var before = new int[n];
        // A salt's equilibrium (WP4d-1) makes no tag and is applied by no pass yet: it orders nothing.
        for (var reaction : reactions) if (!(reaction.law() instanceof Equilibrium)) for (var use : reaction.uses()) for (var make : reaction.makes()) {
            int u = require(index, use.tag(), reaction), m = require(index, make.tag(), reaction);
            after.get(u).add(m); before[m]++;
        }
        for (var reaction : reactions) for (var use : reaction.uses()) require(index, use.tag(), reaction);
        var ready = new PriorityQueue<Integer>();
        for (int t = 0; t < n; t++) if (before[t] == 0) ready.add(t);
        var out = new int[n]; int next = 0;
        while (!ready.isEmpty()) {
            int t = ready.poll(); out[next++] = t;
            for (int m : after.get(t)) if (--before[m] == 0) ready.add(m);
        }
        if (next != n) {
            var cycle = new TreeSet<String>();
            for (int t = 0; t < n; t++) if (before[t] > 0) cycle.add(tagIds.get(t));
            throw new IllegalArgumentException("reactions: a cycle among the records through the tags " + cycle);
        }
        return out;
    }

    private static int require(Map<String, Integer> index, String tag, Reaction reaction) {
        Integer t = index.get(tag);
        if (t == null) throw new IllegalArgumentException(reaction.id() + ": unknown tag " + tag);
        return t;
    }
}
