package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.PrimeMoverDesign.TurbineDimensions;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;
import com.wormzjl.icheme.science.machine.PrimeMover;

import java.util.List;

import static com.wormzjl.icheme.science.equipment.PrimeMoverDesign.across;
import static com.wormzjl.icheme.science.equipment.PrimeMoverDesign.loft;
import static com.wormzjl.icheme.science.equipment.PrimeMoverDesign.up;

/** Exhaust stacks fed by a rectangular duct, optionally downstream of heat recovery. */
final class TurbineExhaustDesign {
    private TurbineExhaustDesign() {}

    static void buildAttached(ProcessUnit u, TurbineDimensions dimensions, double ax, double neck, double diffuserHalf,
                              boolean recovery) {
        var model = PrimeMoverDesign.model(u.shape);
        // The visual outside diameter is independent of the gas-side hydraulic area.
        double stackRadius = Math.max(.24, .70 * new PrimeMover(model).stackDiameter() / 2);
        double barrelRadius = stackRadius + Math.clamp(.45 * stackRadius, .18, .42);
        double anchorRadius = barrelRadius + Math.min(.09, .12 * stackRadius);
        double ys = dimensions.shaftY();
        double foundation = PrimeMoverDesign.PLINTH, deck = foundation + .2;
        double foundationHalf = Math.max(.43 * dimensions.width() + .12, anchorRadius + .04);
        double exhaustHeight = Math.max(ys + .28 * dimensions.width() + .35, 2 * stackRadius + .5);
        double ductHeight = recovery ? exhaustHeight : Math.max(exhaustHeight, ys + diffuserHalf);
        double inletEnd = neck - .25 - Math.max(1.1, .8 * stackRadius);
        double padInlet = inletEnd - (recovery ? 6.4 * dimensions.scale() + 2.3 : 0);
        double padEnd = padInlet - (2 * stackRadius + 1.1);
        double stackZ = (padEnd + padInlet) / 2;
        double boilerHalf = Math.max(foundationHalf, .66 * dimensions.width());
        double boilerRoof = exhaustHeight + Math.max(1.2, .6 * dimensions.height());

        double breechHalf = .90 * barrelRadius;
        double breechFloor = deck + .18;
        // Preserve at least the area of the drawn round exhaust outlet, including on the smallest stack.
        double breechRoof = Math.max(ductHeight, breechFloor + Math.PI * diffuserHalf * diffuserHalf / (2 * breechHalf));
        double breechStart = padInlet + .35;

        if (recovery) {
            double steamSize = PrimeMoverDesign.steamNozzle(model);
            double feedSize = PipeSizes.od(Math.sqrt(4 * PrimeMoverDesign.designSteam(model) / 1000 / PrimeMoverDesign.WATER_SPEED / Math.PI), .05, .4);
            double header = Math.max(.18, Math.max(steamSize, feedSize) / 2 + .06);
            double feedZ = Math.floor(padInlet + .8) + .5;
            breechStart = Math.min(padInlet + .70, feedZ - header - .08);
            loft(u, across(ax - diffuserHalf, ys - diffuserHalf, ax + diffuserHalf, ys + diffuserHalf, neck),
                    across(ax - boilerHalf, deck, ax + boilerHalf, boilerRoof, inletEnd),
                    new double[]{ax, (ys + boilerRoof) / 2, (neck + inletEnd) / 2}, Material.CLADDING);
            u.solids.add(Solid.box(new double[]{ax - diffuserHalf, ys - diffuserHalf, inletEnd},
                    new double[]{ax + diffuserHalf, ys + diffuserHalf, neck}));
            u.box(new double[]{ax - boilerHalf, deck, breechStart}, new double[]{ax + boilerHalf, boilerRoof, inletEnd},
                    Mesh.ALL_FACES & ~(16 | 32), Material.TOWER_PANEL, true);
            breechOpening(u.mesh, ax, breechStart, boilerHalf, deck, boilerRoof, breechHalf, breechFloor, breechRoof, 16);
            for (int side : new int[]{-1, 1}) {
                double x = ax + side * (boilerHalf - .15);
                for (double z : new double[]{breechStart + .35, (breechStart + inletEnd) / 2, inletEnd - .35})
                    u.box(new double[]{x - .1, foundation, z - .1}, new double[]{x + .1, boilerRoof, z + .1}, Material.STEELWORK, true);
            }
            waterPort(u, Role.STEAM, ax, Math.floor(inletEnd - .8) + .5, boilerHalf, boilerRoof, header, steamSize);
            waterPort(u, Role.FEEDWATER, ax, feedZ, boilerHalf, boilerRoof, header, feedSize);
            u.driverBase(ax - boilerHalf - .18, ax + boilerHalf + .18, breechStart, inletEnd, foundation, 0);
        } else {
            loft(u, across(ax - diffuserHalf, ys - diffuserHalf, ax + diffuserHalf, ys + diffuserHalf, neck),
                    across(ax - breechHalf, breechFloor, ax + breechHalf, breechRoof, breechStart),
                    new double[]{ax, (ys + (breechFloor + breechRoof) / 2) / 2, (neck + breechStart) / 2}, Material.CLADDING);
            double half = Math.min(diffuserHalf, breechHalf);
            u.solids.add(Solid.box(new double[]{ax - half, Math.max(ys - diffuserHalf, breechFloor), breechStart},
                    new double[]{ax + half, Math.min(ys + diffuserHalf, breechRoof), neck}));
        }

        boolean largest = model.name().equals("HD-300");
        boolean heavy = largest || model.name().equals("HD-130");
        double padHalf = heavy && recovery ? boilerHalf : foundationHalf;
        u.driverBase(ax - padHalf - .18, ax + padHalf + .18, padEnd - .1, padInlet, foundation, 0);
        var vertical = Frame.of(new double[]{ax, 0, stackZ}, 1, 1);
        // Use the upper stack's angular grid at every joint, including in low detail.
        int sides = u.mesh.detail().sides(ProcessUnit.sides(2 * stackRadius));
        double stackTop = Math.max(exhaustHeight + Math.max(.45, .46 * stackRadius) + 4, 6 + 5.57 * dimensions.scale());
        if (heavy) {
            double housingHalf = recovery ? boilerHalf : foundationHalf - .04;
            double housingRoof = recovery ? boilerRoof : breechRoof + .32 * stackRadius;
            double stackBase = heavyStackConnection(u, vertical, sides, foundation, housingHalf, housingRoof,
                    padInlet, stackRadius, breechStart, breechHalf, breechFloor, breechRoof, stackTop, recovery);
            // Extend only the straight barrel on the largest frame.
            double mouthHeight = largest ? stackTop + 3 : stackTop;
            PrimeMoverDesign.stack(u, ax, stackZ, stackRadius, stackBase, mouthHeight, 0);
            return;
        }

        double footHalf = Math.min(.09, .16 * breechHalf);
        for (int side : new int[]{-1, 1}) {
            double postX = ax + side * (breechHalf - footHalf);
            u.box(new double[]{postX - footHalf, foundation, padInlet - .24},
                    new double[]{postX + footHalf, breechFloor, padInlet - .06},
                    Mesh.ALL_FACES & ~(4 | 8), Material.STEELWORK, true);
        }

        double anchorTop = foundation + Math.max(.09, .04 * stackRadius);
        double barrelTop = breechRoof + Math.max(.14, .10 * barrelRadius);
        double stackBase = barrelTop + Math.max(.56, 3 * (barrelRadius - stackRadius));
        var pipework = u.mesh.pipework();
        pipework.prism(vertical, anchorRadius, foundation, anchorTop, sides, Material.FLANGE);
        pipework.annulus(vertical, barrelRadius, anchorRadius, anchorTop, sides, 1, Material.FLANGE);
        sideEntry(u.mesh, vertical, sides, barrelRadius, anchorTop, barrelTop, breechStart, breechHalf, breechFloor, breechRoof);
        pipework.frustum(vertical, barrelRadius, stackRadius, barrelTop, stackBase, sides, Material.PIPE);
        u.solids.add(Solid.rod(vertical.origin(), 1, foundation, anchorTop, anchorRadius, 0));
        u.solids.add(Solid.rod(vertical.origin(), 1, anchorTop, barrelTop, barrelRadius, 0));
        u.solids.add(Solid.cone(vertical.origin(), 1, barrelTop, stackBase, barrelRadius, stackRadius, 0));
        double ductEnd = stackZ + Math.sqrt(barrelRadius * barrelRadius - breechHalf * breechHalf);
        u.solids.add(Solid.box(new double[]{ax - breechHalf, breechFloor, ductEnd}, new double[]{ax + breechHalf, breechRoof, breechStart}));
        PrimeMoverDesign.stack(u, ax, stackZ, stackRadius, stackBase, stackTop, 0);
    }

    /** The heavy frame's outlet housing supports a square-to-round transition and the barrel's flanged collar. */
    private static double heavyStackConnection(ProcessUnit u, Frame vertical, int sides, double foundation,
                                               double halfWidth, double roof, double padInlet, double stackRadius,
                                               double breechStart, double breechHalf, double breechFloor, double breechRoof,
                                               double stackTop, boolean recovery) {
        double x = vertical.origin()[0], z = vertical.origin()[2];
        double halfDepth = padInlet - z - .10, face = z + halfDepth;
        // The same rectangular breeching from the turbine or boiler meets an opening in the tall housing.
        u.box(new double[]{x - breechHalf, breechFloor, face}, new double[]{x + breechHalf, breechRoof, breechStart},
                Mesh.ALL_FACES & ~(16 | 32), Material.CLADDING, true);
        u.box(new double[]{x - halfWidth, foundation, z - halfDepth}, new double[]{x + halfWidth, roof, face},
                Mesh.ALL_FACES & ~(4 | 8 | 32), Material.TOWER_PANEL, true);
        breechOpening(u.mesh, x, face, halfWidth, foundation, roof, breechHalf, breechFloor, breechRoof, 32);

        double collarHeight = .38 * stackRadius;
        double shoulderRise = 1.15 * stackRadius;
        if (recovery) {
            // Reserve most of the remaining height for the straight barrel above the collar.
            double shoulderAndBarrelHeight = stackTop - roof - collarHeight;
            shoulderRise = Math.min(shoulderRise, .4 * shoulderAndBarrelHeight);
        }
        double collarBase = roof + shoulderRise, collarTop = collarBase + collarHeight;
        double collarRadius = 1.05 * stackRadius, flangeRadius = 1.16 * stackRadius;
        double flangeTop = collarBase + .07 * stackRadius;
        u.transition(1, x - halfWidth, x + halfWidth, z - halfDepth, face, roof,
                x, z, collarRadius, collarBase, sides, Material.CLADDING, false);
        stiffenTransition(u.mesh, vertical, halfWidth, halfDepth, roof, collarBase, collarRadius);
        // The cone stays inside the blended rectangular and round sections.
        u.solids.add(Solid.cone(vertical.origin(), 1, roof, collarBase, Math.min(halfWidth, halfDepth), collarRadius, 0));

        var pipework = u.mesh.pipework();
        pipework.hoop(vertical, collarRadius, flangeRadius, collarBase, flangeTop, sides, Material.FLANGE);
        pipework.bolts(vertical, 2 * stackRadius, collarRadius, flangeRadius, flangeTop, 1, 8, Material.BOLT);
        pipework.prism(vertical, collarRadius, flangeTop, collarTop, sides, Material.PIPE);
        pipework.annulus(vertical, stackRadius, collarRadius, collarTop, sides, 1, Material.FLANGE);
        u.solids.add(Solid.rod(vertical.origin(), 1, collarBase, flangeTop, flangeRadius, 0));
        u.solids.add(Solid.rod(vertical.origin(), 1, flangeTop, collarTop, collarRadius, 0));
        return collarTop;
    }

    /** Horizontal stiffeners fit across the flat main panels of the transition, between its tapered corners. */
    private static void stiffenTransition(Mesh mesh, Frame vertical, double halfWidth, double halfDepth,
                                          double bottom, double top, double radius) {
        double rise = top - bottom, height = .07 + .015 * radius, projection = .07 + .035 * radius;
        for (double fraction : new double[]{.20, .42, .64}) {
            double y = bottom + rise * fraction, upper = fraction + height / rise;
            for (int axis : new int[]{0, 2}) {
                int across = 2 - axis;
                double half = axis == 0 ? halfWidth : halfDepth;
                double span = (axis == 0 ? halfDepth : halfWidth) * (1 - upper);
                double inner = half + upper * (radius - half) - .02;
                double outer = half + fraction * (radius - half) + projection;
                for (int side : new int[]{-1, 1}) {
                    var lo = vertical.along(y);
                    var hi = vertical.along(y + height);
                    lo[across] -= span;
                    hi[across] += span;
                    lo[axis] += side < 0 ? -outer : inner;
                    hi[axis] += side < 0 ? -inner : outer;
                    int back = 1 << (2 * axis + (side < 0 ? 1 : 0));
                    mesh.box(lo, hi, Mesh.ALL_FACES & ~back, Material.CLADDING);
                }
            }
        }
    }

    /** Close the end wall around the rectangular breeching opening. */
    private static void breechOpening(Mesh mesh, double x, double z, double half, double bottom, double top,
                                       double openingHalf, double openingBottom, double openingTop, int face) {
        mesh.box(new double[]{x - half, bottom, z}, new double[]{x + half, openingBottom, z}, face, Material.TOWER_PANEL);
        mesh.box(new double[]{x - half, openingTop, z}, new double[]{x + half, top, z}, face, Material.TOWER_PANEL);
        mesh.box(new double[]{x - half, openingBottom, z}, new double[]{x - openingHalf, openingTop, z}, face, Material.TOWER_PANEL);
        mesh.box(new double[]{x + openingHalf, openingBottom, z}, new double[]{x + half, openingTop, z}, face, Material.TOWER_PANEL);
    }

    /** Cut an opening in the upstream (+Z) half of the barrel. The duct shares each cut edge with the barrel. */
    private static void sideEntry(Mesh mesh, Frame frame, int sides, double radius, double base, double top,
                                  double start, double half, double floor, double roof) {
        var shell = mesh.pipework();
        var shading = new Mesh.Radial(frame.origin(), frame.axis());
        double left = frame.origin()[0] - half, right = frame.origin()[0] + half;
        for (int i = 0; i < sides; i++) {
            var a = frame.at(2 * Math.PI * i / sides, radius, 0);
            var b = frame.at(2 * Math.PI * (i + 1) / sides, radius, 0);
            boolean upstream = i < sides / 4 || i >= 3 * sides / 4;
            if (!upstream || a[0] >= right || b[0] <= left) {
                barrelPanel(shell, shading, a, b, base, top);
                continue;
            }

            var cutA = a[0] < left ? atX(a, b, left) : a;
            var cutB = b[0] > right ? atX(a, b, right) : b;
            barrelPanel(shell, shading, cutA, cutB, base, floor);
            barrelPanel(shell, shading, cutA, cutB, roof, top);
            if (a[0] < left) barrelPanel(shell, shading, a, cutA, base, top);
            if (b[0] > right) barrelPanel(shell, shading, cutB, b, base, top);

            for (double y : new double[]{floor, roof}) {
                mesh.flat(List.of(new double[]{cutA[0], y, start}, new double[]{cutB[0], y, start},
                                atHeight(cutB, y), atHeight(cutA, y)),
                        new double[]{0, y == floor ? -1 : 1, 0}, Material.CLADDING);
            }
            if (a[0] <= left) ductSide(mesh, cutA, start, floor, roof, -1);
            if (b[0] >= right) ductSide(mesh, cutB, start, floor, roof, 1);
        }
    }

    private static void barrelPanel(Mesh mesh, Mesh.Radial shading, double[] a, double[] b, double bottom, double top) {
        mesh.add(List.of(atHeight(a, bottom), atHeight(b, bottom), atHeight(b, top), atHeight(a, top)),
                shading.centre(), shading, Material.PIPE, null, null);
    }

    private static void ductSide(Mesh mesh, double[] edge, double start, double floor, double roof, int side) {
        mesh.flat(List.of(new double[]{edge[0], floor, start}, new double[]{edge[0], roof, start},
                        atHeight(edge, roof), atHeight(edge, floor)), new double[]{side, 0, 0}, Material.CLADDING);
    }

    private static double[] atX(double[] a, double[] b, double x) {
        double fraction = (x - a[0]) / (b[0] - a[0]);
        return new double[]{x, 0, a[2] + fraction * (b[2] - a[2])};
    }

    private static double[] atHeight(double[] point, double y) {
        return new double[]{point[0], y, point[2]};
    }

    private static void waterPort(ProcessUnit u, Role role, double x, double z, double half, double roof, double header, double od) {
        var frame = Frame.of(new double[]{0, roof + header, z}, 0, 1);
        double start = x - .65 * half, end = x + .65 * half;
        u.mesh.pipework().cylinder(frame, header, start, end, ProcessUnit.sides(2 * header), Material.PIPE);
        u.solids.add(Solid.rod(frame.origin(), 0, start, end, header, 0));
        up(u, role, x, z, roof + 2 * header - .02, od);
    }
}
