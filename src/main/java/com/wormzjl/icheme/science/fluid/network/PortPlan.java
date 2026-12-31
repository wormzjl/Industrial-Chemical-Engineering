package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import java.util.Objects;

/**
 * A running column's port for one slice (batch 2026-10-28-column-operation, plan 4.2 and 4.3): a slice input read on the
 * server at dispatch, as an exchanger side's read is. {@code node} is the port's fixed node, {@code valve} the boundary
 * valve's node, regulated to {@code massTarget} kg/s for the slice (the master works the valve while it runs). An outlet's
 * port is a generator whose state for the slice is its account's {@code moles} at {@code temperature} and the port's own
 * pressure, with the {@code solids} that go with those moles; an inlet's is a void, and {@code moles} is null.
 *
 * <p>The valve's target bounds what the generator gives: the server plans it from what the account holds, so a slice never
 * takes more than that (plan 4.4). A port without a plan is never solved: the server plans every port it holds. {@code most}
 * is the most the slice may ask of the port's account, kg/s: the account over the slice less
 * {@code PortAccounts.TAKE_MARGIN}, the bound a running column's and a desalter unit's targets keep (positive infinity
 * where no account bounds the port). A standing valve target within the deadband of the plan's stands only where it is
 * not above it ({@code PassiveStepSolver.ports}, batch 2026-11-26-desalter-unit).</p>
 *
 * <p>An outlet whose {@code enthalpy} is set (J/mol of its fluid on the network's datum, batch 2026-11-17-column-cold-feed
 * law L0) stands at that enthalpy rather than at {@code temperature}, which is then the guess and the fallback: a column's
 * product leaves at its account's energy. NaN: by temperature.</p>
 *
 * <p>An outlet's {@code tags} (batch 2026-11-16-solute-reaction-system, WP7a) are its account's tags as of the fence on the
 * island's tag axis, for the {@code moles} given (the generator holds them in the same ratio to its moles): what the outlet
 * supplies. Null: the default profile on its moles.</p>
 *
 * <p>An outlet gives no compound below {@link PassiveIntervalSolver#TRACE_FLUSH_FRACTION} of its {@code moles}: the plan holds none of it, nor its tags, and it
 * stays in the account. It is under the last digit of the stream, and a network flushes the same from its nodes. A stock renewed each cycle thins an old
 * compound without end otherwise, to amounts no phase split can divide (batch 2026-12-31-hold-17039).</p>
 *
 * <p>{@code taken} (batches 2026-12-23-engine-rest-rhythm and -desalter-rest): the share of its account the target takes over
 * the slice, for a port whose unit asks {@code PassiveStepSolver.stands} again after every cycle and wakes the island where it
 * says no: the generator may then stand while the account's makeup moves within the deadband of its own and what stays behind
 * covers the difference. 1 for any other port, whose generator stands only where nothing moved.</p>
 *
 * <p>{@code pressure} (batch 2026-12-23-test-world-hydroprocessing, fault 31): the pressure the port's node stands at for the
 * slice, Pa: a reactor's inlets move with its bed's pressure drop. NaN: the node's own, which every other port gives.</p>
 *
 * <p>{@code asked} (batch 2026-12-25-amine-absorption): whether the interval's result tells how the line answers at this port ({@link PortAnswer}).</p>
 */
public record PortPlan(long node,long valve,double massTarget,double temperature,double[] moles,SolidInventory solids,double enthalpy,com.wormzjl.icheme.science.solute.TagSet tags,double most,double taken,double pressure,boolean asked) {
    /** What rounds away in an account, of each mol or kg of a stream: a debit this far beyond what the account holds of a part is no overdraft ({@code PortAccounts.take}). */
    public static final double DUST=1e-12;
    /** The sensor a valve the column works reads: the column's own measurement, so the valve regulates without a flowmeter. */
    public static final java.util.UUID COLUMN_SENSOR=new java.util.UUID(0x636f6c756d6e0000L,1);
    public PortPlan(long node,long valve,double massTarget,double temperature,double[] moles){this(node,valve,massTarget,temperature,moles,SolidInventory.EMPTY);}
    public PortPlan(long node,long valve,double massTarget,double temperature,double[] moles,SolidInventory solids){this(node,valve,massTarget,temperature,moles,solids,Double.NaN);}
    public PortPlan(long node,long valve,double massTarget,double temperature,double[] moles,SolidInventory solids,double enthalpy){this(node,valve,massTarget,temperature,moles,solids,enthalpy,null);}
    public PortPlan(long node,long valve,double massTarget,double temperature,double[] moles,SolidInventory solids,double enthalpy,com.wormzjl.icheme.science.solute.TagSet tags){this(node,valve,massTarget,temperature,moles,solids,enthalpy,tags,Double.POSITIVE_INFINITY);}
    public PortPlan(long node,long valve,double massTarget,double temperature,double[] moles,SolidInventory solids,double enthalpy,com.wormzjl.icheme.science.solute.TagSet tags,double most){this(node,valve,massTarget,temperature,moles,solids,enthalpy,tags,most,1);}
    public PortPlan(long node,long valve,double massTarget,double temperature,double[] moles,SolidInventory solids,double enthalpy,com.wormzjl.icheme.science.solute.TagSet tags,double most,double taken){this(node,valve,massTarget,temperature,moles,solids,enthalpy,tags,most,taken,Double.NaN,false);}
    public PortPlan {
        Objects.requireNonNull(solids);
        if(Double.isInfinite(enthalpy)||!Double.isNaN(enthalpy)&&moles==null)throw new IllegalArgumentException("An enthalpy is finite and an outlet's");
        if(tags!=null&&(moles==null||tags.carriers()!=moles.length))throw new IllegalArgumentException("An outlet's tags are on its moles' carriers");
        if(!(massTarget>=0)||!Double.isFinite(massTarget))throw new IllegalArgumentException("Invalid port target");
        if(!Double.isNaN(pressure)&&!(pressure>0&&Double.isFinite(pressure)))throw new IllegalArgumentException("Invalid port pressure");
        if(!(most>=0)||!(taken>=0&&taken<=1))throw new IllegalArgumentException("Invalid port bound");
        if(moles!=null) {
            moles=moles.clone();double total=0;
            for(double n:moles){if(!(n>=0)||!Double.isFinite(n))throw new IllegalArgumentException("Invalid port composition");total+=n;}
            if(!(total>0)||!(temperature>0)||!Double.isFinite(temperature))throw new IllegalArgumentException("An outlet port needs a composition and a temperature");
            double[] kept=null;
            for(int c=0;c<moles.length;c++)if(moles[c]>0&&moles[c]<PassiveIntervalSolver.TRACE_FLUSH_FRACTION*total){if(kept==null)kept=moles.clone();kept[c]=0;}
            if(kept!=null){if(tags!=null)tags=tags.rescaled(moles,kept);moles=kept;}
        }
    }
    @Override public double[] moles(){return moles==null?null:moles.clone();}
    @Override public boolean equals(Object o){return o instanceof PortPlan p&&node==p.node&&valve==p.valve&&massTarget==p.massTarget&&temperature==p.temperature&&java.util.Arrays.equals(moles,p.moles)&&solids.equals(p.solids)
            &&Double.doubleToLongBits(enthalpy)==Double.doubleToLongBits(p.enthalpy)&&Objects.equals(tags,p.tags)&&most==p.most&&taken==p.taken&&Double.doubleToLongBits(pressure)==Double.doubleToLongBits(p.pressure)&&asked==p.asked;}
    @Override public int hashCode(){return Objects.hash(node,valve,massTarget,temperature,solids)*31+java.util.Arrays.hashCode(moles)+(byEnthalpy()?Double.hashCode(enthalpy):0)+Objects.hashCode(tags)+Double.hashCode(most);}
    /** This plan with its node at {@code pascal}. */
    public PortPlan at(double pascal){return new PortPlan(node,valve,massTarget,temperature,moles,solids,enthalpy,tags,most,taken,pascal,asked);}
    /** This plan with its port asked how the line answers ({@link PortAnswer}). */
    public PortPlan asking(){return new PortPlan(node,valve,massTarget,temperature,moles,solids,enthalpy,tags,most,taken,pressure,true);}
    /** Whether {@code n} stands at the plan's pressure. */
    public boolean holds(PassiveNetwork.Reservoir n){return Double.isNaN(pressure)||pressure==n.state().pressure();}
    /** Whether the outlet stands at {@link #enthalpy} rather than at its temperature. */
    public boolean byEnthalpy(){return !Double.isNaN(enthalpy);}
}
