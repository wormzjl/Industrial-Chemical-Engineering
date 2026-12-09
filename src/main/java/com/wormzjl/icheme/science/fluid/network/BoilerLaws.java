package com.wormzjl.icheme.science.fluid.network;

/**
 * A boiler unit's laws (steam generation batch, plan section 3.3 "Laws", "Scale and its effects"; WP3 step 5): dead-beat on the
 * unit's own contents, no PID, arithmetic only. The level's and the blowdown's decisions are the inventory law's
 * ({@code InventoryControl.target}, which the unit's cycle calls); this class holds their bounds and conversions, the steam
 * release, the firing, the scale and the wall's temperatures, with the constants of the plan ([cand] marks a candidate value).
 */
public final class BoilerLaws {
    private BoilerLaws(){}
    /**
     * The feedwater temperature the capacity is stated on, K: 105 °C, where saturated water holds 440 kJ/kg on the steam
     * tables' datum. The model's own liquid enthalpy there is the capacity's reference ({@link #capacity}): the network's
     * datum is not the steam tables'.
     */
    public static final double FEED_TEMPERATURE=378.15;
    /** The feed's bound, times the capacity [cand]: an empty 5 t/h drum would ask 150 kg/s without it. */
    public static final double FEED_BOUND=2;
    /** The blowdown's most, times the capacity [cand]. */
    public static final double BLOWDOWN_BOUND=.1;
    /** The default blowdown target and the range a player sets, kg of dissolved salts per kg of liquid water. */
    public static final double TDS_DEFAULT=3000e-6,TDS_MIN=500e-6,TDS_MAX=5000e-6;
    /** {@code P_high} over the stored drum set [cand; the safety valve's default factor]. */
    public static final double HIGH_FACTOR=1.1;
    /** The least gap between the drum's set and the delivery pressure, Pa. */
    public static final double SET_GAP=.2e5;
    /**
     * A drum without internals: its level a share of its height (0.69 of a lying 2:1 drum's volume), its low-low trip a share of
     * the level's volume [cand]. Every drum that has internals sets both over them instead ({@link #level}, {@link #lowLow}).
     */
    static final double PLAIN_LEVEL=.65,PLAIN_LOW_LOW=.5;
    /**
     * The normal level and the low-low trip over the internals' top, shares of the shell's diameter (batch 2026-12-09-boiler-revision,
     * plan 2.1): the lowest water stands 50 to 100 mm over the highest heating surface (36 to 114 mm at 0.03 D on 1.2 to 3.8 m
     * shells); the normal level 0.08 D over it (a kettle's weir 13 cm over its top tubes on a 1.6 m shell; sources 5 to 15 cm).
     */
    public static final double LEVEL_OVER=.08,LOW_LOW_OVER=.03;
    /**
     * The drum's normal level as a volume, m³: 0.08 D over its internals' top ({@link #LEVEL_OVER}); without internals 0.65 of
     * its height ({@link #PLAIN_LEVEL}). A shell boiler stands at 0.83 D, a steam kettle at 0.755 Ds.
     */
    public static double level(VesselGeometry geometry) {
        return geometry.internals()?geometry.volumeAt(Math.min(geometry.height(),geometry.internalsHigh()+LEVEL_OVER*geometry.diameter()))
                :geometry.volumeAt(PLAIN_LEVEL*geometry.height());
    }
    /**
     * The low-low trip's volume, m³: below it the firing and the blowdown stop (BOIL_DRY). 0.03 D over the internals' top
     * ({@link #LOW_LOW_OVER}); without internals half the level's volume ({@link #PLAIN_LOW_LOW}).
     */
    public static double lowLow(VesselGeometry geometry) {
        return geometry.internals()?geometry.volumeAt(Math.min(geometry.height(),geometry.internalsHigh()+LOW_LOW_OVER*geometry.diameter()))
                :PLAIN_LOW_LOW*level(geometry);
    }
    /** The level-low alarm's volume, m³ [cand]: halfway between the level's and the low-low's volumes. */
    public static double levelLow(VesselGeometry geometry){return (level(geometry)+lowLow(geometry))/2;}
    /** HIGH_TDS stands above the target times this, with the blowdown at its most. */
    public static final double HIGH_TDS_FACTOR=1.1;
    /** The share of hardness the released steam leaves behind that lands on the wall (Q3) [cand]. */
    public static final double KAPPA=.015;
    /** The scale's density, kg/m³, and conductivity, W/mK (Q3). */
    public static final double SCALE_DENSITY=2000,SCALE_CONDUCTIVITY=1;
    /** The scale's resistance moves in whole steps of this, m²K/W, and stops at the cap. */
    public static final double RESISTANCE_STEP=5e-5,RESISTANCE_CAP=com.wormzjl.icheme.science.integrity.FoulingLaw.CAP;
    /** The boiling film's coefficient, W/m²K [cand]. */
    public static final double BOILING_FILM=5000;
    /** The peak heat flux, W/m², of a furnace tube and of an electric element [cand]. */
    public static final double TUBE_FLUX=200e3,ELEMENT_FLUX=100e3;
    /** A furnace tube's wall, m, and conductivity, W/mK (carbon steel) [cand]; an element's sheath [cand]. */
    public static final double TUBE_WALL=.015,TUBE_CONDUCTIVITY=45,SHEATH_WALL=.001,SHEATH_CONDUCTIVITY=15;
    /** A fired drum's rating per m² where it states none, and a stream-heated drum's while its source gives no duty, W/m² [cand]. */
    public static final double KETTLE_FLUX=40e3;

    /** {@code P_high}: 1.1 times the stored drum set, Pa. */
    public static double high(double storedSet){return HIGH_FACTOR*storedSet;}
    /**
     * The capacity {@code S_cap}, kg/s: the rating times the firing limit over {@code h_g − h_f}, {@code steamEnthalpy} the
     * stated steam's and {@code feedEnthalpy} the reference liquid's (J/kg, one datum). A fired or electric drum's reference is
     * the saturated liquid at {@link #FEED_TEMPERATURE} (2338 kJ/kg at 10 bar on the steam tables); a drum a stream heats
     * (its rating the duty it took) states it on the saturated liquid at its set, the latent heat (2015 kJ/kg at 10 bar), so
     * the cap holds what any feed below saturation raises. 0 for no rating.
     */
    public static double capacity(double rating,double limit,double steamEnthalpy,double feedEnthalpy) {
        double dh=steamEnthalpy-feedEnthalpy;
        return rating>0&&limit>0&&dh>0?rating*Math.min(1,limit)/dh:0;
    }
    /**
     * The steam release of one cycle, kg: the lesser of what tops the steam account ({@code account} kg) up to
     * {@code 2 C S_cap} and the steam whose release at {@code enthalpy} takes the drum ({@code water} kg, {@code energy} J,
     * {@code volume} m³) down to {@code floor} Pa. Nothing below the floor.
     */
    public static double release(BoilerTable table,double water,double energy,double volume,double floor,double enthalpy,double account,double cycle,double capacity) {
        double room=Math.max(0,2*cycle*capacity-account);
        if(!(room>0))return 0;
        return Math.min(room,table.releaseTo(water,energy,volume,floor,enthalpy));
    }
    /**
     * A safety valve's capacity over the drum's rated steam (batch 2026-12-09-boiler-revision, plan 2.2) [cand]: EN 12953-8
     * sizes a shell boiler's valves to discharge its full output; 1.1 of it at the rating with no firing limit.
     */
    public static final double RELIEF_CAPACITY=1.1;
    /**
     * A safety valve's lift over one cycle, kg (plan 2.2): where the drum ({@code water} kg, {@code energy} J, {@code volume} m³)
     * stands over the valve's set {@code set} Pa, the steam whose release at {@code enthalpy} takes it down to the set, at most
     * the valve's capacity over the cycle ({@link #RELIEF_CAPACITY} times {@code rated}, the drum's rated steam in kg/s, times
     * {@code cycle} s), and at most what tops the RELIEF account ({@code account} kg; 0 where the valve vents to the air) up to
     * two cycles of that capacity: a discharge pipe that takes less holds the valve back, as a steam header holds the release.
     */
    public static double relief(BoilerTable table,double water,double energy,double volume,double set,double enthalpy,double account,double cycle,double rated) {
        double most=RELIEF_CAPACITY*rated*cycle,room=Math.min(most,Math.max(0,2*most-account));
        if(!(room>0)||!(set>0))return 0;
        return Math.min(room,table.releaseTo(water,energy,volume,set,enthalpy));
    }
    /**
     * The firing, W: {@code clamp(out − in + (U* − U)/τ, 0, most)}; {@code out} and {@code in} the last cycle's credits' and
     * takes' enthalpy over the cycle (W), each above the drum's marginal energy at its set ({@link BoilerTable#marginalEnergy}:
     * the balance then holds on any datum, and with no feed a drum fires {@code S h_fg}), {@code target} U* the drum's energy
     * at its water and its set, {@code energy} U, τ two cycles ({@code tau} s).
     */
    public static double firing(double out,double in,double target,double energy,double tau,double most) {
        double q=out-in+(target-energy)/tau;
        return Double.isFinite(q)?Math.max(0,Math.min(most,q)):0;
    }
    /** The feed rate, kg/s, of a volume decision ({@code InventoryControl.target}, m³/s) on liquid of {@code density} kg/m³: at most {@code 2 S_cap}. */
    public static double feed(double decision,double density,double capacity) {
        double kg=decision*density;
        return Double.isFinite(kg)?Math.max(0,Math.min(FEED_BOUND*capacity,kg)):0;
    }
    /**
     * The blowdown rate, kg/s: the dissolved salts' flow decision ({@code InventoryControl.target} on the salts held, kg/s)
     * over their concentration {@code c} (kg per kg of liquid water), from 0 to {@code B_max}.
     */
    public static double blowdown(double tagFlow,double concentration,double capacity){return blowdownAtMost(tagFlow,concentration,BLOWDOWN_BOUND*capacity);}
    /** {@link #blowdown} with its most {@code most} kg/s stated (a cooling tower's, {@link TowerLaws#mostBlowdown}; steam generation batch, WP7). */
    public static double blowdownAtMost(double tagFlow,double concentration,double most) {
        if(!(tagFlow>0)||!(concentration>0))return 0;
        double b=tagFlow/concentration;
        return Double.isFinite(b)?Math.min(most,b):most;
    }
    /**
     * The scale of one cycle's release, kg: κ of the hardness the released steam leaves behind, {@code steam} kg at the drum
     * water's hardness {@code hardness}/{@code water} (kg per kg), at most the hardness the drum holds.
     */
    public static double scale(double steam,double hardness,double water) {
        if(!(steam>0)||!(hardness>0)||!(water>0))return 0;
        return Math.min(hardness,KAPPA*steam*hardness/water);
    }
    /** The scale's resistance, m²K/W: its load over {@code ρ_s k_s}, in whole steps of {@link #RESISTANCE_STEP}, at most the cap. */
    public static double resistance(double scale,double area) {
        if(!(scale>0)||!(area>0))return 0;
        double r=scale/area/(SCALE_DENSITY*SCALE_CONDUCTIVITY);
        return Math.min(RESISTANCE_CAP,Math.floor(r/RESISTANCE_STEP)*RESISTANCE_STEP);
    }
    /** The mid-wall metal temperature, K (S6): {@code T_sat + q'' (1/h_boil + R + t/(2 k_w))}. */
    public static double midWall(double saturation,double flux,double resistance,double wall,double conductivity) {
        return saturation+flux*(1/BOILING_FILM+resistance+wall/(2*conductivity));
    }
}
