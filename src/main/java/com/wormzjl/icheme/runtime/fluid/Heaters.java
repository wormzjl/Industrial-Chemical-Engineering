package com.wormzjl.icheme.runtime.fluid;

import java.util.function.DoubleSupplier;

/**
 * The pieces a unit's own heater shares, whatever it heats (steam generation batch, plan section 3.6 and 8a WP4; moved out of
 * {@link Stills}, where the batch still's fire used them alone): a solid fire's items taken from its slot, an electric heater's
 * store, and a burnt fuel's heat until its first fuel has arrived. The batch still and the shell boiler both draw on them; each
 * keeps its own efficiencies and laws.
 */
final class Heaters {
    /** The most items a solid fire takes from its slot at one booking. */
    static final int ITEMS_PER_REFILL=64;
    /** A fuel's heat until fuel has arrived and its own is known, J/kg: methane's, as the fired heaters ask. */
    static final double UNKNOWN_FUEL_HEAT=5e7;

    private Heaters(){}

    /**
     * A solid fire's heat left after it takes items: from {@code burning} J, while less than {@code want} J, the heat of each item
     * {@code take} gives (0 or less: the slot is empty), at most {@link #ITEMS_PER_REFILL} of them, J.
     */
    static double refill(double burning,double want,DoubleSupplier take) {
        for(int item=0;item<ITEMS_PER_REFILL&&burning<want;item++){double next=take.getAsDouble();if(!(next>0))break;burning+=next;}
        return burning;
    }

    /** Whether electric unit {@code id} has power: a stopped one first restarts where its store holds a slice of its rated draw again. */
    static boolean powered(ElectricStores electric,long id) {
        if(!electric.powered(id))electric.restart(id);
        return electric.powered(id);
    }

    /** A fuel's heat per kg for a fuel target, J/kg: {@code known} where fuel has arrived, else {@link #UNKNOWN_FUEL_HEAT}. */
    static double fuelHeat(double known){return known>0?known:UNKNOWN_FUEL_HEAT;}
}
