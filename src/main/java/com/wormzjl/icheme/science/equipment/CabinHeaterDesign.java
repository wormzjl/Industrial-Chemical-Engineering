package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Nozzle;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Breeching;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;

import java.util.ArrayList;
import java.util.List;

/**
 * An API 560 cabin heater ({@link #build}): radiant section 4 to 12 m wide and 1.2 widths to 48 m
 * long; above {@link ProcessUnit#MAX_CABIN_CELL} a twin cell of two half-length cells.
 */
final class CabinHeaterDesign extends UnitDesign {
    CabinHeaterDesign() {
        // minSupport: The floor 3 m up: room to stand under the burners.
        // Computed in its overrides: minLength.
        // Layout 2: the standard service case (K-A, batch 2026-12-01-equipment-visual-refinements); 3: the safety signs;
        // 4: the narrow convection walkway and its gable landing on posts behind the back end; 5: the front galleries;
        // 6: the back galleries; 7: no walkway between the hearth's and the eaves'; 8: the service case may turn toward the
        // heater's middle again (2026-12-04); 9: the smoothed header elbows (c5dd69268, batch 2026-12-04-test-world-pump-control).
        // Layout 10: repairs of its walkways, signs, feet and service lines reach other cells (batch 2026-12-22-model-texture-review); no nozzle moved.
        super(new Sizes(4, 12, 1,
                Sizes.COMPUTED, 2 * ProcessUnit.MAX_CABIN_CELL,
                3, EquipmentShape.MAX_SUPPORT,
                Orientation.HORIZONTAL, "radiant_width", null, "heater_floor", false,
                10));
    }

    @Override
    public int minLength(double size) {
        return Math.max(6, (int) Math.ceil(1.2 * size - 1e-9));
    }

    @Override
    public boolean fixedProportions() {
        return true;
    }

    /** Keep the 4 × 6 m starter and the 11 × 45 m crude example on the width grid. */
    @Override
    public int defaultLength(double size) {
        int length = minLength(minSize()) + (int) Math.round(5.5 * (size - minSize()));
        return Math.min(maxLength(size), length);
    }

    @Override
    public Line held(EquipmentShape shape) {
        return new Line("heater_duty", number(UnitRatings.heaterDuty(EquipmentShape.Kind.CABIN_HEATER, shape.diameter(), shape.tangentLength())));
    }

    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        double d = shape.diameter(), length = shape.tangentLength();
        int cells = ProcessUnit.cabinCells(length);
        return List.of(new Line("radiant.cabin_heater" + (cells > 1 ? ".twin" : ""), size(d), number(length / cells)),
                new Line("duty", number(UnitRatings.heaterDuty(EquipmentShape.Kind.CABIN_HEATER, d, length))));
    }

    /**
     * A cabin heater (owner decision M3 2026-10-17; API 560; {@code MACHINES_HEATERS_SURVEY.md}): a box radiant section
     * of width W and length {@code tangentLength} along z on H-section legs every 3 m or so on concrete pedestals, a girder
     * under the floor round its edge, X-braced along both sides in the end bays and every third and knee-braced in the
     * others (the burner aisles open), its walls W + 1 high, a hipped roof rising to the convection section
     * along its whole length, its floor {@code support} up with one or two rows of burners (muffler drums under their
     * registers) firing up through it. The wall panels bolted on flanged seams over the legs ({@link ProcessUnit#seam}) with an eave
     * beam, peep doors 1.4 m over each walkway in every bay and an access door over the hearth walkway; panelled header
     * boxes on both end walls for the side walls' tube bends and for the convection section's (in modules,
     * {@link ProcessUnit#convection}), an insulated crossover between the
     * back radiant header boxes (the coil runs back along the right wall and returns along the left); one stack per 15 m
     * with its damper. Walkways on both sides (API 560
     * 12.4.1, {@link Access}): the hearth walkway the full length, a second one under the eaves when the walls are 6 m or
     * more (one ladder between them, none between: owner 2026-12-01); a convection walkway
     * {@link #ROOF_WALK} wide round the convection section's foot, along both sides and across the back (owner choice
     * 2026-12-01); a ladder walked through from grade onto the hearth walkway (the
     * left's at the back, the right's at the front), side-step ladders against the wall between the side walkways and one
     * up the back gable from a landing at the highest walkway's level, walked through onto the convection walkway. Five nozzles at the front (owner request 2026-10-17): the convection
     * coil in near the top of its front header box and out near its bottom, the radiant coil into the left front radiant
     * header box (+x, seen from the constructor) near its top and out of the right one just over the floor (the crossover between the coils is the
     * player's pipe), fuel gas to the burner rows' headers.
     */
    @Override
    void build(ProcessUnit u) {
        double w = u.shape.diameter(), total = u.shape.tangentLength(), y0 = u.shape.support() - .3, y1 = u.shape.support() + ProcessUnit.cabinWall(w);
        int floor = u.shape.support(), cells = ProcessUnit.cabinCells(total);
        double length = total / cells, wc = Math.min(4, Math.max(1.5, .4 * w)), yr = y1 + .6 * (w - wc) / 2, walk = 1.2, process = Math.min(.6, wc / 2);
        // The convection section high enough for its outlet's row and its inlet's two rows over it (one free block between
        // their pipes, owner rule 2026-10-17).
        double yConvection = Math.ceil(yr + .2 + process / 2 - .5) + .5, hc = Math.max(Math.min(5, Math.max(2, .25 * w + 1)), yConvection + 2.2 - yr);
        // One cell in the middle, or two either side of an aisle; the convection section over the middle, over a twin's
        // aisle and half its throat into each cell. A wall outside the convection section is an eave, its roof slope rising
        // to the section's side; a twin's inner wall stands under the section, up to it.
        double gap = cells == 2 ? AISLE : 0, half = (cells * w + gap) / 2;
        double a = ProcessUnit.centre(half + .12 + walk + .05 + 2 * Access.CAGE_HALF + .1), zs = 1, ze = zs + length, c0 = a - (wc + gap) / 2, c1 = a + (wc + gap) / 2;
        double[] cellX = cells == 1 ? new double[]{a} : new double[]{a - (gap + w) / 2, a + (gap + w) / 2};
        int bays = Math.max(2, (int) Math.round(length / 3)), out = (int) Math.floor(w / 2 - .5);
        double cased = ProcessUnit.casing(ProcessUnit.legDepth(w)), low = y0 - ProcessUnit.legDepth(w), rise = yr - y1;
        for (double ac : cellX) {
            double x0 = ac - w / 2, x1 = ac + w / 2;
            boolean eave0 = x0 < c0 - 1e-9, eave1 = x1 > c1 + 1e-9;
            double top0 = eave0 ? y1 : yr, top1 = eave1 ? y1 : yr, run0 = c0 - x0, run1 = x1 - c1;
            // The walls, the end walls up to the roof, the floor's underside and the roof's slopes.
            u.mesh.flat(List.of(new double[]{x0, y0, zs}, new double[]{x0, top0, zs}, new double[]{x0, top0, ze}, new double[]{x0, y0, ze}), new double[]{-1, 0, 0}, Material.HEATER);
            u.mesh.flat(List.of(new double[]{x1, y0, zs}, new double[]{x1, y0, ze}, new double[]{x1, top1, ze}, new double[]{x1, top1, zs}), new double[]{1, 0, 0}, Material.HEATER);
            u.mesh.flat(List.of(new double[]{x0, y0, zs}, new double[]{x0, y0, ze}, new double[]{x1, y0, ze}, new double[]{x1, y0, zs}), new double[]{0, -1, 0}, Material.HEATER);
            for (double z : new double[]{zs, ze}) {
                var outline = new ArrayList<double[]>(List.of(new double[]{x0, y0, z}, new double[]{x1, y0, z}, new double[]{x1, top1, z}));
                if (eave1) outline.add(new double[]{c1, yr, z});
                if (eave0) outline.add(new double[]{c0, yr, z});
                outline.add(new double[]{x0, top0, z});
                u.mesh.flat(outline, new double[]{0, 0, z == zs ? -1 : 1}, Material.HEATER);
            }
            if (eave0) u.mesh.flat(List.of(new double[]{x0, y1, zs}, new double[]{c0, yr, zs}, new double[]{c0, yr, ze}, new double[]{x0, y1, ze}), new double[]{-rise, run0, 0}, Material.HEATER);
            if (eave1) u.mesh.flat(List.of(new double[]{x1, y1, zs}, new double[]{c1, yr, zs}, new double[]{c1, yr, ze}, new double[]{x1, y1, ze}), new double[]{rise, run1, 0}, Material.HEATER);
            u.solids.add(Solid.box(new double[]{x0, y0, zs}, new double[]{x1, y1, ze}));
            u.volumes.add(Solid.box(new double[]{x0 + .1, y0 + .1, zs + .1}, new double[]{x1 - .1, y1, ze - .1}));
            // Under the roof in three steps, each inside the slopes at its top.
            for (int k = 0; k < 3; k++) {
                double b0 = y1 + k * rise / 3, b1 = b0 + rise / 3, lo = eave0 ? x0 + (k + 1) * run0 / 3 + .05 : x0, hi = eave1 ? x1 - (k + 1) * run1 / 3 - .05 : x1;
                u.solids.add(Solid.box(new double[]{lo, b0, zs}, new double[]{hi, b1, ze}));
                u.volumes.add(Solid.box(new double[]{lo, b0, zs + .1}, new double[]{hi, b1, ze - .1}));
            }
            for (double[] p : new double[][]{{x0, zs, x1, zs}, {x1, zs, x1, ze}, {x1, ze, x0, ze}, {x0, ze, x0, zs}}) u.segment(new double[]{p[0], y1, p[1]}, new double[]{p[2], y1, p[3]});
            // Fireproofed legs and casing columns every 3 m or so; a girder under the floor round its edge; X-bracing in the
            // end bays and every third, knee braces in the others and across both ends; an eave beam along each eave wall.
            for (int k = 0; k <= bays; k++) {
                double z = zs + length * k / bays;
                for (int side = -1; side <= 1; side += 2) {
                    double wall = ac + side * w / 2, leg = ac + side * (w / 2 - .15);
                    u.leg(leg, z, y0, cased, new double[]{1, 0, 0});
                    u.seam(new double[]{wall, y0, z}, new double[]{wall, side < 0 ? top0 : top1, z}, new double[]{side, 0, 0}, true);
                    if (k == bays) continue;
                    double[] p = {leg, z}, q = {leg, zs + length * (k + 1) / bays};
                    if (k == 0 || k == bays - 1 || k % 3 == 1) u.brace(p, q, .6, low, .15, ProcessUnit.BRACE_TIER);
                    else u.knees(p, q, low, cased);
                }
            }
            // The leg casings cover the girder ends. The floor and the end legs also cover the side girders’ tops.
            for (int side = -1; side <= 1; side += 2) {
                double leg = ac + side * (w / 2 - .15);
                u.box(new double[]{leg - ProcessUnit.GIRDER_HALF, low, zs - cased / 2}, new double[]{leg + ProcessUnit.GIRDER_HALF, y0, ze + cased / 2}, Mesh.ALL_FACES & ~(8 | 16 | 32), Material.STEELWORK, true);
            }
            for (double z : new double[]{zs, ze}) {
                double left = ac - (w / 2 - .15), right = ac + (w / 2 - .15);
                u.box(new double[]{left + cased / 2, low, z - ProcessUnit.GIRDER_HALF}, new double[]{right - cased / 2, y0, z + ProcessUnit.GIRDER_HALF}, Mesh.ALL_FACES & ~(1 | 2), Material.STEELWORK, true);
                u.knees(new double[]{left, z}, new double[]{right, z}, low, cased);
            }
            for (int side = -1; side <= 1; side += 2) {
                if (!(side < 0 ? eave0 : eave1)) continue;
                double wall = ac + side * w / 2, outer = wall + side * .15;
                u.box(new double[]{Math.min(wall, outer), y1 - .25, zs - .1}, new double[]{Math.max(wall, outer), y1, ze + .1}, Material.HEATER, false);
            }
            // Header boxes on both end walls for the side walls' tube bends, panelled; the crossover between the back ones.
            for (int side = -1; side <= 1; side += 2) {
                double x = ac + side * out;
                for (int end = 0; end < 2; end++) {
                    double[] lo = {x - .4, floor, end == 0 ? zs - ProcessUnit.HEADER_BOX : ze}, hi = {x + .4, y1 - .4, end == 0 ? zs : ze + ProcessUnit.HEADER_BOX};
                    u.mesh.box(lo, hi, Mesh.ALL_FACES & ~(end == 0 ? 32 : 16), Material.HEATER);
                    u.solids.add(Solid.box(lo, hi));
                    u.panels(lo, hi, 2, end == 0 ? -1 : 1, 1, Math.max(2, (int) Math.round((hi[1] - lo[1]) / 1.3)));
                }
            }
            double cross = .06 + .008 * w, yCross = Math.floor(y1 - 1.2) + .5, zCross = ze + ProcessUnit.HEADER_BOX + .35;
            double rearFace = ze + ProcessUnit.HEADER_BOX - .05;
            u.sweptHeader(cross, Material.CLADDING, null, new double[]{ac + out, yCross, rearFace},
                    new double[]{ac + out, yCross, zCross}, new double[]{ac - out, yCross, zCross},
                    new double[]{ac - out, yCross, rearFace});
        }
        if (cells == 2) u.mesh.flat(List.of(new double[]{a - gap / 2, yr, zs}, new double[]{a + gap / 2, yr, zs}, new double[]{a + gap / 2, yr, ze}, new double[]{a - gap / 2, yr, ze}),
                new double[]{0, -1, 0}, Material.HEATER);
        // Burners in one row of each cell (two from 7 m wide) under the floor, a header along each row and one across the front.
        double duty = UnitRatings.heaterDuty(Kind.CABIN_HEATER, w, total), register = .25 + .015 * w, yFuel = Math.floor(y0 - 1.2 - .5) + .5, pipe = .05 + .004 * w * Math.sqrt(cells);
        var rows = new ArrayList<Double>();
        for (double ac : cellX) {
            if (w <= 6) rows.add(ac);
            else {
                rows.add(ac - w / 4);
                rows.add(ac + w / 4);
            }
        }
        int each = Math.max(2, Math.min((int) Math.round(duty / 4 / rows.size()), (int) Math.floor((length - 1) / (2.6 * register + .2))));
        var at = new double[rows.size() * each][];
        for (int row = 0; row < rows.size(); row++)
            for (int i = 0; i < each; i++) at[row * each + i] = new double[]{rows.get(row), zs + length * (i + .5) / each};
        u.burners(at, register, y0);
        double zHeader = zs + .3;
        for (int row = 0; row < rows.size(); row++) {
            double x = rows.get(row);
            for (int i = 0; i < each - 1; i++) u.burnerRiser(x, at[row * each + i][1], yFuel, y0, pipe);
            double zLast = at[(row + 1) * each - 1][1];
            // Outer rows form the cross header from the inlet. Inner rows tee into it.
            // Each row turns up into its last burner, with enough straight length inside the muffler for the elbow.
            double startX = row == 0 || row == rows.size() - 1 ? a : x;
            if (startX != a) u.tee(new double[]{x, yFuel, zHeader}, 0, pipe, pipe, Material.PIPE);
            u.fuelPipe(pipe, new double[]{startX, yFuel, zHeader}, new double[]{x, yFuel, zHeader},
                    new double[]{x, yFuel, zLast}, new double[]{x, y0 - ProcessUnit.BURNER_DROP + .15, zLast});
        }
        // The convection section along the whole roof, a stack over each of its parts (a twin's flue gas through stacks
        // √2 as wide).
        double y2 = yr + hc, stack = Math.min(3.5, (.25 * w + .3) * Math.sqrt(cells));
        int convection = (int) Math.ceil(yr + .05);
        u.convection(c0, c1, zs, ze, yr, y2);
        int stacks = Math.max(1, (int) Math.round(length / 15));
        for (int j = 0; j < stacks; j++) {
            double zj = zs + length * (j + .5) / stacks, room = Math.min(length / stacks / 2 - .2, Math.max((c1 - c0) / 2, stack / 2 + .3));
            var breeching = new Breeching(c0, c1, zj - room, zj + room);
            double neck = breeching.neck(y2, stack), stackTop = Math.min(neck + ProcessUnit.MAX_STACK, ProcessUnit.stackTop(neck, y1));
            u.stack(a, zj, stack, ProcessUnit.sides(stack), y2, stackTop, Material.HEATER, breeching, true);
            u.mouth("stack_top_" + j, a, zj, .92 * stack / 2, stackTop);
        }
        // Nozzles at the front: the convection coil's at its header box; one cell's radiant coil in at the left header box
        // (+x, seen from the constructor) and out of the right one; a twin's coils fed from an inlet manifold between their inner header boxes and joined in
        // an outlet manifold between their outer ones, both across the front of the aisle.
        double feed = ColumnStructure.size(.1 + .02 * w * Math.sqrt(cells), process), zIn = zs - ProcessUnit.HEADER_BOX + .03, yIn = Math.floor(y1 - 1.2) + .5, yOut = floor + .5;
        double yConvIn = Math.floor(y2 - .7) + .5;
        // The convection inlet's row can stand over its header box's top: a fixed neck runs back into the casing.
        u.mesh.pipework().prism(Mesh.Frame.of(new double[]{a, yConvIn, 0}, 2, 1), feed / 2, zIn, zs + .03, ProcessUnit.sides(feed), Material.PIPE);
        u.rootedNozzle(ProcessUnit.front(Role.CONVECTION_INLET, a, yConvIn, zIn, feed), feed / 2, Material.PIPE);
        u.nozzles.add(ProcessUnit.front(Role.CONVECTION_OUTLET, a, yConvection, zIn, feed));
        if (cells == 1) {
            u.nozzles.add(ProcessUnit.front(Role.RADIANT_INLET, a + out, yIn, zIn, feed));
            u.nozzles.add(ProcessUnit.front(Role.RADIANT_OUTLET, a - out, yOut, zIn, feed));
        } else {
            double manifold = feed / 2 + .05, zm = zs - ProcessUnit.HEADER_BOX - manifold - .1, face = zs - ProcessUnit.HEADER_BOX;
            double inletLeft = cellX[0] + out, inletRight = cellX[1] - out;
            double outletLeft = cellX[0] - out, outletRight = cellX[1] + out;
            u.sweptHeader(manifold, Material.PIPE, Role.RADIANT_INLET, new double[]{inletLeft, yIn, face},
                    new double[]{inletLeft, yIn, zm}, new double[]{inletRight, yIn, zm},
                    new double[]{inletRight, yIn, face});
            u.sweptHeader(manifold, Material.PIPE, Role.RADIANT_OUTLET, new double[]{outletLeft, yOut, face},
                    new double[]{outletLeft, yOut, zm}, new double[]{outletRight, yOut, zm},
                    new double[]{outletRight, yOut, face});
            // The neck must begin inside the fixed header even when the connected line is wider than it.
            var root = new ProcessUnit.NozzleRoot(feed / 2, manifold, Double.POSITIVE_INFINITY, Material.PIPE);
            u.nozzleRoots.put(u.nozzles.size(), root);
            u.nozzles.add(ProcessUnit.front(Role.RADIANT_INLET, a, yIn, zm, feed));
            u.nozzleRoots.put(u.nozzles.size(), root);
            u.nozzles.add(ProcessUnit.front(Role.RADIANT_OUTLET, a, yOut, zm, feed));
        }
        double zFuel = zHeader + .03, fuel = .3;
        u.rootedNozzle(new Nozzle(Role.FUEL, new double[]{a, yFuel, zFuel}, 2, -1, zFuel - Math.floor(zs - ProcessUnit.NECK),
                ColumnStructure.size(.05 + .003 * duty, fuel), 0), .85 * pipe, Material.PIPE);
        // The walkways and ladders of each eave wall: the hearth walkway; on walls 6 m or more a side walkway under the
        // eaves, reached from the hearth walkway by one side-step ladder however long (owner 2026-12-01: no walkway
        // between, "one 10m ladder"); the convection walkway from it. Peep doors over each walkway in every bay but where a
        // ladder stands, an access door over the hearth walkway in the middle bay.
        var walkways = new ArrayList<Integer>();
        if (y1 - 2.4 - floor >= 3) walkways.add((int) (y1 - 2.4));
        int count = walkways.size();
        // The convection walkway's ladder stands at the back gable on the side whose highest walkway runs to the back end
        // (its own ladder from the walkway under it at the front): the left on an odd count, else the right.
        int gable = count % 2 == 1 ? -1 : 1;
        // The front gallery (owner choice 2026-12-01, port access option A): every port on the front face but the fuel's
        // (from grade) is reached from a deck GALLERY deep just outside the front, its top 0.3 to 1.5 m under the port: at a
        // walkway's level (the hearth, a side walkway), else at a level of its own 1.375 m under it, on the port's side of
        // its pipe, reached by a ladder from the walkway under it. The convection section's two ports, one over the other,
        // share one deck at the convection walkway's level across its front header box, on brackets off it, joined to both
        // convection walkways (owner 2026-12-01: "Deck at walkway level", the inlet 2.4 m over it reached jumping). A deck
        // leaves out every pipe column whose block row it fills (its deck's and its handrail's), so the player's pipes run
        // straight out between pieces.
        var fronts = new ArrayList<double[]>();
        double faceZ = Double.MAX_VALUE;
        for (var nz : u.nozzles)
            if (nz.axis() == 2 && nz.sign() < 0) {
                boolean header = nz.role() == Role.CONVECTION_INLET || nz.role() == Role.CONVECTION_OUTLET;
                fronts.add(new double[]{nz.base()[0], nz.base()[1], nz.role() == Role.FUEL ? 1 : header ? 2 : 0});
                faceZ = Math.min(faceZ, nz.base()[2] - nz.length());
            }
        double zBack = faceZ - Access.GAP, zFront = zBack - GALLERY, leftX = cellX[0] - w / 2 - .12, rightX = cellX[cellX.length - 1] + w / 2 + .12;
        var reach = new ArrayList<Integer>(walkways);
        reach.addFirst(floor);
        reach.add(convection);
        var galleries = new java.util.TreeMap<Integer, Gallery>();
        galleries.put(convection, new Gallery(convection, true, 0, convection, c0 - ROOF_WALK, c1 + ROOF_WALK));
        for (var p : fronts) {
            if (p[2] > 0) continue;
            int served = -1;
            for (int level : reach) {
                double dh = p[1] - level - Access.DECK;
                if (dh >= .3 && dh <= 1.5) served = Math.max(served, level);
            }
            if (served >= 0) {
                galleries.putIfAbsent(served, new Gallery(served, false, 0, served, leftX - walk, rightX + walk));
                continue;
            }
            int level = (int) Math.floor(p[1]) - 1, base = floor, s = p[0] >= a ? 1 : -1;
            for (int r : reach) if (r <= level - 1) base = Math.max(base, r);
            boolean conv = base == convection;
            double col = Math.floor(p[0]), inner = s > 0 ? col + 1 + CLEAR : col - CLEAR, outer = conv ? (s > 0 ? c1 + ROOF_WALK : c0 - ROOF_WALK) : (s > 0 ? rightX + walk : leftX - walk);
            galleries.putIfAbsent(level, new Gallery(level, conv, s, base, Math.min(inner, outer), Math.max(inner, outer)));
        }
        // A walkway's gallery less than 2 m under a level of its own beside a wall would leave no headroom: it keeps to the
        // other side of that level's port column.
        for (var g : List.copyOf(galleries.values())) {
            var lower = galleries.get(g.base());
            if (g.side() == 0 || g.conv() || lower == null || g.level() - g.base() >= 2) continue;
            galleries.put(lower.level(), g.side() > 0 ? lower.span(lower.lo(), Math.min(lower.hi(), g.lo() - 1)) : lower.span(Math.max(lower.lo(), g.hi() + 1), lower.hi()));
        }
        // The levels each side's walkways come forward at to a gallery: where a walkway's gallery reaches past that side's
        // walkway, and where a level of its own takes its ladder.
        var forward = List.of(new java.util.HashSet<Integer>(), new java.util.HashSet<Integer>());
        for (var g : galleries.values()) {
            if (g.side() != 0 || g.conv()) {
                for (int side = -1; side <= 1; side += 2) if (g.conv() || side == g.side()) forward.get((side + 1) / 2).add(g.base());
                continue;
            }
            for (int side = -1; side <= 1; side += 2) {
                double band = g.band(side, c0, c1, leftX, rightX, walk);
                if (band > g.lo() && band < g.hi()) forward.get((side + 1) / 2).add(g.level());
            }
        }
        // The back galleries' inner edge: behind the convection walkway's crossing, clear of the radiant crossover.
        double zRing = ze + ProcessUnit.HEADER_BOX + ROOF_WALK;
        for (int side = -1; side <= 1; side += 2) {
            double wall = side < 0 ? cellX[0] - w / 2 : cellX[cellX.length - 1] + w / 2, wallX = wall + side * .12, edge = side < 0 ? c0 : c1;
            double[] outward = {side, 0, 0}, along = {0, 0, 1};
            // The wall's end the first side-step ladder stands at (the back's on the left, the front's on the right), the
            // grade ladder's at the other, and the way along z from the first to the other.
            double first = side < 0 ? zs : ze, last = side < 0 ? ze : zs, in = side < 0 ? 1 : -1;
            double zGrade = last - in * .6, zMid = first + in * .5, start = zs - .305;
            var ahead = forward.get((side + 1) / 2);
            u.platform(new Access.Line(new double[]{wallX, 0, start}, along, outward, length + .605), floor, walk, !ahead.contains(floor), false,
                    zGrade - Access.WALK_THROUGH - start, zGrade + Access.WALK_THROUGH - start);
            // From the front gallery's own edge to the back one's, a gap short of their lines: a slit was left between the decks.
            double zDeck = zBack - Access.GAP, zRear = zRing + Access.GAP;
            if (ahead.contains(floor)) toFront(u, wallX, side, walk, false, floor, zDeck, start);
            toFront(u, wallX, side, walk, false, floor, start + length + .605, zRear);
            // The climb from grade up the walkway's outer edge.
            double zRest = Math.min(zGrade, zGrade - in * 1.2) - .6;
            u.climb(new Access.Line(new double[]{wallX + side * walk, 0, zRest}, along, outward, 2.4), 0, floor + Access.DECK, zGrade - zRest);
            int top = floor;
            var ladderAt = new double[count];
            for (int i = 0; i < count; i++) {
                boolean atFirst = i % 2 == 0;
                double zl = ladderAt[i] = atFirst ? zMid : last - in * .5;
                // The walkway from beside its ladder (open there: the climber steps off sideways) to the wall's other end.
                double open = zl + (atFirst ? in : -in) * .55, closed = atFirst ? last + in * .3 : first - in * .3, from = Math.min(open, closed), to = Math.max(open, closed);
                // The highest goes on past the back end to the back gallery, from its back end or from beside its ladder
                // there; one between ends at the back wall (owner 2026-12-01: no middle back gallery).
                boolean front = ahead.contains(walkways.get(i)), ring = i == count - 1;
                u.platform(new Access.Line(new double[]{wallX, 0, from}, along, outward, to - from), walkways.get(i), walk, from == closed && !front,
                        to == closed && !ring);
                if (ring) toFront(u, wallX, side, walk, false, walkways.get(i), to == closed ? to : zl + .55, zRear);
                // On to the front gallery: from its closed front end, or from beside its ladder at the front (the climber
                // steps off either way).
                if (front) toFront(u, wallX, side, walk, false, walkways.get(i), zDeck, from == closed ? from : zl - .55);
                u.ladder(wallX + side * Access.STANDOFF, zl, outward, Access.STANDOFF, top + Access.DECK, walkways.get(i) + Access.DECK + Access.LANDING, false);
                top = walkways.get(i);
            }
            // The convection walkway (owner choice 2026-12-01, "1 m walkway round box"): ROOF_WALK wide along the convection
            // section's side at its foot on brackets off its casing, on past the back end (without brackets) to the corner of
            // the crossing behind its back header box. No crossing at the front: the convection nozzles stand on the front
            // header box at the walkway's height and their pipes leave straight ahead.
            double back = zRing;
            u.platform(new Access.Line(new double[]{edge, 0, zs}, along, outward, length), convection, ROOF_WALK,
                    Access.ALL_PARTS | Access.NARROW | Access.NARROW_SIDE, !ahead.contains(convection), false);
            if (ahead.contains(convection)) toFront(u, edge, side, ROOF_WALK, true, convection, zs - ProcessUnit.HEADER_BOX, zs);
            u.platform(new Access.Line(new double[]{edge, 0, ze}, along, outward, back - ze), convection, ROOF_WALK,
                    Access.RAILED | Access.WALL_EDGE | Access.NARROW | Access.NARROW_SIDE, false, true);
            if (side == gable) {
                // The crossing on brackets off the back header box, open onto the side walkways at its ends, and its ladder
                // walked through near this side's corner, up the back gable from the highest back gallery.
                double xl = edge - side * .6;
                double[] across = {1, 0, 0}, behind = {0, 0, 1};
                u.platform(new Access.Line(new double[]{c0, 0, ze + ProcessUnit.HEADER_BOX}, across, behind, c1 - c0), convection, ROOF_WALK,
                        Access.ALL_PARTS | Access.NARROW_SIDE, false, false,
                        xl - c0 - Access.WALK_THROUGH, xl - c0 + Access.WALK_THROUGH);
                u.ladder(xl, back + .05, behind, .05, top + Access.DECK, convection + Access.DECK + Access.LANDING, true);
            }
            for (int k = 0; k < bays; k++) {
                double z = zs + length * (k + .5) / bays;
                for (int j = 0; j <= count; j++) {
                    boolean ladderThere = j < count && Math.abs(z - ladderAt[j]) < .7 || j > 0 && Math.abs(z - ladderAt[j - 1]) < .7;
                    if (!ladderThere) u.door(wall, z, side, (j == 0 ? floor : walkways.get(j - 1)) + Access.DECK + 1.4, .125, .15);
                }
                if (k == bays / 2 && Math.abs(z - zMid) > 1) u.door(wall, z + .7, side, floor + Access.DECK + .4, .3, .3);
            }
        }
        // The back galleries (owner 2026-12-01: "platform should cover the back as well"; none at a walkway between): at
        // the hearth's and the highest side walkway's level a deck MIN_DECK deep across the back behind the radiant
        // crossover, joined by both side walkways, so those levels run round; the highest carries the convection walkway's
        // ladder. On 0.2 m posts from grade inside the side walls' lines, every 3 m or less, with a beam under each deck there;
        // the posts pass inside the lower deck's rails.
        var rings = new ArrayList<Integer>(List.of(floor));
        if (count > 0) rings.add(walkways.getLast());
        double ringLadder = (gable < 0 ? c0 : c1) - gable * .6, ringFrom = leftX - walk, ringTo = rightX + walk, zOut = zRing + Access.MIN_DECK, ringPost = .2;
        for (int level : rings) {
            double run = ringTo - ringFrom;
            u.platform(new Access.Line(new double[]{ringFrom, 0, zRing}, new double[]{1, 0, 0}, new double[]{0, 0, 1}, run), level, Access.MIN_DECK, Access.RAILED | Access.WALL_EDGE,
                    true, true);
            var joins = new ArrayList<Double>(List.of(Access.GAP, walk - Access.GAP));
            if (level == rings.getLast()) joins.addAll(List.of(ringLadder - ringFrom - Access.WALK_THROUGH, ringLadder - ringFrom + Access.WALK_THROUGH));
            joins.addAll(List.of(run - walk + Access.GAP, run - Access.GAP));
            u.rails(new Access.Line(new double[]{ringFrom, 0, zOut}, new double[]{1, 0, 0}, new double[]{0, 0, -1}, run), level, Access.MIN_DECK - Access.GAP, false, false,
                    joins.stream().mapToDouble(Double::doubleValue).toArray());
        }
        int ringSpans = Math.max(1, (int) Math.ceil((rightX - leftX - .3) / 3));
        for (int j = 0; j <= ringSpans; j++) {
            double x = leftX + .15 + (rightX - leftX - .3) * j / ringSpans;
            for (double z : new double[]{zRing + Access.GAP + ringPost / 2 + .07, zOut - ringPost / 2 - .04}) u.post(x, z, 0, rings.getLast() - ringPost, ringPost, true);
            for (int level : rings) u.beam(new double[]{x - ringPost / 2, level - ringPost, zRing + Access.GAP}, new double[]{x + ringPost / 2, level, zOut});
        }
        // The galleries in pieces between the pipe columns, railed round but where the walkways come forward onto them (or a
        // level of its own's ladder lands), closed at every end. The convection section's stands against its front header
        // box on brackets off it, railed at its back past the header box (owner 2026-12-01: "One deck, brackets"); the others on
        // 0.2 m posts from grade at both edges at each piece's ends and every 3 m or less (none in a port's column), with a
        // beam under each deck there.
        var posts = new java.util.TreeMap<Double, Integer>();
        double[] down = {0, 0, -1}, up = {0, 0, 1}, across = {1, 0, 0};
        for (var g : galleries.values()) {
            double back = g.conv() ? zs - ProcessUnit.HEADER_BOX : zBack;
            var cuts = new ArrayList<double[]>();
            for (var p : fronts) {
                int row = (int) Math.floor(p[1]);
                if (row == g.level() || row == g.level() + 1) cuts.add(new double[]{Math.floor(p[0]) - CLEAR, Math.floor(p[0]) + 1 + CLEAR});
            }
            cuts.sort((p, q) -> Double.compare(p[0], q[0]));
            var pieces = new ArrayList<double[]>();
            double x = g.lo();
            for (var cut : cuts) {
                if (cut[1] <= x || cut[0] >= g.hi()) continue;
                if (cut[0] - x >= .3) pieces.add(new double[]{x, cut[0]});
                x = Math.max(x, cut[1]);
            }
            if (g.hi() - x >= .3) pieces.add(new double[]{x, g.hi()});
            var openings = new ArrayList<double[]>();
            double xl = g.band(g.side(), c0, c1, leftX, rightX, walk);
            if (g.side() != 0) openings.add(new double[]{xl - Access.WALK_THROUGH, xl + Access.WALK_THROUGH});
            else if (g.conv()) openings.add(new double[]{c0 - ROOF_WALK + Access.GAP, c1 + ROOF_WALK - Access.GAP});
            else
                for (int side = -1; side <= 1; side += 2) {
                    double band = (g.conv() ? ROOF_WALK : walk) / 2, mid = g.band(side, c0, c1, leftX, rightX, walk);
                    openings.add(new double[]{mid - band + Access.GAP, mid + band - Access.GAP});
                }
            for (var piece : pieces) {
                double x0 = piece[0], x1 = piece[1];
                u.platform(new Access.Line(new double[]{x0, 0, back}, across, down, x1 - x0), g.level(), GALLERY,
                        g.conv() ? Access.ALL_PARTS | Access.NARROW : Access.RAILED | Access.WALL_EDGE,
                        true, true);
                var gaps = new ArrayList<Double>();
                for (var o : openings) {
                    if (o[1] <= x0 || o[0] >= x1) continue;
                    gaps.add(o[0] - x0);
                    gaps.add(o[1] - x0);
                }
                u.rails(new Access.Line(new double[]{x0, 0, back - GALLERY}, across, up, x1 - x0), g.level(), GALLERY - Access.GAP, false, false,
                        gaps.stream().mapToDouble(Double::doubleValue).toArray());
                if (g.conv()) continue;
                // Posts inside the side walls' lines: the ends over the walkways' bands carry on from them, clear of the
                // climbs from grade at the walls' corners.
                double p0 = Math.max(x0, leftX) + .15, p1 = Math.min(x1, rightX) - .15;
                if (p1 < p0) continue;
                int spans = Math.max(1, (int) Math.ceil((p1 - p0) / 3));
                for (int j = 0; j <= spans; j++) posts.merge(p0 + (p1 - p0) * j / spans, g.level(), Math::max);
            }
            for (int side = -1; side <= 1; side += 2)
                if (!g.conv() && side == g.side())
                    u.ladder(g.band(side, c0, c1, leftX, rightX, walk), back + .05, up, .05, g.base() + Access.DECK, g.level() + Access.DECK + Access.LANDING, true);
        }
        double post = .2, beam = .2, last = Double.NEGATIVE_INFINITY;
        for (var station : posts.entrySet()) {
            double x = station.getKey();
            boolean clear = x - last >= .6;
            for (var p : fronts) clear &= x < Math.floor(p[0]) - post / 2 - .05 || x > Math.floor(p[0]) + 1 + post / 2 + .05;
            if (!clear) continue;
            last = x;
            int high = station.getValue();
            for (var p : posts.subMap(x, true, x + .6, false).values()) high = Math.max(high, p);
            for (double z : new double[]{zFront + post / 2 + .05, zBack - post / 2 - .05 - Access.FLUSH}) u.post(x, z, 0, high - beam, post, true);
            for (var g : galleries.values())
                if (!g.conv() && g.level() <= high && x > g.lo() && x < g.hi())
                    u.beam(new double[]{x - post / 2, g.level() - beam, zFront}, new double[]{x + post / 2, g.level(), zBack - Access.GAP - Access.FLUSH});
        }
    }

    /**
     * A walkway's piece {@code width} out from the wall line at {@code x} towards {@code side}, at {@code level}, from a
     * front gallery's back edge {@code from} to the walkway's front end {@code to}: open at both ends, railed on both edges
     * (in front of the end wall nothing stands at its inner edge). A {@code roof} piece runs from the convection walkway.
     */
    private static void toFront(ProcessUnit u, double x, int side, double width, boolean roof, int level, double from, double to) {
        double[] along = {0, 0, 1};
        // The convection header is inset from the casing. Let the inner guard follow that
        // recess so the player's shoulder clears it when coming along the side walkway.
        double extra = roof ? 1.0 / ShapeRasterizer.SOLID_RESOLUTION : 0;
        int narrowSide = roof ? Access.NARROW_SIDE : 0;
        u.platform(new Access.Line(new double[]{x - side * extra, 0, from}, along, new double[]{side, 0, 0}, to - from),
                level, width + extra, Access.RAILED | Access.WALL_EDGE | narrowSide, false, false);
        u.rails(new Access.Line(new double[]{x + side * width, 0, from}, along, new double[]{-side, 0, 0}, to - from),
                level, width + extra - Access.GAP, narrowSide, false, false);
    }

    /**
     * A front gallery at {@code level} from x {@code lo} to {@code hi}: one of a walkway ({@code side} 0; along the
     * convection walkway's when {@code conv}), or a level of its own on {@code side} of its port's column, reached by a
     * ladder from the walkway at {@code base}.
     */
    private record Gallery(int level, boolean conv, int side, int base, double lo, double hi) {
        Gallery span(double from, double to) {
            return new Gallery(level, conv, side, base, from, to);
        }

        /** The middle of {@code side}'s walkway band this gallery meets (its base's, for a level of its own). */
        double band(int side, double c0, double c1, double leftX, double rightX, double walk) {
            return conv ? (side < 0 ? c0 - ROOF_WALK / 2 : c1 + ROOF_WALK / 2) : (side < 0 ? leftX - walk / 2 : rightX + walk / 2);
        }
    }

    /**
     * How far a gallery's piece stops short of a pipe column's block faces, m: the cells a facet reaches are the unit's,
     * and the rail posts at a closed end stand half a bar (1/32 m) past it.
     */
    static final double CLEAR = .06;

    /** A front gallery's depth, m (owner choice 2026-12-01, port access option A): a player's room beside a ladder's landing. */
    static final double GALLERY = 1.3;

    /** A twin cabin's aisle between its cells' inner walls, m: room for a player between the legs' pedestals. */
    static final double AISLE = 1.5;

    /**
     * The convection walkway's width, m: a narrow service walkway round the convection section's foot (owner choice
     * 2026-12-01; plant walkways 0.75 to 1.2 m); 0.75 m clear between the casing and the handrail's band, a 0.6 m player's
     * room on whole-voxel collision.
     */
    static final double ROOF_WALK = 1.0;
}
