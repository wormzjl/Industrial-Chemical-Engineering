package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer.Cell;
import org.jetbrains.annotations.Nullable;

/** The dedicated duct contact. It is outside the process nozzle list and cannot accept a pipe. */
public final class TurbineExhaustLayout {
    /** The built-in stack and integrated coil keep their saved selections 1 and 2. */
    public static final int MODULAR_TURBINE = 3;
    public static final int STACK = 1;
    public static final int RECOVERY_STACK = 2;

    private static final String DUCT_MATE = "turbine_duct_mate";

    private TurbineExhaustLayout() {}

    public static boolean modularTurbine(EquipmentShape shape) {
        return shape.kind() == Kind.GAS_TURBINE && shape.tangentLength() == MODULAR_TURBINE;
    }

    public static boolean heatRecovery(EquipmentShape shape) {
        return shape.kind() == Kind.TURBINE_EXHAUST && shape.tangentLength() == RECOVERY_STACK;
    }

    /** The shape-owned cell at the contact plane and the direction towards the next structure. */
    public record DuctFace(Cell cell, Heading face) {}

    public static @Nullable DuctFace outlet(EquipmentShape shape) {
        return modularTurbine(shape) ? ductFace(shape, shape.front(), 0.5) : null;
    }

    public static @Nullable DuctFace inlet(EquipmentShape shape) {
        if (shape.kind() != Kind.TURBINE_EXHAUST) return null;
        Heading front = shape.front();
        return ductFace(shape, Heading.of(-front.dx, -front.dz), -0.5);
    }

    /** The catalogue fixes the duct envelope and height for both mating shapes. Placement checks the world cells. */
    public static boolean matches(EquipmentShape turbine, EquipmentShape route) {
        return modularTurbine(turbine) && route.kind() == Kind.TURBINE_EXHAUST
                && Math.round(turbine.diameter()) == Math.round(route.diameter()) && turbine.front() == route.front();
    }

    static void mark(ProcessUnit u, double x, double y, double z) {
        double[] point = {x, y, z};
        u.mark(DUCT_MATE, point, point);
    }

    private static DuctFace ductFace(EquipmentShape shape, Heading facing, double inset) {
        double[] datum = ProcessUnit.of(shape).marks.get(DUCT_MATE);
        var centre = shape.transform().point(new double[]{datum[0], datum[1], datum[2] + inset});
        return new DuctFace(new Cell((int) Math.floor(centre[0]), (int) Math.floor(centre[1]),
                (int) Math.floor(centre[2])), facing);
    }
}
