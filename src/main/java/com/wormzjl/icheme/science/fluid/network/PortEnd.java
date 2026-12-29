package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import org.jetbrains.annotations.Nullable;

/**
 * One end of a connection as what it draws from its node reads it ({@link PortStreams}, {@link PhaseDraw}): the node's port,
 * the vessel's {@code geometry} and the connection's {@code bore} (m), which say how high the vessel's layers stand at the
 * nozzle, and the connection's own {@code volume} (m3), which its static column fills (owner decision D34).
 *
 * <p>The bore is the connection's narrowest section's, the area the velocity cap reads, as the diameter of one channel of that
 * area: a connection merges its sections by shape, so which of them stands at the vessel is not known. Only a LIQUID end reads
 * its vessel's layers; every other end's geometry is null and its bore 0.</p>
 *
 * <p>{@code held} is what the node holds, null for no network's node: a BULK end asks whether a liquid there still moves
 * ({@link #particles}); {@code room}, whether one that does not can be left there, as in every node but a fitting. Two ends are equal without
 * them: who keeps something per end keeps the donor's state and particle vector
 * beside it.</p>
 */
public record PortEnd(PassiveNetwork.PhasePort port,@Nullable VesselGeometry geometry,double bore,double volume,PassiveNetwork.@Nullable Inventory held,boolean room) {
    public PortEnd {
        java.util.Objects.requireNonNull(port);
        if(port==PassiveNetwork.PhasePort.LIQUID&&(geometry==null||!(bore>0)))throw new IllegalArgumentException("A bottom end needs its vessel and its bore");
    }
    /** An end of no network's node. */
    public PortEnd(PassiveNetwork.PhasePort port,@Nullable VesselGeometry geometry,double bore,double volume){this(port,geometry,bore,volume,null,true);}
    /** The node's particle vector ({@link NetworkReduction#particles}). */
    double[] particles(FluidThermodynamics model){return held==null||held.tags()==null?model.defaultParticles():model.particles(held.tags(),held.moles());}
    @Override public boolean equals(Object other) {
        return other instanceof PortEnd e&&port==e.port&&java.util.Objects.equals(geometry,e.geometry)&&Double.compare(bore,e.bore)==0&&Double.compare(volume,e.volume)==0;
    }
    @Override public int hashCode(){return java.util.Objects.hash(port,geometry,bore,volume);}
    /** The end of {@code pipe} at {@code node}, through {@code port}. */
    public static PortEnd of(PassiveNetwork.Reservoir node,PassiveNetwork.PhasePort port,PassiveNetwork.Pipe pipe) {
        boolean layers=port==PassiveNetwork.PhasePort.LIQUID;
        return new PortEnd(port,layers?node.inventory().geometry():null,layers?Math.sqrt(4*pipe.minimumArea()/Math.PI):0,pipe.volume(),node.inventory(),!node.junction());
    }
    /** A BULK end of a connection of {@code volume}. */
    public static PortEnd bulk(double volume){return new PortEnd(PassiveNetwork.PhasePort.BULK,null,0,volume);}
    /** The first end of {@code pipe} in {@code graph}. */
    static PortEnd first(PassiveNetwork graph,PassiveNetwork.Pipe pipe){return of(graph.reservoirs().get(pipe.first()),pipe.firstPort(),pipe);}
    /** The second end of {@code pipe} in {@code graph}. */
    static PortEnd second(PassiveNetwork graph,PassiveNetwork.Pipe pipe){return of(graph.reservoirs().get(pipe.second()),pipe.secondPort(),pipe);}
    /** The end of {@code pipe} at node {@code node} of {@code graph}. */
    public static PortEnd at(PassiveNetwork graph,PassiveNetwork.Pipe pipe,int node){return of(graph.reservoirs().get(node),pipe.portAt(node),pipe);}
    /** The end a flow of this sign leaves through ({@link PassiveNetwork.Pipe#drawPort}). */
    static PortEnd drawn(PassiveNetwork graph,PassiveNetwork.Pipe pipe,double flow){return flow>=0?first(graph,pipe):second(graph,pipe);}
    /** This end over a run of {@code volume} in place of its own connection. */
    PortEnd over(double value){return new PortEnd(port,geometry,bore,value,held,room);}
}
