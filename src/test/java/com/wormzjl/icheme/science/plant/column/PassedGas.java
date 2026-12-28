package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;

/**
 * An absorber's cycle with the gas that goes by it in the network: the contact ({@link ContactLaw}) takes from the gas as it arrives, and the cycle makes the bottoms of that and
 * of its solvent. Here both work on one cycle's gas; in the world the cycle follows the slice whose gas it reads.
 */
final class PassedGas {
    private PassedGas() {}

    /** One cycle of {@code gas} against at most {@code demand} mol of {@code solvent}, a mole of the treated gas's compounds at {@code price} J. */
    static ColumnCycle.Step cycle(SplitTable table, double seconds, Account gas, Account solvent, double demand, double room, double trays, double[] price) {
        double lean = solvent.total();
        var set = solvent.part(lean > 0 ? Math.min(1, demand / lean) : 0);
        double[] came = gas.moles(), has = solvent.moles(), treated = new double[came.length], caught = new double[came.length];
        var take = ContactLaw.of(table, came, set.moles(), price).take(came, gas.energy());
        // What the solvent gave the gas is paid by a share of all it holds, as the column's accounts do.
        double pays = 0;
        for (int i = 0; i < came.length; i++) if (take.moles()[i] < 0) pays = Math.max(pays, -take.moles()[i] / has[i]);
        for (int i = 0; i < came.length; i++) {
            treated[i] = Math.max(0, came[i] - take.moles()[i]);
            caught[i] = Math.max(0, take.moles()[i] + pays * has[i]);
        }
        return ColumnCycle.contact(table, seconds, gas, new Account(treated, gas.energy() - take.energy()), new Account(caught, take.energy() + pays * solvent.energy()), solvent.part(1 - pays), demand, room, trays);
    }
}
