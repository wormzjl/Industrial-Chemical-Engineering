package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.power.EnergyTransfer;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.machine.ElectricStore;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A substation's buffer store (batch 2026-12-01-control-system, brief 18, step 3; owner rulings D1 to D4): it holds its
 * rated power for {@link ElectricStore#BUFFER_TICKS} online ticks; its port takes and gives, each at most its rated power's
 * tick, counted apart; it never stands unpowered, books no draw and wakes nothing; its view's power is its net power to the
 * circuit, positive when it discharges; and FE through it is conserved.
 */
class BufferStoreTest {
    private static final double JPF = ElectricStores.Settings.DEFAULT.joulesPerFE(), RATED = 1e6;

    /** A substation's store of {@code rated} W on a coordinator under {@code factor}, at online tick {@code tick[0]}. */
    private record Buffer(ElectricStores stores, long id, long[] tick, SimulationTime time, double rated, WorldTopologyLedger ledger, IslandCoordinator coordinator) {
        double feJoules() {return JPF * time.factor();}
        int perTick() {return (int) Math.floor(ElectricStore.bufferPerTick(rated, time.tickSeconds()) / feJoules() + 1e-9);}
        void at(long now) {tick[0] = now;}
        /** The stores again from the ledger's facts, as a world's load builds them. */
        ElectricStores reloaded() {
            var again = new ElectricStores(ledger, device -> null, coordinator, () -> ElectricStores.Settings.DEFAULT);
            again.moved(unit -> fail("a buffer told the engine its power moved"));
            return again;
        }
    }

    private static Buffer buffer(int factor) {
        return buffer(factor, RATED, null);
    }

    /** {@code saved}: the store's fact the ledger holds before the stores are built, or null for none. */
    private static Buffer buffer(int factor, double rated, ElectricStore.Facts saved) {
        long[] tick = {0};
        var time = SimulationTime.of(factor);
        var coordinator = new IslandCoordinator(new IslandCoordinator.Dispatcher() {
            public int availableWorkers() {return 1;}
            public long nextRequestId() {return 1;}
            public boolean submit(IslandCoordinator.Attempt attempt, ProcessSolveJobs.FluidIslandCommand command) {return false;}
            public void cancel(long request) {}
        }, changed -> {}, () -> 0L, new IslandCoordinator.Settings(IslandCoordinator.Settings.DEFAULT_HARD_BUDGET_NANOS, IslandCoordinator.Settings.DEFAULT_SOFT_BUDGET_NANOS, 64, false, 100, CertificatePolicy.defaults()).withTime(time), () -> tick[0]);
        var ledger = new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG));
        long id = ledger.reserve(1);
        ledger.buffer(new BufferUnit(id, new PhysicalFluidTopology.Position(EventPathWorld.DIM, 0, 64, 0), rated));
        if (saved != null) ledger.stores(java.util.Map.of(id, saved));
        var stores = new ElectricStores(ledger, device -> null, coordinator, () -> ElectricStores.Settings.DEFAULT);
        // A buffer wakes nothing and never loses or regains its power.
        stores.moved(unit -> fail("a buffer told the engine its power moved"));
        return new Buffer(stores, id, tick, time, rated, ledger, coordinator);
    }

    /**
     * Its alarms (brief 18, 4.4): NO POWER under one tick of rated power, LEVEL LOW under a fifth of its capacity, OVER
     * CAPACITY for the cadence after one in which its rated power cut a move, clear after a cadence within it.
     */
    @Test void itsAlarmsFollowItsStore() {
        var b = buffer(1);
        var s = b.stores();
        var port = s.port(b.id());
        int rate = b.perTick();
        assertEquals(Set.of(EquipmentAlarm.NO_POWER, EquipmentAlarm.LEVEL_LOW), s.bufferAlarms(b.id()), "empty");
        b.at(1);
        assertEquals(rate, port.receiveEnergy(Integer.MAX_VALUE, false), "a full rated tick: cut");
        b.at(ElectricStores.CADENCE);
        s.cadence();
        assertEquals(Set.of(EquipmentAlarm.LEVEL_LOW, EquipmentAlarm.OVER_CAPACITY), s.bufferAlarms(b.id()), "one tick held, cut in the cadence");
        b.at(ElectricStores.CADENCE + 1);
        assertEquals(rate / 2, port.receiveEnergy(rate / 2, false), "within its rating");
        b.at(2 * ElectricStores.CADENCE);
        s.cadence();
        assertEquals(Set.of(EquipmentAlarm.LEVEL_LOW), s.bufferAlarms(b.id()), "a cadence within its rating clears OVER CAPACITY");
        // Filled to a fifth and more, a tick at a time within its rating: no alarm.
        int ticks = ElectricStore.BUFFER_TICKS / 5;
        for (long t = 1; t <= ticks; t++) {b.at(2 * ElectricStores.CADENCE + t); port.receiveEnergy(rate - 1, false);}
        b.at(3 * ElectricStores.CADENCE + ticks);
        s.cadence();
        assertEquals(Set.of(), s.bufferAlarms(b.id()));
        assertEquals(Set.of(), buffer(1).stores().bufferAlarms(-1), "no store: none");
    }

    /**
     * Its page's view (step 6) reads the store as the cadence left it, in SI: content and capacity in J, the rated power in W,
     * the net power to the circuit negative while it charges, and the alarms as {@code bufferAlarms} raises them.
     */
    @Test void itsPageReadsItsStore() {
        var b = buffer(1);
        var s = b.stores();
        var unit = b.ledger().buffer(b.id());
        var empty = SubstationView.of(s, unit);
        assertEquals(0, empty.stored());
        assertEquals(RATED, empty.ratedPower());
        assertEquals(s.view(b.id()).capacity(), empty.capacity());
        assertTrue(empty.noPower() && empty.levelLow() && !empty.overCapacity());
        int rate = b.perTick();
        var port = s.port(b.id());
        for (long t = 1; t <= ElectricStores.CADENCE; t++) {b.at(t); port.receiveEnergy(rate / 2, false);}
        s.cadence();
        var charging = SubstationView.of(s, unit);
        assertEquals(ElectricStores.CADENCE * (rate / 2) * b.feJoules(), charging.stored(), 1e-6 * charging.stored());
        assertTrue(charging.power() < 0, "it charges: its power to the circuit is negative");
        assertEquals(-(rate / 2) * b.feJoules() / b.time().tickSeconds(), charging.power(), 1e-9 * RATED);
        assertEquals(charging.stored() / charging.capacity(), charging.charge(), 1e-12);
        assertNull(SubstationView.of(s, new BufferUnit(b.id() + 1, unit.position(), RATED)), "no store: no view");
    }

    @Test void itTakesAtMostItsCapacityInAll() {
        var b = buffer(1);
        var port = b.stores().port(b.id());
        int rate = b.perTick();
        for (long t = 1; t <= ElectricStore.BUFFER_TICKS; t++) {b.at(t); assertEquals(rate, port.receiveEnergy(Integer.MAX_VALUE, false), "tick " + t);}
        b.at(ElectricStore.BUFFER_TICKS + 1);
        assertEquals(0, port.receiveEnergy(Integer.MAX_VALUE, false), "full: its rated power for the buffer ticks");
        assertEquals(b.stores().view(b.id()).capacity(), b.stores().view(b.id()).joules(), 1e-6);
        assertEquals(rate, port.extractEnergy(Integer.MAX_VALUE, false), "and gives as it did");
    }

    /** 630 MW holds 7.56e10 FE: its FE figures clamp at the largest int, its joules do not. */
    @Test void aLargeBuffersFeFiguresClampWhileItsJoulesDoNot() {
        var b = buffer(4, 630e6, null);
        var port = b.stores().port(b.id());
        int rate = b.perTick();
        assertEquals(12_600_000, rate);
        assertEquals(Integer.MAX_VALUE, port.getMaxEnergyStored());
        int ticks = (int) (Integer.MAX_VALUE / (long) rate) + 2;
        for (long t = 1; t <= ticks; t++) {b.at(t); assertEquals(rate, port.receiveEnergy(Integer.MAX_VALUE, false), "tick " + t);}
        assertEquals(Integer.MAX_VALUE, port.getEnergyStored(), "its content in FE clamps");
        assertEquals((double) ticks * rate * b.feJoules(), b.stores().view(b.id()).joules(), 1e-3, "its joules hold all it took");
        assertEquals(630e6 * b.time().seconds(ElectricStore.BUFFER_TICKS), b.stores().view(b.id()).capacity(), 1e-3);
    }

    @Test void itsContentRoundTripsThroughItsFact() {
        var b = buffer(4);
        int rate = b.perTick();
        for (long t = 1; t <= 3; t++) {b.at(t); b.stores().receive(b.id(), Integer.MAX_VALUE, false);}
        b.at(ElectricStores.CADENCE);
        b.stores().cadence();
        assertEquals(new ElectricStore.Facts(3 * rate * b.feJoules(), true), b.ledger().stores().get(b.id()), "the cadence hands its fact to the ledger");
        var again = b.reloaded();
        assertEquals(3 * rate * b.feJoules(), again.view(b.id()).joules(), 1e-6);
        assertTrue(again.powered(b.id()), "a loaded buffer stands");
        assertEquals(3 * rate, again.stored(b.id()));
    }

    /** The time factor fell since the save: a content above the smaller capacity is kept, takes nothing more and gives as before. */
    @Test void aContentAboveASmallerCapacityIsKept() {
        var probe = buffer(1);
        double over = 2 * probe.stores().view(probe.id()).capacity();
        var b = buffer(1, RATED, new ElectricStore.Facts(over, true));
        var port = b.stores().port(b.id());
        assertEquals(over, b.stores().view(b.id()).joules(), 1e-6);
        b.at(1);
        assertEquals(0, port.receiveEnergy(Integer.MAX_VALUE, false));
        assertEquals(b.perTick(), port.extractEnergy(Integer.MAX_VALUE, false));
        assertEquals(over - b.perTick() * b.feJoules(), b.stores().view(b.id()).joules(), 1e-6);
    }

    @Test void itsCapacityIsItsRatedPowerForTheBufferTicksAtAnyFactor() {
        for (int factor : new int[]{1, 4, 72}) {
            var b = buffer(factor);
            var view = b.stores().view(b.id());
            assertEquals(ElectricStores.Kind.BUFFER, view.kind());
            assertEquals(RATED * b.time().seconds(ElectricStore.BUFFER_TICKS), view.capacity(), 1e-6, "factor " + factor);
            // In FE, the same at any factor: 1 MW for 6000 ticks is 20 000 FE/t for 6000 ticks.
            assertEquals(20_000L * ElectricStore.BUFFER_TICKS, b.stores().capacity(b.id()), 1, "factor " + factor + ": FE capacity");
            assertEquals(20_000, b.perTick(), "factor " + factor + ": rated power in FE per tick");
        }
    }

    @Test void itsPortTakesAndGivesEachWithinItsRatedPowerPerTickCountedApart() {
        var b = buffer(4);
        var port = b.stores().port(b.id());
        assertTrue(port.canReceive() && port.canExtract(), "a two-way port");
        int rate = b.perTick();
        assertEquals(0, port.extractEnergy(Integer.MAX_VALUE, true), "an empty buffer gives nothing");
        // Tick 1: it takes one tick of its rated power, no more.
        b.at(1);
        assertEquals(rate, port.receiveEnergy(Integer.MAX_VALUE, false));
        assertEquals(0, port.receiveEnergy(Integer.MAX_VALUE, false), "in: one rated tick a tick");
        // Tick 2: it takes again and, in the same tick, gives its full out-limit: in and out are counted apart.
        b.at(2);
        assertEquals(rate, port.receiveEnergy(Integer.MAX_VALUE, false));
        assertEquals(rate, port.extractEnergy(Integer.MAX_VALUE, false), "out has its own limit in a tick that took in");
        assertEquals(0, port.extractEnergy(Integer.MAX_VALUE, false), "out: one rated tick a tick");
        assertEquals(rate, port.getEnergyStored(), "two ticks in, one out");
        // Tick 3: out again, the rest.
        b.at(3);
        assertEquals(rate, port.extractEnergy(Integer.MAX_VALUE, false));
        assertEquals(0, port.getEnergyStored());
    }

    @Test void itNeverStandsUnpoweredBooksNoDrawAndItsPowerIsNetOutput() {
        var b = buffer(4);
        var s = b.stores();
        assertTrue(s.powered(b.id()), "an empty buffer is not unpowered");
        assertFalse(s.view(b.id()).unpowered());
        assertEquals("", s.view(b.id()).status());
        assertFalse(s.draw(b.id(), RATED, 50), "a buffer books no draw");
        assertTrue(s.member(b.id(), RATED, 50), "nor as a held member");
        assertEquals(0, s.view(b.id()).joules());
        // Charging over the cadence: negative power, the joules it took over the cadence's process seconds.
        int rate = b.perTick();
        for (long t = 1; t <= 10; t++) {b.at(t); assertEquals(rate, s.receive(b.id(), Integer.MAX_VALUE, false));}
        b.at(ElectricStores.CADENCE);
        s.cadence();
        double seconds = ElectricStores.CADENCE * b.time().tickSeconds();
        assertEquals(-10 * rate * b.feJoules() / seconds, s.view(b.id()).power(), 1e-6, "taking in: negative");
        assertTrue(s.powered(b.id()));
        // Discharging over the next: positive.
        for (long t = 1; t <= 4; t++) {b.at(ElectricStores.CADENCE + t); assertEquals(rate, s.extract(b.id(), Integer.MAX_VALUE, false));}
        b.at(2 * ElectricStores.CADENCE);
        s.cadence();
        assertEquals(4 * rate * b.feJoules() / seconds, s.view(b.id()).power(), 1e-6, "giving out: positive");
        assertEquals(6 * rate * b.feJoules(), s.view(b.id()).joules(), 1e-6);
        assertEquals(6 * rate * b.feJoules(), s.facts().get(b.id()).joules(), 1e-6, "its content is the fact the ledger saves");
    }

    @Test void feThroughTheBufferIsConserved() {
        var b = buffer(4);
        var port = b.stores().port(b.id());
        var source = new EnergyStorage(1_000_000, 1_000_000, 1_000_000, 1_000_000);
        var sink = new EnergyStorage(1_000_000, 1_000_000, 1_000_000, 0);
        int rate = b.perTick();
        for (long t = 1; t <= 5; t++) {
            b.at(t);
            int before = total(source, port, sink);
            EnergyTransfer.move(source, port, Integer.MAX_VALUE);
            if (t > 2) EnergyTransfer.move(port, sink, Integer.MAX_VALUE);
            assertEquals(before, total(source, port, sink), "tick " + t + ": FE before and after");
            assertEquals(port.getEnergyStored() * b.feJoules(), b.stores().view(b.id()).joules(), 1e-6, "tick " + t + ": the store holds whole FE");
        }
        assertEquals(1_000_000 - 5 * rate, source.getEnergyStored());
        assertEquals(3 * rate, sink.getEnergyStored());
        assertEquals(2 * rate, port.getEnergyStored());
    }

    /** A hosted two-way port is legal (brief 18): only a port of another mod's block goes without a host. */
    @Test void aSubstationsTwoWayPortIsHostedByItsUnit() {
        var owner = new BlockPos(0, 64, 0);
        var hosted = new DataPort(UUID.randomUUID(), DataPort.Kind.POWER_BOTH, 7, "minecraft:overworld", owner, owner.getCenter().add(.52, 0, 0), owner.east(), Direction.WEST, 0, 0);
        assertEquals(7, hosted.host());
        assertEquals(0, hosted.withPowerHost(0).host(), "before its unit is placed");
        assertThrows(IllegalArgumentException.class, () -> new DataPort(UUID.randomUUID(), DataPort.Kind.SENSOR, 0, "minecraft:overworld", owner, Vec3.atCenterOf(owner), owner, Direction.WEST, 0, 0), "a sensor still needs its host");
    }

    private static int total(IEnergyStorage... stores) {
        int sum = 0;
        for (var s : stores) sum += s.getEnergyStored();
        return sum;
    }
}
