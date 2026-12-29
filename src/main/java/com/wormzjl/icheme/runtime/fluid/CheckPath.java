package com.wormzjl.icheme.runtime.fluid;

/**
 * What the check valves between a loop's sensor and its output have under way (batch 2026-12-25-amine-absorption, {@code CHECK_VALVE_CUT_PLAN.md}
 * section 15). The two stand in networks that check valves alone join, each solved in its own steps, so what a loop reads of one is true of the
 * other only once the valves have carried it over. All three numbers are 0, or stand still, on a line at rest.
 *
 * @param row     how many check valves stand one after another between the two
 * @param down    whether the output's network is downstream of the sensor's
 * @param carried what the valves pass on the sensor's side less what they pass on the output's, kg/s
 * @param step    the pressure before the valves less the one behind them, Pa, each as its own line shows it
 * @param stock   what stands in the valves at the reading's tick, kg; NaN while a line of theirs has not come to that tick or is past it
 */
public record CheckPath(int row, boolean down, double carried, double step, double stock) {
}
