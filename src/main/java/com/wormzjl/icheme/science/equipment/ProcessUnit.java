package com.wormzjl.icheme.science.equipment;

import org.jetbrains.annotations.Nullable;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Nozzle;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

import static com.wormzjl.icheme.science.equipment.Mesh.*;

/**
 * A standalone process unit (owner request and decisions 2026-10-16, batch 2026-10-15-custom-equipment-rendering,
 * {@code STANDALONE_UNITS_PLAN.md}): a shell-and-tube heat exchanger, a kettle reboiler, an air cooler bay or a steam
 * ejector, drawn only. The player places it with the constructor and runs the pipes; its nozzles take the pipe's size.
 *
 * <p>Sizes, from the physics of the plan. An exchanger (TEMA AES) of shell D and tubes L holds about 1,260 D² tubes of
 * 3/4" on a 1" pitch, about 75 D² L m² of surface; its tubes are at least 3 D long. A kettle's bundle of D_b lies in a
 * shell of 1.6 D_b with vapour space over the pool. An air cooler is a bank of single-pass bays in parallel and in series
 * ({@link Bank}), each 1.5 to 3 m wide and 2 to 6 m long where its one to three fans cover at least 40 % of its bundle
 * face (API 661; owner requests 2026-10-16: smaller bays, banks), its fans, rings and motors Blender parts ({@link Part}).
 * An ejector's proportions follow its suction s (8.3 s long).
 *
 * <p>Built in the unit's frame, which stands as a vertical vessel's ({@link EquipmentShape}): y up from the ground, the
 * front (frame -z) towards the constructor, a lying unit's axis along z with its channel (the air cooler's inlet header)
 * at the front. Every nozzle's centre line runs through cell centres and its flange face lies on a block face; the block
 * beyond each face is left free for a pipe. {@code diameter}, {@code tangentLength} and {@code support} of the shape are
 * the unit's own sizes: an exchanger's shell, tube length and the height of its shell's bottom; a kettle's bundle, tube
 * length and the height of its kettle's bottom; an air cooler's bay width, bay length and the height of its bundle; an
 * ejector's suction, 1 (unused) and the height of its discharge flange.
 */
public final class ProcessUnit {
    private static final int CACHE = 64;
    private static final BoundedCache<EquipmentShape, ProcessUnit> BUILT = new BoundedCache<>(CACHE);

    /**
     * Steps of an exchanger's shell and a kettle's bundle, and of an ejector's suction, m; the largest suction of an
     * ejector on a single post (owner request 2026-10-16: "allow smaller ejectors").
     */
    public static final double SHELL_STEP = .25, SUCTION_STEP = .05, SMALL_EJECTOR = .2;
    /**
     * An air cooler bay's lengths, m (header to header, whole metres; owner request 2026-10-16: "allow smaller ejectors and
     * ACs"); its width runs from 1.5 to 3 m in 0.5 m steps. A bay is built only where its fans cover {@link #FAN_COVERAGE}
     * of its bundle face (API 661), which a bay under 1.5 m wide never does.
     */
    public static final int MIN_BAY_LENGTH = 2, MAX_BAY_LENGTH = 12;
    public static final double FAN_COVERAGE = .4;
    /**
     * Air cooler parts, m: the largest header depth along the tubes, a header's height, the bundle's depth, and the
     * deepest a fan ring and guard hang under the plenum (the Blender ring is 0.35 of its fan deep).
     */
    static final double HEADER = .6, HEADER_HEIGHT = .6, BUNDLE = .5, RING_DEPTH = .9;
    /**
     * A fan ring's widest parts, its top flange and its bellmouth rim, in rotor diameters (the Blender part
     * {@code ac_fan_ring}); fans are sized so that rings side by side keep apart (owner report 2026-10-16). Public: the
     * fans' diameter ({@link UnitRatings}) reads it as the drawing does.
     */
    public static final double RING_OD = 1.12;

    /**
     * An air cooler bank (owner request 2026-10-16: "AC should be able to be built in series & parallel", decided: one bank
     * unit with its manifolds and crossovers): {@code parallel} trains of bays side by side across the frame's x, each
     * {@code series} bays back to back along z. Single-pass bays: the process enters a train at its first bay's front
     * header and crosses from each back header to the next front header; the bank has one inlet and one outlet.
     */
    public record Bank(int parallel, int series) {
        public static final Bank ONE = new Bank(1, 1);
        public static final int MAX_PARALLEL = 6, MAX_SERIES = 4;

        public Bank {
            if (parallel < 1 || parallel > MAX_PARALLEL || series < 1 || series > MAX_SERIES)
                throw new IllegalArgumentException("A bank is 1 to " + MAX_PARALLEL + " bays in parallel by 1 to " + MAX_SERIES + " in series, not " + parallel + " × " + series);
        }

        public int bays() {
            return parallel * series;
        }

        public int[] encode() {
            return new int[]{parallel, series};
        }

        /** @throws IllegalArgumentException unless {@code values} holds the bays in parallel and in series, in range */
        public static Bank decode(int[] values) {
            if (values.length != 2) throw new IllegalArgumentException("A bank holds its bays in parallel and in series");
            return new Bank(values[0], values[1]);
        }
    }

    /** A bay's fans: how many, along its tubes, and their diameter, m. */
    public record Fans(int count, double diameter) {
    }

    /**
     * Heights under an air cooler's bundle for its fans, m above grade: the plenum's floor 0.2 + 0.4 D under the bundle,
     * the ring and guard hanging {@code up} (at most {@link #RING_DEPTH}, drawn at 0.35 of it) down to the ring's
     * {@code inlet}, the {@code rotor} turning a sixth of the way down, and the motor (scaled {@code motor}, smaller for
     * a small fan) under the guard on its shaft.
     */
    public record FanStack(double floor, double up, double rotor, double inlet, double motor, double motorTop, double motorBottom) {
        public static FanStack of(double bundle, double fan) {
            double up = Math.min(fan, RING_DEPTH), floor = bundle - (.2 + .4 * fan), motor = Math.max(.45, Math.min(1, fan / 1.9)), motorTop = floor - .35 * up - .03;
            return new FanStack(floor, up, floor - .15 * up, floor - .35 * up, motor, motorTop, motorTop - .58 * motor);
        }
    }

    /** Steelwork, m: a post's section, a beam's depth and flange. */
    static final double POST = .2, BEAM = .2, FLANGE_BEAM = .15;

    // ---- Sizes: each kind's design ({@link UnitDesign}) ---------------------------------------------------------------

    /**
     * The lowest support, m. It stays beside the design's own (finding E3): it takes the second size as the shape holds
     * it, a {@code double}, and truncates it to the design's whole number.
     */
    public static int minSupport(Kind kind, double diameter, double length) {
        return UnitDesign.of(kind).minSupport(diameter, (int) length);
    }

    /**
     * The lowest support of a unit that states trickle-bed zones and a quench mask (shape fields 21): a trickle bed's
     * {@link TrickleBedReactorDesign#leastSupport}, which is {@link #minSupport(Kind, double, double)} with nothing stated.
     */
    public static int minSupport(Kind kind, double diameter, double length, List<Double> zones, int quenchMask) {
        return kind == Kind.TRICKLE_BED_REACTOR && !zones.isEmpty() ? TrickleBedReactorDesign.leastSupport(diameter, (int) length, zones, quenchMask)
                : minSupport(kind, diameter, length);
    }

    /** A new unit's support, m; as {@link #minSupport}, it truncates the second size to the design's whole number. */
    public static int defaultSupport(Kind kind, double diameter, double length) {
        return UnitDesign.of(kind).defaultSupport(diameter, (int) length);
    }

    static void validate(Kind kind, double diameter, double length, Orientation orientation, int support, Bank bank) {
        validate(kind, diameter, length, orientation, support, bank, List.of(), EquipmentShape.ALL_QUENCH);
    }

    /** As above, the support checked against the least the stated trickle-bed zones and quench mask allow (shape fields 21). */
    static void validate(Kind kind, double diameter, double length, Orientation orientation, int support, Bank bank, List<Double> zones, int quenchMask) {
        var design = UnitDesign.of(kind);
        String name = kind.name().toLowerCase(Locale.ROOT);
        if (!design.banks() && !bank.equals(Bank.ONE)) throw new IllegalArgumentException("Only air coolers are built in banks");
        if (!(diameter >= design.leastSize() - 1e-9 && diameter <= design.maxSize() + 1e-9) || Math.abs(design.snap(diameter) - diameter) > 1e-9)
            throw new IllegalArgumentException("A " + name + "'s size must be one of its sizes from " + design.leastSize() + " to " + design.maxSize() + ", not " + diameter);
        if (length != Math.rint(length) || length < design.minLength(diameter) || length > design.maxLength(diameter))
            throw new IllegalArgumentException("A " + name + "'s " + (design.lengthInMetres() ? "length" : "count") + " must be " + design.minLength(diameter) + " to "
                    + design.maxLength(diameter) + (design.lengthInMetres() ? " whole metres" : "") + ", not " + length);
        if (orientation != design.orientation()) throw new IllegalArgumentException("A " + name + " " + (design.orientation().horizontal() ? "lies" : "stands"));
        if (kind == Kind.TRICKLE_BED_REACTOR && !zones.isEmpty()) TrickleBedReactorDesign.checkStated(diameter, (int) length, zones, List.of(), quenchMask);
        int lowest = minSupport(kind, diameter, length, zones, quenchMask);
        if (support < lowest || support > design.maxSupport())
            throw new IllegalArgumentException("A " + name + "'s support must be " + lowest + " to " + design.maxSupport() + " m, not " + support);
        design.check(diameter, (int) length, support, bank);
    }

    // The datasheet and simulator ratings (tube surface, a kettle's shell, a bay's face, fans and coverage, a pump's flow
    // and power, a compressor's stroke, speed, power and displacement, a fired heater's duty) are UnitRatings' (E2).

    /**
     * An air cooler bay's header depth along its tubes, m: 0.15 of its length, at most {@link #HEADER}. Public: the bay's
     * face and fans ({@link UnitRatings}) read it as the drawing does.
     */
    public static double header(double length) {
        return Math.min(HEADER, .15 * length);
    }

    /** Every valid air cooler bay, including legacy proportions, as {width, length}. */
    public static List<double[]> bays() {
        var out = new ArrayList<double[]>();
        for (double w = UnitDesign.of(Kind.AIR_COOLER).minSize(); w <= UnitDesign.of(Kind.AIR_COOLER).maxSize() + 1e-9; w += UnitDesign.of(Kind.AIR_COOLER).sizeStep())
            for (int l = UnitDesign.of(Kind.AIR_COOLER).minLength(w); l <= UnitDesign.of(Kind.AIR_COOLER).maxLength(w); l++) if (UnitRatings.coverage(w, l) >= FAN_COVERAGE) out.add(new double[]{UnitDesign.of(Kind.AIR_COOLER).snap(w), l});
        return out;
    }

    /** An ejector's length from its steam chest to its diffuser's exit, m: 8.3 suction diameters. */
    public static double ejectorLength(double suction) {
        return 8.3 * suction;
    }

    // ---- Machines and heaters (owner request 2026-10-17, MACHINES_HEATERS_PLAN.md) ----------------------------------

    /**
     * The largest overhung (API 610 OH2) pump's discharge, m: larger pumps are radially split between bearings (BB2,
     * {@link PumpDesign#betweenBearingsPump}; {@code PUMP_TYPES_REVIEW.md}: by flow, BB2 covers the mod's whole range).
     */
    public static final double OH2_MAX = .4;
    /**
     * A balanced-opposed compressor's most throws: process frames reach 1.25 m bore and 10 throws and run at 3 to 4.5 m/s
     * ({@code MACHINES_SCALE_RESEARCH.md}: Siemens HHE-VL, Baker Hughes HE/HF; the piston speed is {@link UnitRatings}').
     */
    public static final int MAX_THROWS = 10;
    /** A vertical heater's tallest radiant section, m. */
    static final int MAX_RADIANT_HEIGHT = 20;

    /** A centrifugal pump's suction for discharge {@code d}, m: one size up, about 1.25 d, on a 0.05 m grid. */
    public static double pumpSuction(double d) {
        return Math.round((1.25 * d + .025) * 20) / 20.0;
    }

    /** The largest low-voltage TEFC motor, kW; above it a large motor. */
    static final double MOTOR_LOW_VOLTAGE = 400;
    /** A two-pole generator above this, kW, is drawn as a turbo-generator (owner P9 A). */
    static final double TURBO_GENERATOR = 20000;
    /** A generator up to this, kW, is air-cooled (the round alternator family, or a two-pole long stator on pedestals); above it hydrogen-cooled (owner references 2026-12-01). */
    static final double AIR_COOLED_MAX = 300000;
    /** A generator from this, kW, carries an air-to-water cooler, its fans on the rotor inside; below it the air passes through its louvred ends (owner, 2026-12-01; ABB AMS, WEG TEWAC). */
    static final double COOLER_FROM = 5000;
    /** The largest four-pole and two-pole generators with their cooler on top, kW; above them the coolers are in the frame, its water headers on the flank (a top cooler would pass the ~4.5 m transport height; owner, 2026-12-01). */
    static final double TOP_COOLER_FOUR_POLE = 80000, TOP_COOLER_TWO_POLE = 200000;
    /** A motor's or generator's plinth at grade and its baseplate, m. */
    static final double DRIVER_PLINTH = .2, DRIVER_BASEPLATE = .08;

    /** A motor's or generator's body across, m: a TEFC motor's {@link #motorDiameter}, a large machine's frame 1.15 of it. */
    static double motorFrame(double kw) {
        return (kw > MOTOR_LOW_VOLTAGE ? 1.15 : 1) * motorDiameter(kw);
    }

    /**
     * A large generator's shaft height at grade, m: its drawing's ({@code MotorDesign.build}), so a driver drawn for it couples
     * level (batch 2026-11-10-prime-movers, owner review T1); NaN at low voltage, whose shaft follows its feet. The kit's, so
     * a prime mover reads it without reaching into the generator's design.
     */
    static double generatorShaft(double kw, int poles) {
        if (!(kw > MOTOR_LOW_VOLTAGE)) return Double.NaN;
        double r = (poles == 2 && kw > TURBO_GENERATOR ? .85 : 1) * motorFrame(kw) / 2;
        return Math.ceil(DRIVER_PLINTH + DRIVER_BASEPLATE + r + .1 - .5) + .5;
    }

    /** A TEFC motor's body across, m, for {@code kw}: about 0.19 P^0.25 (0.32 m at 8 kW, 0.91 m at 530 kW). */
    static double motorDiameter(double kw) {
        return .19 * Math.sqrt(Math.sqrt(kw));
    }

    /** A turbo compressor's inlet flow, m³/h, for impeller {@code d}. */
    public static double turboFlow(double d) {
        return CentrifugalCompressorDesign.flow(d);
    }

    /** A cabin heater's wall height for width {@code w}, m. Public: a fired heater's duty ({@link UnitRatings}) reads it. */
    public static double cabinWall(double w) {
        return w + 1;
    }

    /**
     * A balanced-opposed compressor's sizes, m, for bore {@code b} and {@code throwCount} ({@code MACHINES_HEATERS_SURVEY.md}):
     * its stroke; a cylinder's outside across (water jacket and valve pockets, 1.45 bores and 0.15 m: 2.5 bores small, 1.6
     * large) and length (the stroke and 0.5 to 0.9 m); a crosshead guide's half section and its length (3.5 strokes, 0.7 m
     * at least), a distance piece's half section; the frame's half width, the crankshaft's height over the foundation (a
     * cell centre, half a metre up, so a shaft block meets its coupling; batch 2026-11-03-rotating-machinery), the
     * bottles' reference height over it (0.5 + 0.35 b: where the crankshaft stood beside its synchronous motor, so a
     * placed compressor keeps its nozzles; the cylinders' necks take the difference) and the frame's top (0.95 + 0.85 b);
     * the crank pitch; the cylinders' centres out from the crankshaft
     * (whole metres: their bottles' nozzles run through cell centres; the distance piece takes the rest, 0.5 + 0.4 b at
     * least); the suction and discharge bottles across ({@code MACHINES_SCALE_RESEARCH.md}). Its driver is a machine of its
     * own (owner decision D4).
     */
    record Compressor(double bore, int throwCount, double stroke, double cylinder, double cylinderLength, double guide, double guideLength, double piece, double half,
                      double crank, double bottles, double frameTop, double pitch, double out, double suction, double discharge) {
        static Compressor of(double b, int throwCount) {
            double s = UnitRatings.stroke(b), c = 1.45 * b + .15, lc = 2.2 * s + .3 + .3 * b, half = .45 + .3 * b, crank = .5, guide = .25 + .2 * b;
            double lg = Math.max(.7, 3.5 * s), out = Math.ceil(half + lg + .5 + .4 * b + lc / 2 - 1e-9), ds = 1.1 * b + .3;
            return new Compressor(b, throwCount, s, c, lc, guide, lg, .8 * guide, half, crank, .5 + .35 * b, .95 + .85 * b, Math.max(.55, (c + .3) / 2), out, ds, .85 * ds);
        }

        /** The distance piece's length from the guide to the cylinder. */
        double pieceLength() {
            return out - half - guideLength - cylinderLength / 2;
        }

        /**
         * The suction header across: every cylinder's flow at about 12 m/s, 0.5 b √n; the discharge header 0.7 of it (a
         * pressure ratio of about 2); at most a pipe's largest ({@code MACHINES_SCALE_RESEARCH.md}).
         */
        double suctionHeader() {
            return Math.min(PipeSizes.MAX_OUTSIDE, .5 * bore * Math.sqrt(throwCount) + .05);
        }

        double dischargeHeader() {
            return Math.min(PipeSizes.MAX_OUTSIDE, .7 * suctionHeader() + .02);
        }

        /** The depth of the steel table's rails: about W24 (0.6 m) at 2 MW to W36 (0.9 m) at 20 MW, 0.4 m on the smallest. */
        double rail() {
            return Math.min(.9, .4 + .1 * Math.sqrt(UnitRatings.compressorPower(bore, throwCount)));
        }

        /** The gap between a cylinder and its bottles (survey: 0.2 to 0.5 m). */
        double gap() {
            return .2 + .15 * bore;
        }

        /** The suction bottles' axis for a foundation {@code h} high: {@link #gap} over cylinders at the bottles' reference height. */
        double suctionAxis(int h) {
            return h + bottles + cylinder / 2 + gap() + suction / 2;
        }

        /** The discharge bottles' axis for a foundation {@code h} high: the cell centre at least {@link #gap} under cylinders at the bottles' reference height. */
        double dischargeAxis(int h) {
            return Math.floor(h + bottles - cylinder / 2 - gap() - discharge / 2 - .5) + .5;
        }

        /** Whether a foundation {@code h} high keeps the discharge bottles 0.3 m over grade. */
        boolean clears(int h) {
            return dischargeAxis(h) - discharge / 2 >= .3;
        }
    }

    /**
     * A moving part (owner requests 2026-10-16, "add a working animation for AC", and 2026-10-18, "give compressor and
     * pump working animations"; {@code HEATER_JOINTS_MACHINE_MOTION_PLAN.md}): the facets drawn under its index
     * ({@link Mesh#part}) turn about {@code axis} through {@code pivot}, or slide along it, at {@code speed} revolutions a
     * second from {@code phase} (turns). A sliding part rides a slider-crank of crank radius {@code crank} and connecting
     * rod {@code rod}, drawn at mid stroke (the crank a quarter turn round). Real speeds alias at frame rates (a fan's 5
     * rev/s, a pump's 50, a compressor crank's 5 to 15), so these are slower; each makes whole turns in
     * {@link #MOTION_PERIOD} ticks. A driven auxiliary uses its own visible speed scaled by the driver's published speed
     * share. The client moves these parts only while its switch is on; the server never does.
     */
    public record Motion(double[] pivot, double[] axis, double speed, double phase, double crank, double rod, boolean drivenAuxiliary) {
        public Motion(double[] pivot, double[] axis, double speed, double phase, double crank, double rod) {
            this(pivot, axis, speed, phase, crank, rod, false);
        }

        static Motion turning(double[] pivot, double[] axis, double speed, double phase) {
            return new Motion(pivot, axis, speed, phase, 0, 0);
        }

        public boolean slides() {
            return crank > 0;
        }

        /** Where the part is {@code seconds} on: its angle about the axis, or its crank's, in turns. */
        public double turns(double seconds) {
            return speed * seconds + phase;
        }

        /** A sliding part's displacement along its axis from where it is drawn, m, its crank {@code turns} round. */
        public double offset(double turns) {
            double t = 2 * Math.PI * turns, s = DeterministicMath.sin(t);
            return crank * DeterministicMath.cos(t) + Math.sqrt(rod * rod - crank * crank * s * s) - Math.sqrt(rod * rod - crank * crank);
        }

        /** The same motion in the box: its pivot and axis turned by {@code transform}. */
        public Motion in(Transform transform) {
            return new Motion(transform.point(pivot), transform.direction(axis), speed, phase, crank, rod, drivenAuxiliary);
        }
    }

    /**
     * Ticks holding whole turns of every shown speed: two minutes (2026-10-18), so slow machines move at their real pace
     * (a coker's drill stem one stroke, an ash cooler's drum at 3 rpm, a ram feeder's stroke every 30 s) and every
     * speed that is a whole number of turns in it loops without a jump.
     */
    public static final int MOTION_PERIOD = 2400;
    /** Shown speeds, rev/s: an air cooler's fans, a pump's shaft and its motor's fan, a compressor's crank. */
    static final double FAN_SPEED = 1.5, PUMP_SPEED = 2, CRANK_SPEED = 1;

    /** The unit's moving parts in its frame, by index ({@link Mesh#part}): none for an exchanger, a kettle, an ejector or a heater. */
    List<Motion> motions() {
        return List.copyOf(motions);
    }

    /**
     * The unit of {@code shape}, built once for every heading: it is drawn in its frame, and no design reads the front
     * (only {@link EquipmentShape#transform()}, {@link Nameplate} and {@link ShapeRepair} do), so the four headings share
     * the unit built facing north (finding E12, batch 2026-11-13-codebase-review).
     */
    static ProcessUnit of(EquipmentShape shape) {
        var key = shape.front() == EquipmentShape.Heading.NORTH ? shape : shape.withFront(EquipmentShape.Heading.NORTH);
        return BUILT.computeIfAbsent(key, s -> new ProcessUnit(s, UnitDesign.of(s.kind())::build, false));
    }

    // ---- Collision parts --------------------------------------------------------------------------------------------

    // The collision grid samples voxel centres. Thin tubes must reach one even when centred on two voxel boundaries.
    static final double MIN_TUBE_COLLISION_RADIUS = Math.sqrt(2) / (2 * ShapeRasterizer.SOLID_RESOLUTION);

    /**
     * A solid part in the frame: an axis-aligned box ({@code radius} 0), or a cylinder along frame axis {@code axis}
     * between {@code lo} and {@code hi} on it, its radius going from {@code radius} at {@code lo} to {@code radiusHi} at
     * {@code hi} round the line through {@code centre} (a cone where they differ), with a 2:1 head of depth {@code headLo}
     * beyond its low end and one of {@code headHi} beyond its high end (0: flat); a cylinder may be hollow inside
     * {@code inner} and cut to the angles [from, to] (counter-clockwise from +x towards +z about a vertical axis; from = to:
     * whole), a deck's ring; or a box turned any way ({@code axis} -2): its {@code centre} and three orthogonal half-extent
     * vectors, nine numbers in {@code extents} (a wound stair's tread or fence, {@link Access.WoundStair}).
     * An angled tube or a quarter-torus elbow carries its own solid test within those bounds.
     */
    record Solid(double[] min, double[] max, int axis, double[] centre, double radius, double radiusHi, double lo, double hi, double headLo, double headHi,
                         double inner, double from, double to, double[] extents, @Nullable PipeVolume pipe) {
        static Solid box(double[] min, double[] max) {
            return new Solid(min, max, -1, null, 0, 0, 0, 0, 0, 0, 0, 0, 0, null, null);
        }

        /** A box turned any way: its centre and three orthogonal half-extent vectors. */
        static Solid block(double[] centre, double[] ex, double[] ey, double[] ez) {
            double[] min = centre.clone(), max = centre.clone();
            for (int a = 0; a < 3; a++) {
                double h = Math.abs(ex[a]) + Math.abs(ey[a]) + Math.abs(ez[a]);
                min[a] -= h;
                max[a] += h;
            }
            return new Solid(min, max, -2, centre.clone(), 0, 0, 0, 0, 0, 0, 0, 0, 0,
                    new double[]{ex[0], ex[1], ex[2], ey[0], ey[1], ey[2], ez[0], ez[1], ez[2]}, null);
        }

        /** A quarter-torus whose end radii and plane normal lie along block axes. */
        static Solid sweptElbow(Frame frame, double bend, double radius) {
            var centre = frame.origin();
            var outward = plus(frame.ref(), frame.side());
            var corner = plus(centre, scale(outward, bend + radius));
            var min = new double[3];
            var max = new double[3];
            for (int a = 0; a < 3; a++) {
                double axial = Math.abs(frame.axis()[a]) * radius;
                min[a] = Math.min(centre[a], corner[a]) - axial;
                max[a] = Math.max(centre[a], corner[a]) + axial;
            }
            return new Solid(min, max, -1, null, 0, 0, 0, 0, 0, 0, 0, 0, 0, null,
                    new SweptElbow(centre, frame.axis(), bend, radius));
        }

        /** A straight tube with square ends, for a pipe that may run off the block axes. */
        static Solid tube(double[] start, double[] end, double radius) {
            var span = sub(end, start);
            double length = Math.sqrt(dot(span, span));
            var direction = scale(span, 1 / length);
            var min = new double[3];
            var max = new double[3];
            for (int a = 0; a < 3; a++) {
                double radial = radius * Math.sqrt(Math.max(0, 1 - direction[a] * direction[a]));
                min[a] = Math.min(start[a], end[a]) - radial;
                max[a] = Math.max(start[a], end[a]) + radial;
            }
            return new Solid(min, max, -1, null, 0, 0, 0, 0, 0, 0, 0, 0, 0, null,
                    new StraightTube(start, direction, length, radius));
        }

        /** A ring about the vertical line through (x, z), from {@code inner} to {@code outer} out and {@code lo} to {@code hi} up, over the angles [from, to]. */
        static Solid ring(double x, double z, double lo, double hi, double inner, double outer, double from, double to) {
            var whole = cone(new double[]{x, 0, z}, 1, lo, hi, outer, outer, 0);
            // A full turn is whole: its two half-planes meet on one line, where both tests read rounding noise.
            if (to - from >= 2 * Math.PI - 1e-9) from = to = 0;
            return new Solid(whole.min, whole.max, 1, whole.centre, outer, outer, lo, hi, 0, 0, inner, from, to, null, null);
        }

        /** Thin tapered shell; its inner radius follows its outer radius at every height. */
        static Solid hollowCone(double x,double z,double lo,double hi,double r0,double r1,double wall) {
            var outer=cone(new double[]{x,0,z},1,lo,hi,r0,r1,0);
            return new Solid(outer.min, outer.max, 1, outer.centre, r0, r1, lo, hi, 0, 0, r0 - wall, 0, 0, null, null);
        }

        static Solid rod(double[] centre, int axis, double lo, double hi, double radius, double headHi) {
            return cone(centre, axis, lo, hi, radius, radius, 0, headHi);
        }

        /** A rod with a 2:1 head at either end: {@code headLo} deep under {@code lo}, {@code headHi} over {@code hi} (a drum, a bottle, a reactor's shell). */
        static Solid rod(double[] centre, int axis, double lo, double hi, double radius, double headLo, double headHi) {
            return cone(centre, axis, lo, hi, radius, radius, headLo, headHi);
        }

        static Solid cone(double[] centre, int axis, double lo, double hi, double radius, double radiusHi, double headHi) {
            return cone(centre, axis, lo, hi, radius, radiusHi, 0, headHi);
        }

        /** A cone with a 2:1 head of its end's radius at either end: {@code headLo} deep under {@code lo}, {@code headHi} over {@code hi}. */
        static Solid cone(double[] centre, int axis, double lo, double hi, double radius, double radiusHi, double headLo, double headHi) {
            double[] min = centre.clone(), max = centre.clone();
            double widest = Math.max(radius, radiusHi);
            for (int a = 0; a < 3; a++) {
                min[a] -= widest;
                max[a] += widest;
            }
            min[axis] = lo - headLo;
            max[axis] = hi + headHi;
            return new Solid(min, max, axis, centre, radius, radiusHi, lo, hi, headLo, headHi, 0, 0, 0, null, null);
        }

        /** This solid cut to the box from {@code low} to {@code high}. */
        Solid clip(double[] low, double[] high) {
            double[] a = min.clone(), b = max.clone();
            for (int k = 0; k < 3; k++) {
                a[k] = Math.max(a[k], low[k]);
                b[k] = Math.min(b[k], high[k]);
            }
            return new Solid(a, b, axis, centre, radius, radiusHi, lo, hi, headLo, headHi, inner, from, to, extents, pipe);
        }

        boolean contains(double[] p) {
            for (int a = 0; a < 3; a++) if (p[a] < min[a] || p[a] > max[a]) return false;
            if (pipe != null) return pipe.contains(p);
            if (axis == -2) {
                double dx = p[0] - centre[0], dy = p[1] - centre[1], dz = p[2] - centre[2];
                for (int e = 0; e < 9; e += 3) {
                    double ex = extents[e], ey = extents[e + 1], ez = extents[e + 2];
                    if (Math.abs(dx * ex + dy * ey + dz * ez) > ex * ex + ey * ey + ez * ez) return false;
                }
                return true;
            }
            if (axis < 0) return true;
            double rho2 = 0;
            for (int a = 0; a < 3; a++) if (a != axis) rho2 += (p[a] - centre[a]) * (p[a] - centre[a]);
            double innerAt=inner>0&&hi>lo?inner+(radiusHi-radius)*Math.clamp((p[axis]-lo)/(hi-lo),0,1):inner;
            if (rho2 < innerAt * innerAt) return false;
            if (to > from) {
                double dx = p[0] - centre[0], dz = p[2] - centre[2];
                double c0 = DeterministicMath.cos(from), s0 = DeterministicMath.sin(from), c1 = DeterministicMath.cos(to), s1 = DeterministicMath.sin(to);
                boolean afterFrom = c0 * dz - s0 * dx >= 0, beforeTo = dx * s1 - dz * c1 >= 0;
                if (!(to - from <= Math.PI ? afterFrom && beforeTo : afterFrom || beforeTo)) return false;
            }
            double s = p[axis];
            if (s < lo) {
                double out = (lo - s) / headLo;
                return headLo > 0 && out * out + rho2 / (radius * radius) <= 1;
            }
            if (s <= hi) {
                double r = hi > lo ? radius + (radiusHi - radius) * (s - lo) / (hi - lo) : radius;
                return rho2 <= r * r;
            }
            double out = (s - hi) / headHi;
            return headHi > 0 && out * out + rho2 / (radiusHi * radiusHi) <= 1;
        }
    }

    private sealed interface PipeVolume permits StraightTube, SweptElbow {
        boolean contains(double[] p);
    }

    private record StraightTube(double[] start, double[] direction, double length, double radius) implements PipeVolume {
        public boolean contains(double[] p) {
            double x = p[0] - start[0], y = p[1] - start[1], z = p[2] - start[2];
            double along = x * direction[0] + y * direction[1] + z * direction[2];
            return along >= 0 && along <= length && x * x + y * y + z * z - along * along <= radius * radius;
        }
    }

    private record SweptElbow(double[] centre, double[] axis, double bend, double radius) implements PipeVolume {
        public boolean contains(double[] p) {
            double x = p[0] - centre[0], y = p[1] - centre[1], z = p[2] - centre[2];
            double across = x * axis[0] + y * axis[1] + z * axis[2];
            double radial = Math.sqrt(Math.max(0, x * x + y * y + z * z - across * across)) - bend;
            return radial * radial + across * across <= radius * radius;
        }
    }

    // ---- The unit ---------------------------------------------------------------------------------------------------

    final EquipmentShape shape;
    /** The mesh being drawn: the cached unit drops it once built; {@link #mesh()} draws the facets again. */
    Mesh mesh;
    final List<Solid> solids = new ArrayList<>(), volumes = new ArrayList<>();
    /** Solids that need blocks to carry their collision even where no facet reaches. */
    final List<Solid> shellSolids = new ArrayList<>();

    void shellSolid(Solid solid) {
        solids.add(solid);
        shellSolids.add(solid);
    }

    /** The moving parts, by the index their facets carry ({@link Mesh#part}). */
    final List<Motion> motions = new ArrayList<>();
    /** A unit's ladders. */
    final List<Access.Climb> ladders = new ArrayList<>();

    /**
     * A unit's straight stair flight (2026-10-18, NEW_UNITS_PLAN.md: the big units' stair towers): its foot's centre (x, z),
     * rising along frame axis {@code axis} (0 or 2) in direction {@code sign}, {@code width} between its outer stringers,
     * from walking level {@code base} to {@code top}, in {@code steps} treads {@link #STAIR_GOING} deep.
     */
    record Stair(double x, double z, int axis, int sign, double width, double base, double top, int steps) {
        /** A point {@code s} along the flight from its foot, {@code off} across it (positive to its left going up), at height {@code y}. */
        double[] at(double s, double off, double y) {
            double along = sign * s, across = sign * off;
            return axis == 0 ? new double[]{x + along, y, z - across} : new double[]{x + across, y, z + along};
        }

        double rise() {
            return (top - base) / steps;
        }

        double length() {
            return steps * STAIR_GOING;
        }
    }

    /** A stair tread's going and its highest rise (an industrial stair of about 39°, OSHA 1910.25), m. */
    static final double STAIR_GOING = .25, STAIR_RISE = .2;
    final List<Stair> stairs = new ArrayList<>();
    /** Stairs wound round a body of revolution ({@link Access.WoundStair}): a floating-roof tank's and a sphere's (owner approval 2026-10-21). */
    final List<Access.WoundStair> woundStairs = new ArrayList<>();
    /** A storage vessel's fluid node: a frame point in the shell cell at its lowest inside, or null for a unit. */
    double[] fluidPoint;
    /** A fluid converter's Forge fluid port: a frame point on its face and the face's outward normal {x, y, z, nx, ny, nz}; null for any other unit. */
    double[] forgePort;
    /**
     * A solid fire's item inlet and ash outlet (batch 2026-12-09-boiler-revision, D7): each a frame point on its open face
     * and the face's outward normal {x, y, z, nx, ny, nz}; null for a unit with no solid fire.
     */
    double[] itemInlet, ashOutlet;
    /**
     * Frame heights {low, high, phase} between which whole cell rows are body rows (a floating-roof tank's plain shell
     * courses, {@link ShapeRasterizer}): their cells repeat every {@link ShapeRasterizer#COURSE} pair from {@code phase},
     * but in the box columns the facets from {@link #irregularFrom} on reach (the stair, the sight glass). Null: none.
     */
    double[] bodyRows;
    int irregularFrom = Integer.MAX_VALUE;
    /** Whether a skirt shows its inside through an opening ({@link #skirt}): its interior cells let skylight through ({@link ShapeRasterizer#skylight}). */
    boolean openSkirt;
    /**
     * A floating-roof tank's parts the client draws, not the chunk mesh (plan section 3.4): the roof, drawn landed on its
     * legs, and the rolling ladder, drawn level from its pivot; null for any other shape.
     */
    Floating floating;
    final Mesh roof, ladder;
    /** A floating-roof tank's roof as the world collides with it, in the frame; null for any other shape. */
    RoofPlan roofPlan;

    /**
     * A floating roof's outline for collision (owner request 2026-10-21: a player on the roof rides it): its axis {@code
     * centre} (x, z in the frame), its outer {@code radius} and its deck's {@code inner} one (the pontoon ring between),
     * and the pontoon ring's top over the roof's underside; the deck's is {@link Floating#deck}.
     */
    record RoofPlan(double[] centre, double radius, double inner, double pontoon) {
    }

    /**
     * Where a floating-roof tank's client-drawn parts stand, in the frame (plan section 3.4). The roof is drawn with its
     * underside at {@code landed} (on its legs) and floats with its underside on the liquid, up to {@code top} (the fill
     * height); its deck's top stands {@code deck} over its underside. The rolling ladder, {@code length} long, is drawn
     * level from its {@code pivot} along {@code along} (towards the axis) and turns down about {@code axis} (horizontal,
     * along the gauger's platform) until its foot rests on the runway, which runs {@code runway} along the deck from the
     * rim. The sight glass stands at {@code glass} (x, z) from {@code glassLow} to {@code glassHigh}, facing {@code facing}. The
     * liquid's depth stands over the tank's {@code floor}: grade for a storage tank, the slab's top for a liquid converter's.
     */
    record Floating(double landed, double top, double deck, double[] pivot, double[] along, double[] axis, double length, double runway, double[] glass,
                    double glassLow, double glassHigh, double[] facing, double floor) {
        /** The roof's underside for a liquid {@code level} m deep over the floor: on the liquid, between its legs' and the fill height. */
        double underside(double level) {
            return Math.max(landed, Math.min(top, floor + level));
        }

        /** The ladder's turn down from level, radians, with its foot on the roof's deck at {@code level}: straight down where it cannot reach. */
        double pitch(double level) {
            if (length <= 0) return 0;
            double drop = pivot[1] - (underside(level) + deck);
            return drop >= length ? Math.PI / 2 : drop <= 0 ? 0 : DeterministicMath.asin(drop / length);
        }
    }

    /** A heater's deck: its run along its wall, the height under its walking surface, its width, whether a rail closes each end. */
    record Deck(Access.Run run, double level, double width, boolean closedStart, boolean closedEnd) {
    }

    final List<Deck> decks = new ArrayList<>();
    private final Map<Long, List<Solid>> solidCells = new HashMap<>(), volumeCells = new HashMap<>();
    /** Solids whose box spans more than {@link #LARGE} cells (a tank's shell, its rings), tested at every point instead of filed under each cell. */
    private final List<Solid> largeSolids = new ArrayList<>(), largeVolumes = new ArrayList<>();
    static final int LARGE = 256;
    final List<Nozzle> nozzles = new ArrayList<>();
    /** The machine's shaft ends ({@link EquipmentShape#shaftEnds}), in its frame. */
    final List<EquipmentShape.ShaftEnd> shaftEnds = new ArrayList<>();
    /**
     * Where the design names its service case's place ({@link EquipmentServices}, batch 2026-12-01-equipment-visual-refinements),
     * in the frame: an air cooler's front corner leg's axis at the case's height (the case on the leg's inner face), a motor's
     * or generator's case centre on its post beside the machine; null where the services search the support.
     */
    double @org.jetbrains.annotations.Nullable [] serviceAnchor;
    /** The last terminal box a motor drawing drew ({@link #motor}, {@link #largeMotor}): its centre in the frame. */
    double @org.jetbrains.annotations.Nullable [] terminalBox;
    /** Whether the feed enters {@link #terminalBox} from below, through a gland plate under the box (a generator's terminal box low on its flank). */
    boolean terminalFromBelow;
    /** Existing governor/service enclosure, in the unit frame; a DATA socket reuses it. */
    double @org.jetbrains.annotations.Nullable [] serviceHousing;
    /**
     * Named parts the client animates (a batch still's firing door, fire bed, flue top, burner, lamp, spout and reflux
     * valve; batch 2026-11-09-batch-distiller), each its box {x0, y0, z0, x1, y1, z1} in the frame, in drawing order.
     */
    final Map<String, double[]> marks = new java.util.LinkedHashMap<>();
    /** Fixed roots and the room for their transition into the connected pipe, by nozzle index. */
    final Map<Integer, NozzleRoot> nozzleRoots = new HashMap<>();
    /** The sleeves through a closed skirt, by nozzle index: drawn with the nozzle at its pipe's size ({@link Sleeve}). */
    final Map<Integer, Sleeve> sleeves = new HashMap<>();

    /** A casting blend or pipe reducer, optionally with a visible bore on the bare flange. */
    record NozzleRoot(double radius, double maxLength, double maxHub, Material material, boolean openWhenUnconnected,
                      double start, boolean keepFootprint, double drawStart) {
        NozzleRoot {
            Objects.requireNonNull(material);
        }

        NozzleRoot(double radius, double maxLength, double maxHub, Material material, boolean openWhenUnconnected,
                   double start, boolean keepFootprint) {
            this(radius, maxLength, maxHub, material, openWhenUnconnected, start, keepFootprint, start);
        }

        NozzleRoot(double radius, double maxLength, double maxHub, Material material, boolean openWhenUnconnected) {
            this(radius, maxLength, maxHub, material, openWhenUnconnected, .01, false);
        }

        NozzleRoot(double radius, double maxLength, double maxHub, Material material) {
            this(radius, maxLength, maxHub, material, false);
        }

        NozzleRoot(double radius, double maxLength, double maxHub) {
            this(radius, maxLength, maxHub, Material.MACHINE);
        }

        NozzleRoot(double radius) {
            this(radius, .12, Double.POSITIVE_INFINITY);
        }

        double end(double length, double outside) {
            return end(length, outside, start);
        }

        double drawEnd(double length, double outside) {
            double end = end(length, outside, drawStart);
            if (drawStart == start) return end;
            // A swept root can reach closer to the flange. Reserve a short reducer out of the straight neck there.
            return Math.max(end, Math.min(drawStart + .04, length - PipeSizes.flangeThickness(outside)));
        }

        private double end(double length, double outside, double from) {
            double hub = Math.min(PipeSizes.hub(outside), maxHub);
            double blend = keepFootprint ? Math.min(maxLength, Math.max(.04, 1.5 * Math.abs(outside / 2 - radius))) : maxLength;
            return from + Math.min(blend, length - PipeSizes.flangeThickness(outside) - hub - from);
        }

        double radiusAt(double station, double end, double outside) {
            return radiusAt(station, end, outside, start);
        }

        double drawRadiusAt(double station, double end, double outside) {
            return radiusAt(station, end, outside, drawStart);
        }

        private double radiusAt(double station, double end, double outside, double from) {
            if (end <= from) return station <= from ? radius : outside / 2;
            return radius + (outside / 2 - radius) * Math.clamp((station - from) / (end - from), 0, 1);
        }
    }

    /**
     * The base ring round a stack's round foot of radius {@code r} and {@code n} sides on a cell's centre, with an anchor nut
     * on every other corner: 0.08 m proud, or as far as the cells the foot stands well inside leave room, none under 0.03 m.
     */
    void stackRing(Frame up, double r, int n) {
        double lip = .08;
        for (double x = .5; x < r + 1; x++) {
            if (x > r - 1e-6) lip = Math.min(lip, x - r - .005);
            for (double z = .5; z <= x; z++) {
                double corner = Math.sqrt(x * x + z * z);
                if (corner > r - .1) lip = Math.min(lip, corner - r - .005);
            }
        }
        if (lip < .03) return;
        double top = .04, nut = Math.min(.024, .4 * lip);
        mesh.prism(up, r + lip, 0, top, n, Material.SUPPORT);
        mesh.annulus(up, r, r + lip, top, n, 1, Material.SUPPORT);
        for (int k = 0; k < n / 2; k++)
            mesh.flangeNut(new Frame(up.at(4 * Math.PI * k / n, r + lip / 2, top), up.axis(), up.ref()), nut, 0, .024, 6, Material.BOLT);
    }

    /**
     * The split flange from {@code lo} to {@code hi}: its outer edges carry the joint line and a cast bolt boss every
     * 250 mm ({@link Material#GEARBOX_FLANGE}, tiled along the edge, stretched over its depth). Its top and underside take
     * {@code casing}. A gearbox's and a steam turbine's LP hood's.
     */
    void splitFlange(double[] lo, double[] hi, Material casing) {
        double depth = hi[1] - lo[1];
        mesh.box(lo, hi, 4 | 8, casing);
        var down = new Mesh.Uv(new double[]{0, lo[1], 0}, new double[]{0, 1, 0}, 0, depth);
        for (int side = 0; side < 2; side++) {
            double x = side == 0 ? lo[0] : hi[0], z = side == 0 ? lo[2] : hi[2];
            mesh.flat(List.of(new double[]{x, lo[1], lo[2]}, new double[]{x, lo[1], hi[2]}, new double[]{x, hi[1], hi[2]}, new double[]{x, hi[1], lo[2]}),
                    new double[]{side == 0 ? -1 : 1, 0, 0}, Material.GEARBOX_FLANGE, new Mesh.Uv(new double[3], new double[]{0, 0, 1}, 0, 1), down);
            mesh.flat(List.of(new double[]{lo[0], lo[1], z}, new double[]{hi[0], lo[1], z}, new double[]{hi[0], hi[1], z}, new double[]{lo[0], hi[1], z}),
                    new double[]{0, 0, side == 0 ? -1 : 1}, Material.GEARBOX_FLANGE, new Mesh.Uv(new double[3], new double[]{1, 0, 0}, 0, 1), down);
        }
    }

    /** Join a fixed equipment pipe to the connected size, with the root overlapping the fixed pipe. */
    void rootedNozzle(Nozzle nozzle, double rootRadius, Material material) {
        rootedNozzle(nozzle, rootRadius, material, -.02);
    }

    /** Start inside the receiving part at a station along the existing nozzle axis. */
    void rootedNozzle(Nozzle nozzle, double rootRadius, Material material, double start) {
        rootedNozzle(nozzle, rootRadius, material, start, start);
    }

    /** Keep the root's collision envelope when the fixed pipe reaches a later drawing station. */
    void rootedNozzle(Nozzle nozzle, double rootRadius, Material material, double start, double drawStart) {
        nozzleRoots.put(nozzles.size(), new NozzleRoot(rootRadius, .42, Double.POSITIVE_INFINITY, material, false, start, true, drawStart));
        nozzles.add(nozzle);
    }

    /** A {@link #radialNozzle(Nozzle, double, int, double, double)} rooted at the nozzle's default size, from 0.02 m inside the body. */
    void radialNozzle(Nozzle nozzle, double shellRadius, int sides) {
        radialNozzle(nozzle, shellRadius, sides, nozzle.defaultOd() / 2, -.02);
    }

    /**
     * A radial nozzle on a round body of circumradius {@code shellRadius} and {@code sides} sides. Where the body's flat is
     * narrower than the largest connected pipe, the neck is rooted inside the body ({@link #rootedNozzle(Nozzle, double,
     * Material, double)}, root radius {@code rootRadius} from {@code start}); otherwise the nozzle stands on the body.
     */
    void radialNozzle(Nozzle nozzle, double shellRadius, int sides, double rootRadius, double start) {
        if (shellRadius * DeterministicMath.cos(Math.PI / sides) < PipeSizes.MAX_OUTSIDE / 2)
            rootedNozzle(nozzle, rootRadius, Material.PIPE, start);
        else
            nozzles.add(nozzle);
    }

    /**
     * A nozzle's sleeve through a closed skirt (owner decision 2026-10-21: "Skirt hole needs to adapt to the size of the
     * pipe to max 1m"): the skirt round the vertical axis, {@code fromAxis} from the nozzle's base back to that axis along
     * the nozzle, of circumradius {@code radius} and inscribed radius {@code apothem}. At every pipe size the hole is the
     * line's outside and {@link EquipmentShape#PORT_CLEARANCE}, dark inside, its sleeve {@link EquipmentShape#PORT_COLLAR}
     * thick standing proud of the skirt ({@link ShapeRasterizer}).
     */
    record Sleeve(double fromAxis, double radius, double apothem) {
    }

    /** Fixed outline edges, {x0, y0, z0, x1, y1, z1}; round bodies outlined against the eye, {x, y, z on the axis, axis, radius, lo, hi}. */
    final List<double[]> edges = new ArrayList<>(), rounds = new ArrayList<>();
    /** Reference points retained in the placement frame when optional steelwork is omitted. They occupy no cells. */
    final List<double[]> framePoints = new ArrayList<>();
    private final double[] box;
    /** What draws the unit: its kind's design ({@link UnitDesign#build}), or a test's kit pieces. */
    private final Consumer<ProcessUnit> design;

    private ProcessUnit(EquipmentShape s, Consumer<ProcessUnit> design, boolean drawing) { this(s, design, drawing, RenderDetail.NORMAL); }

    private ProcessUnit(EquipmentShape s, Consumer<ProcessUnit> design, boolean drawing, RenderDetail detail) {
        shape = s;
        mesh = new Mesh(detail).equipment();
        roof = new Mesh(detail).equipment();
        ladder = new Mesh(detail).equipment();
        this.design = design;
        design.accept(this);
        box = box(mesh.bounds());
        if (drawing) return;
        mesh = null;
        index(solids, solidCells, largeSolids);
        index(volumes, volumeCells, largeVolumes);
    }

    /** A unit of {@code shape} drawn by {@code design} instead of its kind's (uncached): the kit's pieces under test. */
    static ProcessUnit of(EquipmentShape shape, Consumer<ProcessUnit> design) {
        return new ProcessUnit(shape, design, false);
    }

    /** The parts' facets in the frame, drawn afresh: the layout is deterministic. */
    Mesh mesh() {
        return drawing().mesh;
    }

    /** The unit drawn afresh, its meshes kept: the chunk mesh's parts and a floating-roof tank's client-drawn ones. */
    ProcessUnit drawing() { return drawing(RenderDetail.NORMAL); }
    ProcessUnit drawing(RenderDetail detail) { return new ProcessUnit(shape, design, true, detail); }
    Mesh mesh(RenderDetail detail) { return drawing(detail).mesh; }

    List<Access.WoundStair> woundStairs() {
        return List.copyOf(woundStairs);
    }

    List<Nozzle> nozzles() {
        return List.copyOf(nozzles);
    }

    List<EquipmentShape.ShaftEnd> shaftEnds() {
        return List.copyOf(shaftEnds);
    }

    /**
     * Where the service case's FE feed ends on the machine, in the frame: the bottom of each of a desalter's transformers' LV
     * terminal boxes (batch 2026-12-01-equipment-visual-refinements). The FE port is the case's ({@link EquipmentServices}).
     */
    final List<double[]> feeds = new ArrayList<>();

    /**
     * The parts that carry a hazard a safety sign names ({@link EquipmentSigns}; batch 2026-12-01-equipment-visual-refinements,
     * S-A), each a box in the frame: a pump's coupling guard, a heater's casing, a desalter's saddle under its transformer, a
     * tank's roof reached by its stair. Empty: the whole unit carries the kind's signs.
     */
    final List<EquipmentSigns.Hazard> hazards = new ArrayList<>();

    /** A part from {@code low} to {@code high} that carries {@code signs} (the kind's own where none), met from the ground or a deck ({@code reached}) or signed at its approach. */
    void hazard(double[] low, double[] high, boolean reached, EquipmentSigns.Sign... signs) {
        double[] lo = new double[3], hi = new double[3];
        for (int a = 0; a < 3; a++) {
            lo[a] = Math.min(low[a], high[a]);
            hi[a] = Math.max(low[a], high[a]);
        }
        hazards.add(new EquipmentSigns.Hazard(lo, hi, java.util.Set.of(signs), reached));
    }

    /**
     * The parts no safety sign plate covers ({@link EquipmentSigns}), each a box {x0, y0, z0, x1, y1, z1} in the frame over
     * the part and the room before it a plate would stand in: a burner's air inlet and its fan motor.
     */
    final List<double[]> signClear = new ArrayList<>();

    /** A heater's decks and ladders, for the access gates. */
    List<Deck> decks() {
        return List.copyOf(decks);
    }

    List<Access.Climb> ladders() {
        return List.copyOf(ladders);
    }

    List<Stair> stairs() {
        return List.copyOf(stairs);
    }

    /** The box in the frame, {x0, y0, z0, x1, y1, z1}: the parts and every nozzle's flange face, in whole cells. */
    double[] box() {
        return box.clone();
    }

    /** Length along the frame's z (a lying unit's axis), m. */
    double length() {
        return box[5] - box[2];
    }

    /** Height of the unit's top (its parts, not its nozzles) above the ground, m. */
    double height() {
        return top;
    }

    private double top;

    double[] box(double[] bounds) {
        for (var point : framePoints) for (int axis = 0; axis < 3; axis++) {
            bounds[axis] = Math.min(bounds[axis], point[axis]);
            bounds[axis + 3] = Math.max(bounds[axis + 3], point[axis]);
        }
        double[] out = {Math.floor(bounds[0] + 1e-9), 0, Math.floor(bounds[2] + 1e-9), Math.ceil(bounds[3] - 1e-9), Math.ceil(bounds[4] - 1e-9), Math.ceil(bounds[5] - 1e-9)};
        top = bounds[4];
        for (var n : nozzles) {
            double face = n.face()[n.axis()];
            if (n.sign() > 0) out[n.axis() + 3] = Math.max(out[n.axis() + 3], face);
            else out[n.axis()] = Math.min(out[n.axis()], face);
        }
        for (var s : shaftEnds) {
            double face = s.face()[s.axis()];
            if (s.sign() > 0) out[s.axis() + 3] = Math.max(out[s.axis() + 3], face);
            else out[s.axis()] = Math.min(out[s.axis()], face);
            // A rotating machine's frame holds the cell column beside its shaft end on its service case's side, where the
            // case stands (EquipmentServices.atShaftEnd): a driver's +x, a driven machine's -x.
            if (s.axis() == 2 && s.sign() > 0 && EquipmentServices.rotating(shape.kind())) {
                int column = (int) Math.floor(s.face()[0]) + (EquipmentServices.driver(shape.kind()) ? 1 : -1);
                out[0] = Math.min(out[0], column);
                out[3] = Math.max(out[3], column + 1);
            }
        }
        return out;
    }

    /** Whether a frame point lies in a part a player collides with: the parts, and a ladder's rung plane (a player climbs by pressing against it). */
    boolean inside(double[] p) {
        if (within(solidCells, largeSolids, p)) return true;
        for (var climb : ladders) if (climb.rungs(p)) return true;
        return false;
    }

    /**
     * Whether whole frame rows [low, low + 1) are body rows ({@link #bodyRows}), and their texture class: the course pair's
     * phase, 0 to 3; -1 where they are not.
     */
    int bodyClass(double low) {
        if (bodyRows == null || low < bodyRows[0] - 1e-9 || low + 1 > bodyRows[1] + 1e-9) return -1;
        return Math.floorMod((int) Math.round(low - bodyRows[2]), (int) (2 * ShapeRasterizer.COURSE));
    }

    /** Whether a frame point lies where a ladder is climbed: in front of its rungs, inside its cage, from its foot to its top. */
    boolean climbable(double[] p) {
        for (var climb : ladders) if (climb.climbable(p)) return true;
        return false;
    }

    /** Whether a frame point lies inside a closed body (a shell, a plenum): no cell there is open. */
    boolean filled(double[] p) {
        return within(volumeCells, largeVolumes, p);
    }

    /** Outline edges in the frame: the round bodies' rims and the air cooler's bundle. */
    List<double[]> edges() {
        return edges;
    }

    /** The round bodies' outlines seen from frame point {@code eye}: the two lines along each body where it turns away. */
    void silhouette(double[] eye, List<double[]> out) {
        for (var r : rounds) RoundOutline.silhouette(new double[]{r[0], r[1], r[2]}, (int) r[3], r[5], r[6], r[4], eye, out);
    }

    static boolean within(Map<Long, List<Solid>> cells, List<Solid> large, double[] p) {
        for (var s : large) if (s.contains(p)) return true;
        var list = cells.get(key(Mesh.floor(p[0]), Mesh.floor(p[1]), Mesh.floor(p[2])));
        if (list == null) return false;
        for (var s : list) if (s.contains(p)) return true;
        return false;
    }

    static void index(List<Solid> parts, Map<Long, List<Solid>> cells, List<Solid> large) {
        for (var s : parts) {
            long span = (long) (Mesh.floor(s.max()[0]) - Mesh.floor(s.min()[0]) + 1) * (Mesh.floor(s.max()[1]) - Mesh.floor(s.min()[1]) + 1) * (Mesh.floor(s.max()[2]) - Mesh.floor(s.min()[2]) + 1);
            if (span > LARGE) {
                large.add(s);
                continue;
            }
            for (int x = Mesh.floor(s.min()[0]); x <= Mesh.floor(s.max()[0]); x++)
                for (int y = Mesh.floor(s.min()[1]); y <= Mesh.floor(s.max()[1]); y++)
                    for (int z = Mesh.floor(s.min()[2]); z <= Mesh.floor(s.max()[2]); z++) cells.computeIfAbsent(key(x, y, z), k -> new ArrayList<>()).add(s);
        }
    }

    static long key(int x, int y, int z) {
        return (long) (x + 1024) << 42 | (long) (y + 1024) << 21 | (z + 1024);
    }

    // ---- Air cooler -------------------------------------------------------------------------------------------------

    /**
     * A square-to-round transition of sheet metal along frame axis {@code axis} (0 x, 1 y, 2 z): from the rectangle p0 to
     * p1 by q0 to q1 at station {@code at} on that axis to the circle of {@code radius} round (cp, cq) at station
     * {@code to}, where p and q are the other two axes in rising order (y and z along x, x and z along y, x and y along z);
     * the circle's angle 0 lies towards +p, turning towards +q (an air cooler's plenum hopper down to its fan ring, a
     * heater's breeching up to its stack, a cyclone's inlet duct, a pump's casing). A triangle runs from each side of the
     * rectangle to the circle's point facing it, a fan of triangles from each corner to the quarter of the circle between,
     * at the circle's {@code n} corners (a multiple of 4, whose corners a fan ring's or a stack's prism shares). Drawn
     * facing out, and also in where {@code inside} (a plenum seen up through its fan ring).
     */
    void transition(int axis, double p0, double p1, double q0, double q1, double at, double cp, double cq, double radius, double to, int n, Material material, boolean inside) {
        int quarter = n / 4;
        // The rectangle's corners in the circle's quadrants, counter-clockwise from +p +q.
        double[][] corners = {point(axis, at, p1, q1), point(axis, at, p0, q1), point(axis, at, p0, q0), point(axis, at, p1, q0)};
        var circle = new double[n + 1][];
        for (int i = 0; i <= n; i++) {
            double angle = 2 * Math.PI * (i % n) / n;
            circle[i] = point(axis, to, cp + radius * DeterministicMath.cos(angle), cq + radius * DeterministicMath.sin(angle));
        }
        // Between the two ends' middles: a circle's own axis lies outside the sheet where the duct is off centre (a cyclone's inlet).
        var centre = point(axis, (at + to) / 2, ((p0 + p1) / 2 + cp) / 2, ((q0 + q1) / 2 + cq) / 2);
        for (int q = 0; q < 4; q++) {
            sheet(List.of(corners[(q + 3) % 4], corners[q], circle[q * quarter]), centre, material, inside);
            for (int i = q * quarter; i < (q + 1) * quarter; i++) sheet(List.of(corners[q], circle[i], circle[i + 1]), centre, material, inside);
        }
    }

    /** The frame point at station {@code at} on frame axis {@code axis} and (p, q) on the other two, in rising order. */
    static double[] point(int axis, double at, double p, double q) {
        var out = new double[3];
        out[axis] = at;
        out[axis == 0 ? 1 : 0] = p;
        out[axis == 2 ? 1 : 2] = q;
        return out;
    }

    /** One transition sheet, facing away from its {@code axis} point and, where {@code inside}, also towards it. */
    void sheet(List<double[]> triangle, double[] axis, Material material, boolean inside) {
        mesh.add(triangle, axis, FLAT, material, null, null);
        if (!inside) return;
        var centroid = new double[3];
        for (var p : triangle)
            for (int a = 0; a < 3; a++) centroid[a] += p[a] / 3;
        mesh.add(triangle, new double[]{2 * centroid[0] - axis[0], 2 * centroid[1] - axis[1], 2 * centroid[2] - axis[2]}, FLAT, material, null, null);
    }

    /** A manifold along x from {@code from} to {@code to} (capped half its size beyond each) at height {@code y}, station {@code z}. */
    void manifold(double from, double to, double y, double z, double od) {
        var f = Frame.of(new double[]{0, y, z}, 0, 1);
        mesh.cylinder(f, od / 2, from - od / 2, to + od / 2, sides(od), Material.PIPE);
        solids.add(Solid.rod(new double[]{0, y, z}, 0, from - od / 2, to + od / 2, od / 2, 0));
    }

    // ---- Centrifugal pump -------------------------------------------------------------------------------------------

    /** The straight pipe a pump's line keeps before the flange at its connection face, m. */
    static final double PAIR_HUB = .03;

    /**
     * The least run of line, m, from a pump's casting to its connection face that holds the pump's own flange pair, the 0.09 m
     * its reducer shows beyond it, a flow arrow's band ({@link PortMarkings#band}) and the face's flange: 0.36 m up to 24", 0.45 m
     * above.
     */
    static double pairRun(double bore) {
        return 3 * PipeSizes.flangeThickness(bore) + .09 + PortMarkings.band();
    }

    /**
     * A pump's casting nozzle along box axis {@code axis} towards {@code sign} through {@code centre} (its {@code axis}
     * coordinate unused), from its casting's end at station {@code from} to its connection face at {@code face}, of bore
     * {@code bore}. Where the line runs {@link #pairRun} or more, the pump's own flange is bolted to the line's on a gasket
     * at the casting (a flange pair with its own finish) and the line goes on from
     * there at its connected size and in its finish, reduced at the pair (owner 2026-12-22, on the band of the pump's paint
     * beyond its flange); otherwise the neck blends from the casting's {@code root} into the
     * line, whose flange at the face is the pump's. The casting's end is closed and {@code root} lies inside it, so the neck rises from it
     * with no seam whatever its facets.
     */
    void pumpNozzle(Role role, double[] centre, int axis, int sign, double from, double face, double bore, double root) {
        var at = centre.clone();
        boolean pair = sign * (face - from) >= pairRun(bore) - 1e-9;
        if (pair) {
            double to = from + sign * 2 * PipeSizes.flangeThickness(bore);
            var axisLine = centre.clone();
            axisLine[axis] = 0;
            flangePair(axisLine, axis, Math.min(from, to), bore);
            // The casting's end and the line both reach the flanges' recessed faces.
            double recess = mesh.pumpCoverInset(PipeSizes.flange(bore) / 2) + .002;
            mesh.prism(Frame.of(axisLine, axis, 1), root, Math.min(from - sign * .002, from + sign * recess), Math.max(from - sign * .002, from + sign * recess), sides(2 * root), Material.PUMP_CASTING);
            solids.add(Solid.rod(axisLine, axis, Math.min(from, to), Math.max(from, to), PipeSizes.flange(bore) / 2, 0));
            at[axis] = to - sign * .01;
        } else at[axis] = from - sign * .01;
        nozzles.add(new Nozzle(role, at, axis, sign, sign * (face - at[axis]), bore, 0));
        nozzleRoots.put(nozzles.size() - 1, pair ? new NozzleRoot(bore / 2, .12, PAIR_HUB, Material.PIPE, false, -.02, false) : new NozzleRoot(root));
    }

    /** A bolted flange pair of a line of bore {@code bore} along box axis {@code axis} through {@code line} (its {@code axis} coordinate 0), from station {@code from} up, in the line's finish; drawn only. */
    void flangePair(double[] line, int axis, double from, double bore) {
        double to = from + 2 * PipeSizes.flangeThickness(bore), r = PipeSizes.flange(bore) / 2;
        var f = Frame.of(line, axis, 1);
        int n = sides(2 * r);
        var pipework = mesh.pipework();
        pipework.band(f, r, r, from, to, n, Material.PUMP_FLANGE_RIM);
        pipework.disc(f, r, from, n, -1, Material.PUMP_FLANGE_DISC, Material.FLANGE);
        pipework.disc(f, r, to, n, 1, Material.PUMP_FLANGE_DISC, Material.FLANGE);
    }

    /**
     * A pump's fabricated baseplate from x0 to x1, y0 to y1 and z0 to z1, its underside on the grout: its top the drain-rim
     * deck ({@code PUMP_BASE}), its sides channel ({@code PUMP_CHANNEL}), each sprite stretched once over its face so its
     * rims and end plates sit at the face's edges; its underside plain, seen where it stands over its grout or on a shelf.
     */
    void baseplate(double x0, double x1, double y0, double y1, double z0, double z1) {
        double[] lo = {x0, y0, z0}, inside = {(x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2}, alongX = {1, 0, 0}, alongZ = {0, 0, 1};
        var height = new Uv(lo, new double[]{0, 1, 0}, 0, y1 - y0);
        var acrossX = new Uv(lo, alongX, 0, x1 - x0);
        var acrossZ = new Uv(lo, alongZ, 0, z1 - z0);
        mesh.add(List.of(new double[]{x0, y1, z0}, new double[]{x1, y1, z0}, new double[]{x1, y1, z1}, new double[]{x0, y1, z1}), inside, FLAT, Material.PUMP_BASE, acrossX,
                acrossZ);
        for (double x : new double[]{x0, x1})
            mesh.add(List.of(new double[]{x, y0, z0}, new double[]{x, y0, z1}, new double[]{x, y1, z1}, new double[]{x, y1, z0}), inside, FLAT, Material.PUMP_CHANNEL, acrossZ,
                    height);
        for (double z : new double[]{z0, z1})
            mesh.add(List.of(new double[]{x0, y0, z}, new double[]{x1, y0, z}, new double[]{x1, y1, z}, new double[]{x0, y1, z}), inside, FLAT, Material.PUMP_CHANNEL, acrossX,
                    height);
        mesh.box(lo, new double[]{x1, y1, z1}, 4, Material.STEELWORK);
        solids.add(Solid.box(new double[]{x0, y0, z0}, new double[]{x1, y1, z1}));
    }

    /**
     * The base plate under a bearing pedestal or a casing's foot on a baseplate's deck {@code deck}: 0.04 m thick, 0.07 m
     * wider than the foot's half width {@code half} each side of {@code x}, from {@code z0} to {@code z1} along the shaft
     * and 12 mm beyond, two hold-down nuts on each side.
     */
    void pedestalPlate(double x, double half, double deck, double z0, double z1) {
        double top = deck + .04;
        box(new double[]{x - half - .07, deck, z0 - .012}, new double[]{x + half + .07, top, z1 + .012}, ALL_FACES & ~4, Material.STEELWORK, false);
        for (int side = -1; side <= 1; side += 2)
            for (double z : new double[]{z0 + .2 * (z1 - z0), z1 - .2 * (z1 - z0)})
                mesh.flangeNut(Frame.of(new double[]{x + side * (half + .037), 0, z}, 1, 1), .022, top, top + .022, 6, Material.BOLT);
    }

    /** A fan's or blower's scroll as {@link #scroll(double, double, double, double, double, double, double, double, double, double, Material, Material)} draws it, all of {@link Material#FAN_HOUSING}. */
    void scroll(double x, double y, double z0, double z1, double zh, double rh, double r0, double r1) {
        scroll(x, y, z0, z1, zh, rh, r0, r1, .45, .1, Material.FAN_HOUSING, Material.FAN_HOUSING);
    }

    /**
     * A pump's volute round its shaft (along z at (x, y)) from {@code z0} to {@code z1}: a scroll from just past the top
     * (the cutwater, {@code start} radians past it) round to the throat at the top ({@code stop} radians short of it), its
     * outer wall growing from {@code r0} to {@code r1} over a hub of
     * radius {@code rh} whose front is recessed to {@code zh} ({@code z0}: flush); its section a rectangle with chamfered outer corners. The
     * outer wall is lit as round, the rest flat; a chamfer, twisted between stations, is drawn as two triangles. Its walls
     * are of {@code wall}; its crown and chamfers of {@code crown}, which, where it differs, takes a sprite stretched across
     * the casing's width and tiled along the scroll by half metres (the pump's ribbed crown).
     */
    void scroll(double x, double y, double z0, double z1, double zh, double rh, double r0, double r1, double start, double stop, Material wall, Material crown) {
        int steps = 20;
        double t0 = start, t1 = 2 * Math.PI - stop, c = .3 * (r0 - rh), zm = (z0 + z1) / 2, arc = 0;
        var round = new Radial(new double[]{x, y, 0}, new double[]{0, 0, 1});
        var across = crown == wall ? null : new Uv(new double[]{x, y, z0}, new double[]{0, 0, 1}, 0, z1 - z0);
        double[][][] sections = new double[steps + 1][][];
        for (int i = 0; i <= steps; i++) {
            double t = t0 + (t1 - t0) * i / steps, r = r0 + (r1 - r0) * i / steps, sx = DeterministicMath.sin(t), cy = DeterministicMath.cos(t);
            double[][] rz = {{rh, z0}, {r - c, z0}, {r, z0 + c}, {r, z1 - c}, {r - c, z1}, {rh, z1}, {rh, zh}};
            sections[i] = new double[rz.length][];
            for (int k = 0; k < rz.length; k++) sections[i][k] = new double[]{x + rz[k][0] * sx, y + rz[k][0] * cy, rz[k][1]};
        }
        for (int i = 0; i < steps; i++) {
            double[][] p = sections[i], q = sections[i + 1];
            double t = t0 + (t1 - t0) * (i + .5) / steps, r = r0 + (r1 - r0) * (i + .5) / steps, mid = (rh + r) / 2;
            var inside = new double[]{x + mid * DeterministicMath.sin(t), y + mid * DeterministicMath.cos(t), zm};
            Uv along = null;
            if (across != null) {
                var step = sub(q[2], p[2]);
                double length = Math.sqrt(dot(step, step));
                along = new Uv(p[2], scale(step, 1 / length), arc, .5);
                arc += length;
            }
            mesh.flat(List.of(p[0], p[1], q[1], q[0]), new double[]{0, 0, -1}, wall);
            mesh.flat(List.of(p[4], p[5], q[5], q[4]), new double[]{0, 0, 1}, wall);
            mesh.add(List.of(p[1], p[2], q[2]), inside, FLAT, crown, along, across);
            mesh.add(List.of(p[1], q[2], q[1]), inside, FLAT, crown, along, across);
            mesh.add(List.of(p[2], p[3], q[3], q[2]), inside, round, crown, along, across);
            mesh.add(List.of(p[3], p[4], q[4]), inside, FLAT, crown, along, across);
            mesh.add(List.of(p[3], q[4], q[3]), inside, FLAT, crown, along, across);
            // The inner wall shows only in front of the hub.
            if (zh > z0 + 1e-6) mesh.add(List.of(p[0], p[6], q[6], q[0]), new double[]{x + (rh + .1) * DeterministicMath.sin(t), y + (rh + .1) * DeterministicMath.cos(t), (z0 + zh) / 2}, FLAT,
                    wall, null, null);
        }
        for (int end = 0; end < 2; end++) {
            double t = end == 0 ? t0 : t1;
            var cap = new ArrayList<double[]>();
            for (int k = 0; k < 6; k++) cap.add(sections[end == 0 ? 0 : steps][k]);
            double sign = end == 0 ? -1 : 1;
            mesh.flat(cap, new double[]{sign * DeterministicMath.cos(t), -sign * DeterministicMath.sin(t), 0}, wall);
        }
    }

    /** A bearing bracket as {@link #bracket(Frame, double, double, double, double, int, Material)} draws it, of the machine's material. */
    void bracket(Frame f, double r0, double r1, double z0, double z1, int n) {
        bracket(f, r0, r1, z0, z1, n, Material.MACHINE);
    }

    /**
     * A pump's bearing bracket on frame {@code f} (its shaft) from {@code z0} to {@code z1}, narrowing from {@code r0} to
     * {@code r1}: a cast shell 0.025 m thick of {@code material}, open in a window each side (frame ±x) over the middle 60 %
     * of its length and 100° of its round, drawn inside and out so the seal shows through.
     */
    void bracket(Frame f, double r0, double r1, double z0, double z1, int n, Material material) {
        n = mesh.detail().sides(n);
        double t = .025, w0 = z0 + .2 * (z1 - z0), w1 = z0 + .8 * (z1 - z0), window = Math.toRadians(50);
        double[] stations = {z0, w0, w1, z1};
        for (int band = 0; band < 3; band++) {
            double za = stations[band], zb = stations[band + 1], ra = r0 + (r1 - r0) * (za - z0) / (z1 - z0), rb = r0 + (r1 - r0) * (zb - z0) / (z1 - z0);
            for (int i = 0; i < n; i++) {
                double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n, mid = (a0 + a1) / 2;
                boolean open = band == 1 && (apart(mid, 0) < window || apart(mid, Math.PI) < window);
                if (open) continue;
                var axis = f.along((za + zb) / 2);
                mesh.add(List.of(f.at(a0, ra, za), f.at(a1, ra, za), f.at(a1, rb, zb), f.at(a0, rb, zb)), axis, FLAT, material, null, null);
                mesh.add(List.of(f.at(a0, ra - t, za), f.at(a1, ra - t, za), f.at(a1, rb - t, zb), f.at(a0, rb - t, zb)), f.at(mid, 2 * ra, (za + zb) / 2), FLAT, material,
                        null, null);
                if (band == 1) {
                    // A window's jambs at its edges.
                    for (double edge : new double[]{a0, a1}) {
                        boolean beside = apart(edge == a0 ? a0 - Math.PI / n : a1 + Math.PI / n, 0) < window || apart(edge == a0 ? a0 - Math.PI / n : a1 + Math.PI / n, Math.PI) < window;
                        if (beside)
                            mesh.add(List.of(f.at(edge, ra - t, za), f.at(edge, ra, za), f.at(edge, rb, zb), f.at(edge, rb - t, zb)), f.at(mid, (ra + rb) / 2 - t / 2, (za + zb) / 2),
                                    FLAT, material, null, null);
                    }
                }
            }
            if (band == 1)
                for (int i = 0; i < n; i++) {
                    double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n, mid = (a0 + a1) / 2;
                    if (!(apart(mid, 0) < window || apart(mid, Math.PI) < window)) continue;
                    // The window's sills: the ends of the bands either side.
                    mesh.flat(List.of(f.at(a0, ra - t, za), f.at(a1, ra - t, za), f.at(a1, ra, za), f.at(a0, ra, za)), f.axis(), material);
                    mesh.flat(List.of(f.at(a0, rb - t, zb), f.at(a1, rb - t, zb), f.at(a1, rb, zb), f.at(a0, rb, zb)), neg(f.axis()), material);
                }
        }
        mesh.annulus(f, r0 - t, r0, z0, n, -1, material);
    }

    /** The smaller angle between two directions, radians. */
    static double apart(double a, double b) {
        double d = Math.abs(a - b) % (2 * Math.PI);
        return Math.min(d, 2 * Math.PI - d);
    }

    /** How much of a TEFC motor ({@link #motor(Frame, double, double, double, double, double, MotorDetail)}) is drawn. */
    enum MotorDetail {
        /** A cowl over a turning fan behind its grille, the bearing cap, the terminal box's conduit, lifting eyes and feet: a machine seen close. */
        FULL,
        /** A plain cowl closed by its guard: one of a boiler's fans. */
        FINNED,
        /** Its body, end shield and cowl only: a small drive among large parts. */
        PLAIN
    }

    /**
     * A low-voltage generator: an {@link #alternator} on frame {@code f} (its axis from the drive end), body radius
     * {@code r} from {@code z0} (the drive end) to {@code z1}, on a steel pedestal down to {@code floor}.
     */
    void generator(Frame f,double r,double z0,double z1,double floor,double kw) {
        var o=f.origin();
        alternator(o[0],o[1],o[2]-z1,o[2]-z0,r,floor,false,kw);
    }

    /**
     * A large four-pole generator of {@code kw}: up to {@link #AIR_COOLED_MAX} the round {@link #alternator} family on the
     * base frame's beams, above it a hydrogen-cooled {@link #turboBody}. The frame keeps the room K-A gave its terminal
     * side, so no shaft block moves.
     */
    void largeGenerator(double x,double y,double z0,double across,double length,double floor,double kw){
        double r=across/2,terminal=Math.min(1.2,.3+.2*across);
        if(kw>AIR_COOLED_MAX)turboBody(x,y,z0,z0+length,r,0,floor);
        else alternator(x,y,z0,z0+length,r,floor,true,kw);
        framePoints.add(new double[]{x-(r+.4*terminal),y-.35*r+.7*terminal,z0+length/2+terminal/2});
    }

    /**
     * A two-pole turbo-generator of {@code kw} (batch 2026-11-10-prime-movers, owner review T1) with its exciter
     * {@code exciter} long ahead of its non-drive end: up to {@link #AIR_COOLED_MAX} {@link #airCooled}, above it a
     * hydrogen-cooled {@link #turboBody}.
     */
    void turboGenerator(double x, double y, double z0, double across, double length, double exciter, double floor, double kw) {
        if (kw > AIR_COOLED_MAX) turboBody(x, y, z0, z0 + length, across / 2, exciter, floor);
        else airCooled(x, y, z0, z0 + length, across / 2, exciter, floor, kw);
    }

    /**
     * A round generator of {@code kw}, the one family from a genset alternator to a large four-pole machine (owner
     * references 2026-12-01: "keep it round shaped", "it should be a smooth transition from small to larger ones"), along z
     * at (x, y) from its non-drive end {@code zN} to its drive end {@code zD}, frame radius {@code r}. Its parts grow with
     * its size {@code t} (0 at 500 kW, 1 at 30 MW, by the logarithm of its power):
     * <ul>
     * <li>a smooth rolled frame, end rings from 1 MW, lifting eyes, cast feet (two a side, three from t 0.5);</li>
     * <li>the box on top: the terminal box of an alternator (lid, bolted covers, meters and gland plate toward the service
     * case's side, -x) growing into the air-to-water cooler (its fans are on the rotor, inside; water headers with flanged
     * stubs on +x) from {@link #COOLER_FROM}, when the terminal box goes low on the -x flank ({@link #terminalBox}); above
     * {@link #TOP_COOLER_FOUR_POLE} the coolers are in the frame, their headers on its flank;</li>
     * <li>the drive end: the adaptor louvred all round to t 0.6, then a plain ring; its bolted flange and bearing cap; from
     * t 0.5 a sleeve bearing with its oil drain along the +x flank and down;</li>
     * <li>the non-drive end: the bell with its round louvred grille and bearing cap to t 0.4, then an end shield with cast
     * ribs (six to ten) and the brushless exciter's round housing, its air hood from t 0.5;</li>
     * <li>louvred inlet patches by the non-drive end to t 0.6;</li>
     * <li>on {@code beams} the base frame's beams and posts (a large set), else a steel pedestal down to {@code floor}.</li>
     * </ul>
     */
    void alternator(double x, double y, double zN, double zD, double r, double floor, boolean beams, double kw) {
        double t = Math.max(0, Math.min(1, (DeterministicMath.log10(Math.max(1, kw)) - DeterministicMath.log10(500))
                / (DeterministicMath.log10(30000) - DeterministicMath.log10(500))));
        double length = zD - zN, ra = 1.07 * r, rb = .9 * r;
        var ax = Frame.of(new double[]{x, y, 0}, 2, 1);
        var back = Frame.of(new double[]{x, y, 0}, 2, -1);
        int n = Math.max(20, sides(2 * r));
        boolean louvred = t < .6, grille = t < .4, sleeve = t >= .5, cooler = kw >= COOLER_FROM, topBox = kw <= TOP_COOLER_FOUR_POLE, sideTerminal = cooler;
        double f0 = zN + (grille ? .15 : .1) * length, f1 = zD - .17 * length;
        // The frame and its end rings.
        mesh.prism(ax, r, f0, f1, n, Material.SHELL);
        double ring = Math.max(.04, .03 * length);
        if (kw >= 1000) {
            mesh.hoop(ax, r, 1.03 * r, f0, f0 + ring, n, Material.MOTOR_PLAIN);
            mesh.hoop(ax, r, 1.03 * r, f1 - ring, f1, n, Material.MOTOR_PLAIN);
        }
        // The drive-end adaptor: its step up from the frame, the ring (louvred while the air leaves there), its flange with
        // the bolts, the bearing cap.
        mesh.annulus(ax, r, ra, f1, n, -1, Material.MOTOR_PLAIN);
        mesh.prism(ax, ra, f1, zD - .06, n, louvred ? Material.MOTOR_LOUVRE : Material.SHELL);
        mesh.prism(ax, ra + .03, zD - .06, zD - .02, n, Material.MOTOR_PLAIN);
        mesh.annulus(ax, ra, ra + .03, zD - .06, n, -1, Material.MOTOR_PLAIN);
        mesh.disc(ax, ra + .03, zD - .02, n, 1, grille ? Material.MOTOR_SHIELD : Material.SHELL);
        if (!grille) {
            double rib = Math.max(.03, .04 * r);
            int ribs = 6 + 2 * (int) Math.round(2 * t);
            for (int k = 0; k < ribs; k++) {
                double a = 2 * Math.PI * (k + .5) / ribs;
                mesh.bar(ax.at(a, .5 * r, zD - .02 + rib / 2), ax.at(a, .95 * r, zD - .02 + rib / 2), rib, new double[]{0, 0, 1}, Material.MOTOR_PLAIN);
            }
        }
        mesh.bolts(ax, .1, ra - .05, ra + .03, zD - .02, 1, 12 + (int) Math.round(12 * t), Material.BOLT);
        mesh.cylinder(ax, .3 * r, zD - .02, zD + .03, 8, Material.MOTOR_PLAIN);
        if (grille) {
            // The non-drive end: the bell, its round grille, the hub and the bearing cap.
            // The bell, its edge rounded into the end face in two steps, the grille stretched once over the face.
            double edge = Math.max(.02, .05 * r), zg = zN + .03, re = rb - edge;
            mesh.frustum(ax, rb, r, zg + edge, f0, n, Material.SHELL);
            mesh.frustum(ax, re + .7 * edge, rb, zg + .3 * edge, zg + edge, n, Material.SHELL);
            mesh.frustum(ax, re, re + .7 * edge, zg, zg + .3 * edge, n, Material.SHELL);
            mesh.disc(back, re, -zg, n, 1, Material.GENERATOR_GRILLE);
            mesh.prism(ax, .4 * r, zN, zg, 12, Material.MOTOR_PLAIN);
            mesh.disc(back, .4 * r, -zN, 12, 1, Material.MOTOR_PLAIN);
            double cap = Math.max(zN - .1, zN - .2 * r);
            mesh.prism(ax, .2 * r, cap, zN, 12, Material.MOTOR_PLAIN);
            mesh.disc(back, .2 * r, -cap, 12, 1, Material.MOTOR_PLAIN);
        } else {
            // The non-drive end shield with its cast ribs; the exciter's round housing on it, its cap, its air hood.
            mesh.disc(back, r, -f0, n, 1, Material.SHELL);
            double rib = Math.max(.03, .04 * r);
            int ribs = 6 + 2 * (int) Math.round(2 * t);
            for (int k = 0; k < ribs; k++) {
                double a = 2 * Math.PI * (k + .5) / ribs;
                mesh.bar(ax.at(a, .5 * r, f0 - rib / 2), ax.at(a, .95 * r, f0 - rib / 2), rib, new double[]{0, 0, 1}, Material.MOTOR_PLAIN);
            }
            double re = (.3 + .15 * t) * r, e0 = Math.max(.05, zN - .25);
            mesh.prism(ax, re, e0, f0, n, Material.SHELL);
            mesh.disc(back, re, -e0, n, 1, Material.SHELL);
            mesh.cylinder(back, .3 * re, -e0, -e0 + .05, 10, Material.MOTOR_PLAIN);
            if (t >= .5) box(new double[]{x - .5 * re, y + .75 * re, e0 + .03}, new double[]{x + .5 * re, y + 1.15 * re, f0}, ALL_FACES & ~32, Material.MOTOR_PLAIN, false);
        }
        // The louvred inlet patches on the flanks by the non-drive end, 12 mm proud, their backs in the frame.
        if (louvred)
            for (int side = -1; side <= 1; side += 2) {
                double xi = x + side * .93 * r, xo = x + side * (r + .012);
                box(new double[]{Math.min(xi, xo), y - .3 * r, f0 + .03}, new double[]{Math.max(xi, xo), y + .3 * r, f0 + .03 + .2 * length}, louvreFaces(side), Material.MOTOR_LOUVRE, false);
            }
        // The box on top: the terminal box growing into the cooler; its lid and its bolted covers or water headers. Above
        // the top cooler's range the coolers are in the frame, their headers on its flank.
        double half = (.18 + .16 * t) * length, tm = (zN + zD) / 2 - .02 * length, t0 = tm - half, t1 = tm + half;
        double tw = (.8 + .08 * t) * r, tb = y + (.55 - .1 * t) * r, tt = y + (1.36 + .24 * t) * r;
        if (!topBox) frameHeaders(x, y, r, t0 + .25 * (t1 - t0), t0 + .75 * (t1 - t0));
        else {
        box(new double[]{x - tw, tb, t0}, new double[]{x + tw, tt, t1}, ALL_FACES & ~4, Material.SHELL, true);
        if (cooler) volumes.add(Solid.box(new double[]{x - tw + .05, y + r, t0 + .05}, new double[]{x + tw - .05, tt - .05, t1 - .05}));
        box(new double[]{x - tw - .025, tt, t0 - .025}, new double[]{x + tw + .025, tt + .04, t1 + .025}, Material.MOTOR_PLAIN, false);
        boxPanels(new double[]{x - tw, tb, t0}, new double[]{x + tw, tt, t1}, cooler ? 2 | 16 | 32 : 16 | 32);
        boxPanels(new double[]{x - tw - .025, tt, t0 - .025}, new double[]{x + tw + .025, tt + .04, t1 + .025}, 8);
        double hz = (t1 - t0) / 2 - .05, cy = (Math.max(tb, y + .75 * r) + tt) / 2, hy = (tt - Math.max(tb, y + .75 * r)) / 2 - .04;
        mesh.fitted(new double[]{x - tw - .003, cy, tm}, new double[]{-1, 0, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0}, hz, hy, Material.MOTOR_PANEL);
        if (!cooler) mesh.fitted(new double[]{x + tw + .003, cy, tm}, new double[]{1, 0, 0}, new double[]{0, 0, -1}, new double[]{0, 1, 0}, hz, hy, Material.MOTOR_PANEL);
        else {
            double stub = Math.max(.04, .07 * r), yh = Math.max(tb, y + .8 * r);
            for (double zc : new double[]{t0 + .25 * (t1 - t0), t0 + .75 * (t1 - t0)}) {
                box(new double[]{x + tw, yh + .05 * r, zc - 2.2 * stub}, new double[]{x + tw + .04, tt - .08 * r, zc + 2.2 * stub}, ALL_FACES & ~1, Material.MOTOR_PLAIN, false);
                for (double ys : new double[]{yh + .3 * (tt - yh), yh + .72 * (tt - yh)}) {
                    var out = new Frame(new double[]{x + tw + .04, ys, zc}, new double[]{1, 0, 0}, new double[]{0, 1, 0});
                    mesh.prism(out, stub, 0, 1.6 * stub, 10, Material.PIPE);
                    mesh.ring(out, 0, 1.6 * stub, 1.6 * stub, 1.6 * stub + .03, 10, 3, Material.FLANGE);
                    mesh.bolts(out, 2 * stub, 1.1 * stub, 1.6 * stub, 1.6 * stub + .03, 1, 4, Material.BOLT);
                }
            }
        }
        }
        if (!sideTerminal) {
            // The meters and the cable gland plate on the case's side of the terminal box; the feed from the case enters here.
            double meter = Math.min(.16, .3 * (tt - tb));
            for (double zc : new double[]{tm - .55 * meter - .02, tm + .55 * meter + .02})
                mesh.box(new double[]{x - tw - .045, tt - .1 - meter, zc - meter / 2}, new double[]{x - tw + .003, tt - .1, zc + meter / 2}, ALL_FACES & ~2, Material.MOTOR_PLAIN, 0, Material.GAUGE_SCALE);
            double gz = Math.min(.25, .3 * (t1 - t0));
            box(new double[]{x - tw - .03, tb + .03, tm - gz}, new double[]{x - tw + .003, tb + .03 + Math.min(.12, .25 * (tt - tb)), tm + gz}, ALL_FACES & ~2, Material.MOTOR_PLAIN, false);
            terminalBox = new double[]{x - tw - .03, tb + .03 + Math.min(.06, .12 * (tt - tb)), tm};
        } else {
            // The terminal box low on the -x flank, its cover and gland plate.
            double terminal = Math.min(1.2, .3 + .4 * r), tz = (zN + zD) / 2, tx = x - r - .3 * terminal;
            box(new double[]{tx, y - .4 * r, tz - .45 * terminal}, new double[]{x - .85 * r, y + .15 * r, tz + .45 * terminal}, ALL_FACES & ~2, Material.MOTOR_PLAIN, false);
            mesh.fitted(new double[]{tx - .003, y - .125 * r, tz}, new double[]{-1, 0, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0}, .45 * terminal - .04, .275 * r - .04, Material.MOTOR_PANEL);
            box(new double[]{tx + .03, y - .4 * r - .06, tz - .3 * terminal}, new double[]{x - .9 * r, y - .4 * r, tz + .3 * terminal}, ALL_FACES & ~2, Material.MOTOR_PLAIN, false);
            terminalBox = new double[]{tx + .08, y - .4 * r - .06, tz};
            terminalFromBelow = true;
        }
        // The sleeve bearing's oil drain: down from the bearing and out of the drive-end adaptor's +x flank, along the frame clear of the base frame's
        // beam, and down into the baseplate by the non-drive end.
        if (sleeve) {
            double po = Math.max(.025, .02 * r), zo = (f1 + zD) / 2, yo = y - .62 * r, xo = x + .78 * r + FLANGE_BEAM + po + .015;
            roundedTube(po, 8, Material.PIPE, new double[]{x + .2 * r, y - .32 * r, zo}, new double[]{x + .2 * r, yo, zo}, new double[]{xo, yo, zo}, new double[]{xo, yo, f0 + .1}, new double[]{xo, floor, f0 + .1});
        }
        // Lifting eyes on the drive-end adaptor and the non-drive end, in the plane of the axis.
        double eye = Math.max(.04, .08 * r);
        for (double ze : new double[]{(f1 + zD - .06) / 2, grille ? (zN + .05 + f0) / 2 : f0 + ring + eye + .02}) {
            double top = ze > tm ? ra : grille ? .95 * r : r;
            box(new double[]{x - .02, y + top - .02, ze - eye}, new double[]{x + .02, y + top + .015, ze + eye}, Material.MOTOR_PLAIN, false);
            mesh.torus(new Frame(new double[]{x, y + top + eye + .01, ze}, new double[]{1, 0, 0}, new double[]{0, 1, 0}), eye, .012 + .01 * r, 0, 2 * Math.PI, 6, 4, Material.MOTOR_PLAIN);
        }
        // Cast feet: a bracket from the frame's flank down to its pad.
        double yb = beams ? y - r : y - r - .02, ft = Math.max(.04, .06 * r);
        double[] feetAt = t < .5 ? new double[]{f0 + .1 * length, f1 - .1 * length} : new double[]{f0 + .1 * length, (f0 + f1) / 2, f1 - .1 * length};
        for (int side = -1; side <= 1; side += 2)
            for (double zc : feetAt) {
                extrude(feet(x, y, r, yb, side), zc - ft, zc + ft, Material.GEARBOX_CASING);
                box(new double[]{Math.min(x + side * .4 * r, x + side * 1.02 * r), yb, zc - 2.2 * ft}, new double[]{Math.max(x + side * .4 * r, x + side * 1.02 * r), yb + .035, zc + 2.2 * ft}, Material.GEARBOX_CASING, false);
                for (int k = -1; k <= 1; k += 2)
                    mesh.nut(Frame.of(new double[]{x + side * .9 * r, yb + .035, zc + k * 1.5 * ft}, 1, 1), Math.max(.015, .025 * r), 0, Math.max(.02, .03 * r), 6, Material.BOLT);
            }
        solids.add(Solid.rod(new double[]{x, y, 0}, 2, zN, zD, 1.04 * r, 0));
        if (beams) {
            volumes.add(Solid.rod(new double[]{x, y, 0}, 2, f0 + .05, f1 - .05, r - .02, 0));
            generatorBase(x, y, r, zN, zD, floor, 0, .78);
        } else if (yb > floor + .01) {
            solids.add(Solid.box(new double[]{x - .95 * r, floor, zN + .02}, new double[]{x + .95 * r, yb, zD - .02}));
            for (int side = -1; side <= 1; side += 2) iBeam(x + side * .71 * r, Math.min(.15, .3 * r), floor, yb, zN + .02, zD - .02);
            for (double zc : new double[]{zN + .09, zD - .09}) iBeam(x, .04, floor, yb, zc, zc, .95 * r);
        }
    }

    /** A cast foot's outline across the axis on the {@code side} (-1, +1) of an alternator of radius {@code r} at (x, y): its pad at {@code yb}, its web up to the frame. */
    private static List<double[]> feet(double x, double y, double r, double yb, int side) {
        var outline = new ArrayList<double[]>();
        for (double[] p : new double[][]{{.42, yb - y}, {1.0, yb - y}, {1.0, yb - y + .07 * r}, {.72, -.69 * r}, {.42, -.9 * r}})
            outline.add(new double[]{x + side * p[0] * r, y + p[1]});
        return outline;
    }

    /**
     * A large generator's body (owner references 2026-12-01: power-station turbo-generators) along z at (x, y) from its
     * non-drive end {@code zN} to its drive end {@code zD}, stator radius {@code r}:
     * <ul>
     * <li>the smooth stator barrel with a shallow ring at each end, its skirt panels below it;</li>
     * <li>an end housing at each end, round above the axis and square below it, standing on the base frame;</li>
     * <li>its end shields with heavy radial ribs, a bolt circle and the bearing cap;</li>
     * <li>the oil drain line along its +x flank;</li>
     * <li>the HV bushing box low on its -x side by the drive end ({@link #terminalBox}), its three bushings down;</li>
     * <li>the exciter ahead of the non-drive end ({@code exciter} long, none at 0): its pedestal with louvred air inlets and
     * the ribbed exciter drum;</li>
     * <li>the base frame's beams, on posts down to {@code floor} where it stands high.</li>
     * </ul>
     */
    void turboBody(double x, double y, double zN, double zD, double r, double exciter, double floor) {
        double length = zD - zN, e = .13 * length, rh = 1.06 * r, b0 = zN + e, b1 = zD - e;
        var ax = Frame.of(new double[]{x, y, 0}, 2, 1);
        var back = Frame.of(new double[]{x, y, 0}, 2, -1);
        int n = Math.max(24, sides(2 * r));
        // The stator barrel and its end rings.
        mesh.prism(ax, r, b0, b1, n, Material.SHELL);
        double ring = Math.max(.06, .025 * length);
        mesh.hoop(ax, r, 1.025 * r, b0, b0 + ring, n, Material.MOTOR_PLAIN);
        mesh.hoop(ax, r, 1.025 * r, b1 - ring, b1, n, Material.MOTOR_PLAIN);
        // The skirt panels under the barrel, between the end housings.
        for (int side = -1; side <= 1; side += 2)
            mesh.fitted(new double[]{x + side * .9 * r, y - .7 * r, (b0 + b1) / 2}, new double[]{side, 0, 0}, new double[]{0, 0, -side}, new double[]{0, 1, 0}, (b1 - b0) / 2, .3 * r, Material.GENERATOR_PANEL);
        // The end housings: round above the axis, square below it.
        for (double[] end : new double[][]{{zN, b0, -1}, {b1, zD, 1}}) {
            double z0 = end[0], z1 = end[1];
            int sign = (int) end[2];
            var outline = new ArrayList<double[]>();
            int m = Math.max(8, n / 2);
            for (int k = 0; k <= m; k++) outline.add(new double[]{x + rh * DeterministicMath.cos(Math.PI * k / m), y + rh * DeterministicMath.sin(Math.PI * k / m)});
            outline.add(new double[]{x - rh, y - r});
            outline.add(new double[]{x + rh, y - r});
            extrude(outline, z0, z1, Material.SHELL);
            for (int side = -1; side <= 1; side += 2)
                mesh.fitted(new double[]{x + side * (rh + .003), y - .5 * r, (z0 + z1) / 2}, new double[]{side, 0, 0}, new double[]{0, 0, -side}, new double[]{0, 1, 0}, (z1 - z0) / 2 - .03, .5 * r - .03, Material.MOTOR_PANEL);
            solids.add(Solid.box(new double[]{x - rh, y - r, z0}, new double[]{x + rh, y, z1}));
            // The end shield: proud of the housing's face, its ribs, its bolts, the bearing cap.
            double face = sign > 0 ? z1 + .012 : z0 - .012, rib = Math.max(.05, .045 * r);
            var f = sign > 0 ? ax : back;
            double at = sign > 0 ? face : -face;
            mesh.disc(f, .97 * rh, at, n, 1, Material.SHELL);
            for (int k = 0; k < 12; k++) {
                double a = Math.PI / 6 * k + Math.PI / 12;
                var p0 = ax.at(a, .3 * rh, face + sign * rib / 2);
                var p1 = ax.at(a, .9 * rh, face + sign * rib / 2);
                mesh.bar(p0, p1, rib, new double[]{0, 0, 1}, Material.MOTOR_PLAIN);
            }
            mesh.bolts(f, .2, .9 * rh, .97 * rh, at, 1, 24, Material.BOLT);
            mesh.cylinder(f, .24 * r, at, at + Math.max(.06, .05 * r), 12, Material.MOTOR_PLAIN);
        }
        solids.add(Solid.rod(new double[]{x, y, 0}, 2, zN, zD, 1.04 * r, 0));
        volumes.add(Solid.rod(new double[]{x, y, 0}, 2, b0 + .05, b1 - .05, r - .02, 0));
        // The oil drain line along the +x flank, from the drive-end bearing back to the exciter end, and down to the base.
        double po = Math.max(.04, .02 * r), px = x + .96 * r, py = y - .8 * r;
        var oil = Frame.of(new double[]{px, py, 0}, 2, 1);
        mesh.prism(oil, po, b0, b1, 10, Material.PIPE);
        for (double zp : new double[]{b0 + .15 + po, b1 - .15 - po}) {
            mesh.prism(Frame.of(new double[]{px, 0, zp}, 1, 1), po, y - r, py, 10, Material.PIPE);
            tee(mesh, oil, zp, po, po, po, Material.PIPE);
        }
        // The HV bushing box low on the -x side by the drive end: its three bushings down to the bus duct.
        double terminal = Math.min(1.2, .3 + .4 * r), xt = x - r - .3 * terminal, zt1 = b1 - .02, zt0 = zt1 - Math.max(.6, .18 * length);
        box(new double[]{xt, y - .7 * r, zt0}, new double[]{x - .8 * r, y - .2 * r, zt1}, Material.MOTOR_PLAIN, false);
        mesh.fitted(new double[]{xt - .003, y - .45 * r, (zt0 + zt1) / 2}, new double[]{-1, 0, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0}, (zt1 - zt0) / 2 - .04, .25 * r - .04, Material.MOTOR_PANEL);
        double bush = Math.max(.04, .04 * r), bx = (xt + x - .8 * r) / 2;
        for (int k = 0; k < 3; k++) {
            double zb = zt0 + (zt1 - zt0) * (k + 1) / 4;
            mesh.cylinder(Frame.of(new double[]{bx, 0, zb}, 1, 1), bush, Math.max(y - r, y - .7 * r - .15 - .05 * r), y - .7 * r, 8, Material.GAUGE_SCALE);
        }
        terminalBox = new double[]{xt + .08, y - .7 * r, zt0 + .1 * (zt1 - zt0)};
        terminalFromBelow = true;
        // The hydrogen gas control panel beside the non-drive end on the +x side, its gauges facing out, on its base frame on the baseplate.
        double gp = x + rh + .05, gd = Math.max(.15, .4 * terminal - .06 * r - .02), g0 = b0 + .15, g1 = g0 + Math.min(1.4, .3 * length), gt = Math.min(y - r + 1.6, y + .4 * r);
        box(new double[]{gp, y - r, g0}, new double[]{gp + gd, gt, g1}, Material.MOTOR_PLAIN, false);
        if (y - r > floor + .01) box(new double[]{gp + .01, floor, g0 + .02}, new double[]{gp + gd - .03, y - r, g1 - .02}, ALL_FACES & ~(4 | 8), Material.STEELWORK, false);
        for (int k = 0; k < 3; k++) {
            double zg = g0 + (g1 - g0) * (k + 1) / 4, yg = gt - .3;
            mesh.box(new double[]{gp + gd - .003, yg - .08, zg - .08}, new double[]{gp + gd + .04, yg + .08, zg + .08}, ALL_FACES & ~1, Material.MOTOR_PLAIN, 1, Material.GAUGE_SCALE);
        }
        exciter(x, y, zN, r, exciter, n);
        generatorBase(x, y, r, zN, zD, floor, exciter, .8);
    }

    /**
     * A two-pole air-cooled turbo-generator of {@link #TURBO_GENERATOR} to {@link #AIR_COOLED_MAX} (owner request
     * 2026-12-01, "keep it round shaped"; references: GE Vernova GEN-A, Siemens SGen-100A and 1000A, Brush DAX) along z at
     * (x, y) from its non-drive end {@code zN} to its drive end {@code zD}, stator radius {@code r}:
     * <ul>
     * <li>a long smooth round stator with end rings and a middle ring, end shields with cast ribs and a bolt circle, its
     * stiffened skirt panels with two bolted covers a side, feet pads, lifting eyes;</li>
     * <li>the cooler hood on top, saddled on the stator, with covers, lid and water header stubs, to {@link #TOP_COOLER_TWO_POLE}; above it the coolers in the frame, their headers on its flank;</li>
     * <li>pedestal bearings outside the stator at both ends, their caps and oil drains;</li>
     * <li>the HV bushing box low on the -x side by the drive end, its bushings down ({@link #terminalBox});</li>
     * <li>the {@link #exciter} ahead of the non-drive end; the base frame's beams.</li>
     * </ul>
     */
    void airCooled(double x, double y, double zN, double zD, double r, double exciter, double floor, double kw) {
        double length = zD - zN, p = Math.min(1.2, .11 * length), h0 = zN + p, h1 = zD - p;
        var ax = Frame.of(new double[]{x, y, 0}, 2, 1);
        var back = Frame.of(new double[]{x, y, 0}, 2, -1);
        int n = Math.max(24, sides(2 * r));
        // The stator, its rings, its end shields with ribs and bolts.
        mesh.prism(ax, r, h0, h1, n, Material.SHELL);
        double ring = Math.max(.06, .02 * length), mid = (h0 + h1) / 2;
        for (double zr : new double[]{h0, mid - ring / 2, h1 - ring}) mesh.hoop(ax, r, 1.025 * r, zr, zr + ring, n, Material.MOTOR_PLAIN);
        double rib = Math.max(.05, .045 * r);
        for (int sign = -1; sign <= 1; sign += 2) {
            double face = sign > 0 ? h1 : h0, at = sign * face;
            var f = sign > 0 ? ax : back;
            mesh.disc(f, r, at, n, 1, Material.SHELL);
            for (int k = 0; k < 12; k++) {
                double a = Math.PI / 6 * k + Math.PI / 12;
                mesh.bar(ax.at(a, .4 * r, face + sign * rib / 2), ax.at(a, .95 * r, face + sign * rib / 2), rib, new double[]{0, 0, 1}, Material.MOTOR_PLAIN);
            }
            mesh.bolts(f, .2, .92 * r, r, at, 1, 24, Material.BOLT);
        }
        solids.add(Solid.rod(new double[]{x, y, 0}, 2, zN, zD, 1.04 * r, 0));
        volumes.add(Solid.rod(new double[]{x, y, 0}, 2, h0 + .05, h1 - .05, r - .02, 0));
        // The skirt panels under the stator, two bolted covers a side, feet pads.
        for (int side = -1; side <= 1; side += 2) {
            mesh.fitted(new double[]{x + side * .9 * r, y - .7 * r, mid}, new double[]{side, 0, 0}, new double[]{0, 0, -side}, new double[]{0, 1, 0}, (h1 - h0) / 2, .3 * r, Material.GENERATOR_PANEL);
            for (double zc : new double[]{h0 + .25 * (h1 - h0), h0 + .75 * (h1 - h0)})
                mesh.fitted(new double[]{x + side * (.9 * r + .004), y - .7 * r, zc}, new double[]{side, 0, 0}, new double[]{0, 0, -side}, new double[]{0, 1, 0}, Math.min(.6, .1 * length), .2 * r, Material.MOTOR_PANEL);
            for (int k = 0; k < 5; k++) {
                double zf = h0 + .2 + (h1 - h0 - .4) * k / 4, xa = x + side * .86 * r, xb = x + side * .98 * r;
                box(new double[]{Math.min(xa, xb), y - r, zf - .12}, new double[]{Math.max(xa, xb), y - r + Math.max(.06, .07 * r), zf + .12}, Material.MOTOR_PLAIN, false);
            }
        }
        // The cooler hood on top to TOP_COOLER_TWO_POLE, saddled on the stator: covers, lid, header stubs on +x. Above it the
        // coolers are in the frame, their headers on its flank.
        double ht = y + 1.32 * r, hw = .7 * r, hb = y + .66 * r, c0 = h0 + .08 * length, c1 = h1 - .08 * length;
        if (kw > TOP_COOLER_TWO_POLE) frameHeaders(x, y, r, mid - .2 * (h1 - h0), mid + .2 * (h1 - h0));
        else for (double[] hood : new double[][]{{c0, c1}}) {
            box(new double[]{x - hw, hb, hood[0]}, new double[]{x + hw, ht, hood[1]}, ALL_FACES & ~4, Material.SHELL, true);
            box(new double[]{x - hw - .02, ht, hood[0] - .02}, new double[]{x + hw + .02, ht + .035, hood[1] + .02}, Material.MOTOR_PLAIN, false);
            boxPanels(new double[]{x - hw, hb, hood[0]}, new double[]{x + hw, ht, hood[1]}, 16 | 32);
            boxPanels(new double[]{x - hw - .02, ht, hood[0] - .02}, new double[]{x + hw + .02, ht + .035, hood[1] + .02}, 8);
            // The cover on +x ends at the water header's pad: an inlet and an outlet stub, flanged.
            double stub = Math.max(.05, .06 * r), hm = (y + r + ht) / 2, zs = hood[0] + .15 + stub, hp = zs + 2.2 * stub;
            for (int side = -1; side <= 1; side += 2) {
                double from = side > 0 ? hp + .06 : hood[0] + .06;
                mesh.fitted(new double[]{x + side * (hw + .003), hm, (from + hood[1] - .06) / 2}, new double[]{side, 0, 0}, new double[]{0, 0, -side}, new double[]{0, 1, 0}, (hood[1] - .06 - from) / 2, (ht - y - r) / 2 - .02, Material.MOTOR_PANEL);
            }
            box(new double[]{x + hw, hm - 5.6 * stub, hood[0] + .06}, new double[]{x + hw + .03, hm + 2.1 * stub, hp}, ALL_FACES & ~1, Material.MOTOR_PLAIN, false);
            for (double ys : new double[]{hm - 3.5 * stub, hm}) {
                var out = new Frame(new double[]{x + hw, ys, zs}, new double[]{1, 0, 0}, new double[]{0, 1, 0});
                mesh.prism(out, stub, .03, 1.5 * stub, 10, Material.PIPE);
                mesh.ring(out, stub, 1.6 * stub, 1.5 * stub, 1.5 * stub + .03, 10, 1, Material.FLANGE);
                mesh.disc(out, 1.6 * stub, 1.5 * stub + .03, 10, 1, Material.FLANGE);
                mesh.bolts(out, 2 * stub, 1.1 * stub, 1.6 * stub, 1.5 * stub + .03, 1, 4, Material.BOLT);
            }
        }
        // Lifting eyes on the stator's top, at its ends.
        double eye = Math.max(.06, .06 * r);
        for (double ze : new double[]{(h0 + ring + c0) / 2, (c1 + h1 - ring) / 2}) {
            box(new double[]{x - .03, y + r - .02, ze - eye}, new double[]{x + .03, y + r + .02, ze + eye}, Material.MOTOR_PLAIN, false);
            mesh.torus(new Frame(new double[]{x, y + r + eye + .02, ze}, new double[]{1, 0, 0}, new double[]{0, 1, 0}), eye, .015 + .01 * r, 0, 2 * Math.PI, 6, 4, Material.MOTOR_PLAIN);
        }
        // The pedestal bearings at both ends: the pedestal on its base plate, the bearing housing round the shaft with its cap,
        // the oil drain out of the pedestal's side and down into the baseplate.
        double rb = Math.max(.15, .3 * r), po = Math.max(.03, .02 * r);
        for (double[] ped : new double[][]{{zN, h0}, {h1, zD - .005}}) {
            double q0 = ped[0] + .03, q1 = ped[1] - .03;
            box(new double[]{x - .55 * r, floor, q0}, new double[]{x + .55 * r, y - .9 * rb, q1}, ALL_FACES & ~4, Material.MOTOR_PLAIN, true);
            pedestalPlate(x, .55 * r, floor, q0, q1);
            mesh.cylinder(ax, rb, q0, q1, n, Material.MOTOR_PLAIN);
            box(new double[]{x - .7 * rb, y + .85 * rb, q0 + .04}, new double[]{x + .7 * rb, y + 1.1 * rb, q1 - .04}, Material.MOTOR_PLAIN, false);
            double xd = x + .55 * r + .08 + po, yd = y - .3 * r, zd = (q0 + q1) / 2;
            roundedTube(po, 8, Material.PIPE, new double[]{x + .5 * r, yd, zd}, new double[]{xd, yd, zd}, new double[]{xd, floor, zd});
        }
        // The HV bushing box low on the -x side by the drive end, its bushings down.
        double terminal = Math.min(1.2, .3 + .4 * r), xt = x - r - .3 * terminal, zt1 = h1 - .1, zt0 = zt1 - Math.max(.6, .16 * length);
        box(new double[]{xt, y - .85 * r, zt0}, new double[]{x - .8 * r, y - .35 * r, zt1}, ALL_FACES & ~2, Material.MOTOR_PLAIN, false);
        mesh.fitted(new double[]{xt - .003, y - .6 * r, (zt0 + zt1) / 2}, new double[]{-1, 0, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0}, (zt1 - zt0) / 2 - .04, .25 * r - .04, Material.MOTOR_PANEL);
        double bush = Math.max(.04, .04 * r);
        for (int k = 0; k < 3; k++)
            mesh.cylinder(Frame.of(new double[]{(xt + x - .8 * r) / 2, 0, zt0 + (zt1 - zt0) * (k + 1) / 4}, 1, 1), bush, y - r, y - .85 * r, 8, Material.GAUGE_SCALE);
        terminalBox = new double[]{xt + .08, y - .85 * r, zt0 + .1 * (zt1 - zt0)};
        terminalFromBelow = true;
        exciter(x, y, zN, r, exciter, n);
        generatorBase(x, y, r, zN, zD, floor, exciter, .8);
    }

    /** The water headers of coolers built into a round frame of radius {@code r} at (x, y): two pads on its +x flank at z {@code za} and {@code zb}, two flanged stubs each. */
    private void frameHeaders(double x, double y, double r, double za, double zb) {
        double stub = Math.max(.05, .06 * r);
        for (double zc : new double[]{za, zb}) {
            box(new double[]{x + .8 * r, y + .05 * r, zc - 2.2 * stub}, new double[]{x + r + .04, y + .55 * r, zc + 2.2 * stub}, ALL_FACES & ~1, Material.MOTOR_PLAIN, false);
            for (double ys : new double[]{y + .18 * r, y + .42 * r}) {
                var out = new Frame(new double[]{x + r + .04, ys, zc}, new double[]{1, 0, 0}, new double[]{0, 1, 0});
                mesh.prism(out, stub, 0, 1.6 * stub, 10, Material.PIPE);
                mesh.ring(out, 0, 1.6 * stub, 1.6 * stub, 1.6 * stub + .03, 10, 3, Material.FLANGE);
                mesh.bolts(out, 2 * stub, 1.1 * stub, 1.6 * stub, 1.6 * stub + .03, 1, 4, Material.BOLT);
            }
        }
    }

    /**
     * A generator box's enclosure panels ({@link Material#GENERATOR_BOX}, stretched once) on its {@code faces} (bits -x, +x,
     * -y, +y, -z, +z): plates 4 mm proud and 3 mm inside its edges, their own edges closed.
     */
    private void boxPanels(double[] lo, double[] hi, int faces) {
        for (int face = 0; face < 6; face++) {
            if ((faces & 1 << face) == 0) continue;
            int a = face / 2, sign = face % 2 == 0 ? -1 : 1;
            double[] p = new double[3], q = new double[3], centre = new double[3], out = new double[3], v = new double[3];
            for (int k = 0; k < 3; k++) {
                p[k] = lo[k] + .003;
                q[k] = hi[k] - .003;
                centre[k] = (lo[k] + hi[k]) / 2;
            }
            double seat = sign < 0 ? lo[a] : hi[a];
            centre[a] = seat + sign * .004;
            p[a] = Math.min(seat, centre[a]);
            q[a] = Math.max(seat, centre[a]);
            out[a] = sign;
            // Upright on a side, along x on the lid; its width along v x out.
            v[a == 1 ? 0 : 1] = 1;
            var u = cross(v, out);
            double half = a == 1 ? q[2] - p[2] : a == 0 ? q[2] - p[2] : q[0] - p[0], up = a == 1 ? q[0] - p[0] : q[1] - p[1];
            mesh.fitted(centre, out, u, v, half / 2, up / 2, Material.GENERATOR_BOX);
            mesh.box(p, q, ALL_FACES & ~(3 << 2 * a), Material.SHELL);
        }
    }

    /** A steel I-beam along z at {@code xc}, its flanges {@code half} either side, from {@code y0} to {@code y1} and {@code z0} to {@code z1}; drawn only. */
    private void iBeam(double xc, double half, double y0, double y1, double z0, double z1) {
        double f = Math.min(.03, (y1 - y0) / 6), w = Math.max(.012, .12 * half);
        box(new double[]{xc - half, y1 - f, z0}, new double[]{xc + half, y1, z1}, Material.STEELWORK, false);
        box(new double[]{xc - half, y0, z0}, new double[]{xc + half, y0 + f, z1}, Material.STEELWORK, false);
        box(new double[]{xc - w, y0 + f, z0}, new double[]{xc + w, y1 - f, z1}, ALL_FACES & ~(4 | 8), Material.STEELWORK, false);
    }

    /** A steel I-beam across x at z from {@code z0} to {@code z1} (its flange width), {@code reach} either side of {@code xc}, from {@code y0} to {@code y1}; drawn only. */
    private void iBeam(double xc, double web, double y0, double y1, double z0, double z1, double reach) {
        double f = Math.min(.03, (y1 - y0) / 6), zm = (z0 + z1) / 2;
        box(new double[]{xc - reach, y1 - f, zm - .07}, new double[]{xc + reach, y1, zm + .07}, Material.STEELWORK, false);
        box(new double[]{xc - reach, y0, zm - .07}, new double[]{xc + reach, y0 + f, zm + .07}, ALL_FACES & ~4, Material.STEELWORK, false);
        box(new double[]{xc - reach, y0 + f, zm - web / 3}, new double[]{xc + reach, y1 - f, zm + web / 3}, ALL_FACES & ~(4 | 8), Material.STEELWORK, false);
    }

    /** A turbo-generator's exciter {@code exciter} long ahead of its non-drive end {@code zN} (none under 0.1 m): its pedestal with louvred inlets and bolted covers on the base frame's cross beams, the drum on it, its end ribbed. */
    private void exciter(double x, double y, double zN, double r, double exciter, int n) {
        if (exciter <= .1) return;
        var ax = Frame.of(new double[]{x, y, 0}, 2, 1);
        var back = Frame.of(new double[]{x, y, 0}, 2, -1);
        double q0 = zN - exciter + .02, q1 = zN - .02;
        // 5 mm inside the drum's ends, whose planes it shared.
        box(new double[]{x - .5 * r, y - r, q0 + .005}, new double[]{x + .5 * r, y - .2 * r, q1 - .005}, ALL_FACES, Material.MOTOR_PLAIN, false);
        for (int side = -1; side <= 1; side += 2) {
            double xi = x + side * .5 * r, xo = xi + side * .012;
            mesh.fitted(new double[]{x + side * (.5 * r + .003), y - .3 * r, (q0 + q1) / 2}, new double[]{side, 0, 0}, new double[]{0, 0, -side}, new double[]{0, 1, 0}, (q1 - q0) / 2 - .03, .08 * r, Material.MOTOR_PANEL);
            box(new double[]{Math.min(xi, xo), y - .85 * r, q0 + .1 * exciter}, new double[]{Math.max(xi, xo), y - .45 * r, q1 - .1 * exciter}, louvreFaces(side), Material.MOTOR_LOUVRE, false);
        }
        double re = .5 * r, d = q0 + .04;
        mesh.prism(ax, re, d, q1, n, Material.SHELL);
        mesh.disc(back, re, -d, n, 1, Material.SHELL);
        mesh.disc(ax, re, q1, n, 1, Material.SHELL);
        double rib = Math.max(.04, .035 * r);
        for (int k = 0; k < 8; k++) {
            double a = Math.PI / 4 * k + Math.PI / 8;
            mesh.bar(ax.at(a, .25 * re, d - rib / 2), ax.at(a, .92 * re, d - rib / 2), rib, new double[]{0, 0, 1}, Material.MOTOR_PLAIN);
        }
        solids.add(Solid.box(new double[]{x - .6 * r, y - r, q0}, new double[]{x + .6 * r, y + .5 * r, q1}));
    }

    /** A large generator's base frame: its beams at {@code at} times {@code r} either side under the machine and its exciter ({@code exciter} long), on posts down to {@code floor} where it stands high. */
    private void generatorBase(double x, double y, double r, double zN, double zD, double floor, double exciter, double at) {
        double base = y - r, beam = Math.min(BEAM, base - floor);
        // At grade the foundation goes on under the exciter, as wide as the frame.
        if (exciter > .1 && beam > .02 && base - beam < 1)
            box(new double[]{x - at * r - FLANGE_BEAM, 0, zN - exciter - .05}, new double[]{x + at * r + FLANGE_BEAM, base - beam, zN - .1}, ALL_FACES & ~4, Material.CONCRETE, true);
        for (int side = -1; side <= 1; side += 2) {
            double xf = x + side * at * r;
            if (beam > .02) {
                solids.add(Solid.box(new double[]{xf - FLANGE_BEAM, base - beam, zN - Math.max(0, exciter) - .05}, new double[]{xf + FLANGE_BEAM, base, zD + .05}));
                iBeam(xf, FLANGE_BEAM, base - beam, base, zN - Math.max(0, exciter) - .05, zD + .05);
                // The exciter's pedestal stands on two cross beams between them, in the cell row it stands in itself.
                double low = Math.max(base - beam, Math.floor(base));
                double back = Math.ceil(zN - .3);
                if (exciter > .1 && side > 0 && base - low > .02)
                    for (double zc : new double[]{zN - exciter + .2, back < zN - .1 ? back + .1 : zN - .2})
                        box(new double[]{x - at * r + FLANGE_BEAM, low, zc - .1}, new double[]{xf - FLANGE_BEAM, base - .004, zc + .1}, Material.STEELWORK, false);
            }
            if (base - beam - floor > .05)
                for (double zp : new double[]{zN + .1, (zN + zD) / 2, zD - .1})
                    box(new double[]{xf - POST / 2, floor, zp - POST / 2}, new double[]{xf + POST / 2, base - beam, zp + POST / 2}, Material.STEELWORK, true);
        }
    }

    /**
     * A totally enclosed fan-cooled motor (NEMA MG 1 / IEC 60034 frames; its diameter from its power, {@link #motorDiameter})
     * on frame {@code f}, its shaft along the frame's axis through its origin, of body radius {@code r} from {@code z0} (the
     * drive end) to {@code z1}, its fan cowl over the last 18 %; drawn to {@code detail}, its fins, spigots and nameplate
     * baked into its frame's sprite, its end shield's bolts and ribs into the shield's (tools/pump-sprites). Lying (the frame's axis
     * horizontal, along a box axis or not) it carries its terminal box on top and stands on its feet and a pedestal down to
     * {@code floor}, its shaft's end {@code shaft} round at the drive end; standing (the axis vertical: an agitator's or a
     * fan's drive on its gearbox) it sits on its mounting flange at {@code z0}, its fins all round and its terminal box on
     * the front (frame -z). A lying motor's terminal-box lid is plain.
     */
    void motor(Frame f, double r, double z0, double z1, double shaft, double floor, MotorDetail detail) {
        motor(f, r, z0, z1, shaft, floor, detail, null);
    }

    /** A {@link #motor(Frame, double, double, double, double, double, MotorDetail)} whose lying terminal box has the lid {@code terminalCover}, or a plain lid where null. */
    void motor(Frame f, double r, double z0, double z1, double shaft, double floor, MotorDetail detail, @Nullable Material terminalCover) {
        double fin = detail == MotorDetail.PLAIN ? .03 : .025 + .06 * r;
        motor(f, r, fin, z0, z1 - .18 * (z1 - z0), z1, sides(2 * r), shaft, floor, detail, terminalCover);
    }

    /**
     * A {@link #motor(Frame, double, double, double, double, double, MotorDetail)} with its axial fins {@code fin} high,
     * its fan cowl from {@code cowl} to {@code z1} and {@code n} sides (a pump's motor, proportioned to its pump).
     */
    private void motor(Frame f, double r, double fin, double z0, double cowl, double z1, int n, double shaft, double floor, MotorDetail detail,
                       @Nullable Material terminalCover) {
        double[] o = f.origin().clone(), ax = f.axis(), ref = f.ref(), side = f.side();
        boolean standing = Math.abs(ax[1]) > .5, full = detail == MotorDetail.FULL;
        // The motor's top (up, or the front when standing) and its right across it.
        double[] top = standing ? new double[]{0, 0, -1} : new double[]{0, 1, 0}, across = cross(top, ax);
        double rc = r + fin, rb = detail == MotorDetail.PLAIN ? r : r + .5 * fin, body = standing ? z0 + .04 : z0;
        if (standing) mesh.cylinder(f, rc + .03, z0, body, n, Material.MOTOR_PLAIN);
        // The finned frame: its fins, end spigots and nameplate baked into its sprite (tools/pump-sprites), stretched once
        // round and along it, at the fins' mean radius.
        mesh.band(f, rb, rb, body, cowl, n, Material.MOTOR_FRAME);
        if (!standing) {
            mesh.disc(f, rb, z0, n, -1, Material.MOTOR_SHIELD);
            if (full) mesh.cylinder(f, .35 * r, z0 - .04, z0, n, Material.MOTOR_PLAIN);
            if (shaft > 0) mesh.prism(f, shaft, z0 - .1, full ? z0 - .04 : z0, ShaftGeometry.SIDES, Material.SHAFT);
        }
        if (rc > rb) mesh.annulus(f, rb, rc, cowl, n, -1, Material.MOTOR_PLAIN);
        if (full) {
            mesh.frustum(f, rc, .92 * rc, cowl, z1, n, Material.MOTOR_PLAIN);
            mesh.annulus(f, .8 * rc, .92 * rc, z1, n, 1, Material.MOTOR_PLAIN);
            grilledFan(f, .8 * rc, z1, Math.max(.06, Math.min(.15, .6 * (z1 - cowl))), n, PUMP_SPEED);
        } else if (detail == MotorDetail.FINNED) {
            mesh.prism(f, rc, cowl, z1, n, Material.MOTOR_PLAIN);
            mesh.annulus(f, 0, rc, z1, n, 1, Material.GUARD);
        } else {
            mesh.frustum(f, rc, .9 * r, cowl, z1, n, Material.MOTOR_PLAIN);
            mesh.annulus(f, 0, .9 * r, z1, n, 1, Material.MOTOR_PLAIN);
        }
        double terminal = z0 + .3 * (z1 - z0), lo = Math.min(o[1] + ax[1] * z0, o[1] + ax[1] * z1), hi = Math.max(o[1] + ax[1] * z0, o[1] + ax[1] * z1);
        if (standing) {
            // The terminal box on the front, the solid round the body and its flange.
            double t0 = o[1] + ax[1] * terminal, t1 = o[1] + ax[1] * (terminal + .55 * r);
            box(new double[]{o[0] - .35 * r, Math.min(t0, t1), o[2] - r - .45 * r}, new double[]{o[0] + .35 * r, Math.max(t0, t1), o[2] - r + .02}, Material.MOTOR_PLAIN, false);
            solids.add(Solid.rod(o, 1, lo, hi, rc + .03, 0));
            round(o, 1, lo, hi, rc);
            return;
        }
        double y = o[1];
        motorBox(f, across, terminal, terminal + .55 * r, y + r - .02, y + 1.45 * r, -.35 * r, .35 * r,
                Material.MOTOR_PLAIN, false, terminalCover);
        double tc = terminal + .275 * r;
        terminalBox = new double[]{o[0] + tc * ax[0], y + 1.215 * r, o[2] + tc * ax[2]};
        if (full) {
            double[] conduit = {o[0] + (terminal + .27 * r) * ax[0], y + 1.2 * r, o[2] + (terminal + .27 * r) * ax[2]};
            // A motor unit's terminal box is fed from its service case ({@link EquipmentServices}); a driver's has its own entry.
            if(shape.kind()!=EquipmentShape.Kind.MOTOR)mesh.cylinder(new Frame(conduit, across, top), .06 * r + .01, .35 * r, .35 * r + .05, 8, Material.MOTOR_PLAIN);
            for (double z : new double[]{z0 + .12 * (z1 - z0), cowl - .1 * (z1 - z0)})
                mesh.ring(new Frame(new double[]{o[0], y + rc + .02 + .02 * r, o[2]}, ax, ref), .02 + .02 * r, .04 + .03 * r, z - .01, z + .01, 8, 3, Material.MOTOR_PLAIN);
            for (int s = -1; s <= 1; s += 2)
                for (double z : new double[]{z0 + .08, cowl - .25}) {
                    double w0 = Math.min(s * .5 * r, s * .9 * r), w1 = Math.max(s * .5 * r, s * .9 * r), sole = y - r - .02;
                    motorBox(f, across, z, z + .17, sole, y - .55 * r, w0, w1, Material.MOTOR_PLAIN, false);
                    // The foot's sole, a hold-down bolt before and behind it.
                    motorBox(f, across, z - .05, z + .22, sole, sole + .02, w0, w1, Material.MOTOR_PLAIN, false);
                    for (double zb : new double[]{z - .025, z + .195})
                        mesh.flangeNut(new Frame(plus(new double[]{o[0] + zb * ax[0], sole + .02, o[2] + zb * ax[2]}, scale(across, s * .7 * r)), top, ax), .019, 0, .018, 6, Material.BOLT);
                }
        }
        double feet = full ? y - r - .02 : y - .6 * r, half = full ? .95 * r : .85 * r, inset = full ? .02 : .05;
        if (feet > floor + .01) motorBox(f, across, z0 + inset, cowl - inset, floor, feet, -half, half, Material.STEELWORK, true);
        int i = Math.abs(ax[0]) == 1 ? 0 : Math.abs(ax[2]) == 1 ? 2 : -1;
        if (i < 0) {
            // A motor lying off the box axes collides as the box round its body, cowl and terminal box.
            double[] min = {Double.MAX_VALUE, y - rc, Double.MAX_VALUE}, max = {-Double.MAX_VALUE, y + 1.45 * r, -Double.MAX_VALUE};
            for (double z : new double[]{z0, z1})
                for (double w : new double[]{-rc, rc})
                    for (int k = 0; k < 3; k += 2) {
                        double c = o[k] + z * ax[k] + w * across[k];
                        min[k] = Math.min(min[k], c);
                        max[k] = Math.max(max[k], c);
                    }
            solids.add(Solid.box(min, max));
            return;
        }
        double a0 = o[i] + ax[i] * z0, a1 = o[i] + ax[i] * z1;
        solids.add(Solid.rod(o, i, Math.min(a0, a1), Math.max(a0, a1), rc, 0));
        round(o, i, Math.min(a0, a1), Math.max(a0, a1), r);
    }

    /**
     * A box on a lying motor's frame {@code f}: {@code a0} to {@code a1} along its axis, heights {@code y0} to {@code y1},
     * {@code w0} to {@code w1} along {@code across}; drawn as an axis-aligned box where the frame lies along a box axis,
     * else turned with it; {@code solid}: the box round it collides.
     */
    private void motorBox(Frame f, double[] across, double a0, double a1, double y0, double y1, double w0, double w1, Material material, boolean solid) {
        motorBox(f, across, a0, a1, y0, y1, w0, w1, material, solid, null);
    }

    private void motorBox(Frame f, double[] across, double a0, double a1, double y0, double y1, double w0, double w1,
                          Material material, boolean solid, @Nullable Material lid) {
        double[] o = f.origin(), ax = f.axis();
        double[] p = {o[0] + a0 * ax[0] + w0 * across[0], y0, o[2] + a0 * ax[2] + w0 * across[2]}, q = {o[0] + a1 * ax[0] + w1 * across[0], y1, o[2] + a1 * ax[2] + w1 * across[2]};
        if (Math.abs(ax[0]) == 1 || Math.abs(ax[2]) == 1) {
            double[] lo = {Math.min(p[0], q[0]), y0, Math.min(p[2], q[2])};
            double[] hi = {Math.max(p[0], q[0]), y1, Math.max(p[2], q[2])};
            mesh.box(lo, hi, ALL_FACES, material, lid == null ? -1 : 3, lid);
            if (solid) solids.add(Solid.box(lo.clone(), hi.clone()));
            return;
        }
        double am = (a0 + a1) / 2, wm = (w0 + w1) / 2;
        mesh.block(new double[]{o[0] + am * ax[0] + wm * across[0], (y0 + y1) / 2, o[2] + am * ax[2] + wm * across[2]}, scale(ax, (a1 - a0) / 2), new double[]{0, (y1 - y0) / 2, 0},
                scale(across, (w1 - w0) / 2), material);
        if (!solid) return;
        double[] min = {Double.MAX_VALUE, y0, Double.MAX_VALUE}, max = {-Double.MAX_VALUE, y1, -Double.MAX_VALUE};
        for (double a : new double[]{a0, a1})
            for (double w : new double[]{w0, w1})
                for (int k = 0; k < 3; k += 2) {
                    double c = o[k] + a * ax[k] + w * across[k];
                    min[k] = Math.min(min[k], c);
                    max[k] = Math.max(max[k], c);
                }
        solids.add(Solid.box(min, max));
    }

    /** A line of radius {@code r} through {@code points}, a tangent long-radius bend at each turn (a seal's flush tube); legs of no length are skipped. */
    void line(double r, Material material, double[]... points) {
        line(r, tubeSides(r), material, points);
    }

    /** A {@link #line(double, Material, double[]...)} of {@code sides} sides: a drawn line in any direction that does not collide. */
    void line(double r, int sides, Material material, double[]... points) {
        line(mesh.pipework(), r, sides, material, points);
    }

    void line(double r, Material material, @Nullable Role finish, double[]... points) {
        line(finish == null ? mesh.pipework() : mesh.pipework(finish), r, tubeSides(r), material, points);
    }

    private static void line(Mesh drawing, double r, int sides, Material material, double[]... points) {
        if (points.length > 2) {
            LineGeometry.tube(drawing, List.of(points), 2 * r, sides, material);
            return;
        }
        var along = sub(points[1], points[0]);
        double length = Math.sqrt(dot(along, along));
        if (length < 1e-6) return;
        var dir = unit(along);
        var ref = Math.abs(dir[1]) < .9 ? new double[]{0, 1, 0} : new double[]{1, 0, 0};
        drawing.prism(new Frame(points[0], dir, unit(cross(dir, ref))), r, 0, length, sides, material);
    }

    /** How far a {@link #tee}'s body draws in to the line at each end, m; less on a tube. */
    static final double TEE_END = .05;

    /** The outside radius of a tee's body on a line of outside radius {@code r}, m: thick enough that an equal branch meets it in a round saddle, not in a point. */
    static double teeBody(double r) {
        return 1.12 * r + Math.min(.01, .1 * r);
    }

    /** Half a {@link #tee}'s length, m, on a line of outside radius {@code r} with a branch of outside radius {@code rb}. */
    static double teeHalf(double r, double rb) {
        return rb + Math.min(.06, .8 * rb) + Math.min(TEE_END, .6 * r);
    }

    /**
     * A forged tee (ASME B16.9) on a line along {@code f}, its branch of outside radius {@code rb} at {@code at}: a body
     * thicker than the run ({@link #teeBody}) with bevelled ends of the outside radii {@code r0} (behind) and {@code r1}
     * (ahead). The caller draws the run and the branch into it. Returns its half length, the ends included; it does not collide.
     */
    static double tee(Mesh pipework, Frame f, double at, double r0, double r1, double rb, Material material) {
        double r = Math.max(Math.max(r0, r1), rb), body = teeBody(r), whole = teeHalf(r, rb), half = whole - Math.min(TEE_END, .6 * r);
        int n = PipeSizes.sides(2 * body);
        pipework.frustum(f, r0, body, at - whole, at - half, n, material);
        pipework.prism(f, body, at - half, at + half, n, material);
        pipework.frustum(f, body, r1, at + half, at + whole, n, material);
        return whole;
    }

    /** A {@link #tee(Mesh, Frame, double, double, double, double, Material)} of a straight line of outside radius {@code r} along frame axis {@code axis} through {@code at}. */
    void tee(double[] at, int axis, double r, double rb, Material material) {
        tee(mesh.pipework(), Frame.of(at, axis, 1), 0, r, r, rb, material);
    }

    /** Draws a fitted tube with tangent bends and the equipment line's existing material. */
    void roundedTube(double r, int sides, Material material, double[]... points) {
        LineGeometry.tube(mesh.pipework(), List.of(points), 2 * r, sides, material);
    }

    /** A fixed pipe with tangent bends and the usual conservative collision rods. */
    void roundedPipe(double r, Material material, Role finish, double[]... points) {
        LineGeometry.tube(mesh.pipework(finish), List.of(points), 2 * r, PipeSizes.sides(2 * r), material);
        var path = legs(points);
        for (int k = 0; k + 1 < path.length; k++) {
            var axis = unit(sub(path[k + 1], path[k]));
            int mainAxis = Math.abs(axis[0]) > .5 ? 0 : Math.abs(axis[1]) > .5 ? 1 : 2;
            pipeLegSolid(r, path[k], path[k + 1], mainAxis, k > 0, k + 2 < path.length);
        }
    }

    /** Collision for a fixed drawn line with straight spans and round corners. */
    void pipeSolid(double radius, double[]... points) {
        double solidRadius = Math.max(radius, MIN_TUBE_COLLISION_RADIUS);
        for (int k = 0; k + 1 < points.length; k++) {
            var delta = sub(points[k + 1], points[k]);
            if (dot(delta, delta) < 1e-12) continue;
            solids.add(Solid.tube(points[k], points[k + 1], solidRadius));
            if (k > 0) {
                var corner = points[k];
                double r = 1.05 * solidRadius;
                solids.add(Solid.rod(corner, 1, corner[1], corner[1], r, r, r));
            }
        }
    }

    /** A horizontal U-shaped header with two solid tangent elbows and open ends. */
    void sweptHeader(double radius, Material material, @Nullable Role finish, double[] start, double[] firstCorner,
                     double[] secondCorner, double[] end) {
        Mesh drawing = finish == null ? mesh.pipework() : mesh.pipework(finish);
        // The two end legs have only one elbow each, so the bend can use nearly the whole leg.
        // Keep the centreline radius larger than the tube radius so the inside of the bend stays smooth.
        double bend = radius + .05;
        int sides = 12;
        double[][] points = {start, firstCorner, secondCorner, end};
        double[] cut = {0, bend, bend, 0};
        double[] up = {0, 1, 0};
        for (int k = 0; k + 1 < points.length; k++) {
            var along = sub(points[k + 1], points[k]);
            double length = Math.sqrt(dot(along, along));
            var direction = scale(along, 1 / length);
            drawing.prism(new Frame(points[k], direction, up), radius, cut[k], length - cut[k + 1], sides, material);
            int axis = Math.abs(direction[0]) > .5 ? 0 : 2;
            double from = points[k][axis] + direction[axis] * cut[k];
            double to = points[k + 1][axis] - direction[axis] * cut[k + 1];
            solids.add(Solid.rod(points[k], axis, Math.min(from, to), Math.max(from, to), radius, 0));
        }
        for (int k = 1; k + 1 < points.length; k++) {
            var incoming = unit(sub(points[k], points[k - 1]));
            var outgoing = unit(sub(points[k + 1], points[k]));
            var centre = plus(points[k], plus(scale(incoming, -bend), scale(outgoing, bend)));
            var frame = new Frame(centre, cross(incoming, outgoing), neg(outgoing));
            drawing.torus(frame, bend, radius, 0, Math.PI / 2, 4, sides, material);
            solids.add(Solid.sweptElbow(frame, bend, radius));
        }
    }

    /** A {@link #pipe(double, int, Material, boolean, double[]...)} with a pipe's facets ({@link PipeSizes#sides}). */
    void pipe(double r, Material material, boolean solid, double[]... points) {
        pipe(r, PipeSizes.sides(2 * r), material, solid, points);
    }

    void pipe(double r, Material material, boolean solid, Role finish, double[]... points) {
        pipe(mesh.pipework(finish), r, PipeSizes.sides(2 * r), material, solid, false, points);
    }

    /**
     * A pipe of radius {@code r} and {@code sides} facets through {@code points}, its legs along the frame's axes with
     * square turns: its legs ({@link #prism(Frame, double, double, double, int, Material)}) and at each turn a long-radius
     * elbow (ASME B16.9: a bend radius of 1.5 nominal sizes, here one outside diameter and 0.15 m at least, half the
     * shorter leg at most), mitred ({@link Mesh#bend}: three turns over 0.2 m, two under), each leg running on to the
     * elbow's first mitre. A leg under 1 cm has no room for an elbow beside it and is left out, as is a point the pipe
     * runs straight through ({@link #legs}). Its legs collide as drawn where {@code solid}, each overlapping the turns at
     * its ends by r (a hose inside a derrick, a moving part, does not collide).
     */
    void pipe(double r, int sides, Material material, boolean solid, double[]... points) {
        pipe(mesh.pipework(), r, sides, material, solid, false, points);
    }

    /** A burner header with open branches and tangent elbows. The eight-sided straight and bend end rings coincide. */
    void fuelPipe(double radius, double[]... points) {
        smoothPipe(radius, 8, points);
    }

    /** A visual pipe run with tangent elbows and matching straight and bend end rings. */
    void smoothPipe(double radius, int sides, double[]... points) {
        pipe(mesh.pipework(), radius, sides, Material.PIPE, false, true, points);
    }

    void smoothSolidPipe(double radius, int sides, double[]... points) {
        pipe(mesh.pipework(), radius, sides, Material.PIPE, true, true, points);
    }

    private void pipe(Mesh drawing, double r, int sides, Material material, boolean solid, boolean smoothElbows, double[]... points) {
        var p = legs(points);
        double od = 2 * r, bend = Math.max(.15, od);
        int m = p.length, segments = od > .2 ? 3 : 2;
        double tan = DeterministicMath.sin(Math.PI / 4 / segments) / DeterministicMath.cos(Math.PI / 4 / segments);
        double[] cut = new double[m], reach = new double[m];
        for (int k = 1; k + 1 < m; k++) {
            cut[k] = Math.min(bend, .5 * Math.min(Math.sqrt(dot(sub(p[k], p[k - 1]), sub(p[k], p[k - 1]))), Math.sqrt(dot(sub(p[k + 1], p[k]), sub(p[k + 1], p[k])))));
            if (!smoothElbows) reach[k] = (cut[k] + r) * tan;
        }
        for (int k = 0; k + 1 < m; k++) {
            double[] a = p[k], b = p[k + 1], along = sub(b, a);
            double length = Math.sqrt(dot(along, along));
            var dir = scale(along, 1 / length);
            int axis = Math.abs(dir[0]) > .5 ? 0 : Math.abs(dir[1]) > .5 ? 1 : 2;
            var ref = new double[3];
            ref[(axis + 1) % 3] = 1;
            var frame = new Frame(a, dir, ref);
            prism(drawing, frame, r, cut[k] - reach[k], length - cut[k + 1] + reach[k + 1], sides, material);
            if (!solid) continue;
            if (smoothElbows) {
                if (length - cut[k + 1] > cut[k] + 1e-9)
                    pipeSolid(r, frame.along(cut[k]), frame.along(length - cut[k + 1]));
                continue;
            }
            pipeLegSolid(r, a, b, axis, k > 0, k + 2 < m);
        }
        for (int k = 1; k + 1 < m; k++) {
            var d0 = unit(sub(p[k], p[k - 1]));
            var d1 = unit(sub(p[k + 1], p[k]));
            var frame = new Frame(plus(p[k], plus(scale(d0, -cut[k]), scale(d1, cut[k]))), cross(d0, d1), neg(d1));
            if (smoothElbows) {
                drawing.torus(frame, cut[k], r, 0, Math.PI / 2, 3, sides, material);
                if (solid) solids.add(Solid.sweptElbow(frame, cut[k], Math.max(r, MIN_TUBE_COLLISION_RADIUS)));
            } else drawing.bend(frame, cut[k], r, 0, Math.PI / 2, segments, sides, false, material);
        }
    }

    private void pipeLegSolid(double drawn, double[] start, double[] end, int axis, boolean lapStart, boolean lapEnd) {
        double radius = Math.max(drawn, MIN_TUBE_COLLISION_RADIUS);
        var origin = start.clone();
        origin[axis] = 0;
        double sign = Math.signum(end[axis] - start[axis]);
        double from = start[axis] - (lapStart ? sign * radius : 0);
        double to = end[axis] + (lapEnd ? sign * radius : 0);
        solids.add(Solid.rod(origin, axis, Math.min(from, to), Math.max(from, to), radius, 0));
    }

    /**
     * A pipe's points less those 1 cm or less from the last one kept (the run's end stays where it is) and those it runs
     * straight through: every leg left has room for an elbow at each of its ends.
     */
    private static double[][] legs(double[]... points) {
        var out = new ArrayList<double[]>();
        for (int k = 0; k < points.length; k++) {
            var q = points[k];
            if (!out.isEmpty() && Math.sqrt(dot(sub(q, out.getLast()), sub(q, out.getLast()))) <= .01) {
                if (k + 1 == points.length && out.size() > 1) out.set(out.size() - 1, q);
                continue;
            }
            if (out.size() > 1 && dot(unit(sub(out.getLast(), out.get(out.size() - 2))), unit(sub(q, out.getLast()))) > 1 - 1e-6) out.removeLast();
            out.add(q);
        }
        return out.toArray(double[][]::new);
    }

    /**
     * A 90° elbow of bend radius {@code bend} and radius {@code r} from {@code start}, heading {@code d0} there and
     * {@code d1} at its end (unit vectors at right angles), turning {@code segments} times ({@link Mesh#bend}), its ends
     * square to d0 and d1: returns its end.
     */
    double[] elbow(double[] start, double[] d0, double[] d1, double bend, double r, int n, int segments, Material material) {
        return elbow(mesh.pipework(), start, d0, d1, bend, r, n, segments, material);
    }

    /** The same elbow drawn into {@code pipework}, whose finish it takes ({@link Mesh#pipework(Role)}). */
    static double[] elbow(Mesh pipework, double[] start, double[] d0, double[] d1, double bend, double r, int n, int segments, Material material) {
        var centre = plus(start, scale(d1, bend));
        pipework.bend(new Frame(centre, cross(d0, d1), neg(d1)), bend, r, 0, Math.PI / 2, segments, n, true, material);
        return plus(centre, scale(d0, bend));
    }

    /**
     * A prism along a frame axis parallel to a box axis ({@link Mesh#prism}), cut once where its texture's tiles along it
     * meet a whole multiple of the material's period: a prism's tiles start at its own end, so a long body starting off a
     * cell face is cut once more in every cell it crosses; from the cut on its tiles fall on cell faces.
     */
    void prism(Frame f, double r, double z0, double z1, int n, Material material) {
        prism(mesh, f, r, z0, z1, n, material);
    }

    private static void prism(Mesh drawing, Frame f, double r, double z0, double z1, int n, Material material) {
        double[] axis = f.axis(), o = f.origin();
        int a = Math.abs(axis[0]) > .5 ? 0 : Math.abs(axis[1]) > .5 ? 1 : 2;
        double s = axis[a], period = material.period(), lo = Math.min(z0, z1), hi = Math.max(z0, z1), w = o[a] + lo * s;
        double aligned = s > 0 ? Math.ceil(w / period - 1e-9) * period : Math.floor(w / period + 1e-9) * period, cut = (aligned - o[a]) * s;
        if (hi - lo > period && cut > lo + 1e-6 && cut < hi - 1e-6) {
            drawing.prism(f, r, lo, cut, n, material);
            drawing.prism(f, r, cut, hi, n, material);
        } else drawing.prism(f, r, lo, hi, n, material);
    }

    /** A prism along z from {@code z0} to {@code z1} whose section is the convex polygon {@code outline} of (x, y) points, both ends drawn. */
    void extrude(List<double[]> outline, double z0, double z1, Material material) {
        extrude(outline,z0,z1,material,3);
    }

    /** Extrusion with optional end caps (1 front, 2 back); adjoining covers can own the end faces instead. */
    private void extrude(List<double[]> outline, double z0, double z1, Material material, int caps) {
        int m = outline.size();
        double cx = 0, cy = 0;
        for (var p : outline) {
            cx += p[0] / m;
            cy += p[1] / m;
        }
        var front = new ArrayList<double[]>();
        var back = new ArrayList<double[]>();
        for (int i = 0; i < m; i++) {
            double[] p = outline.get(i), q = outline.get((i + 1) % m);
            mesh.add(List.of(new double[]{p[0], p[1], z0}, new double[]{q[0], q[1], z0}, new double[]{q[0], q[1], z1}, new double[]{p[0], p[1], z1}),
                    new double[]{cx, cy, (z0 + z1) / 2}, FLAT, material, null, null);
            front.add(new double[]{p[0], p[1], z0});
            back.add(new double[]{p[0], p[1], z1});
        }
        if((caps&1)!=0)mesh.flat(front, new double[]{0, 0, -1}, material);
        if((caps&2)!=0)mesh.flat(back, new double[]{0, 0, 1}, material);
    }

    /**
     * A shaft of radius {@code shaft} along frame {@code f} (its axis along z) over {@code spans} ({z0, z1} each), seen in
     * a pump's bracket windows, with a seal's drive collar and its four set screws centred at each of {@code collars}: a
     * moving part (owner answer 2026-10-18: the shaft and the motor's fan turn). Its six-sided section and the collars'
     * screws show the rotation; the client applies the shaft train's operating speed.
     */
    void shaft(Frame f, double shaft, double[][] spans, double... collars) {
        mesh.part(motions.size());
        for (var s : spans) mesh.prism(f, shaft, s[0], s[1], ShaftGeometry.SIDES, Material.SHAFT);
        double rc = 1.7 * shaft + .01, w = .02 + shaft / 2;
        for (double zc : collars) {
            mesh.cylinder(f, rc, zc - w / 2, zc + w / 2, 12, Material.FLANGE);
            for (int k = 0; k < 4; k++) {
                var at = f.at(k * Math.PI / 2, rc + .008, zc);
                box(new double[]{at[0] - .012, at[1] - .012, at[2] - .012}, new double[]{at[0] + .012, at[1] + .012, at[2] + .012}, Material.BOLT, false);
            }
        }
        mesh.part(-1);
        motions.add(Motion.turning(f.along((spans[0][0] + spans[spans.length - 1][1]) / 2), f.axis(), PUMP_SPEED, 0));
    }

    /** The width of a {@link #shaft}'s seal collar, m. */
    static double collar(double shaft) {
        return .02 + shaft / 2;
    }

    // ---- Shafts and couplings (batch 2026-11-03-rotating-machinery, W4; plan section 5.3) ---------------------------

    /** A shaft's allowable shear stress for its drawn size, Pa (a plain steel shaft's 40 MPa, plan 5.3). */
    static final double SHAFT_SHEAR = 40e6;
    /**
     * A shaft's drawn diameter, px, before its train has drawn it (a placed shaft block, a train with no driver or at rest):
     * the shaft block's default size, which the block and the engine's trains read from here (codebase review M-15).
     */
    public static final int SHAFT_DEFAULT_SIZE = 4;

    /** Rated torque, N·m, of {@code kw} at {@code rpm}. */
    public static double torque(double kw, double rpm) {
        return 1000 * kw / (2 * Math.PI * Math.max(rpm, 1) / 60);
    }

    /**
     * A shaft's drawn diameter in pixels (1/16 m) for torque {@code t}, N·m: three times the torque diameter
     * {@code (16 T / (π 40 MPa))^⅓}, so it shows, rounded to whole pixels, 2 to 8 (plan 5.3: a 24 kW pump train 2 px, a
     * 1 MW motor at 1500 rpm 4 px, the Create side of a 1 MW gearbox 8 px). The shaft block (W3) draws the same.
     */
    public static int shaftPixels(double t) {
        double d = DeterministicMath.cbrt(16 * Math.max(t, 0) / (Math.PI * SHAFT_SHEAR));
        return (int) Math.max(2, Math.min(8, Math.round(3 * d * 16)));
    }

    /**
     * The torque, N·m, a shaft drawn {@code pixels} across carries ({@link #shaftPixels} back): the torque diameter a third of
     * the drawn one, {@code T = π 40 MPa (px/48 m)³ / 16}, so {@code shaftPixels(drawnTorque(px)) == px}.
     */
    public static double drawnTorque(int pixels) {
        double d = pixels / 48.0;
        return Math.PI * SHAFT_SHEAR * d * d * d / 16;
    }

    /** A shaft's drawn radius, m, for {@code kw} at {@code rpm}. */
    static double shaftRadius(double kw, double rpm) {
        return shaftPixels(torque(kw, rpm)) / 32.0;
    }

    /**
     * A turning part's shown speed, rev/s, for a real {@code rpm}: {@code min(real, 120 rpm)} (real speeds alias at frame
     * rates; plan 5.3), on whole turns in {@link #MOTION_PERIOD}, at least one turn in it.
     */
    static double shown(double rpm) {
        double turns = MOTION_PERIOD / 20.0;
        return Math.max(1, Math.round(Math.min(rpm, 120) / 60 * turns)) / turns;
    }

    /** The half coupling's outside radius around a shaft of radius {@code rs}, m. */
    static double couplingHubRadius(double rs) {
        return Math.max(rs + .04, 2.2 * rs);
    }

    /**
     * A machine's shaft end along frame z (batch 2026-11-03-rotating-machinery, W4): its shaft of radius {@code rs} at
     * (x, y) from {@code from} (where it leaves its bearing) to the coupling face {@code face} (a block face, the shaft
     * leaving towards {@code sign}), a half coupling's hub turning on it at the face, both a moving part at
     * {@code speed} rev/s; an API 686 guard over them standing on {@code floor} ({@link #guard}), its end plate just short
     * of the face, the hub inside it. The shaft block that joins the next machine stands beyond the face
     * ({@link EquipmentShape.ShaftEnd#shaftBlock}).
     */
    void coupling(double x, double y, double from, double face, int sign, double rs, double floor, double speed, EquipmentShape.ShaftEnd.Role role) {
        var f = Frame.of(new double[]{x, y, 0}, 2, 1);
        double hub = couplingHubRadius(rs), width = .06 + rs, s0 = Math.min(from, face), s1 = Math.max(from, face);
        double g = hub + .05, g0 = sign > 0 ? s0 + .02 : face + .01, g1 = sign > 0 ? face - .01 : s1 - .02;
        boolean guarded = g1 - g0 > .05 && y - floor > g;
        // Under a guard the hub stops 0.02 m short of the face, inside the guard's end plate.
        double inset = guarded ? .02 : 0, h0 = sign > 0 ? face - width - inset : face + inset, h1 = sign > 0 ? face - inset : face + width + inset;
        mesh.part(motions.size());
        mesh.prism(f, rs, s0, s1, ShaftGeometry.SIDES, Material.SHAFT);
        mesh.disc(f, rs, face, ShaftGeometry.SIDES, sign, Material.SHAFT);
        mesh.cylinder(f, hub, h0, h1, 12, Material.SHAFT);
        // The hub's bolts show it turning.
        double ring = .75 * hub, zb = sign > 0 ? h0 - .015 : h1 + .015;
        for (int k = 0; k < 4; k++) {
            var at = f.at(k * Math.PI / 2 + Math.PI / 4, ring, zb);
            box(new double[]{at[0] - .015, at[1] - .015, at[2] - .015}, new double[]{at[0] + .015, at[1] + .015, at[2] + .015}, Material.BOLT, false);
        }
        mesh.part(-1);
        motions.add(Motion.turning(new double[]{x, y, (h0 + h1) / 2}, new double[]{0, 0, 1}, speed, 0));
        if (guarded) {
            guard(x, y, floor, g, g0, g1, rs);
            // The coupling guard carries the machine's automatic start-up sign (S-A).
            hazard(new double[]{x - g, floor, g0}, new double[]{x + g, y + g, g1}, true);
            solids.add(Solid.box(new double[]{x - g, floor, g0}, new double[]{x + g, y + g, g1}));
        } else solids.add(Solid.rod(new double[]{x, y, 0}, 2, Math.min(h0, h1), Math.max(h0, h1), hub, 0));
        shaftEnds.add(new EquipmentShape.ShaftEnd(role, new double[]{x, y, face}, 2, sign, rs));
    }

    /**
     * A length of the split flange on the casing's {@code side} (±x of {@code a}) from station {@code za} (the casing's
     * radius there {@code ra}) to {@code zb} ({@code rb}), {@code out} proud of the casing between heights y0 and y1: its
     * top, underside and outer face, and the end faces asked for (a cone's flange is a slanted hexahedron). The kit's: a
     * steam turbine's and a gas turbine's casings both carry it.
     */
    static void flangeLedge(Mesh m, double a, int side, double za, double ra, double zb, double rb, double y0, double y1,
                            double out, boolean startCap, boolean endCap, Material casing) {
        double[][] in = {{a + side * (ra - .03), za}, {a + side * (rb - .03), zb}}, ex = {{a + side * (ra + out), za}, {a + side * (rb + out), zb}};
        for (double y : new double[]{y0, y1})
            m.flat(List.of(new double[]{in[0][0], y, za}, new double[]{ex[0][0], y, za}, new double[]{ex[1][0], y, zb}, new double[]{in[1][0], y, zb}),
                    new double[]{0, y == y1 ? 1 : -1, 0}, casing);
        m.flat(List.of(new double[]{ex[0][0], y0, za}, new double[]{ex[1][0], y0, zb}, new double[]{ex[1][0], y1, zb}, new double[]{ex[0][0], y1, za}), new double[]{side, 0, 0},
                casing);
        if (startCap)
            m.flat(List.of(new double[]{in[0][0], y0, za}, new double[]{ex[0][0], y0, za}, new double[]{ex[0][0], y1, za}, new double[]{in[0][0], y1, za}), new double[]{0, 0, -1},
                    casing);
        if (endCap)
            m.flat(List.of(new double[]{in[1][0], y0, zb}, new double[]{ex[1][0], y0, zb}, new double[]{ex[1][0], y1, zb}, new double[]{in[1][0], y1, zb}), new double[]{0, 0, 1},
                    casing);
    }
    /**
     * A prime mover's load shaft along z at (x, y) from {@code z0} to {@code z1} (batch 2026-11-10-prime-movers): a spool
     * of radius {@code rs} with a bolted flange at each end and a disc pack in its middle, one moving part turning at
     * {@code speed} rev/s, in an open guard of bars on {@code floor} so it shows turning.
     */
    void loadShaft(double x, double y, double z0, double z1, double rs, double floor, double speed, boolean hood) {
        var f = Frame.of(new double[]{x, y, 0}, 2, 1);
        double rf = Math.max(rs + .05, 2.4 * rs), t = Math.max(.03, .5 * rs), zm = (z0 + z1) / 2;
        mesh.part(motions.size());
        mesh.prism(f, rs, z0, z1, ShaftGeometry.SIDES, Material.SHAFT);
        for (double[] flange : new double[][]{{z0, z0 + t}, {z1 - t, z1}, {zm - t, zm + t}}) {
            mesh.cylinder(f, rf, flange[0], flange[1], 12, Material.SHAFT);
            for (int k = 0; k < 6; k++)
                for (double zb : new double[]{flange[0] - .012, flange[1] + .012}) {
                    var at = f.at(k * Math.PI / 3, .78 * rf, zb);
                    box(new double[]{at[0] - .014, at[1] - .014, at[2] - .012}, new double[]{at[0] + .014, at[1] + .014, at[2] + .012}, Material.BOLT, false);
                }
        }
        mesh.part(-1);
        motions.add(Motion.turning(new double[]{x, y, zm}, new double[]{0, 0, 1}, speed, 0));
        double g = rf + .08, bar = .025;
        if (hood) shaftGuard(f, floor, g, z0, z1);
        else {
            // Two open end frames, with longitudinal bars between them.
            for (double z : new double[]{z0 + bar, z1 - bar})
                for (int side : new int[]{-1, 1})
                    box(new double[]{x + side * g - bar, floor, z - bar}, new double[]{x + side * g + bar, y + g, z + bar}, Material.GUARD, false);
            for (double z : new double[]{z0 + bar, z1 - bar})
                box(new double[]{x - g - bar, y + g - bar, z - bar}, new double[]{x + g + bar, y + g + bar, z + bar}, Material.GUARD, false);
            for (double[] p : new double[][]{{-g, y + g}, {g, y + g}, {-g, y}, {g, y}, {0, y + g}})
                box(new double[]{x + p[0] - bar, p[1] - bar, z0}, new double[]{x + p[0] + bar, p[1] + bar, z1}, Material.GUARD, false);
        }
        solids.add(Solid.box(new double[]{x - g, floor, z0}, new double[]{x + g, y + g, z1}));
    }

    /** A formed crown, slotted side plates and feet keep the shaft visible from the side. */
    private void shaftGuard(Frame axis, double floor, double radius, double start, double end) {
        double x = axis.origin()[0], y = axis.origin()[1];
        double thickness = Math.min(.024, .15 * radius), bottom = y - .78 * radius;
        double openingBottom = y - .52 * radius, openingTop = y - .08 * radius;
        double lip = .035, span = end - start;
        var radial = new Mesh.Radial(axis.origin(), axis.axis());
        var inside = axis.along((start + end) / 2);
        for (int panel = 0; panel < 6; panel++) {
            double a = panel * Math.PI / 6, b = (panel + 1) * Math.PI / 6;
            mesh.add(List.of(axis.at(a, radius, start), axis.at(b, radius, start),
                             axis.at(b, radius, end), axis.at(a, radius, end)),
                    inside, radial, Material.BARE_STEELWORK, null, null);
            // The sheet's inner face and its two ends: the guard is open below and past the coupling.
            double bare = radius - thickness;
            mesh.flat(List.of(axis.at(a, bare, start), axis.at(b, bare, start), axis.at(b, bare, end), axis.at(a, bare, end)),
                    sub(inside, axis.at((a + b) / 2, bare, (start + end) / 2)), Material.BARE_STEELWORK);
            for (double z : new double[]{start, end})
                mesh.flat(List.of(axis.at(a, bare, z), axis.at(b, bare, z), axis.at(b, radius, z), axis.at(a, radius, z)),
                        scale(axis.axis(), z == start ? -1 : 1), Material.BARE_STEELWORK);
        }
        for (int side : new int[]{-1, 1}) {
            double edge = x + side * radius, inner = edge - side * thickness;
            double left = Math.min(edge, inner), right = Math.max(edge, inner);
            mesh.box(new double[]{left, bottom, start}, new double[]{right, openingBottom, end}, ALL_FACES, Material.BARE_STEELWORK);
            mesh.box(new double[]{left, openingTop, start}, new double[]{right, y, end}, ALL_FACES, Material.BARE_STEELWORK);
            for (int panel = 0; panel <= 4; panel++) {
                double z = start + panel * span / 4;
                mesh.box(new double[]{left, openingBottom, Math.max(start, z - lip)},
                        new double[]{right, openingTop, Math.min(end, z + lip)}, ALL_FACES, Material.BARE_STEELWORK);
            }
            double seat = edge - side * (.062 + .15 * radius);
            double footLeft = Math.min(edge, seat), footRight = Math.max(edge, seat);
            for (double z : new double[]{start + .10, end - .10}) {
                mesh.box(new double[]{footLeft, floor, z - .078},
                        new double[]{footRight, floor + BASE_PLATE, z + .078}, ALL_FACES & ~4, Material.BARE_STEELWORK);
                mesh.box(new double[]{footLeft, floor + BASE_PLATE, z - .05},
                        new double[]{footRight, bottom, z + .05}, ALL_FACES & ~4, Material.BARE_STEELWORK);
            }
        }
    }

    /**
     * An engine's torsional damper on its crankshaft's free end along z at (x, y) from {@code z0} to {@code z1}: a heavy
     * disc of radius {@code r}, its bolt circle and hub, one moving part turning at {@code speed} rev/s.
     */
    void damper(double x, double y, double z0, double z1, double r, double speed) {
        var f = Frame.of(new double[]{x, y, 0}, 2, 1);
        mesh.part(motions.size());
        // Bare machined steel: a moving part is unpainted, drawn without the cell's tint.
        mesh.cylinder(f, r, z0 + .02, z1, sides(2 * r), Material.SHAFT);
        mesh.hoop(f, r, r + .015, z0 + .02, z0 + .06, sides(2 * r), Material.SHAFT);
        mesh.cylinder(f, .3 * r, z0 - .03, z0 + .02, 10, Material.SHAFT);
        for (int k = 0; k < 8; k++) {
            var at = f.at(k * Math.PI / 4, .62 * r, z0 + .01);
            box(new double[]{at[0] - .02, at[1] - .02, at[2] - .02}, new double[]{at[0] + .02, at[1] + .02, at[2] + .02}, Material.BOLT, false);
        }
        mesh.part(-1);
        motions.add(Motion.turning(new double[]{x, y, (z0 + z1) / 2}, new double[]{0, 0, 1}, speed, 0));
        solids.add(Solid.rod(new double[]{x, y, 0}, 2, z0 - .03, z1, r + .015, 0));
    }

    /** A coupling guard's panel's length, m: a flank and the hood's length are cut into whole panels near this, its round is one. */
    static final double GUARD_PANEL = .9;

    /**
     * An API 686 coupling guard over a shaft along z at (x, y) from {@code z0} to {@code z1}, standing on {@code floor}: a
     * sheet-steel hood in safety yellow, half round at radius {@code g} over the coupling, its sides down to the base, of
     * framed expanded-metal panels ({@code COUPLING_GUARD}: one sprite a panel, the panels fitted to the hood's round and
     * length near {@link #GUARD_PANEL}); solid end plates from the sprite's plain band, each with a dark opening round the
     * shaft of radius {@code rs}, which passes through it.
     */
    void guard(double x, double y, double floor, double g, double z0, double z1, double rs) {
        var outline = new ArrayList<double[]>();
        outline.add(new double[]{x + g, floor});
        for (int k = 0; k <= 6; k++) outline.add(new double[]{x + g * DeterministicMath.cos(Math.PI * k / 6), y + g * DeterministicMath.sin(Math.PI * k / 6)});
        outline.add(new double[]{x - g, floor});
        // Panels: each side in whole panels, the round in one, along the hood in whole panels; no facet is cut but where
        // panels meet.
        double arc = 12 * g * DeterministicMath.sin(Math.PI / 12), pv = (z1 - z0) / Math.max(1, Math.rint((z1 - z0) / GUARD_PANEL)), run = 0;
        var along = new Uv(new double[]{x, y, z0}, new double[]{0, 0, 1}, 0, pv);
        var round = new Radial(new double[]{x, y, 0}, new double[]{0, 0, 1});
        var inside = new double[]{x, (floor + y) / 2, (z0 + z1) / 2};
        double opening = Math.min(g - .03, rs + Math.max(.02, .4 * rs));
        for (int i = 0; i + 1 < outline.size(); i++) {
            double[] p = outline.get(i), q = outline.get(i + 1);
            double length = Math.sqrt((q[0] - p[0]) * (q[0] - p[0]) + (q[1] - p[1]) * (q[1] - p[1]));
            boolean flank = i == 0 || i + 2 == outline.size();
            var around = new Uv(new double[]{p[0], p[1], z0}, new double[]{(q[0] - p[0]) / length, (q[1] - p[1]) / length, 0}, flank ? 0 : run,
                    flank ? length / Math.max(1, Math.rint(length / GUARD_PANEL)) : arc);
            mesh.add(List.of(new double[]{p[0], p[1], z0}, new double[]{q[0], q[1], z0}, new double[]{q[0], q[1], z1}, new double[]{p[0], p[1], z1}), inside,
                    flank ? FLAT : round, Material.COUPLING_GUARD, around, along);
            if (!flank) run += length;
        }
        // The end plates sample the plain band inside the sprite's frame, the same in every tile.
        var plainU = new Uv(new double[3], new double[]{1, 0, 0}, 500.5, 1000);
        var plainV = new Uv(new double[3], new double[]{0, 1, 0}, 960, 1000);
        for (double z : new double[]{z0, z1}) {
            var plate = new ArrayList<double[]>();
            for (var p : outline) plate.add(new double[]{p[0], p[1], z});
            mesh.add(plate, inside, FLAT, Material.COUPLING_GUARD, plainU, plainV);
            // The shaft's opening: a dark gap ring round the steel shaft passing through, just proud of the plate.
            int sign = z == z0 ? -1 : 1;
            mesh.disc(Frame.of(new double[]{x, y, 0}, 2, 1), opening, z + sign * .003, 8, sign, Material.OPENING);
        }
    }

    /**
     * A driver's base (batch 2026-11-03-rotating-machinery, W4) from {@code x0} to {@code x1} and {@code z0} to {@code z1}:
     * at grade a chamfered concrete plinth {@code plinth} high; raised, a concrete table on four columns, its deck {@code support}
     * metres up (so its shaft lines up with a machine on a deck). Returns the base's top.
     */
    double driverBase(double x0, double x1, double z0, double z1, double plinth, int support) {
        if (support == 0) {
            double chamfer = .04;
            extrude(List.of(new double[]{x0, 0}, new double[]{x1, 0}, new double[]{x1, plinth - chamfer}, new double[]{x1 - chamfer, plinth},
                    new double[]{x0 + chamfer, plinth}, new double[]{x0, plinth - chamfer}), z0, z1, Material.CONCRETE);
            solids.add(Solid.box(new double[]{x0, 0, z0}, new double[]{x1, plinth, z1}));
            return plinth;
        }
        double column = Math.min(.6, Math.max(.3, .25 * Math.min(x1 - x0, z1 - z0))), slab = Math.min(.6, Math.max(.3, support / 6.0));
        var posts = new ArrayList<double[]>();
        for (double px : new double[]{x0 + column / 2, x1 - column / 2})
            for (double pz : new double[]{z0 + column / 2, z1 - column / 2}) posts.add(new double[]{px, pz});
        concreteTable(x0, x1, z0, z1, support, slab, List.of(), column, posts);
        return support;
    }

    /**
     * A cooling fan behind a grille in a cowl's end along frame {@code f} at {@code face} (facing along the frame's axis,
     * radius {@code r}): a dark bore {@code depth} deep and its back, six pitched blades on a hub turning in it at
     * {@code speed} (a moving part; the motor's shaft drives it), and over them a grille of eight spokes, two rings and a
     * hub cap.
     */
    void grilledFan(Frame f, double r, double face, double depth, int n, double speed) {
        mesh.bore(f, r, face - depth, face, n, Material.OPENING);
        mesh.annulus(f, 0, r, face - depth, n, 1, Material.OPENING);
        // The rotor turns, so it is unpainted (a moving part draws without the cell's tint): bare steel behind the painted grille.
        fanRotorAndGrille(f, r, face, depth, n, speed, Material.SHAFT, Material.MOTOR_PLAIN, false);
    }

    /** A shrouded fan backed by the fin pack, with a front sheet cut to match the cowl at both detail levels. */
    void radiatorFan(Frame f, double r, double face, double depth, List<double[]> shroud) {
        int n = sides(2 * r);
        int sides = mesh.detail().sides(n);
        double panelStation = face - .1;
        var opening = new ArrayList<double[]>(sides);
        for (int i = 0; i < sides; i++) opening.add(f.at(2 * Math.PI * i / sides, r, panelStation));
        for (var panel : Mesh.subtract(shroud, opening, f.axis())) mesh.flat(panel, f.axis(), Material.MOTOR_PLAIN);
        mesh.prism(f, r + .05, panelStation, face, n, Material.BARE_STEELWORK);
        mesh.bore(f, r, face - depth, face, n, Material.BARE_STEELWORK);
        mesh.annulus(f, r, r + .05, face, n, 1, Material.BARE_STEELWORK);
        // This blade pitch exhausts air out of the radiator when the rotor turns clockwise viewed from the guard.
        fanRotorAndGrille(f, r, face, depth, n, -FAN_SPEED, Material.SHAFT, Material.BARE_STEELWORK, true);
    }

    /** An open axial-flow fan with a metal cowl, rather than a motor fan's closed backing plate. */
    void axialFan(Frame f, double r, double face, double depth, int n, double speed) {
        mesh.ring(f, r, r + .08, face - depth, face, n, 3, Material.AC_PLENUM);
        fanRotorAndGrille(f, r, face, depth, n, speed, Material.MOTOR, Material.MOTOR, false);
    }

    /** A cooling tower's fan low in its stack: a plain steel hub and five flat pitched plastic blades, one moving part, seen only from above. */
    void towerFan(Frame f, double r, double z, double speed) {
        double hub = .16 * r, chord = .2 * r, tip = .92 * r, rise = .06 * r;
        mesh.part(motions.size());
        mesh.cylinder(f, hub, z, z + .3, 8, Material.FLANGE);
        for (int k = 0; k < 5; k++) {
            double angle = 2 * Math.PI * k / 5;
            var across = cross(f.axis(), sub(f.at(angle, 1, 0), f.at(angle, 0, 0)));
            double[] root = f.at(angle, hub, z + .15), end = f.at(angle, tip, z + .15);
            var half = plus(scale(across, chord / 2), scale(f.axis(), rise));
            mesh.flat(List.of(plus(root, half), plus(end, half), sub(end, half), sub(root, half)), f.axis(), Material.TOWER_FAN);
        }
        mesh.part(-1);
        motions.add(Motion.turning(f.along(z + .15), f.axis(), speed, 0));
    }

    /** The turning hub and blades in {@code rotor} (unpainted: a moving part), the still grille in {@code material}. */
    private void fanRotorAndGrille(Frame f, double r, double face, double depth, int n, double speed, Material rotor,
                                   Material material, boolean drivenAuxiliary) {
        double hub = .2 * r, t = .01 + .01 * r, deep = face - depth + .01, shallow = face - 2 * t - .005, width = Math.min(.4 * r, 1.6 * (shallow - deep));
        mesh.part(motions.size());
        mesh.cylinder(f, hub, deep, shallow, 10, rotor);
        double pitch = Math.PI / 6;
        for (int k = 0; k < 6; k++) {
            double angle = k * Math.PI / 3;
            var radial = sub(f.at(angle, 1, 0), f.at(angle, 0, 0));
            var across = plus(scale(cross(f.axis(), radial), DeterministicMath.cos(pitch)), scale(f.axis(), DeterministicMath.sin(pitch)));
            mesh.block(f.at(angle, (hub + .92 * r) / 2, (deep + shallow) / 2), scale(radial, (.92 * r - hub) / 2), scale(across, width / 2), scale(cross(radial, across), .006),
                    rotor);
        }
        mesh.part(-1);
        // The pivot's cell owns the animated part. Keep it inside the hub, including on a sparse/open structure.
        motions.add(new Motion(f.along((deep + shallow) / 2), f.axis(), speed, 0, 0, 0, drivenAuxiliary));
        // Spokes sit behind the hoops, with their faces touching the hoops' backs instead of overlapping their fronts.
        for (int k = 0; k < 8; k++) mesh.bar(f.at(k * Math.PI / 4, .15 * r, face - 1.5 * t), f.at(k * Math.PI / 4, r, face - 1.5 * t), t, f.axis(), material);
        for (double ring : new double[]{.45 * r, .75 * r}) mesh.ring(f, ring - t / 2, ring + t / 2, face - t, face, n, 3, material);
        mesh.cylinder(f, .15 * r, face - t, face, 10, material);
    }

    /**
     * A process header of {@code od} through {@code points}, an elbow at each turn (long-radius where the leg has the room
     * past its flange), with a flange pair on the straight where it leaves the first and enters the last; it collides as drawn.
     */
    void header(double od, double[]... points) {
        header(od, null, points);
    }

    void header(double od, @Nullable Role finish, double[]... points) {
        double r = od / 2;
        var pipework = finish == null ? mesh.pipework() : mesh.pipework(finish);
        var swept = points.clone();
        for (int k = 0; k + 1 < points.length; k++) {
            double[] p = points[k], q = points[k + 1];
            int axis = p[0] != q[0] ? 0 : p[1] != q[1] ? 1 : 2;
            double[] origin = p.clone();
            origin[axis] = 0;
            solids.add(Solid.rod(origin, axis, Math.min(p[axis], q[axis]) - r, Math.max(p[axis], q[axis]) + r, r, 0));
        }
        for (int end = 0; end < 2; end++) {
            double[] p = end == 0 ? points[0] : points[points.length - 1], q = end == 0 ? points[1] : points[points.length - 2];
            var dir = unit(sub(q, p));
            var ref = Math.abs(dir[1]) < .9 ? new double[]{0, 1, 0} : new double[]{1, 0, 0};
            double at = Math.min(.35 + r, .45 * Math.sqrt(dot(sub(q, p), sub(q, p))));
            var f = new Frame(p, dir, unit(cross(dir, ref)));
            mesh.pipework().cylinder(f, r + .04 + .1 * r, at - .03, at + .03, sides(od), Material.FLANGE);
            // The flange holds a straight spool to the end; the elbow turns in what the leg has left behind it.
            pipework.prism(f, r, 0, at, tubeSides(r), Material.PIPE);
            swept[end == 0 ? 0 : points.length - 1] = f.along(at);
        }
        LineGeometry.tube(pipework, List.of(swept), od, tubeSides(r), Material.PIPE);
    }

    /**
     * A large motor from {@code z0} along z, its shaft at (x, y), its drive end at the back ({@code z0 + length}; batch
     * 2026-11-03-rotating-machinery: every machine's shaft end is at its back), {@code MACHINES_HEATERS_SURVEY.md}: a
     * fabricated octagonal stator frame {@code across} wide and {@code length} long with banded ends, round end shields and
     * the drive-end bearing; louvres on its sides ({@link Material#MOTOR_LOUVRE} panels 10 mm proud, their hidden back
     * left out); feet on a steel base frame on posts down to {@code floor}; a top-hat
     * air-to-air cooler with its fan cowl at the front; a casing-mounted entry on its right side for the service conduit.
     */
    void largeMotor(double x, double y, double z0, double across, double length, double floor) {
        largeMotor(x, y, z0, across, length, floor, 1);
    }

    /** A {@link #largeMotor(double, double, double, double, double, double)} with its terminal box on its {@code boxSide} (+1 +x, -1 -x). */
    void largeMotor(double x, double y, double z0, double across, double length, double floor, int boxSide) {
        double r = across / 2, z1 = z0 + length, corner = r * (Math.sqrt(2) - 1); // tan(pi/8): half a side of the octagon of apothem r
        var octagon = new ArrayList<double[]>();
        for (int k = 0; k < 8; k++) {
            double t = Math.PI / 4 * k, c = DeterministicMath.cos(t), s = DeterministicMath.sin(t), u = -s, v = c;
            octagon.add(new double[]{x + r * c - corner * u, y + r * s - corner * v});
        }
        // The enlarged end bands close the stator. Keep the frame open at those same planes to avoid duplicate caps.
        extrude(octagon, z0 + .1, z1 - .1, Material.MOTOR_PANEL,0);
        for (double zb : new double[]{z0 + .1, z1 - .22}) {
            var band = new ArrayList<double[]>();
            for (var p : octagon) band.add(new double[]{x + (p[0] - x) * (r + .04) / r, y + (p[1] - y) * (r + .04) / r});
            extrude(band, zb, zb + .12, Material.MOTOR_PLAIN);
        }
        var axis = Frame.of(new double[]{x, y, 0}, 2, 1);
        int n = sides(across);
        // The end shields, their ribs, bolts and bearing caps baked on their faces.
        mesh.prism(axis, .82 * r, z0 + .02, z0 + .1, n, Material.MOTOR_PLAIN);
        mesh.disc(axis, .82 * r, z0 + .02, n, -1, Material.MOTOR_SHIELD);
        mesh.prism(axis, .82 * r, z1 - .1, z1 - .02, n, Material.MOTOR_PLAIN);
        mesh.disc(axis, .82 * r, z1 - .02, n, 1, Material.MOTOR_SHIELD);
        mesh.cylinder(axis, .22 * r + .06, z1 - .02, z1 + .02, 12, Material.MOTOR_PLAIN);
        solids.add(Solid.rod(new double[]{x, y, 0}, 2, z0, z1, 1.04 * r, 0));
        // Enclosed: the octagon's inscribed cylinder (a point of the octagon outside it lies within 0.09 r of a face, so a
        // cell whose centre is there holds part of that face).
        volumes.add(Solid.rod(new double[]{x, y, 0}, 2, z0 + .15, z1 - .15, r - .02, 0));
        for (int side = -1; side <= 1; side += 2) {
            double xf = x + side * r, xo = xf + side * .01;
            for (double zl : new double[]{z0 + .3 * length, z1 - .3 * length})
                box(new double[]{Math.min(xf, xo), y - .25 * r, zl - .12 * length}, new double[]{Math.max(xf, xo), y + .3 * r, zl + .12 * length}, louvreFaces(side), Material.MOTOR_LOUVRE, false);
        }
        // Feet on the base frame; the base frame's beams along z under the feet, on posts when the motor stands high.
        double base = y - r, beam = Math.min(BEAM, base - floor), terminal = Math.min(1.2, .3 + .2 * across);
        for (int side = -1; side <= 1; side += 2) {
            double xf = x + side * .78 * r;
            box(new double[]{xf - .16 * r, base, z0 + .15}, new double[]{xf + .16 * r, y - .55 * r, z1 - .15}, Material.MOTOR_PLAIN, false);
            // The rail's sole runs on past its ends, a hold-down bolt in each.
            for (double[] sole : new double[][]{{z0 + .01, z0 + .16}, {z1 - .16, z1 - .01}}) {
                double half = Math.min(.16 * r, FLANGE_BEAM - .01);
                box(new double[]{xf - half, base, sole[0]}, new double[]{xf + half, base + .03, sole[1]}, ALL_FACES & ~4, Material.MOTOR_PLAIN, false);
                double zb = sole[0] < z0 + .1 ? sole[0] + .06 : sole[1] - .06;
                mesh.flangeNut(Frame.of(new double[]{xf, 0, zb}, 1, 1), .03, base + .03, base + .055, 6, Material.BOLT);
            }
            if (beam > .02) box(new double[]{xf - FLANGE_BEAM, base - beam, z0 - .05}, new double[]{xf + FLANGE_BEAM, base, z1 + .05}, Material.STEELWORK, true);
            if (base - beam - floor > .05)
                for (double zp : new double[]{z0 + .1, (z0 + z1) / 2, z1 - .1})
                    box(new double[]{xf - POST / 2, floor, zp - POST / 2}, new double[]{xf + POST / 2, base - beam, zp + POST / 2}, Material.STEELWORK, true);
        }
        // The top-hat cooler: its box with louvred sides and tube-plate ends, the fan cowl at its front end.
        double cool = .6 * r, c0 = z0 + .12 * length, c1 = z1 - .12 * length;
        double[] coolerLo = {x - .75 * r, y + r - .02, c0};
        double[] coolerHi = {x + .75 * r, y + r + cool, c1};
        mesh.fittedBox(coolerLo, coolerHi, Material.MOTOR_COOLER_CASE, Material.MOTOR_COOLER_TOP);
        solids.add(Solid.box(coolerLo.clone(), coolerHi.clone()));
        volumes.add(Solid.box(new double[]{x - .75 * r + .05, y + r, c0 + .05}, new double[]{x + .75 * r - .05, y + r + cool - .05, c1 - .05}));
        for (int side = -1; side <= 1; side += 2) {
            double xf = x + side * .75 * r, xo = xf + side * .01;
            box(new double[]{Math.min(xf, xo), y + r + .2 * cool, c0 + .1}, new double[]{Math.max(xf, xo), y + r + .8 * cool, c1 - .1}, louvreFaces(side), Material.MOTOR_LOUVRE, false);
        }
        var cowl = Frame.of(new double[]{x, y + r + .55 * cool, 0}, 2, -1);
        double rf = .35 * cool + .05, end = Math.max(z0 - .1, c0 - .3);
        mesh.prism(cowl, rf, -c0, -end, 12, Material.MOTOR_PLAIN);
        mesh.annulus(cowl, .85 * rf, rf, -end, 12, 1, Material.MOTOR_PLAIN);
        grilledFan(cowl, .85 * rf, -end, Math.min(.15, .6 * (c0 - end)), 12, PUMP_SPEED);
        // Seat the built-in conduit in an entry fixed to the casing between the louvre panels.
        double zt = (z0 + z1) / 2;
        framePoints.add(new double[]{x+boxSide*(r+.4*terminal),y-.35*r+.7*terminal,zt+terminal/2});
        terminalBox = new double[]{x + boxSide * (r + .2 * terminal), y - .35 * r + .35 * terminal, zt};
        double casing = x + boxSide * r, entry = terminalBox[0] + boxSide * .05;
        double atY = terminalBox[1], halfEntry = .06;
        int back = boxSide > 0 ? 0 : 1;
        box(new double[]{Math.min(casing, entry), atY - halfEntry, zt - halfEntry},
                new double[]{Math.max(casing, entry), atY + halfEntry, zt + halfEntry},
                ALL_FACES & ~(1 << back), Material.BARE_STEELWORK, false);
    }

    /** A louvre panel's faces on the {@code side} (-1 or +1 along x) of a body: all but its back, which lies on the body. */
    private static int louvreFaces(int side) {
        return ALL_FACES & ~(side > 0 ? 1 : 2);
    }

    /** A square flange plate across a throw's line from {@code x0} to {@code x1}, {@code half} out from its axis at (y, z). */
    void plate(double x0, double x1, double y, double z, double half) {
        box(new double[]{Math.min(x0, x1), y - half, z - half}, new double[]{Math.max(x0, x1), y + half, z + half}, Material.MACHINE, false);
    }

    // ---- Fired heaters ----------------------------------------------------------------------------------------------

    /**
     * A caged ladder ({@link #ladder}) at angle {@code t} (from +x towards +z) round a round body whose axis stands at
     * (x, z), its rung plane {@link Access#STANDOFF} beyond the wall {@code wall} from the axis and bracketed to it (a
     * vertical heater's: the casing columns' face, the leg and column behind it), from {@code base} to {@code top}; one
     * {@code walkThrough} is left between its rails over its landing.
     */
    void verticalLadder(double x, double z, double wall, double t, double base, double top, boolean walkThrough) {
        verticalLadder(x, z, wall, wall, base, t, base, top, walkThrough);
    }

    /** The same on a body whose wall is only {@code skirt} from the axis under {@code skirtTop}: its brackets there reach the skirt. */
    void verticalLadder(double x, double z, double wall, double skirt, double skirtTop, double t, double base, double top, boolean walkThrough) {
        ladder(x, z, wall, Access.roundLadderBack(wall, shape.facets()), wall - skirt + Access.roundLadderBack(skirt, shape.facets()), skirtTop, t, base, top, walkThrough);
    }

    /** A vertical ladder whose brackets reach {@code back} behind its rung plane, under {@code foot} {@code low} (0: none there). */
    private void ladder(double x, double z, double wall, double back, double low, double foot, double t, double base, double top, boolean walkThrough) {
        double rung = wall + Access.STANDOFF, cos = DeterministicMath.cos(t), sin = DeterministicMath.sin(t);
        var climb = new Access.Climb(x + rung * cos, z + rung * sin, cos, sin, base, top, walkThrough ? top - Access.LANDING : top);
        Access.ladder(mesh, climb, back, Access.caged(base, top), low, foot);
        ladders.add(climb);
    }

    /** A cabin's longest radiant cell, m: horizontal radiant tubes reach about 24 m ({@code MACHINES_SCALE_RESEARCH.md}). */
    static final int MAX_CABIN_CELL = 24;

    /** A cabin's radiant cells: a longer cabin is a twin cell, two cells of half its length side by side (owner decision 2026-10-17). */
    public static int cabinCells(double length) {
        return length > MAX_CABIN_CELL ? 2 : 1;
    }

    /** A heater's header box depth beyond the casing it stands on, m (its tube bends and their covers). */
    static final double HEADER_BOX = .6;

    /**
     * A girth band round a vertical heater's casing or its stack (radius {@code r}, {@code n} sides about frame {@code up})
     * at height {@code y}, 0.05 m proud and 0.12 m high in {@code paint}: a stack's joint, a stiffening ring.
     */
    void band(Frame up, double r, double y, int n, Material paint) {
        mesh.hoop(up, r, r + .05, y, y + .12, n, paint);
    }

    /** X-bracing between two legs at (x, z) from {@code low} to {@code high}: angles 0.15 m across, their ends drawn. */
    void brace(double[] p, double[] q, double low, double high) {
        brace(p, q, low, high, .15, Double.POSITIVE_INFINITY, BOTH_ENDS);
    }

    /** The tallest tier of a heater's X-bracing, m: diagonals at about 50° over its 2.3 to 3 m bays. */
    static final double BRACE_TIER = 3;

    /**
     * X-bracing between two columns at p and q ({x, z} each) from {@code low} to {@code high}: angles {@code width} across
     * crossing in equal tiers of at most {@code tier} (a tall bay braced at a steep angle carries little; AISC practice keeps
     * diagonals near 45°), their ends in the columns.
     */
    void brace(double[] p, double[] q, double low, double high, double width, double tier) {
        brace(p, q, low, high, width, tier, NO_ENDS);
    }

    private void brace(double[] p, double[] q, double low, double high, double width, double tier, int ends) {
        int tiers = Math.max(1, (int) Math.ceil((high - low) / tier - 1e-9));
        double[] up = {0, 1, 0};
        for (int k = 0; k < tiers; k++) {
            double y0 = low + (high - low) * k / tiers, y1 = k + 1 == tiers ? high : low + (high - low) * (k + 1) / tiers;
            mesh.bar(new double[]{p[0], y0, p[1]}, new double[]{q[0], y1, q[1]}, width, up, ends, Material.STEELWORK);
            mesh.bar(new double[]{p[0], y1, p[1]}, new double[]{q[0], y0, q[1]}, width, up, ends, Material.STEELWORK);
        }
    }

    /** A girder's half width, m. */
    static final double GIRDER_HALF = .125;

    /**
     * A heater leg's H-section (inside its concrete {@link #casing}), its depth and flange width, and the depth of the cabin's
     * girder under the floor, m: about W12 on
     * the smallest heater to W18 on the largest (owner request 2026-10-17, "make furnace support looks more rigid"; the
     * girder at most 0.45 m, over the burners' muffler drums).
     */
    static double legDepth(double size) {
        return Math.min(.45, .28 + .015 * size);
    }

    /**
     * A fireproofed leg's concrete casing across, m: the H-section with 50 mm of cover, 0.45 m at least (refinery practice
     * over the fire zone, {@code MACHINES_SCALE_RESEARCH.md}; owner decision 2026-10-17, "add concrete fireproofing up to
     * the floor": yes).
     */
    static double casing(double depth) {
        return Math.max(.45, depth + .1);
    }

    /**
     * A heater's leg at (x, z): an H-section in a square concrete casing {@code cased} across (its faces square to
     * {@code web}, horizontal) from its pedestal 0.3 m over grade up to the floor at {@code top}.
     */
    void leg(double x, double z, double top, double cased, double[] web) {
        double[] flange = {-web[2], 0, web[0]};
        double half = cased / 2, pad = half + .1, drawn = pad - Access.FLUSH;
        mesh.block(new double[]{x, .15, z}, scale(web, drawn), new double[]{0, .15, 0}, scale(flange, drawn), Material.CONCRETE);
        mesh.block(new double[]{x, (.3 + top) / 2, z}, scale(web, half), new double[]{0, (top - .3) / 2, 0}, scale(flange, half), Material.CONCRETE);
        solids.add(Solid.box(new double[]{x - pad, 0, z - pad}, new double[]{x + pad, .3, z + pad}));
        solids.add(Solid.box(new double[]{x - half, .3, z - half}, new double[]{x + half, top, z + half}));
    }

    /** Knee braces from the casings ({@code depth} across) of legs p and q ({x, z}) up to the girder's underside at {@code low}, a third of the bay or 0.8 m along it. */
    void knees(double[] p, double[] q, double low, double depth) {
        double dx = q[0] - p[0], dz = q[1] - p[1], length = Math.sqrt(dx * dx + dz * dz), reach = Math.min(.8, length / 3) + depth / 2;
        double ux = dx / length, uz = dz / length;
        for (int end = 0; end < 2; end++) {
            double[] from = end == 0 ? p : q;
            // Its square ends stand inside the leg and the girder.
            double s = end == 0 ? 1 : -1, in = .36 * .15, foot = depth / 2 - in, head = reach + in;
            mesh.bar(new double[]{from[0] + s * ux * foot, low - reach + foot, from[1] + s * uz * foot}, new double[]{from[0] + s * ux * head, low + in, from[1] + s * uz * head}, .15, new double[]{0, 1, 0}, Material.STEELWORK);
        }
    }

    /** A nozzle out of a box's front face (frame -z) at (x, y), its neck starting at z: its flange face on the next block face {@link #NECK} and 0.03 m beyond. */
    static Nozzle front(Role role, double x, double y, double z, double defaultOd) {
        return end(role, new double[]{x, y, z}, 2, -1, defaultOd);
    }

    /**
     * A nozzle at a line's end: its neck from {@code base} along frame axis {@code axis} towards {@code sign}, its flange
     * face on the next block face {@link #NECK} and 0.03 m beyond (a base 0.03 m inside a casing; the block past it free
     * for the player's pipe).
     */
    static Nozzle end(Role role, double[] base, int axis, int sign, double defaultOd) {
        double at = base[axis], plane = sign > 0 ? Math.ceil(at + .03 + NECK) : Math.floor(at - .03 - NECK);
        return new Nozzle(role, base, axis, sign, Math.abs(plane - at), defaultOd, 0);
    }

    /** A door on a round casing (axis at (x, z), radius {@code r}) at angle {@code t}, centred at height {@code y}: {@code across} and {@code up} its half sizes. */
    void door(double x, double z, double r, double t, double y, double across, double up) {
        double[] radial = {DeterministicMath.cos(t), 0, DeterministicMath.sin(t)}, tangent = {-radial[2], 0, radial[0]};
        mesh.block(new double[]{x + (r + .02) * radial[0], y, z + (r + .02) * radial[2]}, scale(radial, .06), new double[]{0, up, 0}, scale(tangent, across), Material.MACHINE);
    }

    /** A door on a flat side wall at x {@code wall} facing {@code side} (±1 along x), centred at z and height {@code y}. */
    void door(double wall, double z, int side, double y, double across, double up) {
        double outer = wall + side * .08;
        box(new double[]{Math.min(wall, outer), y - up, z - across}, new double[]{Math.max(wall, outer), y + up, z + across}, Material.MACHINE, false);
    }

    /** How far a burner's muffler hangs under the floor, m. */
    static final double BURNER_DROP = 1.05;

    void burnerRiser(double x, double z, double yFuel, double floor, double pipe) {
        fuelPipe(.7 * pipe, new double[]{x, yFuel, z}, new double[]{x, floor - BURNER_DROP + .05, z});
    }

    /**
     * A heater's burners under its floor ({@code y0}) at {@code at}, {x, z} each: the air register drum ({@code register}
     * across, its louvre band and lever) under the floor, the muffler drum (1.3 times as wide, open underneath) under it.
     */
    void burners(double[][] at, double register, double y0) {
        double muffler = 1.3 * register, low = y0 - BURNER_DROP;
        for (var p : at) {
            var up = Frame.of(new double[]{p[0], 0, p[1]}, 1, 1);
            mesh.cylinder(up, register, y0 - .45, y0, 12, Material.BURNER);
            mesh.ring(up, register, register + .03, y0 - .32, y0 - .2, 12, 3, Material.FLANGE);
            mesh.bar(up.at(0, register + .02, y0 - .26), up.at(0, register + .2, y0 - .16), .03, new double[]{0, 0, 1}, Material.ACTUATOR);
            mesh.prism(up, muffler, low, y0 - .45, 12, Material.BURNER);
            mesh.annulus(up, register, muffler, y0 - .45, 12, 1, Material.BURNER);
            mesh.annulus(up, .55 * muffler, muffler, low, 12, -1, Material.BURNER);
            mesh.bore(up, .55 * muffler, low, low + .05, 12, Material.BURNER);
            mesh.annulus(up, 0, .55 * muffler, low + .05, 12, -1, Material.OPENING);
            solids.add(Solid.rod(new double[]{p[0], 0, p[1]}, 1, low, y0, muffler, 0));
        }
    }

    /**
     * A heater's convection section from x0 to x1 by z0 to z1, from {@code bottom} (the radiant roof) to {@code top}, its
     * top drawn (the breeching opens from it), a panelled header box on each end; it encloses its inside. It is built of
     * equal shop modules of {@link #MODULE} at most, stacked on bolted flanged joints ({@link #joint}), standing on the roof
     * on one and carrying the breeching on another, with corner columns (owner request 2026-10-18, photo survey). Its tubes
     * stay clean on fuel gas: no soot blowers (owner decision 2026-10-18; they were red gearboxes every metre up its side).
     */
    void convection(double x0, double x1, double z0, double z1, double bottom, double top) {
        mesh.box(new double[]{x0, bottom, z0}, new double[]{x1, top, z1}, ALL_FACES & ~4, Material.HEATER);
        solids.add(Solid.box(new double[]{x0, bottom, z0}, new double[]{x1, top, z1}));
        volumes.add(Solid.box(new double[]{x0 + .05, bottom, z0 + .05}, new double[]{x1 - .05, top - .05, z1 - .05}));
        int count = Math.max(2, (int) Math.round((x1 - x0 - .2) / .9)), modules = (int) Math.ceil((top - bottom) / MODULE - 1e-9);
        double h = (top - bottom) / modules, hx0 = x0 + .1, hx1 = x1 - .1;
        for (int end = 0; end < 2; end++) {
            double[] lo = {hx0, bottom + .2, end == 0 ? z0 - HEADER_BOX : z1}, hi = {hx1, top - .2, end == 0 ? z0 : z1 + HEADER_BOX};
            mesh.box(lo, hi, ALL_FACES & ~(end == 0 ? 32 : 16), Material.HEATER);
            solids.add(Solid.box(lo, hi));
            // Each module's own header panels.
            for (int m = 0; m < modules; m++) {
                double[] plo = lo.clone(), phi = hi.clone();
                plo[1] = Math.max(lo[1], bottom + m * h + .12);
                phi[1] = Math.min(hi[1], bottom + (m + 1) * h - .12);
                if (phi[1] - plo[1] > .3) panels(plo, phi, 2, end == 0 ? -1 : 1, 0, count);
            }
        }
        // The joints: on the roof and under the breeching round the casing, between modules round the header boxes too.
        double[][] casing = {{x0, z0}, {x1, z0}, {x1, z1}, {x0, z1}};
        double[][] whole = {{x0, z0}, {hx0, z0}, {hx0, z0 - HEADER_BOX}, {hx1, z0 - HEADER_BOX}, {hx1, z0}, {x1, z0}, {x1, z1}, {hx1, z1}, {hx1, z1 + HEADER_BOX},
                {hx0, z1 + HEADER_BOX}, {hx0, z1}, {x0, z1}};
        joint(casing, bottom, false);
        for (int m = 1; m < modules; m++) joint(whole, bottom + m * h, true);
        joint(casing, top, true);
        for (double[] c : casing) {
            double cx = c[0] == x0 ? x0 - .08 : x1, cz = c[1] == z0 ? z0 - .08 : z1;
            box(new double[]{cx, bottom, cz}, new double[]{cx + .08, top, cz + .08}, Material.HEATER, false);
        }
        for (double[] p : new double[][]{{x0, z0, x1, z0}, {x1, z0, x1, z1}, {x1, z1, x0, z1}, {x0, z1, x0, z0}}) segment(new double[]{p[0], top, p[1]}, new double[]{p[2], top, p[3]});
    }

    /** A heater casing module's largest height, m: about what goes by road (the photos' convection modules are 2 to 3 m). */
    static final double MODULE = 3;
    /**
     * Spacing of the nuts drawn on a heater's field joints, m: real bolts stand 0.15 to 0.3 m apart; a row at 0.75 m reads
     * as bolted at a block's scale for half the quads of one at 0.5 m (each nut was five; one flush face since 2026-11-15).
     */
    static final double BOLT_PITCH = .75;

    /**
     * A casing joint's nuts, 50 mm across their flats and 30 mm high ({@link Mesh#nut}: the flush relief face below
     * {@code Mesh.SOLID_NUT}; batch 2026-11-15-equipment-visual-design, before which they were 50 mm boxes).
     */
    static final double CASING_NUT = .05;

    /**
     * A bolted field joint at height {@code y} round a casing's outline (x, z corners of a rectilinear polygon, either
     * way round): a flange frame 0.1 m out over the joint and, where two modules meet ({@code pair}), one under it 0.02 m
     * apart, each 0.07 m deep; nuts on the upper frame every {@link #BOLT_PITCH}. An edge's bar reaches past an outer
     * corner and stops short of an inner one, so the bars meet without overlapping.
     */
    void joint(double[][] outline, double y, boolean pair) {
        int n = outline.length;
        double area = 0;
        for (int i = 0; i < n; i++) area += outline[i][0] * outline[(i + 1) % n][1] - outline[(i + 1) % n][0] * outline[i][1];
        double w = .1, turn = Math.signum(area);
        for (int i = 0; i < n; i++) {
            double[] p = outline[i], q = outline[(i + 1) % n], r = outline[(i + 2) % n];
            double dx = Math.signum(q[0] - p[0]), dz = Math.signum(q[1] - p[1]), ex = Math.signum(r[0] - q[0]), ez = Math.signum(r[1] - q[1]);
            // Outward of the edge (x, z): to its right going round with positive area; an outer corner turns left.
            double ox = turn * dz, oz = -turn * dx;
            boolean outer = turn * (dx * ez - dz * ex) > 0;
            double length = Math.abs(q[0] - p[0]) + Math.abs(q[1] - p[1]), to = length + (outer ? w : -w);
            if (to < .02) continue;
            for (int k = 0; k < (pair ? 2 : 1); k++) {
                double lo = k == 0 ? y + (pair ? .01 : 0) : y - .08, hi = lo + .07;
                double[] a = {p[0], p[1]}, b = {p[0] + dx * to + ox * w, p[1] + dz * to + oz * w};
                box(new double[]{Math.min(a[0], b[0]), lo, Math.min(a[1], b[1])}, new double[]{Math.max(a[0], b[0]), hi, Math.max(a[1], b[1])}, Material.HEATER, false);
            }
            int bolts = (int) Math.floor(to / BOLT_PITCH);
            for (int k = 0; k < bolts; k++) {
                double t = to * (k + .5) / bolts, x = p[0] + dx * t + ox * w / 2, z = p[1] + dz * t + oz * w / 2, top = y + (pair ? .08 : .07);
                mesh.nut(new Frame(new double[]{x, top, z}, new double[]{0, 1, 0}, new double[]{dx, 0, dz}), CASING_NUT / Math.sqrt(3), 0, .03, 6, Material.BOLT);
            }
        }
    }

    /**
     * A bolted field joint between two casing panels from {@code p} to {@code q} on a wall facing {@code out} (owner
     * request 2026-10-18; photo survey: shop-built panels bolted on site on flanged seams at the casing columns): two
     * flange bars 0.12 m proud and 0.09 m wide either side of a 0.02 m split, nuts every {@link #BOLT_PITCH} on the outer
     * face of each ({@code bolts}).
     */
    void seam(double[] p, double[] q, double[] out, boolean bolts) {
        var along = sub(q, p);
        double length = Math.sqrt(dot(along, along));
        var u = scale(along, 1 / length);
        var across = unit(cross(out, u));
        var mid = scale(plus(p, q), .5);
        int count = bolts ? (int) Math.floor(length / BOLT_PITCH) : 0;
        for (int side = -1; side <= 1; side += 2) {
            var bar = plus(plus(mid, scale(out, .06)), scale(across, side * .055));
            mesh.block(bar, scale(out, .06), scale(u, length / 2), scale(across, .045), ALL_FACES, Material.HEATER);
            for (int k = 0; k < count; k++) {
                var seat = plus(plus(bar, scale(across, side * .045)), scale(u, ((k + .5) / count - .5) * length));
                mesh.nut(new Frame(seat, scale(across, side), u), CASING_NUT / Math.sqrt(3), 0, .03, 6, Material.BOLT);
            }
        }
    }

    /**
     * Bolted panels on the face of the box (lo, hi) across frame axis {@code axis} on its {@code sign} side: {@code count}
     * of them side by side along frame axis {@code split} (the other in-face axis is their height), 0.02 m proud, 0.04 m
     * apart and 0.06 m in from the box's edges, each with a lifting handle.
     */
    void panels(double[] lo, double[] hi, int axis, int sign, int split, int count) {
        int other = 3 - axis - split;
        double face = sign > 0 ? hi[axis] : lo[axis], from = lo[split] + .06, to = hi[split] - .06, size = (to - from - .04 * (count - 1)) / count;
        for (int k = 0; k < count; k++) {
            double[] p = new double[3], q = new double[3];
            p[axis] = Math.min(face, face + sign * .02);
            q[axis] = Math.max(face, face + sign * .02);
            p[split] = from + k * (size + .04);
            q[split] = p[split] + size;
            p[other] = lo[other] + .06;
            q[other] = hi[other] - .06;
            box(p, q, Material.HEATER, false);
            double[] h0 = new double[3], h1 = new double[3];
            // The grip stands on the panel (0.02 m proud).
            h0[axis] = h1[axis] = face + sign * .034;
            h0[split] = h1[split] = (p[split] + q[split]) / 2;
            h0[other] = (p[other] + q[other]) / 2 - .1;
            h1[other] = h0[other] + .2;
            mesh.bar(h0, h1, .03, axis == 1 ? new double[]{1, 0, 0} : new double[]{0, 1, 0}, Material.PIPE);
        }
    }

    /**
     * A stack's breeching: the duct's rectangle x0 to x1 by z0 to z1 at the stack's foot (a heater's convection section's
     * top, a boiler's outlet duct), drawn as a square-to-round transition up to the stack's neck.
     */
    record Breeching(double x0, double x1, double z0, double z1) {
        /** The stack's neck over a breeching whose top is at {@code base}, for a stack of {@code od}: 0.8 m up, more where the duct is much wider than the stack (a transition of about 50°). */
        double neck(double base, double od) {
            return base + Math.max(.8, .8 * (Math.max(x1 - x0, z1 - z0) / 2 - od / 2));
        }
    }

    /** A heater's stack's most height over its neck, m. */
    static final double MAX_STACK = 30;

    /**
     * A round mouth's mark (batch 2026-11-10-custom-shader-system, W3 to W5): a disc {@code radius} round the vertical line
     * through (x, z), its box the 5 cm under height {@code top}, where a flame, a plume or a flue gas leaves.
     */
    void mouth(String name, double x, double z, double radius, double top) {
        mark(name, new double[]{x - radius, top - .05, z - radius}, new double[]{x + radius, top, z + radius});
    }

    /** A named part's box ({@link #marks}), from its two corners in any order. */
    void mark(String name, double[] a, double[] b) {
        marks.put(name, new double[]{Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]), Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2])});
    }

    /** A stack's top over a neck at {@code neck}: twice the height of the roof {@code roof} it rises from over grade (the plume clears the building's wake), and at least 6 m over the neck. */
    static double stackTop(double neck, double roof) {
        return Math.max(neck + 6, 2 * roof);
    }

    /**
     * A steel stack of {@code od} and {@code n} sides round the vertical line through (x, z) from {@code base} to
     * {@code top}: from its {@code breeching}'s rectangle up to its neck ({@link Breeching#neck}; null: none, the stack
     * starts at {@code base} on its foundation), its shell, where {@code damper} the damper's band half a metre over the
     * neck with its actuator and lever, a band at each joint between its 8 m shop sections and one under its top, open at
     * the top, a lightning rod on its rim (NFPA 780). Its bands and breeching are in {@code paint}; it collides as drawn.
     */
    void stack(double x, double z, double od, int n, double base, double top, Material paint, Breeching breeching, boolean damper) {
        double r = od / 2, neck = breeching == null ? base : breeching.neck(base, od);
        if (breeching != null) transition(1, breeching.x0(), breeching.x1(), breeching.z0(), breeching.z1(), base, x, z, r, neck, n, paint, false);
        var up = Frame.of(new double[]{x, 0, z}, 1, 1);
        mesh.prism(up, r, neck, top, n, Material.SHELL);
        for (double y = neck + 8; y < top - 2; y += 8) band(up, r, y, n, paint);
        band(up, r, top - .6, n, paint);
        if (damper) {
            band(up, r, neck + .5, n, paint);
            // Its actuator on the shaft out of the band: a cylinder across it, the position indicator on its cap.
            var shaft = Frame.of(new double[]{0, neck + .56, z}, 0, 1);
            mesh.cylinder(shaft, .04, x + r + .04, x + r + .14, 8, Material.SHAFT);
            box(new double[]{x + r + .14, neck + .48, z - .1}, new double[]{x + r + .36, neck + .64, z + .1}, Material.ACTUATOR, false);
            mesh.cylinder(Frame.of(new double[]{x + r + .25, neck + .56, 0}, 2, 1), .1, z - .24, z + .24, 10, Material.ACTUATOR);
            mesh.cylinder(shaft, .05, x + r + .36, x + r + .45, 8, Material.BARE_STEELWORK);
        }
        mesh.annulus(up, .92 * r, r, top, n, 1, Material.SHELL);
        mesh.bore(up, .92 * r, top - .3, top, n, Material.SHELL);
        mesh.annulus(up, 0, .92 * r, top - .3, n, 1, Material.OPENING);
        // The rod is clamped to the rim's outside, clear of the smoke.
        mesh.bar(new double[]{x + r + .012, top - .4, z}, new double[]{x + r + .012, top + 1.2, z}, .03, new double[]{1, 0, 0}, Material.PIPE);
        if (breeching != null) solids.add(Solid.box(new double[]{breeching.x0(), base, breeching.z0()}, new double[]{breeching.x1(), neck, breeching.z1()}));
        solids.add(Solid.rod(new double[]{x, 0, z}, 1, neck, top, r, 0));
        round(x, z, neck, top, r, 1);
    }

    // ---- Parts ------------------------------------------------------------------------------------------------------

    /** The middle of a box whose width is the least odd whole number of cells holding {@code half} each side: the centre line runs through cell centres. */
    static double centre(double half) {
        int width = (int) Math.ceil(2 * half - 1e-9);
        if (width % 2 == 0) width++;
        return width / 2.0;
    }

    /**
     * A nozzle on top ({@code sign} +1) or under (-1) a body lying along z (its axis at (x, y), radius {@code r} to its
     * {@code n} vertices) at station {@code z}: its neck starts under the surface where a pipe's largest neck's edge meets
     * it (owner decision 2026-10-21: a 1 m pipe has a 1 m root), its flange face on the next block face
     * {@link #NECK} beyond.
     */
    static Nozzle radial(Role role, double x, double y, double r, int n, double z, int sign, double defaultOd) {
        double start = rootUnder(r, n);
        double surface = y + sign * r, plane = sign > 0 ? Math.ceil(surface + NECK) : Math.floor(surface - NECK);
        return new Nozzle(role, new double[]{x, y + sign * start, z}, 1, sign, Math.abs(plane - (y + sign * start)), defaultOd, 0);
    }

    /**
     * A nozzle on the front ({@code sign} -1, frame -z) or the back (+1) of a standing body (its axis at (x, z), radius
     * {@code r} to its {@code n} vertices) at height {@code y}: its neck starts under the surface where a pipe's largest
     * neck's edge meets it (owner decision 2026-10-21: a 1 m pipe has a 1 m root), its flange face on the next block face
     * {@link #NECK} beyond.
     */
    static Nozzle radialSide(Role role, double x, double y, double z, double r, int n, int sign, double defaultOd) {
        double start = rootUnder(r, n);
        double plane = sign > 0 ? Math.ceil(z + r + NECK) : Math.floor(z - r - NECK), base = z + sign * start;
        return new Nozzle(role, new double[]{x, y, base}, 2, sign, Math.abs(plane - base), defaultOd, 0);
    }

    /**
     * How far from the axis of a round body (radius {@code r} to its {@code n} vertices) a radial nozzle's neck starts:
     * where a pipe's largest neck's edge meets the flats, less 0.03 m (owner decision 2026-10-21: a 1 m pipe has a 1 m
     * root); on a body narrower than that, just across its axis.
     */
    static double rootUnder(double r, int n) {
        double apothem = r * DeterministicMath.cos(Math.PI / n), half = PipeSizes.MAX_OUTSIDE / 2;
        return Math.sqrt(Math.max(0, apothem * apothem - half * half)) - .03;
    }

    /**
     * The least a unit nozzle's flange face stands off where its neck at a pipe's largest leaves its body or its line, on
     * the next block face: that neck's hub and flange plate (0.21 m) and 0.03 m of neck, within the photo survey's 150 to
     * 300 mm (owner decisions 2026-10-21 and 2026-10-25: a 0.8 m pipe has a 0.8 m root, other components give way). It
     * replaces {@link EquipmentShape#STAND_OUT} on the units (under it a pipe's largest hub sat in the body, 2026-10-25);
     * a pump's casing nozzles keep that, blending into its castings ({@link #nozzleRoots}).
     */
    static final double NECK = PipeSizes.hub(PipeSizes.MAX_OUTSIDE) + PipeSizes.flangeThickness(PipeSizes.MAX_OUTSIDE) + .03;

    /** {@code v} held between {@code lo} and {@code hi}. */
    static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /**
     * Where a saddle {@code w} wide stands nearest {@code want} on a shell from {@code lo} to {@code hi} (along z) without
     * standing in the pipe block under a downward nozzle at any of {@code under}: half a block each side of the nozzle's
     * centre line and 0.05 m. {@code want} when no such place is on the shell.
     */
    static double saddleAt(double want, double w, double lo, double hi, double... under) {
        double best = want, gap = Double.MAX_VALUE, keep = .55 + w / 2;
        var candidates = new ArrayList<Double>(List.of(want));
        for (double z : under) {
            candidates.add(z - keep);
            candidates.add(z + keep);
        }
        for (double c : candidates) {
            if (c < lo + w / 2 - 1e-9 || c > hi - w / 2 + 1e-9 || Math.abs(c - want) >= gap) continue;
            boolean clear = true;
            for (double z : under) if (Math.abs(c - z) < keep - 1e-9) clear = false;
            if (clear) {
                best = c;
                gap = Math.abs(c - want);
            }
        }
        return best;
    }

    static double saddleWidth(double r) {
        return Math.max(.15, Math.min(.3, .12 * r + .1));
    }

    /**
     * A saddle {@code w} wide at station {@code z} under a body lying along z at (x, y) of radius {@code r}: a plate from
     * {@code floor} (the ground, a table, a skid) and its base plate.
     */
    void saddle(double z, double x, double y, double r, double w, double floor) {
        // Its top corners, .6 r under the axis, end 2 mm inside the shell's flats; an anchor bolt at each corner of its plate.
        double flat = DeterministicMath.cos(Math.PI / sides(2 * r)), across = Math.sqrt(flat * flat - .36) * r - .002, lug = Math.clamp(.2 * r, .05, .11), nut = .3 * lug;
        box(new double[]{x - across, floor, z - w / 2}, new double[]{x + across, y - .6 * r, z + w / 2}, Material.SUPPORT, true);
        box(new double[]{x - across - lug, floor, z - w / 2 - .05}, new double[]{x + across + lug, floor + .04, z + w / 2 + .05}, Material.SUPPORT, false);
        for (int sx = -1; sx <= 1; sx += 2)
            for (int sz = -1; sz <= 1; sz += 2)
                mesh.nut(Frame.of(new double[]{x + sx * (across + lug / 2), floor + .04, z + sz * .3 * w}, 1, 1), nut, 0, .8 * nut, 6, Material.BOLT);
    }

    /** A round body lying along z at (x, y) from {@code lo} to {@code hi}: its rims are fixed edges, its sides outlined against the eye. */
    void round(double x, double y, double lo, double hi, double r) {
        round(x, y, lo, hi, r, 2);
    }

    /** A round body along frame axis {@code axis} through the point (x, y, z) less that axis, from {@code lo} to {@code hi}. */
    void round(double x, double y, double lo, double hi, double r, int axis) {
        round(axis == 2 ? new double[]{x, y, 0} : new double[]{x, 0, y}, axis, lo, hi, r);
    }

    /** A round body along frame axis {@code axis} through {@code centre} (its {@code axis} coordinate unused), from {@code lo} to {@code hi}. */
    void round(double[] centre, int axis, double lo, double hi, double r) {
        rounds.add(new double[]{centre[0], centre[1], centre[2], axis, r, lo, hi});
        RoundOutline.rims(centre, axis, lo, hi, r, this::segment);
    }

    /**
     * A platform ({@link Access}): its deck {@code width} out from the wall along {@code run}, its walking surface
     * {@link Access#DECK} over {@code level}, and its handrail ({@link #rails}), open over the {@code gaps} where a ladder
     * is walked through. A player walks the deck; its outer edge is outlined.
     */
    void platform(Access.Run run, double level, double width, boolean closedStart, boolean closedEnd, double... gaps) {
        platform(run, level, width, Access.ALL_PARTS, closedStart, closedEnd, gaps);
    }

    /**
     * A {@link #platform(Access.Run, double, double, boolean, boolean, double...)} of {@code parts} ({@link Access#BRACKETS},
     * {@link Access#RAILED}, {@link Access#WALL_EDGE}, {@link Access#NARROW}): a deck on beams or posts has no brackets; one
     * not railed carries only the rails across its closed ends (a landing piece whose outer edge meets another deck); a
     * narrow one's closed ends are fenced {@link Access#NARROW_BAND} deep, so a player walks between them.
     */
    void platform(Access.Run run, double level, double width, int parts, boolean closedStart, boolean closedEnd, double... gaps) {
        Access.deck(mesh, run, level, width, parts | (closedStart ? Access.CLOSED_START : 0) | (closedEnd ? Access.CLOSED_END : 0), gaps);
        decks.add(new Deck(run, level, width, closedStart, closedEnd));
        double deck = level + Access.DECK, length = run.length();
        if (run instanceof Access.Arc arc) solids.add(Solid.ring(arc.cx(), arc.cz(), level, deck, arc.wall() + Access.GAP, arc.wall() + width, arc.from(), arc.to()));
        else solids.add(span(run.at(0, Access.GAP, level), run.at(length, width, deck)));
        if ((parts & Access.RAILED) != 0) rails(run, level, width, parts, closedStart, closedEnd, gaps);
        else rails(run, level, width, parts, closedStart, closedEnd, 0, length);
        int count = Math.max(2, (int) Math.ceil(length / .5));
        for (int j = 0; j < count; j++) segment(run.at(length * j / count, width, deck), run.at(length * (j + 1) / count, width, deck));
    }

    /** A handrail alone {@code width} out from the wall along {@code run}, standing {@link Access#DECK} over {@code level} (a roof's edge): open at both ends. */
    void railing(Access.Run run, double level, double width) {
        rails(run, level, width, false, false);
    }

    /**
     * A deck's handrail along {@code run} but over the {@code gaps} (pairs of stations along it), each piece's posts at its
     * ends, a rail across each closed end of the run, also where a gap begins at that end (a stair landing beside a
     * walkway's end: in-game check 2026-10-18, the condensing turbine's walkway end was open over a 6 m drop); a player
     * meets the rails and closed ends as fences {@link Access#FENCE} high and {@link Access#RAIL_BAND} thick.
     */
    void rails(Access.Run run, double level, double width, boolean closedStart, boolean closedEnd, double... gaps) {
        rails(run, level, width, 0, closedStart, closedEnd, gaps);
    }

    /** Use the deck's narrow side and end flags when adding its rail collision. */
    void rails(Access.Run run, double level, double width, int parts, boolean closedStart, boolean closedEnd, double... gaps) {
        double deck = level + Access.DECK, fence = deck + Access.FENCE, length = run.length();
        double sideBand = (parts & Access.NARROW_SIDE) != 0 ? Access.NARROW_BAND : Access.RAIL_BAND;
        double endBand = (parts & Access.NARROW) != 0 ? Access.NARROW_BAND : Access.RAIL_BAND;
        var pieces = Access.pieces(length, gaps);
        boolean startDrawn = false, endDrawn = false;
        for (int i = 0; i < pieces.size(); i++) {
            var piece = Access.part(run, pieces.get(i)[0], pieces.get(i)[1]);
            boolean start = closedStart && pieces.get(i)[0] == 0, end = closedEnd && pieces.get(i)[1] == length;
            startDrawn |= start;
            endDrawn |= end;
            Access.handrail(mesh, piece, level, width, start, end);
            if (piece instanceof Access.Arc arc) solids.add(Solid.ring(arc.cx(), arc.cz(), deck, fence, arc.wall() + width - sideBand, arc.wall() + width, arc.from(), arc.to()));
            else solids.add(span(piece.at(0, width - sideBand, deck), piece.at(piece.length(), width, fence)));
        }
        if (closedStart && !startDrawn) Access.endRail(mesh, run, 0, level, width, true);
        if (closedEnd && !endDrawn) Access.endRail(mesh, run, length, level, width, true);
        if (run instanceof Access.Arc arc) {
            // Inside the deck's last band, as on a straight run: the band is its depth long at its inner edge.
            double wall = arc.wall(), angle = endBand / (wall + Access.GAP);
            if (closedStart) solids.add(Solid.ring(arc.cx(), arc.cz(), deck, fence, wall + Access.GAP, wall + width, arc.from(), arc.from() + angle));
            if (closedEnd) solids.add(Solid.ring(arc.cx(), arc.cz(), deck, fence, wall + Access.GAP, wall + width, arc.to() - angle, arc.to()));
        } else {
            if (closedStart) solids.add(span(run.at(0, Access.GAP, deck), run.at(endBand, width, fence)));
            if (closedEnd) solids.add(span(run.at(length - endBand, Access.GAP, deck), run.at(length, width, fence)));
        }
    }

    /**
     * A caged ladder ({@link Access#ladder}) whose rung plane's middle stands at (x, z), facing {@code out} from a wall
     * {@code back} behind it, from {@code base} to {@code top}; one {@code walkThrough} is climbed facing the deck it
     * lands on and left between its rails, so its rung plane stops at the landing.
     */
    void ladder(double x, double z, double[] out, double back, double base, double top, boolean walkThrough) {
        var climb = new Access.Climb(x, z, out[0], out[2], base, top, walkThrough ? top - Access.LANDING : top);
        Access.ladder(mesh, climb, back);
        ladders.add(climb);
    }

    /**
     * A caged climb up a flat face from walking level {@code base} to the deck whose walking level is {@code top}, walked
     * through onto it: one ladder at station {@code at} of {@code run} (its start on the face, along it, out from it)
     * {@link Access#GAP} out, however long (owner 2026-12-01: no rest platforms).
     */
    void climb(Access.Line run, double base, double top, double at) {
        var foot = run.at(at, Access.GAP, 0);
        ladder(foot[0], foot[2], run.out(), Access.GAP, base, top + Access.LANDING, true);
    }

    /**
     * A straight stair flight ({@link Stair}) from walking level {@code base} at its foot's centre (x, z) up to {@code top},
     * rising along frame axis {@code axis} (0 or 2) in direction {@code sign}, {@code width} across its stringers: grating
     * treads {@link #STAIR_GOING} deep, rises of at most {@link #STAIR_RISE}, on two channel stringers, a handrail and mid
     * rail each side 0.9 m over the nosings (OSHA 1910.29). Its last tread is level with {@code top}, where a deck or
     * landing goes on beyond the flight. A player steps up the treads between the side fences, each
     * {@link Access#NARROW_BAND} deep (a 0.9 m flight keeps room for a player). Returns the flight's length.
     */
    double stair(double x, double z, int axis, int sign, double width, double base, double top) {
        int steps = (int) Math.ceil((top - base) / STAIR_RISE - 1e-9);
        var f = new Stair(x, z, axis, sign, width, base, top, steps);
        stairs.add(f);
        double rise = f.rise(), half = width / 2, length = f.length();
        for (int k = 1; k <= steps; k++) {
            double s0 = (k - 1) * STAIR_GOING, s1 = k * STAIR_GOING, y = base + k * rise;
            double[] p = f.at(s0, -half + .06, y - .04), q = f.at(s1, half - .06, y);
            mesh.box(new double[]{Math.min(p[0], q[0]), p[1], Math.min(p[2], q[2])}, new double[]{Math.max(p[0], q[0]), q[1], Math.max(p[2], q[2])}, ALL_FACES, Material.GRATING);
            // The tread's step is filled down to the one below, so the game's collision (1/8-block voxels) steps a player up it.
            solids.add(span(f.at(s0, -half, y - rise), f.at(s1, half, y)));
            for (int side = -1; side <= 1; side += 2)
                solids.add(span(f.at(s0, side * half, y), f.at(s1, side * (half - Access.NARROW_BAND), y + Access.FENCE)));
        }
        double[] up = {0, 1, 0}, rising = axis == 0 ? new double[]{sign, 0, 0} : new double[]{0, 0, sign};
        for (int side = -1; side <= 1; side += 2) {
            // The stringer, its ends cut short of the foot's level and of the landing's deck.
            double[] a = f.at(0, side * (half - .03), base + .1), b = f.at(length, side * (half - .03), top - .1);
            double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2], l = Math.sqrt(dx * dx + dy * dy + dz * dz), h = Math.sqrt(dx * dx + dz * dz);
            double[] centre = {(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2}, along = {dx / 2, dy / 2, dz / 2};
            double[] depth = {-dx / h * dy / l * .1, h / l * .1, -dz / h * dy / l * .1}, across = f.at(0, side * .03, 0);
            mesh.block(centre, along, depth, new double[]{across[0] - x, 0, across[2] - z}, Material.STEELWORK);
            // Handrail and mid rail from over the first nosing to over the landing's edge, posts at both ends and 1.8 m apart.
            double r = side * (half - .03);
            for (double over : new double[]{.9, .45})
                mesh.bar(f.at(0, r, base + rise + over), f.at(length, r, top + over), Access.BAR, up, NO_ENDS, Material.HANDRAIL);
            for (double s : Access.posts(length)) {
                double nosing = base + rise + (top - base - rise) * s / length;
                mesh.bar(f.at(s, r, nosing - .04), f.at(s, r, nosing + .9 + Access.BAR / 2), Access.BAR, rising, Mesh.END, Material.HANDRAIL);
            }
            segment(f.at(0, side * half, base + rise), f.at(length, side * half, top));
        }
        return length;
    }

    /**
     * A stair wound round a body of revolution ({@link Access.WoundStair}, planned by {@link Access.WoundStair#wind}): drawn,
     * collided with, walked and outlined, as a straight flight is ({@link #stair}).
     */
    Access.WoundStair woundStair(Access.WoundStair stair) {
        stair.draw(mesh);
        solids.addAll(stair.solids());
        woundStairs.add(stair);
        edges.addAll(stair.edges());
        return stair;
    }

    // ---- Access parts -----------------------------------------------------------------------------------------------

    /** A ring platform round a round body ({@link #ringAccess}): its deck level, the angle of the ladder up to it, and the angles its deck spans. */
    record Ring(double level, double ladder, double from, double to) {
    }

    /**
     * Ring platforms round a round body whose axis stands at (x, z), its wall (cladding, casing columns) {@code wall} from
     * the axis, each deck {@code width} wide ({@link Access#MIN_DECK} where a caged ladder starts on it): for each of
     * {@code rings}, rising, its caged ladder at its {@code ladder} angle from the deck below (the first from {@code base},
     * the ground or a deck) up to it, and its deck from {@code from} to {@code to} (from +x towards +z) but where that
     * ladder's cage comes up through it ({@link Access#clearance}). The deck stays open beside the ladder (the climber
     * steps off sideways) and is railed across its own ends; a whole ring (2π) is open at the ladder only; a piece under
     * 0.8 m along the wall is left out unless a ladder lands on it or starts from it. The next ring's ladder stands on
     * this one's deck (API 560 12.4.1 and OSHA 1910.28:
     * a heater's, a column's, a reactor's access; the column's pattern, {@link ColumnStructure#plan}). Returns each ring's
     * deck arcs.
     */
    List<List<Access.Arc>> ringAccess(double x, double z, double wall, double width, double base, List<Ring> rings) {
        return ringAccess(x, z, wall, width, base, rings, wall, Double.NEGATIVE_INFINITY);
    }

    /**
     * The same round a body of radius {@code body} inside the decks' inner edge, standing from {@code foot} up: the brackets reach
     * it, and under its foot a ladder has none (it hangs from the wall and stands on the ground).
     */
    List<List<Access.Arc>> ringAccess(double x, double z, double wall, double width, double base, List<Ring> rings, double body, double foot) {
        double clear = Access.clearance(wall), edge = wall + width, step = Access.Arc.step(edge);
        var out = new ArrayList<List<Access.Arc>>();
        for (int k = 0; k < rings.size(); k++) {
            var ring = rings.get(k);
            ladder(x, z, wall, wall - body + Access.roundLadderBack(body, shape.facets()), 0, foot, ring.ladder(), k == 0 ? base : rings.get(k - 1).level() + Access.DECK,
                    ring.level() + Access.DECK + Access.LANDING, false);
            // The deck's pieces {from, to, closed at from, closed at to} once the ladder's sector is taken out.
            var pieces = new ArrayList<double[]>();
            if (ring.to() - ring.from() >= 2 * Math.PI - 1e-9) pieces.add(new double[]{ring.ladder() + clear, ring.ladder() + 2 * Math.PI - clear, 0, 0});
            else {
                pieces.add(new double[]{ring.from(), ring.to(), 1, 1});
                for (int j = -1; j <= 1; j++) {
                    double c = ring.ladder() + 2 * Math.PI * j, s0 = c - clear, s1 = c + clear;
                    var left = new ArrayList<double[]>();
                    for (var p : pieces) {
                        if (s1 <= p[0] || s0 >= p[1]) {
                            left.add(p);
                            continue;
                        }
                        if (s0 > p[0]) left.add(new double[]{p[0], s0, p[2], 0});
                        if (s1 < p[1]) left.add(new double[]{s1, p[1], 0, p[3]});
                    }
                    pieces = left;
                }
            }
            var arcs = new ArrayList<Access.Arc>();
            for (var p : pieces) {
                // A piece too short to stand on beside its end rail is left out, but not one this ring's ladder lands on
                // (an end open beside it) or the next ring's starts from.
                boolean ladder = p[2] == 0 || p[3] == 0;
                for (int j = -1; j <= 1 && k + 1 < rings.size(); j++) {
                    double t = rings.get(k + 1).ladder() + 2 * Math.PI * j;
                    ladder |= t >= p[0] && t <= p[1];
                }
                if (!ladder && (p[1] - p[0]) * (wall + Access.GAP) < .8) continue;
                var arc = new Access.Arc(x, z, wall, p[0], p[1], edge, step, body);
                platform(arc, ring.level(), width, p[2] > 0, p[3] > 0);
                arcs.add(arc);
            }
            out.add(arcs);
        }
        return out;
    }

    /**
     * A rectangular grating deck from x0 to x1 by z0 to z1 at {@code level} on beams (an operating deck, a structure's
     * floor) with square openings of half side {@code half} centred at {@code centres} (rising, inside the deck) along a
     * row on frame axis {@code axis} (0 x, 2 z) at {@code row} on the other: two long strips either side of the row, closed
     * at their ends, pieces between the openings and at the row's ends, all {@code parts} ({@link Access#BRACKETS} where
     * they hang from a wall, {@link Access#RAILED} on the deck's outer edges, the pieces between the openings never;
     * {@link Access#WALL_EDGE} the faces round the openings, for openings left open). Where {@code sides} is over 0 each
     * opening is filled round a round body of radius {@code body} ({@link #fill}), {@link Access#WALL_EDGE} then its edge
     * along the body, where the body narrows and the edge shows. The handrail is open over {@code gaps}
     * (pairs of frame coordinates along each edge: x on the -z (0) and +z (2) edges, z on the +x (1) and -x (3) ones; null:
     * none); an opening on a row's end edge that reaches past the pieces there opens the strip's end too. A caged ladder
     * comes up through the {@code hole} ({side, from, to}: the strip on the row's low (-1) or high (+1) side, from and to
     * along the row; null: none), where that strip is laid either side, open towards it, its handrail run on over it.
     */
    void squareDeck(double x0, double x1, double z0, double z1, double level, int axis, double row, double half, double[] centres, double body, int sides, int parts,
                    double[][] gaps, double[] hole) {
        boolean alongX = axis == 0;
        double u0 = alongX ? x0 : z0, u1 = alongX ? x1 : z1, v0 = alongX ? z0 : x0, v1 = alongX ? z1 : x1, g = Access.GAP;
        double[] du = alongX ? new double[]{1, 0, 0} : new double[]{0, 0, 1}, dv = alongX ? new double[]{0, 0, 1} : new double[]{1, 0, 0};
        // The edges' gap lists: the strips' sides (at v0 and v1) and the row's ends (at u0 and u1).
        double[] lowV = edgeGaps(gaps, alongX ? 0 : 3, -u0), highV = edgeGaps(gaps, alongX ? 2 : 1, -u0);
        double[] lowU = edgeGaps(gaps, alongX ? 3 : 0, -(row - half)), highU = edgeGaps(gaps, alongX ? 1 : 2, -(row - half));
        boolean edged = (parts & Access.WALL_EDGE) != 0;
        if (sides > 0) parts &= ~Access.WALL_EDGE;
        int edges = parts & ~Access.WALL_EDGE, inner = parts & ~Access.RAILED;
        double first = centres[0] - half, last = centres[centres.length - 1] + half;
        double lowWidth = row - half + g - v0, highWidth = v1 - (row + half - g);
        for (int s = -1; s <= 1; s += 2) {
            double width = s < 0 ? lowWidth : highWidth;
            if (width <= g + .1) continue;
            var run = new Access.Line(deckPoint(alongX, u0, row + s * (half - g)), du, s < 0 ? neg(dv) : dv, u1 - u0);
            boolean closedStart = !reaches(lowU, s < 0 ? -(row - half) + v0 : 2 * half, s < 0 ? 0 : v1 - (row - half));
            boolean closedEnd = !reaches(highU, s < 0 ? -(row - half) + v0 : 2 * half, s < 0 ? 0 : v1 - (row - half));
            var strip = s < 0 ? lowV : highV;
            if (hole == null || hole[0] != s) {
                platform(run, level, width, edges, closedStart, closedEnd, strip);
                continue;
            }
            double h0 = hole[1] - u0, h1 = hole[2] - u0, length = u1 - u0;
            var beyond = strip.clone();
            for (int k = 0; k < beyond.length; k++) beyond[k] -= h1;
            platform(Access.part(run, 0, h0), level, width, edges, closedStart, false, strip);
            platform(Access.part(run, h1, length), level, width, edges, false, closedEnd, beyond);
            if ((parts & Access.RAILED) != 0) railing(Access.part(run, h0, h1), level, width);
            // The edge of the filled opening's grating along the hole.
            double v = row + s * half;
            if (sides > 0) mesh.flat(List.of(deckPoint(alongX, hole[1], v, level), deckPoint(alongX, hole[2], v, level), deckPoint(alongX, hole[2], v, level + Access.DECK),
                    deckPoint(alongX, hole[1], v, level + Access.DECK)), scale(dv, s), Material.GRATING);
        }
        if (first - u0 > .1) platform(new Access.Line(deckPoint(alongX, first + g, row - half), dv, neg(du), 2 * half), level, first + g - u0, parts, false, false, lowU);
        if (u1 - last > .1) platform(new Access.Line(deckPoint(alongX, last - g, row - half), dv, du, 2 * half), level, u1 - last + g, parts, false, false, highU);
        for (int j = 0; j + 1 < centres.length; j++) {
            double from = centres[j] + half, to = centres[j + 1] - half;
            if (to - from > .1) platform(new Access.Line(deckPoint(alongX, from - g, row - half), dv, du, 2 * half), level, to - from + g, inner, false, false);
        }
        for (double c : centres) {
            if ((parts & Access.WALL_EDGE) != 0)
                for (int s = -1; s <= 1; s += 2) {
                    double v = row + s * half;
                    mesh.flat(List.of(deckPoint(alongX, c - half, v, level), deckPoint(alongX, c + half, v, level), deckPoint(alongX, c + half, v, level + Access.DECK),
                            deckPoint(alongX, c - half, v, level + Access.DECK)), scale(dv, -s), Material.GRATING);
                }
            if (sides > 0) fill(alongX ? c : row, alongX ? row : c, half, body, sides, level, edged);
        }
    }

    /** The gaps of {@code gaps}' edge {@code edge} as stations from its run's start: frame coordinates moved by {@code shift}. */
    private static double[] edgeGaps(double[][] gaps, int edge, double shift) {
        if (gaps == null || gaps[edge] == null) return new double[0];
        var out = gaps[edge].clone();
        for (int k = 0; k < out.length; k++) out[k] += shift;
        return out;
    }

    /** Whether any of the stations {@code gaps} (pairs) opens over the stretch {@code from} to {@code to} of the same run (a strip's end beyond a row's end piece). */
    private static boolean reaches(double[] gaps, double from, double to) {
        for (int k = 0; k + 1 < gaps.length; k += 2) if (gaps[k] < Math.max(from, to) && gaps[k + 1] > Math.min(from, to)) return true;
        return false;
    }

    /** A square deck's frame point at u along its row and v across it, at height {@code y}. */
    private static double[] deckPoint(boolean alongX, double u, double v, double y) {
        return alongX ? new double[]{u, y, v} : new double[]{v, y, u};
    }

    private static double[] deckPoint(boolean alongX, double u, double v) {
        return deckPoint(alongX, u, v, 0);
    }

    /**
     * Grating between a round body (radius {@code body} about the vertical line through (x, z)) and the square opening of
     * half side {@code half} round it in a deck at {@code level}: quads from the body's polygon of {@code sides} (a
     * multiple of 8, so the square's corners are its rays' ends; angle 0 towards +x, as a vertical prism's of a multiple of
     * 4) out to the square along its radii, drawn on top and underneath, with its {@code edge} along the body where the
     * body does not hide it; it collides as a ring out to the square's corners, cut at its sides (the strips round the opening
     * collide beyond them).
     */
    void fill(double x, double z, double half, double body, int sides, double level, boolean edge) {
        sides = mesh.detail().sides(sides);
        double top = level + Access.DECK;
        for (int i = 0; i < sides; i++) {
            double t0 = 2 * Math.PI * i / sides, t1 = 2 * Math.PI * (i + 1) / sides;
            double c0 = DeterministicMath.cos(t0), s0 = DeterministicMath.sin(t0), c1 = DeterministicMath.cos(t1), s1 = DeterministicMath.sin(t1);
            double q0 = half / Math.max(Math.abs(c0), Math.abs(s0)), q1 = half / Math.max(Math.abs(c1), Math.abs(s1));
            for (double y : new double[]{level, top})
                mesh.flat(List.of(new double[]{x + body * c0, y, z + body * s0}, new double[]{x + body * c1, y, z + body * s1}, new double[]{x + q1 * c1, y, z + q1 * s1},
                        new double[]{x + q0 * c0, y, z + q0 * s0}), new double[]{0, y == top ? 1 : -1, 0}, Material.GRATING);
            if (edge) mesh.flat(List.of(new double[]{x + body * c0, level, z + body * s0}, new double[]{x + body * c1, level, z + body * s1}, new double[]{x + body * c1, top, z + body * s1},
                    new double[]{x + body * c0, top, z + body * s0}), new double[]{-c0 - c1, 0, -s0 - s1}, Material.GRATING);
        }
        // Out to the square's corners and no further: beyond its sides the strips collide, or a ladder comes up through
        // a hole in one (a climber's head met the ring there, 2026-10-25).
        solids.add(Solid.ring(x, z, level, top, body, half * Math.sqrt(2), 0, 0).clip(new double[]{x - half, level, z - half}, new double[]{x + half, top, z + half}));
    }

    /** A concrete table's column pads: their height, m (a pedestal's grout and base, ACI 351.3 practice). */
    static final double PAD = .15;

    /**
     * A reinforced-concrete table (a turbine's or compressor's foundation deck, a coker's drum table; ACI 351.3): its slab
     * from x0 to x1 by z0 to z1, {@code slab} thick under its top {@code top}, cut round its {@code holes} ({x0, z0, x1, z1}
     * each, inside the slab and apart), in bands between the holes' edges along z and pieces between them; each piece's top
     * and underside, the slab's four outer faces and the holes' walls are drawn, no face between two pieces. Square columns
     * {@code column} across at each of {@code posts} ({x, z}) stand on pads {@link #PAD} high and 0.2 m wider up to its
     * underside. Slab, columns and pads collide; slab and columns enclose their inside.
     */
    void concreteTable(double x0, double x1, double z0, double z1, double top, double slab, List<double[]> holes, double column, List<double[]> posts) {
        double y1 = top, y0 = top - slab, h = column / 2, pad = h + .1;
        for (var p : posts) {
            box(new double[]{p[0] - pad, 0, p[1] - pad}, new double[]{p[0] + pad, PAD, p[1] + pad}, ALL_FACES & ~4, Material.CONCRETE, true);
            box(new double[]{p[0] - h, PAD, p[1] - h}, new double[]{p[0] + h, y0, p[1] + h}, ALL_FACES & ~(4 | 8), Material.CONCRETE, true);
            if (column > .2) volumes.add(Solid.box(new double[]{p[0] - h + .05, PAD, p[1] - h + .05}, new double[]{p[0] + h - .05, y0, p[1] + h - .05}));
        }
        var cuts = new ArrayList<Double>(List.of(z0, z1));
        for (var hole : holes)
            for (double z : new double[]{hole[1], hole[3]}) if (z > z0 && z < z1) cuts.add(z);
        cuts.sort(Double::compare);
        for (int b = 0; b + 1 < cuts.size(); b++) {
            double za = cuts.get(b), zb = cuts.get(b + 1);
            if (zb - za < 1e-6) continue;
            var spans = new ArrayList<double[]>();
            spans.add(new double[]{x0, x1});
            for (var hole : holes) {
                if (hole[1] >= zb - 1e-9 || hole[3] <= za + 1e-9) continue;
                var cut = new ArrayList<double[]>();
                for (var s : spans) {
                    if (hole[2] <= s[0] || hole[0] >= s[1]) cut.add(s);
                    else {
                        if (hole[0] > s[0]) cut.add(new double[]{s[0], hole[0]});
                        if (hole[2] < s[1]) cut.add(new double[]{hole[2], s[1]});
                    }
                }
                spans = cut;
            }
            for (var s : spans) {
                for (double y : new double[]{y0, y1})
                    mesh.flat(List.of(new double[]{s[0], y, za}, new double[]{s[1], y, za}, new double[]{s[1], y, zb}, new double[]{s[0], y, zb}), new double[]{0, y == y1 ? 1 : -1, 0},
                            Material.CONCRETE);
                solids.add(Solid.box(new double[]{s[0], y0, za}, new double[]{s[1], y1, zb}));
                if (s[1] - s[0] > .2 && zb - za > .2 && slab > .2)
                    volumes.add(Solid.box(new double[]{s[0] + .05, y0 + .05, za + .05}, new double[]{s[1] - .05, y1 - .05, zb - .05}));
            }
        }
        for (double z : new double[]{z0, z1})
            mesh.flat(List.of(new double[]{x0, y0, z}, new double[]{x1, y0, z}, new double[]{x1, y1, z}, new double[]{x0, y1, z}), new double[]{0, 0, z == z0 ? -1 : 1}, Material.CONCRETE);
        for (double x : new double[]{x0, x1})
            mesh.flat(List.of(new double[]{x, y0, z0}, new double[]{x, y0, z1}, new double[]{x, y1, z1}, new double[]{x, y1, z0}), new double[]{x == x0 ? -1 : 1, 0, 0}, Material.CONCRETE);
        // The holes' walls, facing into them.
        for (var hole : holes) {
            for (int e = 0; e < 2; e++) {
                double z = hole[1 + 2 * e], x = hole[2 * e];
                mesh.flat(List.of(new double[]{hole[0], y0, z}, new double[]{hole[2], y0, z}, new double[]{hole[2], y1, z}, new double[]{hole[0], y1, z}), new double[]{0, 0, e == 0 ? 1 : -1},
                        Material.CONCRETE);
                mesh.flat(List.of(new double[]{x, y0, hole[1]}, new double[]{x, y0, hole[3]}, new double[]{x, y1, hole[3]}, new double[]{x, y1, hole[1]}), new double[]{e == 0 ? 1 : -1, 0, 0},
                        Material.CONCRETE);
            }
        }
        double[][] corners = {{x0, z0}, {x1, z0}, {x1, z1}, {x0, z1}};
        for (int k = 0; k < 4; k++) segment(new double[]{corners[k][0], y1, corners[k][1]}, new double[]{corners[(k + 1) % 4][0], y1, corners[(k + 1) % 4][1]});
    }

    /**
     * A stair tower's openings onto the structure it serves ({@link #stairTower}): per stop, {lo, hi} along the tower's
     * axis (frame coordinates) where its landing meets the structure's deck, whose rail the caller opens there; the frame
     * coordinate across of the tower's side facing the structure (where that deck's edge meets it); and the tower's ends
     * along its axis, its corner posts included, from the lower coordinate to the higher.
     */
    record Tower(List<double[]> openings, double edge, double from, double to) {
    }

    /** A stair tower's flight width, lane pitch, landing depth and highest rise between landings, m (OSHA 1910.25; IBC 1011.8: 12 ft between landings). */
    static final double TOWER_FLIGHT = .9, TOWER_LANE = 1, TOWER_LANDING = 1.2, TOWER_RISE = 3.6;

    /**
     * A stair tower's plan ({@link #towerPlan}), worked out before it is drawn so a design can place it: per flight its
     * top's deck level, its length and the stop it reaches (-1: a landing between stops), alternating lanes from lane
     * A; the longest flight, where lane B's flights start. Stations run along lane A's rise from its first foot.
     */
    record TowerPlan(List<Double> levels, List<Double> lengths, List<Integer> reached, double longest) {
        /** How far a landing's corner posts reach past its outer edge along the tower, m. */
        static final double POSTS = .175;

        /** The station of the near end's landing's outer edge (a tower of one flight has none there: its first foot's). */
        double near() {
            return levels.size() > 1 ? -TOWER_LANDING : 0;
        }

        /** The station of the far end's landing's outer edge. */
        double far() {
            return longest + TOWER_LANDING;
        }

        /** The stations of the tower's ends, its corner posts included. */
        double from() {
            return levels.size() > 1 ? near() - POSTS : 0;
        }

        double to() {
            return far() + POSTS;
        }

        /** Where stop {@code j}'s landing is: +1 at the far end (a flight of lane A reaches it), -1 at the near end (one of lane B). */
        int end(int j) {
            return reached.indexOf(j) % 2 == 0 ? 1 : -1;
        }

        /** Stop {@code j}'s opening onto the structure, {lo, hi} stations: where its landing meets the structure's deck. */
        double[] opening(int j) {
            int f = reached.indexOf(j);
            return f % 2 == 0 ? new double[]{lengths.get(f), far()} : new double[]{near(), 0};
        }

        /** Lane A's first foot (its frame coordinate along the tower) for a tower rising towards {@code sign} whose {@code station} stands at {@code at}. */
        static double foot(double at, int sign, double station) {
            return at - sign * station;
        }
    }

    /**
     * The plan of a stair tower from the ground to each of {@code stops} (deck levels, rising: the structure's decks it
     * serves): each rise split into equal flights of at most {@link #TOWER_RISE}, each flight as long as its treads.
     */
    static TowerPlan towerPlan(double... stops) {
        var levels = new ArrayList<Double>();
        var lengths = new ArrayList<Double>();
        var reached = new ArrayList<Integer>();
        double walk = 0, longest = 0;
        for (int j = 0; j < stops.length; j++) {
            double to = stops[j] + Access.DECK, rise = to - walk;
            int n = (int) Math.ceil(rise / TOWER_RISE - 1e-9);
            for (int k = 1; k <= n; k++) {
                double level = k == n ? stops[j] : walk + rise * k / n - Access.DECK, base = levels.isEmpty() ? 0 : levels.getLast() + Access.DECK;
                levels.add(level);
                lengths.add(Math.ceil((level + Access.DECK - base) / STAIR_RISE - 1e-9) * STAIR_GOING);
                reached.add(k == n ? j : -1);
                longest = Math.max(longest, lengths.getLast());
            }
            walk = to;
        }
        return new TowerPlan(List.copyOf(levels), List.copyOf(lengths), List.copyOf(reached), longest);
    }

    /**
     * A switchback stair tower beside a structure (owner decision 2026-10-18; OSHA 1910.25 and 1910.29) as {@code plan}
     * lays it out: flights {@link #TOWER_FLIGHT} wide on two lanes {@link #TOWER_LANE} apart, their centres on cell
     * centres, lane A's first foot at (x, z) (its across coordinate moved to the cell centre), its flights rising along
     * frame axis {@code axis} (0 or 2) towards {@code sign}, lane B's at {@code side} (±1) across from it rising back from
     * the longest flight's top, the structure beside lane A on the other side. At each turn a landing
     * {@link #TOWER_LANDING} deep across both lanes, a lane's piece from a shorter flight's top on to it (fenced
     * {@link Access#NARROW_BAND} deep, so a player walks between its ends), railed on its outer edges and on the
     * structure's side but at a stop; the top landing over lane A alone. No brackets: posts at the tower's corners (their
     * faces in line with its sides, so the structure's deck runs up to them) and, where {@code beams}, beams under each
     * landing between them carry it. Returns the openings onto the structure (cut into its decks' rails with
     * {@link Access.Line#gap}).
     */
    Tower stairTower(TowerPlan plan, double x, double z, int axis, int sign, int side, boolean beams) {
        boolean alongX = axis == 0;
        double start = alongX ? x : z, cA = Math.floor(alongX ? z : x) + .5, cB = cA + side * TOWER_LANE, h = TOWER_FLIGHT / 2, d = TOWER_LANDING, g = Access.GAP;
        double far = plan.longest(), post = h - .075;
        var levels = plan.levels();
        double highNear = -1, highFar = -1;
        int flights = levels.size();
        for (int f = 0; f < flights; f++) {
            boolean laneA = f % 2 == 0, last = f + 1 == flights, joins = plan.reached().get(f) >= 0;
            double level = levels.get(f), base = f == 0 ? 0 : levels.get(f - 1) + Access.DECK, length = plan.lengths().get(f);
            if (laneA) {
                stair(towerX(alongX, start, sign, 0, cA), towerZ(alongX, start, sign, 0, cA), axis, sign, TOWER_FLIGHT, base, level + Access.DECK);
                if (!last) {
                    platform(landing(alongX, start, sign, side, far, cA - side * h, cB + side * h, 1), level, d + g, Access.RAILED | Access.WALL_EDGE, !joins, true);
                    if (far - length > 1e-6)
                        platform(landing(alongX, start, sign, side, length, cA - side * h, cA + side * h, 1), level, far - length + g, Access.WALL_EDGE | Access.NARROW, !joins, true);
                } else
                    platform(landing(alongX, start, sign, side, length, cA - side * h, cA + side * h, 1), level, far + d - length + g, Access.RAILED | Access.WALL_EDGE | Access.NARROW,
                            !joins, true);
                if (beams) towerBeams(alongX, start, sign, far, far + d + .1, cA - side * post, last ? cA + side * post : cB + side * post, level);
                highFar = level;
            } else {
                stair(towerX(alongX, start, sign, far, cB), towerZ(alongX, start, sign, far, cB), axis, -sign, TOWER_FLIGHT, base, level + Access.DECK);
                platform(landing(alongX, start, sign, side, 0, cA - side * h, cB + side * h, -1), level, d + g, Access.RAILED | Access.WALL_EDGE, !joins, true);
                if (far - length > 1e-6)
                    platform(landing(alongX, start, sign, side, far - length, cB - side * h, cB + side * h, -1), level, far - length + g, Access.WALL_EDGE | Access.NARROW, true, true);
                // At the top the landing's edge over lane A has no flight going on up from it: a handrail closes it.
                if (last) rails(landing(alongX, start, sign, side, -1 + g, cA - side * h, cA + side * h, 1), level, 1, false, false);
                if (beams) towerBeams(alongX, start, sign, 0, -d - .1, cA - side * post, cB + side * post, level);
                highNear = level;
            }
        }
        // The corner posts up past the handrails of each end's highest landing.
        for (int e = 0; e < 2; e++) {
            double high = e == 0 ? highNear : highFar, u = e == 0 ? -d - .1 : far + d + .1;
            if (high < 0) continue;
            for (double c : new double[]{cA - side * post, cB + side * post}) {
                double px = towerX(alongX, start, sign, u, c), pz = towerZ(alongX, start, sign, u, c);
                post(px, pz, 0, high + Access.DECK + Access.RAIL + .1, .15, false);
                // Its base plate, narrower than a column's: the post stands 50 mm inside its cell.
                box(new double[]{px - .115, 0, pz - .115}, new double[]{px + .115, BASE_PLATE, pz + .115}, ALL_FACES & ~4, Material.STEELWORK, false);
            }
        }
        var openings = new ArrayList<double[]>();
        for (int j = 0; plan.reached().contains(j); j++) openings.add(towerSpan(start, sign, plan.opening(j)[0], plan.opening(j)[1]));
        double[] ends = towerSpan(start, sign, plan.from(), plan.to());
        return new Tower(List.copyOf(openings), cA - side * h, ends[0], ends[1]);
    }

    /** A stair tower's frame x at {@code u} along its axis from lane A's first foot (at {@code start}) and {@code c} across. */
    private static double towerX(boolean alongX, double start, int sign, double u, double c) {
        return alongX ? start + sign * u : c;
    }

    private static double towerZ(boolean alongX, double start, int sign, double u, double c) {
        return alongX ? c : start + sign * u;
    }

    /** The frame coordinates {lo, hi} along a stair tower's axis of its stations u0 and u1. */
    private static double[] towerSpan(double start, int sign, double u0, double u1) {
        double a = start + sign * u0, b = start + sign * u1;
        return new double[]{Math.min(a, b), Math.max(a, b)};
    }

    /**
     * A stair tower's landing piece: a run across its lanes from {@code c0} to {@code c1} (from lane A's side towards
     * lane B's), its deck starting at station {@code u} along the tower and reaching towards {@code out} (±1 along the
     * tower's rise of lane A), its wall line {@link Access#GAP} short of u.
     */
    private static Access.Line landing(boolean alongX, double start, int sign, int side, double u, double c0, double c1, int out) {
        double[] across = alongX ? new double[]{0, 0, side} : new double[]{side, 0, 0}, along = alongX ? new double[]{sign * out, 0, 0} : new double[]{0, 0, sign * out};
        double wall = u - out * Access.GAP;
        return new Access.Line(new double[]{towerX(alongX, start, sign, wall, c0), 0, towerZ(alongX, start, sign, wall, c0)}, across, along, Math.abs(c1 - c0));
    }

    /** Beams under a stair tower's landing at {@code level}: across its outer end between the posts at {@code post}, and along its sides at c0 and c1 from its inner edge {@code u}. */
    private void towerBeams(boolean alongX, double start, int sign, double u, double post, double c0, double c1, double level) {
        double y0 = level - .2;
        double[][] boxes = {{post - .075, post + .075, c0 - .075 * Math.signum(c1 - c0), c1 + .075 * Math.signum(c1 - c0)}, {u, post, c0 - .075, c0 + .075}, {u, post, c1 - .075, c1 + .075}};
        for (var b : boxes) {
            double xa = towerX(alongX, start, sign, b[0], b[2]), xb = towerX(alongX, start, sign, b[1], b[3]);
            double za = towerZ(alongX, start, sign, b[0], b[2]), zb = towerZ(alongX, start, sign, b[1], b[3]);
            // With its top: the landing lies between these beams and leaves it open to the climb.
            box(new double[]{Math.min(xa, xb), y0, Math.min(za, zb)}, new double[]{Math.max(xa, xb), level, Math.max(za, zb)}, ALL_FACES, Material.STEELWORK, true);
        }
    }

    /**
     * A pipe davit on a round top deck ({@link Access#davit}), its mast {@code r} from the vertical axis through (x, z) at
     * angle {@code t}, from the deck's walking level {@code base} to {@code top}, its jib to {@code reach} from the axis;
     * the mast collides.
     */
    void davit(double x, double z, double t, double r, double base, double top, double reach) {
        Access.davit(mesh, x, z, t, r, base, top, reach);
        solids.add(Solid.rod(Access.around(x, z, r, t, base), 1, base, top, .1, 0));
    }

    // ---- Heavy vessel parts -----------------------------------------------------------------------------------------

    /** The horizontal unit vector at angle {@code t} (from +x towards +z). */
    static double[] outward(double t) {
        return new double[]{DeterministicMath.cos(t), 0, DeterministicMath.sin(t)};
    }

    /** The horizontal unit vector a quarter turn on from angle {@code t} (towards increasing angle). */
    static double[] tangential(double t) {
        return new double[]{-DeterministicMath.sin(t), 0, DeterministicMath.cos(t)};
    }

    /**
     * A skirt's foot on grade as a drum's or a column's (ShapeRasterizer's skirt base; owner report 2026-10-25: the
     * reactors' skirts in line with theirs): the base plate {@link EquipmentShape#PLATE} thick under the skirt of outer
     * radius {@code r} round the vertical axis through (x, z), {@code n} sides, its ring {@link EquipmentShape#BASE_RING}
     * proud, and the anchor chairs on it ({@link EquipmentShape#CHAIR} square, a drum's count for {@code diameter}), none
     * in an opening reaching down to them; an open skirt's floor plate inside. Openings as {@link #skirt}'s.
     */
    void baseRing(double x, double z, double r, double diameter, int n, double[]... openings) {
        baseRing(x, z, r, diameter, n, Double.POSITIVE_INFINITY, openings);
    }

    /**
     * {@link #baseRing(double, double, double, double, int, double[]...)} with its ring within {@code reach} of the axis (a
     * batch still's skirt, clear of its corner blocks; a still's pot is under 1.5 m, so it has no chairs).
     */
    void baseRing(double x, double z, double r, double diameter, int n, double reach, double[]... openings) {
        double plate = EquipmentShape.PLATE, ring = Math.min(EquipmentShape.BASE_RING, reach - r), chair = EquipmentShape.CHAIR;
        mesh.ring(Frame.of(new double[]{x, 0, z}, 1, 1), openings.length > 0 ? 0 : r - EquipmentShape.SKIRT_WALL, r + ring, 0, plate, n, 2, Material.SUPPORT);
        int chairs = EquipmentShape.anchorChairs(diameter);
        for (int k = 0; k < chairs; k++) {
            double t = 2 * Math.PI * (k + .5) / chairs;
            boolean open = false;
            for (var o : openings) open |= o[2] < plate + chair && apart(t, o[0]) < DeterministicMath.asin(Math.min(1, o[1] / r)) + chair / r;
            if (!open)
                mesh.block(Access.around(x, z, r + ring / 2, t, plate + chair / 2), scale(outward(t), ring / 2), new double[]{0, chair / 2, 0}, scale(tangential(t), chair / 2),
                        Material.SUPPORT);
        }
    }

    /**
     * A skirt as a drum's or a column's (owner report 2026-10-25: the reactors' skirts in line with theirs): a steel
     * plate {@link EquipmentShape#SKIRT_WALL} through, of outer radius {@code r} round the vertical axis through (x, z),
     * from grade to {@code y1}, {@code n} sides, in the structure's paint. Cut through over each of {@code openings}
     * ({centre angle, half width (m), sill, head}): a slot or a bay, the skirt's inside face and the cut's sill, head and
     * jambs drawn; closed, its inside is never seen and is not drawn. It collides solid, as a drum's, unless an opening
     * reaches grade (a bay one walks into), then as drawn.
     */
    void skirt(double x, double z, double r, double y1, int n, double[]... openings) {
        n = mesh.detail().sides(n);
        double[] axis = {x, 0, z}, up = {0, 1, 0}, down = {0, -1, 0};
        var outside = new Radial(axis, up);
        var inside = new Inward(axis, up);
        double ri = r - EquipmentShape.SKIRT_WALL;
        boolean open = openings.length > 0, bay = false;
        for (var o : openings) bay |= o[2] <= 0;
        openSkirt |= open;
        var cut = new double[n][];
        for (int i = 0; i < n; i++) {
            double mid = 2 * Math.PI * (i + .5) / n;
            for (var o : openings) if (apart(mid, o[0]) < DeterministicMath.asin(Math.min(1, o[1] / r))) cut[i] = o;
        }
        for (int i = 0; i < n; i++) {
            double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
            var o = cut[i];
            for (var span : o == null ? List.of(new double[]{0, y1}) : List.of(new double[]{0, o[2]}, new double[]{o[3], y1})) {
                if (span[1] - span[0] < 1e-9) continue;
                mesh.add(List.of(Access.around(x, z, r, a0, span[0]), Access.around(x, z, r, a1, span[0]), Access.around(x, z, r, a1, span[1]), Access.around(x, z, r, a0, span[1])),
                        new double[]{x, (span[0] + span[1]) / 2, z}, outside, Material.SUPPORT, null, null);
                if (open)
                    mesh.add(List.of(Access.around(x, z, ri, a0, span[0]), Access.around(x, z, ri, a1, span[0]), Access.around(x, z, ri, a1, span[1]), Access.around(x, z, ri, a0, span[1])),
                            Access.around(x, z, 2 * r, (a0 + a1) / 2, (span[0] + span[1]) / 2), inside, Material.SUPPORT, null, null);
            }
            if (o != null) {
                // The cut's head, and its sill where it stands off the ground.
                mesh.flat(List.of(Access.around(x, z, ri, a0, o[3]), Access.around(x, z, ri, a1, o[3]), Access.around(x, z, r, a1, o[3]), Access.around(x, z, r, a0, o[3])), down,
                        Material.SUPPORT);
                if (o[2] > 0)
                    mesh.flat(List.of(Access.around(x, z, r, a0, o[2]), Access.around(x, z, r, a1, o[2]), Access.around(x, z, ri, a1, o[2]), Access.around(x, z, ri, a0, o[2])), up,
                            Material.SUPPORT);
            }
            var before = cut[(i + n - 1) % n];
            if (o == before) continue;
            // A jamb at this facet's edge facing into each opening it ends.
            for (var j : new double[][]{o, before}) {
                if (j == null) continue;
                double[] facing = j == o ? tangential(a0) : neg(tangential(a0));
                mesh.flat(List.of(Access.around(x, z, ri, a0, j[2]), Access.around(x, z, r, a0, j[2]), Access.around(x, z, r, a0, j[3]), Access.around(x, z, ri, a0, j[3])), facing,
                        Material.SUPPORT);
            }
        }
        if (!bay) {
            solids.add(Solid.rod(axis, 1, 0, y1, r, 0));
            return;
        }
        // Each run of facets alike (one opening, or none): whole where uncut, under the sill and over the head where cut.
        int first = 0;
        while (first < n && cut[first] == cut[(first + n - 1) % n]) first++;
        for (int done = 0, i = first % n; done < n; ) {
            int run = 1;
            while (done + run < n && cut[(i + run) % n] == cut[i]) run++;
            double from = 2 * Math.PI * i / n, to = 2 * Math.PI * (i + run) / n;
            var o = cut[i];
            if (o == null) solids.add(Solid.ring(x, z, 0, y1, ri, r, from, to));
            else {
                if (o[2] > 0) solids.add(Solid.ring(x, z, 0, o[2], ri, r, from, to));
                solids.add(Solid.ring(x, z, o[3], y1, ri, r, from, to));
            }
            done += run;
            i = (i + run) % n;
        }
    }

    /**
     * A heavy flange pair's studs round the vertical axis through (x, z) on the bolt circle {@code circle}: nuts under the
     * lower flange's face {@code low} and over the upper's {@code high}, with the studs' ends past them; 12 to 24 of them
     * by the line {@code p} (ASME B16.5 Class 2500).
     */
    void studs(double x, double z, double circle, double low, double high, double p) {
        studs(mesh.pipework(), x, z, circle, low, high, p < .25 ? 12 : p < .45 ? 16 : p < .65 ? 20 : 24, Math.max(.02, .16 * p));
    }

    /** {@code count} studs {@code d} across on a heavy flange pair's bolt circle, as {@link #studs(double, double, double, double, double, double)}. */
    void studs(double x, double z, double circle, double low, double high, int count, double d) {
        studs(mesh, x, z, circle, low, high, count, d);
    }

    private static void studs(Mesh mesh, double x, double z, double circle, double low, double high, int count, double d) {
        double nut = Math.max(Mesh.MIN_NUT, 1.6 * d) / Math.sqrt(3);
        for (int k = 0; k < count; k++) {
            double t = 2 * Math.PI * (k + .5) / count;
            for (int s = -1; s <= 1; s += 2) {
                var f = new Frame(Access.around(x, z, circle, t, s < 0 ? low : high), new double[]{0, s, 0}, new double[]{0, 0, 1});
                mesh.nut(f, nut, 0, d, 6, Material.BOLT);
                if (mesh.detail().full() && d >= .04) mesh.cylinder(f, d / 2, d, 1.5 * d, 6, Material.BOLT);
            }
        }
    }

    /**
     * A heavy flange pair across a straight line at {@code station} along frame {@code f} (its axis along the line): two
     * flanges 1.9 times the line {@code od} across, each 0.3 od thick with a 0.01 m joint, and the nuts of 8 to 16 studs
     * on their outer faces (a hydroprocessing reactor's Class 2500 ring-joint flanges).
     */
    void heavyJoint(Frame f, double od, double station) {
        var pipework = mesh.pipework();
        double rf = .95 * od, tf = Math.max(.03, .3 * od), gap = .01;
        int n = sides(2 * rf), count = od < .3 ? 8 : od < .6 ? 12 : 16;
        pipework.cylinder(f, rf, station - gap / 2 - tf, station - gap / 2, n, Material.FLANGE);
        pipework.cylinder(f, rf, station + gap / 2, station + gap / 2 + tf, n, Material.FLANGE);
        double d = Math.max(.02, .12 * od), nut = Math.max(Mesh.MIN_NUT, 1.6 * d) / Math.sqrt(3), circle = (od / 2 + .05 + rf) / 2;
        if (rf - od / 2 - .05 < 1.6 * d) return;
        var axis = f.axis();
        for (int k = 0; k < count; k++) {
            double t = 2 * Math.PI * (k + .5) / count;
            for (int s = -1; s <= 1; s += 2)
                pipework.flangeNut(new Frame(f.at(t, circle, station + s * (gap / 2 + tf)), s < 0 ? neg(axis) : axis, f.ref()), nut, 0, d, 6, Material.BOLT);
        }
    }

    // ---- Line fittings ----------------------------------------------------------------------------------------------

    /** The thickness of a line valve's flanges ({@link #valve}). */
    static final double VALVE_FLANGE = .04;

    /**
     * A control valve on a vertical line of radius {@code r} at (x, y, z): a cast body between two flanges, its yoke out
     * along the horizontal unit vector {@code out} to the diaphragm actuator (a quench valve station, an actuated ball
     * valve). Its body collides; its yoke and actuator do not (owner, 2026-12-25: they block the way). Returns the top flange
     * height for the pipe leaving it.
     */
    double valve(double x, double y, double z, double r, double[] out) {
        var pipework = mesh.pipework();
        var up = Frame.of(new double[]{x, 0, z}, 1, 1);
        double body = 1.6 * r + .03, fr = Math.max(body + .02, PipeSizes.flange(2 * r) / 2), cap = .1 + r;
        pipework.cylinder(up, body, y - body, y + body, 12, Material.VALVE_BODY);
        pipework.cylinder(up, fr, y - body - VALVE_FLANGE, y - body, 12, Material.FLANGE);
        pipework.cylinder(up, fr, y + body, y + body + VALVE_FLANGE, 12, Material.FLANGE);
        double[] c0 = {x + out[0] * body, y, z + out[2] * body}, c1 = {x + out[0] * (body + .25), y, z + out[2] * (body + .25)};
        mesh.bar(c0, c1, .04, new double[]{0, 1, 0}, Material.ACTUATOR);
        var f = new Frame(c1, out, new double[]{0, 1, 0});
        mesh.cylinder(f, cap, 0, .1, 12, Material.ACTUATOR);
        mesh.cylinder(f, .04, .1, .16, 8, Material.ACTUATOR);
        solids.add(span(new double[]{x - body, y - body, z - body}, new double[]{x + body, y + body, z + body}));
        return y + body + VALVE_FLANGE;
    }

    /**
     * A thermowell on a round body (radius {@code r} about the vertical axis through (x, z)) at angle {@code t} and height
     * {@code y}: a short stub and its junction head; it collides.
     */
    void thermowell(double x, double z, double r, double t, double y) {
        mesh.cylinder(new Frame(Access.around(x, z, r - .02, t, y), outward(t), new double[]{0, 1, 0}), .03, 0, .14, 8, Material.FLANGE);
        mesh.block(Access.around(x, z, r + .19, t, y), scale(outward(t), .07), new double[]{0, .08, 0}, scale(tangential(t), .07), Material.MOTOR);
        solids.add(span(Access.around(x, z, r, t, y - .08), Access.around(x, z, r + .26, t, y + .08)));
    }

    /**
     * A concentric reducer from radius {@code r0} at {@code start} along the unit vector {@code dir} to {@code r1},
     * {@code length} on, {@code sides} facets; when {@code solid} (dir along a frame axis) it collides as a rod of the
     * larger radius. Returns its far end.
     */
    double[] reducer(double[] start, double[] dir, double r0, double r1, double length, int sides, Material material, boolean solid) {
        double[] ref = Math.abs(dir[1]) < .9 ? new double[]{0, 1, 0} : new double[]{1, 0, 0}, end = plus(start, scale(dir, length));
        boolean was = mesh.run(true);
        mesh.frustum(new Frame(start, dir, unit(cross(dir, ref))), r0, r1, 0, length, sides, material);
        mesh.run(was);
        if (solid) {
            int axis = Math.abs(dir[0]) > .9 ? 0 : Math.abs(dir[1]) > .9 ? 1 : 2;
            double[] centre = start.clone();
            centre[axis] = 0;
            solids.add(Solid.rod(centre, axis, Math.min(start[axis], end[axis]), Math.max(start[axis], end[axis]), Math.max(r0, r1), 0));
        }
        return end;
    }

    /** The axis-aligned box spanned by two corners in any order, a solid. */
    static Solid span(double[] p, double[] q) {
        return Solid.box(new double[]{Math.min(p[0], q[0]), Math.min(p[1], q[1]), Math.min(p[2], q[2])}, new double[]{Math.max(p[0], q[0]), Math.max(p[1], q[1]), Math.max(p[2], q[2])});
    }

    /** A square bar with selected end faces, buried ends needing no polygons, and the oriented collision box of its section when {@code solid}. */
    void bar(double[] a, double[] b, double width, double[] up, int ends, Material material, boolean solid) {
        mesh.bar(a, b, width, up, ends, material);
        if (!solid) return;
        var axis = sub(b, a);
        double length = Math.sqrt(dot(axis, axis));
        if (length < EPS) return;
        var dir = scale(axis, 1 / length);
        var side = cross(dir, up);
        if (dot(side, side) < EPS) side = cross(dir, Math.abs(dir[0]) < .9 ? new double[]{1, 0, 0} : new double[]{0, 1, 0});
        side = unit(side);
        var normal = cross(side, dir);
        double h = width / 2;
        solids.add(Solid.block(scale(plus(a, b), .5), scale(dir, length / 2), scale(side, h), scale(normal, h)));
    }

    /** An axis-aligned box, every face drawn; {@code solid} for one a player collides with. */
    void box(double[] lo, double[] hi, Material material, boolean solid) {
        box(lo, hi, ALL_FACES, material, solid);
    }

    /** An axis-aligned box drawn with {@code faces} (bits -x, +x, -y, +y, -z, +z: one standing on a slab hides its underside); {@code solid} for one a player collides with. */
    void box(double[] lo, double[] hi, int faces, Material material, boolean solid) {
        box(mesh, lo, hi, faces, material, solid);
    }

    /** A header, bundle or fitting drawn with a rectangular section. */
    void pipeBox(double[] lo, double[] hi, Material material, boolean solid) {
        box(mesh.pipework(), lo, hi, ALL_FACES, material, solid);
    }

    void box(Mesh mesh, double[] lo, double[] hi, int faces, Material material, boolean solid) {
        mesh.box(lo, hi, faces, material);
        if (solid) solids.add(Solid.box(lo.clone(), hi.clone()));
    }

    /**
     * A steel column of square {@code section} at (x, z) from {@code y0} (the ground, a slab: its foot hidden) to {@code y1};
     * it collides. Where {@code plate}, it stands on a base plate {@link #BASE_PLATE} thick and 0.06 m wider each side
     * (its anchor bolts' room) at y0.
     */
    void post(double x, double z, double y0, double y1, double section, boolean plate) {
        double h = section / 2, foot = plate ? y0 + BASE_PLATE : y0;
        if (plate) box(new double[]{x - h - .06, y0, z - h - .06}, new double[]{x + h + .06, foot, z + h + .06}, ALL_FACES & ~4, Material.STEELWORK, false);
        if (y1 > foot + 1e-6) box(new double[]{x - h, foot, z - h}, new double[]{x + h, y1, z + h}, ALL_FACES & ~4, Material.STEELWORK, true);
    }

    /** A column's base plate's thickness, m. */
    static final double BASE_PLATE = .03;

    /** A steel beam filling the box (lo, hi); it collides. Its top shows at the edge of the deck it carries ({@link Access#FLUSH}) and in the deck's openings. */
    void beam(double[] lo, double[] hi) {
        box(lo, hi, ALL_FACES, Material.STEELWORK, true);
    }

    void segment(double[] p, double[] q) {
        edges.add(new double[]{p[0], p[1], p[2], q[0], q[1], q[2]});
    }

    static int sides(double od) {
        return Math.max(12, PipeSizes.sides(od));
    }

    /** The sides of a built-in tube of radius {@code r}: 6 under 0.05 m, else 12 (a {@link TubeSupport} on it takes the same). */
    static int tubeSides(double r) {
        return r < .05 ? 6 : 12;
    }

    // ---- Port valves (batch 2026-12-09-boiler-revision: shared by the desalter, the shell boiler and the kettle) ----

    /**
     * Each nozzle's own built-in line by its role: the solids of the port valves drawn on it, which its neck at its largest
     * pipe is drawn over and need not clear (as a desalter's, owner decision 2026-11-27, "Keep 0.8 m").
     */
    final Map<Role, List<Solid>> lineParts = new java.util.EnumMap<>(Role.class);

    /** Draws {@code part} as nozzle role {@code role}'s own line: the solids it adds are that line's ({@link #lineParts}). */
    void ownLine(Role role, Runnable part) {
        int from = solids.size();
        part.run();
        lineParts.computeIfAbsent(role, r -> new ArrayList<>()).addAll(solids.subList(from, solids.size()));
    }

    /** The gap a built-in valve's casting keeps from the line's elbow and face flange, and from the vessel, m. */
    static final double VALVE_GAP = .02;

    /**
     * A built-in control valve (the desalter's D5; the shell boiler's and the kettle's port valves, batch 2026-12-09-boiler-revision): the game's pressure-control casting ({@link ValveGeometry#pressureOnPipe}), its centre
     * {@code centre} on a line of outside {@code od} facing {@code facing} (a {@link LineGeometry#STEPS} index), its stem
     * up. It collides as two boxes, the body and the actuator.
     */
    record ControlValve(double[] centre, double od, int facing) {
        LineGeometry.Key key() {
            return new LineGeometry.Key(TopologyCompiler.Kind.VALVE, facing, 0, PipeSizes.code(od), 0, 0, false);
        }

        /** The transform that places the casting's unit cell: its centre at {@link #centre}. */
        Mesh.Transform place() {
            return new Mesh.Transform(Mesh.Transform.IDENTITY.matrix(), new double[]{centre[0] - .5, centre[1] - .5, centre[2] - .5});
        }

        /**
         * The casting's size on a line of outside {@code od}, m: {body radius about the line, body half length along it,
         * the actuator's cap over the line's centre, the actuator's half width across its stem}.
         */
        static double[] size(double od) {
            double[] body = ValveGeometry.pressureBodySize(od);
            double[][] outline = ValveGeometry.pressureOutline(od);
            double across = 0;
            for (var point : outline) if (point[0] > body[0]) across = Math.max(across, point[1]);
            return new double[]{body[0], body[1], outline[outline.length - 1][0], across};
        }

        void draw(ProcessUnit u, Material cover) {
            var was = u.mesh.transform();
            u.mesh.transform(was.after(place()));
            ValveGeometry.pressureOnPipe(u.mesh, key(), cover);
            // Its data gland on the positioner (D6, O9): the desalter's one data port carries the valve's channels.
            ValveGeometry.gland(u.mesh, key());
            u.mesh.transform(was);
            int axis = (facing & ~1) == 4 ? 0 : (facing & ~1) == 2 ? 2 : 1;
            double[] body = ValveGeometry.pressureBodySize(od), size = size(od);
            double cap = size[2], across = size[3];
            double[] lo = new double[3], hi = new double[3], alo = new double[3], ahi = new double[3];
            for (int i = 0; i < 3; i++) {
                double half = i == axis ? body[1] : body[0];
                lo[i] = centre[i] - half;
                hi[i] = centre[i] + half;
                alo[i] = i == 1 ? centre[1] + body[0] : centre[i] - across;
                ahi[i] = i == 1 ? centre[1] + cap : centre[i] + across;
            }
            u.solids.add(span(lo, hi));
            u.solids.add(span(alo, ahi));
        }
    }

    /**
     * A steam stop valve on the vertical line through (a, z) at height {@code yv} (a crown valve, as on a shell boiler's top): a globe body
     * round the line between its flanges, the bonnet out along +x on a yoke to the handwheel, whose rim stands across x. Its
     * body collides; its yoke and handwheel do not, as {@link #valve}'s.
     */
    static void stopValve(ProcessUnit u, double a, double yv, double z, double od) {
        double rl = od / 2, body = 1.5 * rl + .04, fr = Math.max(body + .02, PipeSizes.flange(od) / 2);
        var up = Frame.of(new double[]{a, 0, z}, 1, 1);
        var pipework = u.mesh.pipework();
        pipework.cylinder(up, body, yv - body, yv + body, 12, Material.VALVE_BODY);
        pipework.cylinder(up, fr, yv - body - .04, yv - body, 12, Material.FLANGE);
        pipework.cylinder(up, fr, yv + body, yv + body + .04, 12, Material.FLANGE);
        // The bonnet and the yoke out along +x, the stem to the handwheel.
        var out = new Frame(new double[]{a, yv, z}, new double[]{1, 0, 0}, new double[]{0, 1, 0});
        double bonnet = .6 * body, reach = body + .15 + .3 * rl, wheel = .12 + .5 * rl;
        u.mesh.cylinder(out, bonnet, body - .02, body + .1, 10, Material.VALVE_BODY);
        u.mesh.bar(new double[]{a + body + .1, yv + .5 * bonnet, z}, new double[]{a + reach, yv + .5 * bonnet, z}, .03, new double[]{0, 0, 1}, Material.STEELWORK);
        u.mesh.bar(new double[]{a + body + .1, yv - .5 * bonnet, z}, new double[]{a + reach, yv - .5 * bonnet, z}, .03, new double[]{0, 0, 1}, Material.STEELWORK);
        u.mesh.cylinder(out, .02, body + .1, reach + .06, 6, Material.SHAFT);
        u.mesh.ring(out, wheel - .025, wheel, reach + .04, reach + .07, 12, 3, Material.STEELWORK);
        for (int k = 0; k < 3; k++) {
            double t = 2 * Math.PI * k / 3;
            u.mesh.bar(new double[]{a + reach + .055, yv, z}, new double[]{a + reach + .055, yv + (wheel - .02) * DeterministicMath.cos(t), z + (wheel - .02) * DeterministicMath.sin(t)}, .02,
                    new double[]{1, 0, 0}, Material.STEELWORK);
        }
        u.solids.add(span(new double[]{a - body, yv - body, z - body}, new double[]{a + body, yv + body, z + body}));
    }
}
