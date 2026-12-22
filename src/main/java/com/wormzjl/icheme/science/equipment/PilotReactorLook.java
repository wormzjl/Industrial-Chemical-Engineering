package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Nozzle;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import static com.wormzjl.icheme.science.equipment.Access.around;
import static com.wormzjl.icheme.science.equipment.HydroprocessingParts.PORT_ROW;
import static com.wormzjl.icheme.science.equipment.HydroprocessingParts.bands;
import static com.wormzjl.icheme.science.equipment.HydroprocessingParts.clear;
import static com.wormzjl.icheme.science.equipment.HydroprocessingParts.insulation;
import static com.wormzjl.icheme.science.equipment.HydroprocessingParts.topNozzle;
import static com.wormzjl.icheme.science.equipment.Mesh.BOTH_ENDS;
import static com.wormzjl.icheme.science.equipment.Mesh.NO_ENDS;

/**
 * The look of a trickle-bed reactor's pilot sizes, below 1 m (plan T11; the owner's pick of 2026-12-12, "steel frame", and
 * "Yes, build it" on the drawing of a frame 3 m wide and 5 m deep). References: photographs of pilot-plant builders'
 * hydroprocessing units (a slender frame of square hollow sections in one paint colour, grating floors with yellow rails,
 * the vessel in bright strapped cladding inside the frame, single diagonals in the taller frames, the frame on perimeter
 * base beams as a skid).
 *
 * <p>Drawn: a frame {@link #WIDTH} by {@link #DEPTH} m at every pilot size, the front 3 m by 3 m the reactor's bay with the
 * vessel on its centre, the back 3 m by 2 m the access bay. Six columns from grade to the frame's top, 3 m or more over the
 * top floor and over the top nozzle's run; beams between them at grade (the skid), at every floor and at the top; trimmers
 * round the vessel beyond its quench risers; knee braces under the front and back beams; one diagonal a storey on the back
 * face; a tie round a storey over 4 m; a hoist beam across the top over the axis. Floors ({@link #floors}): one at every
 * deck the quench valves stand over ({@link TrickleBedReactorDesign.Platforms#decks}, the levels the large look rings) and
 * a top floor half a metre or more under the top tangent, never less than 1 m over the bottom one; grating over both bays
 * up to the cladding (the risers come up through it, as through the large look's rings), railed on the frame's outline; a
 * caged ladder a storey in the access bay, alternating between its two sides, each coming up through a hole in its floor,
 * its cage against the side face. The vessel: the clad shell with its bands and both heads hemispherical, each head on a
 * bare bolted flange pair at its tangent line, hung by four lugs on the top floor's trimmers, on the diagonals (no riser
 * reaches the top floor on a diagonal; the thermowells, on the back left one, keep off every floor); the trimmers of the
 * floors under it close round it as its guides. No skirt, base ring, top deck, davit or trunnions.
 *
 * <p>Nozzles, in the large look's order, classes and sides: EFFLUENT from the bottom head's apex down to the port row and
 * out the front, or the left or the right where turned; QUENCH at the foot of its trunk to the left, or the front where
 * the effluent leaves to the left, its header and risers as the large look's; FEED from the top nozzle's run to the front
 * and HYDROGEN off its tee to the left, over the top floor's rails. Every face lies on the frame's outline. It reads the
 * reactor's vertical layout from {@link TrickleBedReactorDesign.Zones}, the record the large look reads.
 */
final class PilotReactorLook {
    /** The frame's outline, m: its width across the front, its depth, and the reactor bay's depth at the front. */
    static final double WIDTH = 3, DEPTH = 5, BAY = 3;
    /** The vessel's axis: the centre of the reactor bay. */
    static final double AXIS = 1.5;
    /** Columns' square section, beams' depth and width, braces' section, m. */
    private static final double COLUMN = .15, BEAM = .2, FLANGE = .15, BRACE = .08;
    /** The trimmers' clear distance from the cladding, m: beyond the quench risers (0.2 m out at most). */
    private static final double TRIMMER = .22;
    /** The ladders' line across the access bay, the half width of a ladder's hole along it and the hole's depth from the frame's side, m. */
    private static final double LADDER = 4, HOLE_HALF = .45, HOLE = 1;
    private static final double[] UP = {0, 1, 0}, X = {1, 0, 0}, Z = {0, 0, 1}, BACK_X = {-1, 0, 0}, BACK_Z = {0, 0, -1};

    private PilotReactorLook() {
    }

    /** The top floor of a vessel between tangent lines at {@code yB} and {@code yT}: half a metre or more under the top one, 1 m at least over the bottom one. */
    static int topFloor(double yB, double yT) {
        return (int) Math.max(Math.floor(yT - .5), yB + 1);
    }

    /** The floors of a pilot reactor of zones {@code zones} hung {@code s} m over the ground, rising: the valves' decks, then the top floor. */
    static List<Integer> floors(TrickleBedReactorDesign.Zones zones, int s) {
        int top = topFloor(s, s + zones.tangent());
        var floors = new TreeSet<Integer>();
        for (int deck : TrickleBedReactorDesign.platforms(zones, s).decks()) if (deck < top) floors.add(deck);
        floors.add(top);
        return List.copyOf(floors);
    }

    /**
     * Where the one riser of a reactor with no injecting distributor trims the inlet, m: in the top zone ({@code topZone}
     * deep under the top tangent {@code yT}), under the beams of the top floor at {@code top} where the zone reaches 0.1 m
     * lower than that, else over the floor's grating, 0.2 m under the top tangent at most.
     */
    static double trim(double yT, double topZone, int top) {
        double under = top - BEAM - .15;
        if (under >= yT - topZone + .1) return under;
        return Math.min(yT - .2, Math.max(top + Access.DECK + .2, yT - topZone / 2));
    }

    /** Draws the pilot reactor {@code u} of zones {@code zones}. */
    static void build(ProcessUnit u, TrickleBedReactorDesign.Zones zones) {
        var pipework = u.mesh.pipework();
        double d = u.shape.diameter(), wall = d / 2 + TrickleBedReactorDesign.wall(d) + insulation(d), a = AXIS;
        int s = u.shape.support();
        double yB = s, yT = s + zones.tangent();
        int n = ProcessUnit.sides(2 * wall);
        double[] axis = {a, 0, a};
        var up = Frame.of(axis, 1, 1);
        var floors = floors(zones, s);
        int top = floors.getLast();

        // ---- The vessel: the clad shell, both heads hemispherical under cladding, a bare flange pair at each tangent line.
        u.mesh.prism(up, wall, yB, yT, n, Material.CLADDING);
        u.mesh.head(up, wall, yT, wall, n, Material.HEAD);
        u.mesh.head(Frame.of(axis, 1, -1), wall, -yB, wall, n, Material.HEAD);
        u.solids.add(Solid.rod(axis, 1, yB, yT, wall, wall, wall));
        u.volumes.add(Solid.rod(axis, 1, yB, yT, .94 * wall, .94 * wall, .94 * wall));
        u.round(a, a, yB, yT, wall, 1);
        for (double y : new double[]{yB, yT}) {
            u.mesh.ring(up, wall - .02, wall + .08, y - .07, y - .008, n, 3, Material.FLANGE);
            u.mesh.ring(up, wall - .02, wall + .08, y + .008, y + .07, n, 3, Material.FLANGE);
        }

        // ---- The top nozzle and its run to the front (drawn first: the frame's top stands over it).
        double p = Math.min(PipeSizes.MAX_OUTSIDE, Math.max(.15, .15 * d)), h2 = Math.min(PipeSizes.MAX_OUTSIDE, Math.max(.1, .1 * d));
        var nozzle = topNozzle(u, a, a, yT + wall, p, top + Access.DECK);
        double run = nozzle[0], zEnd = nozzle[1], zTee = Math.floor(zEnd - h2 / 2 - .08 - .5) + .5, teeRadius = p / 2;
        int crown = (int) Math.ceil(Math.max(top + 3, run + p / 2 + .3 + BEAM));

        // ---- The frame: six columns, the skid, the top's beams with the hoist beam over the axis, a diagonal a storey
        // on the back face (leaning the other way each storey), a tie round a storey over 4 m under the top floor.
        double c = COLUMN / 2;
        for (double x : new double[]{c, WIDTH - c}) for (double z : new double[]{c, BAY, DEPTH - c}) u.post(x, z, 0, crown, COLUMN, true);
        perimeter(u, 0, BEAM, true);
        perimeter(u, crown - BEAM, crown, true);
        u.box(new double[]{COLUMN, crown - BEAM, a - FLANGE / 2}, new double[]{WIDTH - COLUMN, crown, a + FLANGE / 2}, Material.STEELWORK, true);
        int below = 0;
        for (int k = 0; k <= floors.size(); k++) {
            int level = k < floors.size() ? floors.get(k) : crown;
            double lo = below + (k == 0 ? BEAM : Access.DECK), hi = level - BEAM, zBack = DEPTH - c;
            u.bar(new double[]{k % 2 == 0 ? COLUMN : WIDTH - COLUMN, lo, zBack}, new double[]{k % 2 == 0 ? WIDTH - COLUMN : COLUMN, hi, zBack}, BRACE, Z, NO_ENDS,
                    Material.STEELWORK, true);
            if (k < floors.size() && level - below > 4) {
                double mid = (below + level) / 2.0;
                perimeter(u, mid - FLANGE / 2, mid + FLANGE / 2, true);
            }
            below = level;
        }

        // ---- The floors and the ladders between them; the four lugs on the top floor's trimmers.
        double effluent = Math.max(.1, .15 * d), opening = wall + Access.GAP, trimmer = wall + TRIMMER;
        for (int k = 0; k < floors.size(); k++) {
            int level = floors.get(k);
            boolean left = (floors.size() - 1 - k) % 2 == 0;
            // Round the cladding; under the bottom head round the effluent's line.
            floor(u, level, opening, trimmer, level + Access.DECK < yB - wall ? effluent / 2 + .05 : opening, left);
            double edge = left ? HOLE : WIDTH - HOLE;
            u.climb(new Access.Line(new double[]{edge, 0, LADDER - .5}, Z, left ? BACK_X : X, 1), k == 0 ? 0 : floors.get(k - 1) + Access.DECK, level + Access.DECK, .5);
        }
        // Each lug bears through the grating, on a stool, on a beam across a corner of the trimmers, its middle as far from
        // the axis as theirs.
        double seat = top + Access.DECK + .06, rho = trimmer + FLANGE / 2, far = Math.sqrt(2) * rho - trimmer, under = top - BEAM / 2;
        for (int q = 0; q < 4; q++) {
            double t = Math.PI / 4 + q * Math.PI / 2;
            int sx = q == 0 || q == 3 ? 1 : -1, sz = q < 2 ? 1 : -1;
            u.bar(new double[]{a + sx * trimmer, under, a + sz * far}, new double[]{a + sx * far, under, a + sz * trimmer}, FLANGE, UP, BOTH_ENDS, Material.STEELWORK, false);
            u.bar(around(a, a, wall - .03, t, seat), around(a, a, rho + .03, t, seat), .12, UP, BOTH_ENDS, Material.SUPPORT, true);
            u.mesh.bar(around(a, a, rho - .05, t, under + FLANGE / 2), around(a, a, rho - .05, t, seat - .06), .1, ProcessUnit.outward(t), NO_ENDS, Material.SUPPORT);
        }

        // ---- The bottom ports: the effluent down from the bottom head to the port row and out its side; the quench at
        // the foot of its trunk, its header under the lowest floor and the lowest injection.
        int[] side = EquipmentShape.SIDES[u.shape.outlet()];
        double[] turn = {a, PORT_ROW, a};
        u.pipe(effluent / 2, Material.PIPE, true, new double[]{a, yB - wall + .03, a}, turn);
        pipework.sphere(turn, .52 * effluent, ProcessUnit.sides(effluent), Material.PIPE);
        u.rootedNozzle(new Nozzle(Role.EFFLUENT, turn.clone(), side[0], side[1], AXIS, PipeSizes.od(effluent, .1, effluent), 0), effluent / 2, Material.PIPE);
        var line = TrickleBedReactorDesign.quenchPort(u, a, d, wall, u.shape.outlet() == 1, 0, AXIS);
        var plan = TrickleBedReactorDesign.platforms(zones, s);
        double lowest = Double.POSITIVE_INFINITY;
        for (double y : plan.quench()) lowest = Math.min(lowest, y);
        // A trim riser is the trunk alone: its valve stands on it within reach of the ground.
        double header = Math.max(PORT_ROW + .3, Math.min(plan.trim() ? PORT_ROW + 1.4 : TrickleBedReactorDesign.header(s, floors, top), lowest - .25));
        var fittings = new ArrayList<double[]>();
        TrickleBedReactorDesign.quenchRisers(u, pipework, a, wall, line, plan, header, fittings);
        // The catalyst dump nozzle, 45° down from the bottom head at the front right, its neck from 0.1 m inside the head.
        double dump = Math.max(.06, .04 * d), out = .6 * wall;
        TrickleBedReactorDesign.dumpNozzle(u, a, out - .02, -3 * Math.PI / 4, yB - Math.sqrt(wall * wall - out * out) + .02, dump, .4 + 2 * dump);

        // ---- The top: the run's tee, the feed to the front face and the hydrogen to the left one.
        int teeSides = ProcessUnit.sides(p);
        pipework.prism(Frame.of(new double[]{a, run, 0}, 2, 1), teeRadius, zTee, zEnd, teeSides, Material.PIPE);
        pipework.sphere(new double[]{a, run, zTee}, teeRadius, teeSides, Material.PIPE);
        u.solids.add(Solid.rod(new double[]{a, run, 0}, 2, zTee - teeRadius, zEnd, teeRadius, 0));
        u.rootedNozzle(new Nozzle(Role.FEED, new double[]{a, run, zTee + .03}, 2, -1, zTee + .03, PipeSizes.od(p, .1, p), 0), teeRadius, Material.PIPE);
        u.rootedNozzle(new Nozzle(Role.HYDROGEN, new double[]{a, run, zTee}, 0, 1, WIDTH - a, PipeSizes.od(h2, .1, h2), 0),
                Math.min(h2 / 2, .85 * teeRadius), Material.PIPE);

        // ---- The thermowells, back left, off the floors and the lugs; the cladding's bands off the flanges and the lugs.
        for (double y : zones.wells(yT, yB)) {
            if (!clear(y, floors, .75, .5)) continue;
            u.thermowell(a, a, wall, Math.PI / 4, y);
            fittings.add(new double[]{y - .1, y + .1});
        }
        fittings.add(new double[]{yB - .1, yB + .1});
        fittings.add(new double[]{yT - .1, yT + .1});
        bands(u, up, wall, n, yB, yT, crown, 0, floors, fittings);
    }

    /** Beams between the columns round the frame's outline from height {@code y0} to {@code y1}; {@code bare} ones show their tops (nothing lies on them). */
    private static void perimeter(ProcessUnit u, double y0, double y1, boolean bare) {
        double w = FLANGE, c = COLUMN, m = COLUMN / 2;
        double[][] runs = {{c, 0, WIDTH - c, w}, {c, DEPTH - w, WIDTH - c, DEPTH}, {0, c, w, BAY - m}, {0, BAY + m, w, DEPTH - c}, {WIDTH - w, c, WIDTH, BAY - m},
                {WIDTH - w, BAY + m, WIDTH, DEPTH - c}};
        for (var r : runs) {
            double[] lo = {r[0], y0, r[1]}, hi = {r[2], y1, r[3]};
            if (bare) u.box(lo, hi, Material.STEELWORK, true);
            else u.beam(lo, hi);
        }
    }

    /**
     * A floor at {@code level}: its beams (the outline's, one between the bays, trimmers {@code trimmer} from the axis, knee
     * braces under the front and back beams) and its grating over both bays, up to a square of half side {@code opening}
     * round the axis whose corners are filled round a body of radius {@code body}, and but the ladder's hole on the
     * {@code left} or the right of the access bay; rails on the outline and round the hole.
     */
    private static void floor(ProcessUnit u, int level, double opening, double trimmer, double body, boolean left) {
        double a = AXIS, y0 = level - BEAM, w = FLANGE, g = Access.GAP;
        perimeter(u, y0, level, false);
        u.beam(new double[]{w, y0, BAY - w / 2}, new double[]{WIDTH - w, level, BAY + w / 2});
        u.beam(new double[]{w, y0, a - trimmer - w}, new double[]{WIDTH - w, level, a - trimmer});
        u.beam(new double[]{w, y0, a + trimmer}, new double[]{WIDTH - w, level, a + trimmer + w});
        u.beam(new double[]{a - trimmer - w, y0, a - trimmer}, new double[]{a - trimmer, level, a + trimmer});
        u.beam(new double[]{a + trimmer, y0, a - trimmer}, new double[]{a + trimmer + w, level, a + trimmer});
        for (double z : new double[]{w / 2, DEPTH - w / 2})
            for (int sx = -1; sx <= 1; sx += 2) {
                // Its square ends stand inside the column and the beam.
                double x = sx < 0 ? COLUMN : WIDTH - COLUMN, in = .36 * BRACE;
                u.bar(new double[]{x + sx * in, y0 - .45 - in, z}, new double[]{x - sx * (.45 + in), y0 + in, z}, BRACE, Z, NO_ENDS, Material.STEELWORK, false);
            }
        // Grating (each run starts a gap behind its line, as the kit's square deck's): the front strip, the pieces beside
        // the opening, the back strip up to the ladder's row, the row beside the hole, the strip behind it.
        double front = a - opening, back = a + opening, h0 = LADDER - HOLE_HALF, h1 = LADDER + HOLE_HALF;
        u.platform(new Access.Line(new double[]{0, 0, front + g}, X, BACK_Z, WIDTH), level, front + g, Access.RAILED, true, true);
        u.platform(new Access.Line(new double[]{front + g, 0, front}, Z, BACK_X, 2 * opening), level, front + g, Access.RAILED, false, false);
        u.platform(new Access.Line(new double[]{back - g, 0, front}, Z, X, 2 * opening), level, WIDTH - back + g, Access.RAILED, false, false);
        u.platform(new Access.Line(new double[]{0, 0, back - g}, X, Z, WIDTH), level, h0 - back + g, 0, true, true);
        u.platform(new Access.Line(new double[]{0, 0, h1 - g}, X, Z, WIDTH), level, DEPTH - h1 + g, Access.RAILED | Access.WALL_EDGE, true, true);
        double edge = left ? HOLE : WIDTH - HOLE, outer = left ? 0 : WIDTH, from = Math.min(edge, outer);
        u.platform(new Access.Line(new double[]{edge + (left ? -g : g), 0, h0}, Z, left ? X : BACK_X, 2 * HOLE_HALF), level, WIDTH - HOLE + g, Access.RAILED | Access.WALL_EDGE, false, false);
        u.fill(a, a, opening, body, 24, level, true);
        // The outline's beam crosses the hole: its top shows there.
        u.mesh.box(new double[]{left ? 0 : WIDTH - w, y0, h0}, new double[]{left ? w : WIDTH, level, h1}, 8, Material.STEELWORK);
        // The hole's two rails face the hole from the decks beside it: a rail's band a player meets lies behind it, on
        // those decks, so the hole keeps its 0.9 m for the climber (W1 thread's measure, 2026-12-12: facing out of the
        // hole each band stood 0.2 m inside it and the climb stopped under the landing).
        u.railing(new Access.Line(new double[]{from, 0, h0}, X, Z, HOLE), level, 0);
        u.railing(new Access.Line(new double[]{from, 0, h1}, X, BACK_Z, HOLE), level, 0);
        u.railing(new Access.Line(new double[]{outer, 0, h0}, Z, left ? BACK_X : X, 2 * HOLE_HALF), level, 0);
    }
}
