package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.fluid.network.AirCooled;
import com.wormzjl.icheme.science.fluid.network.ConvectionCoil;
import com.wormzjl.icheme.science.fluid.network.FiredCoil;
import com.wormzjl.icheme.science.fluid.network.HeatControl;
import com.wormzjl.icheme.science.fluid.network.HeatCurve;
import com.wormzjl.icheme.science.fluid.network.HeatLaw;
import com.wormzjl.icheme.science.fluid.network.HeatSide;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * The heat-exchanging sides of a unit (batch 2026-10-27-heat-exchanger-design, plan sections 4, 5.1 and 10): each a
 * passage between its inlet and outlet nozzles, registered as one fluid device of its own. An exchanger has a tube and a
 * shell side, an air cooler its process side, a fired heater its two coils (W6), a kettle its tubes (W7). A kettle's shell is
 * no passage: it registers as a vessel after the sides ({@link #pool}), its pool the tubes' other side.
 */
public final class HeatSides {
    private HeatSides() {}
    public enum Unit { EXCHANGER, KETTLE, AIR_COOLER, FIRED_HEATER,
        /** A batch still (batch 2026-11-09-batch-distiller, W3): its fired pot and its condenser's water side. */
        STILL,
        /** A gas turbine's steam coil in its exhaust (batch 2026-11-10-prime-movers): one side, its gas the turbine's. */
        PRIME_MOVER }
    /** A unit's registrations: its passages, and a fired heater's {@code BURNER}s, the void behind its FUEL nozzle (batch 2026-11-09-furnace-fuel-power). */
    public enum Side { TUBE, SHELL, PROCESS, CONVECTION, RADIANT, BURNER,
        /** A batch still's pot, a vessel heated from below, and its condenser's water passage (batch 2026-11-09-batch-distiller, W3). */
        POT, WATER,
        /** A gas turbine's steam coil (batch 2026-11-10-prime-movers): water in, steam out against its exhaust. */
        EXHAUST }
    /**
     * One side: its nozzles of role {@code inlet} and {@code outlet}, its heat-transfer surface (m²) and its passage.
     */
    public record Definition(Side side,EquipmentShape.Role inlet,EquipmentShape.Role outlet,double area,PipeResistance.Geometry passage) {}
    /** Drawn tubing's roughness, m: an exchanger's tubes and the passages between them. */
    public static final double TUBE_ROUGHNESS=1.5e-6;
    /** The air an air cooler's fans blow through its bundle, K: a constant 25 °C (owner Q11), no weather, biome or altitude. */
    public static final double AIR_TEMPERATURE=298.15;
    /**
     * The lowest outlet an air cooler is practical to, K: the air plus a 15 K approach, 40 °C (batch 2026-11-02-process-simulator,
     * {@code COOLER_MODEL_PLAN.md} sections 1 and 6; the sizing stage's {@code AIR_COOLER_OUTLET} row). An air-then-water
     * condenser hands the overhead from air to water here, and the simulator proposes a cooler's type by it.
     */
    public static final double AIR_SPLIT_TEMPERATURE=AIR_TEMPERATURE+15;
    /**
     * Tower water as it comes to a cooler, K: 25 °C, what the world's cooling tower is calibrated to give back from 35 °C water on
     * 25 °C air at 50 % humidity (batch 2026-11-02-process-simulator, {@code COOLER_MODEL_PLAN.md} section 1). The simulator gives
     * it to every free cooling side; no cooler takes a stream below its coolant's inlet.
     */
    public static final double TOWER_WATER_TEMPERATURE=298.15;
    /**
     * Cooling water's rise across a cooler, K, and the least difference it keeps below the process side's cold end (batch
     * 2026-11-02-process-simulator, {@code COOLER_MODEL_PLAN.md} sections 3 and 8): a 10 K range, a 5 K approach.
     */
    public static final double WATER_RANGE=10,WATER_APPROACH=5;
    /**
     * A kettle in steam service on a column's pumparound (steam generation batch, plan section 3.5, WP6): the design approach the
     * simulator sizes it on, K, the least its return stands over its drum's T_sat. An HVGO pumparound returning at 220 °C is
     * sized for 10 bar steam (40 K) but not 17 bar (16 K). A design margin: the world's kettle cools the pumparound down to T_sat
     * plus {@link #WATER_APPROACH} and takes what that gives, so a 17 bar kettle on it still raises steam, less of it.
     */
    public static final double KETTLE_APPROACH=20;
    /**
     * Where cooling water that comes in at {@code inlet} leaves a regulated side whose process cold end stands at {@code coldEnd},
     * K: its full range, but {@link #WATER_APPROACH} under the cold end ({@code COOLER_MODEL_PLAN.md} section 8). At or under the
     * inlet, the water cannot hold that cold end at any flow.
     */
    public static double coolingWaterOutlet(double inlet,double coldEnd){
        return Math.min(inlet+WATER_RANGE,coldEnd-WATER_APPROACH);
    }
    /**
     * Where an air-then-water condenser's air hands the overhead to its water trim, K: the split, but never below the
     * receiver (the trim then has no duty) nor above the top vapour (the air then has none).
     */
    public static double airSplit(double topVapour,double receiver){
        return Math.min(topVapour,Math.max(receiver,AIR_SPLIT_TEMPERATURE));
    }
    /**
     * An air cooler per m² of bundle face (plan section 4): 5 m² of bare tube (four rows of 1" finned tubes), 50 m² of
     * finned surface (fin ratio 10) under a 100 W/m²K gas film, and at full fans air at 3 m/s, whose heat capacity rate is
     * 3.5 kW/K and which 1 kW of fan power drives (3 m³/s through 200 Pa at 60 %).
     */
    static final double BARE_PER_FACE=5,FINNED_PER_FACE=50,AIR_FILM=100,AIR_CAPACITY=3500,FAN_POWER=1000;
    /** An air cooler's tubes, m: 1" outside, 2.1 mm wall (BWG 14). */
    static final double AIR_COOLER_TUBE=.0254,AIR_COOLER_BORE=.0212;
    /** Natural draught through a bay whose fans stand still: the air's capacity and film of full fans times this. */
    static final double NATURAL_DRAUGHT=.25;
    /** An air cooler's air per m² of bundle face, as its process side's law reads it ({@link AirCooled}). */
    public static final AirCooled.Air AIR=new AirCooled.Air(AIR_TEMPERATURE,BARE_PER_FACE,AIR_FILM*FINNED_PER_FACE,AIR_CAPACITY,NATURAL_DRAUGHT);
    /**
     * A fired heater's convection coil's mean flux, kW/m² of bare tube (API 560 practice: 10 to 20 for finned and shock
     * tubes), against the radiant coil's {@link UnitRatings#RADIANT_FLUX}: the coils take 30 % and 70 % of the duty
     * ({@link UnitRatings#RADIANT_SHARE}).
     */
    static final double CONVECTION_FLUX=15;
    /**
     * A convection coil's overall coefficient against the flue gas, W/m²K of bare tube ({@link ConvectionCoil}): it gives the
     * coils' 70/30 design split at a 250 °C crude inlet (about 15 kW/m² over a 270 K mean difference, as studded and
     * finned convection tubes run; the owner's test of 2026-10-28, OWNER_TEST_REVIEW.md section 1).
     */
    static final double CONVECTION_U=54.9;
    /** A fired heater's coil tubes, m: 6" schedule 80, the tubes {@link UnitRatings#heaterDuty} counts. */
    static final double HEATER_TUBE=.168,HEATER_BORE=.146;
    /** A coil's duty per parallel pass, MW (about 2 m/s of oil per pass), its straight tube between return bends, m, and a bend's velocity heads. */
    static final double PASS_DUTY=8,HEATER_STRAIGHT=10,RETURN_BEND=.5;

    /** The unit a shape kind's sides belong to, or null for a kind without heat sides. */
    public static @Nullable Unit unit(EquipmentShape.Kind kind) {
        return switch(kind){case EXCHANGER->Unit.EXCHANGER;case KETTLE->Unit.KETTLE;case AIR_COOLER->Unit.AIR_COOLER;case VERTICAL_HEATER,CABIN_HEATER->Unit.FIRED_HEATER;default->null;};
    }
    /**
     * Whether {@code kind}'s unit also registers a vessel, after its sides (W7, plan section 8): a kettle's shell, a reservoir
     * whose FEED, VAPOUR_OUTLET and LIQUID_OUTLET nozzles are its ports, as a drum's are, and whose pool is its tubes' other side.
     */
    public static boolean pool(EquipmentShape.Kind kind){return kind==EquipmentShape.Kind.KETTLE;}
    /**
     * Whether {@code kind}'s unit also registers its burners, after its sides (batch 2026-11-09-furnace-fuel-power): a fired
     * heater's firebox, a void behind its FUEL nozzle whose fuel valve its radiant coil's demand sets ({@link #BURNER_ROLE}).
     */
    public static boolean burners(EquipmentShape.Kind kind){return unit(kind)==Unit.FIRED_HEATER;}
    /** The nozzle a fired heater's fuel comes in by. */
    public static final EquipmentShape.Role BURNER_ROLE=EquipmentShape.Role.FUEL;
    /**
     * A kettle's bundle across, m, in its shell of diameter {@code shell} (W7): the drawn bundle, 1/1.6 of it
     * ({@link UnitRatings#kettleShell}, within the shell's rounding to 0.25 m), on the shell's bottom (TEMA K, batch
     * 2026-12-09-boiler-revision D2): its lowest tubes {@link #kettleBundleBottom} over the bottom, where the pool's level
     * starts to wet it ({@link com.wormzjl.icheme.science.fluid.network.Pool#wetted}).
     */
    public static double kettleBundle(double shell){return shell/1.6;}
    /** A kettle's lowest tubes over its shell's bottom, m: {@link KettleDesign#BUNDLE_CLEARANCE} of the shell's diameter, as drawn (D2). */
    public static double kettleBundleBottom(double shell){return KettleDesign.BUNDLE_CLEARANCE*shell;}
    /**
     * The share of a steam kettle's drum its tubes take inside the bundle's band (D3, plan 2.1): the tubes fill 0.58 of the
     * bundle's circle (triangular pitch 1.25), 0.227 of the shell's section, over the band's 0.70 of it.
     */
    public static final double KETTLE_TUBE_SHARE=.324;
    /** The liquid a kettle's {@code shell} holds in reboiler service, m³: its pool to the top of the bundle, where the weir stands, less the tubes' share of the bundle's band. */
    public static double kettlePool(com.wormzjl.icheme.science.fluid.network.VesselGeometry shell) {
        double low=kettleBundleBottom(shell.diameter()),high=low+kettleBundle(shell.diameter());
        double under=shell.volumeAt(low);
        return under+(1-KETTLE_TUBE_SHARE)*(shell.volumeAt(high)-under);
    }
    /**
     * A steam kettle's drum (D3): its shell ({@link #kettleShell}) with its bundle's band inside, from its lowest tubes to its
     * highest ({@link #kettleBundleBottom} plus {@link #kettleBundle}), the tubes taking {@link #KETTLE_TUBE_SHARE} of the
     * drum there. Its top tubes stand at 0.675 Ds; its level and its low-low over them are {@link com.wormzjl.icheme.science.fluid.network.BoilerLaws#level}'s.
     */
    public static com.wormzjl.icheme.science.fluid.network.VesselGeometry kettleDrum(double bundle,double tubes) {
        var shell=kettleShell(bundle,tubes);double ds=shell.diameter(),low=kettleBundleBottom(ds);
        return shell.withInternals(low,low+kettleBundle(ds),KETTLE_TUBE_SHARE);
    }
    /**
     * A kettle's shell as a vessel (W7), in reboiler service (its pool keeps its volume without internals): a lying drum of the kettle's diameter ({@link UnitRatings#kettleShell}, 1.6 bundles)
     * over the drawn shell's cylinder, 0.9 L + 0.3 m ({@link KettleDesign#build}), with two heads' volume for its back head
     * and front cone.
     */
    public static com.wormzjl.icheme.science.fluid.network.VesselGeometry kettleShell(double bundle,double tubes) {
        return com.wormzjl.icheme.science.fluid.network.VesselGeometry.round(com.wormzjl.icheme.science.fluid.network.VesselGeometry.Form.HORIZONTAL_DRUM,UnitRatings.kettleShell(bundle),.9*tubes+.3,0,0);
    }
    /** {@code shape}'s sides in registration order (the first one's node is the structure's fluid cell); none for other kinds. */
    public static List<Definition> of(EquipmentShape shape) {
        var unit=unit(shape.kind());if(unit==null)return List.of();
        double d=shape.diameter(),l=shape.tangentLength();
        return switch(unit) {
            case EXCHANGER->{double area=UnitRatings.tubeSurface(d,l);
                yield List.of(new Definition(Side.TUBE,EquipmentShape.Role.TUBE_INLET,EquipmentShape.Role.TUBE_OUTLET,area,shape.exchangerType().tubePassage(d,l)),
                        new Definition(Side.SHELL,EquipmentShape.Role.SHELL_INLET,EquipmentShape.Role.SHELL_OUTLET,area,shape.exchangerType().shellPassage(d,l)));}
            // A kettle's bundle (TEMA AKT): two tube passes as an exchanger's; its shell is a vessel ({@link #pool}).
            case KETTLE->List.of(new Definition(Side.TUBE,EquipmentShape.Role.TUBE_INLET,EquipmentShape.Role.TUBE_OUTLET,UnitRatings.tubeSurface(d,l),tubePassage(d,l)));
            case AIR_COOLER->List.of(new Definition(Side.PROCESS,EquipmentShape.Role.PROCESS_INLET,EquipmentShape.Role.PROCESS_OUTLET,
                    airCoolerSurface(d,l,shape.bank()),airCoolerPassage(d,l,shape.bank())));
            case FIRED_HEATER->{double duty=UnitRatings.heaterDuty(shape.kind(),d,l);
                double convection=coilArea(Side.CONVECTION,duty),radiant=coilArea(Side.RADIANT,duty);
                yield List.of(new Definition(Side.CONVECTION,EquipmentShape.Role.CONVECTION_INLET,EquipmentShape.Role.CONVECTION_OUTLET,convection,heaterPassage(convection,duty)),
                        new Definition(Side.RADIANT,EquipmentShape.Role.RADIANT_INLET,EquipmentShape.Role.RADIANT_OUTLET,radiant,heaterPassage(radiant,duty)));}
            default->List.of();
        };
    }
    /** An air cooler bank's bare tube surface, m², bays {@code width} by {@code length} m. */
    public static double airCoolerSurface(double width,double length,ProcessUnit.Bank bank){return BARE_PER_FACE*bank.bays()*UnitRatings.bundleFace(width,length);}
    /** A fired heater coil's bare tube, m², for the heater's duty {@code duty} (MW): its share of the duty at its mean flux. */
    static double coilArea(Side coil,double duty) {
        return coil==Side.RADIANT?UnitRatings.RADIANT_SHARE*duty*1000/UnitRatings.RADIANT_FLUX:(1-UnitRatings.RADIANT_SHARE)*duty*1000/CONVECTION_FLUX;
    }
    /** A coil's most heat, W, over its bare tube {@code area} (m²) at its mean flux, with the burners at {@code burners} of full firing. */
    public static double coilDuty(Side coil,double area,double burners) {
        return burners*area*1000*(coil==Side.RADIANT?UnitRatings.RADIANT_FLUX:CONVECTION_FLUX);
    }
    /**
     * A fired heater coil's passage, over bare tube {@code area} m² of a heater of duty {@code duty} MW: 6" tubes in
     * parallel passes of {@link #PASS_DUTY} each, a return bend every {@link #HEATER_STRAIGHT} m of a pass. A 10 MW
     * heater's radiant coil, one pass of 380 m, loses about 1 bar of oil at 2 m/s.
     */
    public static PipeResistance.Geometry heaterPassage(double area,double duty) {
        int passes=channels(duty/PASS_DUTY);double length=area/(Math.PI*HEATER_TUBE)/passes;
        return new PipeResistance.Geometry(length,HEATER_BORE,PipeResistance.DEFAULT_ROUGHNESS_METRES,RETURN_BEND*Math.floor(length/HEATER_STRAIGHT),passes);
    }
    /**
     * An exchanger's tube side, shell {@code shell} and tubes {@code tubes} m: 630 D² tubes per pass of 14.8 mm bore (the
     * tube surface 75 D² L on 19.05 mm tubes, two passes), the two passes' length, and 4 velocity heads per pass for
     * entry, return and exit. The plan's example (1 m, 6 m) loses 3.8 kPa at 50 kg/s of water, 33 kPa at 1.5 m/s.
     */
    public static PipeResistance.Geometry tubePassage(double shell,double tubes) {
        return new PipeResistance.Geometry(2*tubes,.0148,TUBE_ROUGHNESS,8,channels(630*shell*shell));
    }
    /**
     * An exchanger's shell side: an equivalent passage of 18 mm hydraulic diameter and 0.1 D² crossflow area, 2.5 L long,
     * with a pipe's friction. Its drop equals Kern's with baffles about 0.93 D apart, so this prices a wide-baffle shell;
     * Kern at 0.4 D gives 10 times it (batch 2026-11-02-process-simulator, D18).
     */
    public static PipeResistance.Geometry shellPassage(double shell,double tubes) {
        return new PipeResistance.Geometry(2.5*tubes,.018,TUBE_ROUGHNESS,0,channels(.1*shell*shell/(Math.PI*.018*.018/4)));
    }
    /**
     * An air cooler bank's process side, bays {@code width} by {@code length} m: each bay's tubes in one pass (as many as
     * carry its 5 m² of bare tube per m² of face, over its finned width, {@code UnitRatings.finWidth}), the trains in parallel, the bays of a train in series, 1.5 velocity
     * heads per bay for its headers.
     */
    public static PipeResistance.Geometry airCoolerPassage(double width,double length,ProcessUnit.Bank bank) {
        double tubes=BARE_PER_FACE*com.wormzjl.icheme.science.equipment.design.UnitRatings.finWidth(width)/(Math.PI*AIR_COOLER_TUBE);
        return new PipeResistance.Geometry(bank.series()*length,AIR_COOLER_BORE,TUBE_ROUGHNESS,1.5*bank.series(),channels(bank.parallel()*Math.round(tubes)));
    }
    private static int channels(double count){return (int)Math.max(1,Math.round(count));}

    /** An exchanger's wall cells in counterflow (plan section 5.1: within 0.9 % of exact counterflow up to NTU 5 at Cr 0.5). */
    public static final int EXCHANGER_CELLS=8;
    /** {@link #heatSide(Unit,Side,double,double,double,long,HeatControl)} of a side without a partner or controller. */
    public static @Nullable HeatLaw heatSide(Unit unit,Side side,double area,double share,double target){return heatSide(unit,side,area,share,target,0,null);}
    /**
     * The heat law a side moves heat through, or null where it has none (an exchanger side without a partner, a kettle's
     * shell, whose pool rides on its vessel), with its actuator at {@code share}, its set point {@code target} (K) and its
     * built-in {@code control} (W4, plan section 6; null for none), which sets an exchanger side's bypass and an air cooler's
     * fans:
     * <ul><li>an exchanger's side over its tube surface {@code area} (m²) in {@link #EXCHANGER_CELLS} cells, with the films
     * per phase of plan section 4 and its bypass at {@code share}, against the wall its other side's stream makes:
     * {@code partner} is that side's connection id, and each slice plans the wall from it (plan section 5.2; the cells' 25 °C
     * here is never moved against); a kettle's tubes the same against the wall their pool makes (W7);</li>
     * <li>an air cooler's process side against air at {@link #AIR_TEMPERATURE} over its bare tube surface {@code area}
     * (m²), with its fans at {@code share} of full speed and its louvers open ({@link #AIR}); a controller works both;</li>
     * <li>a fired heater's radiant coil towards the set point {@code target}, at most its {@link #coilDuty} with the burners
     * at {@code share}; its convection coil against the flue gas the radiant coil's heat leaves ({@link ConvectionCoil}, over
     * {@link #CONVECTION_U}). Each names the other as its {@code partner}.</li></ul>
     */
    public static @Nullable HeatLaw heatSide(Unit unit,Side side,double area,double share,double target,long partner,@Nullable HeatControl control) {
        return heatSide(unit,side,area,share,target,partner,control,ExchangerType.STANDARD);
    }
    public static @Nullable HeatLaw heatSide(Unit unit,Side side,double area,double share,double target,long partner,@Nullable HeatControl control,ExchangerType type) {
        return heatSide(unit,side,area,share,target,partner,control,type,0);
    }
    /**
     * The same, behind a fouling deposit of {@code fouling} m²K/W on the side's process wall (batch 2026-11-16-fouling-corrosion,
     * plan section 3.2): in series with its films ({@link HeatCurve.Films#fouled}), an exchanger's, a kettle's tubes', a still's
     * water side's and an air cooler's tube side's; on a convection coil, in series with its overall coefficient,
     * {@code 1/U' = 1/U + Rf}. A radiant coil's heat is its burners' and an exhaust coil's its pinch's: their films move no
     * heat, so the deposit acts on their passage alone. At 0 the laws are those of a clean side, bit for bit.
     */
    public static @Nullable HeatLaw heatSide(Unit unit,Side side,double area,double share,double target,long partner,@Nullable HeatControl control,ExchangerType type,double fouling) {
        var films=HeatCurve.Films.DEFAULT.fouled(fouling);
        return switch(unit) {
            case KETTLE,EXCHANGER->{if(partner==0||unit==Unit.KETTLE&&side!=Side.TUBE)yield null;var wall=new double[unit==Unit.EXCHANGER?type.cells():EXCHANGER_CELLS];java.util.Arrays.fill(wall,AIR_TEMPERATURE);
                yield new HeatSide(area,films,wall,share,0,partner,1,control,HeatControl.Limit.NONE,type.routing(side));}
            case AIR_COOLER->{var air=AIR.fouled(fouling);yield new AirCooled(area,air,air.draught(share),control,HeatControl.Limit.NONE);}
            // A still's condenser water side (batch 2026-11-09-batch-distiller, W3) takes the duty its still owes it (the column
            // condenser's read, ExchangerRelay.Read.column): an exchanger's side against its pot; the pot has no passage.
            case STILL->{if(partner==0||side!=Side.WATER)yield null;var wall=new double[EXCHANGER_CELLS];java.util.Arrays.fill(wall,AIR_TEMPERATURE);
                yield new HeatSide(area,films,wall,share,0,partner,1,control,HeatControl.Limit.NONE,ExchangerType.STANDARD.routing(side));}
            case FIRED_HEATER->side==Side.RADIANT?new FiredCoil(target,coilDuty(side,area,share),1,partner)
                    :side==Side.CONVECTION?new ConvectionCoil(fouling==0?CONVECTION_U*area:area/(1/CONVECTION_U+fouling),partner,0):null;
            // A gas turbine's steam coil (batch 2026-11-10-prime-movers): its gas is its slice input, cold until the turbine fires.
            case PRIME_MOVER->side==Side.EXHAUST?com.wormzjl.icheme.science.fluid.network.ExhaustCoil.COLD:null;
            default->null;
        };
    }
    /**
     * An air cooler's films on its bare tube surface, per phase (plan section 4), with its fans at {@code fans} of full
     * speed: natural draught at 0. Every tube row meets fresh air at 25 °C, so the process stream sees the air through
     * UA_eff = C (1 − e^(−UA/C)) per m² of face, with UA the process film on the bare tube in series with the air film on
     * the fins, and C the air's capacity rate; the air's film and capacity scale with its flow, a quarter of full by
     * natural draught. At full fans 2.15 (liquid), 2.44 (condensing) and 0.43 (gas) kW/K per m² of face; with the fans
     * still, 0.63, 0.65 and 0.29.
     */
    public static HeatCurve.Films airFilms(double fans){return AIR.films(AIR.draught(fans));}
    /** The same behind a deposit of {@code fouling} m²K/W inside the tubes (batch 2026-11-16-fouling-corrosion, WP5): the clean bank's at 0. */
    public static HeatCurve.Films airFilms(double fans,double fouling){var air=AIR.fouled(fouling);return air.films(air.draught(fans));}
    /** An air cooler's fans, each on its own motor (batch 2026-11-03-rotating-machinery W5, reading A70): its bays' fans as drawn; 0 for another kind. */
    public static int fans(EquipmentShape shape) {
        if(shape.kind()!=EquipmentShape.Kind.AIR_COOLER)return 0;
        return shape.bank().bays()*UnitRatings.fans(shape.diameter(),shape.tangentLength()).count();
    }
    /** An air cooler's fan power, W, over bare tube surface {@code area} (m²) with its fans at {@code fans} of full speed (the fan laws: the cube of the speed). */
    public static double fanPower(double area,double fans){return FAN_POWER*area/BARE_PER_FACE*fans*fans*fans;}
}
