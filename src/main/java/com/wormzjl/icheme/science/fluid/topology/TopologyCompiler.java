package com.wormzjl.icheme.science.fluid.topology;

import com.wormzjl.icheme.science.fluid.network.NetworkReduction;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import java.util.*;

/** Deterministic compilation of persistent block identities; no Minecraft reads or loaded-chunk dependency. */
public final class TopologyCompiler {
    private TopologyCompiler() {}
    /** Saved by name. {@code TURBINE} (batch 2026-11-03-rotating-machinery, W3, reading A37): a steam turbine, placed as a
     * constructed mover is, its inlet the suction and its exhaust the discharge, its connection carrying
     * {@code FlowControl.Turbine}. */
    public enum Kind { RESERVOIR, PIPE, PUMP, VALVE, GENERATOR, VOID, FILTER, COMPRESSOR, HEAT_SIDE, TURBINE,
        /** A three-way diverter valve (batch 2026-11-09-batch-distiller): one inlet, three outlets, one open; it compiles as a pipe through its open pair. */
        DIVERTER_VALVE,
        /** A steam ejector set (batch 2026-11-10-steam-ejector-flow): its suction, motive and discharge ports; it compiles as
         * its mover from its suction node to its discharge junction, and its nozzle's throat from its motive junction to the same. */
        EJECTOR }
    public record Node(long id,Kind kind,double elevation) {
        public Node{Objects.requireNonNull(kind);if(!Double.isFinite(elevation))throw new IllegalArgumentException("Invalid elevation");}
    }
    public record Link(long id,long first,long second,PipeResistance.Geometry geometry) {
        public Link{Objects.requireNonNull(geometry);if(first==second)throw new IllegalArgumentException("Self-connected physical link");}
        long other(long id){if(first==id)return second;if(second==id)return first;throw new IllegalArgumentException("Not an endpoint");}
    }
    public record Segment(long linkId,boolean forward,PipeResistance.Geometry geometry) {}
    /** {@code crest}: the height, m, of its highest node between its ends; negative infinity where it has none. */
    public record Run(long first,long second,List<Segment> segments,double crest) {
        public Run{segments=List.copyOf(segments);if(segments.isEmpty())throw new IllegalArgumentException("Empty pipe run");}
    }
    public record Compiled(List<Node> retainedNodes,List<Run> runs,Set<Long> deadEndLinks,
                           Set<Long> unanchoredLinks,Map<Long,Boolean> switchedOff,List<Set<Long>> islands) {
        public Compiled {
            retainedNodes=List.copyOf(retainedNodes);runs=List.copyOf(runs);deadEndLinks=Set.copyOf(deadEndLinks);
            unanchoredLinks=Set.copyOf(unanchoredLinks);switchedOff=Map.copyOf(switchedOff);islands=islands.stream().map(Set::copyOf).toList();
        }
    }
    public static Compiled compile(List<Node> inputNodes,List<Link> inputLinks) {
        return compile(inputNodes,inputLinks,Set.of());
    }
    /** Inline directional fittings retain a pressure node even on an otherwise straight run. */
    public static Compiled compile(List<Node> inputNodes,List<Link> inputLinks,Set<Long> retainedPipes) {
        return compile(inputNodes,inputLinks,retainedPipes,Map.of());
    }
    /** {@code outlets}: the link by which flow leaves each node that passes it one way only, a mover or a check valve. A mover without one is read both ways round. */
    public static Compiled compile(List<Node> inputNodes,List<Link> inputLinks,Set<Long> retainedPipes,Map<Long,Long> outlets) {
        var nodes=new TreeMap<Long,Node>();var links=new TreeMap<Long,Link>();var adjacent=new HashMap<Long,List<Long>>();
        for(var node:inputNodes){if(nodes.putIfAbsent(node.id,node)!=null)throw new IllegalArgumentException("Duplicate node identity");adjacent.put(node.id,new ArrayList<>());}
        for(long id:retainedPipes)if(!nodes.containsKey(id)||nodes.get(id).kind!=Kind.PIPE)throw new IllegalArgumentException("Only a pipe can be retained as an inline fitting");
        for(var link:inputLinks) {
            if(!nodes.containsKey(link.first)||!nodes.containsKey(link.second)||links.putIfAbsent(link.id,link)!=null)throw new IllegalArgumentException("Invalid graph link");
            adjacent.get(link.first).add(link.id);adjacent.get(link.second).add(link.id);
        }
        for(var neighbors:adjacent.values())neighbors.sort(Long::compare);
        // The network reduction stage (NetworkReduction): step 1 is the graph above, step 2 the dead ends, step 3 the runs,
        // step 4 the islands.
        java.util.function.LongBinaryOperator other=(link,node)->links.get(link).other(node);
        var active=new HashSet<>(links.keySet());
        var dead=NetworkReduction.pruneDeadEnds(adjacent,other,id->destination(nodes.get(id).kind),active);
        var retained=new TreeMap<Long,Node>();
        for(var node:nodes.values())if(node.kind!=Kind.PIPE||retainedPipes.contains(node.id)||adjacent.get(node.id).stream().filter(active::contains).count()!=2)retained.put(node.id,node);
        var visited=new HashSet<Long>();var runs=new ArrayList<Run>();
        for(var start:retained.values())for(long firstLink:adjacent.get(start.id)) {
            if(!active.contains(firstLink)||visited.contains(firstLink))continue;
            long current=start.id,edgeId=firstLink;var segments=new ArrayList<Segment>();double crest=Double.NEGATIVE_INFINITY;
            while(true) {
                var edge=links.get(edgeId);long next=edge.other(current);visited.add(edgeId);
                segments.add(new Segment(edge.id,edge.first==current,edge.geometry));
                if(retained.containsKey(next)) {
                    runs.add(new Run(start.id,next,segments,crest));
                    break;
                }
                long previous=edgeId;current=next;crest=Math.max(crest,nodes.get(current).elevation);
                edgeId=adjacent.get(current).stream().filter(active::contains).filter(id->id!=previous).findFirst().orElseThrow();
            }
        }
        var unanchored=new TreeSet<>(active);unanchored.removeAll(visited);
        var islands=NetworkReduction.splitAtFixedBoundaries(retained.keySet(),adjacent,other,id->fixed(nodes.get(id).kind),visited);
        return new Compiled(new ArrayList<>(retained.values()),runs,dead,unanchored,switchedOff(nodes,links,adjacent,outlets),islands);
    }
    /** A boundary whose state nothing in the network changes: a generator or a void (a tank's state is its inventory). */
    public static boolean fixed(Kind kind){return kind==Kind.GENERATOR||kind==Kind.VOID;}
    /** Where a branch may lead flow (owner decision D18): a tank, a generator or a void. Every other block only passes it on. */
    public static boolean destination(Kind kind){return kind==Kind.RESERVOIR||fixed(kind);}
    /**
     * The movers that are switched off, each true where its discharge comes back to its own suction and false where it has not one line on each side. A machine whose
     * gas can come back to it through lines and valves alone turns the same gas round and round, and nothing on the way takes the heat of its rise. The way
     * back is followed as the gas would take it: not against a check valve ({@code outlets}), and through pipes, fittings, filters and valves
     * alone: a vessel or a boundary holds what comes, a heat side takes its heat, and another machine passes nothing back. A valve that is shut can be opened, so it counts as open.
     */
    private static Map<Long,Boolean> switchedOff(Map<Long,Node> nodes,Map<Long,Link> links,Map<Long,List<Long>> adjacent,Map<Long,Long> outlets) {
        var off=new TreeMap<Long,Boolean>();
        for(var mover:nodes.values())if(mover(mover.kind)) {
            var edges=adjacent.get(mover.id);if(edges.size()!=2){off.put(mover.id,false);continue;}
            Long outlet=outlets.get(mover.id);
            for(long edge:edges)if((outlet==null||outlet==edge)&&comesBack(nodes,links,adjacent,outlets,mover.id,edge))off.put(mover.id,true);
        }
        return off;
    }
    private record Arrival(long node,long link) {}
    private static boolean comesBack(Map<Long,Node> nodes,Map<Long,Link> links,Map<Long,List<Long>> adjacent,Map<Long,Long> outlets,long mover,long discharge) {
        var first=new Arrival(links.get(discharge).other(mover),discharge);var seen=new HashSet<Arrival>();var queue=new ArrayDeque<Arrival>();queue.add(first);seen.add(first);
        while(!queue.isEmpty()) {
            var at=queue.remove();
            if(at.node==mover){if(at.link!=discharge)return true;continue;}
            if(!line(nodes.get(at.node).kind))continue;
            Long outlet=outlets.get(at.node);if(outlet!=null&&outlet==at.link)continue;
            for(long edge:adjacent.get(at.node))if(edge!=at.link&&(outlet==null||outlet==edge)) {
                var next=new Arrival(links.get(edge).other(at.node),edge);if(seen.add(next))queue.add(next);
            }
        }
        return false;
    }
    /** A compressor is a mover like the pump and is held to the same rule (plan 3.7). */
    private static boolean mover(Kind kind){return kind==Kind.PUMP||kind==Kind.COMPRESSOR;}
    private static boolean line(Kind kind){return kind==Kind.PIPE||kind==Kind.VALVE||kind==Kind.FILTER||kind==Kind.DIVERTER_VALVE;}
}
