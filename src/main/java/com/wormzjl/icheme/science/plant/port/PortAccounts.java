package com.wormzjl.icheme.science.plant.port;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.ToLongFunction;

/**
 * The port arithmetic a running column ({@code runtime/fluid/ColumnOperation}) and a batch still ({@code runtime/fluid/Stills})
 * share (codebase review 2026-11-13, PLANT_COUPLING_REVIEW finding C6; wave-c/C4C_REPORT.md): the engine's cycle and the
 * outlet fence, an account's moles between the world list and an island's own list, an outlet's account as of the fence,
 * the plan of an outlet that gives nothing, the debit of what an outlet gave, and the dated logs' window. Minecraft-free and
 * pure: the units keep their own plans, logs and utility debts, which differ (the report's table), and call these.
 */
public final class PortAccounts {
    /** The engine's cycle, ticks (5 s of play at 20 TPS): a column's cycle, the still's windows. */
    public static final int CYCLE_TICKS=100;
    /** The outlet fence, ticks: an outlet's slice plans from what its account held this many ticks before the slice's start. */
    public static final long FENCE_TICKS=440;
    /**
     * The share of its account an outlet asks at most over a slice: its valve regulates to its target to the solver's
     * tolerance, so what the slice takes stays within the account. A standing valve target above the account does not stand
     * ({@code PortPlan.most}). A running column's and a desalter unit's (batch 2026-11-26-desalter-unit).
     */
    public static final double TAKE_MARGIN=1-1e-6;

    private PortAccounts(){}

    /**
     * {@code moles} on the world list {@code world} on an island's own list {@code own}: the same array where the lists are
     * equal, else a new one; null where a compound with moles is not on {@code own} (a compound with none is skipped).
     */
    /**
     * {@code moles} on island model {@code model}'s own list ({@link #onIsland(List,List,double[])}), and null also where they
     * hold water and the model runs dry (batch review F1): a unit's outlet then grows its island, as for any compound off
     * its list (a new revision of the port, so its list is formed again and names Water), and never gives water into a dry
     * island, which would hold.
     */
    public static double[] onIsland(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model,List<String> world,double[] moles) {
        if(!model.wet()){int w=world.indexOf(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER);if(w>=0&&moles[w]>0)return null;}
        return onIsland(model.components(),world,moles);
    }
    public static double[] onIsland(List<String> own,List<String> world,double[] moles) {
        if(own.equals(world))return moles;
        var result=new double[own.size()];
        for(int i=0;i<moles.length;i++){if(moles[i]==0)continue;int j=own.indexOf(world.get(i));if(j<0)return null;result[j]=moles[i];}
        return result;
    }

    /**
     * {@code moles} on island {@code island}'s own list {@code own} on the world list {@code world}: the same array where the
     * lists are equal, else a new one. A compound with moles that the world list does not carry is an error.
     */
    public static double[] onWorld(long island,List<String> own,List<String> world,double[] moles) {
        if(own.equals(world))return moles;
        var result=new double[world.size()];
        for(int i=0;i<moles.length;i++){if(moles[i]==0)continue;int j=world.indexOf(own.get(i));if(j<0)throw new IllegalStateException("Island "+island+" carries "+own.get(i)+", which the world list does not");result[j]=moles[i];}
        return result;
    }

    /**
     * {@code tags} (on the world list {@code world}'s carriers) on an island's own list {@code own}, on that island's tag axis
     * {@code axis} (WP7a): the counterpart of {@link #onIsland} and the one place a port's tags change axis. The same set
     * where the lists are equal; null where a compound with an amount is not on {@code own} (an amount of 0 is skipped).
     */
    public static com.wormzjl.icheme.science.solute.TagSet tagsOnIsland(List<String> own,List<String> world,com.wormzjl.icheme.science.solute.TagSet tags,com.wormzjl.icheme.science.solute.TagModel axis) {
        if(tags==null||own.equals(world))return tags;
        var out=new double[tags.tags()][own.size()];
        for(int c=0;c<tags.carriers();c++) {
            int j=own.indexOf(world.get(c));
            for(int t=0;t<tags.tags();t++){double v=tags.get(t,c);if(v==0)continue;if(j<0)return null;out[t][j]=v;}
        }
        return axis.set(out);
    }
    /**
     * {@code tags} (on island {@code island}'s own list {@code own}) on the world list {@code world}, on the world's tag axis
     * {@code axis} (WP7a): the counterpart of {@link #onWorld}. An amount on a compound the world list does not carry is an error.
     */
    public static com.wormzjl.icheme.science.solute.TagSet tagsOnWorld(long island,List<String> own,List<String> world,com.wormzjl.icheme.science.solute.TagSet tags,com.wormzjl.icheme.science.solute.TagModel axis) {
        if(tags==null||own.equals(world))return tags;
        var out=new double[tags.tags()][world.size()];
        for(int c=0;c<tags.carriers();c++) {
            int j=world.indexOf(own.get(c));
            for(int t=0;t<tags.tags();t++){double v=tags.get(t,c);if(v==0)continue;if(j<0)throw new IllegalStateException("Island "+island+" books a tag on "+own.get(c)+", which the world list does not carry");out[t][j]=v;}
        }
        return axis.set(out);
    }

    /** The mass of {@code moles} at molar masses {@code weights}, kg (kg/mol times mol, summed in the list's order). */
    public static double mass(double[] weights,double[] moles){double m=0;for(int i=0;i<moles.length;i++)m+=moles[i]*weights[i];return m;}

    /**
     * {@code held} less {@code later}, in place, each component never below 0: an outlet's account as of the fence is what it
     * holds now less each entry booked into it after the fence, one entry at a time.
     */
    public static void less(double[] held,double[] later){for(int i=0;i<held.length;i++)held[i]=Math.max(0,held[i]-later[i]);}

    /** The plan of an outlet that gives nothing this slice: target 0 on valve {@code valve}, the port node's own state. */
    public static PortPlan idle(PassiveNetwork.Reservoir node,long valve) {
        return new PortPlan(node.id(),valve,0,node.state().temperature(),PhaseLayout.totalAmounts(node.state()));
    }

    /** Told of one component an outlet gave beyond what its account held (the unit logs it as OVERDRAWN). */
    @FunctionalInterface
    public interface Overdrawn {void component(int component,double held,double given);}

    /**
     * An outlet's account after a debit, the moles it gave, the energy debited from it, J, and the moles its clamp made
     * ({@link #take}): 0 unless the island took more than the account held.
     */
    public record Debit(Account account,double moles,double energy,double clamped) {}

    /**
     * Takes {@code given} (mol by component; a negative entry takes nothing) from {@code held}, in place, each component never
     * below 0, and returns the moles that clamp made: what was given beyond what was held, summed. A booking is what the
     * island moved, so a clamp makes moles from nothing; the units count them and their gates assert 0. A component given
     * beyond {@code held·(1+1e-9)+1e-12} is reported to {@code overdrawn}.
     */
    /** What {@code taken} (mol by component; a negative entry takes nothing) holds beyond {@code held}, summed: the moles a clamp at 0 makes. */
    public static double beyond(double[] held,double[] taken){double over=0;for(int i=0;i<held.length;i++){double g=Math.max(0,taken[i]);if(g>held[i])over+=g-held[i];}return over;}

    public static double take(double[] held,double[] given,Overdrawn overdrawn){return take(held,given,overdrawn,null);}
    /**
     * {@link #take}, adding to {@code minted} (by component; null: not kept) the moles its clamp made, which the unit books as
     * its port's MINT record (batch review F5): the island holds what it booked, and no account gave it.
     */
    public static double take(double[] held,double[] given,Overdrawn overdrawn,double[] minted) {
        double clamped=0;
        for(int i=0;i<held.length;i++){double g=Math.max(0,given[i]);if(g>held[i]*(1+1e-9)+1e-12)overdrawn.component(i,held[i],g);if(g>held[i]){clamped+=g-held[i];if(minted!=null)minted[i]+=g-held[i];}held[i]=Math.max(0,held[i]-g);}
        return clamped;
    }
    /** What a void port's booking {@code n} (mol by component, below 0 into the void) sent back into its island: its entries above 0, which no account gave (REVERSED; booked as the port's MINT record, batch review F5). */
    public static double[] back(double[] n){var out=new double[n.length];for(int i=0;i<n.length;i++)out[i]=Math.max(0,n[i]);return out;}
    /**
     * The tags each port node of {@code moles} (its booking by node, mol on the world list {@code world}) moved over island
     * {@code island}'s interval {@code result}, on the world axis {@code axis}, by direction: {@code [0]} out of the port into
     * the island (the tag pass's +1 records), {@code [1]} out of the island into the port (its -1 records); either null for
     * none. For an island whose every stock stands at its defaults (no tag pass), each part is its moles at the default
     * profile. One path for the three cut units (follow-up of batch review F5: a generator's return and a void's back flow
     * kept apart from its gift and its arrival).
     */
    public static java.util.Map<Long,com.wormzjl.icheme.science.solute.TagSet[]> tagsMoved(long island,List<String> own,List<String> world,
            com.wormzjl.icheme.science.solute.TagModel axis,com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver.Result result,java.util.Map<Long,double[]> moles) {
        var moved=new java.util.HashMap<Long,com.wormzjl.icheme.science.solute.TagSet[]>();
        for(var b:result.tagBoundaries()) {
            if(b.kind()!=com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE||!moles.containsKey(b.nodeId()))continue;
            var parts=moved.computeIfAbsent(b.nodeId(),k->new com.wormzjl.icheme.science.solute.TagSet[2]);int side=b.direction()>0?0:1;
            var kg=tagsOnWorld(island,own,world,b.kg(),axis);parts[side]=parts[side]==null?kg:parts[side].plus(kg);
        }
        boolean defaults=result.tagBoundaries().isEmpty();
        if(defaults)for(var node:result.graph().reservoirs())if(node.inventory().tags()!=null){defaults=false;break;}
        if(defaults)for(var e:moles.entrySet())moved.put(e.getKey(),new com.wormzjl.icheme.science.solute.TagSet[]{axis.defaults(back(e.getValue())),axis.defaults(returned(e.getValue()))});
        return moved;
    }
    /**
     * The tags a void port's account receives from its records {@code tag} ({@link #tagsMoved}; null: none) on axis
     * {@code axis}: its -1 records, less its +1 records on the account rows only. On an account row a +1 record is a debt
     * that arrived (the tag pass books a negative amount as the same amount in the other direction); on any other row it
     * is back flow, which stays in the island with its moles (F5's MINT).
     */
    public static com.wormzjl.icheme.science.solute.TagSet arrived(com.wormzjl.icheme.science.solute.TagModel axis,com.wormzjl.icheme.science.solute.TagSet[] tag,int carriers) {
        var kg=tag!=null&&tag[1]!=null?tag[1].kg():new double[axis.tagCount()][carriers];
        if(tag!=null&&tag[0]!=null){var out=tag[0].kg();for(int t=0;t<kg.length;t++)if(axis.accountAt(t))for(int c=0;c<carriers;c++)kg[t][c]-=out[t][c];}
        return axis.set(kg);
    }
    /** A port booking {@code n}'s entries below 0, as amounts above 0: what flowed out of the island into the port. */
    public static double[] returned(double[] n){var out=new double[n.length];for(int i=0;i<n.length;i++)out[i]=Math.max(0,-n[i]);return out;}

    /**
     * A generator port's account after one booking ({@link #give}): its moles, energy (J) and tags (null untagged); what it
     * gave (the booking's entries above 0) and what flowed back into it (its entries below 0, as amounts above 0), mol by
     * component; the moles its clamp made ({@link #take}); and {@code back}, the returned moles summed.
     */
    public record Gift(double[] held,double energy,com.wormzjl.icheme.science.solute.TagSet tags,double[] given,double[] returned,double clamped,double back) {}

    /**
     * Books generator port booking {@code n} on its account {@code held} (mol by component, in place), {@code energy} and tags
     * {@code kept} (null: untagged), by one path for the three cut units (boiler, desalter, cooling tower; follow-up of batch
     * review F5). A booking is what the island moved at the port, by component: above 0 out of the account into the island,
     * below 0 out of the island into the port. The entries above 0 are taken ({@link #take}: a clamp is reported to
     * {@code overdrawn} and added to {@code minted}); the entries below 0 return into the account, as the flow does. The
     * energy is the booking's signed sum {@code joule} (above 0 into the island), so the return's energy is in it already. The
     * tags are the tag pass's records at the node by direction: {@code out} (+1, into the island) leaves the account,
     * {@code in} (-1, into the port) joins it. The island and the account close exactly in moles, energy and tags.
     */
    public static Gift give(double[] held,double energy,com.wormzjl.icheme.science.solute.TagSet kept,double[] n,double joule,
                            com.wormzjl.icheme.science.solute.TagSet out,com.wormzjl.icheme.science.solute.TagSet in,
                            com.wormzjl.icheme.science.solute.TagModel axis,Overdrawn overdrawn,double[] minted) {
        var given=back(n);var returned=returned(n);
        double clamped=take(held,given,overdrawn,minted),back=0;
        for(int i=0;i<held.length;i++){held[i]+=returned[i];back+=returned[i];}
        var tags=kept;
        if(tags!=null&&out!=null)tags=axis.set(axis.less(tags.kg(),out.kg()));
        if(tags!=null&&in!=null)tags=tags.plus(in);
        return new Gift(held,energy-joule,tags,given,returned,clamped,back);
    }

    /**
     * Debits {@code account} by {@code given} (mol by component on the account's list; a negative entry gives nothing):
     * exactly what the island booked, component by component, never below 0, and the account's energy by the same share of
     * its moles, at most all, by {@link #take}: the moles its clamp made are the debit's {@code clamped}.
     */
    public static Debit debit(Account account,double[] given,Overdrawn overdrawn) {
        var held=account.moles();double before=account.total(),moles=0;
        for(double g:given)moles+=Math.max(0,g);
        double clamped=take(held,given,overdrawn);
        double share=before>0?Math.min(1,moles/before):0,debited=share*account.energy();
        return new Debit(new Account(held,account.energy()-debited),moles,debited,clamped);
    }

    /**
     * An outlet's give rate, kg/s: what the last cycle produced, {@code produced} kg/s, times the account's fill against its
     * aim, clamp({@code held}/{@code aim}, 0, 2) with {@code held} and {@code aim} in kg, and never more than {@code cap}
     * kg/s (what the account holds over the slice). {@code cap} where there is no aim. A column's outlet aims at half its
     * buffer ({@code ColumnOperation.outletPlan}); a desalter unit's at one cycle, read as of its credit (batch
     * 2026-11-26-desalter-unit, plan section 3.5).
     */
    public static double outletRate(double produced,double held,double aim,double cap) {
        double rate=cap;
        if(aim>0)rate=produced*Math.max(0,Math.min(2,held/aim));
        return Math.min(cap,rate);
    }

    /** Drops the oldest entries of a dated {@code log} whose tick is before {@code from}, always keeping the newest one. */
    public static <T> void keep(ArrayDeque<T> log,ToLongFunction<T> tick,long from) {
        while(log.size()>1&&tick.applyAsLong(log.peekFirst())<from)log.removeFirst();
    }
}
