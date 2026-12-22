package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Nozzle;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Ring;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;
import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.ArrayList;
import java.util.List;

import static com.wormzjl.icheme.science.equipment.Access.around;
import static com.wormzjl.icheme.science.equipment.HydroprocessingParts.*;
import static com.wormzjl.icheme.science.equipment.Mesh.*;
import static com.wormzjl.icheme.science.equipment.ProcessUnit.outward;
import static com.wormzjl.icheme.science.equipment.ProcessUnit.tangential;

/**
 * A refinery hot-wall trickle-bed reactor (hydrotreater, hydrocracker; owner request 2026-10-18, NEW_UNITS_PLAN.md, form
 * logged from {@code NEW_UNITS_SURVEY_HYDROPROCESSING.md} section 1): oil runs down over fixed catalyst beds with hydrogen,
 * cold hydrogen quenching the flow between beds. Sizes: the pilot ones, 0.4, 0.6 and 0.8 m, hung in a steel frame
 * ({@link PilotReactorLook}; all below is the large look); inside diameter D 1 to 5 m in 0.5 m steps (forged reactors reach
 * 5.5 m, L&T; the GE Massa hydrocracker is 5.5 m by 42 m), 1 to 4 beds; the skirt from grade to the bottom
 * tangent, {@link #minSupport} at least.
 *
 * <p>Proportions (survey): wall t = 0.05 D (0.03 m at least), insulation 0.1 + 0.02 D under aluminium cladding; bed
 * Hb = min(1.2 D + 1, 7), quench zone Zq = 1 + 0.1 D, top zone (inlet diffuser and distributor tray) Zt = 0.8 + 0.1 D,
 * T/T = Zt + N Hb + (N - 1) Zq; hemispherical heads at every size (at 50 to 200 bar t ≈ PR/(S - 0.6P) makes them the
 * norm). Drawn, outside in: the clad shell with flashing bands every 3.5 m (a band a fitting would cross left out) and its
 * clad top head; the forged top nozzle with its Class 2500 ring-joint flange pair and studs (the signature,
 * {@link HydroprocessingParts#topNozzle}), the elbow to the front and the hydrogen tee; the square top deck at the top tangent (1.2 m beyond
 * the cladding, the room a caged ladder's exit needs; survey about 1 m beyond the OD) on girders 0.3 + 0.04 D deep, the
 * caged ladder coming up through it at the back, with its handrail and a pipe davit reaching over the nozzle
 * ({@link HydroprocessingParts#topDeck}); a platform ring 1.2 m under each quench injection with the quench riser's control valve 0.8 m over
 * its deck, part rings resting climbs over 9 m ({@link Access#climbs}), none on the bottom tangent, those under it laid
 * round the skirt on their brackets; caged ladders alternating between the back and the right
 * ({@link ProcessUnit#ringAccess}); the quench trunk up the left side, its ring header round the front left under the
 * lowest platform and a riser per quench zone to its nozzle; a thermowell at the top, middle and bottom of each bed; two
 * lifting trunnions (0.15 D across, 0.12 D proud) under the top deck's girders; the skirt (the shell's OD) as a column's,
 * on grade on its base ring and anchor chairs, with a column's slots at the quarters but the effluent's, the effluent's
 * sleeve and a 45° catalyst dump nozzle at the front right, blind-flanged (owner report 2026-10-25: in line with the
 * drums' and columns' skirts).
 *
 * <p>Nozzles: FEED (oil and hydrogen mixed, 0.15 D, 0.15 to 1 m) leaves the elbow's run to the front above the top deck's
 * handrail; HYDROGEN (0.1 D) leaves the tee on that run to the left; both faces stand at the top deck's edge. EFFLUENT
 * (0.15 D) from the bottom head's centre turns inside the skirt and leaves through it 1.5 m over grade, to the front or
 * the side the player turns it to ({@link #outlets}, owner request 2026-10-25); QUENCH (0.05 D, 0.1 m at least) leaves
 * the foot of the quench trunk to the left at the same height (real plants mix the hydrogen upstream; the tee gives it a
 * port of its own, survey Q2), or to the front where the effluent leaves to the left: the trunk, its header and the
 * risers give way, mirrored about the front-left diagonal, so they keep the quarter between the front and the left, which
 * no platform's part ring, ladder, thermowell or dump nozzle takes. A single bed has no quench zone: its riser trims the
 * inlet in the top zone.
 */
public final class TrickleBedReactorDesign extends UnitDesign {
    private static final double[] UP = {0, 1, 0};

    static double wall(double d) {
        return Math.max(.03, .05 * d);
    }

    static double bed(double d) {
        return Math.min(1.2 * d + 1, 7);
    }

    static double quenchZone(double d) {
        return 1 + .1 * d;
    }

    static double topZone(double d) {
        return .8 + .1 * d;
    }

    static double tangentLength(double d, int beds) {
        return topZone(d) + beds * bed(d) + (beds - 1) * quenchZone(d);
    }

    /** Catalyst in the beds, m³. */
    static double catalyst(double d, int beds) {
        return beds * bed(d) * Math.PI * d * d / 4;
    }

    /**
     * The zone under a distributor that only redistributes the liquid (no quench injected), m (plan W1.5): a redistribution
     * tray and its vapour space, where an injecting distributor takes {@link #quenchZone}.
     */
    static final double REDISTRIBUTION_ZONE = .4;

    /**
     * The quench ring header's clearances, m: over the port row its trunk leaves, and under the first platform. The header
     * stands between them, and a stated shape's least support ({@link #leastSupport}) keeps room for both.
     */
    static final double HEADER_OVER_PORT = .9, HEADER_UNDER_DECK = .9;

    /**
     * The pilot sizes below the 1 m grid, m (plan T11; batch 2026-12-12-reactor-shape-fields, W1.4): their look is
     * {@link PilotReactorLook}'s, a flanged vessel hung in an open steel frame. From 1 m up every size, row and layout is the
     * grid's, as before them.
     */
    static final List<Double> PILOT_SIZES = List.of(.4, .6, .8);

    /** Whether inside diameter {@code d} is a pilot size, drawn by {@link PilotReactorLook}. */
    static boolean pilot(double d) {
        return d < 1 - 1e-9;
    }

    @Override
    public List<Double> smallSizes() {
        return PILOT_SIZES;
    }

    /**
     * What the fluid engine reads of a trickle-bed reactor's shape (batch 2026-12-11-catalyst-trickle-bed, W2.1): each zone's
     * height, m, top first; whether the distributor under each zone but the last injects quench; each thermowell's zone (from
     * 0, top first) and its depth below that zone's top, m. A thermowell above the top zone's catalyst reads its top (depth 0);
     * one in a distributor's gap or below a zone's catalyst belongs to the zone above it, deeper than its height (it reads the
     * zone's outlet). Pilot sizes alike: their look reads the same layout.
     */
    public record Layout(double[] zoneHeights, boolean[] injects, int[] wellZones, double[] wellDepths) {
    }

    /** {@code shape}'s {@link Layout}. */
    public static Layout layout(EquipmentShape shape) {
        var z = Zones.of(shape);
        double top = z.tangent(), bottom = 0;
        double[] wells = z.wells(top, bottom);
        var zones = new int[wells.length];
        var depths = new double[wells.length];
        for (int w = 0; w < wells.length; w++) {
            int b = 1;
            while (b < z.beds() && wells[w] < z.zoneTop(top, b + 1)) b++;
            zones[w] = b - 1;
            depths[w] = Math.max(0, z.zoneTop(top, b) - wells[w]);
        }
        return new Layout(z.heights().clone(), z.injects().clone(), zones, depths);
    }

    /**
     * The vessel's vertical layout, read from its shape (shape fields 21, W1.5), in metres above the bottom tangent line:
     * the tangent length, the top zone's height, each zone's top and bottom (zone 1 the top one), each distributor's height
     * (the one under zone {@code k} at index {@code k - 1}, the middle of its zone) and whether it injects quench, the
     * thermowells, each zone's catalyst volume, m³. A zone's height is the height its catalyst fills (plan T14, T15: the
     * inert layers are no zone). With no stated zones and every distributor injecting ({@code computed}) every figure is
     * the one before the fields, by the same expressions in the same order; the drawing evaluates them from its own top
     * tangent ({@link #zoneTop(double, int)}, {@link #distributor(double, int)}, {@link #wells(double, double)}) so its
     * heights are those of before the fields to the bit. Free of drawing state: the pilot look reads the same record.
     */
    record Zones(double diameter, double topZone, double tangent, double[] heights, double[] quench, boolean[] injects,
                 List<Double> stated, boolean computed) {
        static Zones of(EquipmentShape shape) {
            return of(shape.diameter(), (int) shape.tangentLength(), shape.zoneHeights(), shape.thermowells(), shape.quenchMask());
        }

        /** A reactor of inside diameter {@code d} and {@code beds} beds with nothing stated. */
        static Zones of(double d, int beds) {
            return of(d, beds, List.of(), List.of(), EquipmentShape.ALL_QUENCH);
        }

        static Zones of(double d, int beds, List<Double> zones, List<Double> wells, int mask) {
            boolean computed = zones.isEmpty() && mask == EquipmentShape.ALL_QUENCH;
            var heights = new double[beds];
            var quench = new double[beds - 1];
            var injects = new boolean[beds - 1];
            for (int b = 0; b < beds; b++) heights[b] = zones.isEmpty() ? bed(d) : zones.get(b);
            for (int k = 0; k < beds - 1; k++) {
                injects[k] = (mask >> k & 1) != 0;
                quench[k] = injects[k] ? quenchZone(d) : REDISTRIBUTION_ZONE;
            }
            double tangent;
            if (computed) tangent = tangentLength(d, beds);
            else {
                tangent = TrickleBedReactorDesign.topZone(d);
                for (double h : heights) tangent += h;
                for (double q : quench) tangent += q;
            }
            return new Zones(d, TrickleBedReactorDesign.topZone(d), tangent, heights, quench, injects, List.copyOf(wells), computed);
        }

        int beds() {
            return heights.length;
        }

        /** The top of zone {@code b} (from 1, top first), m, under a top tangent line at {@code top}. */
        double zoneTop(double top, int b) {
            if (computed) return top - topZone - (b - 1) * (bed(diameter) + quenchZone(diameter));
            double y = top - topZone;
            for (int j = 0; j < b - 1; j++) y -= heights[j] + quench[j];
            return y;
        }

        /** The bottom of zone {@code b}, m, under a top tangent line at {@code top}. */
        double zoneBottom(double top, int b) {
            return zoneTop(top, b) - heights[b - 1];
        }

        /** The distributor under zone {@code k} (from 1, the middle of its zone), m, under a top tangent line at {@code top}. */
        double distributor(double top, int k) {
            if (computed) return top - topZone - k * bed(diameter) - (k - .5) * quenchZone(diameter);
            return zoneBottom(top, k) - quench[k - 1] / 2;
        }

        /** The distributors that inject quench, by the zone over each (from 1), rising order of index. */
        int[] injecting() {
            int count = 0;
            for (boolean i : injects) if (i) count++;
            var out = new int[count];
            for (int k = 1, i = 0; k < beds(); k++) if (injects[k - 1]) out[i++] = k;
            return out;
        }

        /**
         * The thermowells' heights, m, under a top tangent line at {@code top} over a bottom one at {@code bottom}: the
         * stated ones over the bottom tangent, else a thermowell at the top, middle and bottom of each zone.
         */
        double[] wells(double top, double bottom) {
            if (!stated.isEmpty()) {
                var out = new double[stated.size()];
                for (int i = 0; i < out.length; i++) out[i] = bottom + stated.get(i);
                return out;
            }
            var out = new double[3 * beds()];
            for (int b = 1; b <= beds(); b++) {
                double zoneTop = zoneTop(top, b), h = heights[b - 1];
                out[3 * b - 3] = zoneTop - .3;
                out[3 * b - 2] = zoneTop - h / 2;
                out[3 * b - 1] = zoneTop - h + .3;
            }
            return out;
        }

        /** Each zone's catalyst, m³: its height over the shell's cross-section. */
        double[] volumes() {
            var out = new double[beds()];
            for (int b = 0; b < out.length; b++) out[b] = heights[b] * Math.PI * diameter * diameter / 4;
            return out;
        }

        /** The catalyst in every zone, m³. */
        double catalyst() {
            if (computed) return TrickleBedReactorDesign.catalyst(diameter, beds());
            double sum = 0;
            for (double v : volumes()) sum += v;
            return sum;
        }
    }

    /**
     * Checks a trickle-bed reactor's stated fields (shape fields 21) against its inside diameter {@code d} and its bed count:
     * as many zones as beds, each {@link EquipmentShape#MIN_ZONE_HEIGHT} to {@link EquipmentShape#MAX_ZONE_HEIGHT} m; a
     * quench mask of {@link EquipmentShape#ALL_QUENCH}'s bits with every bit past the last distributor set; at most
     * {@link EquipmentShape#MAX_THERMOWELLS} thermowells, each inside the tangent length the zones give. Throws
     * {@link IllegalArgumentException} with the reason.
     */
    static void checkStated(double d, int beds, List<Double> zones, List<Double> wells, int mask) {
        if (!zones.isEmpty() && zones.size() != beds)
            throw new IllegalArgumentException("A trickle-bed reactor states a zone for each of its " + beds + " beds, not " + zones.size());
        for (double h : zones)
            if (!(h >= EquipmentShape.MIN_ZONE_HEIGHT && h <= EquipmentShape.MAX_ZONE_HEIGHT))
                throw new IllegalArgumentException("A zone is " + EquipmentShape.MIN_ZONE_HEIGHT + " to " + EquipmentShape.MAX_ZONE_HEIGHT + " m high, not " + h);
        int unused = EquipmentShape.ALL_QUENCH & ~((1 << beds - 1) - 1);
        if (mask < 0 || mask > EquipmentShape.ALL_QUENCH || (mask & unused) != unused)
            throw new IllegalArgumentException("A quench mask has a bit for each of the " + (beds - 1) + " distributors and the rest set, not " + mask);
        if (wells.size() > EquipmentShape.MAX_THERMOWELLS)
            throw new IllegalArgumentException("A trickle-bed reactor has at most " + EquipmentShape.MAX_THERMOWELLS + " thermowells, not " + wells.size());
        double tangent = Zones.of(d, beds, zones, List.of(), mask).tangent();
        for (double h : wells)
            if (!(h >= 0 && h <= tangent))
                throw new IllegalArgumentException("A thermowell stands 0 to " + tangent + " m over the bottom tangent line, not " + h);
    }

    TrickleBedReactorDesign() {
        // Computed in its overrides: minSupport.
        // Layout 2 kept (shape fields 21, W1): a shape with nothing stated lays the cells, box and nozzles it laid; a stated
        // field is a new shape, none placed before it, and the pilot sizes are off. Layout 3 (W2): the registration's cell on
        // the axis over the bottom tangent line is a shell cell (one interior cell fewer on the full-size look).
        // Layout 4: repairs of its walkways, signs, feet and service lines reach other cells (batch 2026-12-22-model-texture-review); no nozzle moved.
        super(new Sizes(1, 5, .5,
                1, 4,
                Sizes.COMPUTED, EquipmentShape.MAX_SUPPORT,
                Orientation.VERTICAL, "trickle_bed_reactor.diameter", "trickle_bed_reactor.beds", "trickle_bed_reactor.skirt", false,
                4));
    }

    /** The least support of a reactor of {@code length} beds with nothing stated: {@link #leastSupport}. */
    @Override
    public int minSupport(double size, int length) {
        return leastSupport(size, length, List.of(), EquipmentShape.ALL_QUENCH);
    }

    /**
     * The geometric least support, m: the skirt D/2 + t + 1.5 m at least (survey), and room under the bottom head for the
     * effluent's elbow (bend 1 D of the line, 0.15 D) over the port row 1.5 m up: 1.55 + 0.7 D, which decides from 2.5 m. A
     * pilot reactor hangs with its bottom head's cladding half a metre over the port row, where the effluent turns: 3 m at
     * each pilot size.
     */
    private static int baseSupport(double size) {
        if (pilot(size)) return (int) Math.ceil(PORT_ROW + .5 + size / 2 + wall(size) + insulation(size) - 1e-9);
        return (int) Math.ceil(Math.max(size / 2 + wall(size) + 1.5, PORT_ROW + .05 + .15 * size + size / 2 + wall(size)) - 1e-9);
    }

    /**
     * The effluent's sides (owner request 2026-10-25: "make drum/reactor bottom outlet rotatable"): the front; the left,
     * where the quench trunk then gives way to the front; and the back or the right, whichever the ladder from grade leaves
     * free (its line 1.5 m up would run through the ladder's rungs). The ladders alternate between the back and the right,
     * the top deck's at the back, so the one from grade stands at the back over an even count of platform levels (none
     * too: the top deck's own) and at the right over an odd one.
     */
    @Override
    public int outlets(double size, int length, int support) {
        return outlets(Zones.of(size, length), support);
    }

    /** The effluent's sides with the platforms the shape's stated zones and quench mask place (shape fields 21). */
    @Override
    public int outlets(EquipmentShape shape) {
        return outlets(shape.diameter(), (int) shape.tangentLength(), shape.support(), shape.zoneHeights(), shape.quenchMask());
    }

    /** The effluent's sides of a reactor of these sizes, stated zones and quench mask: the shape checks its outlet by it. */
    static int outlets(double size, int beds, int support, List<Double> zones, int mask) {
        return outlets(Zones.of(size, beds, zones, List.of(), mask), support);
    }

    private static int outlets(Zones z, int support) {
        // A pilot reactor's frame keeps the back for its ladders: the front, the left and the right.
        if (pilot(z.diameter())) return 0b1011;
        return 0b0011 | (platforms(z, support).levels().size() % 2 == 0 ? 1 << 3 : 1 << 2);
    }

    /**
     * The quench risers' injection heights (index: the riser nearest the trunk first, the highest injection), whether the
     * one riser trims the inlet in the top zone (a single bed, or no distributor injecting), the platform levels wanted under
     * the injections (rising, one per riser, before any merge), the deck each riser's valve stands 0.8 m over ({@code valves},
     * by riser), the decks that carry valves (full rings, rising), and every platform level under the top deck, rising. The
     * pilot look's floors read the same record.
     */
    record Platforms(double[] quench, boolean trim, List<Integer> wanted, int[] valves, List<Integer> decks, List<Integer> levels) {
    }

    /**
     * The quench risers and the platforms of a reactor of zones {@code z} on a skirt {@code s} high: a riser at each injecting
     * distributor (none at one that only redistributes), a deck wanted 1.2 m under each injection (no rest platforms: owner
     * 2026-12-01). One deck serves close injections (stated zones; the main thread's rule A of 2026-12-12): the wanted levels
     * are taken rising, the lowest kept, and each next one joins the last kept deck when it is less than 2 m over it, else it
     * is kept as its own deck (5, 6, 7 gives 5 and 7; 5, 6, 8 gives 5 and 8). None then on the bottom tangent, where its
     * brackets would hang off the skirt's top: a metre lower onto the skirt, or higher where the level under it is in the way.
     * Each riser's valve stands 0.8 m over the deck its injection ended with, after the merge and that move; several valves
     * may share a deck, each on its own riser. Computed beds' injections are 3.3 m apart or more and never on the tangent, so
     * no deck of theirs merges or moves: their figures are those of before the rule.
     */
    static Platforms platforms(Zones z, int s) {
        double yT = s + z.tangent();
        int level = (int) Math.floor(yT);
        int[] injecting = z.injecting();
        boolean trim = injecting.length == 0;
        var quench = new double[Math.max(1, injecting.length)];
        var wanted = new ArrayList<Integer>();
        // A pilot reactor has no top deck: its trim stands by its top floor (PilotReactorLook.trim).
        if (trim) quench[0] = pilot(z.diameter()) ? PilotReactorLook.trim(yT, z.topZone(), PilotReactorLook.topFloor(s, yT)) : Math.min(yT - z.topZone() / 2, level - .8);
        for (int i = 0; i < injecting.length; i++) quench[i] = z.distributor(yT, injecting[i]);
        for (int i = injecting.length - 1; i >= 0; i--) wanted.add((int) Math.floor(quench[i] - 1.2));
        // The merge, rising: riser i's wanted level is wanted's (n - 1 - i)-th.
        int n = injecting.length;
        var kept = new ArrayList<Integer>();
        var keptOf = new int[n];
        for (int j = 0; j < n; j++) {
            int w = wanted.get(j);
            if (kept.isEmpty() || w - kept.getLast() >= 2) kept.add(w);
            keptOf[n - 1 - j] = kept.size() - 1;
        }
        var levels = Access.climbs(0, kept, level);
        levels.removeLast();
        var placed = List.copyOf(levels);
        offTangent(levels, s, level);
        // Each kept deck where offTangent left it; one under grade or at the top deck has no platform, and its valve keeps its level.
        var valves = new int[n];
        var decks = new ArrayList<Integer>();
        for (int i = 0; i < n; i++) {
            int at = placed.indexOf(kept.get(keptOf[i]));
            valves[i] = at < 0 ? kept.get(keptOf[i]) : levels.get(at);
            if (at >= 0 && !decks.contains(valves[i])) decks.add(valves[i]);
        }
        decks.sort(null);
        return new Platforms(quench, trim, wanted, valves, List.copyOf(decks), levels);
    }

    /**
     * The quench ring header's height on a skirt {@code s} high, m: {@link #HEADER_UNDER_DECK} under the lowest platform (the
     * top deck at {@code level} without one) and 0.6 m under the skirt's top, never under {@link #HEADER_OVER_PORT} over the
     * port row.
     */
    static double header(int s, List<Integer> levels, int level) {
        return Math.max(PORT_ROW + HEADER_OVER_PORT, Math.min(s - .6, (levels.isEmpty() ? level : levels.getFirst()) - HEADER_UNDER_DECK));
    }

    /**
     * The least support of a reactor of these sizes, zones (empty: computed) and quench mask, in both looks (main thread
     * 2026-12-12): the smallest skirt, not under {@link #baseSupport}, at which its lowest valve deck stands
     * {@link #HEADER_OVER_PORT} and {@link #HEADER_UNDER_DECK} over the port row. In the large look the quench header then
     * fits between the effluent's row and that deck, whose knee-braced brackets stand clear of the effluent's line; in the
     * pilot look a player walks under the lowest valve floor's beams into the frame, and the header has room between the port
     * row and that floor. A wanted level rises with the skirt, a metre a metre. A reactor with no distributor injecting has
     * no valve deck: {@link #baseSupport}. Large computed beds' lowest valve deck stands at 4 m or higher, so theirs is the
     * geometric least. Past the largest support none fits: one more than it, which every support check refuses.
     */
    static int leastSupport(double d, int beds, List<Double> zones, int mask) {
        var design = UnitDesign.of(EquipmentShape.Kind.TRICKLE_BED_REACTOR);
        int least = baseSupport(d);
        var z = zones.isEmpty() ? Zones.of(d, beds) : Zones.of(d, beds, zones, List.of(), mask);
        for (int s = least; s <= design.maxSupport(); s++) {
            var decks = platforms(z, s).decks();
            if (decks.isEmpty() || decks.getFirst() >= PORT_ROW + HEADER_OVER_PORT + HEADER_UNDER_DECK - 1e-9) return s;
        }
        return design.maxSupport() + 1;
    }

    /** A pilot size's kind and support lines are its own: hung in a steel frame. */
    @Override
    public String variant(EquipmentShape shape) {
        return pilot(shape.diameter()) ? ".pilot" : "";
    }

    @Override
    public String supportVariant(EquipmentShape shape) {
        return variant(shape);
    }

    @Override
    public boolean lengthInMetres() {
        return false;
    }

    @Override
    public Line held(EquipmentShape shape) {
        var z = Zones.of(shape);
        if (shape.zoneHeights().isEmpty()) return new Line("trickle_bed_reactor.catalyst", number(z.catalyst()), z.beds());
        // Stated zones (shape fields 21): each zone's own catalyst stands in the design page's row of zones, which wraps.
        return new Line("trickle_bed_reactor.catalyst_zones", number(z.catalyst()), z.beds());
    }

    /** The tangent length a reactor's shape gives, m: its stated zones', else its beds' (shape fields 21). */
    static double tangentLength(EquipmentShape shape) {
        return Zones.of(shape).tangent();
    }

    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        double d = shape.diameter();
        var z = Zones.of(shape);
        var lines = new ArrayList<Line>();
        lines.add(new Line("trickle_bed_reactor.vessel", size(d), number(z.tangent()), size(wall(d))));
        if (shape.zoneHeights().isEmpty()) lines.add(new Line("trickle_bed_reactor.beds", z.beds(), number(bed(d)), number(z.catalyst())));
        else {
            var each = new ArrayList<String>();
            for (double h : z.heights()) each.add(number(h));
            lines.add(new Line("trickle_bed_reactor.zones", z.beds(), String.join(", ", each), number(z.catalyst())));
        }
        // A distributor that only redistributes (shape fields 21): how many of them inject.
        if (shape.quenchMask() != EquipmentShape.ALL_QUENCH)
            lines.add(new Line("trickle_bed_reactor.distributors", z.injecting().length, z.beds() - 1));
        if (!shape.thermowells().isEmpty()) lines.add(new Line("trickle_bed_reactor.thermowells", shape.thermowells().size()));
        return List.copyOf(lines);
    }

    @Override
    void build(ProcessUnit u) {
        var zones = Zones.of(u.shape);
        // A pilot size (plan T11) has its own look: flanged heads in an open steel frame.
        // The registration's cell (batch 2026-12-11-catalyst-trickle-bed, W2): on the axis just over the bottom tangent line,
        // inside the shell. The reactor is a cut unit, no island node: the cell names the vessel, and no head is read from it.
        if (pilot(u.shape.diameter())) {
            PilotReactorLook.build(u, zones);
            u.fluidPoint = new double[]{PilotReactorLook.AXIS, u.shape.support() + .01, PilotReactorLook.AXIS};
            return;
        }
        var pipework = u.mesh.pipework();
        double d = u.shape.diameter(), r = d / 2, shell = r + wall(d), wall = shell + insulation(d), skirt = shell;
        int s = u.shape.support();
        double yB = s, yT = s + zones.tangent();
        int n = ProcessUnit.sides(2 * wall), level = (int) Math.floor(yT);
        double outer = wall + Access.MIN_DECK, a = ProcessUnit.centre(outer + .1);
        double[] axis = {a, 0, a};
        var up = Frame.of(axis, 1, 1);
        u.fluidPoint = new double[]{a, yB + .01, a};

        // ---- The clad shell over its top head, the cladding's end under it; the skirt as a column's (ShapeRasterizer):
        // on grade on its base ring, a slot one facet wide from 0.4 m to 2 m up at each quarter but the effluent's.
        cladShell(u, a, wall, skirt, yB, yT, n);
        int[] side = EquipmentShape.SIDES[u.shape.outlet()];
        double effluentAt = side[0] == 2 ? side[1] * Math.PI / 2 : side[1] > 0 ? 0 : Math.PI, slotTop = Math.min(yB - .2, 2);
        var slots = new ArrayList<double[]>();
        for (int q = 0; q < 4 && slotTop - .4 >= .4; q++)
            if (ProcessUnit.apart(q * Math.PI / 2, effluentAt) > .1) slots.add(new double[]{q * Math.PI / 2 + Math.PI / n, .15, .4, slotTop});
        var cuts = slots.toArray(double[][]::new);
        u.skirt(a, a, skirt, yB, n, cuts);
        u.volumes.add(Solid.rod(axis, 1, .05, yB, skirt - .1, 0));
        u.baseRing(a, a, skirt, d, n, cuts);
        // A catalyst dump nozzle from the bottom head (0.6 of its radius out), 45° down through a sleeve in the skirt at the
        // front right, where no platform runs (the part rings round the skirt run over the back right).
        double dump = Math.max(.06, .04 * d), rho = .6 * r, yDump = yB - Math.sqrt(shell * shell - rho * rho) - (skirt - rho);
        dumpNozzle(u, a, skirt, -3 * Math.PI / 4, yDump, dump, .3 + 2 * dump);

        // ---- The bottom ports: the effluent through its sleeve to its side (the front unless turned), the quench out of
        // its trunk to the left, or to the front where the effluent leaves to the left.
        double corner = skirt + EquipmentShape.BASE_RING, eff = Math.min(PipeSizes.MAX_OUTSIDE, .15 * d), inside = skirt - .15;
        double[] effluent = {a, PORT_ROW, a};
        effluent[side[0]] = a + side[1] * inside;
        double face = side[1] > 0 ? Math.ceil(a + corner + .1) : Math.floor(a - corner - .1);
        u.nozzles.add(new Nozzle(Role.EFFLUENT, effluent, side[0], side[1], Math.abs(face - effluent[side[0]]), PipeSizes.od(.15 * d, .1, eff), 0));
        // Its inner end, seen through the skirt's slots.
        u.mesh.pipework().annulus(Frame.of(effluent, side[0], side[1]), 0, eff / 2, 0, 12, -1, Material.PIPE);
        // Its sleeve through the skirt at the pipe's size (owner decision 2026-10-21: the skirt hole takes the pipe's size, up to 1 m).
        u.sleeves.put(u.nozzles.size() - 1, new ProcessUnit.Sleeve(inside, skirt, skirt * DeterministicMath.cos(Math.PI / n)));
        var line = quenchPort(u, a, d, wall, u.shape.outlet() == 1, corner, 0);

        // ---- The quench zones and the platforms (platforms).
        var plan = platforms(zones, s);
        var levels = plan.levels();
        // Caged ladders alternate between the back and the right, the one onto the top deck at the back (the column's
        // pattern); a part ring runs the quarter turn from where its ladder comes up to the next one's foot; decks under
        // the bottom tangent round the skirt (HydroprocessingParts.access).
        int m = levels.size(), low = underTangent(levels, yB);
        var rings = new ArrayList<Ring>();
        for (int j = 0; j < m; j++) {
            int lv = levels.get(j);
            double in = (m - j) % 2 == 0 ? Math.PI / 2 : Math.PI, clear = Access.clearance(j < low ? skirt : wall);
            rings.add(plan.decks().contains(lv) ? new Ring(lv, in, in, in + 2 * Math.PI)
                    : in < Math.PI ? new Ring(lv, in, in, Math.PI + clear) : new Ring(lv, in, Math.PI / 2 - clear, in));
        }
        double girder = girder(d);
        access(u, a, wall, skirt, levels, low, rings, Math.PI / 2, level, girder);

        // ---- The quench trunk, its ring header round the front left at the skirt's top and the risers (quenchRisers).
        var fittings = new ArrayList<double[]>();
        quenchRisers(u, pipework, a, wall, line, plan, header(s, levels, level), fittings);

        // ---- The top: the nozzle, its elbow's run to the front with the hydrogen tee, the davit.
        double p = Math.min(PipeSizes.MAX_OUTSIDE, Math.max(.15, .15 * d)), h2 = Math.min(PipeSizes.MAX_OUTSIDE, Math.max(.1, .1 * d)), edge = wall + TOP_DECK;
        var top = topNozzle(u, a, a, yT + wall, p, level + Access.DECK);
        double run = top[0], zEnd = top[1], zTee = Math.floor(zEnd - h2 / 2 - .08 - .5) + .5;
        double teeRadius = p / 2;
        int teeSides = ProcessUnit.sides(p);
        pipework.prism(Frame.of(new double[]{a, run, 0}, 2, 1), teeRadius, zTee, zEnd, teeSides, Material.PIPE);
        pipework.sphere(new double[]{a, run, zTee}, teeRadius, teeSides, Material.PIPE);
        u.solids.add(Solid.rod(new double[]{a, run, 0}, 2, zTee - teeRadius, zEnd, teeRadius, 0));
        double zFeed = Math.floor(a - edge - .05), xH2 = Math.ceil(a + edge + .05);
        u.rootedNozzle(new Nozzle(Role.FEED, new double[]{a, run, zTee + .03}, 2, -1, zTee + .03 - zFeed, PipeSizes.od(p, .1, p), 0),
                teeRadius, Material.PIPE);
        u.rootedNozzle(new Nozzle(Role.HYDROGEN, new double[]{a, run, zTee}, 0, 1, xH2 - a, PipeSizes.od(h2, .1, h2), 0),
                Math.min(h2 / 2, .85 * teeRadius), Material.PIPE);
        double deck = level + Access.DECK;
        u.davit(a, a, 3 * Math.PI / 4, wall + .6, deck, Math.max(deck + 3, run + p / 2 + 1.4), -.2);

        // ---- Trunnions under the top deck's girders on the diagonal between the ladders and the risers.
        trunnions(u, a, wall, d, level, girder, fittings, -Math.PI / 4, 3 * Math.PI / 4);

        // ---- The thermowells, back left, off the platforms: the stated ones, else at the top, middle and bottom of each bed.
        for (double y : zones.wells(yT, yB)) {
            if (!clear(y, levels, .75, .15)) continue;
            u.thermowell(a, a, wall, Math.PI / 4, y);
            fittings.add(new double[]{y - .1, y + .1});
        }
        bands(u, up, wall, n, yB, yT, level, girder, levels, fittings);
        u.round(a, a, 0, yB, skirt, 1);
    }

    /** The quench line at the port row: its port's centre and facing, the line's, the risers' and the header's sizes, the trunk's angle and the risers' turn. */
    record QuenchLine(double[] port, double[] facing, double q, double rq, double rr, double t0, double spread) {
    }

    /**
     * The quench's port on a reactor of inside diameter {@code d} (cladding radius {@code wall}, axis through (a, a)): at the
     * foot of its trunk at angle t0, the left, or the front where {@code mirrored} (the effluent leaves to the left), its
     * risers spreading round towards the front (towards the left where mirrored); its face far enough out for a pipe's
     * largest hub and flange clear of its trunk ({@link ProcessUnit#NECK}) and of the skirt's base ring ({@code corner}), or
     * on a frame's outline {@code outline} from the axis where that is over 0 (a pilot reactor's).
     */
    static QuenchLine quenchPort(ProcessUnit u, double a, double d, double wall, boolean mirrored, double corner, double outline) {
        int qa = mirrored ? 2 : 0, qs = mirrored ? -1 : 1;
        double t0 = mirrored ? -Math.PI / 2 : 0, spread = mirrored ? 1 : -1;
        double q = Math.min(PipeSizes.MAX_OUTSIDE, Math.max(.1, .05 * d)), rq = Math.max(.08, .7 * q), rr = wall + .12 + rq / 2, reach = Math.max(corner + .15, rr + q / 2 + ProcessUnit.NECK);
        double[] port = {a, PORT_ROW, a}, facing = new double[3];
        port[qa] += qs * rr;
        facing[qa] = qs;
        double qFace = outline > 0 ? a + qs * outline : qs > 0 ? Math.ceil(a + reach) : Math.floor(a - reach);
        u.rootedNozzle(new Nozzle(Role.QUENCH, port.clone(), qa, qs, Math.abs(qFace - port[qa]), PipeSizes.od(.05 * d, .1, q), 0),
                .4 * q, Material.PIPE);
        return new QuenchLine(port, facing, q, rq, rr, t0, spread);
    }

    /**
     * The quench trunk up the left (the front where mirrored) from its port to the ring header at {@code yh}, a riser from
     * it to each zone's nozzle with its valve 0.8 m over the zone's deck ({@link Platforms#valves}); the first riser is the
     * trunk's. A single riser that trims the inlet has its valve on the trunk. Each height band a riser's nozzle takes is
     * added to {@code fittings}.
     */
    static void quenchRisers(ProcessUnit u, Mesh pipework, double a, double wall, QuenchLine line, Platforms plan, double yh, List<double[]> fittings) {
        double[] port = line.port(), facing = line.facing(), quench = plan.quench();
        double q = line.q(), rq = line.rq(), rr = line.rr(), t0 = line.t0(), spread = line.spread();
        int risers = quench.length;
        double step = (rq + .3) / rr;
        double[] branch = {port[0], yh, port[2]};
        int nq = ProcessUnit.sides(q);
        u.line(q / 2, Material.PIPE, port, branch);
        pipework.sphere(port, .52 * q, nq, Material.PIPE);
        u.solids.add(Solid.rod(new double[]{port[0], 0, port[2]}, 1, PORT_ROW, yh, q / 2, 0));
        if (risers > 1) {
            double last = t0 + spread * (risers - 1) * step, from = Math.min(t0, last), to = Math.max(t0, last);
            pipework.bend(new Frame(new double[]{a, yh, a}, new double[]{0, -1, 0}, new double[]{1, 0, 0}), rr, q / 2, from, to, (int) Math.ceil((to - from) / .35), nq, true, Material.PIPE);
            pipework.sphere(branch, .52 * q, nq, Material.PIPE);
            pipework.sphere(around(a, a, rr, last, yh), .52 * q, nq, Material.PIPE);
            u.solids.add(Solid.ring(a, a, yh - q / 2, yh + q / 2, rr - q / 2, rr + q / 2, from - q / 2 / rr, to + q / 2 / rr));
        }
        double riserRadius = rq / 2;
        int riserSides = ProcessUnit.tubeSides(riserRadius);
        for (int k = 1; k <= risers; k++) {
            // Riser k (from the trunk) at the k-th injecting distributor; its valve 0.8 m over the deck its injection ended with.
            double t = t0 + spread * (k - 1) * step, y = quench[k - 1];
            double[] foot = around(a, a, rr, t, yh), bend = around(a, a, rr, t, y), into = around(a, a, wall - .05, t, y);
            if (k > 1) pipework.sphere(foot, .52 * q, nq, Material.PIPE);
            u.mesh.ring(new Frame(around(a, a, wall + .04, t, y), outward(t), UP), riserRadius, PipeSizes.flange(rq) / 2 + .02, 0, .08, 12, 3, Material.FLANGE);
            u.solids.add(Solid.rod(new double[]{foot[0], 0, foot[2]}, 1, yh, y, riserRadius, 0));
            u.solids.add(Solid.ring(a, a, y - riserRadius, y + riserRadius, wall - .05, rr + riserRadius, t - riserRadius / wall, t + riserRadius / wall));
            fittings.add(new double[]{y - .2, y + .2});
            double[] start = foot;
            // One riser alone is the trunk drawn on, thinner: a reducer between them.
            if (risers == 1) u.reducer(foot, UP, q / 2, riserRadius, Math.min(.15, .5 * (y - yh)), ProcessUnit.tubeSides(q / 2), Material.PIPE, false);
            if (!plan.trim()) {
                double flangeTop = u.valve(foot[0], plan.valves()[k - 1] + Access.DECK + .8, foot[2], riserRadius, outward(t));
                start = new double[]{foot[0], flangeTop, foot[2]};
                u.line(riserRadius, riserSides, Material.PIPE, foot, start);
            }
            // The upper spool starts at the valve flange, limiting the bend to the clearance above it.
            u.roundedTube(riserRadius, riserSides, Material.PIPE, start, bend, into);
        }
        if (plan.trim() && yh - PORT_ROW >= 1.2) u.valve(port[0], (PORT_ROW + yh) / 2, port[2], q / 2, facing);
    }

    /**
     * A blind-flanged nozzle {@code od} across leaving a skirt (radius {@code r}, axis through (a, a)) at angle {@code t}
     * and height {@code y}, 45° down and out through a sleeve (a catalyst dump nozzle, survey), {@code length} beyond the
     * skirt.
     */
    static void dumpNozzle(ProcessUnit u, double a, double r, double t, double y, double od, double length) {
        var pipework = u.mesh.pipework();
        double c = Math.sqrt(.5);
        double[] o = outward(t), dir = {c * o[0], -c, c * o[2]};
        var f = new Frame(around(a, a, r - .05, t, y + .05), dir, tangential(t));
        double fr = PipeSizes.flange(od) / 2;
        int n = ProcessUnit.sides(od);
        pipework.prism(f, od / 2, -.12, length, n, Material.PIPE);
        pipework.annulus(f, 0, od / 2, -.12, n, -1, Material.PIPE);
        pipework.cylinder(f, od / 2 + .04, -.05, .1, 12, Material.SUPPORT);
        pipework.cylinder(f, fr, length, length + .04, 12, Material.FLANGE);
        pipework.cylinder(f, fr, length + .04, length + .1, 12, Material.FLANGE);
        var end = f.along(length + .05);
        u.solids.add(ProcessUnit.span(new double[]{end[0] - fr, end[1] - fr, end[2] - fr}, new double[]{end[0] + fr, end[1] + fr, end[2] + fr}));
    }
}
