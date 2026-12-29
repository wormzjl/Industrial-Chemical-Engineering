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
}
