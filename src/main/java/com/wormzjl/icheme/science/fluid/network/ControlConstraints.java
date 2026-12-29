package com.wormzjl.icheme.science.fluid.network;

import java.util.*;

/**
 * Which regulation rows a connection's junction mass balances leave free, without presentation data. Flow valves are
 * settled by {@link #standing} and bounded by the set-flow movers in their series ({@link #moverBounds}), pressure valves
 * on one node by {@link #dependent}.
 */
public final class ControlConstraints {
    private ControlConstraints(){}
    /** A plain series: the flow valves that junction balances make one flow, and that flow's row. */
    private record Line(double[] row,List<Integer> valves){}
    /** The pressure valves that share a node: each would set that node, so they hold their accepted openings. */
    public static BitSet dependent(PassiveNetwork graph){
        var result=new BitSet(graph.pipes().size());var shared=new HashMap<Integer,List<Integer>>();
        for(int e=0;e<graph.pipes().size();e++){var p=graph.pipes().get(e);if(p.control() instanceof FlowControl.Valve valve&&!valve.bare()&&valve.pressureControl())shared.computeIfAbsent(p.first(),ignored->new ArrayList<>()).add(e);}
        for(var group:shared.values())if(group.size()>1)for(int e:group)result.set(e);
        return result;
    }
    /**
     * The flow valves that stand fully open (owner decision 2026-11-02, "Lower target wins"). Flow valves in series carry one
     * flow, so the lowest target regulates and the others stand open; a target of 0 is the lowest, and closes the line. The
     * series' rows then go in ranked: a series holding a column's outlet port, one holding an inlet port, the others, each
     * ascending by target. A row its predecessors already fix stands open too, and only that one, so in a branched group a
     * port keeps its row. An outlet ranks first because only its valve bounds what its account gives; an inlet given more
     * only holds more. Actual-volume rows depend on the local density, so they fix no constant mass flow and stay out.
     *
     * <p>A row stands open behind others only where the flow their targets fix for it is at most its own target
     * (batch 2026-12-10-test-world-utilities, D14, {@link #settled}): in a plain series that flow is one lower target, as
     * before; where it is a sum of parallel targets it can be more. Two shell boilers' steam ports at 4.083 kg/s each into
     * one header fixed the column's steam inlet at their sum, so its valve, set to 4.26 kg/s, stood open and passed 7.94; at
     * 3.97 kg/s it sorted first and regulated. The column's level then took one and the other in turn, every cycle. Such a
     * row keeps its row, and the last row of its rank that fixed it stands in its place.</p>
     *
     * <p>An inlet port that asks for more than its line brings, beside another that would have to give the rest, stands open
     * with it ({@link #undersupplied}).</p>
     *
     * <p>The choice reads the graph alone, as if every other valve passed its set. Where a shut one or one short of its set does not, a valve named here may pass more than
     * its own: it then regulates ({@link DeviceModes#overItsSet}).</p>
     */
    public static BitSet standing(PassiveNetwork graph){
        int edges=graph.pipes().size();var result=new BitSet(edges);var valves=flowValves(graph);
        if(valves.size()<2)return result;
        var basis=junctionBasis(graph);
        var order=order(graph,basis,lines(graph,valves,basis),result);result.or(undersupplied(graph,basis,order));
        for(int e:order)if(!insert(basis,unit(edges,e)))result.set(e);
        return result;
    }
    /**
     * The flow the junction balances fix for connection {@code edge} where others carry the flows {@code set}, kg/s (NaN for one that
     * is not set; its own is not read): NaN where they leave it free.
     */
    static double fixedFlow(PassiveNetwork graph,int edge,double[] set){
        int edges=graph.pipes().size();var basis=junctionBasis(graph);double[] fixed=new double[edges];
        for(int e=0;e<edges;e++)if(e!=edge&&!Double.isNaN(set[e]))fixed(basis,fixed,unit(edges,e),set[e]);
        return fixed(basis,fixed,unit(edges,edge),0);
    }
    /** The regulator of each of {@code lines} on the balances {@code basis}, in the order their rows go in; the other valves of each line stand ({@code stands}, set here). */
    private static List<Integer> order(PassiveNetwork graph,double[][] basis,List<Line> lines,BitSet stands){
        Comparator<Integer> lowest=Comparator.comparingDouble(e->target(graph,e));lowest=lowest.thenComparingInt(e->rank(graph,e)).thenComparingInt(e->e);
        var regulators=new ArrayList<Integer>();var ranks=new HashMap<Integer,Integer>();
        for(var line:lines){
            int regulator=Collections.min(line.valves(),lowest);regulators.add(regulator);
            ranks.put(regulator,line.valves().stream().mapToInt(e->rank(graph,e)).min().orElseThrow());
            for(int e:line.valves())if(e!=regulator)stands.set(e);
        }
        regulators.sort(Comparator.<Integer>comparingInt(ranks::get).thenComparing(lowest));
        return settled(graph,basis,regulators);
    }
    /**
     * The inlets of {@code order} that stand open because less comes than they ask for (batch
     * 2026-12-23-test-world-hydroprocessing, fault 25). An inlet port takes and never gives. Where the rows before it fix its flow
     * below nothing, an inlet of its line asks for more than arrives; that one stands open beside it, and the two share what
     * comes. A purifier gave 0.004 kg/s to a reactor whose hydrogen port asked for 0.94 and whose quench port took the rest:
     * the hydrogen regulated on gas from the quench port, the solve shut that port, and no root was left. The last such
     * inlet of the order opens first; one that stands open counts as taking nothing, so a second opens only where the first
     * is not enough. {@code junctions} is not changed.
     */
    private static BitSet undersupplied(PassiveNetwork graph,double[][] junctions,List<Integer> order){
        var open=new BitSet(graph.pipes().size());
        while(true){
            int[] asks={-1};
            walk(graph,junctions,order,open,(e,target,implied,placed)->{
                if(!inlet(graph,e)||implied>=-1e-12)return false;
                for(int k=placed.size()-1;k>=0&&asks[0]<0;k--){int p=placed.get(k);if(inlet(graph,p)&&!open.get(p)&&target(graph,p)>0&&share(junctions,placed,p,e)<-1e-9)asks[0]=p;}
                return asks[0]>=0;
            });
            if(asks[0]<0)return open;
            open.set(asks[0]);
        }
    }
    /** What a row's predecessors give it: {@code implied} kg/s where they fix its flow already, beside its own {@code target}. True ends the walk. */
    private interface Fixed{boolean at(int e,double target,double implied,List<Integer> placed);}
    /** Places the rows of {@code order} one after the other on the junctions' balances, each at its target (nothing for one of {@code open}), and reports each its predecessors already fix. */
    private static void walk(PassiveNetwork graph,double[][] junctions,List<Integer> order,BitSet open,Fixed row){
        int edges=graph.pipes().size();var basis=copy(junctions);double[] fixed=new double[edges];var placed=new ArrayList<Integer>();
        for(int e:order){
            double target=open.get(e)?0:target(graph,e),implied=fixed(basis,fixed,unit(edges,e),target);
            if(Double.isNaN(implied))placed.add(e);else if(row.at(e,target,implied,placed))return;
        }
    }
    /**
     * {@code regulators}, in {@link #standing}'s order, rearranged so that no row stands open above its own target: a valve
     * passes at most its set, and the one that cannot be served stands open with less. A row its predecessors fix a flow
     * above its target moves to just before the last of them that yields to it: one that carries the row's flow with it
     * ({@link #share} above 0), so that it ends under its own target, and whose rank is a port's inlet or the row's own (D14;
     * batch 2026-12-23-test-world-hydroprocessing, fault 18: between a purifier's port and a reactor's two every end of a gas
     * line had a row, and the make-up valve, set to 0.6 kg/s, stood open behind the bed's inlet of 10,000 and passed 0.785).
     * A column's outlet yields to its own rank alone, since only its valve bounds what its account gives. A player's valve
     * fixed below nothing goes the same way before the inlet that asks for more than comes (a share below 0). Then the order is
     * tried again. Each move puts a row earlier; with no order settled within the square of their count, the order given.
     * {@code junctions} is not changed.
     */
    private static List<Integer> settled(PassiveNetwork graph,double[][] junctions,List<Integer> regulators){
        var order=new ArrayList<>(regulators);var none=new BitSet();
        for(int round=0;round<=order.size()*order.size();round++){
            int[] found={-1,0};var placed=new ArrayList<Integer>();
            walk(graph,junctions,order,none,(e,t,implied,before)->{
                if(implied>t+OVER*Math.max(t,implied)+1e-12)found[1]=1;
                else if(implied<-OVER*t-1e-12&&rank(graph,e)==2&&before.stream().anyMatch(p->rank(graph,p)==1&&share(junctions,before,p,e)<-1e-9))found[1]=-1;
                if(found[1]==0)return false;
                found[0]=e;placed.addAll(before);return true;
            });
            int over=found[0],side=found[1];
            if(over<0)return order;
            int moved=-1;
            for(int k=placed.size()-1;k>=0&&moved<0;k--){
                int p=placed.get(k),rank=rank(graph,p);
                if((rank==1||side>0&&rank==rank(graph,over))&&side*share(junctions,placed,p,over)>1e-9)moved=p;
            }
            if(moved<0)return regulators;
            order.remove(Integer.valueOf(over));order.add(order.indexOf(moved),over);
        }
        return regulators;
    }
    /** What connection {@code over} carries more, kg/s, for each kg/s more through row {@code p} of {@code placed}, the other rows held: the junction balances fix it. */
    private static double share(double[][] junctions,List<Integer> placed,int p,int over){
        var basis=copy(junctions);double[] fixed=new double[junctions.length];
        for(int q:placed)fixed(basis,fixed,unit(junctions.length,q),q==p?1:0);
        return fixed(basis,fixed,unit(junctions.length,over),0);
    }
    /** The share of a row's target by which the flow its predecessors fix may exceed it before the row keeps its own (D14). */
    private static final double OVER=1e-9;
    /**
     * Puts {@code row}, whose flow is set to {@code target}, in {@code basis} with its value in {@code fixed} (per pivot column,
     * the junction rows' 0): NaN where it went in; else the flow the basis already fixes for it.
     */
    private static double fixed(double[][] basis,double[] fixed,double[] row,double target){
        double value=target;
        for(int col=0;col<row.length;col++){
            if(Math.abs(row[col])<1e-10)continue;
            if(basis[col]==null){double scale=row[col];for(int j=col;j<row.length;j++)row[j]/=scale;basis[col]=row;fixed[col]=value/scale;return Double.NaN;}
            double factor=row[col];for(int j=col;j<row.length;j++)row[j]-=factor*basis[col][j];value-=factor*fixed[col];
        }
        return target-value;
    }
    private static double[][] copy(double[][] basis){var out=new double[basis.length][];for(int i=0;i<basis.length;i++)out[i]=basis[i]==null?null:basis[i].clone();return out;}
    /**
     * The flow valves whose line ({@link #standing}'s grouping: the valves junction balances make one flow) is shut: its
     * lowest target is 0, so the line carries nothing (batch 2026-11-27-port-lines-and-desalter-unit, WP3). A standing
     * valve on a line that is not shut has a regulator with a target; started closed it leaves that regulator a dead end.
     *
     * <p>With them the valve whose line the others leave less than nothing (batch 2026-12-25-amine-absorption): what they let in is more than is let out, and it passes nothing
     * back. The import of a gas main whose user is shut, beside three purges into the main, was opened at the start of every step, and closed again some ten passes later.</p>
     */
    static BitSet shutLines(PassiveNetwork graph){
        int edges=graph.pipes().size();var result=new BitSet(edges);var valves=flowValves(graph);
        if(valves.isEmpty())return result;
        var basis=junctionBasis(graph);var lines=lines(graph,valves,basis);
        if(valves.size()>1) {
            var order=order(graph,basis,lines,new BitSet());
            walk(graph,basis,order,new BitSet(),(e,target,implied,placed)->{if(implied<-1e-12)for(var line:lines)if(line.valves().contains(e))for(int own:line.valves())result.set(own);return false;});
        }
        for(var line:lines)
            if(line.valves().stream().mapToDouble(e->target(graph,e)).min().orElseThrow()==0)for(int e:line.valves())result.set(e);
        return result;
    }
    /** The flow valves that regulate a mass flow: not bare, set by mass. */
    private static List<Integer> flowValves(PassiveNetwork graph){
        var valves=new ArrayList<Integer>();
        for(int e=0;e<graph.pipes().size();e++)if(graph.pipes().get(e).control() instanceof FlowControl.Valve v&&!v.bare()&&v.massControl())valves.add(e);
        return valves;
    }
    /** {@code valves} grouped by the flow their junction balances make one ({@code basis}, {@link #junctionBasis}). */
    private static List<Line> lines(PassiveNetwork graph,List<Integer> valves,double[][] basis){
        int edges=graph.pipes().size();var lines=new ArrayList<Line>();
        for(int e:valves){
            double[] row=reduced(basis,unit(edges,e));Line line=null;
            for(var l:lines)if(same(l.row(),row)){line=l;break;}
            if(line==null)lines.add(line=new Line(row,new ArrayList<>()));
            line.valves().add(e);
        }
        return lines;
    }
    /**
     * What each connection's series passes at most on its movers' laws (owner decision D11, A1): the lowest
     * {@code setFlow} (kg/s, of the mover's connection) of a set-flow pump or compressor that junction balances make one
     * flow with it; positive infinity where there is none. Form F2e delivers the displacement less its slip at every
     * positive rise, so a flow valve whose target lies above this bound cannot regulate. A machine on its curve passes
     * more than its rated flow and bounds nothing.
     */
    public static double[] moverBounds(PassiveNetwork graph,java.util.function.IntToDoubleFunction setFlow){
        int edges=graph.pipes().size();double[] bound=new double[edges];Arrays.fill(bound,Double.POSITIVE_INFINITY);
        var movers=new ArrayList<Integer>();
        for(int e=0;e<edges;e++)if(graph.pipes().get(e).control() instanceof FlowControl.Mover m&&!(m instanceof FlowControl.Machine)&&m.targetVolumeFlow()>0)movers.add(e);
        if(movers.isEmpty())return bound;
        var basis=junctionBasis(graph);var rows=new double[movers.size()][];var flows=new double[movers.size()];
        for(int k=0;k<rows.length;k++){rows[k]=reduced(basis,unit(edges,movers.get(k)));flows[k]=setFlow.applyAsDouble(movers.get(k));}
        for(int e=0;e<edges;e++){
            if(!(graph.pipes().get(e).control() instanceof FlowControl.Valve v)||v.bare()||v.pressureControl())continue;
            // A row the balances take out whole is a flow they fix at zero, one with nothing in series.
            double[] row=reduced(basis,unit(edges,e));if(same(row,new double[edges]))continue;
            for(int k=0;k<rows.length;k++)if(same(rows[k],row))bound[e]=Math.min(bound[e],flows[k]);
        }
        return bound;
    }
    /**
     * The series each regulator stands in (batch 2026-11-11-valve-followups, item 3): for each connection that is a
     * regulating valve (not bare) or a set-flow pump or compressor, the index of the group of such connections that junction
     * balances make one flow with it, where that group holds a pressure valve and a flow regulator (a flow valve or a
     * set-flow mover) it {@link #opposes}; -1 elsewhere. Null when no connection stands in one.
     */
    public static int[] series(PassiveNetwork graph){
        int edges=graph.pipes().size();var regulators=new ArrayList<Integer>();
        for(int e=0;e<edges;e++)if(pressureRegulator(graph,e)||flowRegulator(graph,e))regulators.add(e);
        if(regulators.size()<2)return null;
        var basis=junctionBasis(graph);var rows=new ArrayList<double[]>();var groups=new ArrayList<List<Integer>>();
        for(int e:regulators){
            double[] row=reduced(basis,unit(edges,e));if(same(row,new double[edges]))continue;
            int g=-1;for(int k=0;k<rows.size();k++)if(same(rows.get(k),row)){g=k;break;}
            if(g<0){rows.add(row);groups.add(new ArrayList<>());g=rows.size()-1;}
            groups.get(g).add(e);
        }
        int[] series=null;
        for(int g=0;g<groups.size();g++){
            var group=groups.get(g);
            if(group.stream().noneMatch(p->pressureRegulator(graph,p)&&group.stream().anyMatch(f->flowRegulator(graph,f)&&opposes(graph,p,f))))continue;
            if(series==null){series=new int[edges];Arrays.fill(series,-1);}
            for(int e:group)series[e]=g;
        }
        return series;
    }
    /**
     * Whether only one of pressure valve {@code valve} and flow regulator {@code regulator}, which carry one flow ({@link
     * #series}), can regulate (owner decision 2026-11-02, "Lower target wins"): the regulator stands downstream of the valve,
     * so junctions join it to the valve's second node. The valve then holds its first node and the regulator the flow, and
     * with both regulating the pressure of the junctions between them is in no row (a safety valve's relief run into a
     * firebox's fuel valve, a blanketed vessel's pad or a recovery compressor). A regulator upstream of the valve leaves the
     * held node between the two: it sets the flow and the valve that node's pressure, and both regulate (batch
     * 2026-12-23-test-world-hydroprocessing, fault 8: a metered valve ahead of a pressure valve opened and regulated in turn,
     * and the island held on its first step).
     */
    static boolean opposes(PassiveNetwork graph,int valve,int regulator){
        var seen=new BitSet(graph.reservoirs().size());var queue=new ArrayDeque<Integer>();
        int start=graph.pipes().get(valve).second();seen.set(start);queue.add(start);
        while(!queue.isEmpty()){
            int node=queue.remove();
            if(!graph.reservoirs().get(node).junction())continue;
            for(int e=0;e<graph.pipes().size();e++){
                var pipe=graph.pipes().get(e);
                if(e==valve||pipe.first()!=node&&pipe.second()!=node)continue;
                if(e==regulator)return true;
                int next=pipe.first()==node?pipe.second():pipe.first();
                if(!seen.get(next)){seen.set(next);queue.add(next);}
            }
        }
        return false;
    }
    /** Whether connections {@code a} and {@code b} carry one flow by the junction balances: the test {@link #series} and
     * {@link #moverBounds} group regulators by (option E1 of START_HOLD_REVIEW.md reads it for a flow valve and a pump). */
    public static boolean inSeries(PassiveNetwork graph,int a,int b) {
        int edges=graph.pipes().size();var basis=junctionBasis(graph);
        double[] row=reduced(basis,unit(edges,a));
        return !same(row,new double[edges])&&same(row,reduced(basis,unit(edges,b)));
    }
    /** Whether connection {@code e} is a regulating pressure valve: it holds its first node at its set pressure. */
    static boolean pressureRegulator(PassiveNetwork graph,int e){return graph.pipes().get(e).control() instanceof FlowControl.Valve v&&!v.bare()&&v.pressureControl()&&!(v instanceof FlowControl.Turbine);}
    /** Whether connection {@code e} fixes its series' flow: a regulating flow valve, or a set-flow pump or compressor (form F2e: its displacement). */
    static boolean flowRegulator(PassiveNetwork graph,int e){
        var control=graph.pipes().get(e).control();
        return control instanceof FlowControl.Valve v&&!v.bare()&&!v.pressureControl()&&!(v instanceof FlowControl.Turbine)
                ||control instanceof FlowControl.Mover m&&!(m instanceof FlowControl.Machine)&&m.targetVolumeFlow()>0;
    }
    /** The junction mass balances, eliminated: each junction's row of its connections' flows, in by its second end. */
    private static double[][] junctionBasis(PassiveNetwork graph){
        int edges=graph.pipes().size();var basis=new double[edges][];
        for(int node=0;node<graph.reservoirs().size();node++)if(graph.reservoirs().get(node).junction()){
            double[] row=new double[edges];
            for(int e=0;e<edges;e++){var p=graph.pipes().get(e);if(p.first()==node)row[e]--;if(p.second()==node)row[e]++;}
            insert(basis,row);
        }
        return basis;
    }
    private static double target(PassiveNetwork graph,int e){return ((FlowControl.Valve)graph.pipes().get(e).control()).targetMassFlow(1);}
    /** 0 a column's outlet valve (a generator feeds the node it stands on), 1 its inlet valve or a cut unit's port, whose valve stands on its boundary, 2 any other. */
    private static int rank(PassiveNetwork graph,int e){
        var pipe=graph.pipes().get(e);
        if(!(pipe.control() instanceof FlowControl.ControlValve v)||!PortPlan.COLUMN_SENSOR.equals(v.sensor()))return 2;
        for(var p:graph.pipes())if(p.second()==pipe.first()&&graph.reservoirs().get(p.first()).kind()==PassiveNetwork.NodeKind.GENERATOR)return 0;
        return 1;
    }
    /** Whether {@code e} is a column's inlet valve or a cut unit's inlet port; a cut unit's outlet port has its rank too, on a generator of its own. */
    private static boolean inlet(PassiveNetwork graph,int e){return rank(graph,e)==1&&graph.reservoirs().get(graph.pipes().get(e).first()).kind()!=PassiveNetwork.NodeKind.GENERATOR;}
    private static double[] unit(int edges,int e){double[] row=new double[edges];row[e]=1;return row;}
    /** Puts {@code row} in the basis. False: the basis already fixes it. */
    private static boolean insert(double[][] basis,double[] row){
        for(int col=0;col<row.length;col++){
            if(Math.abs(row[col])<1e-10)continue;
            if(basis[col]==null){double scale=row[col];for(int j=col;j<row.length;j++)row[j]/=scale;basis[col]=row;return true;}
            double factor=row[col];for(int j=col;j<row.length;j++)row[j]-=factor*basis[col][j];
        }
        return false;
    }
    /** {@code row} with the basis taken out, its sign fixed: rows equal here carry one flow. */
    private static double[] reduced(double[][] basis,double[] row){
        for(int col=0;col<row.length;col++)if(basis[col]!=null&&Math.abs(row[col])>=1e-10){double factor=row[col];for(int j=col;j<row.length;j++)row[j]-=factor*basis[col][j];}
        for(double value:row)if(Math.abs(value)>=1e-10){if(value<0)for(int j=0;j<row.length;j++)row[j]=-row[j];break;}
        return row;
    }
    private static boolean same(double[] a,double[] b){for(int j=0;j<a.length;j++)if(Math.abs(a[j]-b[j])>=1e-10)return false;return true;}
}
