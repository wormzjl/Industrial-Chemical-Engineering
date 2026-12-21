package com.wormzjl.icheme.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.ShaftUnit;
import com.wormzjl.icheme.science.equipment.MachineDuty;
import com.wormzjl.icheme.science.machine.ShaftNetwork;
import com.wormzjl.icheme.science.machine.ShaftTrain;
import com.wormzjl.icheme.science.machine.ShaftTrain.Mode;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * The edit check every shaft settings edit passes ({@code MachineNetwork.checked}), from the machine page and from the device
 * page of a machine that is its own driver (owner 2026-12-12 and 2026-12-21): a prime mover's speed share and duty, Duty a
 * prime mover's alone, a steam turbine's speed refused in rpm, and its Flow kept.
 */
class MachineNetworkCheckedTest {
    private static final PhysicalFluidTopology.Position CELL = new PhysicalFluidTopology.Position("minecraft:overworld", 0, 64, 0);
    /** An IND-5 gas turbine: 5.7 MW net at 3,000 rpm. */
    private static final double RATED = 5.7e6, RPM = 3000;
    /** Its settings before the edit: running on Speed at 80 %, a 60 % duty kept for Duty mode. */
    private static final ShaftUnit.Settings NOW = new ShaftUnit.Settings(true, Mode.SPEED, .8, .6 * RATED, 0);

    private static ShaftUnit unit(ShaftNetwork.Kind kind, double rated, double rpm, int poles) {
        long fluid = kind == ShaftNetwork.Kind.STEAM_TURBINE || kind.primeMover() ? 2 : 0;
        return new ShaftUnit(1, kind, CELL, 0, List.of(new ShaftUnit.End(CELL, 1, 0, 0, true)), fluid, rated, rpm, poles, MachineDuty.Drive.FIXED,
                NOW, ShaftTrain.Trip.NONE, null);
    }

    private static final ShaftUnit GAS_TURBINE = unit(ShaftNetwork.Kind.GAS_TURBINE, RATED, RPM, 0);
    /** A 2.5 MW steam turbine at 4,200 rpm. */
    private static final ShaftUnit STEAM_TURBINE = unit(ShaftNetwork.Kind.STEAM_TURBINE, 2.5e6, 4200, 0);

    private static ShaftUnit.Settings asked(boolean running, Mode mode, double setPoint, double powerLimit) {
        return new ShaftUnit.Settings(running, mode, setPoint, powerLimit, 0);
    }

    private static String refusal(Executable edit) {
        return assertThrows(IllegalArgumentException.class, edit).getMessage();
    }

    @Test
    void aPrimeMoversSpeedLiesBetweenHalfAndItsRatedSpeed() {
        var kept = MachineNetwork.checked(GAS_TURBINE, NOW, asked(false, Mode.SPEED, .9, 0));
        assertEquals(new ShaftUnit.Settings(false, Mode.SPEED, .9, .6 * RATED, 0), kept, "the speed share and the switch taken, the kept duty stays");
        assertEquals(.5, MachineNetwork.checked(GAS_TURBINE, NOW, asked(true, Mode.SPEED, .5, 0)).setPoint(), 0, "its lowest speed");
        assertEquals(1, MachineNetwork.checked(GAS_TURBINE, NOW, asked(true, Mode.SPEED, 1, 0)).setPoint(), 0, "its rated speed");
        assertEquals(0, MachineNetwork.checked(GAS_TURBINE, NOW, asked(true, Mode.SPEED, 0, 0)).setPoint(), 0, "0: its rated speed");
        assertEquals("the speed lies between 1500 and 3000 rpm", refusal(() -> MachineNetwork.checked(GAS_TURBINE, NOW, asked(true, Mode.SPEED, .4, 0))));
        assertEquals("the speed lies between 1500 and 3000 rpm", refusal(() -> MachineNetwork.checked(GAS_TURBINE, NOW, asked(true, Mode.SPEED, 1.05, 0))),
                "never above its rated speed (owner P11)");
    }

    @Test
    void aDutyLiesAboveNothingAndAtMostTheRatedNetPower() {
        var duty = MachineNetwork.checked(GAS_TURBINE, NOW, asked(true, Mode.DUTY, 0, .6 * RATED));
        assertEquals(new ShaftUnit.Settings(true, Mode.DUTY, .8, .6 * RATED, 0), duty, "60 % kept, the speed share kept for Speed mode");
        assertEquals(RATED, MachineNetwork.checked(GAS_TURBINE, NOW, asked(true, Mode.DUTY, 0, RATED)).powerLimit(), 0, "100 %");
        assertEquals("the duty lies above 0 % and at most 100 %", refusal(() -> MachineNetwork.checked(GAS_TURBINE, NOW, asked(true, Mode.DUTY, 0, 0))));
        assertEquals("the duty lies above 0 % and at most 100 %", refusal(() -> MachineNetwork.checked(GAS_TURBINE, NOW, asked(true, Mode.DUTY, 0, 1.01 * RATED))));
    }

    @Test
    void aDutyIsAPrimeMoversAloneAndAPrimeMoverRegulatesNothingElse() {
        for (var other : List.of(unit(ShaftNetwork.Kind.MOTOR, 30e3, 2950, 2), STEAM_TURBINE, unit(ShaftNetwork.Kind.GENERATOR, 500e3, 3000, 2)))
            assertEquals("only a gas turbine or a combustion engine holds a duty",
                    refusal(() -> MachineNetwork.checked(other, NOW, asked(true, Mode.DUTY, 0, 1e5))), other.kind().name());
        for (var mode : List.of(Mode.REGULATE_FLOW, Mode.REGULATE_PRESSURE, Mode.REGULATE_HEAD))
            assertEquals("a gas turbine or a combustion engine holds a speed or a duty",
                    refusal(() -> MachineNetwork.checked(GAS_TURBINE, NOW, asked(true, mode, 0, 0))), mode.name());
    }

    /** Audit row 13: the turbine's entry is in rpm (its device page's and its machine page's), and so is its refusal. */
    @Test
    void aSteamTurbinesSpeedRefusalIsInRpm() {
        String range = "the speed lies between 420 and 4620 rpm";
        assertEquals(range, refusal(() -> MachineNetwork.checked(STEAM_TURBINE, NOW, asked(true, Mode.SPEED, 1.2, 0))), "over 110 % of 4,200 rpm");
        assertEquals(range, refusal(() -> MachineNetwork.checked(STEAM_TURBINE, NOW, asked(true, Mode.SPEED, .05, 0))), "under 10 %");
        assertEquals(1.1, MachineNetwork.checked(STEAM_TURBINE, NOW, asked(true, Mode.SPEED, 1.1, 0)).setPoint(), 0, "its governor takes 110 %, unclamped");
    }

    @Test
    void aSteamTurbineTripsAndFollowsItsCasingsFlow() {
        var flow = MachineNetwork.checked(STEAM_TURBINE, NOW, asked(false, Mode.REGULATE_FLOW, 0, 0));
        assertEquals(new ShaftUnit.Settings(false, Mode.REGULATE_FLOW, .8, .6 * RATED, 0), flow, "Flow and Trip taken; the set speed kept for Speed mode");
        assertEquals(Mode.REGULATE_PRESSURE, MachineNetwork.checked(STEAM_TURBINE, NOW, asked(true, Mode.REGULATE_PRESSURE, 0, 0)).mode());
        assertEquals("pump head regulation needs a motor", refusal(() -> MachineNetwork.checked(STEAM_TURBINE, NOW, asked(true, Mode.REGULATE_HEAD, 0, 0))));
    }
}
