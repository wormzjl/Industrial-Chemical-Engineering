package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.fluid.network.BoilerTable;
import com.wormzjl.icheme.science.fluid.network.ExchangerRelay;
import com.wormzjl.icheme.science.fluid.network.HeatSide;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;

/**
 * A kettle in steam service (steam generation batch, plan section 3.4, 8a WP5): its shell is a boiler unit
 * ({@link BoilerCut}, {@link BoilerOperation}) whose heat source is its tubes' process stream.
 * <ul>
 * <li><b>The bath.</b> The tube side stays a heat side on its process island and reads its other side as a bath, as it reads a
 * pool ({@link ExchangerRelay.Partner#pool()}): the drum's T_sat at its last cycle and the film {@code 1/(1/h_boil + R)},
 * {@code R} the scale's resistance in its steps ({@link BoilerLaws#resistance}). An empty drum, a refused set, a drum above
 * {@code P_high} (Q2) or below its low-low level gives no partner: the side moves no heat. The cycle restates the bath only
 * when its temperature moves more than {@link #RESTATE_TEMPERATURE} or its film more than {@link #RESTATE_FILM} of itself,
 * or the partner comes or goes: the bath is a slice input, so a steady kettle's tube island keeps its graph and certifies.
 * Each restatement is dated by its cycle's tick and read as of a slice's start; it wakes the tube island as of that tick.
 * The baths are state and are not saved: after a load the bath the drum's last cycle left is rebuilt from its contents and
 * scale ({@link #stated}), which are facts and change only at a cycle.</li>
 * <li><b>The heat.</b> What the tube side books (its {@code HEAT} boundaries) waits in the pair's heat in transit
 * ({@link ExchangerCoupling#booked}); the cycle takes the transit as of its tick, signed, into the drum and owes it back
 * ({@link IslandCoordinator#owe}), so the energy the stream gave is the energy the drum gained, exactly: no heat law and no
 * {@code HEAT} boundary is added.</li>
 * <li><b>The order.</b> A cycle waits for the tube island through its tick ({@link #through}, the source's wait of
 * {@link BoilerOperation.Heat}); a tube slice from {@code s} waits for the cycles through {@code s} ({@link #ready}). So what a slice reads and what a cycle takes depend on ticks
 * only, not on when a worker finished.</li>
 * </ul>
 * Arithmetic on the server thread.
 */
public final class KettleHeat implements BoilerOperation.Heat {
    /** A new kettle's delivery pressure, Pa absolute (the plan's reference header, 10 bar), and its drum set, 0.2 bar above it. */
    public static final double DEFAULT_DELIVERY=10e5,DEFAULT_SET=DEFAULT_DELIVERY+BoilerLaws.SET_GAP;
    /** The bath is restated when its temperature moves more than this, K, or its film more than this share of itself [cand]. */
    public static final double RESTATE_TEMPERATURE=.1,RESTATE_FILM=.01;
    /** A unit keeps at most this many dated baths; a read as of a tick before the oldest finds the oldest. */
    private static final int KEPT=64;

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
    /** Whether {@code r} is a kettle's shell in steam service: a boiler unit heated by its process stream, partnered with its tubes. */
    static boolean steam(WorldTopologyLedger.Registration r) {
        return BoilerCut.cut(r)&&r.spec().boiler().heater()==FluidDeviceSpec.Heater.PROCESS&&r.device().heat()!=null&&r.device().heat().partner()!=0;
    }
    /** The bath the tube side reads (film W/m²K at T_sat K) of a drum at {@code temperature} with scale resistance {@code resistance}. */
    static double film(double resistance){return 1/(1/BoilerLaws.BOILING_FILM+Math.max(0,resistance));}

    /** A bath restated at {@code tick}: its read (null: no partner) and the temperature and film it states. */
    private record Stated(long tick,ExchangerRelay.Partner partner,double temperature,double film) {}

    private final WorldTopologyLedger topology;
    private final IslandCoordinator coordinator;
    private final FluidThermodynamics water;
    private final Map<Long,ArrayDeque<Stated>> baths=new TreeMap<>();
    /** The tube islands whose bath moved, each with the earliest tick it moved at, acted on at the decision points. */
    private final Map<Long,Long> wakes=new TreeMap<>();
    private long restated,woken,taken,rebuilt;

    KettleHeat(WorldTopologyLedger topology,IslandCoordinator coordinator,FluidThermodynamics water) {
        this.topology=Objects.requireNonNull(topology);this.coordinator=Objects.requireNonNull(coordinator);this.water=Objects.requireNonNull(water);
    }
    /** The baths restated, the tube islands' wakes dated and the cycles that took a transit, since the world started (counters). */
    public long restated(){return restated;}
    public long woken(){return woken;}
    public long taken(){return taken;}
    /** The baths rebuilt from a loaded drum's contents (counter). */
    public long rebuilt(){return rebuilt;}
    /** The temperature, K, of the bath kettle {@code unit}'s tubes read last (NaN: none, or no partner); for the gates. */
    double statedTemperature(long unit){var log=baths.get(unit);var last=log==null?null:log.peekLast();return last==null?Double.NaN:last.temperature();}

    /** Shell {@code unit}'s tube side's connection, or 0 where {@code unit} is no kettle in steam service. */
    private long tubes(long unit){var r=topology.active().get(unit);return steam(r)?PhysicalFluidTopology.sideIdentity(r.device().heat().partner()):0;}
    /** The shell of the kettle in steam service whose tube side's connection is {@code side} and whose other side is {@code partner}, or -1. */
    private long shell(long side,long partner) {
        long id=partner-PhysicalFluidTopology.sideIdentity(0);
        var r=topology.active().get(id);
        return steam(r)&&PhysicalFluidTopology.sideIdentity(r.device().heat().partner())==side?id:-1;
    }

    // ---------------- the heat (BoilerOperation step 2) ----------------

    /**
     * The heat kettle {@code unit}'s tube side owes its drum as of the cycle at {@code tick}, J, signed (negative where the
     * stream took heat from the drum), owed back to the pair so its transit keeps only what the tube side booked past the tick.
     * Whatever {@code wanted}: the stream, not the drum, sets the duty. 0 for a unit that is no kettle in steam service.
     */
    @Override public double give(long unit,FluidDeviceSpec.Heater heater,double wanted,long tick) {
        long side=tubes(unit);if(side==0)return 0;
        long shell=PhysicalFluidTopology.sideIdentity(unit);
        double due=coordinator.transitAsOf(side,shell,tick);
        if(due==0||!Double.isFinite(due))return 0;
        coordinator.owe(side,shell,-due);taken++;
        return due;
    }
    /** Whether kettle {@code unit}'s tube island has booked through {@code tick} (a certified one materialised to it): a cycle there may take its heat. */
    @Override public boolean through(long unit,FluidDeviceSpec.Heater heater,long tick) {
        long side=tubes(unit);if(side==0)return true;
        Long island=coordinator.sideOwners.get(side);
        return island==null||coordinator.through(island,tick);
    }
    /**
     * Whether each kettle tube side of {@code graph} may start a slice at {@code start}: its drum has cycled through it, so the
     * bath as of {@code start} is stated ({@link #stated}).
     */
    boolean ready(PassiveNetwork graph,long start,BoilerOperation operation) {
        for(var p:graph.pipes()) {
            if(!(p.heat() instanceof HeatSide law)||!law.coupled())continue;
            long shell=shell(p.id(),law.partner());
            if(shell>=0&&(!operation.cycledThrough(shell,start)||!stated(shell,operation)))return false;
        }
        return true;
    }
    /**
     * Whether kettle {@code shell}'s bath is stated. A drum that has cycled in this world has; a loaded one with its cycle
     * state has not (the baths are state, not saved): its bath is then rebuilt from the drum as it stands
     * ({@link BoilerOperation#standing}: the state its last cycle left), by the rules of {@link #cycled}, and dated at that
     * cycle. A drum with no cycle state (new, or loaded by facts) reads no partner until its first cycle, as before. False while the steam table is
     * not in. The world that saved may read an older statement within the deadbands, so the two part by at most
     * {@link #RESTATE_TEMPERATURE} and {@link #RESTATE_FILM} until the next restatement.
     */
    private boolean stated(long shell,BoilerOperation operation) {
        var log=baths.get(shell);if(log!=null&&!log.isEmpty())return true;
        var r=topology.active().get(shell);var unit=topology.boiler(shell);
        if(!steam(r)||unit==null||unit.state()==null)return true;
        var table=operation.tableNow();var closed=table==null?null:operation.standing(shell);if(closed==null)return false;
        var b=r.spec().boiler();var geometry=r.spec().geometry();
        double temperature=closed.temperature(),liquid=closed.liquidVolume();
        boolean gives=BoilerCut.storedSet(r.spec())>0&&temperature>0&&Double.isFinite(temperature)&&liquid>0&&!(closed.pressure()>b.high())
                &&!(liquid<BoilerLaws.LOW_LOW*geometry.volumeAt(BoilerLaws.LEVEL_SHARE*geometry.height()));
        double film=gives?film(BoilerLaws.resistance(unit.scaleKg(),b.area())):Double.NaN;
        baths.computeIfAbsent(shell,k->new ArrayDeque<>()).addLast(new Stated(operation.nextCycle(shell)-BoilerOperation.CYCLE_TICKS,
                gives?partner(table,temperature,film):null,gives?temperature:Double.NaN,film));
        rebuilt++;
        return true;
    }
    /** The partner a tube side reads of a drum at {@code temperature} with its film {@code film}: saturated liquid as a bath. */
    private ExchangerRelay.Partner partner(BoilerTable table,double temperature,double film) {
        return new ExchangerRelay.Partner(table.liquidState(temperature),PassiveNetwork.PhasePort.BULK,0,0,null,new ExchangerRelay.Bath(temperature,film)).withModel(water);
    }

    // ---------------- the bath ----------------

    /**
     * Tube side {@code side}'s read of its drum for a slice from {@code start} (its other side {@code partner}): the bath stated
     * as of {@code start}, with the real valve its control works where its lines are complete; no partner before the first
     * cycle's statement or while the drum gives none. Null where {@code partner} is no kettle's shell in steam service.
     */
    ExchangerRelay.Read read(long side,long partner,long start,BoilerOperation operation) {
        long shell=shell(side,partner);if(shell<0)return null;
        operation.unit(shell);
        Stated at=null;var log=baths.get(shell);
        if(log!=null)for(var s:log){if(s.tick()>start)break;at=s;}
        var valve=coordinator.operation(side);
        if(at==null||at.partner()==null)return new ExchangerRelay.Read(null,true,0,0,0,valve);
        return new ExchangerRelay.Read(at.partner(),false,0,0,0,valve);
    }
    /**
     * Restates kettle {@code unit}'s bath after its cycle at {@code tick} ({@code reading}, the cycle's), where it moved past its
     * deadbands or its partner came or went, and dates its tube island's wake there.
     */
    void cycled(long unit,long tick,BoilerOperation.Reading reading,BoilerTable table) {
        var r=topology.active().get(unit);if(!steam(r)||reading==null)return;
        boolean gives=BoilerCut.storedSet(r.spec())>0&&reading.temperature()>0&&Double.isFinite(reading.temperature())&&reading.liquidVolume()>0
                &&!reading.alarms().contains(EquipmentAlarm.DRUM_PRESSURE_HIGH)&&!reading.alarms().contains(EquipmentAlarm.BOIL_DRY);
        double temperature=gives?reading.temperature():Double.NaN,film=gives?film(reading.resistance()):Double.NaN;
        var log=baths.computeIfAbsent(unit,k->new ArrayDeque<>());
        var last=log.peekLast();
        if(last!=null&&(last.partner()==null)==!gives&&(!gives||Math.abs(temperature-last.temperature())<=RESTATE_TEMPERATURE&&Math.abs(film-last.film())<=RESTATE_FILM*last.film()))return;
        if(last==null&&!gives){log.addLast(new Stated(tick,null,Double.NaN,Double.NaN));return;}
        ExchangerRelay.Partner partner=null;
        if(gives)partner=partner(table,temperature,film);
        log.addLast(new Stated(tick,partner,temperature,film));restated++;
        while(log.size()>KEPT)log.removeFirst();
        Long island=coordinator.sideOwners.get(PhysicalFluidTopology.sideIdentity(r.device().heat().partner()));
        if(island!=null){wakes.merge(island,tick,Math::min);woken++;}
        flush();
    }
    /** The tube islands whose bath moved solve against it as of the tick it moved at ({@link IslandCoordinator#movedAt}). */
    void flush() {
        if(!wakes.isEmpty())for(long island:List.copyOf(wakes.keySet())){Long tick=wakes.get(island);if(tick!=null&&coordinator.movedAt(island,tick))wakes.remove(island,tick);}
    }
    /** Forgets unit {@code unit}'s baths (a retired boiler). */
    void forget(long unit){baths.remove(unit);}
}
