package com.wormzjl.icheme.science.catalyst;

import com.wormzjl.icheme.science.math.DeterministicMath;
import java.util.Objects;

/**
 * A catalyst's pellet, derived from its design and never saved (batch 2026-12-12-catalyst-records, K2.3;
 * CATALYST_REACTOR_PLAN.md 3.2, CATALYST_COMPOSITION_PLAN.md 3 and 4): the finished texture, the densities, the bed void and
 * the diffusion length by form, the monolayer cover, the sites and the strength of each function. SI throughout. The
 * formulas are the law check's {@code onSupport} and {@code pellet} ({@code tools/catalyst-law/law.mjs}), pinned by its
 * fixture's {@code pellets} at a relative 1e-9 ({@code CatalystLawFixtureTest}).
 *
 * <p>Fields: {@code surface} m²/kg; {@code poreVolume} m³/kg; {@code poreDiameter} m; {@code macroporeShare};
 * {@code porosity}; {@code pelletDensity} and {@code bulkDensity} kg/m³; {@code bedVoid}; {@code length} m (the pellet's
 * volume over its outer surface); {@code cover} the base metal over one layer; {@code promoterRatio} promoter over promoter
 * and base metal (atoms); {@code sites} the dispersed base metal, as kg of molybdenum trioxide of equal atoms per kg,
 * times the promoter's curve (the direct route's sites); {@code direct}, {@code hydrogenation} and {@code hydrogenSulfide}
 * the pair's, preparation's and phosphorus' factors per site against nickel-molybdenum (hydrogenation carries its own
 * promoter curve and the top layer's share); {@code demetallation} the sites the metals' laws read; {@code acidSites}
 * mol/kg; {@code crushStrength} Pa; {@code limitKelvin} the support's largest temperature.
 */
public record Pellet(CatalystDesign design, double surface, double poreVolume, double poreDiameter, double macroporeShare, double porosity,
                     double pelletDensity, double bulkDensity, double bedVoid, double length, double cover, double promoterRatio, double sites,
                     double direct, double hydrogenation, double hydrogenSulfide, double demetallation, double acidSites, double crushStrength,
                     double limitKelvin) {
    /** Avogadro's number, the law check's (6.02214e23 per mol). */
    public static final double AVOGADRO = 6.02214e23;
    /** Molybdenum trioxide's molar mass, kg/mol: the base metal's sites are counted as it. */
    public static final double MOLYBDENUM_TRIOXIDE = 0.14394;
    /** Phosphorus pentoxide's molar mass (kg/mol) and density (kg/m³, the law check's RHO_OXIDE.P2O5, recalled). */
    public static final double PHOSPHORUS_PENTOXIDE = 0.14194, PHOSPHORUS_PENTOXIDE_DENSITY = 2390;
    /** The least finished pore volume, m³/kg (composition plan 5: 0.15 cm³/g, "the pores are full"). */
    public static final double LEAST_FINISHED_PORE_VOLUME = .15e-3;
    /** The skeleton density and the atoms of one layer where a design has no support (stated, no source: the law check's alumina values). */
    public static final double BARE_SKELETON = 3200, BARE_MONOLAYER = 4.2e18;
    /** The promoter's curve: its maximum at a ratio of 0.3 (FIT on READ, law check). */
    public static final double PROMOTER_BEST = 0.3;
    /** The unpromoted sulfide against the promoted one at its best ratio: direct route 0.07, hydrogenation route 0.68 (K0.1, FIT on READ). */
    public static final double UNPROMOTED_DIRECT = 0.07, UNPROMOTED_HYDROGENATION = 0.68;
    /** A chelated preparation per site: direct route 1.5, hydrogenation 3 (READ, Hensen), and 1.6 layers dispersed (FIT, K0.8). */
    public static final double CHELATED_DIRECT = 1.5, CHELATED_HYDROGENATION = 3, CHELATED_LAYERS = 1.6;
    /** Crush strength {@code σ0 exp(−b ε)}, ε the pellet's porosity: 31 MPa and 5 (stated, no source: they give 1.4 MPa at a porosity of 0.62, the screens plan's figure). */
    public static final double CRUSH_STRENGTH = 31e6, CRUSH_POWER = 5;
    /** Framework aluminium per kg of a zeolite of silicon to aluminium ratio {@code r}: 1 / (0.060 (1 + r)) mol/kg (stated, no source: one tetrahedron of 60 g/mol per T atom). */
    public static final double TETRAHEDRON = 0.060;

    /** A form's diffusion length over its size and its bed void. */
    public record Shape(double lengthOverSize, double bedVoid) {}

    /**
     * The form's length over size (volume over outer surface of a long extrudate) and bed void: sphere 1/6 and 0.38, cylinder
     * 1/4 and 0.36, trilobe 0.1416 and 0.43 (the law check's SHAPES, derived; catalyst-structure.md section 7); quadrilobe:
     * four touching lobes with their centres on a square, (3π/4 + 1) / (3π) / (1 + √2), its void taken as the trilobe's; ring
     * with a bore of half its diameter: (D − d) / 4 = 1/8, the cylinder's bed with the bores open, 1 − (1 − 0.36) × 3/4 (derived).
     */
    public static Shape shape(CatalystDesign.Form form) {
        return switch (form) {
            case SPHERE -> new Shape(1.0 / 6, .38);
            case CYLINDER -> new Shape(1.0 / 4, .36);
            case TRILOBE -> new Shape(.1416, .43);
            case QUADRILOBE -> new Shape((3 * Math.PI / 4 + 1) / (3 * Math.PI) / (1 + Math.sqrt(2)), .43);
            case RING -> new Shape(1.0 / 8, 1 - (1 - .36) * .75);
        };
    }

    /** A pair's factors per site against nickel-molybdenum: direct route, hydrogenation route, hydrogen sulfide constant. */
    public record Pair(double direct, double hydrogenation, double hydrogenSulfide) {
        /** Nickel-molybdenum, the reference. */
        public static final Pair NICKEL = new Pair(1, 1, 1);
        /** Cobalt with either base metal: hydrogenation 0.5, hydrogen sulfide 0.6 (FIT on READ, law check PAIRS.Co). */
        public static final Pair COBALT = new Pair(1, .5, .6);
        /** Nickel-tungsten: direct 0.7 (RECALLED), hydrogenation 2 (READ, US 4,940,530). */
        public static final Pair NICKEL_TUNGSTEN = new Pair(.7, 2, 1);
    }

    public Pellet {
        Objects.requireNonNull(design);
    }

    /**
     * The pellet of {@code design}, whose support and phases {@code catalog} holds ({@link CatalystCatalog#check}). A
     * {@link CatalystDesign.Texture#SUPPORT} design is first made into its finished texture: the surface is kept per kg of
     * support, and each oxide takes its own volume out of the pores ({@code onSupport}).
     */
    public static Pellet of(CatalystDesign design, CatalystCatalog catalog) {
        CatalystCatalog.check(design, catalog.supports(), catalog.phases());
        var support = design.support().map(catalog.supports()::get);
        double base = 0, baseMass = MOLYBDENUM_TRIOXIDE, promoterMoles = 0, nickel = 0, cobalt = 0, oxides = design.additives().phosphorusPentoxide();
        double taken = design.additives().phosphorusPentoxide() / PHOSPHORUS_PENTOXIDE_DENSITY;
        boolean tungsten = false;
        for (var loading : design.loadings()) {
            var phase = catalog.phases().get(loading.phase());
            oxides += loading.massShare();
            taken += loading.massShare() / phase.density();
            switch (phase.role()) {
                case BASE -> {
                    // The law check's base is tungsten's trioxide where there is any, else molybdenum's; two base metals count as the first's atoms.
                    if (loading.phase().equals("tungsten")) tungsten = true;
                    if (base == 0 || loading.phase().equals("tungsten")) baseMass = phase.molarMass();
                    base += loading.massShare();
                }
                case PROMOTER -> {
                    promoterMoles += loading.massShare() / phase.molarMass(); // each promoter oxide by its own formula mass
                    if (loading.phase().equals("cobalt")) cobalt += loading.massShare(); else nickel += loading.massShare();
                }
                case NOBLE -> { }
            }
        }
        double poreVolume = design.poreVolume(), poreDiameter = design.poreDiameterMetres(), macro = design.macroporeShare();
        if (design.texture() == CatalystDesign.Texture.SUPPORT) {
            double surface = 4 * poreVolume * (1 - macro) / poreDiameter * (1 - oxides);
            poreVolume = poreVolume * (1 - oxides) - taken;
            if (!(poreVolume >= LEAST_FINISHED_PORE_VOLUME))
                throw new IllegalArgumentException("phases: the finished pore volume is " + poreVolume + " m3/kg, under " + LEAST_FINISHED_PORE_VOLUME + " (the pores are full)");
            poreDiameter = 4 * poreVolume * (1 - macro) / surface;
        }
        double skeleton = support.map(CatalystSupport::skeletonDensity).orElse(BARE_SKELETON);
        double layerAtoms = support.map(CatalystSupport::monolayerAtomsPerSquareMetre).orElse(BARE_MONOLAYER);
        double porosity = poreVolume * skeleton / (1 + poreVolume * skeleton);
        double pelletDensity = skeleton * (1 - porosity);
        double surface = 4 * poreVolume * (1 - macro) / poreDiameter;
        var shape = shape(design.form());
        double bulk = pelletDensity * (1 - shape.bedVoid());
        double crush = CRUSH_STRENGTH * DeterministicMath.exp(-CRUSH_POWER * porosity);
        double limit = support.map(CatalystSupport::largestKelvin).orElse(Double.POSITIVE_INFINITY);
        double carrier = 1 - oxides;
        double acid = support.map(s -> s.acidSites() * carrier).orElse(0.0)
                + design.zeolite().map(z -> z.share() / (TETRAHEDRON * (1 + z.siliconAluminiumRatio())) * carrier).orElse(0.0);
        double length = shape.lengthOverSize() * design.sizeMetres();
        if (base == 0)
            return new Pellet(design, surface, poreVolume, poreDiameter, macro, porosity, pelletDensity, bulk, shape.bedVoid(), length, 0, 0, 0, 0, 0, 0, 0, acid, crush, limit);
        boolean chelated = design.preparation() == CatalystDesign.Preparation.CHELATED;
        double monolayer = layerAtoms * surface / AVOGADRO * baseMass; // kg of the base oxide per kg at one layer
        double cover = base / monolayer;
        double dispersed = Math.min(base, (chelated ? CHELATED_LAYERS : 1) * monolayer) * MOLYBDENUM_TRIOXIDE / baseMass;
        double baseMoles = base / baseMass, ratio = promoterMoles / (promoterMoles + baseMoles);
        double volcano = ratio / PROMOTER_BEST * DeterministicMath.exp(1 - ratio / PROMOTER_BEST);
        double g = UNPROMOTED_DIRECT + (1 - UNPROMOTED_DIRECT) * volcano, gH = UNPROMOTED_HYDROGENATION + (1 - UNPROMOTED_HYDROGENATION) * volcano;
        var pair = cobalt > nickel ? Pair.COBALT : tungsten ? Pair.NICKEL_TUNGSTEN : Pair.NICKEL;
        double x = design.additives().phosphorusPentoxide() / PHOSPHORUS_PENTOXIDE * 2 / baseMoles / .43;
        double phosphorusHydrogenation = x <= 1 ? 1 + .68 * x : Math.max(1.39, 1.68 - 1.26 * (x - 1)), phosphorusDirect = 1 + .35 * Math.min(x, 1.25);
        double top = Math.min(base, monolayer) / Math.min(base, (chelated ? CHELATED_LAYERS : 1) * monolayer);
        double direct = pair.direct() * Math.max(chelated ? CHELATED_DIRECT : 1, phosphorusDirect);
        double hydrogenation = pair.hydrogenation() * Math.max(chelated ? CHELATED_HYDROGENATION : 1, phosphorusHydrogenation) * gH / g * top;
        double sites = dispersed * g;
        return new Pellet(design, surface, poreVolume, poreDiameter, macro, porosity, pelletDensity, bulk, shape.bedVoid(), length, cover, ratio, sites,
                direct, hydrogenation, pair.hydrogenSulfide(), sites, acid, crush, limit);
    }
}
