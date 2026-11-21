package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.PrimeMoverDesign.TurbineDimensions;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;
import com.wormzjl.icheme.science.machine.PrimeMover;

import static com.wormzjl.icheme.science.equipment.PrimeMoverDesign.across;
import static com.wormzjl.icheme.science.equipment.PrimeMoverDesign.level;
import static com.wormzjl.icheme.science.equipment.PrimeMoverDesign.loft;
import static com.wormzjl.icheme.science.equipment.PrimeMoverDesign.up;

/** A supported turn-up stack, optionally with an unfired HRSG upstream of the stack. */
final class TurbineExhaustDesign {
    private TurbineExhaustDesign() {}

    static void buildAttached(ProcessUnit u, TurbineDimensions dimensions, double ax, double neck, boolean recovery) {
        var model = PrimeMoverDesign.model(u.shape);
        // The visual outside diameter is independent of the gas-side hydraulic area.
        double stackRadius = Math.max(.24, .70 * new PrimeMover(model).stackDiameter() / 2);
        double ys = dimensions.shaftY(), dx = dimensions.ductHalfWidth(), dy = dimensions.ductHalfHeight();
        double foundation = PrimeMoverDesign.PLINTH, deck = foundation + .2;
        double turnHalf = Math.max(dx + .12, stackRadius + .15), turnLength = 2 * stackRadius + 1.1;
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

        u.box(new double[]{ax - turnHalf, deck, turnEnd}, new double[]{ax + turnHalf, turnRoof, turnInlet}, Material.HEATER, true);
        u.driverBase(ax - turnHalf - .18, ax + turnHalf + .18, turnEnd - .1, turnInlet, foundation, 0);
        double stackNeck = turnRoof + Math.max(.45, .46 * stackRadius);
        loft(u, level(ax - turnHalf, turnEnd, ax + turnHalf, turnInlet, turnRoof),
                level(ax - .7 * stackRadius, stackZ - .7 * stackRadius, ax + .7 * stackRadius, stackZ + .7 * stackRadius, stackNeck),
                new double[]{ax, (turnRoof + stackNeck) / 2, stackZ}, Material.HEATER);
        u.solids.add(Solid.box(new double[]{ax - stackRadius, turnRoof, stackZ - stackRadius},
                new double[]{ax + stackRadius, stackNeck, stackZ + stackRadius}));
        double stackTop = Math.max(stackNeck + 4, 6 + 5.57 * dimensions.scale());
        PrimeMoverDesign.stack(u, ax, stackZ, stackRadius, stackNeck - .08, stackTop, 0);
    }

    private static void waterPort(ProcessUnit u, Role role, double x, double z, double half, double roof, double header, double od) {
        var frame = Frame.of(new double[]{0, roof + header, z}, 0, 1);
        double start = x - .65 * half, end = x + .65 * half;
        u.mesh.pipework().cylinder(frame, header, start, end, ProcessUnit.sides(2 * header), Material.PIPE);
        u.solids.add(Solid.rod(frame.origin(), 0, start, end, header, 0));
        up(u, role, x, z, roof + 2 * header - .02, od);
    }
}
