package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;

/** A cooling tower's makeup and blowdown ports (steam generation batch, WP7, mechanism M2). */
public final class TowerCut {
    /** Whether {@code r} is a cooling tower: a vessel with tower facts. */
    public static boolean tower(WorldTopologyLedger.Registration r){return r!=null&&r.device().kind()==TopologyCompiler.Kind.RESERVOIR&&r.spec().tower()!=null;}
}
