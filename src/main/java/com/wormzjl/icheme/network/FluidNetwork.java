package com.wormzjl.icheme.network;

import com.google.gson.Gson;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.inventory.FluidDeviceMenu;
import com.wormzjl.icheme.world.inventory.GaugeMenu;
import com.wormzjl.icheme.world.inventory.PipelineToolMenu;
import com.wormzjl.icheme.world.item.GaugeSettings;
import com.wormzjl.icheme.world.item.PipeLayingToolItem;
import com.wormzjl.icheme.world.item.PipelineToolMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.HandlerThread;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import io.netty.buffer.ByteBufUtil;
import io.netty.handler.codec.EncoderException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * The fluid menu payloads, on the mod's protocol {@link NetworkProtocol#VERSION} (before it: fluid-24; the fluid-N
 * numbers below are that string's history): position/identity/revision-bound controls; clients never send inventory or
 * solver results. Opening a GUI immediately receives the last published server snapshot, when available.
 * Subsequent menu updates receive a static payload (kind, components,
 * presets, material names) and a live payload (view, controls) on its island's presentation bucket
 * ({@link FluidPresentation}). The static payload is sent again when the device's registration revision changes.
 * Process commands are admitted to the engine and their individual outcomes use {@link RepliesPayload}.
 *
 * <p>{@code fluid-10} (owner decision D23, crystals are solids): a solid population's material carries its crystal
 * record (the component it is made of and its energy offset) when it is a crystal, so a tank's dry ice reaches the
 * Solids tab and the solid share as a solid; a menu refuses a crystal made of a component off its axis.</p>
 *
 * <p>{@code fluid-11} (batch 2026-10-21-floating-roof-tanks): a vessel's view carries its {@link FluidView.Tank} (level
 * height, open flag, vent and spill rates), and a vessel's nozzle states its own port class, OVERFLOW among them, whichever
 * way it faces.</p>
 * <p>{@code fluid-13}: power also controls generators; void contents are accepted incoming transport, normalized to one second.</p>
 * <p>{@code fluid-14}: a tank publishes capacity and separate top/bottom absolute pressures, including empty capacity.</p>
 * <p>{@code fluid-16} (the heat GUI, batch 2026-10-27-heat-exchanger-design, HEAT_GUI_PLAN.md): a heat side's view carries
 * its control's actuator, effort and limit, the stream at every port of its unit and an exchanger's lines part by part;
 * a pipe's inspection carries the line reading of the stream it carries.</p>
 * <p>{@code fluid-17}: a cooling tower's controls and accepted readings, and a basin display's fan speed.</p>
 * <p>{@code fluid-18} (batch 2026-11-03-rotating-machinery, W7): a casing's or a turbine's view carries its
 * {@link FluidView.Drive} (the Drive group, in place of the status line's SHAFT clause), a fan unit's its
 * {@link FluidView.Power} (the Power group; NO POWER and UNMETERED stay on the status).</p>
 * <p>{@code fluid-20} (batch 2026-11-09-batch-distiller, W6): a batch still's pot carries its {@link FluidView.Still} (its page),
 * and the controls carry a still's settings ({@link StillControls}).</p>
 * <p>{@code fluid-21} (batch 2026-11-10-custom-shader-system, W4 and W5): the cooling towers' and the fired heaters' watches
 * ({@link Watch#TOWERS}, {@link Watch#HEATERS}) and their published plumes and flues ({@link TowerPlume}, {@link HeaterFlue}).</p>
 * <p>{@code fluid-22} (batch 2026-11-10-custom-shader-system, PROCESS_SOUNDS_REVIEW.md S2 A): the noise watch
 * ({@link NoiseWatch}) and its answer, the loudest noise sources near the player ({@link NoiseSources}); a liquid valve's
 * cavitating and flashing kinds came within the same batch, and the steam ejector's (batch 2026-11-10-steam-ejector-flow,
 * built on it) before it merges.</p>
 * <p>{@code fluid-23} (batch 2026-11-10-chimney): a chimney's page view ({@link FluidView.Chimney}), the chimneys' watch
 * ({@link Watch#CHIMNEYS}) and their published plumes ({@link ChimneyState}).</p>
 * <p>{@code fluid-24} (batch 2026-11-12-fluid-conversion, W5): a fluid converter's vessel carries its page view
 * ({@link FluidView.Converter}), and its page's settings travel as their own edit ({@link ConverterEditPayload}).</p>
 */
public final class FluidNetwork {
    private static final Gson JSON=new Gson();
    public static final int MAX_JSON=262144;
    /** Leaves space for the payload ID and headers below the 1 MiB clientbound payload limit. */
    public static final int MAX_LIVE_JSON_BYTES=1_000_000;
    public static final int MAX_EDIT_JSON=4096;
    private FluidNetwork() {}
    /** The compressor's pressure-ratio bounds (plan Appendix B): at least 1 % over the suction, at most tenfold. */
    public static final double MINIMUM_PRESSURE_RATIO=1.01,MAXIMUM_PRESSURE_RATIO=FlowControl.Compressor.MAXIMUM_PRESSURE_RATIO,DEFAULT_PRESSURE_RATIO=3.0;
    /** Whether a compressor's maximum pressure ratio lies within its bounds: the one test {@link Controls} and the screen both apply. */
    public static boolean pressureRatioAllowed(double ratio){return ratio>=MINIMUM_PRESSURE_RATIO&&ratio<=MAXIMUM_PRESSURE_RATIO;}
    /** The two bounds as a player reads them ("1.01", "10"), for the screen's refusal of a ratio outside them. */
    public static String[] pressureRatioBoundsText(){return new String[]{plainNumber(MINIMUM_PRESSURE_RATIO),plainNumber(MAXIMUM_PRESSURE_RATIO)};}
    private static String plainNumber(double value){return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();}
    /** Required on the wire; a missing or unknown value is rejected by Controls validation. */
    public enum Power {ON,OFF}
    /** A batch still's settings on its page (W6): the firing, 0 to 1 (the damper, the burners or the power), and its reflux valve, a ratio or closed. */
    public record StillControls(double firing,double reflux,boolean closed) {
        public StillControls{if(!(firing>=0&&firing<=1)||!(reflux>=0&&reflux<=MAXIMUM_REFLUX))throw new IllegalArgumentException("The firing lies between 0 and 100 %, the reflux ratio between 0 and "+(int)MAXIMUM_REFLUX);}
        /** The ratio the engine takes: {@code +Infinity} for a closed valve. */
        public double ratio(){return closed?Double.POSITIVE_INFINITY:reflux;}
    }
    /** The highest reflux ratio a still's page sets (beyond it, close the valve). */
    public static final double MAXIMUM_REFLUX=100;
    /**
     * A menu's edit form. {@code heat} is a controllable heat side's control (batch 2026-10-27-heat-exchanger-design, W4: an
     * exchanger side's or an air cooler's mode, set point, low limit and manual share), null for any other device; {@code still} a batch still's settings (W6), null for any other device;
     * {@code sensor} a control valve's selected sensor (batch 2026-11-16-review-plant-sizing, VALVE_SENSOR_REVIEW.md), null for none or any other device.
     */
    /**
     * {@code contentsOf} (batch 2026-11-16-solute-reaction-system, WP3b): the preset whose contents a generator takes, by id
     * from the server's own presets; null keeps the spec's contents, the empty string clears them. The client never sends the
     * numbers; no other kind reads it.
     */
    public record Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio,Power power,FlowControl.ValveSource valveSource,double massFlow,HeatUnit.Control heat,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,boolean fixedMover,StillControls still,double blanket,double relief,java.util.UUID sensor,String contentsOf,DesalterSets desalter,BoilerSets boiler,Double towerTds,ReactorSets reactor,PurifierSets purifier) {
        /**
         * Whether Apply on a device of {@code kind} sends these controls: every kind's but a filter's, and a vessel's where it carries a set of its
         * own (its other fields are read only). A natural-draft tower's draft is no set.
         */
        public boolean sentByApply(TopologyCompiler.Kind kind){
            if(kind==TopologyCompiler.Kind.FILTER)return false;
            return kind!=TopologyCompiler.Kind.RESERVOIR||tower!=null&&tower.draft()==com.wormzjl.icheme.science.fluid.network.CoolingTower.Draft.INDUCED||towerTds!=null||blanket>0||relief>0||heat!=null
                    ||still!=null||desalter!=null||boiler!=null||reactor!=null||purifier!=null;
        }
        /** Controls of a device with no gas purifier's settings ({@code purifier} null; batch 2026-12-23-test-world-hydroprocessing, PG). */
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio,Power power,FlowControl.ValveSource valveSource,double massFlow,HeatUnit.Control heat,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,boolean fixedMover,StillControls still,double blanket,double relief,java.util.UUID sensor,String contentsOf,DesalterSets desalter,BoilerSets boiler,Double towerTds,ReactorSets reactor){
            this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,relief,sensor,contentsOf,desalter,boiler,towerTds,reactor,null);}
        /** These controls with a gas purifier's settings {@code value}, null for none. */
        public Controls withPurifier(PurifierSets value){return new Controls(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,relief,sensor,contentsOf,desalter,boiler,towerTds,reactor,value);}
        /** Controls of a device with no trickle-bed reactor's sets ({@code reactor} null; batch 2026-12-11-catalyst-trickle-bed, W4.4). */
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio,Power power,FlowControl.ValveSource valveSource,double massFlow,HeatUnit.Control heat,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,boolean fixedMover,StillControls still,double blanket,double relief,java.util.UUID sensor,String contentsOf,DesalterSets desalter,BoilerSets boiler,Double towerTds){
            this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,relief,sensor,contentsOf,desalter,boiler,towerTds,null);}
        /** These controls with a trickle-bed reactor's sets {@code value} (W4.4), null for none. */
        public Controls withReactor(ReactorSets value){return new Controls(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,relief,sensor,contentsOf,desalter,boiler,towerTds,value,purifier);}
        /** Controls of a device with no cooling tower's blowdown target ({@code towerTds} null; steam generation batch, WP8 after WP7). */
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio,Power power,FlowControl.ValveSource valveSource,double massFlow,HeatUnit.Control heat,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,boolean fixedMover,StillControls still,double blanket,double relief,java.util.UUID sensor,String contentsOf,DesalterSets desalter,BoilerSets boiler){
            this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,relief,sensor,contentsOf,desalter,boiler,null);}
        /** These controls with a cooling tower's blowdown target {@code value}, kg/kg (0: the default), null for none. */
        public Controls withTowerTds(Double value){return new Controls(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,relief,sensor,contentsOf,desalter,boiler,value,reactor,purifier);}
        /** Controls of a device with no boiler's set points ({@code boiler} null; steam generation batch, WP8). */
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio,Power power,FlowControl.ValveSource valveSource,double massFlow,HeatUnit.Control heat,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,boolean fixedMover,StillControls still,double blanket,double relief,java.util.UUID sensor,String contentsOf,DesalterSets desalter){this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,relief,sensor,contentsOf,desalter,null);}
        /** These controls with a boiler's set points {@code value} (WP8), null for none. */
        public Controls withBoiler(BoilerSets value){return new Controls(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,relief,sensor,contentsOf,desalter,value,towerTds,reactor,purifier);}
        /** Controls of a device with no desalter's controls ({@code desalter} null). */
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio,Power power,FlowControl.ValveSource valveSource,double massFlow,HeatUnit.Control heat,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,boolean fixedMover,StillControls still,double blanket,double relief,java.util.UUID sensor,String contentsOf){this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,relief,sensor,contentsOf,null);}
        /** These controls with a desalter's set points {@code value} (batch 2026-11-24-test-world-desalter, D3), null for none. */
        public Controls withDesalter(DesalterSets value){return new Controls(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,relief,sensor,contentsOf,value,boiler,towerTds,reactor,purifier);}
        /** Controls with a selected sensor that keep the spec's contents ({@code contentsOf} null). */
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio,Power power,FlowControl.ValveSource valveSource,double massFlow,HeatUnit.Control heat,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,boolean fixedMover,StillControls still,double blanket,double relief,java.util.UUID sensor){this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,relief,sensor,null);}
        /** Controls with no selected sensor. */
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio,Power power,FlowControl.ValveSource valveSource,double massFlow,HeatUnit.Control heat,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,boolean fixedMover,StillControls still,double blanket,double relief){this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,relief,null);}
        /** These controls with control valve sensor {@code value} selected, null for none. */
        public Controls withSensor(java.util.UUID value){return new Controls(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,relief,value,contentsOf,desalter,boiler,towerTds,reactor,purifier);}
        /** These controls naming the preset {@code value} whose contents a generator takes (null keeps, empty clears). */
        public Controls withContentsOf(String value){return new Controls(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,relief,sensor,value,desalter,boiler,towerTds,reactor,purifier);}
        /** Controls of a device without a pressure safety valve ({@code relief} 0). */
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio,Power power,FlowControl.ValveSource valveSource,double massFlow,HeatUnit.Control heat,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,boolean fixedMover,StillControls still,double blanket){this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,0);}
        /** These controls with a pressure safety valve set to {@code value} Pa absolute (batch 2026-11-11-gas-blanketing); 0 without a valve. */
        public Controls withRelief(double value){return new Controls(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,blanket,value,sensor,contentsOf,desalter,boiler,towerTds,reactor,purifier);}
        /** Controls of a device without a gas blanketing valve ({@code blanket} 0). */
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio,Power power,FlowControl.ValveSource valveSource,double massFlow,HeatUnit.Control heat,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,boolean fixedMover,StillControls still){this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,0);}
        /** These controls with a drum's gas blanketing valve set to {@code value} Pa absolute (batch 2026-11-11-gas-blanketing); 0 without a valve. */
        public Controls withBlanket(double value){return new Controls(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,still,value,relief,sensor,contentsOf,desalter,boiler,towerTds,reactor,purifier);}
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio,Power power,FlowControl.ValveSource valveSource,double massFlow,HeatUnit.Control heat,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,boolean fixedMover){this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,null);}
        public Controls withStill(StillControls value){return new Controls(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,fixedMover,value,blanket,relief,sensor,contentsOf,desalter,boiler,towerTds,reactor,purifier);}
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio,Power power,FlowControl.ValveSource valveSource,double massFlow,HeatUnit.Control heat,com.wormzjl.icheme.science.fluid.network.CoolingTower tower){this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,heat,tower,false);}
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio,Power power,FlowControl.ValveSource valveSource,double massFlow){this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,valveSource,massFlow,null,null);}
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio,Power power){this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,power,FlowControl.ValveSource.NONE,1);}
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids,double maximumPressureRatio){this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,maximumPressureRatio,Power.ON);}
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition,SlurryFeed solids){this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,solids,DEFAULT_PRESSURE_RATIO);}
        public Controls(double temperature,double pressure,double diameter,double roughness,double volumeFlow,double maximumAddedPressure,double[] composition){this(temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,composition,SlurryFeed.NONE);}
        public Controls {
            if(contentsOf!=null&&contentsOf.length()>128)throw new IllegalArgumentException("Invalid preset id");
            Objects.requireNonNull(valveSource);if(!Double.isFinite(massFlow)||massFlow<0)throw new IllegalArgumentException("Invalid mass-flow target");Objects.requireNonNull(solids);if(power==null)throw new IllegalArgumentException("Missing or unknown power setting");composition=composition.clone();
            for(double value:new double[]{temperature,pressure,diameter,roughness,volumeFlow,maximumAddedPressure,maximumPressureRatio,blanket,relief})if(!Double.isFinite(value))throw new IllegalArgumentException("All controls must be finite numbers");
            if(!pressureRatioAllowed(maximumPressureRatio))throw new IllegalArgumentException("The pressure ratio must lie between "+MINIMUM_PRESSURE_RATIO+" and "+MAXIMUM_PRESSURE_RATIO);
            // Temperature and pressure are only required to be physical here: the input box is the property package's
            // envelope, so the server checks it against the model when the edit arrives (see edit below).
            if(!(temperature>0)||!(pressure>0)||diameter<.001||diameter>1||roughness<0||roughness>=diameter||volumeFlow<0||volumeFlow>FlowControl.Mover.MAXIMUM_VOLUME_FLOW||maximumAddedPressure<=0||maximumAddedPressure>FlowControl.Pump.MAXIMUM_ADDED_PRESSURE||(composition.length<1||composition.length>com.wormzjl.icheme.science.material.MaterialAxis.MAX_CONSERVED_COMPONENTS))throw new IllegalArgumentException("Controls are outside the supported range");
            double sum=0;for(double n:composition){if(!Double.isFinite(n)||n<0)throw new IllegalArgumentException("Composition entries must be nonnegative");sum+=n;}if(!Double.isFinite(sum)||sum<=0)throw new IllegalArgumentException("Composition cannot be empty");
        }
        @Override public double[] composition(){return composition.clone();}
        /** The furnace form edits only the shared burner enable and radiant setpoint. */
        public Controls withBurnerSettings(double target, Power enabled) {
            return new Controls(target, pressure, diameter, roughness, volumeFlow, maximumAddedPressure, composition,
                    solids, maximumPressureRatio, enabled, valveSource, massFlow, heat, tower, fixedMover, still, blanket, relief, sensor, contentsOf,desalter,boiler);
        }
        public static Controls from(WorldTopologyLedger.Registration record) {
            var d=record.device();
            var control=d.control();
            boolean fixedMover=d.kind()==TopologyCompiler.Kind.PIPE&&control instanceof FlowControl.Machine;
            // The editable flow target is distinct from the casing's rated capacity or displacement.
            double flow=switch(control) {
                case FlowControl.Machine m -> fixedMover?m.law().ratedFlow():m.setFlow();
                case FlowControl.Compressor c -> d.ports().isEmpty()?c.requestedVolumeFlow():c.setFlow();
                case FlowControl.Mover m -> m.requestedVolumeFlow();
                default -> .01;
            };
            double head=d.control() instanceof FlowControl.Pump p?p.maximumAddedPressure():500000;
            double ratio=d.control() instanceof FlowControl.Compressor c?c.maximumPressureRatio():DEFAULT_PRESSURE_RATIO;
            double pressure=d.control() instanceof FlowControl.Valve v&&!(v instanceof FlowControl.Turbine)?v.targetPressure():record.spec().pressure();
            if(d.control() instanceof FlowControl.Machine m&&m.setPressure()>0)pressure=m.setPressure();
            if(control instanceof FlowControl.Compressor c&&c.setPressure()>0)pressure=c.setPressure();
            var valve=d.control() instanceof FlowControl.ControlValve v?v:null;
            if(valve!=null)flow=valve.volumeTarget();
            // An air cooler's fans and a fired heater's burners are its power (batch 2026-10-27-heat-exchanger-design): on while
            // they turn or fire at all; a heater's set point is its temperature.
            var heat=d.heat();
            var power=!d.generatorEnabled()||d.control() instanceof FlowControl.Mover m&&!m.enabled()||heat!=null&&(heat.fans()||heat.burners())&&heat.control().share()==0?Power.OFF:Power.ON;
            double temperature=heat!=null&&heat.burners()?heat.control().target():record.spec().temperature();
            return new Controls(temperature,pressure,d.geometry().diameter(),d.geometry().roughness(),flow,head,record.spec().composition(),record.spec().solids(),ratio,power,valve==null?(d.control() instanceof FlowControl.PressureValve?FlowControl.ValveSource.PRESSURE:FlowControl.ValveSource.NONE):valve.source(),valve==null?1:valve.massTarget(),
                    heat!=null&&heat.controllable()?heat.control():null,record.spec().tower(),fixedMover).withBlanket(record.spec().blanket()).withRelief(record.spec().relief()).withSensor(valve==null||com.wormzjl.icheme.runtime.control.ValveSignal.exempt(valve)?null:valve.sensor())
                    .withDesalter(DesalterSets.of(record.spec())).withBoiler(BoilerSets.of(record.spec()))
                    .withTowerTds(record.spec().tower()==null?null:record.spec().towerTarget()).withReactor(ReactorSets.of(record.spec()))
                    .withPurifier(PurifierSets.of(record.spec()));
        }
    }
    /**
     * A desalter's two built-in valves' set points (batch 2026-11-24-test-world-desalter, D3), on its menu's edit form: the
     * set pressure its pressure valve holds, Pa absolute, and the interface height its brine valve holds, m over the body
     * bottom: the player's, else the default (the shape's operating pressure, the laid-out interface); and (D7) the crude
     * feed rate its crude valve holds, kg/s, and the wash ratio its wash valve holds, a share of the crude by mass.
     */
    public record DesalterSets(double pressure,double interfaceHeight,double feedRate,double washRatio) {
        public DesalterSets {
            for(double v:new double[]{pressure,interfaceHeight,feedRate,washRatio})if(!(v>0)||!Double.isFinite(v))throw new IllegalArgumentException("Invalid desalter set points");
        }
        /** The set points {@code spec}'s valves hold, or null for a device without a desalter's controls. */
        public static DesalterSets of(FluidDeviceSpec spec){return spec.desalterControls()?new DesalterSets(spec.controlPressure(),spec.interfaceSet(),spec.feedSet(),spec.ratioSet()):null;}
    }
    /**
     * A boiler unit's set points on its menu's edit form (steam generation batch, WP8; plan 3.3): its drum set, Pa absolute
     * (the steam and the blowdown leave 0.2 bar under it, batch 2026-12-11-boiler-one-pressure); its blowdown target, kg/kg; whether its burners or heater are on (boiler revision, protocol
     * {@code icheme-42}; a kettle's stays as stored, on).
     */
    public record BoilerSets(double set,double tds,boolean on) {
        public BoilerSets {
            if(!(set>0)||!Double.isFinite(set)||!(tds>0)||!Double.isFinite(tds))
                throw new IllegalArgumentException("Invalid boiler set points");
        }
        /** The set points {@code spec}'s boiler holds stored, or null for a device that is no boiler. */
        public static BoilerSets of(FluidDeviceSpec spec){var b=spec.boiler();return b==null?null:new BoilerSets(b.set(),b.tds(),b.on());}
    }
    /**
     * A built trickle-bed reactor's sets on its Controls page (batch 2026-12-11-catalyst-trickle-bed, W4.4): its outlet pressure
     * set, Pa absolute, and each distributor's quench flow set, kg/s, top first, one under each zone but the last (0 for one
     * that does not inject). The ranges are checked where the engine applies the edit ({@link #reactorSets}).
     */
    public record ReactorSets(double outlet,double[] quench) {
        public ReactorSets {
            if(quench==null||quench.length>com.wormzjl.icheme.science.reactor.ReactorDesign.MOST_ZONES-1)throw new IllegalArgumentException("Invalid reactor sets");
            quench=quench.clone();
        }
        @Override public double[] quench(){return quench.clone();}
        /** The sets {@code spec}'s reactor holds stored, or null for a vessel that is no reactor. */
        public static ReactorSets of(FluidDeviceSpec spec){var r=spec.reactor();return r==null?null:new ReactorSets(r.outletSet(),r.quenchSets());}
        @Override public boolean equals(Object o){return o instanceof ReactorSets r&&outlet==r.outlet&&Arrays.equals(quench,r.quench);}
        @Override public int hashCode(){return 31*Double.hashCode(outlet)+Arrays.hashCode(quench);}
        @Override public String toString(){return "ReactorSets[outlet="+outlet+", quench="+Arrays.toString(quench)+"]";}
    }
    /**
     * What a player sets on an adsorber set's page (batch 2026-12-25-pressure-swing-adsorption, W3): the whole of
     * {@link FluidDeviceSpec.Purifier}, in its units. The ranges are checked where the engine applies the edit ({@link #purifierSet}).
     */
    public record PurifierSets(double productSet,double tailSet,FluidDeviceSpec.Purifier.StepMode stepMode,double adsorptionSeconds,double feedVolumes,double purge,int equalizations,boolean run) {
        public static PurifierSets of(FluidDeviceSpec.Purifier p){return new PurifierSets(p.productSet(),p.tailSet(),p.stepMode(),p.adsorptionSeconds(),p.feedVolumes(),p.purge(),p.equalizations(),p.run());}
        /** The settings {@code spec}'s set holds stored, or null for a device that is no gas purifier. */
        public static PurifierSets of(FluidDeviceSpec spec){return spec.purifier()==null?null:of(spec.purifier());}
    }
    /**
     * What a menu shows: a static part and a live part as one validated record. The server builds it at a bucket
     * and splits it for the wire; the client joins the two parts it received and validates the whole again.
     */
    public record MenuData(TopologyCompiler.Kind kind,FluidView view,Controls controls,List<String> components,List<FluidPresetCatalog.Preset> presets,String message,
            Map<String,com.wormzjl.icheme.science.material.MaterialName> materialNames,List<Double> molecularWeights,List<com.wormzjl.icheme.runtime.instrument.Sensor.Reading> sensors,ValveData valve,HostData host,List<com.wormzjl.icheme.runtime.instrument.CompositionCard> analysers) {
        public MenuData(TopologyCompiler.Kind kind,FluidView view,Controls controls,List<String> components,List<FluidPresetCatalog.Preset> presets,String message,Map<String,com.wormzjl.icheme.science.material.MaterialName> materialNames,List<Double> molecularWeights,List<com.wormzjl.icheme.runtime.instrument.Sensor.Reading> sensors,ValveData valve,HostData host){this(kind,view,controls,components,presets,message,materialNames,molecularWeights,sensors,valve,host,null);}
        public MenuData(TopologyCompiler.Kind kind,FluidView view,Controls controls,List<String> components,List<FluidPresetCatalog.Preset> presets,String message,Map<String,com.wormzjl.icheme.science.material.MaterialName> materialNames,List<Double> molecularWeights,List<com.wormzjl.icheme.runtime.instrument.Sensor.Reading> sensors,ValveData valve){this(kind,view,controls,components,presets,message,materialNames,molecularWeights,sensors,valve,null);}
        public MenuData(TopologyCompiler.Kind kind,FluidView view,Controls controls,List<String> components,List<FluidPresetCatalog.Preset> presets,String message,Map<String,com.wormzjl.icheme.science.material.MaterialName> materialNames,List<Double> molecularWeights){this(kind,view,controls,components,presets,message,materialNames,molecularWeights,List.of(),null);}
        public MenuData {
            sensors=List.copyOf(sensors);if(sensors.size()>8)throw new IllegalArgumentException("Too many sensor readings");
            analysers=boundedAnalysers(analysers);
            Objects.requireNonNull(kind);Objects.requireNonNull(view);Objects.requireNonNull(controls);Objects.requireNonNull(message);
            components=new com.wormzjl.icheme.science.material.MaterialAxis(components).ids();presets=List.copyOf(presets);materialNames=Map.copyOf(materialNames);molecularWeights=validatedWeights(molecularWeights,components.size());
            if(controls.composition().length!=components.size()||presets.size()>com.wormzjl.icheme.science.material.MaterialPresets.MAX_PRESETS
                    ||presets.stream().map(FluidPresetCatalog.Preset::id).distinct().count()!=presets.size()||materialNames.size()>components.size()
                    ||!components.containsAll(materialNames.keySet()))throw new IllegalArgumentException("Invalid bounded fluid menu state");
            if(kind!=TopologyCompiler.Kind.RESERVOIR&&!view.outlets().isEmpty())throw new IllegalArgumentException("Only a tank lists outlets");
            if(view.tank()!=null&&(kind!=TopologyCompiler.Kind.RESERVOIR||(view.state()==null)!=(view.tank().topPressure()==null)||view.state()!=null&&view.tank().capacity()!=view.state().capacity()))throw new IllegalArgumentException("Tank geometry differs from its state");
            if((kind==TopologyCompiler.Kind.PIPE||kind==TopologyCompiler.Kind.FILTER||kind==TopologyCompiler.Kind.VOID)&&view.pipeInfo()==null)
                throw new IllegalArgumentException("Missing accepted transport presentation");
            if(view.pipeInfo()!=null){
                requirePhaseAxis(view.pipeInfo().contents().phaseMoles(),components.size());
            }
            if(view.state()!=null)requirePhaseAxis(view.state().phaseMoles(),components.size());
            if(view.heat()!=null) {
                for(var port:view.heat().ports())requireNozzleStreamAxis(port,components);
                var exchanger=view.heat().exchanger();
                if(exchanger!=null)for(var side:new FluidView.ExchangerSide[]{exchanger.tube(),exchanger.shell()}) {
                    if(side==null)continue;
                    requireNozzleStreamAxis(side.inlet(),components);
                    requireNozzleStreamAxis(side.outlet(),components);
                    requireNozzleStreamAxis(side.nozzleInlet(),components);
                    requireNozzleStreamAxis(side.nozzleOutlet(),components);
                }
            }
            for(var transfer:view.pipeHistory()){requirePhaseAxis(transfer.forward().phaseMoles(),components.size());requirePhaseAxis(transfer.reverse().phaseMoles(),components.size());}
            // A crystal (owner decision D23) is made of a component of the axis, wherever the view shows solids.
            if(view.state()!=null)requireCrystalAxis(view.state().solids(),components);
            if(view.pipeInfo()!=null)requireCrystalAxis(view.pipeInfo().contents().solids(),components);
            if (!view.boundaryNozzles().isEmpty()) {
                if (kind == TopologyCompiler.Kind.PUMP && view.boundaryNozzles().size() != 2)
                    throw new IllegalArgumentException("Pump nozzle data needs one suction and one discharge");
                if (kind != TopologyCompiler.Kind.GENERATOR && kind != TopologyCompiler.Kind.VOID && kind != TopologyCompiler.Kind.PUMP)
                    throw new IllegalArgumentException("This device does not publish nozzle data");
            }
            for (var nozzle : view.boundaryNozzles()) {
                requireNozzleStreamAxis(nozzle.entering(), components);
                requireNozzleStreamAxis(nozzle.leaving(), components);
            }
            if(view.tank()!=null)for(var nozzle:view.tank().nozzles()) {
                requireNozzleStreamAxis(nozzle.entering(),components);
                requireNozzleStreamAxis(nozzle.leaving(),components);
            }
            if(view.filter()!=null)requireCrystalAxis(view.filter().captured(),components);
            for(var transfer:view.pipeHistory()){requireCrystalAxis(transfer.forward().solids(),components);requireCrystalAxis(transfer.reverse().solids(),components);}
            for(var p:presets)if(p.moleFractions().length!=components.size())throw new IllegalArgumentException("Fluid preset axis mismatch");
            for(var e:materialNames.entrySet())if(!e.getKey().equals(e.getValue().id()))throw new IllegalArgumentException("Fluid name identity mismatch");
        }
        /** Joins what a menu received: its last static payload and the live payload just delivered. */
        public static MenuData of(StaticData fixed,LiveData live){return new MenuData(fixed.kind(),live.view(),live.controls(),fixed.components(),fixed.presets(),live.message(),fixed.materialNames(),fixed.molecularWeights(),live.sensors(),live.valve(),live.host(),live.analysers());}
        public StaticData staticData(long revision){return new StaticData(kind,revision,components,presets,materialNames,molecularWeights);}
    }
    /** The static payload: what changes only with the device's registration revision (and never within one server run otherwise). */
    public record StaticData(TopologyCompiler.Kind kind,long revision,List<String> components,List<FluidPresetCatalog.Preset> presets,Map<String,com.wormzjl.icheme.science.material.MaterialName> materialNames,List<Double> molecularWeights) {
        public StaticData {
            Objects.requireNonNull(kind);components=new com.wormzjl.icheme.science.material.MaterialAxis(components).ids();presets=List.copyOf(presets);materialNames=Map.copyOf(materialNames);molecularWeights=validatedWeights(molecularWeights,components.size());
            if(revision<0||presets.size()>com.wormzjl.icheme.science.material.MaterialPresets.MAX_PRESETS||materialNames.size()>components.size()||!components.containsAll(materialNames.keySet()))
                throw new IllegalArgumentException("Invalid bounded fluid static state");
            for(var p:presets)if(p.moleFractions().length!=components.size())throw new IllegalArgumentException("Fluid preset axis mismatch");
        }
    }
    /** The live payload: the bucket's view, the device's current controls, and the engine's reply (empty for none). */
    /** A sensor a control valve's screen lists: its instance, its label ("FT-0012 / FLOW"), its kind, and where it is ({@code position} 0 with {@code located} false where unknown). */
    public record ValveSensor(java.util.UUID id,String label,com.wormzjl.icheme.runtime.instrument.Sensor.Kind kind,boolean located,long position,boolean mount,long equipment){public ValveSensor{Objects.requireNonNull(id);Objects.requireNonNull(label);Objects.requireNonNull(kind);if(label.length()>64)throw new IllegalArgumentException("Sensor label too long");}}
    /**
     * A valve's screen data: its opening and its controller's words; {@code sensors} the sensors linked to a control valve that
     * takes a selection (ValveSignal.choices), null for one that takes none (equipment or a running column works it);
     * {@code reserved}: a running column works it now, so its own controller waits (brief 8; display data);
     * {@code controllerSensor} the linked input of its hosted controller's loop, shown apart from the direct choices.
     */
    public record ValveData(boolean configured,double opening,String status,List<ValveSensor> sensors,boolean reserved,String controllerSensor){
        public ValveData(boolean configured,double opening,String status,List<ValveSensor> sensors){this(configured,opening,status,sensors,false,null);}
        /** This data with {@code reserved}. */
        public ValveData reserved(boolean value){return new ValveData(configured,opening,status,sensors,value,controllerSensor);}
        /** The status a control valve with no signal reads: no sensor selected, or the selected one not linked. */
        public static final String NO_SIGNAL="NO SIGNAL";
        public ValveData(boolean configured,double opening,String status){this(configured,opening,status,null);}
        public ValveData{if(!Double.isFinite(opening)||opening<0||opening>1)throw new IllegalArgumentException("Invalid opening");Objects.requireNonNull(status);if(sensors!=null){sensors=List.copyOf(sensors);if(sensors.size()>64)throw new IllegalArgumentException("Too many valve sensors");}if(controllerSensor!=null&&controllerSensor.length()>192)throw new IllegalArgumentException("Controller sensor label too long");}
        /** Whether this valve has no signal. */
        public boolean noSignal(){return NO_SIGNAL.equals(status);}
    }
    /**
     * A heat side's or an in-line mover's own controller as its screen shows it (control system brief 9; display data):
     * {@code word} "" where it may hold one now, else why not ({@code reserved}, {@code no_bypass}); {@code holder} the name of
     * the controller whose order is in force, "" for none.
     */
    public record HostData(String word,String holder){
        public HostData{Objects.requireNonNull(word);Objects.requireNonNull(holder);if(word.length()>32||holder.length()>64)throw new IllegalArgumentException("Host data exceeds display bounds");}
    }
    /**
     * The live payload; {@code analysers} the Analyser cards of the device's composition sensors (control system brief 12;
     * display data), null on a device with none.
     */
    public record LiveData(FluidView view,Controls controls,String message,List<com.wormzjl.icheme.runtime.instrument.Sensor.Reading> sensors,ValveData valve,HostData host,List<com.wormzjl.icheme.runtime.instrument.CompositionCard> analysers) {
        public LiveData(FluidView view,Controls controls,String message,List<com.wormzjl.icheme.runtime.instrument.Sensor.Reading> sensors,ValveData valve,HostData host){this(view,controls,message,sensors,valve,host,null);}
        public LiveData(FluidView view,Controls controls,String message,List<com.wormzjl.icheme.runtime.instrument.Sensor.Reading> sensors,ValveData valve){this(view,controls,message,sensors,valve,null);}
        public LiveData(FluidView view,Controls controls,String message){this(view,controls,message,List.of(),null);}
        public LiveData {
            analysers=boundedAnalysers(analysers);
            sensors=List.copyOf(sensors);if(sensors.size()>8)throw new IllegalArgumentException("Too many sensor readings");Objects.requireNonNull(view);Objects.requireNonNull(controls);Objects.requireNonNull(message);
            if(message.length()>1024||view.pipeHistory().size()>12||view.pipeRoutes().size()>12||view.status().length()>2048)throw new IllegalArgumentException("Fluid view exceeds display bounds");
        }
    }
    /** A device's Analyser cards, bounded: null for none, at most {@link com.wormzjl.icheme.runtime.instrument.Sensor#CHANNELS} of them. */
    private static List<com.wormzjl.icheme.runtime.instrument.CompositionCard> boundedAnalysers(List<com.wormzjl.icheme.runtime.instrument.CompositionCard> cards){
        if(cards==null)return null;
        var copy=List.copyOf(cards);
        if(copy.isEmpty()||copy.size()>com.wormzjl.icheme.runtime.instrument.Sensor.CHANNELS)throw new IllegalArgumentException("Invalid analyser cards");
        return copy;
    }
    private static List<Double> validatedWeights(List<Double> values,int count){
        Objects.requireNonNull(values,"Missing molecular weights");var copy=List.copyOf(values);
        if(copy.size()!=count||copy.stream().anyMatch(w->!Double.isFinite(w)||w<=0))
            throw new IllegalArgumentException("Invalid molecular weights");
        return copy;
    }
    private static void requirePhaseAxis(double[][] phases,int components) {
        if(phases.length!=3)throw new IllegalArgumentException("Fluid phase count mismatch");
        for(var phase:phases)if(phase.length!=components)throw new IllegalArgumentException("Fluid phase axis mismatch");
    }
    private static void requireNozzleStreamAxis(FluidView.Port stream,List<String> components) {
        if(stream==null)return;
        requirePhaseAxis(stream.phaseMoles(),components.size());
        requireCrystalAxis(stream.solids(),components);
    }
    private static void requireCrystalAxis(com.wormzjl.icheme.science.fluid.state.SolidInventory solids,List<String> components) {
        for(var p:solids.crystals())if(!components.contains(p.material().crystal().component()))throw new IllegalArgumentException("Crystal off the fluid axis: "+p.material().id());
    }
    public record EditPayload(int menuId,BlockPos position,long identity,long revision,long command,String json) implements CustomPacketPayload {
        public EditPayload(int menuId,BlockPos position,long identity,long revision,String json){this(menuId,position,identity,revision,0,json);}
        public static final Type<EditPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"fluid_edit"));
        public static final StreamCodec<RegistryFriendlyByteBuf,EditPayload> STREAM_CODEC=new StreamCodec<>() {
            public EditPayload decode(RegistryFriendlyByteBuf b){return new EditPayload(b.readVarInt(),b.readBlockPos(),b.readLong(),b.readLong(),b.readVarLong(),b.readUtf(MAX_EDIT_JSON));}
            public void encode(RegistryFriendlyByteBuf b,EditPayload p){b.writeVarInt(p.menuId);b.writeBlockPos(p.position);b.writeLong(p.identity);b.writeLong(p.revision);b.writeVarLong(p.command);b.writeUtf(p.json,MAX_EDIT_JSON);}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** Thermal trim may be operated from either side of the exchanger. The server finds the fitted side. */
    public record TrimPayload(int menuId,BlockPos position,long identity,long revision,long command,
                              HeatUnit.Mode mode,double target,double lowLimit,double share) implements CustomPacketPayload {
        public static final Type<TrimPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"fluid_exchanger_trim"));
        public static final StreamCodec<RegistryFriendlyByteBuf,TrimPayload> STREAM_CODEC=new StreamCodec<>() {
            @Override public TrimPayload decode(RegistryFriendlyByteBuf b) {
                return new TrimPayload(b.readVarInt(),b.readBlockPos(),b.readLong(),b.readLong(),b.readVarLong(),
                        b.readEnum(HeatUnit.Mode.class),b.readDouble(),b.readDouble(),b.readDouble());
            }
            @Override public void encode(RegistryFriendlyByteBuf b,TrimPayload p) {
                b.writeVarInt(p.menuId);b.writeBlockPos(p.position);b.writeLong(p.identity);b.writeLong(p.revision);b.writeVarLong(p.command);
                b.writeEnum(p.mode);b.writeDouble(p.target);b.writeDouble(p.lowLimit);b.writeDouble(p.share);
            }
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }

    public record RecoverPayload(int menuId,BlockPos position,long identity,long revision,long command) implements CustomPacketPayload {
        public static final Type<RecoverPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"fluid_recover_solids"));
        public static final StreamCodec<RegistryFriendlyByteBuf,RecoverPayload> STREAM_CODEC=new StreamCodec<>() {
            public RecoverPayload decode(RegistryFriendlyByteBuf b){return new RecoverPayload(b.readVarInt(),b.readBlockPos(),b.readLong(),b.readLong(),b.readVarLong());}
            public void encode(RegistryFriendlyByteBuf b,RecoverPayload p){b.writeVarInt(p.menuId);b.writeBlockPos(p.position);b.writeLong(p.identity);b.writeLong(p.revision);b.writeVarLong(p.command);}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** Client to server: a check valve's unit boundary marked or its mark taken off on its page (batch 2026-12-25-amine-absorption). */
    public record BoundaryPayload(int menuId,BlockPos position,long identity,long command,boolean boundary) implements CustomPacketPayload {
        public static final Type<BoundaryPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"fluid_unit_boundary"));
        public static final StreamCodec<RegistryFriendlyByteBuf,BoundaryPayload> STREAM_CODEC=new StreamCodec<>() {
            public BoundaryPayload decode(RegistryFriendlyByteBuf b){return new BoundaryPayload(b.readVarInt(),b.readBlockPos(),b.readLong(),b.readVarLong(),b.readBoolean());}
            public void encode(RegistryFriendlyByteBuf b,BoundaryPayload p){b.writeVarInt(p.menuId);b.writeBlockPos(p.position);b.writeLong(p.identity);b.writeVarLong(p.command);b.writeBoolean(p.boundary);}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** Client to server: a heat side's menu asks to open its partner side's (batch 2026-10-27-heat-exchanger-design). */
    /** Client to server: check the lines of the exchanger whose side the menu shows (W8). */
    public record LinesPayload(int menuId,BlockPos position,long identity,long command) implements CustomPacketPayload {
        public static final Type<LinesPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"fluid_check_lines"));
        public static final StreamCodec<RegistryFriendlyByteBuf,LinesPayload> STREAM_CODEC=new StreamCodec<>() {
            public LinesPayload decode(RegistryFriendlyByteBuf b){return new LinesPayload(b.readVarInt(),b.readBlockPos(),b.readLong(),b.readVarLong());}
            public void encode(RegistryFriendlyByteBuf b,LinesPayload p){b.writeVarInt(p.menuId);b.writeBlockPos(p.position);b.writeLong(p.identity);b.writeVarLong(p.command);}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    public record PartnerPayload(int menuId,BlockPos position,long identity) implements CustomPacketPayload {
        public static final Type<PartnerPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"fluid_open_partner"));
        public static final StreamCodec<RegistryFriendlyByteBuf,PartnerPayload> STREAM_CODEC=new StreamCodec<>() {
            public PartnerPayload decode(RegistryFriendlyByteBuf b){return new PartnerPayload(b.readVarInt(),b.readBlockPos(),b.readLong());}
            public void encode(RegistryFriendlyByteBuf b,PartnerPayload p){b.writeVarInt(p.menuId);b.writeBlockPos(p.position);b.writeLong(p.identity);}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** Server to client, at a bucket: the static part of a menu's state, as JSON of {@link StaticData}. */
    public record StaticPayload(int menuId,long identity,String json) implements CustomPacketPayload {
        public static final Type<StaticPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"fluid_static"));
        public static final StreamCodec<RegistryFriendlyByteBuf,StaticPayload> STREAM_CODEC=new StreamCodec<>() {
            public StaticPayload decode(RegistryFriendlyByteBuf b){return new StaticPayload(b.readVarInt(),b.readLong(),b.readUtf(MAX_JSON));}
            public void encode(RegistryFriendlyByteBuf b,StaticPayload p){b.writeVarInt(p.menuId);b.writeLong(p.identity);b.writeUtf(p.json,MAX_JSON);}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** Server to client, at every bucket of an open menu: the live part, as JSON of {@link LiveData}. */
    public record LivePayload(int menuId,long identity,String json) implements CustomPacketPayload {
        public static final Type<LivePayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"fluid_live"));
        public static final StreamCodec<RegistryFriendlyByteBuf,LivePayload> STREAM_CODEC=new StreamCodec<>() {
            public LivePayload decode(RegistryFriendlyByteBuf b) {
                int menu=b.readVarInt();
                long identity=b.readLong();
                int bytes=Wire.count(b,MAX_LIVE_JSON_BYTES,1,"fluid live JSON byte");
                return new LivePayload(menu,identity,b.readCharSequence(bytes,StandardCharsets.UTF_8).toString());
            }
            public void encode(RegistryFriendlyByteBuf b,LivePayload p) {
                if(ByteBufUtil.utf8Bytes(p.json)>MAX_LIVE_JSON_BYTES)throw new EncoderException("Oversized fluid live JSON");
                b.writeVarInt(p.menuId);
                b.writeLong(p.identity);
                b.writeUtf(p.json,MAX_LIVE_JSON_BYTES);
            }
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /**
     * Client to server: the channels of the composition sensor {@code instance} at {@code mount} of the menu's device, all
     * four at once, against its host's accessory revision {@code revision} (control system brief 12). Its outcome is a reply
     * to {@code command} on the device's schedule.
     */
    public record SensorChannels(int menuId,BlockPos position,long identity,String mount,java.util.UUID instance,long revision,long command,
                                 List<com.wormzjl.icheme.runtime.instrument.Sensor.Channel> channels) implements CustomPacketPayload {
        public static final Type<SensorChannels> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"sensor_channels"));
        public static final StreamCodec<RegistryFriendlyByteBuf,SensorChannels> STREAM_CODEC=new StreamCodec<>() {
            public SensorChannels decode(RegistryFriendlyByteBuf b){
                int menu=b.readVarInt();var position=b.readBlockPos();long identity=b.readLong();String mount=b.readUtf(64);var instance=b.readUUID();long revision=b.readLong();long command=b.readVarLong();
                int count=Wire.count(b,com.wormzjl.icheme.runtime.instrument.Sensor.CHANNELS,4,"sensor channel");
                var channels=new ArrayList<com.wormzjl.icheme.runtime.instrument.Sensor.Channel>(count);
                for(int i=0;i<count;i++)channels.add(new com.wormzjl.icheme.runtime.instrument.Sensor.Channel(b.readEnum(com.wormzjl.icheme.runtime.instrument.Sensor.Subject.class),
                        b.readEnum(com.wormzjl.icheme.runtime.instrument.Sensor.Phase.class),b.readEnum(com.wormzjl.icheme.runtime.instrument.Sensor.Basis.class),b.readUtf(64)));
                return new SensorChannels(menu,position,identity,mount,instance,revision,command,channels);
            }
            public void encode(RegistryFriendlyByteBuf b,SensorChannels p){
                b.writeVarInt(p.menuId);b.writeBlockPos(p.position);b.writeLong(p.identity);b.writeUtf(p.mount,64);b.writeUUID(p.instance);b.writeLong(p.revision);b.writeVarLong(p.command);
                b.writeVarInt(p.channels.size());
                for(var c:p.channels){b.writeEnum(c.subject());b.writeEnum(c.phase());b.writeEnum(c.basis());b.writeUtf(c.compound(),64);}
            }
        };
        public SensorChannels{
            Objects.requireNonNull(position);Objects.requireNonNull(mount);Objects.requireNonNull(instance);channels=List.copyOf(channels);
            if(mount.length()>64||channels.size()>com.wormzjl.icheme.runtime.instrument.Sensor.CHANNELS)throw new IllegalArgumentException("Invalid sensor channels");
        }
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** A batch of independent command outcomes, sent alongside the scheduled snapshot. */
    public record RepliesPayload(int menuId,long identity,List<FluidPresentation.Reply> replies) implements CustomPacketPayload {
        public static final int MAXIMUM=32;
        public static final Type<RepliesPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"fluid_replies"));
        public static final StreamCodec<RegistryFriendlyByteBuf,RepliesPayload> CODEC=new StreamCodec<>() {
            public RepliesPayload decode(RegistryFriendlyByteBuf b){
                int menu=b.readVarInt();
                long identity=b.readLong();
                int count=Wire.count(b,MAXIMUM,3,"fluid reply");
                var replies=new ArrayList<FluidPresentation.Reply>(count);
                for(int i=0;i<count;i++)replies.add(new FluidPresentation.Reply(b.readVarLong(),b.readEnum(FluidPresentation.ReplyState.class),b.readUtf(FluidPresentation.MAXIMUM_REPLY)));
                return new RepliesPayload(menu,identity,replies);
            }
            public void encode(RegistryFriendlyByteBuf b,RepliesPayload p){
                b.writeVarInt(p.menuId);b.writeLong(p.identity);b.writeVarInt(p.replies.size());
                for(var reply:p.replies){
                    b.writeVarLong(reply.command());b.writeEnum(reply.state());b.writeUtf(reply.detail(),FluidPresentation.MAXIMUM_REPLY);
                }
            }
        };
        public RepliesPayload {
            replies=List.copyOf(replies);
            if(replies.isEmpty()||replies.size()>MAXIMUM)throw new IllegalArgumentException("Invalid fluid reply count");
        }
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }

    /**
     * Opens reactor {@code unit}'s catalyst menu (W3.2), its structure at {@code origin}, for a player who may build there
     * and stands within {@code reach}; false where the reactor has no zones. The page's opening request (W4.6) calls it.
     */
    public static boolean openReactorCatalyst(ServerPlayer player, net.minecraft.core.BlockPos origin, double reach, long unit) {
        var world = FluidWorldAuthority.find(player.server).orElse(null);
        if (world == null || world.reactorZones(unit) <= 0 || !mayFill(player, origin, reach)) return false;
        player.openMenu(new net.minecraft.world.SimpleMenuProvider((container, inventory, p) -> com.wormzjl.icheme.world.inventory.ReactorCatalystMenu.of(container, inventory, origin, reach, unit, world),
                net.minecraft.network.chat.Component.translatable("gui.icheme.reactor_catalyst.title")), buffer -> com.wormzjl.icheme.world.inventory.ReactorCatalystMenu.write(buffer, origin, reach, unit));
        return true;
    }

    /** Whether {@code player} may move items in and out of the vessel at {@code origin}: they may build there and stand within {@code reach}. */
    private static boolean mayFill(ServerPlayer player, net.minecraft.core.BlockPos origin, double reach) {
        return !(player instanceof net.neoforged.neoforge.common.util.FakePlayer) && player.mayBuild() && !player.isSpectator() && player.level().mayInteract(player, origin)
                && FluidDeviceMenu.atEquipment(reach, Math.sqrt(player.distanceToSqr(origin.getCenter())));
    }

    /**
     * Opens adsorber set {@code unit}'s adsorbent menu (batch 2026-12-25-pressure-swing-adsorption, W1), its structure at
     * {@code origin}, for a player who may build there and stands within {@code reach}; false where the unit is no adsorber set.
     */
    public static boolean openAdsorberCharge(ServerPlayer player, net.minecraft.core.BlockPos origin, double reach, long unit) {
        var world = FluidWorldAuthority.find(player.server).orElse(null);
        if (world == null || world.adsorberCharge(unit) == null || !mayFill(player, origin, reach)) return false;
        player.openMenu(new net.minecraft.world.SimpleMenuProvider((container, inventory, p) -> com.wormzjl.icheme.world.inventory.AdsorberChargeMenu.of(container, inventory, origin, reach, unit, world),
                net.minecraft.network.chat.Component.translatable("gui.icheme.adsorber_charge.title")), buffer -> com.wormzjl.icheme.world.inventory.AdsorberChargeMenu.write(buffer, origin, reach, unit));
        return true;
    }

    /** An adsorber set's page asks for its adsorbent menu (batch 2026-12-25-pressure-swing-adsorption, W1): the open device page's container. */
    public record AdsorberChargeOpen(int container) implements CustomPacketPayload {
        public static final Type<AdsorberChargeOpen> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "adsorber_charge_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AdsorberChargeOpen> STREAM_CODEC = StreamCodec.of((b, p) -> b.writeVarInt(p.container),
                b -> new AdsorberChargeOpen(b.readVarInt()));

        @Override public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** A trickle-bed reactor's page asks for its catalyst menu (W3.2's screen): the open device page's container. */
    public record ReactorCatalystOpen(int container) implements CustomPacketPayload {
        public static final Type<ReactorCatalystOpen> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "reactor_catalyst_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ReactorCatalystOpen> STREAM_CODEC = StreamCodec.of((b, p) -> b.writeVarInt(p.container),
                b -> new ReactorCatalystOpen(b.readVarInt()));

        @Override public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Opens the item menu of a structure's unit: the player, the structure's origin and reach, and the unit. */
    private interface BedMenu {
        boolean open(ServerPlayer player, net.minecraft.core.BlockPos origin, double reach, long unit);
    }

    /**
     * The vessel of the open device page {@code container}, of kind {@code kind}, opens its item menu in place of the page: the
     * page's own menu, still valid, on such a structure; the unit is the structure's, never the client's word. A player away
     * from the vessel is told {@code away}, to stand at it.
     */
    private static void openBed(int container, IPayloadContext context, com.wormzjl.icheme.science.equipment.EquipmentShape.Kind kind, String away, BedMenu opened) {
        if (!(context.player() instanceof ServerPlayer player) || !(player.containerMenu instanceof FluidDeviceMenu menu) || menu.containerId != container
                || !menu.stillValid(player)) return;
        var vessel = com.wormzjl.icheme.world.level.block.EquipmentStructure.find(player.serverLevel(), menu.position());
        if (vessel == null || vessel.shape().kind() != kind) return;
        var cell = com.wormzjl.icheme.science.equipment.ShapeRasterizer.fluidCell(vessel.shape());
        if (cell == null) return;
        var node = vessel.origin().offset(cell.x(), cell.y(), cell.z());
        if (!(player.serverLevel().getBlockEntity(node) instanceof com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity entity) || entity.fluidIdentity() == 0) return;
        double reach = FeederNetwork.reach(vessel);
        if (!FluidDeviceMenu.atEquipment(reach, Math.sqrt(player.distanceToSqr(vessel.origin().getCenter())))) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable(away), true);
            return;
        }
        opened.open(player, vessel.origin(), reach, entity.fluidIdentity());
    }

    private static void openReactorCatalyst(ReactorCatalystOpen payload, IPayloadContext context) {
        openBed(payload.container(), context, com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.TRICKLE_BED_REACTOR, "gui.icheme.reactor_catalyst.at_equipment", FluidNetwork::openReactorCatalyst);
    }

    private static void openAdsorberCharge(AdsorberChargeOpen payload, IPayloadContext context) {
        openBed(payload.container(), context, com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.ADSORBER, "gui.icheme.adsorber_charge.at_equipment", FluidNetwork::openAdsorberCharge);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar=event.registrar(NetworkProtocol.VERSION).executesOn(HandlerThread.MAIN);
        registrar.playToServer(EditPayload.TYPE,EditPayload.STREAM_CODEC,FluidNetwork::edit);
        registrar.playToServer(TrimPayload.TYPE,TrimPayload.STREAM_CODEC,(payload,context)->{
            if(context.player() instanceof ServerPlayer player)exchangerTrim(payload,player);
        });
        registrar.playToServer(RecoverPayload.TYPE,RecoverPayload.STREAM_CODEC,FluidNetwork::recover);
        registrar.playToServer(BoundaryPayload.TYPE,BoundaryPayload.STREAM_CODEC,FluidNetwork::unitBoundary);
        registrar.playToServer(ConverterEditPayload.TYPE,ConverterEditPayload.STREAM_CODEC,(payload,context)->{if(context.player() instanceof ServerPlayer player)converterEdit(payload,player);});
        registrar.playToServer(PartnerPayload.TYPE,PartnerPayload.STREAM_CODEC,(payload,context)->{if(context.player() instanceof ServerPlayer player)openPartner(payload,player);});
        registrar.playToServer(LinesPayload.TYPE,LinesPayload.STREAM_CODEC,(payload,context)->{if(context.player() instanceof ServerPlayer player)checkLines(payload,player);});
        registrar.playToServer(ReactorCatalystOpen.TYPE,ReactorCatalystOpen.STREAM_CODEC,FluidNetwork::openReactorCatalyst);
        registrar.playToServer(AdsorberChargeOpen.TYPE,AdsorberChargeOpen.STREAM_CODEC,FluidNetwork::openAdsorberCharge);
        registrar.playToServer(SensorChannels.TYPE,SensorChannels.STREAM_CODEC,(payload,context)->{if(context.player() instanceof ServerPlayer player)sensorChannels(payload,player);});
        registerDisplays(event,registrar);
        registrar.playToClient(StaticPayload.TYPE,StaticPayload.STREAM_CODEC,(payload,context)->{
            if(context.player().containerMenu instanceof FluidDeviceMenu menu&&menu.containerId==payload.menuId&&menu.identity()==payload.identity)menu.acceptStatic(decodeStatic(payload.json));
        });
        registrar.playToClient(LivePayload.TYPE,LivePayload.STREAM_CODEC,(payload,context)->{
            if(context.player().containerMenu instanceof FluidDeviceMenu menu&&menu.containerId==payload.menuId&&menu.identity()==payload.identity)menu.acceptLive(decodeLive(payload.json));
        });
        registrar.playToClient(RepliesPayload.TYPE,RepliesPayload.CODEC,(payload,context)->{
            if(context.player().containerMenu instanceof FluidDeviceMenu menu&&menu.containerId==payload.menuId&&menu.identity()==payload.identity)menu.acceptReplies(payload.replies);
        });
        registrar.playToClient(ConversionRulesSync.TYPE,ConversionRulesSync.STREAM_CODEC,(payload,context)->acceptConversionRules(payload));
    }
    public static StaticData decodeStatic(String json){return Objects.requireNonNull(JSON.fromJson(json,StaticData.class));}
    public static LiveData decodeLive(String json){return Objects.requireNonNull(JSON.fromJson(json,LiveData.class));}

    // ---- server: scheduled snapshots and requested cached opening delivery ----

    /** Captures one coherent GUI snapshot at a presentation bucket; no viewer-specific reply is cached. */
    public static MenuData snapshot(FluidWorldAuthority world,WorldTopologyLedger.Registration record,FluidView view){
        if(view.identity()!=record.device().id()||view.inputRevision()!=record.revision())
            throw new IllegalArgumentException("Presentation snapshot registration mismatch");
        return new MenuData(record.device().hydraulicKind(),view,Controls.from(record),world.components(),world.presets(),"",
            world.materialNames(),world.molecularWeights(),world.instruments().sensorReadings(record.device().id(),view),reserved(valveData(world,record,view),world.columnBoundary(record.device().id())),
            hostData(world,record.device().id()),world.instruments().cards(record.device().id(),view));
    }
    /** A heat side's or an in-line mover's own controller for its screen (brief 9), or null for a device of another kind. */
    private static HostData hostData(FluidWorldAuthority world,long id){
        var word=world.controls().hostWord(id);
        return word==null?null:new HostData(word,world.controls().holder(id));
    }
    /** The opening of valve {@code id} as its screen reads it, 0 to 1, or NaN where it has none or no signal (the column's Operation tab, C7). */
    public static double opening(FluidWorldAuthority world,long id){var record=world.registrations().get(id);if(record==null)return Double.NaN;var data=valveState(world,record,world.view(id));return data==null||!data.configured()?Double.NaN:data.opening();}
    /** A valve's screen data: its opening and words, and for a control valve that takes a selection the sensors linked to it (ValveSignal.choices). */
    private static ValveData reserved(ValveData data,boolean reserved){return data==null?null:data.reserved(reserved);}
    private static ValveData valveData(FluidWorldAuthority world,WorldTopologyLedger.Registration record,FluidView view){
        var state=valveState(world,record,view);
        if(state==null||!(record.device().control() instanceof FlowControl.ControlValve law)||com.wormzjl.icheme.runtime.control.ValveSignal.exempt(law))return state;
        var sensors=com.wormzjl.icheme.runtime.control.ValveSignal.choices(world,record.device().id()).stream().limit(64)
            .map(c->new ValveSensor(c.sensor().instance(),c.label(),c.sensor().kind(),c.position()!=null,c.position()==null?0:c.position().asLong(),c.mount(),c.equipment())).toList();
        var controllerSensor=world.controls().valveSensorLabel(record.device().id());
        return new ValveData(state.configured(),state.opening(),state.status(),sensors,false,controllerSensor);
    }
    /** A valve's opening and its controller's words, as its screen reads them; a control valve with no sensor selected, or one not linked, reads NO SIGNAL and stands open. */
    private static ValveData valveState(FluidWorldAuthority world,WorldTopologyLedger.Registration record,FluidView view){
        if(!(record.device().control() instanceof FlowControl.Valve valve)||valve instanceof FlowControl.Turbine)return null;
        if(valve instanceof FlowControl.ControlValve law&&!com.wormzjl.icheme.runtime.control.ValveSignal.signal(world,record.device().id(),law))
            return new ValveData(false,1,ValveData.NO_SIGNAL);
        if(valve.bare())return new ValveData(false,1,"Lacking components");
        double head=view.devicePressureChange()==null?0:Math.max(0,view.devicePressureChange());
        double rho=view.state()==null?1:view.state().mass()/Math.max(1e-300,view.state().volume());
        var reading=world.instrumentPipeReading(record.device().id());double flow=reading==null?view.massFlow():reading.massFlow();if(reading!=null&&reading.volumeFlow()!=null&&reading.volumeFlow()!=0)rho=reading.massFlow()/reading.volumeFlow();
        double d=record.device().geometry().diameter(),u=view.status().contains("/ CLOSED")?0:view.status().contains("/ VALVE_OPEN")?1:FlowControl.opening(flow,head,rho,Math.PI*d*d/4);
        if(view.status().contains("CONTROL_CONFLICT")||view.status().contains("VALVE_CONFLICT"))return new ValveData(true,u,"Control conflict; holding opening");
        if(view.status().contains("STANDING_OPEN"))return new ValveData(true,u,"Standing open; a lower flow target on this line regulates");
        if(view.committedTick()==0&&view.state()==null&&reading==null)return new ValveData(true,u,"Signal unavailable");
        boolean limited;
        if(valve.pressureControl())limited=view.state()==null||Math.abs(view.state().pressure()-valve.targetPressure())>Math.max(.01,1e-6*valve.targetPressure());
        else if(valve instanceof FlowControl.ControlValve modular){double measured=modular.source()==FlowControl.ValveSource.MASS_FLOW?flow:reading!=null&&reading.volumeFlow()!=null?reading.volumeFlow():Double.NaN;limited=!Double.isFinite(measured)||Math.abs(measured-modular.target())>Math.max(1e-10,1e-6*modular.target());}
        else limited=false;
        return new ValveData(true,u,u<=1e-8?(limited?"Closed / target limited":"Closed"):u>=1-1e-8?(limited?"Fully open / target limited":"Fully open"):"Regulating");
    }
    /** Sends a published snapshot to an installed, requested menu; replay uses an empty reply. The presentation checked
     * that the menu is open ({@code FluidPresentation.Host.open}) and the snapshot is its device's. */
    public static void deliver(FluidDeviceMenu menu,boolean withStatic,MenuData data,List<FluidPresentation.Reply> replies) {
        var player=menu.serverPlayer();
        menu.publishedConverter(data.view().converter(), replies);
        if(withStatic) {
            PacketDistributor.sendToPlayer(player,new StaticPayload(menu.containerId,menu.identity(),JSON.toJson(data.staticData(data.view().inputRevision()))));
            FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.menuPackets);FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.staticPayloads);
        }
        PacketDistributor.sendToPlayer(player,new LivePayload(menu.containerId,menu.identity(),JSON.toJson(new LiveData(data.view(),data.controls(),"",data.sensors(),data.valve(),data.host(),data.analysers()))));
        FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.menuPackets);
        for(int offset=0;offset<replies.size();offset+=RepliesPayload.MAXIMUM){
            var page=replies.subList(offset,Math.min(replies.size(),offset+RepliesPayload.MAXIMUM));
            PacketDistributor.sendToPlayer(player,new RepliesPayload(menu.containerId,menu.identity(),page));
            FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.menuPackets);
        }
        // The field guide's still steps (batch 2026-11-12-tutorial-system, P2b): what this player was shown, a read.
        if(data.view().still()!=null)com.wormzjl.icheme.runtime.tutorial.TutorialTriggers.stillShown(player,data.view().still());
        // The steam chapter's running step (steam generation WP10): the boiler page's published view, a read.
        var boiler=data.view().boiler();
        if(boiler!=null)com.wormzjl.icheme.runtime.tutorial.TutorialTriggers.boilerShown(player,boiler.pressure(),boiler.setInForce(),boiler.steam()==null?0:boiler.steam());
    }

    // ---- server: inputs are queued, never answered here ----

    /** Finds the exact open menu. Permission failures on a matching menu receive a correlated refusal. */
    private static FluidDeviceMenu menu(ServerPlayer player,int container,BlockPos position,long identity,long command) {
        if(player.containerMenu instanceof FluidDeviceMenu menu&&menu.containerId==container&&menu.identity()==identity&&menu.position().equals(position)&&menu.acceptsCommand(command))return menu;
        return null;
    }

    private static boolean allowed(ServerPlayer player,FluidDeviceMenu menu){
        return menu.stillValid(player)&&!menu.debug()&&player.mayBuild()&&!player.isSpectator()&&player.level().mayInteract(player,menu.position());
    }

    private static void queue(FluidWorldAuthority world,FluidDeviceMenu menu,long command,java.util.function.Consumer<Runnable> dispatch){
        if(!world.queueDeviceCommand(menu.identity(),done->{
            try{dispatch.accept(done);}catch(RuntimeException rejected){
                world.input(menu,command,null,reason(rejected),null);
                done.run();
            }
        }))world.input(menu,command,null,"The device is unavailable or its command queue is full",null);
    }

    private static boolean allowed(FluidWorldAuthority world,ServerPlayer player,FluidDeviceMenu menu,long command){
        if(allowed(player,menu))return true;
        world.input(menu,command,null,"You cannot operate this device",null);
        return false;
    }

    /**
     * A machine that is its own driver edits its shaft settings from its own device page (owner 2026-12-12: a gas turbine's or
     * a combustion engine's run switch, Speed or Duty and set point stand on the page its right-click opens; 2026-12-21: a
     * steam turbine's Trip and Run, Speed, Flow or Pressure and set speed too) through the machine pages' edit,
     * {@code machine_edit}: the page in container {@code container} is this player's fluid menu, its command {@code command}
     * (the edit's sequence). Checked as the fluid page's edits are ({@link #allowed}), then as the machine page's
     * ({@code MachineNetwork.checked}), queued as a {@link com.wormzjl.icheme.runtime.fluid.ShaftTrains.Configure}; its outcome
     * is the menu's reply on its next bucket. False when the player's open menu is no fluid menu in that container (the
     * machine page's route then).
     */
    public static boolean shaftEdit(ServerPlayer player,int container,long command,
                                    java.util.function.Function<com.wormzjl.icheme.runtime.fluid.ShaftUnit,com.wormzjl.icheme.runtime.fluid.ShaftUnit.Settings> next){
        if(!(player.containerMenu instanceof FluidDeviceMenu menu)||menu.containerId!=container)return false;
        if(!menu.acceptsCommand(command))return true;
        FluidWorldAuthority.find(player.server).ifPresent(world->{
            if(!allowed(world,player,menu,command))return;
            String refusal;
            try{
                var unit=world.shafts().unitOfDevice(menu.identity());
                if(unit==null||!(unit.kind().primeMover()||unit.kind()==com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.STEAM_TURBINE))refusal="this device sets no shaft";
                else refusal=world.shafts().queue(new com.wormzjl.icheme.runtime.fluid.ShaftTrains.Configure(unit.id(),next.apply(unit)),
                        result->world.input(menu,command,null,result,null))?null:"the shaft queue is full";
            }catch(RuntimeException rejected){refusal=reason(rejected);}
            if(refusal!=null)world.input(menu,command,null,refusal,null);
        });
        return true;
    }

    public static void recoverSolids(FluidDeviceMenu menu,long revision,long command){
        PacketDistributor.sendToServer(new RecoverPayload(menu.containerId,menu.position(),menu.identity(),revision,command));
    }
    public static void unitBoundary(FluidDeviceMenu menu,long command,boolean boundary){
        PacketDistributor.sendToServer(new BoundaryPayload(menu.containerId,menu.position(),menu.identity(),command,boundary));
    }
    private static void unitBoundary(BoundaryPayload payload,IPayloadContext context){if(context.player() instanceof ServerPlayer player)unitBoundary(payload,player);}

    /** Queues the mark on what is queued for the valve: the page asks for a state and not for a change, so no revision can make it stale. */
    public static void unitBoundary(BoundaryPayload payload,ServerPlayer player) {
        var menu=menu(player,payload.menuId,payload.position,payload.identity,payload.command);
        if(menu==null)return;
        FluidWorldAuthority.find(player.server).ifPresent(world->{
            if(!allowed(world,player,menu,payload.command))return;
            queue(world,menu,payload.command,done->{
                var record=world.registrations().get(payload.identity);
                if(record==null||record.device().cutoff()!=PhysicalFluidTopology.Cutoff.CHECK)throw new IllegalArgumentException("This pipe has no check valve");
                var event=world.unitBoundary(payload.identity,payload.boundary);
                if(event!=null)menu.changedRevision(record.revision(),Math.addExact(record.revision(),1));
                world.input(menu,payload.command,event,null,null);
                world.afterDeviceEvent(event,done);
            });
        });
    }
    private static void recover(RecoverPayload payload,IPayloadContext context){if(context.player() instanceof ServerPlayer player)recover(payload,player);}

    public static void recover(RecoverPayload payload,ServerPlayer player) {
        var menu=menu(player,payload.menuId,payload.position,payload.identity,payload.command);
        if(menu==null)return;
        FluidWorldAuthority.find(player.server).ifPresent(world->{
            if(!allowed(world,player,menu,payload.command))return;
            // The solids go to the player's inventory: only at the equipment (brief 14, 6.1), not from a page opened from afar.
            if(!menu.atEquipment(player)){world.input(menu,payload.command,null,FluidDeviceMenu.AT_EQUIPMENT,null);return;}
            queue(world,menu,payload.command,done->{
                var record=registration(world,menu,payload.command,payload.revision);
                var event=world.recoverFilter(payload.identity,record.revision(),player);
                menu.changedRevision(record.revision(),Math.addExact(record.revision(),1));
                world.input(menu,payload.command,event,null,null);
                world.afterDeviceEvent(event,done);
            });
        });
    }

    /**
     * A composition sensor's channels edit from its host's Analyser page (brief 12): checked and committed as
     * {@code InstrumentService.channels} does, its outcome a reply on the device's schedule (a refusal's words name why).
     */
    public static void sensorChannels(SensorChannels payload,ServerPlayer player) {
        var menu=menu(player,payload.menuId,payload.position,payload.identity,payload.command);
        if(menu==null)return;
        FluidWorldAuthority.find(player.server).ifPresent(world->{
            String refusal=!menu.stillValid(player)||menu.debug()||!player.level().mayInteract(player,menu.position())?"message.icheme.sensor.channels.reader"
                    :world.instruments().channelsAnswer(player,new Instrument.Key(payload.identity,payload.mount),payload.instance,payload.revision,payload.channels);
            world.input(menu,payload.command,null,refusal,"message.icheme.sensor.channels.applied");
        });
    }
    public static void sensorChannels(FluidDeviceMenu menu,String mount,java.util.UUID instance,long revision,long command,List<com.wormzjl.icheme.runtime.instrument.Sensor.Channel> channels){
        PacketDistributor.sendToServer(new SensorChannels(menu.containerId,menu.position(),menu.identity(),mount,instance,revision,command,channels));
    }
    public static void openPartner(FluidDeviceMenu menu){PacketDistributor.sendToServer(new PartnerPayload(menu.containerId,menu.position(),menu.identity()));}
    public static void checkLines(FluidDeviceMenu menu,long command){PacketDistributor.sendToServer(new LinesPayload(menu.containerId,menu.position(),menu.identity(),command));}

    /** Walk the lines at the request's turn, after earlier edits to either side have committed. */
    public static void checkLines(LinesPayload payload,ServerPlayer player) {
        var menu=menu(player,payload.menuId,payload.position,payload.identity,payload.command);
        if(menu==null)return;
        FluidWorldAuthority.find(player.server).ifPresent(world->{
            if(!menu.stillValid(player)||player.isSpectator())return;
            queue(world,menu,payload.command,done->{
                var own=world.registrations().get(payload.identity);
                if(own==null||own.device().heat()==null)throw new IllegalArgumentException("This device has no exchanger lines");
                var at=own.device().position();
                var level=player.server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,ResourceLocation.parse(at.dimension())));
                var cell=new BlockPos(at.x(),at.y(),at.z());
                if(level==null||!level.isLoaded(cell)||!(level.getBlockEntity(cell) instanceof FluidView.Receiver receiver)||receiver.fluidIdentity()!=payload.identity)
                    throw new IllegalArgumentException("The heat side is unavailable");
                var entry=com.wormzjl.icheme.runtime.assembly.AssemblyService.validate(level,cell);
                if(entry==null)throw new IllegalArgumentException("This device has no exchanger lines to check");
                world.input(menu,payload.command,null,null,"message.icheme.fluid.lines_checked");
                done.run();
            });
        });
    }
    /**
     * Opens a heat side's partner: the partner's own cell opens its menu, which replays the partner's last snapshot as
     * any opening does. Nothing is queued. A partner whose cell is not loaded, or in another dimension, opens nothing.
     */
    public static void openPartner(PartnerPayload payload,ServerPlayer player) {
        if(!(player.containerMenu instanceof FluidDeviceMenu menu))return;
        if(menu.containerId!=payload.menuId||menu.identity()!=payload.identity||!menu.position().equals(payload.position)||!menu.stillValid(player)||player.isSpectator())return;
        FluidWorldAuthority.find(player.server).ifPresent(world->{
            var own=world.registrations().get(payload.identity);var heat=own==null?null:own.device().heat();
            var partner=heat==null?null:world.registrations().get(heat.partner());if(partner==null)return;
            var at=partner.device().position();var level=player.serverLevel();var cell=new BlockPos(at.x(),at.y(),at.z());
            if(at.dimension().equals(level.dimension().location().toString())&&level.isLoaded(cell)
                    &&level.getBlockEntity(cell) instanceof com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity shell&&shell.fluidIdentity()==partner.device().id())
                shell.open(player,menu.debug());
        });
    }
    /**
     * A generator's contents after an edit naming preset {@code id} (WP3b): null keeps {@code kept}, the empty string clears
     * them, an id takes that preset's from the server's own {@code presets}; an unknown id refuses the edit.
     */
    public static Map<String,Map<String,Double>> contentsOf(String id,Map<String,Map<String,Double>> kept,List<FluidPresetCatalog.Preset> presets) {
        if(id==null)return kept;
        if(id.isEmpty())return Map.of();
        for(var preset:presets)if(preset.id().equals(id))return preset.contents();
        throw new IllegalArgumentException("Unknown fluid preset "+id);
    }
    public static void sendEdit(FluidDeviceMenu menu,long revision,long command,Controls controls){
        PacketDistributor.sendToServer(new EditPayload(menu.containerId,menu.position(),menu.identity(),revision,command,JSON.toJson(controls)));
    }
    private static void edit(EditPayload payload,IPayloadContext context){if(context.player() instanceof ServerPlayer player)edit(payload,player);}

    public static void sendExchangerTrim(FluidDeviceMenu menu,long revision,long command,HeatUnit.Control control) {
        PacketDistributor.sendToServer(new TrimPayload(menu.containerId,menu.position(),menu.identity(),revision,command,
                control.mode(),control.target(),control.lowLimit(),control.share()));
    }

    static void exchangerTrim(TrimPayload payload,ServerPlayer player) {
        var menu=menu(player,payload.menuId,payload.position,payload.identity,payload.command);
        if(menu==null)return;
        FluidWorldAuthority.find(player.server).ifPresent(world->{
            if(!allowed(world,player,menu,payload.command))return;
            try {
                var control=new HeatUnit.Control(payload.mode,payload.target,payload.lowLimit,payload.share);
                var record=trimSide(world,registration(world,menu,payload.command,payload.revision));
                record.device().heat().withTrim(control);
                if(control.mode()==HeatUnit.Mode.OUTLET_TEMPERATURE)world.model().domain().requireInputTemperature(control.target());
                if(control.lowLimit()>0)world.model().domain().requireInputTemperature(control.lowLimit());
                var request=new DeviceEdit(world,menu,player,payload.command,payload.revision,null,null,control);
                if(!world.queueDeviceSettings(record.device().id(),DEVICE_EDITS,request))
                    world.input(menu,payload.command,null,"The device is unavailable or its command queue is full",null);
            } catch(RuntimeException rejected) {
                world.input(menu,payload.command,null,reason(rejected),null);
            }
        });
    }

    private static WorldTopologyLedger.Registration trimSide(FluidWorldAuthority world,WorldTopologyLedger.Registration own) {
        var heat=own.device().heat();
        if(heat!=null&&heat.fittedBypass())return own;
        if(heat!=null&&heat.physicalBypassOnly()) {
            var partner=world.registrations().get(heat.partner());
            var other=partner==null?null:partner.device().heat();
            if(other!=null&&other.fittedBypass()&&other.exchangerBypass()==heat.exchangerBypass()
                    &&other.partner()==own.device().id())return partner;
        }
        throw new IllegalArgumentException("This exchanger has no installed bypass");
    }

    private record DeviceEdit(FluidWorldAuthority world, FluidDeviceMenu menu, ServerPlayer player, long command,
                              long revision, Controls baseline, Controls asked, HeatUnit.Control trim) {}
    private record DeviceEdits(WorldTopologyLedger.Registration record, Controls projected, EditPlan plan,
                               List<DeviceEdit> accepted) {}
    private static final ColumnOperatorQueue.Batch<DeviceEdit> DEVICE_EDITS =
            new ColumnOperatorQueue.Batch<>(DeviceEdit.class, FluidNetwork::applyEdits);

    /** Validate the form before admitting it. Recheck against current facts at its scheduled drain. */
    public static void edit(EditPayload payload,ServerPlayer player) {
        var menu=menu(player,payload.menuId,payload.position,payload.identity,payload.command);
        if(menu==null)return;
        FluidWorldAuthority.find(player.server).ifPresent(world->{
            if(!allowed(world,player,menu,payload.command))return;
            try{
                var controls=Objects.requireNonNull(JSON.fromJson(payload.json,Controls.class),"Missing fluid controls");
                var record=registration(world,menu,payload.command,payload.revision);
                var current = editControls(world, record);
                prepareEdit(world, record, validBurnerStop(world, record.device().heat(), current, controls));
                var baseline = menu.draftBaseline(payload.revision, current);
                var request = new DeviceEdit(world, menu, player, payload.command, payload.revision, baseline, controls, null);
                if (world.queueDeviceSettings(menu.identity(), DEVICE_EDITS, request))
                    menu.rememberDraft(payload.revision, controls);
                else
                    world.input(menu, payload.command, null, "The device is unavailable or its command queue is full", null);
            }catch(RuntimeException rejected){world.input(menu,payload.command,null,reason(rejected),null);}
        });
    }

    private static Controls editControls(FluidWorldAuthority world, WorldTopologyLedger.Registration record) {
        var controls = Controls.from(record);
        var still = record.device().stillPot() ? world.stills().unit(record.device().id()) : null;
        if (still == null) return controls;
        boolean closed = Double.isInfinite(still.reflux());
        return controls.withStill(new StillControls(still.firing(), closed ? 0 : Math.min(MAXIMUM_REFLUX, still.reflux()), closed));
    }

    /** Project all requests before fencing the net changes. Heater coils share their burner settings. */
    private static void applyEdits(List<DeviceEdit> requests, Runnable done) {
        var world = requests.getFirst().world();
        var devices = new LinkedHashMap<Long, DeviceEdits>();
        var preceding = new IdentityHashMap<FluidDeviceMenu, Controls>();
        for (var request : requests) {
            var menu = request.menu();
            try {
                var record = registration(world, menu, request.command(), request.revision());
                if (request.trim() != null) record = trimSide(world, record);
                var heat = record.device().heat();
                long id = record.device().id();
                long key = heat != null && heat.burners() && heat.partner() > 0 ? Math.min(id, heat.partner()) : id;
                var same = devices.get(key);
                var combined = same == null ? editControls(world, record) : same.projected();
                EditPlan plan;
                if (request.trim() != null) {
                    // Project station and trim on one registration revision; either menu can send either field.
                    var base = same == null ? new EditPlan(record.device(), record.spec(), null) : same.plan();
                    var device = base.device().withHeat(base.device().heat().withTrim(request.trim()));
                    plan = new EditPlan(device, base.spec(), base.still());
                } else {
                    var baseline = preceding.getOrDefault(menu, request.baseline());
                    combined = validBurnerStop(world, heat, combined, mergeEdits(combined, baseline, request.asked()));
                    plan = prepareEdit(world, record, combined);
                    if (same != null && heat != null && heat.fittedBypass()) {
                        var device = plan.device().withHeat(plan.device().heat().withTrim(same.plan().device().heat().trim()));
                        plan = new EditPlan(device, plan.spec(), plan.still());
                    }
                    preceding.put(menu, request.asked());
                }
                var accepted = same == null ? new ArrayList<DeviceEdit>() : same.accepted();
                accepted.add(request);
                devices.put(key, new DeviceEdits(record, combined, plan, accepted));
            } catch (RuntimeException rejected) {
                world.input(menu, request.command(), null, reason(rejected), null);
            }
        }
        if (devices.isEmpty()) {
            done.run();
            return;
        }
        int[] remaining = {devices.size()};
        for (var edits : devices.values()) applyEdit(world, edits, () -> {
            if (--remaining[0] == 0) done.run();
        });
    }

    private static void applyEdit(FluidWorldAuthority world, DeviceEdits edits, Runnable done) {
        var plan = edits.plan();
        long id = plan.device().id();
        WorldTopologyLedger.Event event;
        try {
            event = world.edit(id, edits.record().revision(), plan.device(), plan.spec());
        } catch (RuntimeException rejected) {
            for (var request : edits.accepted()) world.input(request.menu(), request.command(), null, reason(rejected), null);
            done.run();
            return;
        }
        if (event != null) {
            for (var request : edits.accepted()) for (var edit : event.edits()) {
                if (edit.id() != request.menu().identity()) continue;
                long revision = edit.replacement().revision();
                request.menu().changedRevision(revision - 1, revision);
            }
        }
        world.afterDeviceEvent(event, () -> {
            String refusal = null;
            try {
                var still = plan.still();
                var old = still == null ? null : world.stills().unit(id);
                if (still != null && (old == null || old.firing() != still.firing() || old.reflux() != still.ratio())) {
                    var player = edits.accepted().getLast().player();
                    var shown = still.firing() == 0 && !player.hasDisconnected() ? stillFiringView(world, id) : null;
                    refusal = world.stillSettings(id, still.firing(), still.ratio());
                    if (refusal == null && shown != null) {
                        try { com.wormzjl.icheme.runtime.tutorial.TutorialTriggers.stillFiringOff(player, shown); }
                        catch (RuntimeException failure) { IChemE.LOGGER.debug("Could not record still firing guide step for device {}", id, failure); }
                    }
                }
            } catch (RuntimeException rejected) {
                refusal = reason(rejected);
            } finally {
                done.run();
            }
            for (var request : edits.accepted()) world.input(request.menu(), request.command(), event, refusal, null);
        });
    }

    private static Controls validBurnerStop(FluidWorldAuthority world, HeatUnit heat, Controls current, Controls asked) {
        if (heat == null || !heat.burners() || asked.power() != Power.OFF) return asked;
        double target = stoppedBurnerTarget(world.model().domain(), current.temperature(), asked.temperature());
        return target == asked.temperature() ? asked : asked.withBurnerSettings(target, Power.OFF);
    }

    /**
     * The refusal of safety valve set pressure {@code relief} on {@code spec} where it does not lie above the unit's pressure set
     * ({@link FluidDeviceSpec#pressureSet}), naming that set: a desalter's pressure control set, else a boiler's drum pressure
     * set; null where it does or the unit has neither.
     */
    static String reliefBelowSet(FluidDeviceSpec spec,double relief){
        double set=spec.pressureSet();
        if(!(spec.relief()>0&&set>0)||relief>set)return null;
        return spec.controlPressure()>0?"The safety valve's set pressure must lie above the desalter's pressure control set"
                :"The safety valve's set pressure must lie above the drum pressure set";
    }

    /** An out-of-range radiant setpoint leaves the last valid target alone when switching the burners off. */
    static double stoppedBurnerTarget(com.wormzjl.icheme.science.fluid.thermo.FluidDomain domain, double current, double asked) {
        try {
            domain.requireInputTemperature(asked);
            return asked;
        } catch (IllegalArgumentException invalid) {
            return current;
        }
    }

    /** An unchanged form value leaves the projected setting alone. Repeated submissions from one menu can undo its earlier draft. */
    static Controls mergeEdits(Controls current, Controls baseline, Controls asked) {
        return new Controls(edited(current.temperature, baseline.temperature, asked.temperature),
                edited(current.pressure, baseline.pressure, asked.pressure), edited(current.diameter, baseline.diameter, asked.diameter),
                edited(current.roughness, baseline.roughness, asked.roughness), edited(current.volumeFlow, baseline.volumeFlow, asked.volumeFlow),
                edited(current.maximumAddedPressure, baseline.maximumAddedPressure, asked.maximumAddedPressure),
                Arrays.equals(baseline.composition, asked.composition) ? current.composition : asked.composition,
                edited(current.solids, baseline.solids, asked.solids),
                edited(current.maximumPressureRatio, baseline.maximumPressureRatio, asked.maximumPressureRatio),
                edited(current.power, baseline.power, asked.power), edited(current.valveSource, baseline.valveSource, asked.valveSource),
                edited(current.massFlow, baseline.massFlow, asked.massFlow), mergeHeat(current.heat, baseline.heat, asked.heat),
                mergeTower(current.tower, baseline.tower, asked.tower), current.fixedMover,
                mergeStill(current.still, baseline.still, asked.still), edited(current.blanket, baseline.blanket, asked.blanket),
                edited(current.relief, baseline.relief, asked.relief), edited(current.sensor, baseline.sensor, asked.sensor),
                edited(current.contentsOf, baseline.contentsOf, asked.contentsOf), mergeDesalter(current.desalter, baseline.desalter, asked.desalter),
                mergeBoiler(current.boiler, baseline.boiler, asked.boiler), edited(current.towerTds, baseline.towerTds, asked.towerTds),
                mergeReactor(current.reactor, baseline.reactor, asked.reactor), mergePurifier(current.purifier, baseline.purifier, asked.purifier));
    }

    /** A reactor's sets (W4.4): the outlet set and each valve's flow set, each left alone where the form did not change it. */
    static ReactorSets mergeReactor(ReactorSets current, ReactorSets baseline, ReactorSets asked) {
        if (asked == null || baseline == null || current == null) return edited(current, baseline, asked);
        double[] now = current.quench(), was = baseline.quench(), want = asked.quench();
        // A form of another layout than the one in force (the reactor rebuilt under it) is taken whole; the engine checks it.
        if (now.length != was.length || was.length != want.length) return asked;
        double[] merged = new double[now.length];
        for (int k = 0; k < merged.length; k++) merged[k] = edited(now[k], was[k], want[k]);
        return new ReactorSets(edited(current.outlet(), baseline.outlet(), asked.outlet()), merged);
    }

    /** An adsorber set's settings, each left alone where the form did not change it. */
    private static PurifierSets mergePurifier(PurifierSets current, PurifierSets baseline, PurifierSets asked) {
        if (asked == null || baseline == null || current == null) return edited(current, baseline, asked);
        return new PurifierSets(edited(current.productSet(), baseline.productSet(), asked.productSet()), edited(current.tailSet(), baseline.tailSet(), asked.tailSet()),
                edited(current.stepMode(), baseline.stepMode(), asked.stepMode()), edited(current.adsorptionSeconds(), baseline.adsorptionSeconds(), asked.adsorptionSeconds()),
                edited(current.feedVolumes(), baseline.feedVolumes(), asked.feedVolumes()), edited(current.purge(), baseline.purge(), asked.purge()),
                asked.equalizations() == baseline.equalizations() ? current.equalizations() : asked.equalizations(), asked.run() == baseline.run() ? current.run() : asked.run());
    }

    /** A desalter's set points, each left alone where the form did not change it (D3). */
    private static DesalterSets mergeDesalter(DesalterSets current, DesalterSets baseline, DesalterSets asked) {
        if (asked == null || baseline == null || current == null) return edited(current, baseline, asked);
        return new DesalterSets(edited(current.pressure(), baseline.pressure(), asked.pressure()), edited(current.interfaceHeight(), baseline.interfaceHeight(), asked.interfaceHeight()),
                edited(current.feedRate(), baseline.feedRate(), asked.feedRate()), edited(current.washRatio(), baseline.washRatio(), asked.washRatio()));
    }

    /** A boiler's set points, each left alone where the form did not change it (WP8). */
    private static BoilerSets mergeBoiler(BoilerSets current, BoilerSets baseline, BoilerSets asked) {
        if (asked == null || baseline == null || current == null) return edited(current, baseline, asked);
        return new BoilerSets(edited(current.set(), baseline.set(), asked.set()),
                edited(current.tds(), baseline.tds(), asked.tds()), asked.on() == baseline.on() ? current.on() : asked.on());
    }

    private static HeatUnit.Control mergeHeat(HeatUnit.Control current, HeatUnit.Control baseline, HeatUnit.Control asked) {
        if (asked == null || baseline == null || current == null) return edited(current, baseline, asked);
        boolean targetEdited = asked.mode() != baseline.mode() || asked.target() != baseline.target();
        return new HeatUnit.Control(targetEdited ? asked.mode() : current.mode(), targetEdited ? asked.target() : current.target(),
                edited(current.lowLimit(), baseline.lowLimit(), asked.lowLimit()), edited(current.share(), baseline.share(), asked.share()));
    }

    private static CoolingTower mergeTower(CoolingTower current, CoolingTower baseline, CoolingTower asked) {
        if (asked == null || baseline == null || current == null) return edited(current, baseline, asked);
        return current.withControl(edited(current.mode(), baseline.mode(), asked.mode()),
                edited(current.speed(), baseline.speed(), asked.speed()), edited(current.setPoint(), baseline.setPoint(), asked.setPoint()));
    }

    /**
     * Boiler {@code current}'s facts with the form's set points {@code asked} (WP8), each checked against its range: the
     * drum set from {@link FluidDeviceSpec#MIN_RELIEF} plus the outlet's loss (0.2 bar) to
     * {@code BoilerLaws.MAX_SET} (101 bar), the target from 500 to 5000 mg/kg, the
     * on/off switch on a fired or electric drum (a kettle's stays as stored).
     */
    /**
     * Tower {@code spec} with the form's blowdown target {@code asked} (WP8 after WP7), kg/kg: from 250 to 5000 mg/kg; the
     * target in force sent back unchanged (a saved 0 stays 0); no tower or no target sent leaves {@code spec} as it is.
     */
    /**
     * Whether a tower's form ends at its blowdown target: a natural-draft tower has no fan control, so its target is all
     * its form sets (its form still carries the tower from {@code from}, which the fan control's edit would refuse).
     */
    static boolean towerTdsOnly(FluidDeviceSpec spec, Controls controls) {
        return spec.tower()!=null&&controls.towerTds!=null
                &&(controls.tower==null||spec.tower().draft()!=com.wormzjl.icheme.science.fluid.network.CoolingTower.Draft.INDUCED);
    }

    static FluidDeviceSpec towerTds(FluidDeviceSpec spec, Double asked) {
        if(spec.tower()==null||asked==null||asked==spec.towerTarget())return spec;
        double t=asked;
        if(!(t>=com.wormzjl.icheme.science.fluid.network.TowerLaws.TDS_MIN&&t<=com.wormzjl.icheme.science.fluid.network.TowerLaws.TDS_MAX))
            throw new IllegalArgumentException("The blowdown target must lie from 250 to 5000 mg/kg");
        return spec.withTowerTds(t);
    }

    static FluidDeviceSpec.Boiler boilerSets(FluidDeviceSpec.Boiler current, BoilerSets asked) {
        double top=com.wormzjl.icheme.science.fluid.network.BoilerLaws.MAX_SET,least=FluidDeviceSpec.MIN_RELIEF+com.wormzjl.icheme.science.fluid.network.BoilerLaws.OUTLET_LOSS;
        if(!(asked.set()>=least*(1-1e-12)&&asked.set()<=top))throw new IllegalArgumentException("The drum pressure set must lie between "+String.format(java.util.Locale.ROOT,"%.2f",least/1e5)+" bar and "+(int)(top/1e5)+" bar");
        if(!(asked.tds()>=com.wormzjl.icheme.science.fluid.network.BoilerLaws.TDS_MIN*(1-1e-12)&&asked.tds()<=com.wormzjl.icheme.science.fluid.network.BoilerLaws.TDS_MAX*(1+1e-12)))
            throw new IllegalArgumentException("Dissolved solids target outside 500 to 5000 mg/kg");
        double tds=Math.clamp(asked.tds(),com.wormzjl.icheme.science.fluid.network.BoilerLaws.TDS_MIN,com.wormzjl.icheme.science.fluid.network.BoilerLaws.TDS_MAX);
        boolean on=current.heater().fired()?asked.on():current.on();
        return new FluidDeviceSpec.Boiler(current.area(),current.rating(),current.heater(),Math.max(asked.set(),least),tds,on);
    }

    /** The most a tail pressure set may be, as a share of the product's: a smaller swing hardly regenerates the beds. */
    private static final double MOST_TAIL=.5;
    /**
     * Vessel {@code spec}, a gas purifier with {@code beds} beds (0: not known), with the settings {@code asked}: the product's pressure
     * above 0 and at most {@code EquipmentShape.MAX_OPERATING_PRESSURE}, the tail's at most half of it, the equalizations at most what the
     * beds can run, every other one in its own range ({@link FluidDeviceSpec.Purifier}). A setting it already holds stays as stored.
     */
    static FluidDeviceSpec purifierSet(FluidDeviceSpec spec,PurifierSets asked,int beds) {
        var held=spec.purifier();
        double top=com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_OPERATING_PRESSURE;
        if(asked.productSet()!=held.productSet()&&!(asked.productSet()>0&&asked.productSet()<=top))
            throw new IllegalArgumentException("The product pressure set must lie above 0 bar and at most "+(int)(top/1e5)+" bar");
        if(asked.tailSet()!=held.tailSet()&&!(asked.tailSet()>=FluidDeviceSpec.Purifier.LEAST_TAIL))
            throw new IllegalArgumentException("The tail gas pressure set must be at least "+FluidDeviceSpec.Purifier.LEAST_TAIL/1e5+" bar");
        if((asked.tailSet()!=held.tailSet()||asked.productSet()!=held.productSet())&&asked.productSet()>0&&!(asked.tailSet()<=MOST_TAIL*asked.productSet()))
            throw new IllegalArgumentException("The tail gas pressure set must be at most half the product's");
        if(asked.stepMode()==null)throw new IllegalArgumentException("Missing what ends a step");
        double least=com.wormzjl.icheme.science.adsorption.SwingSequencer.SHORTEST_STEP,longest=com.wormzjl.icheme.science.adsorption.SwingSequencer.LONGEST_STEP;
        if(!(asked.adsorptionSeconds()>=least&&asked.adsorptionSeconds()<=longest))throw new IllegalArgumentException("The adsorption time must lie from "+(int)least+" to "+(int)longest+" s");
        if(!(asked.feedVolumes()>=FluidDeviceSpec.Purifier.LEAST_FEED_VOLUMES&&asked.feedVolumes()<=FluidDeviceSpec.Purifier.MOST_FEED_VOLUMES))
            throw new IllegalArgumentException("The feed per step must lie from "+FluidDeviceSpec.Purifier.LEAST_FEED_VOLUMES+" to "+(int)FluidDeviceSpec.Purifier.MOST_FEED_VOLUMES+" bed volumes");
        if(!(asked.purge()>=0&&asked.purge()<=FluidDeviceSpec.Purifier.MOST_PURGE))throw new IllegalArgumentException("The purge ratio must lie from 0 to "+(int)FluidDeviceSpec.Purifier.MOST_PURGE);
        int most=beds>1?com.wormzjl.icheme.science.adsorption.CycleChart.mostEqualizations(beds):4;
        if(asked.equalizations()!=held.equalizations()&&!(asked.equalizations()>=FluidDeviceSpec.Purifier.MOST_EQUALIZATIONS&&asked.equalizations()<=most))
            throw new IllegalArgumentException(beds>1?beds+" beds run at most "+most+" equalization"+(most==1?"":"s"):"The equalizations must lie from 0 to "+most);
        return spec.withPurifier(new FluidDeviceSpec.Purifier(asked.productSet(),asked.tailSet(),asked.stepMode(),asked.adsorptionSeconds(),asked.feedVolumes(),asked.purge(),asked.equalizations(),asked.run()));
    }
    /**
     * Vessel {@code spec} with a trickle-bed reactor's sets {@code asked} (W4.4); {@code spec} as it is where it is no reactor or
     * no sets were sent. The outlet set lies above 0 and at most {@code EquipmentShape.MAX_OPERATING_PRESSURE}; each quench flow
     * set lies from 0 to its valve's capacity, and is 0 where its distributor does not inject. A set the
     * reactor already holds stays as stored (a reactor built with no outlet set keeps its 0 while its valves are set).
     */
    static FluidDeviceSpec reactorSets(FluidDeviceSpec spec, ReactorSets asked) {
        var current=spec.reactor();
        if(current==null||asked==null)return spec;
        double outlet=asked.outlet(),top=com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_OPERATING_PRESSURE;
        if(outlet!=current.outletSet()&&!(outlet>0&&outlet<=top))
            throw new IllegalArgumentException("The outlet pressure set must lie above 0 bar and at most "+(int)(top/1e5)+" bar");
        double[] quench=asked.quench(),stored=current.quenchSets();
        if(quench.length!=stored.length)throw new IllegalArgumentException("The reactor's quench valves have changed; reopen its screen");
        for(int k=0;k<quench.length;k++){
            if(quench[k]==stored[k])continue;
            if(!current.injects(k)){quench[k]=0;continue;}
            // A controller's or an older set may stand at the capacity itself, one rounding away.
            double capacity=current.valveCapacity(k);
            if(!(quench[k]>=0&&quench[k]<=capacity*(1+1e-9)))throw new IllegalArgumentException("FV-"+(k+1)+" passes from 0 to "
                    +new java.math.BigDecimal(capacity).round(new java.math.MathContext(4)).stripTrailingZeros().toPlainString()+" kg/s");
            quench[k]=Math.min(quench[k],capacity);
        }
        return spec.withReactor(current.withSets(outlet,quench));
    }

    /** Only a fan tower's leaving-water target can be edited. */
    static CoolingTower towerTarget(CoolingTower current, CoolingTower asked) {
        if (current.draft() != CoolingTower.Draft.INDUCED)
            throw new IllegalArgumentException("Natural-draft cooling towers are passive.");
        return current.withSetPoint(asked.setPoint());
    }

    private static StillControls mergeStill(StillControls current, StillControls baseline, StillControls asked) {
        if (asked == null || baseline == null || current == null) return edited(current, baseline, asked);
        boolean refluxEdited = asked.closed() != baseline.closed() || asked.reflux() != baseline.reflux();
        return new StillControls(edited(current.firing(), baseline.firing(), asked.firing()),
                refluxEdited ? asked.reflux() : current.reflux(), refluxEdited ? asked.closed() : current.closed());
    }

    private static double edited(double current, double baseline, double asked) { return asked == baseline ? current : asked; }
    private static <T> T edited(T current, T baseline, T asked) { return Objects.equals(baseline, asked) ? current : asked; }

    /** The guide observes the previously running still. Its preview cannot veto the firing command. */
    private static FluidView.Still stillFiringView(FluidWorldAuthority world,long device){
        try{return world.view(device).still();}
        catch(RuntimeException failure){
            IChemE.LOGGER.debug("Could not read still firing guide step for device {}",device,failure);
            return null;
        }
    }

    private static WorldTopologyLedger.Registration registration(FluidWorldAuthority world,FluidDeviceMenu menu,long command,long revision){
        var record=world.registrations().get(menu.identity());
        if(record==null||!menu.acceptsRevision(command,revision,record.revision()))throw new IllegalArgumentException("Stale fluid controls");
        return record;
    }

    private record EditPlan(PhysicalFluidTopology.Device device,FluidDeviceSpec spec,StillControls still){}
    private static EditPlan prepareEdit(FluidWorldAuthority world,WorldTopologyLedger.Registration old,Controls controls){
        if(controls.composition().length!=world.components().size())throw new IllegalArgumentException("Composition differs from the server network axis");
        var d=old.device();
        var still=controls.still;
        if(still!=null&&(!d.stillPot()||world.stillDevices(d.id()).isEmpty()))throw new IllegalArgumentException("This device is no longer a batch still");
        var geometry=d.geometry();var control=d.control();var spec=old.spec();var heat=d.heat();
        switch(d.hydraulicKind()) {
            case PIPE,FILTER->{
                geometry=new PipeResistance.Geometry(geometry.length(),controls.diameter,PipeResistance.DEFAULT_ROUGHNESS_METRES,geometry.minorLoss());
                // A pipe's pressure safety valve (batch 2026-11-11-gas-blanketing): its set pressure, inside the valve's range.
                if(spec.relief()>0){if(!spec.reliefTakes(controls.relief))throw new IllegalArgumentException("Set pressure outside the safety valve's range");spec=spec.withRelief(controls.relief,spec.reliefFace());}
            }
            case PUMP->{if(control instanceof FlowControl.Machine m)control=new FlowControl.Machine(m.law(),m.speed(),controls.power==Power.ON,d.kind()==TopologyCompiler.Kind.PIPE?0:controls.volumeFlow,d.kind()==TopologyCompiler.Kind.PIPE?0:controls.pressure);else control=new FlowControl.Pump(controls.volumeFlow,controls.maximumAddedPressure,controls.power==Power.ON);}
            case COMPRESSOR->{
                if(control instanceof FlowControl.Machine m)
                    control=new FlowControl.Machine(m.law(),m.speed(),controls.power==Power.ON,d.kind()==TopologyCompiler.Kind.PIPE?0:controls.volumeFlow,d.kind()==TopologyCompiler.Kind.PIPE?0:controls.pressure);
                else if(control instanceof FlowControl.Compressor c&&!d.ports().isEmpty())
                    control=new FlowControl.Compressor(c.requestedVolumeFlow(),c.maximumPressureRatio(),controls.power==Power.ON,controls.volumeFlow,controls.pressure);
                else control=new FlowControl.Compressor(controls.volumeFlow,controls.maximumPressureRatio,controls.power==Power.ON);
            }
            case VALVE->{
                if(control instanceof FlowControl.ControlValve valve){
                    // An automated shutoff valve (batch 2026-11-15-fluid-interfaces, W7) opens and closes by hand or by its loop, never by this edit.
                    if(valve.onOffValve())throw new IllegalArgumentException("An automated shutoff valve only opens and closes");
                    if(com.wormzjl.icheme.runtime.control.ValveSignal.exempt(valve)){
                        // A valve a running column works keeps its sensor; the player sets its target alone.
                        if(valve.bare())throw new IllegalArgumentException("Lacking components");
                        var source=valve.source();
                        if(source!=FlowControl.ValveSource.PRESSURE){
                            if(controls.valveSource!=FlowControl.ValveSource.MASS_FLOW&&controls.valveSource!=FlowControl.ValveSource.VOLUME_FLOW)throw new IllegalArgumentException("Flowmeter required for flow control");
                            source=controls.valveSource;
                        }else if(controls.valveSource!=FlowControl.ValveSource.PRESSURE)throw new IllegalArgumentException("Pressure probe controls upstream pressure");
                        control=new FlowControl.ControlValve(source,controls.pressure,controls.massFlow,controls.volumeFlow,valve.sensor(),Math.addExact(valve.revision(),1));
                    }else{
                        // The selected sensor (ValveSignal): one linked to the valve, of a kind it regulates on, or none.
                        com.wormzjl.icheme.runtime.instrument.Sensor.Kind kind=null;
                        if(controls.sensor!=null){
                            var chosen=com.wormzjl.icheme.runtime.control.ValveSignal.choices(world,d.id()).stream().filter(c->c.sensor().instance().equals(controls.sensor)).findFirst().orElse(null);
                            if(chosen==null)throw new IllegalArgumentException("That sensor is not linked to this valve");
                            kind=chosen.sensor().kind();
                        }
                        control=com.wormzjl.icheme.runtime.control.ValveSignal.select(valve,controls.sensor,kind,controls.valveSource,controls.pressure,controls.massFlow,controls.volumeFlow);
                    }
                }else control=new FlowControl.PressureValve(controls.pressure);
            }
            // A gas intake is the atmosphere (batch 2026-11-15-fluid-interfaces, W2): nothing on it is the player's to set.
            case GENERATOR->{if(spec.ambient())throw new IllegalArgumentException(com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.waterIntake(old)?"A water intake draws from the water body it touches; it has no settings.":"A gas intake draws the ambient air; it has no settings.");if(d.converterFill())throw new IllegalArgumentException("A liquid hopper gives what its rule makes of its fluid; it has no settings.");spec=new FluidDeviceSpec(spec.volume(),controls.temperature,controls.pressure,controls.composition,controls.solids).withContents(contentsOf(controls.contentsOf,spec.contents(),world.presets()));}
            // A waste outfall is open to the air (batch 2026-11-18-water-intake-outfall): it discharges at the ambient pressure, nothing to set.
            case VOID->{if(spec.ambient())throw new IllegalArgumentException("A waste outfall discharges to the open air; it has no settings.");spec=new FluidDeviceSpec(spec.volume(),spec.temperature(),controls.pressure,spec.composition()).withContents(spec.contents());}
            case RESERVOIR->{
                // A desalter's built-in valves' set points (batch 2026-11-24-test-world-desalter, D3): the pressure in the
                // valve's range and below a fitted safety valve's, the interface in its range. A set the valve already holds
                // stays as it is stored, so one that follows its default keeps following it.
                if(spec.desalterControls()&&controls.desalter!=null){
                    double set=controls.desalter.pressure(),height=controls.desalter.interfaceHeight();
                    if(!(set>=FluidDeviceSpec.MIN_RELIEF&&set<=FluidDeviceSpec.MAX_RELIEF))throw new IllegalArgumentException("Set pressure outside the valve's range");
                    if(!spec.interfaceTakes(height))throw new IllegalArgumentException("Interface height outside the vessel's range");
                    double feed=controls.desalter.feedRate(),ratio=controls.desalter.washRatio();
                    if(!(feed<=com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_FEED_RATE))throw new IllegalArgumentException("Feed rate outside the crude valve's range");
                    if(!(ratio<=com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_WASH_RATIO))throw new IllegalArgumentException("Wash ratio outside the wash valve's range");
                    spec=spec.withDesalter(spec.operatingPressure(),set==spec.controlPressure()?spec.desalterPressure():set,height==spec.interfaceSet()?spec.interfaceHeight():height)
                            .withDesalterFeed(spec.designFeed(),spec.designRatio(),feed==spec.feedSet()?spec.feedRate():feed,ratio==spec.ratioSet()?spec.washRatio():ratio);
                    if(spec.refusesSet(spec.controlPressure()))throw new IllegalArgumentException("The pressure control set must lie below the safety valve's set pressure");
                    if(!(spec.blanket()>0||spec.relief()>0))break;
                }
                // A boiler unit's set points (steam generation batch, WP8; plan 3.3 "Pressures"): the drum set from the least set
                // (the safety valve's least set plus the outlet's 0.2 bar) to the operating range's top and below a fitted safety
                // valve's, the blowdown target inside its range, the on/off switch (a kettle's stays as stored). A change of the
                // set is a registration revision, which recompiles the ports at its outlet.
                if(spec.boiler()!=null&&controls.boiler!=null){
                    spec=spec.withBoiler(boilerSets(spec.boiler(),controls.boiler));
                    if(spec.refusesSet(spec.boiler().set()))throw new IllegalArgumentException("The drum pressure set must lie below the safety valve's set pressure");
                    if(!(spec.blanket()>0||spec.relief()>0))break;
                }
                // A trickle-bed reactor's sets (batch 2026-12-11-catalyst-trickle-bed, W4.4): its outlet pressure set and each
                // quench valve's flow set (reactorSets). A change is a registration revision: the cycle (ReactorOperation.cycle),
                // the port pressures and the quench plan (ReactorCut) and the page (ViewBuilder) read the sets from the registration.
                if(spec.reactor()!=null&&controls.reactor!=null){
                    spec=reactorSets(spec,controls.reactor);
                    if(!(spec.blanket()>0||spec.relief()>0))break;
                }
                // A gas purifier's settings (batch 2026-12-23-test-world-hydroprocessing, PG; the sequencer's with batch
                // 2026-12-25-pressure-swing-adsorption, W3). A change is a registration revision, which recompiles the unit's three
                // ports at their pressures; the unit reads the rest at its next cycle and runs on it from its next bed cycle.
                if(spec.purifier()!=null&&controls.purifier!=null){
                    spec=purifierSet(spec,controls.purifier,world.adsorberBeds(d.id()));
                    if(!(spec.blanket()>0||spec.relief()>0))break;
                }
                // A cooling tower's blowdown target (steam generation batch, WP8 after WP7; plan 3.8): 250 to 5000 mg/kg, a fact its
                // blowdown law reads at its next cycle. The form sends the target in force; the default stays saved as 0.
                spec=towerTds(spec,controls.towerTds);
                // A batch still's pot (W6): its firing and reflux valve, a fact its islands read at their next slice.
                // A drum's gas blanketing valve and pressure safety valve (batch 2026-11-11-gas-blanketing): their set
                // pressures, each inside its valve's range, the safety valve's above the blanketing valve's vent pressure.
                if(spec.blanket()>0||spec.relief()>0){
                    double blanket=spec.blanket()>0?controls.blanket:0,relief=spec.relief()>0?controls.relief:0;
                    if(spec.blanket()>0&&(!(blanket>=FluidDeviceSpec.MIN_BLANKET)||!(blanket<=FluidDeviceSpec.MAX_BLANKET)))throw new IllegalArgumentException("Set pressure outside the valve's range");
                    if(spec.relief()>0&&!FluidDeviceSpec.reliefTakes(relief,blanket,spec.reliefTop()))throw new IllegalArgumentException(blanket>0&&FluidDeviceSpec.reliefTakes(relief,0,spec.reliefTop())?"The safety valve's set pressure must lie above the blanketing valve's vent pressure":"Set pressure outside the safety valve's range");
                    // A desalter's safety valve stands above its pressure control's set (batch 2026-11-24-test-world-desalter, D1); a
                    // boiler's above its drum set (steam generation batch, WP3: FluidDeviceSpec.pressureSet).
                    var below=reliefBelowSet(spec,relief);
                    if(below!=null)throw new IllegalArgumentException(below);
                    spec=spec.withValves(blanket,relief);break;
                }
                if(still!=null)break;
                if(towerTdsOnly(spec,controls))break;
                if(spec.tower()==null||controls.tower==null)throw new IllegalArgumentException("Reservoir contents are conserved; only cooling tower controls can be edited.");
                var tower = towerTarget(spec.tower(), controls.tower);
                world.model().domain().requireInputTemperature(tower.setPoint());
                spec=spec.withTower(tower);
            }
            // A heat side's passage is its unit's datasheet; a fired heater's burners switch and fire to its set point
            // (batch 2026-10-27-heat-exchanger-design; the edit moves both coils, FluidWorldAuthority.edit). An
            // exchanger side and an air cooler take a control (W4): a mode, its set point inside the package's
            // envelope, a low limit and the manual share (an air cooler's fans: their share of full speed, so a
            // fixed fan speed holds with no controller; GUI_TOOLKIT_PLAN.md section 11).
            case HEAT_SIDE->{
                double share=controls.power==Power.ON?1:0;
                if(heat.burners()){
                    if(controls.power==Power.ON||controls.temperature!=heat.control().target())
                        world.model().domain().requireInputTemperature(controls.temperature);
                    heat=heat.withControl(new HeatUnit.Control(HeatUnit.Mode.FIRING,controls.temperature,0,share));
                }
                else if(heat.controllable()&&controls.heat!=null) {
                    var c=controls.heat;
                    if(heat.physicalBypassOnly()&&c.mode()==HeatUnit.Mode.OUTLET_TEMPERATURE)
                        throw new IllegalArgumentException("Operate the installed bypass through Thermal trim.");
                    if(c.mode()==HeatUnit.Mode.FIRING)throw new IllegalArgumentException("Only a fired heater's coil fires to a set point.");
                    if(c.mode()==HeatUnit.Mode.OUTLET_TEMPERATURE)world.model().domain().requireInputTemperature(c.target());
                    if(c.lowLimit()>0)world.model().domain().requireInputTemperature(c.lowLimit());
                    heat=heat.withControl(c);
                }
                else if(heat.fans())heat=heat.withControl(heat.control().withShare(share));
                else throw new IllegalArgumentException("A heat side's passage is its unit's datasheet.");
            }
        }
        // Refused here, before anything is queued, outside the package envelope (the input box, plan decision 9):
        // the reply with the next bucket reads "Not applied: ..." with the envelope named.
        switch(d.hydraulicKind()) {
            case GENERATOR,VOID->spec.validate(world.model(),d.kind());
            case VALVE->{if(control instanceof FlowControl.Valve valve&&valve.pressureControl())world.model().domain().requireInputPressure(controls.pressure);}
            default->{}
        }
        boolean generatorEnabled=d.kind()==TopologyCompiler.Kind.GENERATOR?controls.power==Power.ON:d.generatorEnabled();
        // The edit changes what the menu edits and keeps every other field (a rack lane's width and face points, a side's unit).
        return new EditPlan(d.withGeometry(geometry).withControl(control).withGeneratorEnabled(generatorEnabled).withHeat(heat),spec,still);
    }

    /**
     * The player-facing reason of a refused input: the innermost refusal message. A control refused by its own
     * validation reaches the handler wrapped by the JSON reader, whose message names the constructor and its
     * arguments; the player reads the control's reason.
     */
    public static String reason(Throwable refused) {
        String message=null;
        for(Throwable t=refused;t!=null;t=t.getCause()==t?null:t.getCause())if(t.getMessage()!=null&&(t instanceof IllegalArgumentException||t instanceof IllegalStateException))message=t.getMessage();
        return message!=null?message:String.valueOf(refused.getMessage());
    }

    // ---- requested world-space displays and item settings ----
    // Each requested display keeps its own payload ids and its own registrar (registerDisplays): the open tanks' display
    // path rides on the menu's registrar, the others on theirs. Every registrar carries NetworkProtocol.VERSION.

    /** How far from a watcher an open tank's node cell or a sight glass may stand, blocks. */
    public static final double WATCH_RANGE=128;
    /** How far from a watcher a constructed mover's fluid cell may stand, blocks. */
    public static final double MOVER_RANGE=96;
    /** The most open tanks, sight glasses or movers one player watches, each kind on its own. */
    public static final int MAXIMUM_WATCHED=64;

    /**
     * The open tanks' display path (batch 2026-10-21-floating-roof-tanks, plan section 3.4, owner decision FR4 R-B): a client
     * asks to watch and to stop watching tanks by their node cells ({@link TankWatch}); the server answers each new watch
     * with the tank's last published glide to its display, if it has one, and then sends one {@link TankDisplayPayload} at
     * each of the tank's presentation buckets. About 60 bytes a tank every 5 s; nothing is sent unasked.
     */
    public record TankWatch(List<BlockPos> watch,List<BlockPos> unwatch) implements CustomPacketPayload {
        public static final Type<TankWatch> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"tank_watch"));
        public static final StreamCodec<RegistryFriendlyByteBuf,TankWatch> STREAM_CODEC=new StreamCodec<>() {
            public TankWatch decode(RegistryFriendlyByteBuf b){return new TankWatch(positions(b),positions(b));}
            public void encode(RegistryFriendlyByteBuf b,TankWatch p){positions(b,p.watch);positions(b,p.unwatch);}
        };
        public TankWatch{watch=List.copyOf(watch);unwatch=List.copyOf(unwatch);
            if(watch.size()>MAXIMUM_WATCHED||unwatch.size()>MAXIMUM_WATCHED)throw new IllegalArgumentException("Too many tanks in one watch request");}
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** Server to client: one tank's glide to its latest display, at its node cell (whole, so the client's roof stands where the server's collides). */
    public record TankDisplayPayload(BlockPos node,TankDisplay.Glide glide) implements CustomPacketPayload {
        public static final Type<TankDisplayPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"tank_display"));
        public static final StreamCodec<RegistryFriendlyByteBuf,TankDisplayPayload> STREAM_CODEC=new StreamCodec<>() {
            public TankDisplayPayload decode(RegistryFriendlyByteBuf b){var node=b.readBlockPos();var from=display(b);return new TankDisplayPayload(node,new TankDisplay.Glide(from,display(b),b.readLong()));}
            public void encode(RegistryFriendlyByteBuf b,TankDisplayPayload p){b.writeBlockPos(p.node);display(b,p.glide.from());display(b,p.glide.to());b.writeLong(p.glide.tick());}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    private static TankDisplay display(RegistryFriendlyByteBuf b){return new TankDisplay(b.readFloat(),b.readFloat(),b.readFloat(),b.readInt(),b.readInt(),b.readFloat());}
    private static void display(RegistryFriendlyByteBuf b,TankDisplay d){b.writeFloat(d.level());b.writeFloat(d.waterLevel());b.writeFloat(d.height());b.writeInt(d.oilArgb());b.writeInt(d.waterArgb());b.writeFloat(d.fanSpeed());}
    private static List<BlockPos> positions(RegistryFriendlyByteBuf b){return Wire.positions(b,MAXIMUM_WATCHED,"watched position");}
    private static void positions(RegistryFriendlyByteBuf b,List<BlockPos> list){Wire.positions(b,list);}

    /** A watched sight glass or constructed mover: its cell and its fluid identity. */
    public record Target(BlockPos position,long identity) {
        public Target{position=position.immutable();if(identity<=0)throw new IllegalArgumentException("Invalid watched identity");}
    }
    /**
     * Client to server: explicit, bounded visual subscriptions to sight glasses ({@link #SIGHT_GLASSES}) or to movers
     * ({@link #MOVERS}): the targets to start and to stop watching. The payload type names the kind.
     */
    public record Watch(Type<Watch> type,List<Target> watch,List<Target> unwatch) implements CustomPacketPayload {
        public static final Type<Watch> SIGHT_GLASSES=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"sight_glass_watch"));
        public static final Type<Watch> MOVERS=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"mover_watch"));
        /** The flare stacks, at their gas inlet cells (batch 2026-11-09-flare-stack, W5). */
        public static final Type<Watch> FLARES=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"flare_watch"));
        /** The batch stills, at their pots' cells (batch 2026-11-09-batch-distiller, W6). */
        public static final Type<Watch> STILLS=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"still_watch"));
        /** The cooling towers, at their basins' fluid cells (batch 2026-11-10-custom-shader-system, W4): their plumes. */
        public static final Type<Watch> TOWERS=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"tower_watch"));
        /** The fired heaters, at their fluid cells, their radiant coils' (batch 2026-11-10-custom-shader-system, W5): their flues. */
        public static final Type<Watch> HEATERS=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"heater_watch"));
        /** The chimneys, at their tips' cells (batch 2026-11-10-chimney): their plumes and smoke. */
        public static final Type<Watch> CHIMNEYS=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"chimney_watch"));
        public Watch{Objects.requireNonNull(type);watch=List.copyOf(watch);unwatch=List.copyOf(unwatch);validate(watch);validate(unwatch);}
        static StreamCodec<RegistryFriendlyByteBuf,Watch> codec(Type<Watch> type){return new StreamCodec<>() {
            public Watch decode(RegistryFriendlyByteBuf b){return new Watch(type,targets(b),targets(b));}
            public void encode(RegistryFriendlyByteBuf b,Watch p){targets(b,p.watch);targets(b,p.unwatch);}
        };}
    }
    /** Server to client: a sight glass's colour, bubble strength and flow direction, never process or menu contents. */
    /** The speed byte (batch 2026-11-18-equipment-reflections) came without a protocol number: display-only data (owner). */
    public record SightGlassPayload(Target target,PipePresentation.SightGlass sample) implements CustomPacketPayload {
        public static final Type<SightGlassPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"sight_glass_display"));
        public static final StreamCodec<RegistryFriendlyByteBuf,SightGlassPayload> STREAM_CODEC=new StreamCodec<>() {
            public SightGlassPayload decode(RegistryFriendlyByteBuf b){return new SightGlassPayload(readTarget(b),new PipePresentation.SightGlass(b.readInt(),b.readUnsignedByte(),direction(b.readUnsignedByte()),PipePresentation.SightGlass.speedOf(b.readUnsignedByte())));}
            public void encode(RegistryFriendlyByteBuf b,SightGlassPayload p){writeTarget(b,p.target);b.writeInt(p.sample.argb());b.writeByte(p.sample.bubbles());b.writeByte(direction(p.sample.flowDirection()));b.writeByte(PipePresentation.SightGlass.speedByte(p.sample.speed()));}
        };
        public SightGlassPayload{Objects.requireNonNull(target);Objects.requireNonNull(sample);}
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** Server to client: a constructed mover's requested presentation (which loop, running or not, and its speed share from
     * its shaft train, W3, reading A36: 1 for a set-flow mover); no process inventory or solver results. */
    /**
     * A mover's published state: its speed share and (W10c) a pump's cavitation crackle and gas churn, 0 to 255 each (0 for
     * a compressor and a stopped mover), and an in-line pump's rated speed, rpm (its D21 duty speed; 0 for a constructed
     * mover, whose shape gives it), for its sound's pitch.
     */
    public record MoverState(Target target,boolean compressor,boolean running,float speed,int crackle,int churn,float rpm) implements CustomPacketPayload {
        public MoverState(Target target,boolean compressor,boolean running,float speed){this(target,compressor,running,speed,0,0,0);}
        public MoverState(Target target,boolean compressor,boolean running,float speed,int crackle,int churn){this(target,compressor,running,speed,crackle,churn,0);}
        public MoverState{Objects.requireNonNull(target);if(!Float.isFinite(speed)||speed<0)throw new IllegalArgumentException("Invalid mover speed");
            if(!Float.isFinite(rpm)||rpm<0)throw new IllegalArgumentException("Invalid mover rpm");
            if(crackle<0||crackle>255||churn<0||churn>255)throw new IllegalArgumentException("Invalid mover sound bytes");}
        public static final Type<MoverState> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"mover_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf,MoverState> STREAM_CODEC=new StreamCodec<>() {
            public MoverState decode(RegistryFriendlyByteBuf b){return new MoverState(readTarget(b),flag(b),flag(b),b.readFloat(),b.readUnsignedByte(),b.readUnsignedByte(),b.readFloat());}
            public void encode(RegistryFriendlyByteBuf b,MoverState p){writeTarget(b,p.target);b.writeBoolean(p.compressor);b.writeBoolean(p.running);b.writeFloat(p.speed);b.writeByte(p.crackle);b.writeByte(p.churn);b.writeFloat(p.rpm);}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /**
     * Server to client: a flare stack's published state for its flame (batch 2026-11-09-flare-stack, W5): its status by
     * {@code Flares.Status} ordinal, its flame (heat released over its rating, 0 to 1) and its plume of unburnt gas (the flow
     * over the most it passes, 0 to 1, while the flame is out). No process inventory or solver results. Since flare-2 (batch
     * 2026-11-10-custom-shader-system, W3) also its soot index, 0 to 1 ({@code Flare.soot}), and its gas's exit velocity at
     * the tip, m/s ({@code Flare.exitVelocity}).
     */
    public record FlareState(Target target,int status,float flame,float plume,float soot,float exitVelocity) implements CustomPacketPayload {
        public FlareState(Target target,int status,float flame,float plume){this(target,status,flame,plume,0,0);}
        public FlareState{Objects.requireNonNull(target);if(status<0||status>15||!(flame>=0&&flame<=1)||!(plume>=0&&plume<=1)||!(soot>=0&&soot<=1)||!(exitVelocity>=0&&exitVelocity<=MAXIMUM_SPEED))throw new IllegalArgumentException("Invalid flare state");}
        public static final Type<FlareState> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"flare_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf,FlareState> STREAM_CODEC=new StreamCodec<>() {
            public FlareState decode(RegistryFriendlyByteBuf b){return new FlareState(readTarget(b),b.readUnsignedByte(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat());}
            public void encode(RegistryFriendlyByteBuf b,FlareState p){writeTarget(b,p.target);b.writeByte(p.status);b.writeFloat(p.flame);b.writeFloat(p.plume);b.writeFloat(p.soot);b.writeFloat(p.exitVelocity);}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** The highest speed a presentation payload carries, m/s (a sonic tip at most). */
    public static final float MAXIMUM_SPEED=1000;
    /**
     * Server to client: a cooling tower's exhaust for its plume (batch 2026-11-10-custom-shader-system, W4), from the rates its
     * island last accepted ({@code TowerExchange.Rates}): the dry air through its fill, kg/s, the air leaving it, K and kg water
     * per kg dry air ({@code TowerTransfer.exhaust}), and the water it evaporates, kg/s. No air (below {@code TowerTransfer.NO_AIR})
     * leaves no plume: 0 air, the ambient air. Watched at the tower's fluid cell ({@link Watch#TOWERS}). No process inventory.
     */
    public record TowerPlume(Target target,float dryAir,float exhaustTemperature,float exhaustHumidity,float evaporation) implements CustomPacketPayload {
        public TowerPlume{Objects.requireNonNull(target);
            if(!(dryAir>=0&&Float.isFinite(dryAir))||!(exhaustTemperature>0&&exhaustTemperature<1000)||!(exhaustHumidity>=0&&exhaustHumidity<10)||!(evaporation>=0&&Float.isFinite(evaporation)))throw new IllegalArgumentException("Invalid tower plume");}
        public static final Type<TowerPlume> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"tower_plume"));
        public static final StreamCodec<RegistryFriendlyByteBuf,TowerPlume> STREAM_CODEC=new StreamCodec<>() {
            public TowerPlume decode(RegistryFriendlyByteBuf b){return new TowerPlume(readTarget(b),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat());}
            public void encode(RegistryFriendlyByteBuf b,TowerPlume p){writeTarget(b,p.target);b.writeFloat(p.dryAir);b.writeFloat(p.exhaustTemperature);b.writeFloat(p.exhaustHumidity);b.writeFloat(p.evaporation);}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /**
     * Server to client: a fired heater's flue at its stacks (batch 2026-11-10-custom-shader-system, W5): its firing (the heat
     * fired over the design's, 0 to 1), the flue gas at the stack, K (the bridgewall less the convection coil's heat over the
     * flue's capacity rate, {@code ConvectionCoil.stackTemperature}), the flue gas, kg/s, its water, kg per kg of dry flue gas,
     * and its fuel's phase by {@code Burners.Fuel} ordinal. Watched at the heater's fluid cell, its radiant coil's
     * ({@link Watch#HEATERS}). No process inventory.
     */
    public record HeaterFlue(Target target,float firing,float stackTemperature,float flueFlow,float waterShare,int fuel) implements CustomPacketPayload {
        public HeaterFlue{Objects.requireNonNull(target);
            if(!(firing>=0&&firing<=1)||!(stackTemperature>0&&stackTemperature<3000)||!(flueFlow>=0&&Float.isFinite(flueFlow))||!(waterShare>=0&&waterShare<10)
                    ||fuel<0||fuel>=com.wormzjl.icheme.science.fluid.network.Burners.Fuel.values().length)throw new IllegalArgumentException("Invalid heater flue");}
        public com.wormzjl.icheme.science.fluid.network.Burners.Fuel fuelKind(){return com.wormzjl.icheme.science.fluid.network.Burners.Fuel.values()[fuel];}
        public static final Type<HeaterFlue> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"heater_flue"));
        public static final StreamCodec<RegistryFriendlyByteBuf,HeaterFlue> STREAM_CODEC=new StreamCodec<>() {
            public HeaterFlue decode(RegistryFriendlyByteBuf b){return new HeaterFlue(readTarget(b),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readUnsignedByte());}
            public void encode(RegistryFriendlyByteBuf b,HeaterFlue p){writeTarget(b,p.target);b.writeFloat(p.firing);b.writeFloat(p.stackTemperature);b.writeFloat(p.flueFlow);b.writeFloat(p.waterShare);b.writeByte(p.fuel);}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /**
     * Server to client: a chimney's release at its tip (batch 2026-11-10-chimney): its gas flow, kg/s, at its temperature, K,
     * with its water, kg per kg of dry gas, its solids, kg/s, the smoke's opacity (0 to 1, {@code Chimney.opacity}) and its
     * exit velocity, m/s. Watched at the tip's cell ({@link Watch#CHIMNEYS}). No process inventory.
     */
    public record ChimneyState(Target target,float flow,float temperature,float waterShare,float solids,float opacity,float exitVelocity) implements CustomPacketPayload {
        public ChimneyState{Objects.requireNonNull(target);
            if(!(flow>=0&&Float.isFinite(flow))||!(temperature>0&&temperature<3000)||!(waterShare>=0&&waterShare<10)||!(solids>=0&&Float.isFinite(solids))||!(opacity>=0&&opacity<=1)||!(exitVelocity>=0&&exitVelocity<=1000))
                throw new IllegalArgumentException("Invalid chimney state");}
        public static final Type<ChimneyState> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"chimney_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf,ChimneyState> STREAM_CODEC=new StreamCodec<>() {
            public ChimneyState decode(RegistryFriendlyByteBuf b){return new ChimneyState(readTarget(b),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat());}
            public void encode(RegistryFriendlyByteBuf b,ChimneyState p){writeTarget(b,p.target);b.writeFloat(p.flow);b.writeFloat(p.temperature);b.writeFloat(p.waterShare);b.writeFloat(p.solids);b.writeFloat(p.opacity);b.writeFloat(p.exitVelocity);}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /**
     * Server to client: a batch still's published state for its animation (batch 2026-11-09-batch-distiller, W6): its heater
     * by {@code BatchStill.Heater} ordinal, its status by {@code BatchStill.Status} ordinal, its fire (heat into the pot over
     * its rating, 0 to 1), whether it boils and whether its spout drips (distillate above {@link #DRIP} kg/s). No process
     * inventory or solver results.
     */
    public record StillState(Target target,int heater,int status,float fire,boolean boiling,boolean dripping) implements CustomPacketPayload {
        /** The least distillate flow that drips at the spout, kg/s (about one drop a second). */
        public static final double DRIP=5e-5;
        public StillState{Objects.requireNonNull(target);if(heater<0||heater>7||status<0||status>15||!(fire>=0&&fire<=1))throw new IllegalArgumentException("Invalid still state");}
        public static final Type<StillState> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"still_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf,StillState> STREAM_CODEC=new StreamCodec<>() {
            public StillState decode(RegistryFriendlyByteBuf b){return new StillState(readTarget(b),b.readUnsignedByte(),b.readUnsignedByte(),b.readFloat(),flag(b),flag(b));}
            public void encode(RegistryFriendlyByteBuf b,StillState p){writeTarget(b,p.target);b.writeByte(p.heater);b.writeByte(p.status);b.writeFloat(p.fire);b.writeBoolean(p.boiling);b.writeBoolean(p.dripping);}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /**
     * Client to server: the fuel slot of the solid still whose pot's page is open in menu {@code menuId} (W6): {@code load}
     * moves fuel from the player's inventory into the slot (the slot's own item first), else the slot's stack goes back to
     * the inventory. An item move, as a hopper's: no process state, done at once; the pot's island reads the fire again at
     * its next slice, and the page's next bucket shows the slot.
     */
    /**
     * A fluid converter's page settings (batch 2026-11-12-fluid-conversion, W5): its mode, its rate (L per process second), its
     * deadband and its four thresholds (fill fractions, a negative value for none), in SI as every control.
     */
    public record ConverterEditPayload(int menuId,BlockPos position,long identity,long command,com.wormzjl.icheme.runtime.fluid.ConverterUnit.Mode mode,double rate,double deadband,double[] thresholds) implements CustomPacketPayload {
        public ConverterEditPayload(int menuId,BlockPos position,long identity,ConverterUnit.Mode mode,double rate,double deadband,double[] thresholds){
            this(menuId,position,identity,0,mode,rate,deadband,thresholds);
        }
        public static final Type<ConverterEditPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"converter_edit"));
        public static final StreamCodec<RegistryFriendlyByteBuf,ConverterEditPayload> STREAM_CODEC=new StreamCodec<>() {
            public ConverterEditPayload decode(RegistryFriendlyByteBuf b){var menu=b.readVarInt();var at=b.readBlockPos();var id=b.readLong();var command=b.readVarLong();var mode=b.readEnum(com.wormzjl.icheme.runtime.fluid.ConverterUnit.Mode.class);double rate=b.readDouble(),band=b.readDouble();
                var t=new double[com.wormzjl.icheme.runtime.fluid.ConverterUnit.THRESHOLDS];for(int i=0;i<t.length;i++)t[i]=b.readDouble();return new ConverterEditPayload(menu,at,id,command,mode,rate,band,t);}
            public void encode(RegistryFriendlyByteBuf b,ConverterEditPayload p){b.writeVarInt(p.menuId);b.writeBlockPos(p.position);b.writeLong(p.identity);b.writeVarLong(p.command);b.writeEnum(p.mode);b.writeDouble(p.rate);b.writeDouble(p.deadband);for(double v:p.thresholds)b.writeDouble(v);}
        };
        public ConverterEditPayload{Objects.requireNonNull(mode);thresholds=thresholds.clone();if(thresholds.length!=com.wormzjl.icheme.runtime.fluid.ConverterUnit.THRESHOLDS)throw new IllegalArgumentException("A converter has four level thresholds");}
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    public static void converterEdit(FluidDeviceMenu menu,long command,com.wormzjl.icheme.runtime.fluid.ConverterUnit.Mode mode,double rate,double deadband,double[] thresholds){PacketDistributor.sendToServer(new ConverterEditPayload(menu.containerId,menu.position(),menu.identity(),command,mode,rate,deadband,thresholds));}

    /**
     * The conversion rules for the client's JEI page (batch 2026-11-15-fluid-interfaces, W5, D10): each loaded rule's id and
     * its file with names resolved ({@link com.wormzjl.icheme.science.fluid.conversion.ConversionRule#toJson}), in match
     * order. Datapack data, not process data: sent at login and after each reload ({@link #syncConversionRules}), never on
     * the engine's schedule.
     */
    public record ConversionRulesSync(List<String> ids,List<String> files) implements CustomPacketPayload {
        public static final int MAX_RULES=4096,MAX_RULE_JSON=32767;
        public ConversionRulesSync{ids=List.copyOf(ids);files=List.copyOf(files);
            if(ids.size()!=files.size()||ids.size()>MAX_RULES)throw new IllegalArgumentException("Conversion rules: ids and files disagree, or too many");}
        public static final Type<ConversionRulesSync> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"conversion_rules"));
        public static final StreamCodec<RegistryFriendlyByteBuf,ConversionRulesSync> STREAM_CODEC=new StreamCodec<>() {
            public ConversionRulesSync decode(RegistryFriendlyByteBuf b) {
                // A rule: its id and its file, each at least one length byte.
                int n=Wire.count(b,MAX_RULES,2,"conversion rule");var ids=new ArrayList<String>(n);var files=new ArrayList<String>(n);
                for(int i=0;i<n;i++){ids.add(b.readUtf(256));files.add(b.readUtf(MAX_RULE_JSON));}
                return new ConversionRulesSync(ids,files);
            }
            public void encode(RegistryFriendlyByteBuf b,ConversionRulesSync p){b.writeVarInt(p.ids.size());for(int i=0;i<p.ids.size();i++){b.writeUtf(p.ids.get(i),256);b.writeUtf(p.files.get(i),MAX_RULE_JSON);}}
        };
        /** The payload of {@code rules}. */
        public static ConversionRulesSync of(com.wormzjl.icheme.science.fluid.conversion.ConversionRules rules) {
            var ids=new ArrayList<String>();var files=new ArrayList<String>();
            for(var r:rules.rules()){ids.add(r.id());files.add(r.toJson().toString());}
            return new ConversionRulesSync(ids,files);
        }
        /** The rules the payload carries, read with the server's names ({@code ConversionRule.RESOLVED}); a rule that fails is refused alone. */
        public com.wormzjl.icheme.science.fluid.conversion.ConversionRules rules() {
            var map=new LinkedHashMap<String,String>();for(int i=0;i<ids.size();i++)map.put(ids.get(i),files.get(i));
            return com.wormzjl.icheme.science.fluid.conversion.ConversionRules.parse(map,com.wormzjl.icheme.science.fluid.conversion.ConversionRule.RESOLVED,ns->true);
        }
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** Sends the rules the last reload published to the joining player, or to every player after a reload. */
    public static void syncConversionRules(net.neoforged.neoforge.event.OnDatapackSyncEvent event) {
        var payload=ConversionRulesSync.of(com.wormzjl.icheme.science.fluid.conversion.ConversionRuntime.active());
        event.getRelevantPlayers().forEach(player->PacketDistributor.sendToPlayer(player,payload));
    }
    /** The client takes the rules the server sent. */
    static void acceptConversionRules(ConversionRulesSync payload) {
        var rules=payload.rules();
        for(var r:rules.refused())IChemE.LOGGER.warn("fluid_conversion status=REFUSED_ON_CLIENT rule={} reason={} message={}",r.id(),r.reason(),r.message());
        com.wormzjl.icheme.science.fluid.conversion.ConversionRuntime.publishClient(rules);
    }
    /** Put local and DCS converter edits into the same engine FIFO at receipt. */
    public static void converterEdit(ConverterEditPayload payload,ServerPlayer player) {
        var menu=menu(player,payload.menuId,payload.position,payload.identity,payload.command);
        if(menu==null)return;
        FluidWorldAuthority.find(player.server).ifPresent(world->{
            if(!allowed(world,player,menu,payload.command))return;
            String refusal;
            try{
                var settings=new Converters.Settings(payload.mode,payload.rate,payload.deadband,payload.thresholds);
                var unit=world.converters().unit(payload.identity);
                var baseline=unit==null?null:menu.converterBaseline(Converters.Settings.of(unit));
                refusal=world.converterSettings(payload.identity,settings,baseline,result->world.input(menu,payload.command,null,result,null));
                if(refusal==null)menu.submittedConverter(payload.command,settings);
            }catch(RuntimeException rejected){refusal=reason(rejected);}
            if(refusal!=null)world.input(menu,payload.command,null,refusal,null);
        });
    }
    /**
     * Client to server (fluid-22, PROCESS_SOUNDS_REVIEW.md S2 A): the noise watch, sent about once a second while the player
     * hears the plant; the server answers each from the levels it last published ({@link NoiseSources}). A player that
     * stops asking stops being answered. It carries nothing: the server knows where the player stands.
     */
    public record NoiseWatch() implements CustomPacketPayload {
        public static final Type<NoiseWatch> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"noise_watch"));
        public static final StreamCodec<RegistryFriendlyByteBuf,NoiseWatch> STREAM_CODEC=StreamCodec.unit(new NoiseWatch());
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /**
     * Server to client (fluid-22): the noise sources within {@code Noise.RANGE} blocks of the player, the
     * {@code Noise.MAXIMUM_SOURCES} loudest at where it stands first; each its position, its kind by {@code Noise.Kind}
     * ordinal, its sound power level, dB, and its loop's pitch. Read from the published levels; no process inventory.
     */
    public record NoiseSources(List<com.wormzjl.icheme.runtime.fluid.Noise.Source> sources) implements CustomPacketPayload {
        public NoiseSources{sources=List.copyOf(sources);if(sources.size()>com.wormzjl.icheme.runtime.fluid.Noise.MAXIMUM_SOURCES)throw new IllegalArgumentException("Too many noise sources");}
        public static final Type<NoiseSources> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"noise_sources"));
        public static final StreamCodec<RegistryFriendlyByteBuf,NoiseSources> STREAM_CODEC=new StreamCodec<>() {
            public NoiseSources decode(RegistryFriendlyByteBuf b) {
                // A source: its position (8 bytes), its kind (1) and its level and pitch (4 each).
                int n=Wire.count(b,com.wormzjl.icheme.runtime.fluid.Noise.MAXIMUM_SOURCES,Long.BYTES+1+2*Float.BYTES,"noise source");
                var kinds=com.wormzjl.icheme.runtime.fluid.Noise.Kind.values();var out=new ArrayList<com.wormzjl.icheme.runtime.fluid.Noise.Source>(n);
                for(int i=0;i<n;i++){var pos=b.readBlockPos();int kind=b.readUnsignedByte();if(kind>=kinds.length)throw new IllegalArgumentException("Invalid noise kind");
                    out.add(new com.wormzjl.icheme.runtime.fluid.Noise.Source(pos,kinds[kind],b.readFloat(),b.readFloat()));}
                return new NoiseSources(out);
            }
            public void encode(RegistryFriendlyByteBuf b,NoiseSources p){b.writeVarInt(p.sources.size());for(var s:p.sources){b.writeBlockPos(s.position());b.writeByte(s.kind().ordinal());b.writeFloat(s.level());b.writeFloat(s.pitch());}}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** Client to server: the drivers (motor, generator, steam turbine) to start and stop watching, by their structures' origins (W3). */
    public record DriverWatch(List<BlockPos> watch,List<BlockPos> unwatch) implements CustomPacketPayload {
        public static final Type<DriverWatch> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"driver_watch"));
        public static final StreamCodec<RegistryFriendlyByteBuf,DriverWatch> STREAM_CODEC=new StreamCodec<>() {
            public DriverWatch decode(RegistryFriendlyByteBuf b){return new DriverWatch(positions(b),positions(b));}
            public void encode(RegistryFriendlyByteBuf b,DriverWatch p){positions(b,p.watch);positions(b,p.unwatch);}
        };
        public DriverWatch{watch=List.copyOf(watch);unwatch=List.copyOf(unwatch);
            if(watch.size()>MAXIMUM_WATCHED||unwatch.size()>MAXIMUM_WATCHED)throw new IllegalArgumentException("Too many drivers in one watch request");}
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** Server to client: a watched driver's running state and speed share, as its shaft train last decided them (W3). */
    public record DriverState(BlockPos origin,boolean running,float speed) implements CustomPacketPayload {
        public DriverState{origin=origin.immutable();if(!Float.isFinite(speed)||speed<0)throw new IllegalArgumentException("Invalid driver speed");}
        public static final Type<DriverState> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"driver_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf,DriverState> STREAM_CODEC=new StreamCodec<>() {
            public DriverState decode(RegistryFriendlyByteBuf b){return new DriverState(b.readBlockPos(),flag(b),b.readFloat());}
            public void encode(RegistryFriendlyByteBuf b,DriverState p){b.writeBlockPos(p.origin);b.writeBoolean(p.running);b.writeFloat(p.speed);}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    private static PhysicalFluidTopology.Direction direction(int code){return switch(code){case 0->null;case 1->PhysicalFluidTopology.Direction.DOWN;case 2->PhysicalFluidTopology.Direction.UP;case 3->PhysicalFluidTopology.Direction.NORTH;case 4->PhysicalFluidTopology.Direction.SOUTH;case 5->PhysicalFluidTopology.Direction.WEST;case 6->PhysicalFluidTopology.Direction.EAST;default->throw new IllegalArgumentException("Invalid sight glass flow direction");};}
    private static int direction(PhysicalFluidTopology.Direction direction){return direction==null?0:switch(direction){case DOWN->1;case UP->2;case NORTH->3;case SOUTH->4;case WEST->5;case EAST->6;};}
    private static boolean flag(RegistryFriendlyByteBuf b){int flag=b.readUnsignedByte();if(flag>1)throw new IllegalArgumentException("Invalid mover state flag");return flag==1;}
    private static void validate(List<Target> list){if(list.size()>MAXIMUM_WATCHED||new HashSet<>(list).size()!=list.size())throw new IllegalArgumentException("Invalid watch list");}
    private static Target readTarget(RegistryFriendlyByteBuf b){return new Target(b.readBlockPos(),b.readLong());}
    private static void writeTarget(RegistryFriendlyByteBuf b,Target t){b.writeBlockPos(t.position);b.writeLong(t.identity);}
    // A target: its position and its identity, 8 bytes each.
    private static List<Target> targets(RegistryFriendlyByteBuf b){int count=Wire.count(b,MAXIMUM_WATCHED,2*Long.BYTES,"watched target");var result=new ArrayList<Target>(count);for(int i=0;i<count;i++)result.add(readTarget(b));return result;}
    private static void targets(RegistryFriendlyByteBuf b,List<Target> list){b.writeVarInt(list.size());for(var t:list)writeTarget(b,t);}

    /** An installed instrument a client watches: its host's cell, its key and its instance. Ordinary block updates carry no live measurements. */
    public record InstrumentTarget(BlockPos position,Instrument.Key key,UUID instance) {
        public InstrumentTarget{position=position.immutable();Objects.requireNonNull(key);Objects.requireNonNull(instance);}
    }
    /** Client to server: explicit bounded instrument watches. */
    public record InstrumentWatch(List<InstrumentTarget> watch,List<InstrumentTarget> unwatch) implements CustomPacketPayload {
        public static final Type<InstrumentWatch> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"instrument_watch"));
        public static final StreamCodec<RegistryFriendlyByteBuf,InstrumentWatch> CODEC=new StreamCodec<>(){
            public InstrumentWatch decode(RegistryFriendlyByteBuf b){return new InstrumentWatch(instrumentTargets(b),instrumentTargets(b));}
            public void encode(RegistryFriendlyByteBuf b,InstrumentWatch p){instrumentTargets(b,p.watch);instrumentTargets(b,p.unwatch);}
        };
        public InstrumentWatch{watch=List.copyOf(watch);unwatch=List.copyOf(unwatch);for(var l:List.of(watch,unwatch))if(l.size()>64||new HashSet<>(l).size()!=l.size())throw new IllegalArgumentException("Invalid instrument watches");}
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** Server to client: one instrument's latest published sample. */
    public record InstrumentDisplay(InstrumentTarget target,Instrument.Sample sample,long publishedTick) implements CustomPacketPayload {
        public static final Type<InstrumentDisplay> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"instrument_display"));
        public static final StreamCodec<RegistryFriendlyByteBuf,InstrumentDisplay> CODEC=new StreamCodec<>(){
            public InstrumentDisplay decode(RegistryFriendlyByteBuf b){var t=instrumentTarget(b);double value=b.readDouble();long tick=b.readLong();int code=b.readUnsignedByte();if(code>=Instrument.Availability.values().length)throw new IllegalArgumentException("Invalid instrument availability");return new InstrumentDisplay(t,new Instrument.Sample(value,tick,Instrument.Availability.fromCode(code)),b.readLong());}
            public void encode(RegistryFriendlyByteBuf b,InstrumentDisplay p){instrumentTarget(b,p.target);b.writeDouble(p.sample.value());b.writeLong(p.sample.tick());b.writeByte(p.sample.availability().code());b.writeLong(p.publishedTick);}
        };
        public InstrumentDisplay{if(publishedTick<sample.tick())throw new IllegalArgumentException("Invalid publication age");}
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    private static InstrumentTarget instrumentTarget(RegistryFriendlyByteBuf b){return new InstrumentTarget(b.readBlockPos(),new Instrument.Key(b.readLong(),b.readUtf(64)),b.readUUID());}
    private static void instrumentTarget(RegistryFriendlyByteBuf b,InstrumentTarget t){b.writeBlockPos(t.position);b.writeLong(t.key.host());b.writeUtf(t.key.mount(),64);b.writeUUID(t.instance);}
    // An instrument target: its position and its host (8 bytes each), its mount (a VarInt length at least) and its instance (16 bytes).
    private static List<InstrumentTarget> instrumentTargets(RegistryFriendlyByteBuf b){int n=Wire.count(b,64,2*Long.BYTES+1+16,"instrument target");var l=new ArrayList<InstrumentTarget>();for(int i=0;i<n;i++)l.add(instrumentTarget(b));return l;}
    private static void instrumentTargets(RegistryFriendlyByteBuf b,List<InstrumentTarget> l){b.writeVarInt(l.size());l.forEach(t->instrumentTarget(b,t));}

    /** Client to server: a gauge's edited settings, from its open settings menu. */
    public record GaugeSave(int menu,GaugeSettings settings) implements CustomPacketPayload {
        public static final Type<GaugeSave> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"gauge_save"));
        public static final StreamCodec<RegistryFriendlyByteBuf,GaugeSave> CODEC=new StreamCodec<>(){
            public GaugeSave decode(RegistryFriendlyByteBuf b){return new GaugeSave(b.readVarInt(),GaugeSettings.STREAM_CODEC.decode(b));}
            public void encode(RegistryFriendlyByteBuf b,GaugeSave p){b.writeVarInt(p.menu);GaugeSettings.STREAM_CODEC.encode(b,p.settings);}
        };
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    /** Client to server: settings for the exact held tool. This does not edit or subscribe to a fluid process. */
    public record PipelineToolSave(int menuId, double diameter, int paint, int secondary,
                                   PipelineToolMode mode, boolean snapToPipeRack) implements CustomPacketPayload {
        public static final Type<PipelineToolSave> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "pipeline_tool_save"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PipelineToolSave> STREAM_CODEC = StreamCodec.of(
                (buffer, payload) -> {
                    buffer.writeVarInt(payload.menuId());
                    buffer.writeDouble(payload.diameter());
                    buffer.writeInt(payload.paint());
                    buffer.writeInt(payload.secondary());
                    buffer.writeEnum(payload.mode());
                    buffer.writeBoolean(payload.snapToPipeRack());
                },
                buffer -> new PipelineToolSave(buffer.readVarInt(), buffer.readDouble(), buffer.readInt(), buffer.readInt(),
                        buffer.readEnum(PipelineToolMode.class), buffer.readBoolean()));

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /**
     * Client to server: the laying tool's commands (batch 2026-10-26-pipe-laying-system, plan 4.1). The client decides
     * which a use means, because only it knows whether a line has a start; the server checks each against its own world.
     */
    public record PipeLayingOpen(boolean offHand) implements CustomPacketPayload {
        public static final Type<PipeLayingOpen> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID,"pipe_laying_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf,PipeLayingOpen> STREAM_CODEC=StreamCodec.composite(ByteBufCodecs.BOOL,PipeLayingOpen::offHand,PipeLayingOpen::new);
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    private static InteractionHand hand(boolean offHand){return offHand?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;}
    private static void registerDisplays(RegisterPayloadHandlersEvent event,PayloadRegistrar fluid) {
        RotationNetwork.register(event);
        fluid.playToServer(TankWatch.TYPE,TankWatch.STREAM_CODEC,(payload,context)->{
            if(context.player() instanceof ServerPlayer player)FluidWorldAuthority.find(player.server).ifPresent(world->world.watchTanks(player,payload.watch,payload.unwatch));
        });
        fluid.playToClient(TankDisplayPayload.TYPE,TankDisplayPayload.STREAM_CODEC,(payload,context)->com.wormzjl.icheme.client.TankRenderer.accept(payload.node,payload.glide));
        var sightGlass=event.registrar(NetworkProtocol.VERSION).executesOn(HandlerThread.MAIN);
        sightGlass.playToServer(Watch.SIGHT_GLASSES,Watch.codec(Watch.SIGHT_GLASSES),(payload,context)->{
            if(context.player() instanceof ServerPlayer player)FluidWorldAuthority.find(player.server).ifPresent(world->world.watchSightGlasses(player,payload.watch,payload.unwatch));
        });
        sightGlass.playToClient(SightGlassPayload.TYPE,SightGlassPayload.STREAM_CODEC,(payload,context)->com.wormzjl.icheme.client.SightGlassRenderer.accept(payload.target,payload.sample));
        // mover-2 (W3, reading A36): the mover state carries its speed share; the drivers' watch and state ride beside it.
        // mover-3 (W10c): and a pump's crackle and churn bytes; mover-4: an in-line pump's rated rpm for the pitch.
        var mover=event.registrar(NetworkProtocol.VERSION).executesOn(HandlerThread.MAIN);
        mover.playToServer(Watch.MOVERS,Watch.codec(Watch.MOVERS),(p,context)->{
            if(context.player() instanceof ServerPlayer player)FluidWorldAuthority.find(player.server).ifPresent(world->world.watchMovers(player,p.watch,p.unwatch));
        });
        mover.playToClient(MoverState.TYPE,MoverState.STREAM_CODEC,(p,context)->com.wormzjl.icheme.client.MoverSounds.accept(p));
        mover.playToServer(DriverWatch.TYPE,DriverWatch.STREAM_CODEC,(p,context)->{
            if(context.player() instanceof ServerPlayer player)FluidWorldAuthority.find(player.server).ifPresent(world->world.watchDrivers(player,p.watch,p.unwatch));
        });
        mover.playToClient(DriverState.TYPE,DriverState.STREAM_CODEC,(p,context)->com.wormzjl.icheme.client.DriverSounds.accept(p.origin(),p.running(),p.speed()));
        // fluid-21 (batch 2026-11-10-custom-shader-system, W4, W5): the towers' and the fired heaters' watches, their plumes and flues.
        fluid.playToServer(Watch.TOWERS,Watch.codec(Watch.TOWERS),(p,context)->{
            if(context.player() instanceof ServerPlayer player)FluidWorldAuthority.find(player.server).ifPresent(world->world.watchTowers(player,p.watch,p.unwatch));
        });
        fluid.playToClient(TowerPlume.TYPE,TowerPlume.STREAM_CODEC,(p,context)->com.wormzjl.icheme.client.fx.state.ProcessStates.accept(p));
        fluid.playToServer(Watch.HEATERS,Watch.codec(Watch.HEATERS),(p,context)->{
            if(context.player() instanceof ServerPlayer player)FluidWorldAuthority.find(player.server).ifPresent(world->world.watchHeaters(player,p.watch,p.unwatch));
        });
        fluid.playToClient(HeaterFlue.TYPE,HeaterFlue.STREAM_CODEC,(p,context)->com.wormzjl.icheme.client.fx.state.ProcessStates.accept(p));
        // fluid-23 (batch 2026-11-10-chimney): the chimneys' watch and their release.
        fluid.playToServer(Watch.CHIMNEYS,Watch.codec(Watch.CHIMNEYS),(p,context)->{
            if(context.player() instanceof ServerPlayer player)FluidWorldAuthority.find(player.server).ifPresent(world->world.watchChimneys(player,p.watch,p.unwatch));
        });
        fluid.playToClient(ChimneyState.TYPE,ChimneyState.STREAM_CODEC,(p,context)->com.wormzjl.icheme.client.fx.state.ProcessStates.accept(p));
        // fluid-22 (PROCESS_SOUNDS_REVIEW.md S2 A): the noise watch and its answer.
        fluid.playToServer(NoiseWatch.TYPE,NoiseWatch.STREAM_CODEC,(p,context)->{
            if(context.player() instanceof ServerPlayer player)FluidWorldAuthority.find(player.server).ifPresent(world->world.watchNoise(player));
        });
        fluid.playToClient(NoiseSources.TYPE,NoiseSources.STREAM_CODEC,(p,context)->com.wormzjl.icheme.client.fx.sound.FxSounds.accept(p.sources()));
        // flare-1 (batch 2026-11-09-flare-stack, W5): the flares' watch and their flame state; flare-2 (batch
        // 2026-11-10-custom-shader-system, W3): the state carries the soot index and the exit velocity.
        var flare=event.registrar(NetworkProtocol.VERSION).executesOn(HandlerThread.MAIN);
        flare.playToServer(Watch.FLARES,Watch.codec(Watch.FLARES),(p,context)->{
            if(context.player() instanceof ServerPlayer player)FluidWorldAuthority.find(player.server).ifPresent(world->world.watchFlares(player,p.watch,p.unwatch));
        });
        flare.playToClient(FlareState.TYPE,FlareState.STREAM_CODEC,(p,context)->com.wormzjl.icheme.client.fx.state.ProcessStates.accept(p));
        // still-1 (batch 2026-11-09-batch-distiller, W6): the stills' watch and their fire state (the page's fuel slot moved to the feeder, D8).
        var still=event.registrar(NetworkProtocol.VERSION).executesOn(HandlerThread.MAIN);
        still.playToServer(Watch.STILLS,Watch.codec(Watch.STILLS),(p,context)->{
            if(context.player() instanceof ServerPlayer player)FluidWorldAuthority.find(player.server).ifPresent(world->world.watchStills(player,p.watch,p.unwatch));
        });
        still.playToClient(StillState.TYPE,StillState.STREAM_CODEC,(p,context)->com.wormzjl.icheme.client.fx.state.ProcessStates.accept(p));
        var instruments=event.registrar(NetworkProtocol.VERSION).executesOn(HandlerThread.MAIN);
        instruments.playToServer(InstrumentWatch.TYPE,InstrumentWatch.CODEC,(p,c)->{if(c.player() instanceof ServerPlayer player)FluidWorldAuthority.find(player.server).ifPresent(w->w.instruments().watch(player,p.watch,p.unwatch));});
        instruments.playToClient(InstrumentDisplay.TYPE,InstrumentDisplay.CODEC,(p,c)->com.wormzjl.icheme.client.InstrumentRenderer.accept(p));
        instruments.playToServer(GaugeSave.TYPE,GaugeSave.CODEC,(p,c)->{if(c.player() instanceof ServerPlayer player&&player.containerMenu instanceof GaugeMenu menu&&menu.containerId==p.menu&&menu.stillValid(player)&&menu.initial().kind()==p.settings.kind()){menu.save(p.settings);player.inventoryMenu.broadcastChanges();}});
        var tools=event.registrar(NetworkProtocol.VERSION).executesOn(HandlerThread.MAIN);
        tools.playToServer(PipelineToolSave.TYPE,PipelineToolSave.STREAM_CODEC,(payload,context)->{
            if(!(context.player() instanceof ServerPlayer player)||!(player.containerMenu instanceof PipelineToolMenu menu)
                    ||menu.containerId!=payload.menuId()||!menu.stillValid(player)||!PipeLayingToolItem.Settings.valid(payload.diameter())||!com.wormzjl.icheme.science.equipment.Paint.line(payload.paint())||!com.wormzjl.icheme.science.equipment.Paint.line(payload.secondary()))return;
            menu.save(new PipeLayingToolItem.Settings(payload.diameter()), payload.paint(), payload.secondary(),
                    payload.mode(), payload.snapToPipeRack());
            // The screen closes after sending Save. Also sync the inventory menu so its cached copy carries the new target.
            player.inventoryMenu.broadcastChanges();
        });
        tools.playToServer(PipeLayingOpen.TYPE,PipeLayingOpen.STREAM_CODEC,(p,c)->{
            if(c.player() instanceof ServerPlayer player&&!player.isSpectator()&&player.getItemInHand(hand(p.offHand)).is(com.wormzjl.icheme.registry.ModItems.PIPE_LAYING_TOOL.get()))PipelineToolMenu.open(player,hand(p.offHand));
        });

    }
    /** Server: sends {@code glide} of the tank at {@code node} to {@code player}. */
    public static void sendTank(ServerPlayer player,BlockPos node,TankDisplay.Glide glide){PacketDistributor.sendToPlayer(player,new TankDisplayPayload(node,glide));}
    public static void sendSightGlass(ServerPlayer player,Target target,PipePresentation.SightGlass sample){PacketDistributor.sendToPlayer(player,new SightGlassPayload(target,sample));}
    public static void sendMover(ServerPlayer player,MoverState state){PacketDistributor.sendToPlayer(player,state);}
    public static void sendDriver(ServerPlayer player,DriverState state){PacketDistributor.sendToPlayer(player,state);}
    public static void sendFlare(ServerPlayer player,FlareState state){PacketDistributor.sendToPlayer(player,state);}
    public static void sendStill(ServerPlayer player,StillState state){PacketDistributor.sendToPlayer(player,state);}
    public static void sendTower(ServerPlayer player,TowerPlume state){PacketDistributor.sendToPlayer(player,state);}
    public static void sendHeater(ServerPlayer player,HeaterFlue state){PacketDistributor.sendToPlayer(player,state);}
    public static void sendChimney(ServerPlayer player,ChimneyState state){PacketDistributor.sendToPlayer(player,state);}
    public static void sendNoise(ServerPlayer player,NoiseSources sources){PacketDistributor.sendToPlayer(player,sources);}
    /** Client: the noise watch's poll (fluid-22). */
    public static void requestNoise(){PacketDistributor.sendToServer(new NoiseWatch());}
    /** Client: asks the server to watch and to stop watching drivers by their origins (W3). */
    public static void requestDrivers(List<BlockPos> watch,List<BlockPos> unwatch){if(!watch.isEmpty()||!unwatch.isEmpty())PacketDistributor.sendToServer(new DriverWatch(watch,unwatch));}
    public static void sendInstrument(ServerPlayer player,InstrumentTarget target,Instrument.Sample sample,long tick){PacketDistributor.sendToPlayer(player,new InstrumentDisplay(target,sample,tick));}
    /** Client: asks the server to watch and to stop watching tanks. */
    public static void requestTanks(List<BlockPos> watch,List<BlockPos> unwatch){if(!watch.isEmpty()||!unwatch.isEmpty())PacketDistributor.sendToServer(new TankWatch(watch,unwatch));}
    /** Client: asks the server to watch and to stop watching sight glasses ({@link Watch#SIGHT_GLASSES}) or movers ({@link Watch#MOVERS}). */
    public static void request(CustomPacketPayload.Type<Watch> kind,List<Target> watch,List<Target> unwatch){if(!watch.isEmpty()||!unwatch.isEmpty())PacketDistributor.sendToServer(new Watch(kind,watch,unwatch));}
    public static void requestInstruments(List<InstrumentTarget> watch,List<InstrumentTarget> unwatch){if(!watch.isEmpty()||!unwatch.isEmpty())PacketDistributor.sendToServer(new InstrumentWatch(watch,unwatch));}
    public static void saveGauge(int menu,GaugeSettings settings){PacketDistributor.sendToServer(new GaugeSave(menu,settings));}
    public static void savePipelineTool(int menuId, double diameter, int paint, int secondary,
                                        PipelineToolMode mode, boolean snapToPipeRack) {
        PacketDistributor.sendToServer(new PipelineToolSave(menuId, diameter, paint, secondary, mode, snapToPipeRack));
    }
    public static void openPipeLaying(boolean offHand){PacketDistributor.sendToServer(new PipeLayingOpen(offHand));}

    // ---- client: the last delivered view of each device ----

    private static final int REMEMBERED_VIEWS=32;
    private static final Map<Long,MenuData> DELIVERED=new LinkedHashMap<>(16,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Long,MenuData> eldest){return size()>REMEMBERED_VIEWS;}
    };
    /** Client: remembers the last state delivered for a device, so a menu reopened on it shows that view until its next bucket. */
    public static synchronized void remember(long identity,MenuData data){DELIVERED.put(identity,Objects.requireNonNull(data));}
    /** Client: the last state delivered in this session, or null, shown until the requested server snapshot arrives. */
    public static synchronized MenuData lastDelivered(long identity){return DELIVERED.get(identity);}
    /** Client: forgets every delivered state (leaving a world; identities belong to a world). */
    public static synchronized void forgetDelivered(){DELIVERED.clear();}
}
