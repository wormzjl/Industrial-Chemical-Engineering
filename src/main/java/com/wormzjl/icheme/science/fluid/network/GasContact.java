package com.wormzjl.icheme.science.fluid.network;

/**
 * What a solvent does to the gas that arrives at a contact vessel over one slice (batch 2026-12-25-amine-absorption,
 * {@code ABSORBER_GAS_SIDE_PLAN.md} section 5): of each compound the share of the arriving gas that stays in the gas ({@code kept}, 0 to 1) and what the solvent
 * gives per mole of arriving gas ({@code given}, mol/mol); the share of the gas that met no solvent and keeps its own energy ({@code bypass}); and
 * the molar enthalpy the treated rest leaves with ({@code price}, J/mol a compound).
 *
 * <p>It acts on what arrives and never on what the vessel holds, so at any flow the gas that leaves is as treated as the table says. What the solvent
 * takes is the arriving gas less the leaving one, in moles and in energy, so both close whatever the shares are; a compound's take is never
 * more than what of it arrives.</p>
 */
public record GasContact(double[] kept,double[] given,double[] price,double bypass) {
    public GasContact {
        kept=kept.clone();given=given.clone();price=price.clone();
        if(kept.length==0||given.length!=kept.length||price.length!=kept.length)throw new IllegalArgumentException("A contact's shares on one list of compounds");
        if(!(bypass>=0&&bypass<=1))throw new IllegalArgumentException("A contact's untreated share lies in 0 to 1");
        for(int c=0;c<kept.length;c++)if(!(kept[c]>=0&&kept[c]<=1)||!(given[c]>=0)||!Double.isFinite(given[c])||!Double.isFinite(price[c]))throw new IllegalArgumentException("Invalid contact share");
    }
    /** The contact of a gas that meets no solvent: it passes as it came. */
    public static GasContact none(int components) {
        double[] all=new double[components];java.util.Arrays.fill(all,1);
        return new GasContact(all,new double[components],new double[components],1);
    }
    public int components(){return kept.length;}
    @Override public double[] kept(){return kept.clone();}
    @Override public double[] given(){return given.clone();}
    @Override public double[] price(){return price.clone();}

    /** What the solvent takes of a gas: {@code moles} a compound, below 0 where it gives, and its energy; in the unit of the gas (an amount or a rate). */
    public record Taken(double[] moles,double energy) {}

    /** What the solvent takes of {@code gas} (mol or mol/s a compound) that carries {@code energy} (J or W). */
    public Taken take(double[] gas,double energy) {
        if(gas.length!=kept.length)throw new IllegalArgumentException("A gas of "+gas.length+" compounds at a contact of "+kept.length);
        double all=0;for(double n:gas)all+=n;
        double[] taken=new double[gas.length];double leaves=bypass*energy;
        for(int c=0;c<gas.length;c++) {
            double up=kept[c]*gas[c]+given[c]*all;
            taken[c]=gas[c]-up;leaves+=(up-bypass*gas[c])*price[c];
        }
        return new Taken(taken,energy-leaves);
    }
    @Override public boolean equals(Object o){return o instanceof GasContact g&&java.util.Arrays.equals(kept,g.kept)&&java.util.Arrays.equals(given,g.given)&&java.util.Arrays.equals(price,g.price)&&Double.compare(bypass,g.bypass)==0;}
    @Override public int hashCode(){return 31*(31*(31*java.util.Arrays.hashCode(kept)+java.util.Arrays.hashCode(given))+java.util.Arrays.hashCode(price))+Double.hashCode(bypass);}
    @Override public String toString(){return "GasContact[bypass="+bypass+", kept="+java.util.Arrays.toString(kept)+", given="+java.util.Arrays.toString(given)+"]";}
}
