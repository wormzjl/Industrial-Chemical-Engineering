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

/** A supported turn-up stack, optionally with an unfired HRSG upstream of the stack. */
final class TurbineExhaustDesign {
    private TurbineExhaustDesign() {}

    static void buildAttached(ProcessUnit u, TurbineDimensions dimensions, double ax, double neck, boolean recovery) {
        var model = PrimeMoverDesign.model(u.shape);
        // The visual outside diameter is independent of the gas-side hydraulic area.
        double stackRadius = Math.max(.24, .70 * new PrimeMover(model).stackDiameter() / 2);
        double takeoffRadius = stackRadius + Math.min(.45 * stackRadius, .42);
        double collarRadius = takeoffRadius + Math.min(.09, .12 * stackRadius);
        double ys = dimensions.shaftY(), dx = dimensions.ductHalfWidth(), dy = dimensions.ductHalfHeight();
        double foundation = PrimeMoverDesign.PLINTH, deck = foundation + .2;
        double turnHalf = Math.max(dx + .12, collarRadius + .04), turnLength = 2 * stackRadius + 1.1;
        double turnRoof = Math.max(ys + dy + .35, 2 * stackRadius + .5);
        double inletEnd = neck - .25 - Math.max(1.1, .8 * stackRadius);
        double turnInlet = inletEnd - (recovery ? 6.4 * dimensions.scale() + 2.3 : 0);
        double turnEnd = turnInlet - turnLength, stackZ = (turnEnd + turnInlet) / 2;
        double boilerHalf = Math.max(turnHalf, .66 * dimensions.width());
        double boilerRoof = turnRoof + Math.max(1.2, .6 * dimensions.height());

        double half = recovery ? boilerHalf : turnHalf;
        double roof = recovery ? boilerRoof : turnRoof;
        loft(u, across(ax - dx, ys - dy, ax + dx, ys + dy, neck),
                across(ax - half, deck, ax + half, roof, inletEnd),
                new double[]{ax, (ys + roof) / 2, (neck + inletEnd) / 2}, Material.CLADDING);
        u.solids.add(Solid.box(new double[]{ax - dx, ys - dy, inletEnd},
                new double[]{ax + dx, ys + dy, neck}));

        if (recovery) {
            u.box(new double[]{ax - boilerHalf, deck, turnInlet}, new double[]{ax + boilerHalf, boilerRoof, inletEnd}, Material.TOWER_PANEL, true);
            for (int side : new int[]{-1, 1}) {
                double x = ax + side * (boilerHalf - .15);
                for (double z : new double[]{turnInlet + .35, (turnInlet + inletEnd) / 2, inletEnd - .35})
                    u.box(new double[]{x - .1, foundation, z - .1}, new double[]{x + .1, boilerRoof, z + .1}, Material.STEELWORK, true);
            }
            double steamSize = PrimeMoverDesign.steamNozzle(model);
            double feedSize = PipeSizes.od(Math.sqrt(4 * PrimeMoverDesign.designSteam(model) / 1000 / PrimeMoverDesign.WATER_SPEED / Math.PI), .05, .4);
            double header = Math.max(.18, Math.max(steamSize, feedSize) / 2 + .06);
            waterPort(u, Role.STEAM, ax, Math.floor(inletEnd - .8) + .5, boilerHalf, boilerRoof, header, steamSize);
            waterPort(u, Role.FEEDWATER, ax, Math.floor(turnInlet + .8) + .5, boilerHalf, boilerRoof, header, feedSize);
            u.driverBase(ax - boilerHalf - .18, ax + boilerHalf + .18, turnInlet, inletEnd, foundation, 0);
        }

        // The tapered hood is the roof of the turn-up plenum.
        u.box(new double[]{ax - turnHalf, deck, turnEnd}, new double[]{ax + turnHalf, turnRoof, turnInlet},
                Mesh.ALL_FACES & ~8, Material.HEATER, true);
        u.driverBase(ax - turnHalf - .18, ax + turnHalf + .18, turnEnd - .1, turnInlet, foundation, 0);

        var vertical = Frame.of(new double[]{ax, 0, stackZ}, 1, 1);
        // Use the barrel's angular grid at every joint, including in low detail.
        int sides = u.mesh.detail().sides(ProcessUnit.sides(2 * stackRadius));
        double takeoffTop = turnRoof + Math.max(.45, .46 * stackRadius);
        double collarTop = takeoffTop + Math.max(.14, .07 * stackRadius);
        double stackBase = collarTop + Math.max(.42, 2.5 * (takeoffRadius - stackRadius));
        double[][] corners = {{ax + turnHalf, turnRoof, turnInlet}, {ax + turnHalf, turnRoof, turnEnd},
                {ax - turnHalf, turnRoof, turnEnd}, {ax - turnHalf, turnRoof, turnInlet}};
        takeoff(u.mesh, vertical, corners, turnRoof, takeoffTop, takeoffRadius, sides);
        var pipework = u.mesh.pipework();
        pipework.hoop(vertical, takeoffRadius, collarRadius, takeoffTop, collarTop, sides, Material.FLANGE);
        pipework.frustum(vertical, takeoffRadius, stackRadius, collarTop, stackBase, sides, Material.PIPE);
        u.solids.add(Solid.cone(vertical.origin(), 1, turnRoof, takeoffTop, Math.min(turnHalf, turnLength / 2), takeoffRadius, 0));
        u.solids.add(Solid.rod(vertical.origin(), 1, takeoffTop, collarTop, collarRadius, 0));
        u.solids.add(Solid.cone(vertical.origin(), 1, collarTop, stackBase, takeoffRadius, stackRadius, 0));
        double stackTop = Math.max(takeoffTop + 4, 6 + 5.57 * dimensions.scale());
        PrimeMoverDesign.stack(u, ax, stackZ, stackRadius, stackBase, stackTop, 0);
    }

    /** Four planar sides and a fan from each rectangular corner to its quarter of the round neck. */
    private static void takeoff(Mesh mesh, Frame frame, double[][] corners, double roof, double top, double radius, int sides) {
        var ring = new double[sides][];
        for (int i = 0; i < sides; i++) ring[i] = frame.at(2 * Math.PI * i / sides, radius, top);
        var inside = frame.along((roof + top) / 2);
        int quarter = sides / 4;
        for (int side = 0; side < 4; side++) {
            int first = side * quarter, end = first + quarter;
            var corner = corners[side];
            mesh.add(List.of(corners[(side + 3) % 4], corner, ring[first]), inside, Mesh.FLAT, Material.HEATER, null, null);
            for (int i = first; i < end; i++)
                mesh.add(List.of(corner, ring[i], ring[(i + 1) % sides]), inside, Mesh.FLAT, Material.HEATER, null, null);
        }
    }

    private static void waterPort(ProcessUnit u, Role role, double x, double z, double half, double roof, double header, double od) {
        var frame = Frame.of(new double[]{0, roof + header, z}, 0, 1);
        double start = x - .65 * half, end = x + .65 * half;
        u.mesh.pipework().cylinder(frame, header, start, end, ProcessUnit.sides(2 * header), Material.PIPE);
        u.solids.add(Solid.rod(frame.origin(), 0, start, end, header, 0));
        up(u, role, x, z, roof + 2 * header - .02, od);
    }
}
