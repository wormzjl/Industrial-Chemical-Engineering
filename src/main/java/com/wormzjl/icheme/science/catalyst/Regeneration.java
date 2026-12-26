package com.wormzjl.icheme.science.catalyst;

/**
 * A burn and the end of a catalyst (batch 2026-12-12-catalyst-records, K2.8; CATALYST_REACTOR_PLAN.md 3.4): what a burn
 * returns and what stays. The burn's chemistry (coke to carbon oxides, the sulfide's sulfur to sulfur dioxide, the heat) is
 * {@code science/combustion}'s and the reactor's; this class says what the catalyst keeps.
 */
public final class Regeneration {
    private Regeneration() {}

    /**
     * The catalyst shop's burn (CATALYST_REACTOR_PLAN.md 3.4: "fixed, safe conditions"), one condition for every item, K and h
     * (the main thread, 2026-12-12; batch 2026-12-12-catalyst-item-shop, C1.5): 50 K under the three supports' limit (773.15 K),
     * so no current support sinters; a record with a lower limit sinters by {@link Wear#sinter} as anywhere else.
     */
    public static final double SHOP_KELVIN = 723.15, SHOP_HOURS = 12;

    /**
     * The ratio of the free metal carriers' diameter to the mouth pore at which a pore mouth counts as plugged, λ* (the main
     * thread's choice, 2026-12-22, unsourced): there the hindrance (1 − λ)^3.5 leaves the free carriers 3.2e-4 of their
     * diffusivity. The deposit alone never closes a mouth: it stops when the mouth meets the carriers' diameter, so the fill's
     * ceiling is 1 − (d / core)². On the shop's residue test the plug's hour moves by 500 h between 0.7 and 0.9
     * (SPENT_RULE_REVIEW.md).
     */
    public static final double PLUG_RATIO = .9;

    /**
     * Coke's composition (the law check's source for its carbon, {@code tools/catalyst-law/law.mjs}: Gualda 1996, H/C about 1
     * and S/C 0.035 atomic; the main thread, 2026-12-22): carbon by mass {@link #COKE_CARBON}; hydrogen at
     * {@link #COKE_HYDROGEN_PER_CARBON} atoms a carbon ({@link #COKE_HYDROGEN}, 0.0713 by mass); the rest sulfur
     * ({@link #COKE_SULFUR}, 0.0787 by mass, S/C 0.0347 atomic; nitrogen, about 2 % of the mass, not carried). A kg of coke
     * burnt to carbon dioxide, water and sulfur dioxide gives about 37 MJ (46 MJ with the rest taken as hydrogen, as before).
     */
    public static final double COKE_CARBON = .85, COKE_HYDROGEN_PER_CARBON = 1;
    /** Coke's hydrogen and sulfur by mass ({@link #COKE_CARBON}'s note). */
    public static final double COKE_HYDROGEN = COKE_CARBON * COKE_HYDROGEN_PER_CARBON * Wear.HYDROGEN_ATOM / Wear.CARBON_ATOM,
            COKE_SULFUR = 1 - COKE_CARBON - COKE_HYDROGEN;

    /**
     * The heat of a sulfide turning to its oxide, J per mole of sulfur, the solids' part only (formation enthalpy of the oxide
     * less the sulfide's, per sulfur atom): on the base metal ({@code base}) and on the promoter ({@code promoter}). The gases'
     * part (the sulfur dioxide) is the caller's formation enthalpies. {@code baseOxide} and {@code promoterOxide} are the
     * oxides' own formation enthalpies from the reduced metal, per the same sulfur atom ({@link #OXIDE_HEAT}). From
     * {@link #solidHeats}.
     */
    public record SolidHeats(double base, double promoter, double baseOxide, double promoterOxide) {}

    /**
     * The solid part of a sulfide to its oxide by phase id, J per mole of sulfur: molybdenum MoS2 to MoO3, tungsten WS2 to
     * WO3, nickel NiS to NiO, cobalt CoS to CoO. RECALLED standard values, unsourced, on the main thread's sourcing list
     * (first place to read: NASA Glenn's condensed species; no NIST). A sulfiding phase not listed counts 0; the noble
     * metals hold no sulfur.
     */
    public static final java.util.Map<String, Double> SOLID_HEAT = java.util.Map.of("molybdenum", -255e3, "tungsten", -317e3, "nickel", -158e3, "cobalt", -155e3);

    /**
     * The oxide's formation enthalpy by phase id, J per mole of the sulfur its sulfide holds: MoO3 and WO3 half their mole's
     * (−745 and −843 kJ), NiO and CoO their mole's. RECALLED standard values, unsourced, as {@link #SOLID_HEAT}, whose
     * oxides they are: a reduced metal turning to its oxide in a burn; less {@link #SOLID_HEAT}, the sulfide's own.
     */
    public static final java.util.Map<String, Double> OXIDE_HEAT = java.util.Map.of("molybdenum", -372.5e3, "tungsten", -421.5e3, "nickel", -240e3, "cobalt", -238e3);

    /** The solid heats of {@code design}: each role's phases weighted by the sulfur they hold ({@link Wear#sulfurByRole}'s count). */
    public static SolidHeats solidHeats(CatalystDesign design, CatalystCatalog catalog) {
        double base = 0, baseHeat = 0, baseOxide = 0, promoter = 0, promoterHeat = 0, promoterOxide = 0;
        for (var loading : design.loadings()) {
            var phase = catalog.phases().get(loading.phase());
            if (phase == null) throw new IllegalArgumentException("phases: unknown catalyst phase " + loading.phase());
            double heat = SOLID_HEAT.getOrDefault(loading.phase(), 0.0), oxide = OXIDE_HEAT.getOrDefault(loading.phase(), 0.0);
            switch (phase.role()) {
                case BASE -> { double s = 2 * loading.massShare() / phase.molarMass(); base += s; baseHeat += s * heat; baseOxide += s * oxide; }
                case PROMOTER -> { double s = loading.massShare() / phase.molarMass(); promoter += s; promoterHeat += s * heat; promoterOxide += s * oxide; }
                case NOBLE -> { }
            }
        }
        return new SolidHeats(base > 0 ? baseHeat / base : 0, promoter > 0 ? promoterHeat / promoter : 0,
                base > 0 ? baseOxide / base : 0, promoter > 0 ? promoterOxide / promoter : 0);
    }

    /**
     * The heat, J at 298.15 K (released above 0), of a zone of {@code catalystKilograms} in {@code from} whose sulfided share
     * moves to {@code to}: the solids' part of {@link Wear#sulfiding(Wear.SulfurHeld, CatalystState, double, double)}, whose
     * gases' formation enthalpies {@code gasFormation} gives. On the oxide, the oxide's enthalpy less the sulfide's
     * ({@link SolidHeats#base}); on reduced metal, less the sulfide's own (the metal is an element); a strip is that reversed,
     * so a strip and a rise back sum to 0.
     */
    public static double sulfidingHeat(Wear.SulfurHeld held, CatalystState from, double to, double catalystKilograms,
                                       java.util.function.ToDoubleFunction<String> gasFormation, SolidHeats solids) {
        double d = to - from.sulfided(), metal = d > 0 ? Math.min(from.reduced(), d) : d, oxide = d - metal;
        double base = held.base() * catalystKilograms / Wear.SULFUR, promoter = held.promoter() * catalystKilograms / Wear.SULFUR;
        double heat = (solids.base() * base + solids.promoter() * promoter) * oxide
                + ((solids.base() - solids.baseOxide()) * base + (solids.promoter() - solids.promoterOxide()) * promoter) * metal;
        for (var e : Wear.sulfiding(held, from, to, catalystKilograms).made().entrySet()) heat -= e.getValue() * gasFormation.applyAsDouble(e.getKey());
        return heat;
    }

    /**
     * One step of a burn of a zone (W3.5, for {@code ReactorOperation}): its state after the step; the gases made and taken
     * and the catalyst's own mass change ({@link Wear.Conversion}); and the step's standard heat, J (released above 0: the
     * formation enthalpies at 298.15 K of what was taken less what was made, coke counted as carbon and hydrogen elements).
     */
    public record BurnStep(CatalystState state, Wear.Conversion conversion, double heat) {}

    /** The share of the coke's carbon within which a burn step is its last. */
    private static final double LAST = 1e-12;

    /**
     * A zone of {@code catalystKilograms} in {@code state} burning for {@code hours} at {@code kelvin}, its coke's carbon
     * leaving as {@code carbonDioxide} and {@code carbonMonoxide} moles (the carbon surface steps' over the step, as
     * {@code Decoke} runs them on a wall; more than the coke holds burns what is left, the split kept). The coke's hydrogen
     * leaves as water and its sulfur as sulfur dioxide (S + O2) in the carbon's proportion ({@link #COKE_CARBON}); the sulfide burns in the same proportion of the coke
     * (all of it with the last coke, or at once where there is none): on the base metal MoS2 + 3.5 O2 → MoO3 + 2 SO2, on the
     * promoter NiS + 1.5 O2 → NiO + SO2 ({@code held}, {@link Wear#sulfurByRole}); the reduced metal turns to its oxide in the
     * same proportion (Mo + 1.5 O2 → MoO3, Ni + 0.5 O2 → NiO); the sites under hardened coke come back in the same proportion of the coke. Sintering at {@code kelvin} as in {@link #burn}. Oxygen is
     * taken for all of it. A burn to its end leaves the state {@link #burn} gives; a carbon within {@link #LAST} of what the
     * coke holds is the end (a caller that cuts its carbon to what is held lands an ulp to either side).
     */
    public static BurnStep burnStep(Pellet pellet, CatalystState state, double catalystKilograms, double carbonDioxide, double carbonMonoxide, double kelvin,
                                    double hours, Wear.SulfurHeld held, java.util.function.ToDoubleFunction<String> gasFormation, SolidHeats solids) {
        if (!(catalystKilograms >= 0) || !(carbonDioxide >= 0) || !(carbonMonoxide >= 0) || !(hours >= 0))
            throw new IllegalArgumentException("burn step: amounts at least 0");
        double carbonHeld = state.coke() * catalystKilograms * COKE_CARBON / Wear.CARBON_ATOM;
        double carbon = carbonDioxide + carbonMonoxide;
        boolean last = !(carbonHeld > 0) || carbon >= carbonHeld * (1 - LAST);
        if (last && carbon > 0) { carbonDioxide *= carbonHeld / carbon; carbonMonoxide *= carbonHeld / carbon; carbon = carbonHeld; }
        double share = last ? 1 : carbon / carbonHeld;
        double cokeBurnt = last ? state.coke() * catalystKilograms : carbon * Wear.CARBON_ATOM / COKE_CARBON;
        double water = cokeBurnt * COKE_HYDROGEN / Wear.HYDROGEN_ATOM / 2, cokeSulfur = cokeBurnt * COKE_SULFUR / Wear.SULFUR;
        double base = held.base() * state.sulfided() * share * catalystKilograms / Wear.SULFUR;
        double promoter = held.promoter() * state.sulfided() * share * catalystKilograms / Wear.SULFUR;
        double baseMetal = held.base() * state.reduced() * share * catalystKilograms / Wear.SULFUR;
        double promoterMetal = held.promoter() * state.reduced() * share * catalystKilograms / Wear.SULFUR;
        var made = new java.util.TreeMap<String, Double>();
        if (carbonDioxide > 0) made.put("CarbonDioxide", carbonDioxide);
        if (carbonMonoxide > 0) made.put("CarbonMonoxide", carbonMonoxide);
        if (water > 0) made.put("Water", water);
        if (base + promoter + cokeSulfur > 0) made.put("SulfurDioxide", base + promoter + cokeSulfur);
        double oxygen = carbonDioxide + .5 * carbonMonoxide + .5 * water + cokeSulfur + 1.75 * base + 1.5 * promoter + .75 * baseMetal + .5 * promoterMetal;
        if (oxygen > 0) made.put("Oxygen", -oxygen);
        double solid = -cokeBurnt - (base + promoter) * Wear.SULFUR + (1.5 * (base + baseMetal) + promoter + promoterMetal) * Wear.OXYGEN_ATOM;
        double heat = -solids.base() * base - solids.promoter() * promoter - solids.baseOxide() * baseMetal - solids.promoterOxide() * promoterMetal;
        for (var e : made.entrySet()) heat -= e.getValue() * gasFormation.applyAsDouble(e.getKey());
        var sintered = Wear.sinter(pellet, state, kelvin, hours);
        var next = new CatalystState(last ? 0 : Math.max(0, state.coke() - cokeBurnt / catalystKilograms), sintered.nickel(), sintered.vanadium(), sintered.mouthMetal(),
                sintered.mouthShare(), sintered.sintered(), last ? 0 : state.sulfided() * (1 - share), sintered.processHours(), 0, last ? 0 : state.hardened() * (1 - share))
                .withMetals(last ? 0 : state.sulfided() * (1 - share), last ? 0 : state.reduced() * (1 - share));
        return new BurnStep(next, new Wear.Conversion(made, solid), heat);
    }

    /** The catalyst after a burn: its state, and its design (a chelated preparation is standard after a burn). */
    public record Burnt(CatalystDesign design, CatalystState state) {}

    /**
     * A burn of {@code hours} at {@code kelvin}: coke and the sites it hardened on to 0, sulfided and reduced shares to 0 (the catalyst is an oxide again), sintering
     * above the pellet's limit temperature ({@link Wear#sinter}), a chelated preparation back to standard. Metals, the mouth
     * layer and the sintered share stay; the hours on stream do not change.
     */
    public static Burnt burn(Pellet pellet, CatalystState state, double kelvin, double hours) {
        var sintered = Wear.sinter(pellet, state, kelvin, hours);
        var burnt = new CatalystState(0, sintered.nickel(), sintered.vanadium(), sintered.mouthMetal(), sintered.mouthShare(), sintered.sintered(), 0, sintered.processHours());
        var d = pellet.design();
        var design = d.preparation() == CatalystDesign.Preparation.STANDARD ? d
                : new CatalystDesign(d.name(), d.form(), d.sizeMetres(), d.lengthRatio(), d.support(), d.poreVolume(), d.poreDiameterMetres(), d.macroporeShare(),
                        d.loadings(), d.additives(), CatalystDesign.Preparation.STANDARD, d.zeolite(), d.delivery(), d.texture());
        return new Burnt(design, burnt);
    }

    /**
     * The free metal carriers' diameter, m: the smallest fixed size of the {@code demetallation} records in {@code reactions}
     * (the records the bed solve hands to {@link Wear}); 0 where none has one, and then no mouth plugs by its metals.
     */
    public static double freeCarrier(java.util.List<com.wormzjl.icheme.science.reaction.Reaction> reactions) {
        double least = Double.POSITIVE_INFINITY;
        for (var r : reactions)
            if (r.law() instanceof com.wormzjl.icheme.science.reaction.Reaction.Catalytic law
                    && law.family() == com.wormzjl.icheme.science.reaction.Reaction.Catalytic.Family.DEMETALLATION && !law.size().ownMolecule())
                least = Math.min(least, law.size().diameterMetres());
        return Double.isFinite(least) ? least : 0;
    }

    /**
     * Whether the pore mouth of {@code pellet} in {@code state}, as it stands (coke and deposit), is plugged to free metal carriers
     * of {@code freeCarrier} metres: the mouth pore at most {@code freeCarrier / }{@link #PLUG_RATIO}, or no pore volume open (to
     * 1e-12 of it). The state alone: no hours, no temperature.
     */
    public static boolean plugged(Pellet pellet, CatalystState state, double freeCarrier) {
        return Activity.of(pellet, state).mouthPore() <= freeCarrier / PLUG_RATIO || Wear.open(pellet, state) <= 1e-12 * pellet.poreVolume();
    }

    /**
     * Whether {@code state} is spent: what the shop's burn ({@link #SHOP_KELVIN}, {@link #SHOP_HOURS}) leaves is still
     * {@link #plugged}, so a burn cannot open it.
     */
    public static boolean spent(Pellet pellet, CatalystState state, double freeCarrier) {
        return plugged(pellet, burn(pellet, state, SHOP_KELVIN, SHOP_HOURS).state(), freeCarrier);
    }
}
