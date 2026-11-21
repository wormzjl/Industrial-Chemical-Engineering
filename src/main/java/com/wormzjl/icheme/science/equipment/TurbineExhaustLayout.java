package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;

/** Exhaust selections for a combined gas turbine package. */
public final class TurbineExhaustLayout {
    // Use new selection values for the combined layouts.
    public static final int PACKAGE_STACK = 4;
    public static final int PACKAGE_RECOVERY = 5;

    private TurbineExhaustLayout() {}

    public static boolean recoveryPackage(EquipmentShape shape) {
        return shape.kind() == Kind.GAS_TURBINE && shape.tangentLength() == PACKAGE_RECOVERY;
    }
}
