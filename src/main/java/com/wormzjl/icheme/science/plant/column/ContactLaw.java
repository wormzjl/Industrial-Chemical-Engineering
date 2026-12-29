package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.fluid.network.GasContact;

/**
 * An absorber's table as a law on the gas that arrives (batch 2026-12-25-amine-absorption, {@code ABSORBER_GAS_SIDE_PLAN.md} section 8, step 1): the
 * cycle of {@link ColumnCycle#contact}, whose gas and solvent are two amounts, as shares the network applies to a flow. At the gas the shares were
 * planned on both give the same; beside it the solvent's take goes with the gas until the next plan.
 */
public final class ContactLaw {
    private ContactLaw() {}

    /** The gas a contact is planned for, mol over {@code seconds}: {@code gas}, or, where none came, the one {@code table} was made for. */
    public static double[] met(SplitTable table, double[] gas, double seconds) {
        for (double n : gas) if (n > 0) return gas;
        double[] like = table.reference().feedFractions();
        double all = table.reference().alpha() * table.reference().setpoints().designFeedRate() * seconds;
        for (int i = 0; i < like.length; i++) like[i] *= all;
        return like;
    }

    /**
     * The contact of {@code gas} and {@code solvent} (mol on the table's axis, one cycle's) on {@code table}, the treated gas at {@code price} (J/mol a compound: the
     * off gas's row of the cycle's prices).
     *
     * <p>A compound that leaves in more than its gas brought was given by the solvent: all of its gas stays, and the rest counts per mole of gas. One the
     * planned gas did not hold goes by the table's own row, for a gas that brings it before the next plan. Without a gas, or on a table that treats
     * nothing, the arriving gas passes as it came.</p>
     */
    public static GasContact of(SplitTable table, double[] gas, double[] solvent, double[] price) {
        if (!table.absorber()) throw new IllegalArgumentException("The table of a column that is no absorber");
        if (price.length != gas.length) throw new IllegalArgumentException("One price a compound");
        double all = 0;
        for (double n : gas) all += n;
        var met = table.meet(gas, solvent);
        if (!(all > 0) || !(met.phi() > 0)) return GasContact.none(gas.length);
        var row = table.products().get(table.product(Port.OFF_GAS, 0));
        double bypass = 1 - met.phi();
        double[] kept = new double[gas.length], given = new double[gas.length];
        boolean[] held = table.held();
        for (int i = 0; i < gas.length; i++) {
            double up = Math.max(0, met.top()[i]);
            if (gas[i] > 0) kept[i] = Math.min(1, up / gas[i]);
            else kept[i] = held[i] ? Math.min(1, bypass + met.phi() * row.share(i)) : 1;
            given[i] = Math.max(0, up - gas[i]) / all;
        }
        return new GasContact(kept, given, price, bypass);
    }
}
