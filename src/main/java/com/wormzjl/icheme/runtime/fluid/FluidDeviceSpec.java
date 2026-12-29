package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import java.util.*;

/**
 * Validated persisted initialization/boundary settings. Finite reservoir contents live only in the world ledger. A
 * reservoir's {@code volume} and {@code levelHeight} are its vessel's (a one-block tank's capacity over 1 m; a drum's
 * design volume over its height, batch 2026-10-15-custom-equipment-rendering), fixed once it is placed; {@code open}
 * whether it is open to the atmosphere under a floating roof ({@code PassiveNetwork.Inventory#open}, batch
 * 2026-10-21-floating-roof-tanks). {@code blanket} (batch 2026-11-11-gas-blanketing): the set pressure of a closed
 * vessel's gas blanketing valve, Pa absolute ({@code GasBlanket}); 0 for a device without one. {@code relief} (same
 * batch, the pressure safety valve): the set pressure of the device's pressure safety valve, Pa absolute, on a closed
 * vessel's relief port or on a pipe; 0 for a device without one. {@code reliefFace}: a pipe's valve's outlet face; null
 * for a vessel (its outlet is its relief port) and for a device without one. {@code breached} (batch
 * 2026-11-15-pollution-system, WP6b): a blast breached the vessel's wall; it stands open to the atmosphere
 * ({@link #vented}) until a repair kit closes it again. {@code open} stays what the vessel was built as. {@code ambient}
 * (batch 2026-11-15-fluid-interfaces, W2): this generator is the atmosphere, a gas intake: its charge is the ambient air
 * ({@code Air.wet}) and no player edits it; false for every other device. {@code metallurgy} (batch
 * 2026-11-16-fouling-corrosion, facts schema 29): the material of construction its wall corrodes as
 * ({@code science.integrity.Metallurgy}); {@code CARBON_STEEL} for every device until its structure names another. It
 * changes nothing the solver reads. {@code contents} (batch 2026-11-16-solute-reaction-system, WP2c, decision D-o): what a
 * generator's fluid carries of each tag, kg per kg of carrier by tag id and compound id ({@code Water} for the water); an
 * empty map states nothing (the node's tags stay the default profile), a tag id not in it keeps its default profile, and a
 * named tag's compound not in its map carries none. Read only by {@link #initialize} for a generator; an id the model does
 * not have is ignored.
 */
public record FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry, com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace,boolean breached,boolean ambient,com.wormzjl.icheme.science.integrity.Metallurgy metallurgy,Map<String,Map<String,Double>> contents,double gridArea,double operatingPressure,double desalterPressure,double interfaceHeight,double designFeed,double designRatio,double feedRate,double washRatio,Boiler boiler,double towerTds,Reactor reactor,Purifier purifier,boolean storage) {
    /**
     * A device without a desalter's controls (all three 0), as every device was before the fields existed (facts schema 37,
     * after the record's optional mark). {@code operatingPressure} (batch 2026-11-24-test-world-desalter, D0/D1): a
     * desalter's shape's operating pressure, Pa absolute, copied from its shape where it is placed and refreshed, as
     * {@code gridArea} is; 0 for none. {@code desalterPressure} (D1): the player's set pressure of its built-in pressure
     * control valve, Pa absolute; 0 reads {@code operatingPressure}. {@code interfaceHeight} (D2): the player's set height of
     * its interface over the body bottom, m; 0 reads the layer the sizing lays out ({@link #interfaceSet}).
     */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace,boolean breached,boolean ambient,com.wormzjl.icheme.science.integrity.Metallurgy metallurgy,Map<String,Map<String,Double>> contents,double gridArea){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,0,0,0,0,0,0,0,null);}
    /** These settings with a desalter's controls: its shape's operating pressure, and the player's set pressure and interface height (each 0: none, or the default). */
    public FluidDeviceSpec withDesalter(double operating,double set,double height){return operating==operatingPressure&&set==desalterPressure&&height==interfaceHeight?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operating,set,height,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,reactor,purifier,storage);}
    /**
     * The pressure a desalter's built-in pressure control valve holds, Pa absolute (D1): the player's set, else its shape's
     * operating pressure; 0 for a device that is no desalter or whose shape has none (no built-in valves: the behaviour
     * before the field).
     */
    public double controlPressure(){return gridArea>0?desalterPressure>0?desalterPressure:operatingPressure:0;}
    /** Whether this device is a desalter with its built-in control valves (D1, D2): {@link #controlPressure} above 0. */
    public boolean desalterControls(){return controlPressure()>0;}
    /** A device that is no boiler ({@code boiler} null), as every device was before the field existed (inside facts schema 37). */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace,boolean breached,boolean ambient,com.wormzjl.icheme.science.integrity.Metallurgy metallurgy,Map<String,Map<String,Double>> contents,double gridArea,double operatingPressure,double desalterPressure,double interfaceHeight,double designFeed,double designRatio,double feedRate,double washRatio){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,null);}
    /** A boiler's heat source (steam generation batch, plan section 8a WP3 step 2), saved by name. */
    public enum Heater{SOLID,FUEL,ELECTRIC,PROCESS,COLUMN;
        /** Whether the drum is fired or electric (its release floor the outlet, {@link Boiler#outlet}); else a kettle's (its floor the drum's set). */
        public boolean fired(){return this==SOLID||this==FUEL||this==ELECTRIC;}
        /**
         * The heat into the water over the fuel's heat or the power drawn (plan section 3.6 [cand], typical packaged boilers;
         * WP4): solid 0.75, fuel 0.85, electric 0.99; 1 for a kettle's tube side, whose heat is the process stream's.
         */
        public double efficiency(){return switch(this){case SOLID->.75;case FUEL->.85;case ELECTRIC->.99;case PROCESS,COLUMN->1;};}
        /** The fuel's heat or the power drawn, W or J, for {@code heat} into the water. */
        public double drawn(double heat){return Math.max(0,heat)/efficiency();}}
    /**
     * A boiler unit's facts (steam generation batch, plan section 3.3 and 8a WP3 step 2): its heated area, m²; its rating, W
     * (0 for a kettle, whose duty the process side sets); its heater; the drum's set, Pa absolute (its steam and
     * blowdown ports stand at the outlet, the set less the outlet's loss, batch 2026-12-11-boiler-one-pressure); the blowdown's dissolved-salts target, kg per kg of liquid water; whether its burners or heater
     * are on (batch 2026-12-09-boiler-revision, the owner: "remove that limit %", "add a on/off switch"): a fired or electric
     * boiler fires up to its rating when on and not at all when off; a kettle's is always on. Saved in the field that held the
     * firing limit, a share of the rating, written 1 (on) or 0 (off); any saved share above 0 reads as on.
     */
    public record Boiler(double area,double rating,Heater heater,double set,double tds,boolean on) {
        public Boiler {
            Objects.requireNonNull(heater);
            if(!(area>0)||!Double.isFinite(area)||!(rating>=0)||!Double.isFinite(rating)||!Double.isFinite(set)||!(set>=(MIN_RELIEF+com.wormzjl.icheme.science.fluid.network.BoilerLaws.OUTLET_LOSS)*(1-1e-12))
                    ||!(set<=com.wormzjl.icheme.science.fluid.network.BoilerLaws.MAX_SET)||!(tds>=com.wormzjl.icheme.science.fluid.network.BoilerLaws.TDS_MIN&&tds<=com.wormzjl.icheme.science.fluid.network.BoilerLaws.TDS_MAX)
                    )throw new IllegalArgumentException("Invalid boiler settings");
        }
        /** {@code P_high}: 1.1 times the stored drum set, Pa. */
        public double high(){return com.wormzjl.icheme.science.fluid.network.BoilerLaws.high(set);}
        /** The pressure the steam and the blowdown leave at, Pa: the stored set less the outlet's loss. */
        public double outlet(){return com.wormzjl.icheme.science.fluid.network.BoilerLaws.outlet(set);}
        public Boiler withSet(double value){return new Boiler(area,rating,heater,value,tds,on);}
        public Boiler withTds(double value){return new Boiler(area,rating,heater,set,value,on);}
        public Boiler withOn(boolean value){return new Boiler(area,rating,heater,set,tds,value);}
        /** The most heat its firing gives, W: its rating while on, 0 while off. */
        public double firingCap(){return on?rating:0;}
    }
    /** A device whose tower, if any, holds the default blowdown target ({@code towerTds} 0). */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace,boolean breached,boolean ambient,com.wormzjl.icheme.science.integrity.Metallurgy metallurgy,Map<String,Map<String,Double>> contents,double gridArea,double operatingPressure,double desalterPressure,double interfaceHeight,double designFeed,double designRatio,double feedRate,double washRatio,Boiler boiler){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,0);}
    /**
     * These settings with a cooling tower's blowdown target {@code value}, kg of dissolved salts per kg of liquid water (steam
     * generation batch, WP7; appended to the tower's facts record): 0 reads the default ({@link com.wormzjl.icheme.science.fluid.network.TowerLaws#TDS_DEFAULT}).
     */
    public FluidDeviceSpec withTowerTds(double value){return value==towerTds?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,value,reactor,purifier,storage);}
    /** The blowdown target of a tower, kg/kg: its saved one, else the default (550 mg/kg). */
    public double towerTarget(){return com.wormzjl.icheme.science.fluid.network.TowerLaws.target(towerTds);}
    /** These settings as a boiler's ({@code value}), or as no boiler's (null). */
    public FluidDeviceSpec withBoiler(Boiler value){return Objects.equals(value,boiler)?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,value,towerTds,reactor,purifier,storage);}
    /** A device that is no trickle-bed reactor ({@code reactor} null), as every device was before the field existed (inside facts schema 37). */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace,boolean breached,boolean ambient,com.wormzjl.icheme.science.integrity.Metallurgy metallurgy,Map<String,Map<String,Double>> contents,double gridArea,double operatingPressure,double desalterPressure,double interfaceHeight,double designFeed,double designRatio,double feedRate,double washRatio,Boiler boiler,double towerTds){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,null,null);}
    /**
     * A gas purifier's facts (batch 2026-12-23-test-world-hydroprocessing, PG; null for every other device, as before the field existed,
     * inside facts schema 37): the adsorber set, a unit off every island ({@link PurifierCut}). {@code productSet}: the player's set
     * pressure at its product, Pa absolute; 0 for none, and it then takes nothing. The sequencer's settings (batch
     * 2026-12-25-pressure-swing-adsorption, W1, plan section 7; appended; {@link PurifierOperation} runs on them): {@code tailSet}, the pressure the
     * beds are let down to, Pa absolute (no limit against the product's here: the page and the law hold that); what ends a step ({@code stepMode}); a bed's time on feed, s ({@code adsorptionSeconds}, for
     * {@link StepMode#TIME}); the bed volumes of feed a step takes ({@code feedVolumes}, for {@link StepMode#FEED_VOLUME}); the purge
     * gas's volume over the step's feed volume ({@code purge}); the pressure equalizations ({@link #MOST_EQUALIZATIONS}: the most the
     * beds have); whether the sequencer runs ({@code run}).
     */
    public record Purifier(double productSet,double tailSet,StepMode stepMode,double adsorptionSeconds,double feedVolumes,double purge,int equalizations,boolean run) {
        /** What ends a bed's step on feed, saved by name. */
        public enum StepMode{TIME,FEED_VOLUME}
        /** The least tail pressure and a new set's, Pa absolute. */
        public static final double LEAST_TAIL=5e3,TAIL=1.5e5;
        public static final double ADSORPTION_SECONDS=150,FEED_VOLUMES=1.4,PURGE=1.2;
        /** The ranges of the feed a step takes, in bed volumes, and the most purge. */
        public static final double LEAST_FEED_VOLUMES=.2,MOST_FEED_VOLUMES=20,MOST_PURGE=3;
        /** The {@code equalizations} that ask for the most the beds have. */
        public static final int MOST_EQUALIZATIONS=-1;
        public static final Purifier NONE=new Purifier(0);
        public Purifier {
            Objects.requireNonNull(stepMode);
            if(!(productSet>=0)||!Double.isFinite(productSet))throw new IllegalArgumentException("Invalid purifier pressure");
            if(!(tailSet>=LEAST_TAIL)||!Double.isFinite(tailSet))throw new IllegalArgumentException("Invalid purifier tail pressure");
            if(!(adsorptionSeconds>=com.wormzjl.icheme.science.adsorption.SwingSequencer.SHORTEST_STEP&&adsorptionSeconds<=com.wormzjl.icheme.science.adsorption.SwingSequencer.LONGEST_STEP)||!(feedVolumes>=LEAST_FEED_VOLUMES&&feedVolumes<=MOST_FEED_VOLUMES)||!(purge>=0&&purge<=MOST_PURGE)||equalizations<MOST_EQUALIZATIONS||equalizations>4)
                throw new IllegalArgumentException("Invalid purifier sequencer settings");
        }
        /** A set with its product's pressure alone: every other setting at its default. */
        public Purifier(double productSet){this(productSet,TAIL,StepMode.TIME,ADSORPTION_SECONDS,FEED_VOLUMES,PURGE,MOST_EQUALIZATIONS,true);}
        /** These settings with the product's pressure {@code value}, every other one kept. */
        public Purifier withProductSet(double value){return new Purifier(value,tailSet,stepMode,adsorptionSeconds,feedVolumes,purge,equalizations,run);}
    }
    /** A device that is no storage tank ({@code storage} false), as every device was before the field existed (inside facts schema 37). */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry, com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace,boolean breached,boolean ambient,com.wormzjl.icheme.science.integrity.Metallurgy metallurgy,Map<String,Map<String,Double>> contents,double gridArea,double operatingPressure,double desalterPressure,double interfaceHeight,double designFeed,double designRatio,double feedRate,double washRatio,Boiler boiler,double towerTds,Reactor reactor,Purifier purifier){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,reactor,purifier,false);}
    /**
     * These settings as a storage tank's ({@code value} true), or not (batch 2026-12-25-amine-absorption): an open vessel off every island, whose contents
     * are its unit's ({@link StorageCut}).
     */
    public FluidDeviceSpec withStorage(boolean value){return value==storage?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,reactor,purifier,value);}
    /** These settings as a gas purifier's ({@code value}), or as no purifier's (null). */
    public FluidDeviceSpec withPurifier(Purifier value){return Objects.equals(value,purifier)?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,reactor,value,storage);}
    /** These settings as a trickle-bed reactor's ({@code value}), or as no reactor's (null). */
    public FluidDeviceSpec withReactor(Reactor value){return Objects.equals(value,reactor)?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,value,purifier,storage);}
    /**
     * A trickle-bed reactor's facts, from its shape (shape fields 21) and the design it was sent with (the simulator's payload; {@code designed} false for a
     * reactor built with none). Its vessel is no node of any island: its four nozzles end their lines at port nodes with
     * accounts behind them ({@link ReactorCut}).
     * <ul>
     * <li>{@code diameter}, m, inside; {@code zoneHeights}, m, top zone first, each the height its catalyst fills;</li>
     * <li>{@code quenchMask}: bit {@code k} set where the distributor under zone {@code k + 1} injects quench; each
     * distributor's valve capacity as its design sized it, kg/s ({@code valveCapacities}, top first; 0 where none did or no
     * quench: {@link #valveCapacity} is what every reader takes);</li>
     * <li>the thermowells: each one's zone (from 0, top first) and its depth below that zone's top, m;</li>
     * <li>the player's sets: the outlet pressure, Pa absolute (0: none, the vessel takes nothing), each distributor's quench
     * flow set, kg/s;</li>
     * <li>the port pressures a compile starts from, Pa over the outlet set: the feed and hydrogen ports' ({@code inletStep}, the
     * bed's pressure drop) and the quench port's ({@code quenchStep}, the drop below the first injecting distributor). The
     * drop in force is the port node's pressure, moved
     * with the slice's plan ({@link ReactorCut#inletPressure}); nothing writes these since batch 2026-12-23-test-world-hydroprocessing.</li>
     * </ul>
     */
    public record Reactor(double diameter,double[] zoneHeights,int quenchMask,double[] valveCapacities,int[] wellZones,double[] wellDepths,
                          boolean designed,double outletSet,double[] quenchSets,double inletStep,double quenchStep) {
        public Reactor {
            zoneHeights=zoneHeights.clone();valveCapacities=valveCapacities.clone();wellZones=wellZones.clone();wellDepths=wellDepths.clone();quenchSets=quenchSets.clone();
            int zones=zoneHeights.length;
            if(!(diameter>0)||!Double.isFinite(diameter)||zones<1||zones>com.wormzjl.icheme.science.reactor.ReactorDesign.MOST_ZONES||valveCapacities.length!=zones-1||quenchSets.length!=zones-1
                    ||wellZones.length!=wellDepths.length||wellZones.length>com.wormzjl.icheme.science.reactor.ReactorDesign.MOST_THERMOWELLS||quenchMask<0)throw new IllegalArgumentException("Invalid reactor layout");
            for(double h:zoneHeights)if(!(h>0)||!Double.isFinite(h))throw new IllegalArgumentException("Invalid reactor zone height");
            for(int k=0;k<zones-1;k++)if(!(valveCapacities[k]>=0)||!Double.isFinite(valveCapacities[k])||!(quenchSets[k]>=0)||!Double.isFinite(quenchSets[k]))throw new IllegalArgumentException("Invalid reactor quench valve");
            for(int w=0;w<wellZones.length;w++)if(wellZones[w]<0||wellZones[w]>=zones||!(wellDepths[w]>=0)||!Double.isFinite(wellDepths[w]))throw new IllegalArgumentException("Invalid reactor thermowell");
            if(!(outletSet>=0)||!Double.isFinite(outletSet)||!(inletStep>=0)||!Double.isFinite(inletStep)||!(quenchStep>=0)||!Double.isFinite(quenchStep))throw new IllegalArgumentException("Invalid reactor pressure");
        }
        @Override public double[] zoneHeights(){return zoneHeights.clone();}
        @Override public double[] valveCapacities(){return valveCapacities.clone();}
        @Override public int[] wellZones(){return wellZones.clone();}
        @Override public double[] wellDepths(){return wellDepths.clone();}
        @Override public double[] quenchSets(){return quenchSets.clone();}
        public int zones(){return zoneHeights.length;}
        /** Whether the distributor under zone {@code k + 1} (from 0) injects quench. */
        public boolean injects(int k){return (quenchMask>>k&1)!=0;}
        /**
         * The capacity, kg/s, of the quench valve under zone {@code k + 1} (from 0): 0 for a distributor that does not inject, the
         * design's where it sized one, else the standard valve of the vessel's diameter.
         */
        public double valveCapacity(int k){return !injects(k)?0:valveCapacities[k]>0?valveCapacities[k]:com.wormzjl.icheme.science.reactor.ReactorDesign.standardValveCapacity(diameter);}
        /** Each distributor's quench flow set within its valve's capacity, kg/s, top first: what it takes of a full account. */
        public double[] quenchAtSets(){var out=quenchSets();for(int k=0;k<out.length;k++)out[k]=Math.min(out[k],valveCapacity(k));return out;}
        public Reactor withSets(double outlet,double[] quench){return new Reactor(diameter,zoneHeights,quenchMask,valveCapacities,wellZones,wellDepths,designed,outlet,quench,inletStep,quenchStep);}
        @Override public boolean equals(Object o){return o instanceof Reactor r&&diameter==r.diameter&&Arrays.equals(zoneHeights,r.zoneHeights)&&quenchMask==r.quenchMask
                &&Arrays.equals(valveCapacities,r.valveCapacities)&&Arrays.equals(wellZones,r.wellZones)&&Arrays.equals(wellDepths,r.wellDepths)&&designed==r.designed&&outletSet==r.outletSet
                &&Arrays.equals(quenchSets,r.quenchSets)&&inletStep==r.inletStep&&quenchStep==r.quenchStep;}
        @Override public int hashCode(){return Objects.hash(diameter,quenchMask,designed,outletSet,inletStep,quenchStep)*31+Arrays.hashCode(zoneHeights)+Arrays.hashCode(valveCapacities)+Arrays.hashCode(wellZones)+Arrays.hashCode(wellDepths)+Arrays.hashCode(quenchSets);}
        @Override public String toString(){return "Reactor[d="+diameter+", zones="+Arrays.toString(zoneHeights)+", designed="+designed+", outlet="+outletSet+", steps="+inletStep+"/"+quenchStep+"]";}
    }
    /**
     * The vessel's pressure set the safety valve's rules read, Pa absolute (plan section 3.3, "The safety valve stays an
     * optional accessory"): a desalter's {@link #controlPressure}, else a boiler's stored drum set; 0 for neither.
     */
    public double pressureSet(){double p=controlPressure();return p>0?p:boiler!=null?boiler.set():0;}
    /**
     * The height a desalter's interface valve holds its interface at, m over the body bottom (D2): the player's set, else
     * the interface of the layer the sizing's settling law is laid out at ({@code DesalterField.WATER_LAYER} of the
     * capacity, owner decision O2: V-101 0.455 m); 0 without the valves ({@link #desalterControls}).
     */
    public double interfaceSet(){return !desalterControls()?0:interfaceHeight>0?interfaceHeight:geometry.heightAt(com.wormzjl.icheme.science.fluid.network.DesalterField.WATER_LAYER*geometry.capacity());}
    /**
     * A desalter's feed valves (D7, owner "S1 two ports", "Crude flow + wash ratio"). {@code designFeed}, kg/s, and
     * {@code designRatio}, a share of the crude by mass: its shape's operating point, copied as {@code operatingPressure} is;
     * 0 for none. {@code feedRate} and {@code washRatio}: the player's sets of its crude valve and wash valve; 0 reads the
     * design's, else the start values ({@link #FEED_LOADING}, {@link #DEFAULT_WASH_RATIO}).
     */
    public FluidDeviceSpec withDesalterFeed(double designFeed,double designRatio,double feed,double ratio){return designFeed==this.designFeed&&designRatio==this.designRatio&&feed==feedRate&&ratio==washRatio?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feed,ratio,boiler,towerTds,reactor,purifier,storage);}
    /**
     * A hand-built desalter's crude feed rate per m² of its grids' plan area, kg/s (D7; computed from the test world's
     * sizing, V-101: 167 kg/s over 4.5 by 11 m; a candidate, not checked against a source).
     */
    public static final double FEED_LOADING=3.4;
    /** A hand-built desalter's wash water ratio, a share of the crude by mass (D7; practice 3 to 8 %, the test world's 5 %). */
    public static final double DEFAULT_WASH_RATIO=.05;
    /** The crude feed rate a desalter's crude valve holds, kg/s (D7): the player's, else its design's, else {@link #FEED_LOADING} times its plan area; 0 without its controls. */
    public double feedSet(){return !desalterControls()?0:feedRate>0?feedRate:designFeed>0?designFeed:FEED_LOADING*gridArea;}
    /** The wash ratio a desalter's wash valve holds (D7): the player's, else its design's, else {@link #DEFAULT_WASH_RATIO}; 0 without its controls. */
    public double ratioSet(){return !desalterControls()?0:washRatio>0?washRatio:designRatio>0?designRatio:DEFAULT_WASH_RATIO;}
    /** Whether {@code value} m is an interface height a desalter of this geometry takes: above 0, below its height less 10 % of it. */
    public boolean interfaceTakes(double value){return value>0&&value<.9*geometry.height();}
    /** A device without a desalter's electric grids ({@code gridArea} 0), as every device was before the field existed (inside facts schema 37). */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace,boolean breached,boolean ambient,com.wormzjl.icheme.science.integrity.Metallurgy metallurgy,Map<String,Map<String,Double>> contents){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,0);}
    /** These settings with a desalter's grid plan area {@code value}, m² (batch 2026-11-16-solute-reaction-system, WP6 P2; 0: none). */
    public FluidDeviceSpec withGridArea(double value){return value==gridArea?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,value,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,reactor,purifier,storage);}
    /** A device whose fluid states no contents (an empty map), as every device was before the field existed (facts schema 37). */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace,boolean breached,boolean ambient,com.wormzjl.icheme.science.integrity.Metallurgy metallurgy){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,Map.of());}
    /** These settings with the stated contents {@code value} (D-o; empty: none). */
    public FluidDeviceSpec withContents(Map<String,Map<String,Double>> value){return value.equals(contents)?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,value,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,reactor,purifier,storage);}
    /** A device of carbon steel, as every device was before the field existed (facts schema 29). */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace,boolean breached,boolean ambient){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL);}
    /** These settings built of {@code value} (batch 2026-11-16-fouling-corrosion: a structure's material of construction). */
    public FluidDeviceSpec withMetallurgy(com.wormzjl.icheme.science.integrity.Metallurgy value){return value==metallurgy?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,value,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,reactor,purifier,storage);}
    /** A device no blast has breached and that is not the atmosphere (both false), as every device was before the fields existed. */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,false,false);}
    /** These settings with the wall breached ({@code value} true) or whole again. */
    public FluidDeviceSpec withBreached(boolean value){return value==breached?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,value,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,reactor,purifier,storage);}
    /**
     * Whether the vessel's inventory stands open to the atmosphere ({@code PassiveNetwork.Inventory#open}): built open, or
     * breached. Every place a registration's settings become a graph inventory reads this; a breached vessel carries no
     * gas blanket there ({@link #ventedBlanket}) and is never rigid.
     */
    public boolean vented(){return open||breached;}
    /** The blanketing valve's set pressure the graph inventory carries: none while the vessel is {@link #vented}. */
    public double ventedBlanket(){return vented()?0:blanket;}
    /** A device without a gas blanketing valve ({@code blanket} 0), as every device was before the field existed. */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,0);}
    /** A device without a pressure safety valve ({@code relief} 0), as every device was before the field existed. */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,0,null);}
    public FluidDeviceSpec withTower(com.wormzjl.icheme.science.fluid.network.CoolingTower value) {return new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,value,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,value==null?0:towerTds);}
    /** These settings at pressure {@code value}, Pa (a column port moved to its stage, WP8 of batch 2026-11-27-port-lines-and-desalter-unit). */
    public FluidDeviceSpec withPressure(double value){return value==pressure?this:new FluidDeviceSpec(volume,temperature,value,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,reactor,purifier,storage);}
    /** These settings with a gas blanketing valve set to {@code value} Pa absolute, or without one (0). */
    public FluidDeviceSpec withBlanket(double value){return value==blanket?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,value,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,reactor,purifier,storage);}
    /** These settings with a pressure safety valve set to {@code value} Pa absolute, its outlet at {@code face} (a pipe's; null on a vessel), or without one (0, null). */
    /** These settings with both valves' set pressures at once (either 0 without that valve), the safety valve's outlet kept. */
    public FluidDeviceSpec withValves(double blanket,double relief){return blanket==this.blanket&&relief==this.relief?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,relief>0?reliefFace:null,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,reactor,purifier,storage);}
    public FluidDeviceSpec withRelief(double value,PhysicalFluidTopology.Direction face){return value==relief&&face==reliefFace?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,value,face,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,reactor,purifier,storage);}
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open){this(volume,temperature,pressure,composition,solids,levelHeight,open,com.wormzjl.icheme.science.fluid.network.VesselGeometry.prism(volume,levelHeight),null);}
    public FluidDeviceSpec withGeometry(com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry){return new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,reactor,purifier,storage);}
    /** These settings with the charge (temperature, pressure, composition) of a restate, every valve kept. */
    public FluidDeviceSpec withCharge(double temperature,double pressure,double[] composition){return new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds,reactor,purifier,storage);}
    /**
     * A pressure safety valve's set pressure, Pa absolute (decision D3 of the plan): from 10 kPa over the game's ambient to
     * 20 MPa over it (10 MPa until batch 2026-12-12-pressure-limit-20-mpa), on a boiler to its drum's top ({@link #reliefTop});
     * 300 kPa over it when fitted.
     */
    public static final double MIN_RELIEF=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE+1e4,MAX_RELIEF=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE+2e7,DEFAULT_RELIEF=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE+3e5;
    /**
     * Whether {@code value} Pa absolute is a set pressure a pressure safety valve on a device with these settings takes: in
     * range, above its blanketing valve's vent pressure, and above a desalter's control pressure (D1).
     */
    public boolean reliefTakes(double value){return reliefTakes(value,blanket,reliefTop())&&!(pressureSet()>0&&setRefused(pressureSet(),value));}
    /**
     * The highest set a pressure safety valve on a device with these settings takes, Pa absolute ({@link #reliefTop(Boiler)}).
     */
    public double reliefTop(){return reliefTop(boiler);}
    /**
     * The highest set a pressure safety valve takes on a device with boiler facts {@code boiler} (null: none), Pa absolute: a
     * boiler's drum top, {@link com.wormzjl.icheme.science.fluid.network.BoilerLaws#MAX_SET} (101 bar), as before batch
     * 2026-12-12-pressure-limit-20-mpa (P0b.3 of the catalyst work plan): the drum's steam table ends at
     * {@code BoilerTable.TOP_PRESSURE} (133 bar), so a valve set above it could never lift; else {@link #MAX_RELIEF}.
     */
    public static double reliefTop(Boiler boiler){return boiler!=null?com.wormzjl.icheme.science.fluid.network.BoilerLaws.MAX_SET:MAX_RELIEF;}
    /**
     * Whether a pressure safety valve set to {@code relief} Pa (0: none fitted) refuses a desalter's pressure control set
     * {@code set} Pa: one at or above the valve's set (D1; owner decision D7 of the Codex GUI/runtime review). The valve stays
     * a closed branch in the model, so the vessel never runs at its set. The one test of the pair: a valve edit
     * ({@link #reliefTakes}), a structure's re-registration ({@link #refreshedOperatingPressure}) and the unit's set in force
     * ({@code DesalterCut.storedSet}, {@code pressureSet}) all read it.
     */
    public static boolean setRefused(double set,double relief){return relief>0&&set>=relief;}
    /** Whether the safety valve these settings fit refuses a pressure control set {@code set} Pa ({@link #setRefused}). */
    public boolean refusesSet(double set){return setRefused(set,relief);}
    /**
     * The operating pressure a desalter re-registered onto a rebuilt shape stores, Pa absolute: its shape's {@code shaped},
     * unless that would be its set in force (the {@code former} settings hold no player's set) and the safety valve the new
     * registration keeps, set to {@code relief} Pa (0: none kept), refuses it ({@link #setRefused}); the operating pressure
     * the former settings hold then stays, as a refused valve edit or controller plan leaves the set in force. A design can
     * put it there: the kept valve was fitted at 1.1 times the set of the vessel it was fitted on (1.32 MPa on the default
     * 1.2 MPa), while a rebuilt shape's operating pressure is the sheet's or the constructor's, up to
     * {@link com.wormzjl.icheme.science.equipment.EquipmentShape#MAX_OPERATING_PRESSURE}.
     */
    public static double refreshedOperatingPressure(FluidDeviceSpec former,double shaped,double relief){return former.desalterPressure==0&&setRefused(shaped,relief)?former.operatingPressure:shaped;}
    /** Whether a safety valve takes the set pressure {@code value} beside a blanketing valve set to {@code blanket} (0: none), on a device that is no boiler. */
    public static boolean reliefTakes(double value,double blanket){return reliefTakes(value,blanket,MAX_RELIEF);}
    /**
     * Whether a safety valve takes the set pressure {@code value} beside a blanketing valve set to {@code blanket} (0: none),
     * up to {@code top} Pa ({@link #reliefTop}).
     */
    public static boolean reliefTakes(double value,double blanket,double top){return value>=MIN_RELIEF&&value<=top&&(!(blanket>0)||value>com.wormzjl.icheme.science.fluid.network.GasBlanket.ventPressure(blanket));}
    /** The largest vessel volume, m³ (a floating-roof tank 40 m across with 23 m of fill holds about 28,900 m³, owner
     * decision FR6), and the tallest level height, m. */
    /** A gas blanketing valve's set pressure, Pa absolute: from 5 kPa over the game's ambient to 10 bar over it; 20 kPa over it when fitted. */
    public static final double MIN_BLANKET=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE+5000,MAX_BLANKET=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE+1e6,DEFAULT_BLANKET=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE+20000;
    public static final double MAX_VOLUME=com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_VOLUME,MAX_LEVEL_HEIGHT=128;
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight){this(volume,temperature,pressure,composition,solids,levelHeight,false);}
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition){this(volume,temperature,pressure,composition,SlurryFeed.NONE);}
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids){this(volume,temperature,pressure,composition,solids,com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.LEVEL_HEAD_HEIGHT);}
    public FluidDeviceSpec {
        Objects.requireNonNull(metallurgy);
        if(boiler!=null&&gridArea>0)throw new IllegalArgumentException("A desalter is no boiler");
        if(reactor!=null&&(boiler!=null||gridArea>0))throw new IllegalArgumentException("A reactor is no desalter and no boiler");
        if(purifier!=null&&(boiler!=null||reactor!=null||gridArea>0))throw new IllegalArgumentException("A purifier is no desalter, no boiler and no reactor");
        if(storage&&(!open||tower!=null||boiler!=null||reactor!=null||purifier!=null||gridArea>0))throw new IllegalArgumentException("A storage tank is a plain open vessel");
        if(!(gridArea>=0)||!Double.isFinite(gridArea))throw new IllegalArgumentException("Invalid grid area");
        var stated=new TreeMap<String,Map<String,Double>>();
        for(var tag:contents.entrySet()) {
            var row=new TreeMap<String,Double>();
            for(var entry:tag.getValue().entrySet()) {
                if(entry.getKey().isBlank()||entry.getKey().length()>256||!Double.isFinite(entry.getValue())||entry.getValue()<0)throw new IllegalArgumentException("Invalid stated contents");
                row.put(entry.getKey(),entry.getValue());
            }
            if(tag.getKey().isBlank()||tag.getKey().length()>256)throw new IllegalArgumentException("Invalid stated contents");
            stated.put(tag.getKey(),Collections.unmodifiableMap(row));
        }
        contents=Collections.unmodifiableMap(stated);
        if(!Double.isFinite(towerTds)||!com.wormzjl.icheme.science.fluid.network.TowerLaws.settable(towerTds)||towerTds!=0&&tower==null)throw new IllegalArgumentException("Invalid cooling tower blowdown target");
        if(tower!=null&&(!open||Math.abs(tower.basinVolume()-volume)>1e-8*volume||levelHeight!=com.wormzjl.icheme.science.fluid.network.CoolingTower.BASIN_DEPTH))throw new IllegalArgumentException("A cooling tower needs its own open basin geometry");
        if(!(blanket>=0)||!Double.isFinite(blanket)||blanket>0&&(open||blanket<MIN_BLANKET||blanket>MAX_BLANKET))throw new IllegalArgumentException("Invalid gas blanket pressure");
        if(!(relief>=0)||!Double.isFinite(relief)||relief>0&&(open||!reliefTakes(relief,blanket,reliefTop(boiler)))||relief==0&&reliefFace!=null)throw new IllegalArgumentException("Invalid relief set pressure");
        if(ambient&&(open||tower!=null||blanket>0||relief>0||solids.volumeFraction()>0))throw new IllegalArgumentException("The atmosphere is a plain gas boundary");
        if(!(operatingPressure==0||operatingPressure>=com.wormzjl.icheme.science.equipment.EquipmentShape.MIN_OPERATING_PRESSURE&&operatingPressure<=com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_OPERATING_PRESSURE)
                ||!(desalterPressure==0||desalterPressure>=MIN_RELIEF&&desalterPressure<=MAX_RELIEF)||!(interfaceHeight==0||interfaceHeight>0&&interfaceHeight<.9*levelHeight)
                ||!(designFeed>=0&&designFeed<=com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_FEED_RATE&&feedRate>=0&&feedRate<=com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_FEED_RATE)
                ||!(designRatio>=0&&designRatio<=com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_WASH_RATIO&&washRatio>=0&&washRatio<=com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_WASH_RATIO))throw new IllegalArgumentException("Invalid desalter control settings");
        Objects.requireNonNull(solids);Objects.requireNonNull(geometry);if(Math.abs(geometry.capacity()-volume)>volume*1e-8||Math.abs(geometry.height()-levelHeight)>levelHeight*1e-8)throw new IllegalArgumentException("Geometry differs from vessel capacity");composition=composition.clone();
        // Structural bounds only. The input box a setting must lie in is the property package's envelope, so it is checked
        // against the model (validate, initialize), not against constants here.
        if(!Double.isFinite(volume)||volume<=0||volume>MAX_VOLUME||!Double.isFinite(levelHeight)||levelHeight<=0||levelHeight>MAX_LEVEL_HEIGHT||!Double.isFinite(temperature)||!(temperature>0)||!Double.isFinite(pressure)||!(pressure>0)||(composition.length<1||composition.length>com.wormzjl.icheme.science.material.MaterialAxis.MAX_CONSERVED_COMPONENTS))throw new IllegalArgumentException("Device settings outside the fluid model's bounds");
        double sum=0;for(double amount:composition){if(!Double.isFinite(amount)||amount<0)throw new IllegalArgumentException("Invalid composition");sum+=amount;}
        if(!Double.isFinite(sum)||sum<=0)throw new IllegalArgumentException("Empty composition");
        if(Math.abs(sum-1)>1e-12)for(int i=0;i<composition.length;i++)composition[i]/=sum;
        composition=shared(composition);
    }
    /**
     * The pure compositions, one array for each length and compound (batch 2026-12-23-codebase-optimization): nearly every
     * pipe and nozzle states one, on an axis of some 48 entries. None is written or handed out ({@link #composition} copies).
     */
    private static final Map<Long,double[]> PURE=new java.util.concurrent.ConcurrentHashMap<>();
    private static double[] shared(double[] composition) {
        int pure=-1;
        for(int i=0;i<composition.length;i++) {
            if(pure<0&&composition[i]==1)pure=i;
            else if(Double.doubleToRawLongBits(composition[i])!=0)return composition;
        }
        return pure<0?composition:PURE.computeIfAbsent((long)composition.length<<32|pure,key->composition);
    }
    @Override public double[] composition(){return composition.clone();}
    /** The length of {@link #composition}, read without a copy. */
    public int components(){return composition.length;}
    public static FluidDeviceSpec nitrogen(){return nitrogen(com.wormzjl.icheme.science.material.MaterialRuntime.current());}
    public static FluidDeviceSpec water(){return water(com.wormzjl.icheme.science.material.MaterialRuntime.current());}
    public static FluidDeviceSpec nitrogen(com.wormzjl.icheme.science.material.MaterialCatalog catalog){return pure(catalog,"Nitrogen");}
    public static FluidDeviceSpec water(com.wormzjl.icheme.science.material.MaterialCatalog catalog){return pure(catalog,"Water");}
    private static FluidDeviceSpec pure(com.wormzjl.icheme.science.material.MaterialCatalog catalog,String id) {
        var ids=new ArrayList<>(catalog.conservedComponents(com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(catalog)));
        var axis=new com.wormzjl.icheme.science.material.MaterialAxis(ids);double[] n=new double[axis.size()];n[axis.requireIndex(id)]=1;
        return new FluidDeviceSpec(1,298.15,101325,n);
    }
    /**
     * Refuses a void's or a generator's temperature and pressure outside the package envelope, when the player sets them
     * ({@link com.wormzjl.icheme.science.fluid.thermo.FluidDomain#requireInput}: an input box, plan decision 9, never
     * a hold of a state the network reaches by itself). A reservoir is placed empty (decision D54) unless its
     * placing names a charge ({@link StartingCharge}; owner, 2026-12-28), and pipes and actuators hold nothing.
     */
    public void validate(FluidThermodynamics model,TopologyCompiler.Kind kind) {
        if(tower!=null&&kind!=TopologyCompiler.Kind.RESERVOIR)throw new IllegalArgumentException("A cooling tower must be a reservoir");
        if(composition.length!=model.components().size())throw new IllegalArgumentException("Device composition differs from captured fluid axis");
        switch(kind) {
            case VOID,GENERATOR->model.domain().requireInput(temperature,pressure);
            default->{}
        }
    }
    /**
     * Whether {@code other} differs from these settings at most in the vessel's geometry (its volume, level height and
     * opening): the only edit a placed vessel takes, a layout refresh rebuilding it to another size (batch
     * 2026-10-26-backward-compat), which keeps what it holds. A breach and its repair (WP6b) are such edits too: they change
     * only {@code breached}.
     */
    public boolean sameCharge(FluidDeviceSpec other) {
        return temperature==other.temperature&&pressure==other.pressure&&Arrays.equals(composition,other.composition)&&solids.equals(other.solids);
    }
    /** Called for first activation, never to reconcile an already owned finite reservoir. */
    public PassiveNetwork.Reservoir initialize(PhysicalFluidTopology.Device device,FluidThermodynamics model,Runnable checkpoint) {
        validate(model,device.kind());
        var kind=switch(device.kind()) {case RESERVOIR->PassiveNetwork.NodeKind.RESERVOIR;case GENERATOR->PassiveNetwork.NodeKind.GENERATOR;case VOID->PassiveNetwork.NodeKind.VOID;default->throw new IllegalArgumentException("Pipes and actuators have no owned reservoir");};
        // Decision D54: a placed reservoir holds nothing; it fills from what its connections deliver. A charge its placing names
        // is put in where the placing is applied (PhysicalRegistry.initialize), never here, where a load comes too.
        if(kind==PassiveNetwork.NodeKind.RESERVOIR){var n=PassiveNetwork.emptyVessel(device.id(),device.position().y(),volume,levelHeight,vented(),model);return new PassiveNetwork.Reservoir(n.id(),n.elevation(),n.state(),n.kind(),new PassiveNetwork.Inventory(volume,n.inventory().moles(),0,n.inventory().solids(),levelHeight,vented(),geometry,null,tower).withBlanket(ventedBlanket()).withRigid(device.bufferedBurner()&&!vented()));}
        FluidThermodynamics.State state;
        // C1 B (batch 2026-11-10-chimney): a sink open to the air stands at the atmosphere of its own height, whatever its spec says.
        if(kind==PassiveNetwork.NodeKind.VOID)state=model.initialNitrogenCharge(volume,temperature,device.atmospheric()?com.wormzjl.icheme.science.fluid.solver.PhaseLayout.atmosphere(device.position().y()):pressure,checkpoint);
        else {
            var n=composition.clone();var unit=model.flashTP(temperature,pressure,n,checkpoint);
            var stock=solids.unitMass(model.solids);double liquidVolume=unit.condensedVolume();
            if(solids.volumeFraction()>0&&liquidVolume==0)throw new IllegalArgumentException("A slurry generator needs a liquid carrier");
            double solidVolume=solids.volumeFraction()/(1-solids.volumeFraction())*liquidVolume;
            double factor=volume/(unit.volume()+solidVolume);for(int c=0;c<n.length;c++)n[c]*=factor;
            state=model.flashTP(temperature,pressure,n,checkpoint).withSolids(solidVolume==0?com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY:stock.scale(solidVolume*factor/stock.volume()));
        }
        var inventory=new PassiveNetwork.Inventory(volume,com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(state),state.internalEnergy(),state.solids());
        // D-o: a generator whose spec states contents holds them explicitly; a void holds none.
        if(kind==PassiveNetwork.NodeKind.GENERATOR&&!contents.isEmpty())inventory=inventory.withTags(stated(model,inventory.moles()));
        return new PassiveNetwork.Reservoir(device.id(),device.position().y(),state,kind,inventory);
    }
    /**
     * The tags of a stock of {@code moles} on {@code model}'s axis with these stated contents (D-o): a tag the map names
     * carries {@code content * moles * molar mass} on each compound (0 where its map lacks the compound), every other tag
     * its default profile. A tag id or a compound id the model does not have is ignored.
     */
    com.wormzjl.icheme.science.solute.TagSet stated(FluidThermodynamics model,double[] moles){return stated(model,contents,moles);}
    /**
     * The tags of a stock of {@code moles} on {@code model}'s axis with stated contents {@code contents} (kg per kg of carrier
     * by tag id and compound id): {@link #stated(FluidThermodynamics,double[])}'s rule, which a converter's fill shares
     * (batch 2026-12-04-steam-generation, WP1: a conversion rule's contents on its water).
     */
    static com.wormzjl.icheme.science.solute.TagSet stated(FluidThermodynamics model,Map<String,Map<String,Double>> contents,double[] moles) {
        var axis=model.tagModel();var kg=axis.defaults(moles).kg();var ids=new ArrayList<>(model.compounds());ids.add(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER);
        for(int t=0;t<axis.tagCount();t++) {
            var row=contents.get(axis.tags().get(t).id());if(row==null)continue;
            for(int c=0;c<moles.length;c++)kg[t][c]=row.getOrDefault(ids.get(c),0.0)*moles[c]*axis.molarMassAt(c);
        }
        return com.wormzjl.icheme.science.solute.TagSet.of(kg,moles.length);
    }
    @Override public boolean equals(Object value){return value instanceof FluidDeviceSpec other&&storage==other.storage&&Objects.equals(purifier,other.purifier)&&Objects.equals(tower,other.tower)&&blanket==other.blanket&&relief==other.relief&&reliefFace==other.reliefFace&&breached==other.breached&&ambient==other.ambient&&metallurgy==other.metallurgy&&gridArea==other.gridArea&&operatingPressure==other.operatingPressure&&desalterPressure==other.desalterPressure&&interfaceHeight==other.interfaceHeight&&designFeed==other.designFeed&&designRatio==other.designRatio&&feedRate==other.feedRate&&washRatio==other.washRatio&&geometry.equals(other.geometry)&&volume==other.volume&&levelHeight==other.levelHeight&&open==other.open&&temperature==other.temperature&&pressure==other.pressure&&Arrays.equals(composition,other.composition)&&solids.equals(other.solids)&&Objects.equals(boiler,other.boiler)&&towerTds==other.towerTds&&Objects.equals(reactor,other.reactor);}
    @Override public int hashCode(){return 31*Objects.hash(volume,levelHeight,open,temperature,pressure,solids,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,gridArea,operatingPressure,desalterPressure,interfaceHeight,designFeed,designRatio,feedRate,washRatio,boiler,towerTds)+Arrays.hashCode(composition)+31*Objects.hashCode(reactor)+37*Objects.hashCode(purifier)+(storage?41:0);}
}
