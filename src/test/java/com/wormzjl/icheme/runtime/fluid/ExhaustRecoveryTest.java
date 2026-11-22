package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.ExhaustCoil;
import com.wormzjl.icheme.science.machine.PrimeMover;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExhaustRecoveryTest {
    private static final SimulationTime TIME = SimulationTime.of(4);
    private static final PrimeMover TURBINE = new PrimeMover(PrimeMover.models(PrimeMover.Family.GAS_TURBINE).getLast());

    @Test void fuelPartitionClosesAtIdleHalfLoadAndRatingForEveryModel() {
        for (var model : PrimeMover.models(PrimeMover.Family.GAS_TURBINE)) {
            var law = new PrimeMover(model);
            for (double share : new double[]{0, 0.5, 1}) {
                double input = 4 * law.fuel(share * model.power());
                var firing = ExhaustRecovery.Firing.of(law, input, model.power() / 3, 4);
                assertEquals(4 * share * model.power(), firing.available(), 1e-6);
                assertEquals(Math.min(firing.available(), 4 * model.power() / 3), firing.delivered(), 1e-6);
                assertEquals(input, firing.delivered() + firing.unusedWork() + firing.losses() + firing.exhaust(),
                        1e-6 * Math.max(1, input / 1e9));
            }
        }
    }

    @Test void partialConsumptionAndRetryCannotReuseFuel() {
        var account = new ExhaustRecovery();
        account.publish(10, 30, 35, 800, TURBINE, TIME);
        assertEquals(200, account.stack(), 1e-12);
        assertEquals(600, account.pending(), 1e-12);
        assertEquals(35, account.nextChange(30));
        assertSame(ExhaustCoil.RECOVERY_COLD, account.gas(30));
        var gas = account.gas(35);
        assertEquals(30, gas.sourceTick());
        assertEquals(gas, account.gas(35)); // A read, including a retry, does not debit the window.
        account.accept(35, 40, gas, 150);
        account.accept(40, 50, gas, 320);
        assertEquals(470, account.recovered(), 1e-12);
        assertEquals(330, account.stack(), 1e-12);
        assertEquals(0, account.pending(), 1e-12);
        assertThrows(IllegalStateException.class, () -> account.accept(40, 50, gas, 1));
        assertThrows(IllegalStateException.class, () -> account.publish(10, 30, 35, 800, TURBINE, TIME));
    }

    @Test void separatelyPaidWindowsAndSettlementRemainIndependent() {
        var account = new ExhaustRecovery();
        account.publish(0, 20, 0, 1000, TURBINE, TIME);
        account.publish(20, 40, 0, 2000, TURBINE, TIME);
        assertEquals(40, account.nextChange(20));
        assertEquals(60, account.nextChange(40));
        assertThrows(IllegalStateException.class, () -> account.accept(21, 41, account.gas(21), 1));
        var second = new ExhaustRecovery();
        second.publish(0, 20, 0, 500, TURBINE, TIME);
        second.accept(20, 30, second.gas(20), 30);
        account.settle();
        account.settle();
        assertEquals(3000, account.stack(), 1e-12);
        assertEquals(470, second.pending(), 1e-12);
    }

    @Test void onlyPaidContinuationCanExtendAnIdenticalGasInput() {
        var account = new ExhaustRecovery();
        account.publish(0, 20, 0, 1000, TURBINE, TIME);
        var gas = account.gas(20);
        assertEquals(40, account.nextChange(20));
        account.publish(20, 40, 0, 1000, TURBINE, TIME);
        assertEquals(60, account.nextChange(20));
        assertEquals(gas, account.gas(40));
        account.accept(20, 50, gas, 1000);
        account.cutoff(55, TIME);
        assertEquals(55, account.nextChange(50));
        account.accept(50, 55, gas, 125);
        assertEquals(2000, account.recovered() + account.stack(), 1e-10);
        assertEquals(0, account.pending(), 1e-12);
    }
}
