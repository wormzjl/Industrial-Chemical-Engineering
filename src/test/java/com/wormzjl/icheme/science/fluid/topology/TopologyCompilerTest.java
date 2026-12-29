package com.wormzjl.icheme.science.fluid.topology;

import static org.junit.jupiter.api.Assertions.*;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import java.util.*;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.*;

class TopologyCompilerTest {
    private TopologyCompiler.Node node(long id,TopologyCompiler.Kind kind){return new TopologyCompiler.Node(id,kind,id);}
    private TopologyCompiler.Link edge(long id,long a,long b){return new TopologyCompiler.Link(id,a,b,new PipeResistance.Geometry(1,.05,.000045,0));}
    @Test void seriesCompressionRetainsEveryGeometryAndDirection() {
        var result=TopologyCompiler.compile(List.of(node(1,RESERVOIR),node(2,PIPE),node(3,PIPE),node(4,RESERVOIR)),List.of(edge(10,1,2),edge(11,3,2),edge(12,3,4)));
        assertEquals(1,result.runs().size());var run=result.runs().getFirst();assertEquals(3,run.segments().size());
        assertEquals(1,run.first());assertEquals(4,run.second());assertFalse(run.segments().get(1).forward());
    }
    @Test void parallelPipesAndBranchesSurviveButDeadLegsDoNotCarryFlow() {
        var result=TopologyCompiler.compile(List.of(node(1,RESERVOIR),node(2,RESERVOIR),node(3,PIPE),node(4,PIPE)),
                List.of(edge(10,1,2),edge(11,1,3),edge(12,3,2),edge(13,3,4)));
        assertEquals(2,result.runs().size());assertEquals(Set.of(13L),result.deadEndLinks());assertEquals(1,result.islands().size());
    }
    @Test void pumpOnlyBypassIsRejectedButTankBufferedRecycleAndValveBypassAreAllowed() {
        var edges=List.of(edge(10,1,2),edge(11,2,3),edge(12,3,4),edge(13,4,1));
        var pumpOnly=TopologyCompiler.compile(List.of(node(1,PUMP),node(2,PIPE),node(3,VALVE),node(4,PIPE)),edges);
        assertEquals(Set.of(1L),pumpOnly.switchedOff().keySet());
        var buffered=TopologyCompiler.compile(List.of(node(1,PUMP),node(2,PIPE),node(3,RESERVOIR),node(4,PIPE)),edges);
        assertTrue(buffered.switchedOff().isEmpty());
        var valve=TopologyCompiler.compile(List.of(node(1,VALVE),node(2,PIPE),node(3,RESERVOIR),node(4,PIPE)),edges);
        assertTrue(valve.switchedOff().isEmpty());assertEquals(1,valve.islands().size());
    }
    /** A compressor is a mover like the pump (plan 3.7): a compressor-only bypass is rejected, a tank-buffered recycle kept. */
    @Test void compressorOnlyBypassIsRejectedLikeAPumpsButATankBufferedRecycleIsAllowed() {
        var edges=List.of(edge(10,1,2),edge(11,2,3),edge(12,3,4),edge(13,4,1));
        assertEquals(Set.of(1L),TopologyCompiler.compile(List.of(node(1,COMPRESSOR),node(2,PIPE),node(3,VALVE),node(4,PIPE)),edges).switchedOff().keySet());
        assertTrue(TopologyCompiler.compile(List.of(node(1,COMPRESSOR),node(2,PIPE),node(3,RESERVOIR),node(4,PIPE)),edges).switchedOff().isEmpty());
    }
    /** The way back is followed as the gas would take it: not against a check valve, and not through another machine or a cooler. A machine without a line on each side is off for that. */
    @Test void aMachineRunsWhereNothingCanComeBackThroughLinesAlone() {
        var edges=List.of(edge(10,1,2),edge(11,2,3),edge(12,3,4),edge(13,4,1));
        // The machine 1 discharges by link 10; the check valve 3 lets through by link 11, towards the discharge, or by 12, back to the suction.
        var nodes=List.of(node(1,COMPRESSOR),node(2,PIPE),node(3,PIPE),node(4,PIPE));
        assertTrue(TopologyCompiler.compile(nodes,edges,Set.of(3L),Map.of(1L,10L,3L,11L)).switchedOff().isEmpty());
        assertEquals(Map.of(1L,true),TopologyCompiler.compile(nodes,edges,Set.of(3L),Map.of(1L,10L,3L,12L)).switchedOff());
        assertEquals(Map.of(1L,true),TopologyCompiler.compile(nodes,edges,Set.of(),Map.of(1L,13L)).switchedOff());
        for(var between:List.of(COMPRESSOR,PUMP,HEAT_SIDE))
            assertTrue(TopologyCompiler.compile(List.of(node(1,COMPRESSOR),node(2,PIPE),node(3,between),node(4,PIPE)),edges).switchedOff().isEmpty(),between.toString());
        assertEquals(Map.of(1L,false),TopologyCompiler.compile(List.of(node(1,PUMP),node(2,PIPE),node(3,RESERVOIR)),List.of(edge(10,1,2),edge(11,2,3))).switchedOff());
    }
    @Test void pipeOnlyRingIsExplicitlyUnanchoredAndCompilationIgnoresInputOrder() {
        var nodes=List.of(node(1,PIPE),node(2,PIPE),node(3,PIPE));var links=List.of(edge(10,1,2),edge(11,2,3),edge(12,3,1));
        var result=TopologyCompiler.compile(nodes,links);assertEquals(Set.of(10L,11L,12L),result.unanchoredLinks());assertTrue(result.runs().isEmpty());
        var reversed=new ArrayList<>(links);Collections.reverse(reversed);assertEquals(result,TopologyCompiler.compile(nodes,reversed));
    }
}
