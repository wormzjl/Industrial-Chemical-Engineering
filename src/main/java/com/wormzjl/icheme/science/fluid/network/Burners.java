package com.wormzjl.icheme.science.fluid.network;

/**
 * A fired heater's burners (batch 2026-11-09-furnace-fuel-power, FURNACE_FUEL_POWER_PLAN.md section 1): what fuel and
 * combustion air the two-coil model ({@link FiredCoil}, {@link ConvectionCoil}) burns. Pure arithmetic.
 *
 * <p>Fuel fired at Q_f (W, on its lower heating value) heats its flue gas from the combustion air at {@link #AIR} to the
 * flame ({@link ConvectionCoil#FLAME}), so the gas carries C_g = Q_f / (T_flame − T_air). The radiant coil takes it from the
 * flame to the bridgewall: Q_r = C_g (T_flame − T_bw), the same C_g the convection coil reads ({@link ConvectionCoil#flueOf}).
 * So Q_f = Q_r · {@link #FIRED_PER_RADIANT} (1.775): at the design split (70/30 on a 250 °C crude) the heater absorbs 80 % of
 * the fuel's heat and its stack leaves at about 370 °C, as API 560 heaters without an air preheater run (75 to 85 %).</p>
 *
 * <p>The combustion air is the internal forced-draft fans': 0.40 kg per MJ fired (0.34 at stoichiometry for hydrocarbon
 * fuels, 15 % excess as the flame temperature assumes), 0.34 m³/s per MW at 25 °C, over 1.5 kPa of burner registers and
 * ducts at 70 %: {@link #FAN_SHAFT_PER_FIRED} 0.72 W at the shaft per kW fired. The fans follow the firing.</p>
 */
public final class Burners {
    /** Phase-amount roundoff below which the fuel is treated as dry gas. */
    public static final double GAS_TRACE = 1e-10;

    private Burners() {}
    /** The combustion air the fans draw, K: 25 °C, as an air cooler's air. */
    public static final double AIR=298.15;
    /** Fuel fired per watt the radiant coil takes. */
    public static final double FIRED_PER_RADIANT=(ConvectionCoil.FLAME-AIR)/(ConvectionCoil.FLAME-ConvectionCoil.BRIDGEWALL);
    /** The combustion air per joule fired, kg/J: 0.40 kg per MJ. */
    public static final double AIR_PER_FIRED=.40e-6;
    /** The excess air over stoichiometry the flame and the air flow assume. */
    public static final double EXCESS_AIR=.15;
    /** The forced-draft fans' shaft power per watt fired. */
    public static final double FAN_SHAFT_PER_FIRED=AIR_PER_FIRED*(1/1.185)*1500/.70;
    /** The fuel's phase as the burners receive it (batch 2026-11-10-custom-shader-system, W5): the flue's smoke follows it. */
    public enum Fuel { GAS, LIQUID, SOLID }
    /** Molar masses of the flue gas's products, kg/mol: CO2, H2O, SO2, N2, O2. */
    private static final double CO2=.04401,H2O=.018015,SO2=.06407,N2=.028014,O2=.031999;
    /**
     * The flue gas's water, kg per kg of dry flue gas, of {@code moles} (any amounts) of fuel components of {@code formulas}
     * (atoms of C, H, N, O, S and, where given, Cl per molecule) burnt with {@link #EXCESS_AIR}: the water the hydrogen forms
     * (and a fuel's own water) over the CO2, SO2, nitrogen and excess oxygen. Hydrogen bound to chlorine leaves as hydrogen
     * chloride and burns to nothing ({@link Flare#burntHydrogen}). Methane gives 0.122; {@link #METHANE_WATER} for no fuel.
     */
    public static double waterShare(double[] moles,double[][] formulas) {
        double c=0,h=0,n=0,o=0,s=0;
        for(int k=0;k<moles.length;k++){double m=Math.max(0,moles[k]);if(m==0)continue;var f=formulas[k];c+=m*f[0];h+=m*Flare.burntHydrogen(f);n+=m*f[2];o+=m*f[3];s+=m*f[4];}
        double demand=Math.max(0,c+h/4+s-o/2),air=(1+EXCESS_AIR)*demand;
        double dry=c*CO2+s*SO2+(n/2+air*Flare.AIR_NITROGEN)*N2+(air-demand+Math.max(0,o/2-c-h/4-s))*O2;
        if(!(dry>0))return METHANE_WATER;
        return h/2*H2O/dry;
    }
    /** Methane's flue water ({@link #waterShare}), kg per kg dry: the share of a heater whose fuel is not known yet. */
    public static final double METHANE_WATER=waterShare(new double[]{1},new double[][]{{1,4,0,0,0}});
    /** The flue gas, kg/s, of {@code fuel} kg/s fired at {@code fired} W: the fuel and its combustion air ({@link #AIR_PER_FIRED}). */
    public static double flueFlow(double fuel,double fired){return Math.max(0,fuel)+AIR_PER_FIRED*Math.max(0,fired);}
    /**
     * The firebox's back pressure on the burner tips, Pa absolute: the fuel's line must deliver above it. Gas burners take 0.3
     * to 2 bar(g) at the tips; 1 bar(g).
     */
    public static final double PRESSURE=201325;
    /** The share of the fuel asked for below which the fuel counts short (LOW FUEL). */
    public static final double SHORT=.98;
    /** The fuel receiver's and its outlet's sizing margin over the rated firing ({@link #fuelBufferVolume}, {@link #fuelBufferOutlet}). */
    public static final double MARGIN=1.01;
    /** One minute of rated firing on methane from a 4 bar absolute receiver at 25 °C. */
    public static final double RESERVE_SECONDS = 60, RESERVE_FILL_PRESSURE = 400_000, RESERVE_FILL_TEMPERATURE = 298.15;
    /** The design drawdown leaves pressure head across the burner valve at full fire. */
    private static final double RESERVE_END_PRESSURE = 250_000;
    private static final double METHANE_LHV = 50_000_000, METHANE_MOLAR_MASS = .01604, METHANE_GAMMA = 1.32;
    private static final double FILL_DENSITY = RESERVE_FILL_PRESSURE * METHANE_MOLAR_MASS / (8.31446261815324 * RESERVE_FILL_TEMPERATURE);
    private static final double END_DENSITY = FILL_DENSITY * com.wormzjl.icheme.science.math.DeterministicMath.pow(
            RESERVE_END_PRESSURE / RESERVE_FILL_PRESSURE, 1 / METHANE_GAMMA);

    /** Receiver volume in m³, sized from an adiabatic methane drawdown. The island solves the actual inventory. */
    public static double fuelBufferVolume(double ratedFiring) {
        return RESERVE_SECONDS * ratedFiring * MARGIN / (METHANE_LHV * (FILL_DENSITY - END_DENSITY));
    }

    /** Short internal run sized for at most 20 m/s at the end of the nominal methane drawdown. */
    public static PipeResistance.Geometry fuelBufferOutlet(double ratedFiring) {
        double area = ratedFiring * MARGIN / (METHANE_LHV * END_DENSITY * 20);
        double bore = Math.max(.05, Math.sqrt(4 * area / Math.PI));
        return new PipeResistance.Geometry(1, bore, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
    }

    /** The fuel fired, W, behind a radiant coil taking {@code radiant} W. */
    public static double fired(double radiant){return Math.max(0,radiant)*FIRED_PER_RADIANT;}
    /** The radiant coil's most heat, W, from {@code fired} W of fuel. */
    public static double radiant(double fired){return Math.max(0,fired)/FIRED_PER_RADIANT;}
    /** The coil's limit ({@link FiredCoil#limit}) for {@code fired} W of fuel delivered to a coil of {@code duty} W: the cap of burners that do not deliver what they ask for. */
    public static double limit(double fired,double duty){return duty>0?Math.min(1,radiant(fired)/duty):0;}
    /** The fans' shaft power, W, at {@code fired} W of fuel. */
    public static double fanPower(double fired){return FAN_SHAFT_PER_FIRED*Math.max(0,fired);}
    /**
     * The fuel's heat, W per kg/s, of a stream of {@code moles} (any amounts) of components of {@code molarMasses} (kg/mol)
     * and {@code heatingValues} (J/mol): 0 for a stream that gives none.
     */
    public static double perKilogram(double[] moles,double[] molarMasses,double[] heatingValues) {
        double heat=0,mass=0;
        for(int c=0;c<moles.length;c++){double n=Math.max(0,moles[c]);heat+=n*heatingValues[c];mass+=n*molarMasses[c];}
        return mass>0?heat/mass:0;
    }
}
