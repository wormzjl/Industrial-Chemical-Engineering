package com.wormzjl.icheme.science.fluid.state;

/**
 * A node's split in the fields a vessel's facts carry since before W3b, whose meaning never changes (facts schema 22
 * appends the two liquid slots beside them; the checkpoint carries the three slots since state format 48): the compounds of both liquids, the compounds of the vapour, the water of the liquids and of
 * the vapour, and the vapour's compound partial pressure {@code P (1 - y_w)} (the meaning that field had). The facts still
 * carry these fields beside the slots (a fact field stays in its record); the reader states a vessel from its slots and
 * compares these fields only.
 */
public record LegacySplit(double[] liquid,double[] vapor,double waterLiquid,double waterVapor,double hydrocarbonPressure) {}
