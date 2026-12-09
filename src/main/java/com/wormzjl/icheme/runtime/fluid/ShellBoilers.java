package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ShellBoilerDesign;
import com.wormzjl.icheme.science.fluid.network.BoilerLaws;

/**
 * A shell boiler's boiler facts (steam generation batch, plan section 3.6, 8a WP4): its drum a boiler unit off every island
 * ({@link BoilerCut}, {@link BoilerOperation}), heated by its shape's heater.
 */
public final class ShellBoilers {
    private ShellBoilers(){}

    /** The engine's heater for a shape's boiler heater: the grate SOLID, the burner FUEL, the elements ELECTRIC. */
    public static FluidDeviceSpec.Heater heater(EquipmentShape.BoilerHeater heater) {
        return switch(heater){case SOLID->FluidDeviceSpec.Heater.SOLID;case FUEL->FluidDeviceSpec.Heater.FUEL;case ELECTRIC->FluidDeviceSpec.Heater.ELECTRIC;};
    }
    /**
     * The boiler facts a new shell boiler of {@code shape} registers with: its heated area and rating
     * ({@link ShellBoilerDesign#area}, {@link ShellBoilerDesign#rating}), its heater, the kettle's default delivery pressure and
     * drum set (10 bar, 10.2 bar), the default blowdown target, its burners or heater on.
     */
    public static FluidDeviceSpec.Boiler boiler(EquipmentShape shape) {
        double d=shape.diameter(),l=shape.tangentLength();
        return new FluidDeviceSpec.Boiler(ShellBoilerDesign.area(d,l),ShellBoilerDesign.rating(d,l),heater(shape.boilerHeater()),KettleHeat.DEFAULT_DELIVERY,KettleHeat.DEFAULT_SET,BoilerLaws.TDS_DEFAULT,true);
    }
    /**
     * The boiler facts of a refreshed shell boiler of {@code shape}: {@code held}'s set points kept (delivery, drum set, blowdown
     * target, the on/off switch), its area, rating and heater the drawing's; {@link #boiler(EquipmentShape)} where it held none.
     */
    public static FluidDeviceSpec.Boiler boiler(FluidDeviceSpec.Boiler held,EquipmentShape shape) {
        var drawn=boiler(shape);
        if(held==null)return drawn;
        return new FluidDeviceSpec.Boiler(drawn.area(),drawn.rating(),drawn.heater(),held.delivery(),held.set(),held.tds(),held.on());
    }
}
