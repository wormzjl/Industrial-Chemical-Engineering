package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.network.InlineFilter;

/** Read-only presentation of a committed interval; a null state denotes a zero-holdup pipe segment. */
public record FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state,
                        double massFlow,List<PipeTransfer> pipeHistory,Double devicePressureChange,
                        double intervalSeconds,List<PipeRoute> pipeRoutes,InlineFilter filter,PipeInfo pipeInfo,
                        List<Outlet> outlets,Tank tank,Heat heat,Tower tower,Drive drive,Power power,Pump pump,Flare flare,Still still,Chimney chimney,Relief relief,Converter converter,Integrity integrity,Trim trim,List<VesselNozzle> boundaryNozzles,@org.jetbrains.annotations.Nullable Contents contents,@org.jetbrains.annotations.Nullable Boiler boiler,@org.jetbrains.annotations.Nullable Reactor reactor,@org.jetbrains.annotations.Nullable Purifier purifier) {
    /** This view with {@code value} as its gas purifier unit's page (null: none). */
    public FluidView withPurifier(@org.jetbrains.annotations.Nullable Purifier value){return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,reactor,value);}
    /**
     * A gas purifier unit's page (batch 2026-12-23-test-world-hydroprocessing, PG), from its last cycle ({@code PurifierOperation.Shown}) and
     * its fact; display data, no protocol number. The product's set pressure, Pa absolute (0: none). From the last cycle, null before the
     * first: its feed, product and off gas, kg/s; the hydrogen in the product and in the off gas, mol/s. Null too where the cycle took no
     * feed: the product's temperature, K, and the hydrogen sulfide in the feed and in the product, mol/mol. Since batch
     * 2026-12-25-pressure-swing-adsorption (W3): the set's {@code beds} (0: not known); the settings its bed cycle runs on and those that
     * start with the next one (null: none); its adsorbent (null: uncharged); its bed cycle's readings (null before the first); the names
     * of what it has to say, the first the gravest ({@code PurifierOperation.Notice}); the settings a controller holds (null: none).
     */
    public record Purifier(double productSet,Double feed,Double product,Double offGas,Double hydrogen,Double hydrogenLost,Double temperature,Double sulfideIn,Double sulfideOut,
                           int beds,@org.jetbrains.annotations.Nullable PurifierProgram program,@org.jetbrains.annotations.Nullable PurifierProgram pending,@org.jetbrains.annotations.Nullable PurifierCharge charge,@org.jetbrains.annotations.Nullable PurifierBed bed,List<String> alarms,@org.jetbrains.annotations.Nullable PurifierHeld held) {
        public Purifier {alarms=alarms==null?List.of():List.copyOf(alarms);}
    }
    /** The settings a set's bed cycle runs on: its pressures, Pa absolute; what ends a step; a bed's time on feed, s; the feed of a step, bed volumes; the purge ratio; its equalizations. */
    public record PurifierProgram(double productSet,double tailSet,FluidDeviceSpec.Purifier.StepMode stepMode,double adsorptionSeconds,double feedVolumes,double purge,int equalizations) {}
    /** What a controller holds of a set's sequencer, null for a setting it leaves alone: a bed's time on feed, s; the feed of a step, bed volumes; the purge ratio; whether it runs. */
    public record PurifierHeld(Double adsorptionSeconds,Double feedVolumes,Double purge,Boolean run) {}
    /** A set's adsorbent: its id, the items it holds and the items that fill it. */
    public record PurifierCharge(String adsorbent,int items,int full) {}
    /**
     * A set's bed cycle: the place in it, 0 to 1, and its length, s; the light gas's share of the product and the light gas in it per light
     * gas fed (null without product); the gas's speed over a bed on feed and the speed that lifts the pellets, m/s; a bed's pressure
     * drop, Pa; the hottest bed temperature and the tail gas's (null without tail gas), K; what the beds hold, mol.
     */
    public record PurifierBed(double phase,double seconds,Double purity,Double recovery,Double speed,Double lift,Double drop,Double hottest,Double tailTemperature,Double holdup) {}
    /** Every field but a reactor unit's. */
    public FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state, double massFlow,List<PipeTransfer> pipeHistory,Double devicePressureChange, double intervalSeconds,List<PipeRoute> pipeRoutes,InlineFilter filter,PipeInfo pipeInfo, List<Outlet> outlets,Tank tank,Heat heat,Tower tower,Drive drive,Power power,Pump pump,Flare flare,Still still,Chimney chimney,Relief relief,Converter converter,Integrity integrity,Trim trim,List<VesselNozzle> boundaryNozzles,@org.jetbrains.annotations.Nullable Contents contents,@org.jetbrains.annotations.Nullable Boiler boiler){this(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,null,null);}
    /** This view with {@code value} as its reactor unit's page (null: none). */
    public FluidView withReactor(@org.jetbrains.annotations.Nullable Reactor value){return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,value,purifier);}
    /**
     * A trickle-bed reactor unit's page, from its last cycle ({@code ReactorOperation.Shown}) and its facts; display
     * data, no protocol number. Its outlet set, Pa absolute, and each distributor's quench set, kg/s (0 for one that does not
     * inject); each zone's catalyst, kg. From the last cycle, null before the first: the feed's
     * and the hydrogen's mass flows, kg/s; each thermowell's temperature, K; each zone's rise, K, and its mean, K; the bed's mean, K; its pressure drop, Pa; each distributor's quench take, kg/s; the shares of the sulfur and
     * nitrogen removed (a cycle that took no feed and no hydrogen reads no temperature, rise, drop or share: null, or an
     * empty array); the conditions by name ({@code BedCycle.Condition}) and the
     * table's notices by name (the unit's notices, in words, are its view's status). Whether the reactor runs, so its
     * catalyst cannot be loaded or unloaded ({@code running}: its last cycle took feed, hydrogen or quench).
     */
    public record Reactor(double outletSet,double[] quenchSets,double[] catalystKilograms,Double feed,Double hydrogen,double[] wellKelvin,
                          double[] zoneRise,double[] zoneMean,Double averageKelvin,Double pressureDrop,double[] quenchTakes,Double sulfurRemoved,Double nitrogenRemoved,
                          List<String> conditions,List<String> tableNotices,
                          List<String> zoneDesigns,double[] zoneActivity,double[] zoneSulfided,double[] zoneMouthFill,double[] zoneSintered,double[] zoneCoke,
                          double[] zoneCapacityKilograms,double[] quenchOpenings,double[] zoneInletKelvin,Double inletKelvin,Double outletKelvin,Double allowedPressureDrop,
                          Double hydrogenPerFeed,boolean running,double[] quenchHeld) {
        public Reactor {quenchSets=quenchSets.clone();catalystKilograms=catalystKilograms.clone();wellKelvin=wellKelvin.clone();zoneRise=zoneRise.clone();zoneMean=zoneMean.clone();
            quenchTakes=quenchTakes.clone();conditions=List.copyOf(conditions);tableNotices=List.copyOf(tableNotices);
            zoneDesigns=List.copyOf(zoneDesigns);zoneActivity=zoneActivity.clone();zoneSulfided=zoneSulfided.clone();zoneMouthFill=zoneMouthFill.clone();
            zoneSintered=zoneSintered.clone();zoneCoke=zoneCoke.clone();zoneCapacityKilograms=zoneCapacityKilograms.clone();quenchOpenings=quenchOpenings.clone();
            zoneInletKelvin=zoneInletKelvin.clone();quenchHeld=quenchHeld==null?new double[0]:quenchHeld.clone();}
        /** The flow set a controller holds distributor {@code k}'s quench valve at (from the top, from 0), kg/s, or null for none: the player's set waits under it. */
        public @org.jetbrains.annotations.Nullable Double held(int k){return k>=0&&k<quenchHeld.length&&quenchHeld[k]>=0?Double.valueOf(quenchHeld[k]):null;}
        /** A published temperature, K, or null where the page gives none: null, not finite, or its mark of 0 K (a value that was not finite). */
        public static @org.jetbrains.annotations.Nullable Double kelvin(@org.jetbrains.annotations.Nullable Double published){return published!=null&&Double.isFinite(published)&&published>0?published:null;}
    }
    public FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state,double massFlow,List<PipeTransfer> pipeHistory,Double devicePressureChange,
                     double intervalSeconds,List<PipeRoute> pipeRoutes,InlineFilter filter,PipeInfo pipeInfo,List<Outlet> outlets,Tank tank,Heat heat,Tower tower,Drive drive,Power power,Pump pump,
                     Flare flare,Still still,Chimney chimney,Relief relief,Converter converter,Integrity integrity,Trim trim) {
        this(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,
                pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,List.of(),null,null);
    }
    /** Every field but the contents (batch 2026-11-16-solute-reaction-system, WP9 P4). */
    public FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state,double massFlow,List<PipeTransfer> pipeHistory,Double devicePressureChange,
                     double intervalSeconds,List<PipeRoute> pipeRoutes,InlineFilter filter,PipeInfo pipeInfo,List<Outlet> outlets,Tank tank,Heat heat,Tower tower,Drive drive,Power power,Pump pump,
                     Flare flare,Still still,Chimney chimney,Relief relief,Converter converter,Integrity integrity,Trim trim,List<VesselNozzle> boundaryNozzles) {
        this(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,
                pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,null,null);
    }

    /** Every field but a boiler unit's (steam generation batch, WP8). */
    public FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state,double massFlow,List<PipeTransfer> pipeHistory,Double devicePressureChange,
                     double intervalSeconds,List<PipeRoute> pipeRoutes,InlineFilter filter,PipeInfo pipeInfo,List<Outlet> outlets,Tank tank,Heat heat,Tower tower,Drive drive,Power power,Pump pump,
                     Flare flare,Still still,Chimney chimney,Relief relief,Converter converter,Integrity integrity,Trim trim,List<VesselNozzle> boundaryNozzles,@org.jetbrains.annotations.Nullable Contents contents) {
        this(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,
                pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,null);
    }
    /** This view with {@code value} as its boiler unit's page (WP8; null: none). */
    public FluidView withBoiler(@org.jetbrains.annotations.Nullable Boiler value){return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,value,reactor,purifier);}
    /**
     * A boiler unit's page (steam generation batch, WP8; plan 3.3 "Page"), from its last cycle's reading
     * ({@code BoilerOperation.Reading}) and its facts; display data, no protocol number. Its heater by name ({@code SOLID},
     * {@code FUEL}, {@code ELECTRIC}, {@code PROCESS}, {@code COLUMN}: {@link FluidDeviceSpec.Heater}); its stored drum set and {@code P_high}, Pa absolute;
     * its stored blowdown target, kg/kg, and whether its burners or heater are on; its drum's height and the level it holds, m. From the last
     * cycle, null before the first: the drum's pressure, Pa, and temperature, K; the level, m over the drum's bottom; the
     * steam, feed and blowdown, kg/s; the firing, W (null for a kettle); the dissolved solids and the hardness its water
     * holds, kg/kg; the mid-wall metal temperature, K (null for a kettle). Always: the scale, kg, its load, kg/m², and its
     * resistance, m²K/W. The alarms raised at the last cycle by name, and what a controller holds ({@code held}, null for
     * nothing). The drum's contents at the last cycle ({@code inventory}, null before the first): the composition card's
     * inventory and the figure read them; the view publishes no island {@link State} for the drum. What a fitted safety valve
     * relieved over the last cycle, kg/s ({@code relieving}, batch 2026-12-09-boiler-revision D4; null with no valve or before
     * the first cycle).
     */
    public record Boiler(String heater,double set,double high,double tdsTarget,boolean on,double height,double levelSet,
                         Double pressure,Double temperature,Double level,Double steam,Double feed,Double blowdown,Double firing,Double tds,Double hardness,
                         Double metalTemperature,double scaleKg,double scaleLoad,double resistance,List<String> alarms,@org.jetbrains.annotations.Nullable BoilerHeld held,
                         @org.jetbrains.annotations.Nullable BoilerInventory inventory,@org.jetbrains.annotations.Nullable BoilerSupply supply,
                         @org.jetbrains.annotations.Nullable Double relieving) {
        /** Every field but the safety valve's reading. */
        public Boiler(String heater,double set,double high,double tdsTarget,boolean on,double height,double levelSet,
                      Double pressure,Double temperature,Double level,Double steam,Double feed,Double blowdown,Double firing,Double tds,Double hardness,
                      Double metalTemperature,double scaleKg,double scaleLoad,double resistance,List<String> alarms,@org.jetbrains.annotations.Nullable BoilerHeld held,
                      @org.jetbrains.annotations.Nullable BoilerInventory inventory,@org.jetbrains.annotations.Nullable BoilerSupply supply) {
            this(heater,set,high,tdsTarget,on,height,levelSet,pressure,temperature,level,steam,feed,blowdown,firing,tds,hardness,metalTemperature,scaleKg,scaleLoad,resistance,alarms,held,inventory,supply,null);
        }
        /** Every field but the heater's supply. */
        public Boiler(String heater,double set,double high,double tdsTarget,boolean on,double height,double levelSet,
                      Double pressure,Double temperature,Double level,Double steam,Double feed,Double blowdown,Double firing,Double tds,Double hardness,
                      Double metalTemperature,double scaleKg,double scaleLoad,double resistance,List<String> alarms,@org.jetbrains.annotations.Nullable BoilerHeld held,
                      @org.jetbrains.annotations.Nullable BoilerInventory inventory) {
            this(heater,set,high,tdsTarget,on,height,levelSet,pressure,temperature,level,steam,feed,blowdown,firing,tds,hardness,metalTemperature,scaleKg,scaleLoad,resistance,alarms,held,inventory,null);
        }
        /** Every field but the drum's contents. */
        public Boiler(String heater,double set,double high,double tdsTarget,boolean on,double height,double levelSet,
                      Double pressure,Double temperature,Double level,Double steam,Double feed,Double blowdown,Double firing,Double tds,Double hardness,
                      Double metalTemperature,double scaleKg,double scaleLoad,double resistance,List<String> alarms,@org.jetbrains.annotations.Nullable BoilerHeld held) {
            this(heater,set,high,tdsTarget,on,height,levelSet,pressure,temperature,level,steam,feed,blowdown,firing,tds,hardness,metalTemperature,scaleKg,scaleLoad,resistance,alarms,held,null,null);
        }
        public Boiler {
            Objects.requireNonNull(heater);alarms=List.copyOf(alarms);
            for(double v:new double[]{set,high,tdsTarget,height,levelSet,scaleKg,scaleLoad,resistance})if(!(v>=0)||!Double.isFinite(v))throw new IllegalArgumentException("Invalid boiler presentation");
            for(Double v:new Double[]{pressure,temperature,level,steam,feed,blowdown,firing,tds,hardness,metalTemperature,relieving})if(v!=null&&(!Double.isFinite(v)||v<0))throw new IllegalArgumentException("Invalid boiler reading");
        }
        /** Whether a controller holds any of its set points. */
        public boolean controlled(){return held!=null;}
        /**
         * The drum set in force at the last publication, Pa (WP10's trigger reads it in {@code FluidNetwork.deliver}): a
         * controller's plan where one holds it ({@code BoilerCut.drumSet}), else the stored set.
         */
        public double setInForce(){return held!=null&&held.pressure()!=null?held.pressure():set;}
        /** The steam the drum released over its last cycle, kg/s; null before the first (WP10's trigger). */
        public Double steamRate(){return steam;}
        /**
         * The drum's contents as a vessel inventory for the page, built on the client from {@code inventory}: its water at the
         * level's volume of {@code geometry}, its steam in the space above, at the drum's pressure and temperature; molar masses
         * {@code weights}, kg/mol. Null before the first cycle. Display only: never the view's {@link #state()}.
         */
        public @org.jetbrains.annotations.Nullable State drumState(com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,List<Double> weights) {
            if(inventory==null||level==null||pressure==null||temperature==null||inventory.liquid().length!=weights.size())return null;
            double capacity=geometry.capacity(),liquidVolume=Math.min(capacity,geometry.volumeAt(level)),mass=0;
            double[] liquid=inventory.liquid(),vapour=inventory.vapour();
            for(int i=0;i<liquid.length;i++)mass+=(liquid[i]+vapour[i])*weights.get(i);
            return new State(pressure,temperature,capacity,mass,new double[]{0,liquidVolume,capacity-liquidVolume},
                    new double[][]{new double[liquid.length],liquid,vapour},SolidInventory.EMPTY,capacity);
        }
    }
    /**
     * What a shell boiler's heater has to fire with (WP8, after WP4), display data: a solid heater's fuel slots (the item id
     * that burns next, "" for empty slots, the items in all three, their heat, J, and the heat left in the burning item, J); a fuel heater's fuel flow
     * at its last cycle's firing, kg/s (null before one), and its buffer's fill, the FUEL account over one minute of rated firing
     * ({@code buffer}, batch 2026-12-09-boiler-revision D9; null before a cycle); an electric heater's store, J (null where
     * the world has no stores). A solid heater's ash pit fill, its ash items' and remainder's mass over what its ash slots hold, 0
     * to 1 ({@code ash}, batch 2026-12-09-boiler-revision D5, the figure's pit; null for other heaters).
     */
    public record BoilerSupply(String fuel,int fuelCount,double fuelStock,double burning,Double fuelFlow,Double stored,Double buffer,Double ash) {
        public BoilerSupply {
            Objects.requireNonNull(fuel);
            if(fuelCount<0||!(fuelStock>=0)||!Double.isFinite(fuelStock)||!(burning>=0)||!Double.isFinite(burning))throw new IllegalArgumentException("Invalid boiler fuel");
            for(Double v:new Double[]{fuelFlow,stored,buffer})if(v!=null&&(!(v>=0)||!Double.isFinite(v)))throw new IllegalArgumentException("Invalid boiler supply");
            if(ash!=null&&!(ash>=0&&ash<=1))throw new IllegalArgumentException("Invalid boiler ash pit fill");
        }
        /** Every field but the ash pit's fill. */
        public BoilerSupply(String fuel,int fuelCount,double fuelStock,double burning,Double fuelFlow,Double stored,Double buffer){this(fuel,fuelCount,fuelStock,burning,fuelFlow,stored,buffer,null);}
        /** Every field but a fuel burner's buffer. */
        public BoilerSupply(String fuel,int fuelCount,double fuelEnergy,double burning,Double fuelFlow,Double stored){this(fuel,fuelCount,fuelEnergy,burning,fuelFlow,stored,null);}
    }
    /**
     * A boiler drum's contents at its last cycle (WP8), mol per component on the world list: the water its cycle's closure
     * puts in the liquid ({@code liquid}, every other component with it) and the steam above ({@code vapour}). Display data.
     */
    public record BoilerInventory(double[] liquid,double[] vapour) {
        public BoilerInventory {
            liquid=liquid.clone();vapour=vapour.clone();
            if(liquid.length!=vapour.length)throw new IllegalArgumentException("Boiler inventory phases on one list");
            for(double[] phase:new double[][]{liquid,vapour})for(double n:phase)if(!(n>=0)||!Double.isFinite(n))throw new IllegalArgumentException("Invalid boiler inventory");
        }
        @Override public double[] liquid(){return liquid.clone();}
        @Override public double[] vapour(){return vapour.clone();}
    }
    /**
     * What a data-network controller holds of a boiler's set points (WP8), each the value in force while a plan stands for
     * it, null where none does: the drum set, Pa; the blowdown target, kg/kg. Display data.
     */
    public record BoilerHeld(Double pressure,Double tds) {
        public BoilerHeld {
            for(Double v:new Double[]{pressure,tds})if(v!=null&&(!(v>=0)||!Double.isFinite(v)))throw new IllegalArgumentException("Invalid boiler hold");
        }
        /** Null where nothing is held. */
        public static @org.jetbrains.annotations.Nullable BoilerHeld of(Double pressure,Double tds){return pressure==null&&tds==null?null:new BoilerHeld(pressure,tds);}
    }
    /** Physical process contacts of a standalone source or sink, including the inlet of a flare or chimney. */
    public FluidView withBoundaryNozzles(List<VesselNozzle> nozzles) {
        return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,
                pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,nozzles,contents,boiler);
    }
    /** This view with {@code value} as what its stock holds: a vessel's or a generator's ({@link Contents}; null: none). */
    public FluidView withContents(@org.jetbrains.annotations.Nullable Contents value){return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,value,boiler,reactor,purifier);}
    /** Every field but a fluid converter's. */
    public FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state,double massFlow,List<PipeTransfer> pipeHistory,Double devicePressureChange,
                     double intervalSeconds,List<PipeRoute> pipeRoutes,InlineFilter filter,PipeInfo pipeInfo,List<Outlet> outlets,Tank tank,Heat heat,Tower tower,Drive drive,Power power,Pump pump,Flare flare,Still still,Chimney chimney,Relief relief) {
        this(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,null);
    }
    /** Every field but the wall's and the trim's (batch 2026-11-16-fouling-corrosion, WP4). */
    public FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state,double massFlow,List<PipeTransfer> pipeHistory,Double devicePressureChange,
                     double intervalSeconds,List<PipeRoute> pipeRoutes,InlineFilter filter,PipeInfo pipeInfo,List<Outlet> outlets,Tank tank,Heat heat,Tower tower,Drive drive,Power power,Pump pump,Flare flare,Still still,Chimney chimney,Relief relief,Converter converter) {
        this(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,null,null);
    }
    public FluidView withIntegrity(Integrity wall,Trim valve){return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,wall,valve,boundaryNozzles,contents,boiler,reactor,purifier);}
    /**
     * A constructed device's wall (batch 2026-11-16-fouling-corrosion, WP4), as its Integrity group shows it: the used
     * corrosion allowance, 0 to 1 (1 is through), the rate, mm per corrosion year, the governing mechanism by name (empty
     * for none), its life left in seconds of play (null while it does not thin) and its material of construction by name.
     */
    public record Integrity(double usedShare,double rate,String mechanism,Double lifePlaySeconds,String material) {}
    /** A control valve's trim (WP4): its health, 0 to 1, its life left in seconds of play (null while it does not wear) and
     * the {@link com.wormzjl.icheme.science.machine.Wear.Fault} name of what wears it most (batch 2026-11-28-engine-equipment-tweaks:
     * SOLIDS, CAVITATION or FLASHING; empty while it does not wear). */
    public record Trim(double health,Double lifePlaySeconds,String wear) {
        public Trim(double health,Double lifePlaySeconds){this(health,lifePlaySeconds,"");}
    }
    public FluidView withConverter(Converter value){return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,value,integrity,trim,boundaryNozzles,contents,boiler,reactor,purifier);}
    /**
     * A fluid converter (batch 2026-11-12-fluid-conversion, W5), as its page shows it, from its facts and the engine's state:
     * whether it is the closed variant; its next settings (those queued, else its facts: the mode by name, the rate and its
     * rated flow in L per process second, the deadband and the four thresholds as fill fractions, null for none) and
     * whether some wait for the engine; its status and direction by name, the booked rate (L/s, positive to IChemE) and its
     * alarms' words; the Forge tank (its fluid's id, empty for none, whole mB and its capacity, its fill); the process
     * vessel's fill, its condensed litres, and its gas (kmol, kg); the rule it last matched (empty for none) with each of its
     * ranges beside the value it reads; what a data-network controller holds (control system brief 17), while its plan
     * stands: the mode in force by name and the rate in force (L/s), null where no plan does. No process state is inferred
     * from it.
     */
    public record Converter(boolean closed,String mode,double rate,double rated,double deadband,List<Double> thresholds,boolean pending,
                            String status,String direction,double booked,List<String> alarms,
                            String fluid,long stored,long capacity,double forge,Double fill,double litres,double kmol,double kg,
                            String rule,boolean reverse,List<Range> ranges,String heldMode,Double heldRate) {
        /** The most ranges a page lists. */
        public static final int MAXIMUM_RANGES=24;
        /** Every field but a controller's hold. */
        public Converter(boolean closed,String mode,double rate,double rated,double deadband,List<Double> thresholds,boolean pending,
                         String status,String direction,double booked,List<String> alarms,
                         String fluid,long stored,long capacity,double forge,Double fill,double litres,double kmol,double kg,
                         String rule,boolean reverse,List<Range> ranges) {
            this(closed,mode,rate,rated,deadband,thresholds,pending,status,direction,booked,alarms,fluid,stored,capacity,forge,fill,litres,kmol,kg,rule,reverse,ranges,null,null);
        }
        public Converter {
            if(heldMode!=null&&heldMode.length()>16||heldRate!=null&&!(heldRate>=0&&Double.isFinite(heldRate)))throw new IllegalArgumentException("Invalid converter hold");
            Objects.requireNonNull(mode);Objects.requireNonNull(status);Objects.requireNonNull(direction);Objects.requireNonNull(fluid);Objects.requireNonNull(rule);
            thresholds=java.util.Collections.unmodifiableList(new ArrayList<>(thresholds));alarms=List.copyOf(alarms);ranges=List.copyOf(ranges);
            if(mode.length()>16||status.length()>32||direction.length()>16||fluid.length()>128||rule.length()>128||alarms.size()>8||ranges.size()>MAXIMUM_RANGES||thresholds.size()!=4
                    ||!(rate>=0)||!(rated>=0)||!(deadband>=0&&deadband<=1)||stored<0||capacity<0||stored>capacity||!(forge>=0&&forge<=1)||fill!=null&&!(fill>=0&&fill<=1)
                    ||!(litres>=0)||!(kmol>=0)||!(kg>=0)||!Double.isFinite(rate+rated+booked+litres+kmol+kg))
                throw new IllegalArgumentException("Invalid converter presentation");
            for(var v:thresholds)if(v!=null&&!(v>=0&&v<=1))throw new IllegalArgumentException("Invalid converter threshold");
            for(var a:alarms)if(a.length()>32)throw new IllegalArgumentException("Invalid converter alarm");
        }
    }
    /**
     * One row of a converter's rule: a compound's fraction ({@code MOLE} or {@code MASS} basis), the unnamed compounds'
     * ({@code OTHERS}), the {@code TEMPERATURE} (K) or the {@code PRESSURE} (Pa); its bounds (null for none) and the value it
     * reads (null while unknown). A forward rule's rows are what it gives: the bounds are its own value.
     */
    public record Range(String name,String kind,Double min,Double max,Double value) {
        public Range {
            Objects.requireNonNull(name);Objects.requireNonNull(kind);
            if(name.length()>64||kind.length()>16||min!=null&&!Double.isFinite(min)||max!=null&&!Double.isFinite(max)||value!=null&&!Double.isFinite(value))
                throw new IllegalArgumentException("Invalid converter range");
        }
        /** Whether the value lies outside the bounds. */
        public boolean outside(){return value!=null&&(min!=null&&value<min-1e-12||max!=null&&value>max+1e-12);}
    }

    /** Every field but a pressure safety valve's. */
    public FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state,double massFlow,List<PipeTransfer> pipeHistory,Double devicePressureChange,
                     double intervalSeconds,List<PipeRoute> pipeRoutes,InlineFilter filter,PipeInfo pipeInfo,List<Outlet> outlets,Tank tank,Heat heat,Tower tower,Drive drive,Power power,Pump pump,Flare flare,Still still,Chimney chimney) {
        this(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,null);
    }
    /**
     * A pressure safety valve's reading (batch 2026-11-11-gas-blanketing): what it relieved over the last interval, kg/s
     * (0 while it stays shut), and whether it relieves to the atmosphere ({@code open}) or into the pipes at its outlet.
     */
    public record Relief(double massFlow,boolean open) {
        public Relief{if(!Double.isFinite(massFlow))throw new IllegalArgumentException("Invalid relief reading");}
    }
    public FluidView withRelief(Relief value){return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,value,converter,integrity,trim,boundaryNozzles,contents,boiler,reactor,purifier);}
    /** Every field but a chimney's. */
    public FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state,double massFlow,List<PipeTransfer> pipeHistory,Double devicePressureChange,
                     double intervalSeconds,List<PipeRoute> pipeRoutes,InlineFilter filter,PipeInfo pipeInfo,List<Outlet> outlets,Tank tank,Heat heat,Tower tower,Drive drive,Power power,Pump pump,Flare flare,Still still) {
        this(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,null);
    }
    public FluidView withChimney(Chimney value){return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,value,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,reactor,purifier);}
    /**
     * A chimney (batch 2026-11-10-chimney): the mean mass flow it released (kg/s), the solids it carried (kg/s), the gas's
     * temperature (K), its exit velocity (m/s), the smoke's opacity (0 to 1), the draft of its stack (Pa), its exit diameter
     * (m) and its status by name ({@code Chimney.Status}). Null for a device that is no chimney.
     */
    public record Chimney(double massFlow,double solids,double temperature,double exitVelocity,double opacity,double draft,double diameter,String status) {
        public Chimney {
            Objects.requireNonNull(status);
            if(!(massFlow>=0)||!(solids>=0)||!(temperature>0)||!(exitVelocity>=0)||!(opacity>=0&&opacity<=1)||!(diameter>0)||!Double.isFinite(massFlow+solids+temperature+exitVelocity+draft+diameter)||status.length()>32)
                throw new IllegalArgumentException("Invalid chimney presentation");
        }
    }
    /**
     * A pump's readings (batch 2026-11-03-rotating-machinery W10d, owner decision D37), from its last committed suction read
     * and its health: NPSH available and NPSH required (NPSH3 at the accepted flow and speed; an in-line pump's at its D21
     * duty speed), m, and the suction's vapour volume share, 0 to 1, each null where the slice made no read; its health, 0
     * to 1; a constructed centrifugal pump's design for its curve, null for an in-line pump; its life, the play seconds until
     * it fails at its present wear (batch 2026-11-11-minecraft-time-delta, W5), null while it does not wear. Null for a device
     * that is no pump.
     */
    public record Pump(Double npshAvailable,Double npshRequired,Double gasShare,double health,Curve curve,Double lifePlaySeconds) {
        public Pump {
            if(npshAvailable!=null&&!Double.isFinite(npshAvailable)||npshRequired!=null&&!(npshRequired>=0&&Double.isFinite(npshRequired))
                    ||gasShare!=null&&!(gasShare>=0&&gasShare<=1)||!(health>=0&&health<=1)||lifePlaySeconds!=null&&!(lifePlaySeconds>=0&&Double.isFinite(lifePlaySeconds)))
                throw new IllegalArgumentException("Invalid pump presentation");
        }
        public Pump(Double npshAvailable,Double npshRequired,Double gasShare,double health,Curve curve){this(npshAvailable,npshRequired,gasShare,health,curve,null);}
    }
    /** A constructed centrifugal pump's design ({@code CentrifugalPump}): rated suction flow (m³/s), head (m), efficiency and speed (rpm). Static: its casing's duty. */
    public record Curve(double ratedFlow,double ratedHead,double efficiency,double ratedSpeed) {
        public Curve {
            if(!(ratedFlow>0)||!(ratedHead>0)||!(efficiency>0&&efficiency<=1)||!(ratedSpeed>0)||!Double.isFinite(ratedFlow+ratedHead+ratedSpeed))throw new IllegalArgumentException("Invalid pump curve presentation");
        }
    }
    /**
     * A cooling tower: its specification, its exchange's rates, and its basin water's treatment ({@code water}, WP8 after WP7;
     * null for none).
     */
    public record Tower(com.wormzjl.icheme.science.fluid.network.CoolingTower specification,com.wormzjl.icheme.science.fluid.network.TowerExchange.Rates rates,
                        @org.jetbrains.annotations.Nullable TowerWater water) {
        /** Every field but the water's treatment. */
        public Tower(com.wormzjl.icheme.science.fluid.network.CoolingTower specification,com.wormzjl.icheme.science.fluid.network.TowerExchange.Rates rates){this(specification,rates,null);}
    }
    /**
     * A cooling tower basin's water treatment (steam generation batch, WP8 after WP7; plan 3.8), display data: the stored
     * blowdown target, kg/kg (the default where 0 is saved); what a controller holds it at ({@code held}, null for none); from
     * the last cycle (null before one): the basin water's dissolved solids, kg/kg, and the makeup and blowdown in force, kg/s;
     * the alarms raised at the last cycle by name.
     */
    public record TowerWater(double target,Double held,Double tds,Double makeup,Double blowdown,List<String> alarms) {
        public TowerWater {
            alarms=List.copyOf(alarms);
            if(!(target>0)||!Double.isFinite(target))throw new IllegalArgumentException("Invalid tower target");
            for(Double v:new Double[]{held,tds,makeup,blowdown})if(v!=null&&(!(v>=0)||!Double.isFinite(v)))throw new IllegalArgumentException("Invalid tower water");
        }
        /** The target in force at the last publication, kg/kg: a controller's where one holds it, else the stored one. */
        public double targetInForce(){return held!=null?held:target;}
    }
    /**
     * A casing's driver (batch 2026-11-03-rotating-machinery, W7, option A's Drive group): the driver's kind by name
     * ({@code MOTOR}, {@code STEAM_TURBINE}, {@code CREATIVE_MOTOR}; empty: {@code NO DRIVER}), its rating (W) and a motor's
     * poles, its status word and speed (rpm), whether it runs at a fixed speed (a fixed motor: the flow follows the line), the
     * casing's speed share and the shaft power it takes (W). Null for a device that is not a casing.
     */
    public record Drive(String driver,double ratedPower,int poles,String status,double speed,boolean fixed,double share,double shaftPower,
                        @org.jetbrains.annotations.Nullable DriverControl control) {
        public Drive {
            Objects.requireNonNull(driver);Objects.requireNonNull(status);
            if(driver.length()>32||status.length()>256||!(ratedPower>=0)||!(speed>=0)||!(share>=0)||!Double.isFinite(ratedPower+speed+share+shaftPower)||poles<0)
                throw new IllegalArgumentException("Invalid drive presentation");
        }
        /** A casing's drive, or a device's own driver shown without its settings. */
        public Drive(String driver,double ratedPower,int poles,String status,double speed,boolean fixed,double share,double shaftPower){
            this(driver,ratedPower,poles,status,speed,fixed,share,shaftPower,null);
        }
    }
    /**
     * A driver's own settings as the device page its right-click opens shows and edits them (owner 2026-12-12: the switch,
     * the mode and the set point stand on that page; 2026-12-21: the steam turbine's too), display data: whether it is set to
     * run, its mode by name ({@code SPEED}, {@code DUTY}, {@code REGULATE_FLOW}, {@code REGULATE_PRESSURE}), its speed share
     * (0: its rated speed) and its duty (W, 0: none set), its rated speed (rpm); for a gas turbine or a combustion engine the
     * fuel's pressure at its inlet (Pa absolute; null: none read yet) and the supply full fuel needs (Pa absolute), both null
     * for a steam turbine. The unit's own settings, not a controller's order over them.
     */
    public record DriverControl(boolean running,String mode,double setPoint,double duty,double designSpeed,
                                @org.jetbrains.annotations.Nullable Double supply,@org.jetbrains.annotations.Nullable Double required) {
        public DriverControl {
            Objects.requireNonNull(mode);
            if(mode.length()>32||!(setPoint>=0)||!(duty>=0)||!(designSpeed>0)||!Double.isFinite(setPoint+duty+designSpeed)
                    ||supply!=null&&!Double.isFinite(supply)||required!=null&&!(required>0&&Double.isFinite(required))||supply!=null&&required==null)
                throw new IllegalArgumentException("Invalid driver presentation");
        }
        /** Whether it burns fuel: a gas turbine or a combustion engine, whose page reads its fuel supply. */
        public boolean fuelled(){return required!=null;}
    }
    /**
     * A fan unit's power (W5, reading A68; W7, reading A86): its electric draw (W) and FE per tick, its store's share full
     * (null for none), and its status word on the display ({@code NO POWER}, the notice {@code UNMETERED}, or empty). Null
     * for a device without fans.
     */
    /**
     * A fired heater's burners as its coils' pages show them (batch 2026-11-09-furnace-fuel-power): the fuel's mass flow
     * into the firebox (kg/s) and its lower heating value (J/kg), the heat fired and asked for (W), the combustion-air fans'
     * electric draw (W), and the alarms raised, by their status words. The receiver's absolute pressure is in Pa.
     * Zero marks a known empty receiver. Null marks an unavailable receiver reading.
     */
    public record Fuel(double massFlow,double heatingValue,double firedWatt,double askedWatt,double fanWatt,List<String> alarms,
                       Double bufferPressure) {
        public Fuel(double massFlow, double heatingValue, double firedWatt, double askedWatt, double fanWatt, List<String> alarms) {
            this(massFlow, heatingValue, firedWatt, askedWatt, fanWatt, alarms, null);
        }
        public Fuel {
            alarms=List.copyOf(alarms);
            if(!(massFlow>=0)||!(heatingValue>=0)||!(firedWatt>=0)||!(askedWatt>=0)||!(fanWatt>=0)||!Double.isFinite(massFlow+heatingValue+firedWatt+askedWatt+fanWatt)||alarms.size()>4)
                throw new IllegalArgumentException("Invalid fuel presentation");
            if(bufferPressure!=null&&!(bufferPressure>=0&&Double.isFinite(bufferPressure)))
                throw new IllegalArgumentException("Invalid fuel buffer pressure");
        }
    }
    public record Power(double draw,double perTick,Double store,String status) {
        public Power {
            Objects.requireNonNull(status);
            if(!(draw>=0)||!(perTick>=0)||!Double.isFinite(draw+perTick)||store!=null&&!(store>=0&&store<=1)||status.length()>32)throw new IllegalArgumentException("Invalid power presentation");
        }
    }
    /** Every field but a casing's drive and a fan unit's power. */
    public FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state,double massFlow,List<PipeTransfer> pipeHistory,Double devicePressureChange,
                     double intervalSeconds,List<PipeRoute> pipeRoutes,InlineFilter filter,PipeInfo pipeInfo,List<Outlet> outlets,Tank tank,Heat heat,Tower tower) {
        this(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,null,null,null,null,null);
    }
    public FluidView withDrive(Drive value){return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,value,power,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,reactor,purifier);}
    public FluidView withPower(Power value){return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,value,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,reactor,purifier);}
    public FluidView withTower(Tower value){return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,value,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,reactor,purifier);}
    public FluidView withPump(Pump value){return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,value,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,reactor,purifier);}
    public FluidView withStatus(String value){return new FluidView(identity,inputRevision,committedTick,onlineTick,value,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,reactor,purifier);}
    /** Every field but a flare's. */
    public FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state,double massFlow,List<PipeTransfer> pipeHistory,Double devicePressureChange,
                     double intervalSeconds,List<PipeRoute> pipeRoutes,InlineFilter filter,PipeInfo pipeInfo,List<Outlet> outlets,Tank tank,Heat heat,Tower tower,Drive drive,Power power,Pump pump) {
        this(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,null,null);
    }
    /** Every field but a batch still's. */
    public FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state,double massFlow,List<PipeTransfer> pipeHistory,Double devicePressureChange,
                     double intervalSeconds,List<PipeRoute> pipeRoutes,InlineFilter filter,PipeInfo pipeInfo,List<Outlet> outlets,Tank tank,Heat heat,Tower tower,Drive drive,Power power,Pump pump,Flare flare) {
        this(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,null);
    }
    public FluidView withStill(Still value){return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,flare,value,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,reactor,purifier);}
    /**
     * A batch still's pot (batch 2026-11-09-batch-distiller, W6), as its page shows it, from the engine's cached view
     * ({@code Stills.view}) and the still's facts: its heater by name ({@code SOLID}, {@code LIQUID}, {@code ELECTRIC}), its
     * column's stages (0 for none), whether it has its built-in condenser, its rating (heat into the pot at full firing, W);
     * the player's settings, the firing (0 to 1) and the reflux valve (its ratio, or closed); what a data-network controller
     * holds instead (null where the setting rules; {@code heldClosed} for a controller that closes the valve); the readings:
     * the pot's and the head's temperatures (K, null for none yet), the liquid level (m) and its share of the pot, the heat
     * into the pot (W), the distillate and vent flows (kg/s), the condenser's share, the reflux the column runs at (null for
     * no column, or total reflux); the status word and the alarms' words; a solid still's fuel slots: the id of the item that
     * burns next (empty for none), the items in all three, their heat (J), and the heat left in the burning item (J). No process state is inferred from it.
     */
    public record Still(String heater,int stages,boolean condenser,double rating,double firing,double reflux,boolean closed,
                        Double heldFiring,Double heldReflux,boolean heldClosed,
                        Double potTemperature,Double headTemperature,double level,double filled,double heat,double distillate,double vent,double condensed,Double effectiveReflux,
                        String status,List<String> alarms,String fuel,int fuelCount,double fuelStock,double burning) {
        public Still {
            Objects.requireNonNull(heater);Objects.requireNonNull(status);Objects.requireNonNull(fuel);alarms=List.copyOf(alarms);
            if(heater.length()>16||status.length()>32||fuel.length()>128||alarms.size()>8||stages<0||stages>16||fuelCount<0||fuelCount>ItemSlots.FUEL*net.minecraft.world.item.Item.ABSOLUTE_MAX_STACK_SIZE
                    ||!(rating>0)||!(firing>=0&&firing<=1)||!(reflux>=0)||!(level>=0)||!(filled>=0)||!(heat>=0)||!(distillate>=0)||!(vent>=0)||!(condensed>=0&&condensed<=1)||!(fuelStock>=0)||!(burning>=0)
                    ||!Double.isFinite(rating+reflux+level+filled+heat+distillate+vent+fuelStock+burning)
                    ||heldFiring!=null&&!(heldFiring>=0&&heldFiring<=1)||heldReflux!=null&&!(heldReflux>=0&&Double.isFinite(heldReflux))
                    ||potTemperature!=null&&!(potTemperature>0&&Double.isFinite(potTemperature))||headTemperature!=null&&!(headTemperature>0&&Double.isFinite(headTemperature))
                    ||effectiveReflux!=null&&!(effectiveReflux>=0&&Double.isFinite(effectiveReflux)))
                throw new IllegalArgumentException("Invalid still presentation");
            for(var a:alarms)if(a.length()>32)throw new IllegalArgumentException("Invalid still alarm");
        }
        /** Whether a data-network controller holds the firing or the reflux valve. */
        public boolean held(){return heldFiring!=null||heldReflux!=null||heldClosed;}
    }
    public FluidView withFlare(Flare value){return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,heat,tower,drive,power,pump,value,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,reactor,purifier);}
    /**
     * A flare stack (batch 2026-11-09-flare-stack): the mean mass flow it took (kg/s), the heat it released (W), the gas's
     * net heating value (J per standard m³) and stoichiometric flame temperature (K), the most it passes of that gas now
     * (kg/s), its rated heat release (W), its tip diameter (m) and its status by name ({@code Flares.Status}). Null for a
     * device that is no flare.
     */
    public record Flare(double massFlow,double heat,double heatingValue,double flameTemperature,double limit,double rated,double tip,String status) {
        public Flare {
            Objects.requireNonNull(status);
            if(!(massFlow>=0)||!(heat>=0)||!(heatingValue>=0)||!(flameTemperature>0)||!(limit>=0)||!(rated>0)||!(tip>0)||!Double.isFinite(massFlow+heat+heatingValue+flameTemperature+limit+rated+tip)||status.length()>32)
                throw new IllegalArgumentException("Invalid flare presentation");
        }
    }
    /** A one-block tank has six faces. A built vessel can have more registered nozzle cells. */
    public static final int MAXIMUM_OUTLETS=PhysicalFluidTopology.MAXIMUM_PORTS;
    private static final int MAXIMUM_BOUNDARY_NOZZLES = 6;
    /** Source-side convenience for devices without pipe inspection, not a wire-format fallback. */
    public FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state,double massFlow,List<PipeTransfer> pipeHistory,Double devicePressureChange,double intervalSeconds,List<PipeRoute> pipeRoutes,InlineFilter filter){
        this(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,null,List.of(),null,null,null,null,null,null,null,null);
    }
    public FluidView withPipeInfo(PipeInfo info){
        return withPipeInfo(info,intervalSeconds);
    }
    public FluidView withPipeInfo(PipeInfo info,double seconds){
        return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,seconds,pipeRoutes,filter,info,outlets,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,reactor,purifier);
    }
    public FluidView withOutlets(List<Outlet> list){
        return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,list,tank,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,reactor,purifier);
    }
    public FluidView withTank(Tank value){
        return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,value,heat,tower,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,reactor,purifier);
    }
    /**
     * A vessel's own geometry and what it gave the atmosphere over the last completed interval (batch
     * 2026-10-21-floating-roof-tanks, {@code fluid-11}): the height its level head stands over (its fill height, for an
     * open tank), whether it is open under a floating roof, and its vent and spill (kg/s, from its VENT and SPILL boundary
     * transfers). fluid-14 adds capacity and top/bottom absolute pressure. Both pressures are null only while empty;
     * capacity/geometry are still known. Null Tank for a node that is not a vessel. {@code carried} (batch
     * 2026-11-17-three-phase-separator) is what the vessel's outlets carried beside their own phase over the last slice,
     * null where no carry-over law acts on it. What its stock holds is the view's {@code contents}
     * (WP9 P4).
     */
    public record Tank(double levelHeight,boolean open,double ventKgPerSecond,double spillKgPerSecond,
                       double capacity,Double topPressure,Double bottomPressure,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,
                       @org.jetbrains.annotations.Nullable CarryOver carried,List<VesselNozzle> nozzles,@org.jetbrains.annotations.Nullable Desalter desalter,@org.jetbrains.annotations.Nullable DesalterHeld held) {
        /** Every field but what a controller holds of a desalter (control system brief 17). */
        public Tank(double levelHeight,boolean open,double ventKgPerSecond,double spillKgPerSecond,double capacity,Double topPressure,Double bottomPressure,
                    com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,CarryOver carried,List<VesselNozzle> nozzles,Desalter desalter) {
            this(levelHeight,open,ventKgPerSecond,spillKgPerSecond,capacity,topPressure,bottomPressure,geometry,carried,nozzles,desalter,null);
        }
        public Tank(double levelHeight,boolean open,double ventKgPerSecond,double spillKgPerSecond,double capacity,Double topPressure,Double bottomPressure,
                    com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,CarryOver carried) {
            this(levelHeight,open,ventKgPerSecond,spillKgPerSecond,capacity,topPressure,bottomPressure,geometry,carried,List.of(),null);
        }
        public Tank(double levelHeight,boolean open,double ventKgPerSecond,double spillKgPerSecond,double capacity,Double topPressure,Double bottomPressure,
                    com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,CarryOver carried,List<VesselNozzle> nozzles) {
            this(levelHeight,open,ventKgPerSecond,spillKgPerSecond,capacity,topPressure,bottomPressure,geometry,carried,nozzles,null);
        }
        public Tank(double levelHeight,boolean open,double ventKgPerSecond,double spillKgPerSecond,double capacity,Double topPressure,Double bottomPressure,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry){this(levelHeight,open,ventKgPerSecond,spillKgPerSecond,capacity,topPressure,bottomPressure,geometry,null);}
        /** This vessel with desalter readings {@code value} (WP6 P4). */
        public Tank withDesalter(@org.jetbrains.annotations.Nullable Desalter value){return new Tank(levelHeight,open,ventKgPerSecond,spillKgPerSecond,capacity,topPressure,bottomPressure,geometry,carried,nozzles,value,held);}
        /** This vessel with {@code value} as what a data-network controller holds of its desalter (brief 17; null: nothing). */
        public Tank withHeld(@org.jetbrains.annotations.Nullable DesalterHeld value){return new Tank(levelHeight,open,ventKgPerSecond,spillKgPerSecond,capacity,topPressure,bottomPressure,geometry,carried,nozzles,desalter,value);}
        public Tank(double levelHeight,boolean open,double ventKgPerSecond,double spillKgPerSecond,double capacity,Double topPressure,Double bottomPressure){this(levelHeight,open,ventKgPerSecond,spillKgPerSecond,capacity,topPressure,bottomPressure,com.wormzjl.icheme.science.fluid.network.VesselGeometry.prism(capacity,levelHeight));}
        public Tank {
            nozzles=List.copyOf(nozzles);
            if(nozzles.size()>MAXIMUM_OUTLETS||nozzles.stream().map(n->new PhysicalFluidTopology.Contact(n.cell(),n.face())).distinct().count()!=nozzles.size())
                throw new IllegalArgumentException("Invalid vessel nozzle list");
            java.util.Objects.requireNonNull(geometry,"Invalid tank presentation: missing geometry");if(Math.abs(geometry.capacity()-capacity)>capacity*1e-8||Math.abs(geometry.height()-levelHeight)>levelHeight*1e-8)throw new IllegalArgumentException("Invalid tank presentation: geometry mismatch");
            if(!(levelHeight>0)||!Double.isFinite(levelHeight)||!(ventKgPerSecond>=0)||!Double.isFinite(ventKgPerSecond)||!(spillKgPerSecond>=0)||!Double.isFinite(spillKgPerSecond)||!(capacity>0)||!Double.isFinite(capacity))
                throw new IllegalArgumentException("Invalid tank presentation");
            if((topPressure==null)!=(bottomPressure==null)||topPressure!=null&&(!Double.isFinite(topPressure)||!(topPressure>0)||!Double.isFinite(bottomPressure)||bottomPressure<topPressure))
                throw new IllegalArgumentException("Invalid tank pressures");
        }
        Tank withNozzles(List<VesselNozzle> readings) {
            return new Tank(levelHeight,open,ventKgPerSecond,spillKgPerSecond,capacity,topPressure,bottomPressure,geometry,carried,readings,desalter,held);
        }
        /** The liquid's height over the bottom, m: its condensed volume (both liquids and the solids) over the footprint
         * {@code capacity / levelHeight}. */
        public double level(State state){return level(state,Double.NaN);}
        /** The level of {@code state} whose one dense fluid has liquid-like weight {@code dense} (NaN for none): the height of
         * {@link DenseReadings#levelVolume}, which the server's level readers pass ({@code FluidWorldAuthority.denseWeight}). An
         * open vessel stands at the air's pressure and never holds a dense fluid: its display and roof read {@link #level(State)}. */
        public double level(State state,double dense){return state==null?0:geometry.heightAt(DenseReadings.levelVolume(state,dense));}
    }
    /**
     * A registered process nozzle identified by its world cell and outward face. Connected means a line is fitted.
     * Sampled means an accepted interval covers the nozzle. A sampled nozzle with neither stream is idle.
     * Each reported stream gives a positive rate in its named direction, including on a relief vent to atmosphere.
     */
    public record VesselNozzle(PhysicalFluidTopology.Position cell,PhysicalFluidTopology.Direction face,boolean connected,boolean sampled,
                               @org.jetbrains.annotations.Nullable Port entering,@org.jetbrains.annotations.Nullable Port leaving) {
        public VesselNozzle {
            Objects.requireNonNull(cell);
            Objects.requireNonNull(face);
            if(!sampled&&(entering!=null||leaving!=null)||entering!=null&&entering.massFlow()<=0||leaving!=null&&leaving.massFlow()<=0)
                throw new IllegalArgumentException("Invalid vessel nozzle sample");
        }
    }

    /**
     * What a vessel's outlets carried beside their own phase over the last slice ({@code Separation.Carried}): water per
     * oil and oil per water (m³/m³), and the liquid share of the gas outlet's volume. Null where that law does not act on
     * the vessel; at least one acts.
     */
    /**
     * A desalter's readings (batch 2026-11-16-solute-reaction-system, WP6 P4; the owner's pick A): whether its field's store
     * is powered, and over the last slice the wash water's share of
     * the oil that entered by mass (kg/kg, above 1 where more water than oil came), the salt that entered and left with the oil (mg of sodium chloride per kg of oil) and the share removed, each null where
     * not known (no salt law yet, or nothing entered). Display data: no protocol number.
     */
    public record Desalter(boolean powered,Double wash,Double saltIn,Double saltOut,Double removed) {
        public Desalter {
            if(wash!=null&&!(wash>=0&&Double.isFinite(wash))||!share(removed)||saltIn!=null&&!(saltIn>=0&&Double.isFinite(saltIn))||saltOut!=null&&!(saltOut>=0&&Double.isFinite(saltOut)))
                throw new IllegalArgumentException("Invalid desalter presentation");
        }
        private static boolean share(Double value){return value==null||value>=0&&value<=1;}
    }
    /**
     * What a data-network controller holds of a desalter's set points (control system brief 17), each the value in force
     * while a plan stands for it, null where none does: the pressure control's set, Pa; the interface's height, m; the
     * crude feed, kg/s; the wash ratio, kg/kg. Display data.
     */
    public record DesalterHeld(Double pressure,Double interfaceHeight,Double feedRate,Double washRatio) {
        public DesalterHeld {
            if(!held(pressure)||!held(interfaceHeight)||!held(feedRate)||!held(washRatio))throw new IllegalArgumentException("Invalid desalter hold");
        }
        /** Null where nothing is held. */
        public static @org.jetbrains.annotations.Nullable DesalterHeld of(Double pressure,Double interfaceHeight,Double feedRate,Double washRatio) {
            return pressure==null&&interfaceHeight==null&&feedRate==null&&washRatio==null?null:new DesalterHeld(pressure,interfaceHeight,feedRate,washRatio);
        }
        private static boolean held(Double value){return value==null||value>=0&&Double.isFinite(value);}
    }
    public record CarryOver(Double waterInOil,Double oilInWater,Double liquidInGas) {
        public CarryOver {
            if(waterInOil==null&&oilInWater==null&&liquidInGas==null||!share(waterInOil)||!share(oilInWater)||!share(liquidInGas))
                throw new IllegalArgumentException("Invalid carry-over presentation");
        }
        private static boolean share(Double value){return value==null||value>=0&&value<=1;}
    }
    /**
     * What a vessel or a generator holds (batch 2026-11-16-solute-reaction-system, WP9 P1; a generator's, P4), as {@code StockContents.Reading} gives it from the
     * committed stock at the island's bucket: sulfur, asphaltenes, resins and {@code cracked}, wt% of the oil; nickel, vanadium,
     * hydrolysable chloride (as Cl) and coke fines, mg/kg of oil; the acid number, mg KOH/g; salt, mg of sodium chloride per kg
     * of oil; {@code ph}, the free water's pH on the law's acid side (the wall's pH); the free water's salt (as sodium
     * chloride), hydrogen chloride, ammonia and caustic, mg per kg of the free water. Each is null where it has no value: Gson
     * leaves a null field out, so no NaN reaches the wire, and a field missing on the wire reads null. {@code stated} is false where the stock had no tags and its default contents were read. {@code carriers}: each
     * carrier's own tags (the composition rows' hover and the copy), in the stock's component order; empty where none was read
     * (a missing field on the wire reads empty). Then the free water's hardness (as calcium carbonate), its neutral dissolved salts
     * (as sodium chloride) and its total dissolved solids, mg per kg of the free water, and its conductivity, µS/cm (batch
     * 2026-12-04-steam-generation, WP1; display only, appended, null for none). Last the oil's bound nitrogen, wt% of the oil,
     * and its hydrogen atoms per carbon atom (batch 2026-12-25-reactor-readings; display only, appended, null for none). Display data only.
     */
    public record Contents(Double sulfur,Double nickel,Double vanadium,Double asphaltenes,Double resins,Double cracked,Double hydrolysableChloride,
                           Double cokeFines,Double acidNumber,Double salt,Double ph,Double waterSalt,Double waterAcid,Double waterBase,Double waterCaustic,
                           boolean stated,List<Carrier> carriers,Double waterHardness,Double waterDissolvedSalts,Double waterTds,Double waterConductivity,Double nitrogen,Double hydrogenCarbon) {
        /** At most this many carriers, each with at most {@link #MAX_TAGS} tags: a stock's components and the model's tags. */
        public static final int MAX_CARRIERS=512,MAX_TAGS=64;
        public Contents {
            for(var v:new Double[]{sulfur,nickel,vanadium,asphaltenes,resins,cracked,hydrolysableChloride,cokeFines,acidNumber,salt,ph,waterSalt,waterAcid,waterBase,waterCaustic,
                    waterHardness,waterDissolvedSalts,waterTds,waterConductivity,nitrogen,hydrogenCarbon})
                if(v!=null&&!Double.isFinite(v))throw new IllegalArgumentException("Invalid contents presentation");
            carriers=carriers==null?List.of():List.copyOf(carriers);
            if(carriers.size()>MAX_CARRIERS)throw new IllegalArgumentException("Too many contents carriers");
        }
        public Contents(Double sulfur,Double nickel,Double vanadium,Double asphaltenes,Double resins,Double cracked,Double hydrolysableChloride,
                        Double cokeFines,Double acidNumber,Double salt,Double ph,Double waterSalt,Double waterAcid,Double waterBase,Double waterCaustic,boolean stated) {
            this(sulfur,nickel,vanadium,asphaltenes,resins,cracked,hydrolysableChloride,cokeFines,acidNumber,salt,ph,waterSalt,waterAcid,waterBase,waterCaustic,stated,List.of());
        }
        /** Contents without the water's hardness, dissolved salts, total dissolved solids and conductivity (before WP1), and the oil's nitrogen and H/C ratio. */
        public Contents(Double sulfur,Double nickel,Double vanadium,Double asphaltenes,Double resins,Double cracked,Double hydrolysableChloride,
                        Double cokeFines,Double acidNumber,Double salt,Double ph,Double waterSalt,Double waterAcid,Double waterBase,Double waterCaustic,boolean stated,List<Carrier> carriers) {
            this(sulfur,nickel,vanadium,asphaltenes,resins,cracked,hydrolysableChloride,cokeFines,acidNumber,salt,ph,waterSalt,waterAcid,waterBase,waterCaustic,stated,carriers,null,null,null,null,null,null);
        }
        /** These contents with {@code value} as their carriers. */
        public Contents withCarriers(List<Carrier> value){return new Contents(sulfur,nickel,vanadium,asphaltenes,resins,cracked,hydrolysableChloride,cokeFines,acidNumber,salt,ph,waterSalt,waterAcid,waterBase,waterCaustic,stated,value,
                waterHardness,waterDissolvedSalts,waterTds,waterConductivity,nitrogen,hydrogenCarbon);}
        /** {@code component}'s own tags, or null where it carries none. */
        public @org.jetbrains.annotations.Nullable Carrier carrier(String component){for(var c:carriers)if(c.component().equals(component))return c;return null;}
        /** The view of {@code r}: each NaN becomes null; null for none. */
        public static Contents of(@org.jetbrains.annotations.Nullable com.wormzjl.icheme.science.solute.StockContents.Reading r) {
            if(r==null)return null;
            return new Contents(value(r.sulfur()),value(r.nickel()),value(r.vanadium()),value(r.asphaltenes()),value(r.resins()),value(r.cracked()),
                    value(r.hydrolysableChloride()),value(r.cokeFines()),value(r.acidNumber()),value(r.salt()),value(r.ph()),
                    value(r.waterSalt()),value(r.waterAcid()),value(r.waterBase()),value(r.waterCaustic()),r.stated(),List.of(),
                    value(r.waterHardness()),value(r.waterDissolvedSalts()),value(r.waterTds()),value(r.waterConductivity()),value(r.nitrogen()),value(r.hydrogenCarbon()));
        }
        /**
         * The carriers of {@code carried} on {@code axis}: each carrier's component id from {@code components} (the stock's
         * order) and its tags by id, kg per kg of the carrier.
         */
        public static List<Carrier> carriers(com.wormzjl.icheme.science.solute.StockContents.Axis axis,List<com.wormzjl.icheme.science.solute.StockContents.Carried> carried,List<String> components) {
            var model=axis.tags();var out=new java.util.ArrayList<Carrier>();
            for(var c:carried) {
                if(c.carrier()>=components.size())continue;
                var tags=new java.util.ArrayList<Tag>();
                for(int t=0;t<model.tagCount();t++)if(c.at(t)>0)tags.add(new Tag(model.tags().get(t).id(),c.at(t)));
                if(!tags.isEmpty()&&out.size()<MAX_CARRIERS)out.add(new Carrier(components.get(c.carrier()),tags.size()>MAX_TAGS?tags.subList(0,MAX_TAGS):tags,c.carrier()==model.water()));
            }
            return List.copyOf(out);
        }
        private static Double value(double v){return Double.isFinite(v)?v:null;}
        /** One carrier's own tags: its component id; per tag, kg of tag per kg of the carrier; whether it is the water. */
        public record Carrier(String component,List<Tag> tags,boolean water) {
            public Carrier {
                Objects.requireNonNull(component,"Contents carrier without its component");
                tags=tags==null?List.of():List.copyOf(tags);
                if(tags.size()>MAX_TAGS)throw new IllegalArgumentException("Too many tags on a contents carrier");
            }
            public Carrier(String component,List<Tag> tags){this(component,tags,false);}
            /** Tag {@code id}'s kg per kg of the carrier; 0 where it carries none. */
            public double kgPerKg(String id){for(var t:tags)if(t.id().equals(id))return t.kgPerKg();return 0;}
        }
        /** One tag on a carrier: its id and kg of it per kg of the carrier (positive and finite). */
        public record Tag(String id,double kgPerKg) {
            public Tag {
                Objects.requireNonNull(id,"Contents tag without its id");
                if(!(kgPerKg>0)||!Double.isFinite(kgPerKg))throw new IllegalArgumentException("Invalid contents tag");
            }
        }
    }
    /**
     * One connection of a tank, as its page lists it (plan 4.3 under decision D11): the port the connection's end at the
     * tank compiled to ({@code VAPOR} top, {@code BULK} side, {@code LIQUID} bottom), the net flow out of the tank through
     * it over the last completed interval (kg/s and mol/s; negative is inflow), the phase that led what it drew ({@link
     * #NONE} when it drew nothing, else the phase index of {@link PipeTransfer.Stream}: 0 hydrocarbon liquid, 1 free
     * water, 2 vapour), and, at a bottom port, the level head of the committed state (Pa; 0 elsewhere). {@code face} is
     * the face of the tank the connection leaves by, as the compile that made the graph recorded it (the page names each
     * row with it, so two side connections can be told apart); required on the wire since fluid-8. A one-block tank's
     * port is its face's (top VAPOR, bottom LIQUID, sides BULK); a vessel's nozzle states its own class whichever way it
     * faces (a drum's, a floating-roof tank's bottom LIQUID and top OVERFLOW nozzles on its front, a sphere's bottom
     * outlet routed to its front).
     */
    public record Outlet(long pipeId,PhysicalFluidTopology.Direction face,com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort port,double massFlow,double moleFlow,int drawn,double head) {
        public static final int NONE=-1;
        public Outlet {
            Objects.requireNonNull(face,"Tank outlet without its face");Objects.requireNonNull(port);
            if(!Double.isFinite(massFlow)||!Double.isFinite(moleFlow)||drawn<NONE||drawn>2||!Double.isFinite(head)||head<0)throw new IllegalArgumentException("Invalid tank outlet");
        }
    }
    /**
     * Nonnegative interval transport; a junction counts outgoing material once. A void aggregates incoming rates from
     * independent islands as one second of transport (intervalSeconds = 1), never its dummy boundary inventory. {@code contents}
     * is all the fluid that passed either way (composition, phases); {@code netMassKg} and {@code netMoles} are what a flow meter
     * reads over the interval (D11, {@link PipeTransfer#netMassKg}): equal to the contents' where nothing ran backward.
     */
    public record PipeInfo(PipeTransfer.Stream contents,List<PipeConnection> connections,boolean junction,boolean changedDirection,Reading reading,
                           double netMassKg,double netMoles,@org.jetbrains.annotations.Nullable Check check){
        /** A pipe without a check valve. */
        public PipeInfo(PipeTransfer.Stream contents,List<PipeConnection> connections,boolean junction,boolean changedDirection,Reading reading,double netMassKg,double netMoles){
            this(contents,connections,junction,changedDirection,reading,netMassKg,netMoles,null);
        }
        public PipeInfo(PipeTransfer.Stream contents,List<PipeConnection> connections,boolean junction,boolean changedDirection){this(contents,connections,junction,changedDirection,null);}
        /** Transport in one direction only: the net is all of {@code contents}. */
        public PipeInfo(PipeTransfer.Stream contents,List<PipeConnection> connections,boolean junction,boolean changedDirection,Reading reading){
            this(contents,connections,junction,changedDirection,reading,contents.massKg(),Arrays.stream(contents.componentMoles()).sum());
        }
        public PipeInfo {
            Objects.requireNonNull(contents);connections=List.copyOf(connections);
            if(connections.size()>12||connections.stream().map(PipeConnection::pipeId).distinct().count()!=connections.size())
                throw new IllegalArgumentException("Invalid pipe inspection connections");
            if(!Double.isFinite(netMassKg)||netMassKg<0||!Double.isFinite(netMoles)||netMoles<0)throw new IllegalArgumentException("Invalid pipe net transport");
        }
        public static PipeInfo empty(int components){return new PipeInfo(new PipeTransfer.Stream(0,new double[3][components],new double[3]),List.of(),false,false);}
        public PipeInfo withReading(Reading value){return new PipeInfo(contents,connections,junction,changedDirection,value,netMassKg,netMoles,check);}
        /** This pipe with its check valve's reading. */
        public PipeInfo withCheck(@org.jetbrains.annotations.Nullable Check value){return new PipeInfo(contents,connections,junction,changedDirection,reading,netMassKg,netMoles,value);}
        public PipeInfo withConnections(List<PipeConnection> value){return new PipeInfo(contents,value,junction,changedDirection,reading,netMassKg,netMoles,check);}
    }
    /** A pipe's check valve (batch 2026-12-25-amine-absorption), display data: its unit boundary mark; and for one that parts its line what it holds, kg, whether it passes and whether its flow has settled. */
    public record Check(PhysicalFluidTopology.UnitBoundary boundary,double kilograms,boolean passes,boolean settled) {
        public Check {Objects.requireNonNull(boundary);if(!Double.isFinite(kilograms)||kilograms<0)throw new IllegalArgumentException("Invalid check valve reading");}
    }
    /**
     * A hydraulic observation. A pipe carries its line-gauge temperature and pressure at the block. A mover carries the
     * accepted pressure at the start of its discharge run and the interval's carried-stream temperature. Only the
     * pressure is a discharge reading. An accepted observation can report a static pressure at zero flow.
     */
    public record Reading(double temperature,double pressure,boolean flowing) {
        public Reading {if(!(temperature>0)||!Double.isFinite(temperature)||!Double.isFinite(pressure))throw new IllegalArgumentException("Invalid line reading");}
        public Reading still(){return new Reading(temperature,pressure,false);}
    }
    /** Speed is the previous-five-online-seconds bulk speed at this block's bore; gradient is endpoint pressure difference / path length. */
    public record PipeConnection(long pipeId,double massRateKgPerSecond,double velocityMetresPerSecond,double pressureDropPascalPerMetre,boolean reverse){
        public PipeConnection {
            for(double value:new double[]{massRateKgPerSecond,velocityMetresPerSecond,pressureDropPascalPerMetre})
                if(!Double.isFinite(value)||value<0)throw new IllegalArgumentException("Invalid pipe inspection metric");
        }
    }
    public record PipeRoute(long pipeId,String first,String second) {}
    /**
     * A unit's heat side over the last completed interval (batch 2026-10-27-heat-exchanger-design): which unit and side it
     * is, whether it has a partner side (whose screen it opens), the temperature at its outlet nozzle's junction (K), the
     * heat its stream took up (W, negative where it was cooled, from the interval's {@code HEAT} boundaries), and an air
     * cooler's fans: their share of full speed as they turn (its controller's where it has one) and their power (W), null for
     * a side without fans; an exchanger side's bypass share as it stands (W4), null for another side; a fired heater's coil:
     * its burners' share of full firing, the set point (K) and the coil's most heat (W) with the burners as they are, null for
     * a side without burners.
     *
     * <p>fluid-16 (the heat GUI, HEAT_GUI_PLAN.md section 1): the {@code actuator} the side's control moves, as a key the
     * screen names ({@link #ACTUATORS}), and its {@code effort}, 0 to 1 (the bypassed share, the fans' speed, the burners'
     * share of the coil's duty), or null; the controller's planned {@code limit} by its name; every inlet and outlet of the
     * unit, both sides ({@link Port}); and an exchanger's control lines ({@link Lines}), null for a unit without them.</p>
     *
     * <p>Batch 2026-11-16-fouling-corrosion: the side's fouling deposit {@code fouling} (m²K/W, WP5), and the unit's overall
     * conductance as its last plan read it (decision D16): {@code ua}, W/K, both sides' films and deposits in series over the
     * whole surface, and {@code uaClean}, W/K, the same without the deposits; each null where none is known (a fired coil, a
     * side against a column, a side whose partner is not read or stopped, a step with no flow, a load before the first plan).</p>
     */
    public record Heat(String unit,String side,boolean paired,double outletTemperature,double heatWatt,Double fans,Double fanPowerWatt,
                       Double burners,Double setPoint,Double maximumWatt,Double bypass,
                       String actuator,Double effort,String limit,List<Port> ports,Lines lines,Fuel fuel,Double fouling,Double ua,Double uaClean,Coil partnerCoil,Exchanger exchanger,Double stackTemperature) {
        public Heat(String unit,String side,boolean paired,double outletTemperature,double heatWatt,Double fans,Double fanPowerWatt,
                    Double burners,Double setPoint,Double maximumWatt,Double bypass,String actuator,Double effort,String limit,
                    List<Port> ports,Lines lines,Fuel fuel,Double fouling,Double ua,Double uaClean,Coil partnerCoil,Exchanger exchanger) {
            this(unit,side,paired,outletTemperature,heatWatt,fans,fanPowerWatt,burners,setPoint,maximumWatt,bypass,
                    actuator,effort,limit,ports,lines,fuel,fouling,ua,uaClean,partnerCoil,exchanger,null);
        }

        public Heat(String unit,String side,boolean paired,double outletTemperature,double heatWatt,Double fans,Double fanPowerWatt,
                    Double burners,Double setPoint,Double maximumWatt,Double bypass,String actuator,Double effort,String limit,
                    List<Port> ports,Lines lines,Fuel fuel,Double fouling,Double ua,Double uaClean,Coil partnerCoil) {
            this(unit,side,paired,outletTemperature,heatWatt,fans,fanPowerWatt,burners,setPoint,maximumWatt,bypass,
                    actuator,effort,limit,ports,lines,fuel,fouling,ua,uaClean,partnerCoil,null);
        }
        /** A side without its deposit's readings. */
        public Heat(String unit,String side,boolean paired,double outletTemperature,double heatWatt,Double fans,Double fanPowerWatt,Double burners,Double setPoint,Double maximumWatt,Double bypass,
                    String actuator,Double effort,String limit,List<Port> ports,Lines lines,Fuel fuel) {
            this(unit,side,paired,outletTemperature,heatWatt,fans,fanPowerWatt,burners,setPoint,maximumWatt,bypass,actuator,effort,limit,ports,lines,fuel,null,null,null,null);
        }
        public Heat(String unit,String side,boolean paired,double outletTemperature,double heatWatt,Double fans,Double fanPowerWatt,Double burners,Double setPoint,Double maximumWatt,Double bypass,
                    String actuator,Double effort,String limit,List<Port> ports,Lines lines) {
            this(unit,side,paired,outletTemperature,heatWatt,fans,fanPowerWatt,burners,setPoint,maximumWatt,bypass,actuator,effort,limit,ports,lines,null);
        }
        /**
         * The actuators the screen names: an internal bypass, the real bypass valve, a ratio's feed valve, fans, burners, none;
         * on a side a column serves the feed valve the column sets ({@code column_valve}), or {@code column} while its flow
         * station is not complete.
         */
        public static final Set<String> ACTUATORS=Set.of("none","bypass","bypass_valve","feed_valve","fans","louvers","burners","column_valve","column");
        /** An exchanger's four nozzles, a kettle's five; a little room for another unit's. */
        public static final int MAXIMUM_PORTS=8;
        public Heat(String unit,String side,boolean paired,double outletTemperature,double heatWatt,Double fans,Double fanPowerWatt,Double burners,Double setPoint,Double maximumWatt,Double bypass) {
            this(unit,side,paired,outletTemperature,heatWatt,fans,fanPowerWatt,burners,setPoint,maximumWatt,bypass,"none",null,"NONE",List.of(),null);
        }
        public Heat {
            Objects.requireNonNull(unit);Objects.requireNonNull(side);
            actuator=actuator==null?"none":actuator;limit=limit==null?"NONE":limit;ports=ports==null?List.of():List.copyOf(ports);
            if((!(outletTemperature>0)&&!(("EXCHANGER".equals(unit)||"PRIME_MOVER".equals(unit))&&outletTemperature==0))||!Double.isFinite(outletTemperature)||!Double.isFinite(heatWatt)||(fans==null)!=(fanPowerWatt==null)
                    ||fans!=null&&!(fans>=0&&fans<=1&&fanPowerWatt>=0&&Double.isFinite(fanPowerWatt))||bypass!=null&&!(bypass>=0&&bypass<=1)
                    ||(burners==null)!=(setPoint==null)||burners!=null&&!(burners>=0&&burners<=1&&setPoint>0&&Double.isFinite(setPoint))
                    ||maximumWatt!=null&&!(maximumWatt>=0&&Double.isFinite(maximumWatt)))throw new IllegalArgumentException("Invalid heat side presentation");
            if(stackTemperature!=null&&(!(stackTemperature>0)||!Double.isFinite(stackTemperature)))throw new IllegalArgumentException("Invalid recovery stack temperature");
            if(!ACTUATORS.contains(actuator)||effort!=null&&!(effort>=0&&effort<=1)||limit.length()>32||ports.size()>MAXIMUM_PORTS
                    ||ports.stream().map(Port::role).distinct().count()!=ports.size())throw new IllegalArgumentException("Invalid heat side control presentation");
            if(fouling!=null&&!(fouling>=0&&Double.isFinite(fouling))||ua!=null&&!(ua>0&&Double.isFinite(ua))||uaClean!=null&&!(uaClean>0&&Double.isFinite(uaClean)))throw new IllegalArgumentException("Invalid heat side deposit presentation");
        }
        /** This side with its control's actuator and effort, its limit, the unit's ports and lines. */
        public Heat with(String actuator,Double effort,String limit,List<Port> ports,Lines lines) {
            return new Heat(unit,side,paired,outletTemperature,heatWatt,fans,fanPowerWatt,burners,setPoint,maximumWatt,bypass,actuator,effort,limit,ports,lines,fuel,fouling,ua,uaClean,partnerCoil,exchanger,stackTemperature);
        }
        /** A fired heater's side with its burners' readings. */
        public Heat withFuel(Fuel value){return new Heat(unit,side,paired,outletTemperature,heatWatt,fans,fanPowerWatt,burners,setPoint,maximumWatt,bypass,actuator,effort,limit,ports,lines,value,fouling,ua,uaClean,partnerCoil,exchanger,stackTemperature);}
        /** This side with its fouling deposit (batch 2026-11-16-fouling-corrosion, WP5): {@code rf} m²K/W. */
        public Heat withFouling(double rf){
            return new Heat(unit,side,paired,outletTemperature,heatWatt,fans,fanPowerWatt,burners,setPoint,maximumWatt,bypass,actuator,effort,limit,ports,lines,fuel,rf,ua,uaClean,partnerCoil,exchanger,stackTemperature);
        }
        /** This side with the unit's UA and clean UA, W/K, as last planned (decision D16), each null where none is known. */
        public Heat withConductance(Double value,Double clean){
            return new Heat(unit,side,paired,outletTemperature,heatWatt,fans,fanPowerWatt,burners,setPoint,maximumWatt,bypass,actuator,effort,limit,ports,lines,fuel,fouling,value,clean,partnerCoil,exchanger,stackTemperature);
        }
        public Heat withPartnerCoil(Coil partner) {
            return new Heat(unit,side,paired,outletTemperature,heatWatt,fans,fanPowerWatt,burners,setPoint,maximumWatt,bypass,
                    actuator,effort,limit,ports,lines,fuel,fouling,ua,uaClean,partner,exchanger,stackTemperature);
        }

        /** Both exchanger sides and the installed trim settings, from the same publication. */
        public Heat withExchanger(Exchanger value) {
            return new Heat(unit,side,paired,outletTemperature,heatWatt,fans,fanPowerWatt,burners,setPoint,maximumWatt,bypass,
                    actuator,effort,limit,ports,lines,fuel,fouling,ua,uaClean,partnerCoil,value,stackTemperature);
        }

        public Heat withStackTemperature(double temperature) {
            return new Heat(unit,side,paired,outletTemperature,heatWatt,fans,fanPowerWatt,burners,setPoint,maximumWatt,bypass,
                    actuator,effort,limit,ports,lines,fuel,fouling,ua,uaClean,partnerCoil,exchanger,temperature);
        }

        /** Both furnace sections are read from their own committed interval, whichever nozzle opened the menu. */
        public Coil coil(String section) {
            return side.equals(section) ? new Coil(heatWatt,maximumWatt,fouling,null) : partnerCoil;
        }

        /** The port of nozzle role {@code role}, or null. */
        public Port port(String role){for(var p:ports)if(p.role().equals(role))return p;return null;}
    }
    /** The exchanger's two circuits and, when fitted, the saved thermal trim for its owned valve. */
    public record Exchanger(com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass bypass,
                            ExchangerSide tube,ExchangerSide shell,HeatUnit.Control trim) {
        public Exchanger {
            Objects.requireNonNull(bypass);
        }
        public ExchangerSide side(String side) {
            return switch(side) {
                case "TUBE"->tube;
                case "SHELL"->shell;
                default->null;
            };
        }
    }

    /**
     * Accepted readings for one circuit. Positive mass flow follows the nominal flow path, including the
     * branch from splitter to mixer. A fitted circuit has plant tie-in streams and separate body nozzle streams.
     */
    public record ExchangerSide(Port inlet,Port outlet,Port nozzleInlet,Port nozzleOutlet,Double heatWatt,
                                Double fouling,Double ua,Double uaClean,Integrity wall,Double bypassFlow,
                                Double bypassShare,Double valvePosition,String trimStatus,Double exchangerValvePosition) {
        public ExchangerSide(Port inlet,Port outlet,Port nozzleInlet,Port nozzleOutlet,Double heatWatt,
                             Double fouling,Double ua,Double uaClean,Integrity wall,Double bypassFlow,
                             Double bypassShare,Double valvePosition,String trimStatus) {
            this(inlet,outlet,nozzleInlet,nozzleOutlet,heatWatt,fouling,ua,uaClean,wall,bypassFlow,
                    bypassShare,valvePosition,trimStatus,null);
        }
        private static final Set<String> TRIM_STATUSES=Set.of("NONE","UNAVAILABLE","DRY","REVERSED","READY","FULLY_OPEN","FULLY_CLOSED");
        public ExchangerSide {
            if(heatWatt!=null&&!Double.isFinite(heatWatt)||bypassFlow!=null&&!Double.isFinite(bypassFlow)
                    ||!share(bypassShare)||!share(valvePosition)||!share(exchangerValvePosition)||!TRIM_STATUSES.contains(trimStatus)
                    ||fouling!=null&&!(fouling>=0&&Double.isFinite(fouling))
                    ||ua!=null&&!(ua>0&&Double.isFinite(ua))||uaClean!=null&&!(uaClean>0&&Double.isFinite(uaClean)))
                throw new IllegalArgumentException("Invalid exchanger circuit readings");
        }
        private static boolean share(Double value){return value==null||value>=0&&value<=1;}
    }

    /** Furnace coil heat absorbed (W), available radiant duty (W) and fouling resistance (m²K/W). */
    public record Coil(double heatWatt, Double maximumWatt, Double fouling, Integrity wall) {
        public Coil {
            if (!Double.isFinite(heatWatt) || maximumWatt != null && !(Double.isFinite(maximumWatt) && maximumWatt >= 0)
                    || fouling != null && !(Double.isFinite(fouling) && fouling >= 0))
                throw new IllegalArgumentException("Invalid furnace coil readings");
        }
    }

    /**
     * The stream at one of a heat unit's nozzles over the last completed interval (fluid-16): the nozzle's role by name
     * ({@code TUBE_INLET}, a kettle shell's {@code FEED}), its temperature (K) and pressure (Pa), null while the node holds
     * nothing, its mass flow (kg/s, negative against the nozzle's direction), and what it carries per second by phase:
     * mol/s on the menu's axis and m³/s, in the order of {@link PipeTransfer.Stream} (hydrocarbon liquid, water, vapour).
     */
    /**
     * A nozzle's accepted stream: rows {@code [oil, aqueous, gas][component]} in mol/s and their volumes in m³/s. {@code contents}
     * (the contents display of batch 2026-11-16-solute-reaction-system): what a vessel's leaving stream carries of the stock's
     * tags by the engine's donor rule ({@link TankOutlets#leaving}); null where none was read (an entering stream, a stock of none).
     */
    public record Port(String role,Double temperature,Double pressure,double massFlow,double[][] phaseMoles,double[] phaseVolumes,
                       @org.jetbrains.annotations.Nullable SolidInventory solids,@org.jetbrains.annotations.Nullable Contents contents) {
        public Port(String role,Double temperature,Double pressure,double massFlow,double[][] phaseMoles,double[] phaseVolumes) {
            this(role,temperature,pressure,massFlow,phaseMoles,phaseVolumes,null);
        }
        public Port(String role,Double temperature,Double pressure,double massFlow,double[][] phaseMoles,double[] phaseVolumes,
                    @org.jetbrains.annotations.Nullable SolidInventory solids) {
            this(role,temperature,pressure,massFlow,phaseMoles,phaseVolumes,solids,null);
        }
        /** This stream with {@code value} as its contents (null: none). */
        public Port withContents(@org.jetbrains.annotations.Nullable Contents value){return new Port(role,temperature,pressure,massFlow,phaseMoles,phaseVolumes,solids,value);}
        public Port {
            if(solids!=null&&solids.empty())solids=null;
            Objects.requireNonNull(role);Objects.requireNonNull(phaseMoles);Objects.requireNonNull(phaseVolumes);
            phaseMoles=Arrays.stream(phaseMoles).map(double[]::clone).toArray(double[][]::new);phaseVolumes=phaseVolumes.clone();
            if(role.length()>32||temperature!=null&&!(temperature>0&&Double.isFinite(temperature))||pressure!=null&&!Double.isFinite(pressure)||!Double.isFinite(massFlow)
                    ||phaseMoles.length!=3||phaseVolumes.length!=3)throw new IllegalArgumentException("Invalid nozzle stream");
            for(int p=0;p<3;p++){if(!(phaseVolumes[p]>=0)||!Double.isFinite(phaseVolumes[p]))throw new IllegalArgumentException("Invalid nozzle stream phase");for(double n:phaseMoles[p])if(!(n>=0)||!Double.isFinite(n))throw new IllegalArgumentException("Invalid nozzle stream amount");}
        }
        @Override public double[][] phaseMoles(){return Arrays.stream(phaseMoles).map(double[]::clone).toArray(double[][]::new);}
        @Override public double[] phaseVolumes(){return phaseVolumes.clone();}
        @Override public SolidInventory solids(){return solids==null?SolidInventory.EMPTY:solids;}
    }
    /**
     * An exchanger's control lines as the side's screen draws them (fluid-16, W8): this side's lines {@code status} by
     * {@link FluidWorldAuthority.Lines.Status} name, or {@code NONE} where only the other side asks for lines; how many parts
     * are not in place; and every part the exchanger's design asks for ({@link Part}).
     */
    public record Lines(String status,int missing,List<Part> parts) {
        public static final int MAXIMUM_PARTS=12;
        public Lines {
            Objects.requireNonNull(status);parts=List.copyOf(parts);
            if(status.length()>32||missing<0||parts.size()>MAXIMUM_PARTS||parts.stream().map(Part::slot).distinct().count()!=parts.size())throw new IllegalArgumentException("Invalid exchanger lines presentation");
        }
        public Part part(String slot){for(var p:parts)if(p.slot().equals(slot))return p;return null;}
    }
    /**
     * One part of an exchanger's lines: its slot ({@code shell_inlet_tee}), its state by {@code AssemblyReport.State} name
     * ({@code NOT_VALIDATED} before a check), the report's detail and the place of its fault (a block position, or
     * {@code Long.MIN_VALUE} for none), and the stream at the part when one is registered there: a tee's temperature (K), a
     * valve's or a metered line's mass flow (kg/s).
     */
    public record Part(String slot,String state,String detail,long at,Double temperature,Double massFlow) {
        public Part {
            Objects.requireNonNull(slot);Objects.requireNonNull(state);detail=detail==null?"":detail;
            if(slot.length()>48||state.length()>32||detail.length()>64||temperature!=null&&!(temperature>0&&Double.isFinite(temperature))||massFlow!=null&&!Double.isFinite(massFlow))
                throw new IllegalArgumentException("Invalid exchanger part presentation");
        }
    }
    /** Every field but the heat side's: a view of a device that is not one. */
    public FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state,double massFlow,List<PipeTransfer> pipeHistory,Double devicePressureChange,
                     double intervalSeconds,List<PipeRoute> pipeRoutes,InlineFilter filter,PipeInfo pipeInfo,List<Outlet> outlets,Tank tank) {
        this(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,null,null,null,null,null,null,null);
    }
    public FluidView withHeat(Heat value){
        return new FluidView(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,devicePressureChange,intervalSeconds,pipeRoutes,filter,pipeInfo,outlets,tank,value,tower,drive,power,pump,flare,still,chimney,relief,converter,integrity,trim,boundaryNozzles,contents,boiler,reactor,purifier);
    }
    public FluidView(long identity,long inputRevision,long committedTick,long onlineTick,String status,State state,double massFlow,List<PipeTransfer> pipeHistory) {
        this(identity,inputRevision,committedTick,onlineTick,status,state,massFlow,pipeHistory,null,0,List.of(),null);
    }
    public FluidView {
        Objects.requireNonNull(status);pipeHistory=List.copyOf(pipeHistory);pipeRoutes=List.copyOf(pipeRoutes);outlets=List.copyOf(outlets);
        if(outlets.size()>MAXIMUM_OUTLETS)throw new IllegalArgumentException("Too many tank outlets");
        boundaryNozzles = List.copyOf(boundaryNozzles);
        if (!boundaryNozzles.isEmpty()) {
            var contacts = new HashSet<PhysicalFluidTopology.Contact>();
            if (boundaryNozzles.size() > MAXIMUM_BOUNDARY_NOZZLES) throw new IllegalArgumentException("Too many boundary nozzles");
            for (var nozzle : boundaryNozzles) {
                if ((nozzle.sampled() && !nozzle.connected()) || !contacts.add(new PhysicalFluidTopology.Contact(nozzle.cell(), nozzle.face())))
                    throw new IllegalArgumentException("Invalid boundary nozzle list");
            }
        }
    }
    /** {@code volume} is what the node holds; {@code capacity} the volume its wall holds (decision D54: a vessel is a bag
     * whose contents may be smaller than its capacity), the contents' own volume for a node with no wall. */
    public record State(double pressure,double temperature,double volume,double mass,double[] phaseVolumes,double[][] phaseMoles,SolidInventory solids,double capacity) {
        public State {Objects.requireNonNull(solids);phaseVolumes=phaseVolumes.clone();phaseMoles=Arrays.stream(phaseMoles).map(double[]::clone).toArray(double[][]::new);
            if(!(capacity>0)||!Double.isFinite(capacity))throw new IllegalArgumentException("Invalid capacity");}
        @Override public double[] phaseVolumes(){return phaseVolumes.clone();}
        @Override public double[][] phaseMoles(){return Arrays.stream(phaseMoles).map(double[]::clone).toArray(double[][]::new);}
        /** The share of the capacity the contents take, 1 for a full (taut) vessel. */
        public double fill(){return Math.min(1,volume/capacity);}
        static State from(FluidThermodynamics.State s,double capacity) {
            // The view's rows: the oil, the aqueous liquid and the gas, by label (W3b).
            double[][] n={s.labelAmountsView(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.OIL).clone(),
                    s.labelAmountsView(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.AQUEOUS).clone(),s.vaporAmounts()};
            return new State(s.pressure(),s.temperature(),s.volume(),s.mass(),new double[]{s.labelVolume(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.OIL),
                    s.labelVolume(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.AQUEOUS),s.vaporVolume()},n,s.solids(),capacity);
        }
    }
    public interface Receiver {
        long fluidIdentity();
        void acceptFluidView(FluidView view);
    }
}
