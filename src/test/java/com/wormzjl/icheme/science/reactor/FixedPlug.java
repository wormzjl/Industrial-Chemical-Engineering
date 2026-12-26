package com.wormzjl.icheme.science.reactor;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.catalyst.Activity;
import com.wormzjl.icheme.science.catalyst.CatalystCatalog;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.CokeLaw;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.PoreDiffusion;
import com.wormzjl.icheme.science.catalyst.Wear;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.IntFunction;

/**
 * The law check's own scheme, as one harness on the production laws: an isothermal plug of 400 equal steps at a fixed hydrogen pressure, the hydrogen sulfide read from what the
 * steps before made ({@code hds}); nitrogen in one step ({@code hdn}); and a life on the fixture's {@code slices} states in series
 * (1: the bed's one state) whose metals each takes by {@link Wear#pass}, with the sulfur and nitrogen through the plug on their
 * mean state at a mark ({@code life}). The rates are
 * production's ({@link BedKinetics#first} on rows built here from the law check's constants, {@link Activity},
 * {@link PoreDiffusion}, {@link Wear}, {@link CokeLaw}); the loop of the life is production's {@link BedLife#run}. Properties
 * are the cases' stated ones. The fixture's units convert here: MPa, mol/cm³, cm³/(g s) and nm to SI.
 *
 * <p>Test code only: production holds no fixed plug, no bed-mean state and no isothermal assumption.
 */
final class FixedPlug {
    private FixedPlug() {
    }

    static final JsonObject LAW = read();
    static final JsonObject CONSTANTS = LAW.getAsJsonObject("constants"), CASES = LAW.getAsJsonObject("cases");
    static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    static final CatalystCatalog CATALYSTS = CATALOG.catalysts();
    static final String PACKAGE = "icheme:refinery";
    /** Pa per MPa; mol/m³ per mol/cm³; m³/(kg s) per cm³/(g s); m per nm. */
    static final double MEGAPASCAL = 1e6, PER_CUBIC_CENTIMETRE = 1e6, CUBIC_CENTIMETRE_PER_GRAM = 1e-3, NANOMETRE = 1e-9;
    /** A normal cubic metre per mole, as the law check's gas-to-oil ratio counts it. */
    static final double NORMAL_CUBIC_METRE = .022414;
    /** The steps of a plug. */
    static final int STEPS = 400;

    private static JsonObject read() {
        try (InputStream in = FixedPlug.class.getResourceAsStream(BedFixtureTest.FIXTURE)) {
            return JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in, BedFixtureTest.FIXTURE), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) { throw new AssertionError(e); }
    }

    static double d(JsonObject o, String key) { return o.get(key).getAsDouble(); }

    static double[] array(JsonArray a) {
        var out = new double[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsDouble();
        return out;
    }

    /** A feed as the law check gives it: mass shares of the cuts and each cut's tags, kg per kg of the cut. */
    record Feed(double[] w, double[] sulfur, double[] nitrogen, double[] nickel, double[] vanadium, double[] asphaltenes, double[] resins) {
        static Feed of(JsonObject o) {
            return new Feed(array(o.getAsJsonArray("w")), array(o.getAsJsonArray("sulfur")), array(o.getAsJsonArray("nitrogen")), array(o.getAsJsonArray("nickel")),
                    array(o.getAsJsonArray("vanadium")), array(o.getAsJsonArray("asphaltenes")), array(o.getAsJsonArray("resins")));
        }

        double mix(double[] per) {
            double x = 0;
            for (int i = 0; i < w.length; i++) x += w[i] * per[i];
            return x;
        }
    }

    /**
     * A case's operation, SI: K, Pa (total and hydrogen), the space velocity (1/h), the gas to oil (Nm³/m³), the sulfur classes'
     * mode, the share of the rate a partly wetted bed keeps (the law check's {@code o.wet}, 1 where absent).
     */
    record Op(double kelvin, double pascal, double hydrogenPascal, double lhsv, double gasToOil, String mode, double wet) {
        static Op of(JsonObject o) {
            return new Op(d(o, "T"), d(o, "P") * MEGAPASCAL, d(o, "pH2") * MEGAPASCAL, d(o, "lhsv"), d(o, "h2oil"), o.has("mode") ? o.get("mode").getAsString() : "three",
                    o.has("wet") ? d(o, "wet") : 1);
        }

        Op with(String mode, double wet) {
            return new Op(kelvin, pascal, hydrogenPascal, lhsv, gasToOil, mode, wet);
        }

        Op withLhsv(double space) {
            return new Op(kelvin, pascal, hydrogenPascal, space, gasToOil, mode, wet);
        }
    }

    /** A case's stated properties, SI: specific gravity, oil density (kg/m³), viscosity (Pa s), Henry constants (Pa m³/mol, the fixture's MPa cm³/mol). */
    record Properties(double gravity, double density, double viscosity, double hydrogenHenry, double sulfideHenry) {
        static Properties of(JsonObject o) {
            return new Properties(d(o, "sg"), d(o, "rhoL"), d(o, "muL"), d(o, "henryH2"), d(o, "henryH2S"));
        }
    }

    /** A cut as the law check reads it: molar mass (kg/mol), standard density (kg/m³) and normal boiling point (°C, the kernel case's). */
    record Cut(double molarMass, double standardDensity, double boilingCelsius) {
    }

    static final List<Cut> CUTS = cuts();

    private static List<Cut> cuts() {
        var pack = CATALOG.requirePackage(PACKAGE);
        var species = CATALOG.crackingSpecies(PACKAGE);
        double[] tb = array(CASES.getAsJsonObject("kernel").getAsJsonArray("tb"));
        var out = new ArrayList<Cut>();
        for (int i = 0; i < 12; i++) {
            String id = String.format(Locale.ROOT, "crude_pc%02d", i + 1);
            var s = species.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
            out.add(new Cut(s.molarMass(), pack.properties().get(pack.components().indexOf(id)).density(), tb[i]));
        }
        return List.copyOf(out);
    }

    /** A fixture pellet design (law units: mm, cm³/g, nm, oxide mass shares) as a finished design: the copy of {@code science/catalyst}'s fixture test. */
    static Pellet pellet(String name) {
        return Pellet.of(design(name), CATALYSTS);
    }

    /** A fixture pellet's design. */
    static CatalystDesign design(String name) {
        var d = CASES.getAsJsonObject("pellets").getAsJsonObject(name).getAsJsonObject("design");
        var loadings = new ArrayList<CatalystDesign.Loading>();
        loadings.add(new CatalystDesign.Loading("molybdenum", d(d, "MoO3")));
        if (d(d, "prom") > 0) loadings.add(new CatalystDesign.Loading(d.has("pair") && d.get("pair").getAsString().equals("Co") ? "cobalt" : "nickel", d(d, "prom")));
        var form = CatalystDesign.Form.valueOf(d.get("shape").getAsString().toUpperCase(Locale.ROOT));
        return CatalystDesign.checked(new CatalystDesign(name, form, d(d, "dp") * 1e-3, 3, Optional.of("gamma_alumina"), d(d, "Vp") * 1e-3,
                d(d, "dpore") * 1e-9, d(d, "macro"), loadings, CatalystDesign.Additives.NONE,
                d.has("typeII") ? CatalystDesign.Preparation.CHELATED : CatalystDesign.Preparation.STANDARD, Optional.empty(),
                CatalystDesign.Delivery.OXIDE, CatalystDesign.Texture.FINISHED));
    }

    static final Pellet REFERENCE = pellet("reference");

    // ---- the law check's constants, SI ----
    static final JsonObject MA = CONSTANTS.getAsJsonObject("maReference"), DIRECT = CONSTANTS.getAsJsonObject("DIRECT"), H2_PER_S = CONSTANTS.getAsJsonObject("H2_PER_S");
    /** Ma's reference: 360 °C and its dissolved hydrogen, mol/m³. */
    static final double MA_KELVIN = d(MA, "T"), MA_HYDROGEN = d(MA, "cH2") * PER_CUBIC_CENTIMETRE;
    static final double ORDER_H2 = d(CONSTANTS, "ORDER_H2"), BOUND_CARRIER = d(CONSTANTS, "boundCarrier_nm") * NANOMETRE;
    /** The hydrogen sulfide constant at 370 °C, m³/mol (the fixture's cm³/mol), and its reference temperature. */
    static final double SULFIDE_CONSTANT = d(CONSTANTS, "KH2S_370C") * 1e-6, SULFIDE_KELVIN = 643.15;

    /** A sulfur class's row: the law check's constant {@code k360} (cm³/(g s) (cm³/mol)^0.45 at Ma's 360 °C) and direct share. */
    static BedKinetics.Row sulfurRow(double k360, double direct, double diameter) {
        double constant = k360 * CUBIC_CENTIMETRE_PER_GRAM * DeterministicMath.pow(1 / PER_CUBIC_CENTIMETRE, ORDER_H2);
        boolean easy = direct == d(DIRECT, "easy");
        return new BedKinetics.Row(constant, d(CONSTANTS, "E_S"), MA_KELVIN, direct, Reaction.Catalytic.Size.fixed(diameter), ORDER_H2, MA_HYDROGEN,
                d(CONSTANTS, "RATIO_POWER"), SULFIDE_CONSTANT, SULFIDE_KELVIN, d(CONSTANTS, "KH2S_heat"), easy ? d(H2_PER_S, "easy") : 0,
                d(H2_PER_S, "direct"), d(H2_PER_S, "hyd"));
    }

    /** A nitrogen class's row: {@code k0} the law check's constant (cm³/(g s) at Ma's 360 °C and his dissolved hydrogen), first order in hydrogen. */
    static BedKinetics.Row nitrogenRow(double k0, double diameter) {
        double order = d(CONSTANTS, "ORDER_N");
        double constant = k0 * CUBIC_CENTIMETRE_PER_GRAM / DeterministicMath.pow(MA_HYDROGEN, order);
        return new BedKinetics.Row(constant, d(CONSTANTS, "E_N"), MA_KELVIN, 0, Reaction.Catalytic.Size.fixed(diameter), order, MA_HYDROGEN, 0, 0, SULFIDE_KELVIN, 0,
                0, 0, 0);
    }

    /** A sulfur class on a cut: its share of the cut's sulfur, its row and the reacting molecule's diameter (m). */
    record SulfurClass(double share, BedKinetics.Row row, double diameter) {
    }

    /** The cut's own molecule, m: the law check's {@code dMol} on its specific gravity, through production's {@link BedKinetics#diameter}. */
    static double ownDiameter(int i) {
        var own = new BedKinetics.Row(0, 0, 1, 0, Reaction.Catalytic.Size.own(), 0, 0, 0, 0, 1, 0, 0, 0, 0);
        return BedKinetics.diameter(own, CUTS.get(i).molarMass(), CUTS.get(i).standardDensity());
    }

    /** The law check's {@code classes(f, i, mode)}: the free classes by the cut's boiling point, then the bound class. */
    static List<SulfurClass> sulfurClasses(Feed f, int i, String mode) {
        double tb = CUTS.get(i).boilingCelsius();
        double h = .6 * Math.min(1, Math.max(0, (tb - 270) / (350 - 270)));
        double b = !(f.sulfur[i] > 0) ? 0 : Math.min(1, d(CONSTANTS, "BOUND_CAP") * (f.asphaltenes[i] + f.resins[i]) / f.sulfur[i]);
        double free = 1 - b, dm = ownDiameter(i);
        double[] kg = array(CONSTANTS.getAsJsonArray("classConstants360C"));
        var lumps = CONSTANTS.getAsJsonObject("lumps");
        double easy = d(DIRECT, "easy"), hindered = d(DIRECT, "hindered"), refractory = d(DIRECT, "refractory");
        double[][] rows = switch (mode) {
            case "four" -> new double[][]{{(1 - h) * 39 / 59, kg[0], easy}, {(1 - h) * 20 / 59, kg[1], easy}, {h * 26 / 41, kg[2], hindered}, {h * 15 / 41, kg[3], refractory}};
            case "two" -> new double[][]{{1 - h, d(lumps, "easy"), easy}, {h, d(lumps, "hard"), (26 * hindered + 15 * refractory) / 41}};
            default -> new double[][]{{1 - h, d(lumps, "easy"), easy}, {h * 26 / 41, kg[2], hindered}, {h * 15 / 41, kg[3], refractory}};
        };
        var out = new ArrayList<SulfurClass>();
        for (double[] r : rows) out.add(new SulfurClass(r[0] * free, sulfurRow(r[1], r[2], dm), dm));
        out.add(new SulfurClass(b, sulfurRow(d(CONSTANTS, "K_BOUND"), d(DIRECT, "bound"), BOUND_CARRIER), BOUND_CARRIER));
        return out;
    }

    /** A fresh pellet's pores: every site working, the pellet's own mesopores (the law check's plug without a state). */
    static BedKinetics.Pores fresh(Pellet pellet) {
        return new BedKinetics.Pores() {
            @Override public double sites() { return 1; }
            @Override public double effective(double bulk, double diameter) { return PoreDiffusion.effective(bulk, pellet, diameter, pellet.poreDiameter()); }
        };
    }

    /**
     * The bed-mean state of the law check's life at a mark: the mean share of the sites working, and the mean mouth layer's share,
     * mouth pore and core pore in series.
     */
    static BedKinetics.Pores mean(Pellet pellet, List<Activity> slices) {
        double sites = 0, mouth = 0, mouthPore = 0, core = 0;
        for (var a : slices) { sites += a.sites(); mouth += a.mouthShare(); mouthPore += a.mouthPore(); core += a.corePore(); }
        int n = slices.size();
        double aS = sites / n, fM = mouth / n, dsM = mouthPore / n, dcM = core / n;
        return new BedKinetics.Pores() {
            @Override public double sites() { return aS; }
            @Override public double effective(double bulk, double diameter) {
                double a = PoreDiffusion.effective(bulk, pellet, diameter, dsM), b = PoreDiffusion.effective(bulk, pellet, diameter, dcM);
                return a <= 0 ? 1e-30 : 1 / (fM / a + (1 - fM) / b);
            }
        };
    }

    /** The oil's residence on the whole bed, kg of catalyst × s per m³ of oil: the law check's {@code tau}. */
    static double residence(Pellet pellet, Op o, Properties p) {
        return pellet.bulkDensity() * 3600 / (o.lhsv * 999 * p.gravity / p.density);
    }

    /** A plug's sulfur: in and out (kg per kg of oil), the mean effectiveness and the hydrogen taken (mol per kg of oil). */
    record Sulfur(double in, double out, double effectiveness, double hydrogen) {
        double removed() { return 1 - out / in; }
    }

    private static double total(double[][] s) {
        double x = 0;
        for (double[] c : s) {
            double y = 0;
            for (double v : c) y += v;
            x += y;
        }
        return x;
    }

    /**
     * The law check's {@code hds}: {@link #STEPS} equal steps of the bed's residence at the case's temperature and hydrogen
     * pressure, each class first order at {@link BedKinetics#first}, the hydrogen sulfide from the sulfur the steps before
     * removed, at the gas's share of the pressure. {@code capacity}: the law check's {@code memory: 'capacity'} at the half.
     */
    static Sulfur sulfur(Feed f, Pellet pellet, Op o, Properties p, IntFunction<List<SulfurClass>> classes, BedKinetics.Pores pores, boolean capacity) {
        int n = f.w.length;
        double gas = o.gasToOil / NORMAL_CUBIC_METRE / (999 * p.gravity);
        double hydrogen = o.hydrogenPascal / p.hydrogenHenry, tau = residence(pellet, o, p);
        var cls = new ArrayList<List<SulfurClass>>();
        double[][] s = new double[n][];
        for (int i = 0; i < n; i++) {
            cls.add(f.w[i] > 0 ? classes.apply(i) : List.of());
            s[i] = new double[cls.get(i).size()];
            for (int c = 0; c < s[i].length; c++) s[i][c] = f.w[i] * f.sulfur[i] * cls.get(i).get(c).share();
        }
        double s0 = total(s), etaSum = 0, h2 = 0;
        long etaN = 0;
        for (int st = 0; st < STEPS; st++) {
            if (capacity && st == STEPS / 2) for (int i = 0; i < n; i++) {
                if (f.w[i] <= 0) continue;
                double pool = s[i][0] + s[i][3], bound = Math.min(pool, f.w[i] * f.sulfur[i] * cls.get(i).get(3).share());
                s[i][0] = pool - bound; s[i][3] = bound;
            }
            double made = (s0 - total(s)) / Wear.SULFUR;
            double sulfide = (o.pascal * made / (gas + made)) / p.sulfideHenry;
            var liquid = new BedKinetics.Liquid(o.kelvin, p.viscosity, hydrogen, sulfide, o.wet);
            for (int i = 0; i < n; i++) {
                if (f.w[i] <= 0) continue;
                for (int c = 0; c < s[i].length; c++) {
                    var k = cls.get(i).get(c);
                    if (!(k.share() > 0)) continue;
                    var rate = BedKinetics.first(k.row(), pellet, REFERENCE, pores, liquid, k.diameter());
                    etaSum += rate.effectiveness(); etaN++;
                    double before = s[i][c];
                    s[i][c] *= DeterministicMath.exp(-rate.constant() * (tau / STEPS));
                    h2 += (before - s[i][c]) / Wear.SULFUR * rate.hydrogen();
                }
            }
        }
        return new Sulfur(s0, total(s), etaSum / etaN, h2);
    }

    /** A plug's nitrogen in and out, kg per kg of oil. */
    record Nitrogen(double in, double out) {
        double removed() { return in > 0 ? 1 - out / in : 0; }
    }

    /** The law check's {@code hdn}: each cut's free and bound nitrogen, first order over the whole residence. */
    static Nitrogen nitrogen(Feed f, Pellet pellet, Op o, Properties p, BedKinetics.Pores pores) {
        double tau = residence(pellet, o, p);
        var liquid = new BedKinetics.Liquid(o.kelvin, p.viscosity, o.hydrogenPascal / p.hydrogenHenry, 0, o.wet);
        double n0 = 0, out = 0, cap = d(CONSTANTS, "N_CAP");
        for (int i = 0; i < f.w.length; i++) {
            if (f.w[i] <= 0 || !(f.nitrogen[i] > 0)) continue;
            double held = Math.min(1, cap * (f.asphaltenes[i] + f.resins[i]) / f.nitrogen[i]);
            double[][] classes = {{1 - held, ownDiameter(i), d(CONSTANTS, "K_NF")}, {held, BOUND_CARRIER, d(CONSTANTS, "K_NB")}};
            for (double[] c : classes) {
                if (!(c[0] > 0)) continue;
                var rate = BedKinetics.first(nitrogenRow(c[2], c[1]), pellet, REFERENCE, pores, liquid, c[1]);
                double a = f.w[i] * f.nitrogen[i] * c[0];
                n0 += a;
                out += a * DeterministicMath.exp(-rate.constant() * tau);
            }
        }
        return new Nitrogen(n0, out);
    }

    /** The law check's {@code hda}: each cut's acids ({@code acid}, mg of KOH per g of the cut), first order over the whole residence, on the bundled record's row. */
    static Nitrogen acids(Feed f, double[] acid, Pellet pellet, Op o, Properties p, BedKinetics.Pores pores) {
        double tau = residence(pellet, o, p), order = d(CONSTANTS, "ORDER_ACID");
        var liquid = new BedKinetics.Liquid(o.kelvin, p.viscosity, o.hydrogenPascal / p.hydrogenHenry, 0, o.wet);
        var row = new BedKinetics.Row(d(CONSTANTS, "K_ACID") * CUBIC_CENTIMETRE_PER_GRAM / DeterministicMath.pow(MA_HYDROGEN, order), d(CONSTANTS, "E_ACID"), MA_KELVIN, 0,
                Reaction.Catalytic.Size.own(), order, 0, 0, 0, SULFIDE_KELVIN, 0, 3, 0, 0);
        double in = 0, out = 0;
        for (int i = 0; i < f.w.length; i++) {
            if (f.w[i] <= 0 || !(acid[i] > 0)) continue;
            double a = f.w[i] * acid[i];
            in += a;
            out += a * DeterministicMath.exp(-BedKinetics.first(row, pellet, REFERENCE, pores, liquid, ownDiameter(i)).constant() * tau);
        }
        return new Nitrogen(in, out);
    }

    /** A case's metal classes (the law check's {@code metalClasses}), diameters in m. */
    static List<Wear.MetalClass> metalClasses(JsonArray classes) {
        var out = new ArrayList<Wear.MetalClass>();
        for (var e : classes) {
            var c = e.getAsJsonObject();
            out.add(new Wear.MetalClass(c.get("metal").getAsString().equals("V") ? Wear.Metal.VANADIUM : Wear.Metal.NICKEL, d(c, "share"), d(c, "d") * NANOMETRE,
                    c.has("asph") && c.get("asph").getAsBoolean()));
        }
        return out;
    }

    /** The coke level at the case's state against the law check's reference (653.15 K, 12 MPa of hydrogen; {@code cokeReference} its properties). */
    static CokeLaw.Level cokeLevel(Feed f, Pellet pellet, Op o, Properties p, Properties cokeReference) {
        var ref = CONSTANTS.getAsJsonObject("COKE_REF");
        double ratio = (o.hydrogenPascal / p.hydrogenHenry) / (d(ref, "pH2") * MEGAPASCAL / cokeReference.hydrogenHenry);
        return CokeLaw.level(pellet, REFERENCE, f.mix(f.asphaltenes), f.mix(f.resins), ratio, o.kelvin);
    }

    /**
     * The law check's {@code life} without a hold, through production's {@link BedLife#run}: the fixture's {@code slices} states
     * in series (1: the bed's one state, as the solve's zone), each run as a zone of its own.
     */
    static BedLife.Life life(Feed f, Pellet pellet, Op o, Properties p, Properties cokeReference, List<Wear.MetalClass> classes, int slices, double stepHours,
                             double hours, double[] marks) {
        var level = cokeLevel(f, pellet, o, p, cokeReference);
        double tM = d(CONSTANTS, "T_M"), eM = d(CONSTANTS, "E_M"), v = d(CONSTANTS, "freeVanadium") * CUBIC_CENTIMETRE_PER_GRAM;
        double oil = o.lhsv * 999 * p.gravity / pellet.bulkDensity() * slices * stepHours;
        var c = new Wear.Conditions(o.kelvin, p.viscosity, o.wet, residence(pellet, o, p) / slices, oil, stepHours, level.level(), level.hardening(),
                new Wear.Rate(v, eM, tM), new Wear.Rate(v * d(CONSTANTS, "nickelFactor"), eM, tM),
                new Wear.Rate(d(CONSTANTS, "asphalteneConversion") * CUBIC_CENTIMETRE_PER_GRAM, d(CONSTANTS, "E_A"), tM), d(CONSTANTS, "D_ASPH") * NANOMETRE);
        double metal0 = f.mix(f.nickel) + f.mix(f.vanadium);
        var pellets = new ArrayList<Pellet>();
        var start = new ArrayList<CatalystState>();
        for (int s = 0; s < slices; s++) { pellets.add(pellet); start.add(new CatalystState(CokeLaw.FAST * level.level(), 0, 0, 0, 0, 0, 1, 0)); }
        var conditions = new ArrayList<Wear.Conditions>();
        for (int s = 0; s < slices; s++) conditions.add(c);
        BedLife.Solve solve = (t, states, mark) -> {
            double[] metal = new double[classes.size()];
            for (int q = 0; q < metal.length; q++) metal[q] = metal0 * classes.get(q).share();
            var passes = new ArrayList<Wear.Pass>();
            double asphaltenes = 1;
            for (var state : states) {
                var pass = Wear.pass(pellet, state, classes, metal, c);
                asphaltenes *= pass.asphaltenesLeft();
                for (int q = 0; q < metal.length; q++) metal[q] -= pass.removed()[q];
                passes.add(pass);
            }
            double left = 0;
            for (double m : metal) left += m;
            double sulfur = Double.NaN, nitrogen = Double.NaN;
            if (mark) {
                var pores = mean(pellet, passes.stream().map(Wear.Pass::activity).toList());
                sulfur = sulfur(f, pellet, o, p, i -> sulfurClasses(f, i, o.mode()), pores, false).removed();
                nitrogen = nitrogen(f, pellet, o, p, pores).removed();
            }
            var readings = new BedLife.Readings(sulfur, nitrogen, 1 - left / metal0, part(classes, metal, metal0, Wear.Metal.NICKEL),
                    part(classes, metal, metal0, Wear.Metal.VANADIUM), 1 - asphaltenes, 0);
            return new BedLife.Solved(passes, conditions, classes, readings);
        };
        // the law check's own metal classes, no catalytic records: no free carrier (a zone is spent with no pore volume open)
        return BedLife.run(pellets, start, solve, hours, stepHours, marks, 0);
    }

    /** The share of a metal's feed the bed removed: the law check's {@code part}. */
    private static double part(List<Wear.MetalClass> classes, double[] left, double metal0, Wear.Metal metal) {
        double share = 0, rest = 0;
        for (int q = 0; q < classes.size(); q++) if (classes.get(q).metal() == metal) { share += classes.get(q).share(); rest += left[q]; }
        return share > 0 ? 1 - rest / (metal0 * share) : 0;
    }
}
