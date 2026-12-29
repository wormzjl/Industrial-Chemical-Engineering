package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * What leaves the stream that arrives at a contact vessel (batch 2026-12-25-amine-absorption, {@code ABSORBER_GAS_SIDE_PLAN.md} section 5), one function for the
 * Newton's rows and the reconstruction, as a tower's is ({@link TowerExchange}). The vessel is the gas space of trays whose solvent is no part of the network: a
 * closed vessel with a {@link GasContact}, set at dispatch. The gas that arrives at its inlet (a {@code BULK} end) meets the solvent, which
 * takes and gives by the contact's shares; the liquid that arrives with it falls to the sump whole. What leaves the vessel by that end, and what comes in by any other, meets
 * nothing. Solids stay in the vessel.
 *
 * <p>It reads the arriving stream alone, never the vessel's own contents. A vessel that holds nothing yet takes what comes as it comes, so
 * its first fill is a plain one.</p>
 *
 * <p>Rates in mol/s and W: {@code taken} what the solvent takes net of what it gives, {@code given} what it gives of that, {@code liquid} what falls to the sump.</p>
 */
record ContactExchange(double[] taken,double[] given,double[] liquid,double[] arriving,double takenWatt,double liquidWatt) {
    /** The exchange at {@code node} at {@code states}, {@code flows} and the phase draws {@code draws} (null: every end draws its bulk); null where nothing arrives at a contact. */
    static @Nullable ContactExchange at(PassiveNetwork graph,int node,List<FluidThermodynamics.State> states,double[] flows,double @Nullable [][] draws,FluidThermodynamics model) {
        var vessel=graph.reservoirs().get(node);var contact=vessel.inventory().contact();
        if(contact==null||vessel.fixed()||PassiveStepSolver.holdsNoFluid(vessel))return null;
        TowerTransfer.Stream stream=null;
        for(int edge=0;edge<flows.length;edge++) {
            var pipe=graph.pipes().get(edge);
            if(!meets(pipe,node,flows[edge]))continue;
            int donor=pipe.first()==node?pipe.second():pipe.first();
            if(!(states.get(donor).mass()>0))continue;
            var comes=TowerTransfer.Stream.of(model,Math.abs(flows[edge]),draws==null?null:draws[edge],states.get(donor),graph.reservoirs().get(donor).state());
            stream=stream==null?comes:stream.plus(comes);
        }
        if(stream==null)return null;
        double[] gas=stream.gas(),liquid=stream.oil().clone(),all=gas.clone(),given=contact.given();double moles=0;
        for(int c=0;c<gas.length;c++){liquid[c]+=stream.aqueous()[c];all[c]+=liquid[c];moles+=gas[c];}
        for(int c=0;c<gas.length;c++)given[c]*=moles;
        var takes=contact.take(gas,stream.gasEnthalpy());
        return new ContactExchange(takes.moles(),given,liquid,all,takes.energy(),stream.liquidEnthalpy());
    }
    /** Whether {@code flow} of {@code pipe} comes to {@code node} by its inlet, where the solvent is. */
    static boolean meets(PassiveNetwork.Pipe pipe,int node,double flow) {
        return (pipe.first()==node?flow<0:pipe.second()==node&&flow>0)&&pipe.portAt(node)==PassiveNetwork.PhasePort.BULK;
    }
    /** Compound {@code c}'s loss to the solvent and the sump, mol/s; below 0 where the solvent gives more. */
    double loss(int c){return taken[c]+liquid[c];}
    double watt(){return takenWatt+liquidWatt;}
    /** The net mass that leaves, kg/s. */
    double mass(double[] molecularWeight){double kg=0;for(int c=0;c<taken.length;c++)kg+=loss(c)*molecularWeight[c];return kg;}
    /** The share of what arrives of compound {@code c} that leaves the stream, 0 to 1, beside what the solvent gives of it. */
    double share(int c){return arriving[c]>0?Math.clamp((loss(c)+given[c])/arriving[c],0,1):0;}
    /** This exchange where {@code times} as much of compound {@code c} arrives: the same share of it leaves. */
    void rescale(int c,double times) {
        taken[c]=(taken[c]+given[c])*times-given[c];liquid[c]*=times;arriving[c]*=times;
    }
}
