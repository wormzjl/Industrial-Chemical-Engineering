package com.wormzjl.icheme.science.fluid.network;

/**
 * How a line answers at one of its ports at an interval's end (batch 2026-12-25-amine-absorption, CHECK_VALVE_CUT_PLAN.md step 1): what a check
 * valve between two networks reads of each side. Read from the last step's root and one more solution on its Newton's factors
 * ({@link PassiveStepSolver#answer}); part of the interval's result, never saved, and fed back into no solve.
 *
 * @param flow     what the port passed at the interval's end, kg/s
 * @param pressure the pressure at the port on the line's side of its valve, Pa: the port's own where the valve stands wide open
 * @param still    the pressure the line's next node puts there without flow, its column counted, Pa: what a line that stands shows
 * @param slope    the size of dP/dq there over the last step, Pa s/kg: infinite where the pressure does not move the flow; NaN where nothing flowed or
 *                 the factors gave no answer
 */
public record PortAnswer(double flow,double pressure,double still,double slope) {
    public PortAnswer {
        if(!(flow>=0)||!Double.isFinite(flow)||!Double.isFinite(pressure)||!Double.isFinite(still)||slope<0)
            throw new IllegalArgumentException("Invalid port answer: "+flow+" kg/s, "+pressure+" Pa, "+still+" Pa, "+slope+" Pa s/kg");
    }
    /**
     * What the line at port node {@code port} of {@code graph} shows while nothing passes: an interval at rest solves no step and tells nothing, so the
     * pressure without flow is read off the line's next node, its column counted. Null where no valve ends at the port.
     */
    @org.jetbrains.annotations.Nullable public static PortAnswer resting(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model,PassiveNetwork graph,long port) {
        var nodes=graph.reservoirs();
        for(var pipe:graph.pipes()) {
            if(!(pipe.control() instanceof FlowControl.Valve))continue;
            boolean first=nodes.get(pipe.first()).id()==port;if(!first&&nodes.get(pipe.second()).id()!=port)continue;
            int line=first?pipe.second():pipe.first();var beyond=nodes.get(line);var own=nodes.get(first?pipe.first():pipe.second());
            double column=PortStreams.columnDensity(model,beyond.state(),PortEnd.at(graph,pipe,line));
            double still=PortStreams.columnEndPressure(model,beyond,pipe.portAt(line),beyond.state(),column)+column*PassiveStepSolver.GRAVITY*(beyond.elevation()-own.elevation());
            return new PortAnswer(0,own.state().pressure(),still,Double.NaN);
        }
        return null;
    }
}
