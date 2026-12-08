package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.BoilerLaws;

/**
 * A kettle in steam service (steam generation batch, plan section 3.4, 8a WP5): its shell is a boiler unit
 * ({@link BoilerCut}, {@link BoilerOperation}) whose heat source is its tubes' process stream.
 */
public final class KettleHeat {
    /** A new kettle's delivery pressure, Pa absolute (the plan's reference header, 10 bar), and its drum set, 0.2 bar above it. */
    public static final double DEFAULT_DELIVERY=10e5,DEFAULT_SET=DEFAULT_DELIVERY+BoilerLaws.SET_GAP;

    private KettleHeat(){}

    /**
     * The boiler facts a kettle in steam service registers its shell with: its tubes' outside surface {@code area} (m²,
     * {@code UnitRatings.tubeSurface}), no rating (its duty is its process stream's), heater {@code PROCESS}, the default
     * delivery pressure and drum set, the default blowdown target and no firing limit.
     */
    public static FluidDeviceSpec.Boiler boiler(double area) {
        return new FluidDeviceSpec.Boiler(area,0,FluidDeviceSpec.Heater.PROCESS,DEFAULT_DELIVERY,DEFAULT_SET,BoilerLaws.TDS_DEFAULT,1);
    }
    /**
     * The boiler facts of a refreshed kettle in steam service on {@code area}: {@code held}'s set points kept, its area the
     * drawing's; {@link #boiler} where it held none.
     */
    public static FluidDeviceSpec.Boiler boiler(FluidDeviceSpec.Boiler held,double area) {
        if(held==null||held.heater()!=FluidDeviceSpec.Heater.PROCESS)return boiler(area);
        return held.area()==area?held:new FluidDeviceSpec.Boiler(area,held.rating(),held.heater(),held.delivery(),held.set(),held.tds(),held.limit());
    }
}
