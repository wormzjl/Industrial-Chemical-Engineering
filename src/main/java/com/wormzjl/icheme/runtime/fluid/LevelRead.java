package com.wormzjl.icheme.runtime.fluid;

/** A vessel's contents and geometry as its device view shows them, for a level loop. */
public record LevelRead(FluidView.State state, com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry) {}
