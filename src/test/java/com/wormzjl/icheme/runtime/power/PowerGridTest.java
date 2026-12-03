package com.wormzjl.icheme.runtime.power;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.control.*;
import com.wormzjl.icheme.science.equipment.*;

import net.minecraft.core.*;
import net.neoforged.neoforge.energy.*;

import org.junit.jupiter.api.Test;

import java.util.*;

class PowerGridTest {
    private static final String DIM = "minecraft:overworld";

    private record Rig(
            PowerGrid grid,
            DataBus.Site site,
            Map<PowerGrid.Address, IEnergyStorage> stores,
            List<PowerGrid.Address> addresses) {}

    private static Rig rig(IEnergyStorage source, IEnergyStorage first, IEnergyStorage second) {
        var ports = new HashMap<UUID, DataPort>();
        var wires = new ArrayList<DataBus.Cable>();
        var stores = new HashMap<PowerGrid.Address, IEnergyStorage>();
        var addresses = new ArrayList<PowerGrid.Address>();
        for (int i = 0; i < 3; i++) {
            var cell = new BlockPos(i, 0, 0);
            var face = i == 0 ? Direction.WEST : Direction.EAST;
            var id = new UUID(0, i + 1);
            var p =
                    new DataPort(
                            id,
                            i == 0 ? DataPort.Kind.POWER_OUTPUT : DataPort.Kind.POWER_INPUT,
                            i + 1,
                            DIM,
                            cell.relative(face),
                            cell.getCenter(),
                            cell,
                            face,
                            0,
                            0);
            ports.put(id, p);
            wires.add(
                    new DataBus.Cable(
                            new DataBus.Site(DIM, cell, 0),
                            new ConduitGeometry.Key(48, 0, CableMedium.POWER),
                            0,
                            Map.of(face, id)));
            var address = new PowerGrid.Address(DIM, p.owner(), face.getOpposite(), i + 1);
            addresses.add(address);
            stores.put(address, i == 0 ? source : i == 1 ? first : second);
        }
        return new Rig(
                new PowerGrid(new DataBus(wires, ports, CableMedium.POWER), ports, stores::get),
                wires.getFirst().site(),
                stores,
                addresses);
    }

    /** One terminal on a line of cables: its port's kind, its host (0: another mod's block) and its storage. */
    private record End(DataPort.Kind kind, long host, IEnergyStorage storage) {}

    private static End generator(IEnergyStorage s) {return new End(DataPort.Kind.POWER_OUTPUT, 1, s);}
    private static End motor(IEnergyStorage s) {return new End(DataPort.Kind.POWER_INPUT, 2, s);}
    private static End substation(IEnergyStorage s) {return new End(DataPort.Kind.POWER_BOTH, 3, s);}
    private static End foreign(IEnergyStorage s) {return new End(DataPort.Kind.POWER_BOTH, 0, s);}

    /** The test's tick, advanced by {@link #run} before each grid tick. */
    private static final long[] CLOCK = {0};

    /** A store whose port moves at most {@code in} and {@code out} FE a tick, counted apart, as the engine's stores do. */
    private static final class Limited implements IEnergyStorage {
        private final int capacity, in, out;
        private int energy, took, gave;
        private long tick = Long.MIN_VALUE;

        Limited(int capacity, int in, int out, int energy) {
            this.capacity = capacity;
            this.in = in;
            this.out = out;
            this.energy = energy;
        }

        private void now() {
            if (tick != CLOCK[0]) {
                tick = CLOCK[0];
                took = gave = 0;
            }
        }

        @Override public int receiveEnergy(int amount, boolean simulate) {
            now();
            int r = Math.max(0, Math.min(amount, Math.min(in - took, capacity - energy)));
            if (!simulate) {energy += r; took += r;}
            return r;
        }

        @Override public int extractEnergy(int amount, boolean simulate) {
            now();
            int r = Math.max(0, Math.min(amount, Math.min(out - gave, energy)));
            if (!simulate) {energy -= r; gave += r;}
            return r;
        }

        @Override public int getEnergyStored() {return energy;}
        @Override public int getMaxEnergyStored() {return capacity;}
        @Override public boolean canExtract() {return out > 0;}
        @Override public boolean canReceive() {return in > 0;}
    }

    /** A source giving at most {@code rate} a tick, holding {@code fe}; a load taking at most {@code rate} a tick; a two-way store. */
    private static Limited source(int rate, int fe) {return new Limited(1_000_000, 0, rate, fe);}
    private static Limited load(int rate) {return new Limited(1_000_000, rate, 0, 0);}
    private static Limited store(int rate, int fe) {return new Limited(1_000_000, rate, rate, fe);}

    /** The terminals on one straight power cable, each on its own cell's north socket, in the order given. */
    private static PowerGrid line(List<End> ends) {
        var ports = new HashMap<UUID, DataPort>();
        var wires = new ArrayList<DataBus.Cable>();
        var stores = new HashMap<PowerGrid.Address, IEnergyStorage>();
        int joints = 1 << Direction.WEST.ordinal() | 1 << Direction.EAST.ordinal() | 1 << Direction.NORTH.ordinal();
        for (int i = 0; i < ends.size(); i++) {
            var end = ends.get(i);
            var cell = new BlockPos(i, 0, 0);
            var face = Direction.NORTH;
            var id = new UUID(1, i + 1);
            var p = new DataPort(id, end.kind(), end.host(), DIM, cell.relative(face), cell.getCenter(), cell, face, 0, 0);
            ports.put(id, p);
            wires.add(new DataBus.Cable(new DataBus.Site(DIM, cell, 0), new ConduitGeometry.Key(joints, 0, CableMedium.POWER), 0, Map.of(face, id)));
            stores.put(new PowerGrid.Address(DIM, p.owner(), face.getOpposite(), end.host()), end.storage());
        }
        return new PowerGrid(new DataBus(wires, ports, CableMedium.POWER), ports, stores::get);
    }

    private static int fe(List<End> ends) {
        int sum = 0;
        for (var e : ends) sum += e.storage().getEnergyStored();
        return sum;
    }

    /** Ticks the line, FE counted before and after each tick. */
    private static void run(PowerGrid grid, List<End> ends, int ticks) {
        for (int t = 0; t < ticks; t++) {
            int before = fe(ends);
            CLOCK[0]++;
            grid.tick();
            assertEquals(before, fe(ends), "FE conserved over a tick");
        }
    }

    private static List<List<End>> orders(End a, End b, End c) {
        return List.of(List.of(a, b, c), List.of(a, c, b), List.of(b, a, c), List.of(b, c, a), List.of(c, a, b), List.of(c, b, a));
    }

    /** A generator's surplus over the motor's draw charges the buffer, in every order and at every rotation. */
    @Test
    void aSurplusFeedsTheMotorFirstAndChargesTheBuffer() {
        for (int order = 0; order < 6; order++)
            for (int ticks = 1; ticks <= 3; ticks++) {
                var g = source(1000, 1_000_000);
                var m = load(300);
                var b = store(500, 0);
                var ends = orders(generator(g), motor(m), substation(b)).get(order);
                run(line(ends), ends, ticks);
                assertEquals(300 * ticks, m.getEnergyStored(), "order " + order + ": the motor first");
                assertEquals(500 * ticks, b.getEnergyStored(), "order " + order + ": the surplus to the buffer, within its rate");
            }
    }

    /** A generator short of the motor's draw: the buffer gives the rest, in every order and at every rotation. */
    @Test
    void aShortfallIsMadeUpByTheBuffer() {
        for (int order = 0; order < 6; order++)
            for (int ticks = 1; ticks <= 3; ticks++) {
                var g = source(100, 1_000_000);
                var m = load(300);
                var b = store(500, 10_000);
                var ends = orders(generator(g), motor(m), substation(b)).get(order);
                run(line(ends), ends, ticks);
                assertEquals(300 * ticks, m.getEnergyStored(), "order " + order);
                assertEquals(10_000 - 200 * ticks, b.getEnergyStored(), "order " + order + ": the buffer gives what the generator lacks");
                assertEquals(1_000_000 - 100 * ticks, g.getEnergyStored(), "order " + order + ": the generator gives all it can");
            }
    }

    /** An empty buffer changes nothing: the motor gets what it got without one. */
    @Test
    void anEmptyBufferChangesNothing() {
        for (int order = 0; order < 6; order++) {
            var g = source(100, 1_000_000);
            var m = load(300);
            var b = store(500, 0);
            var ends = orders(generator(g), motor(m), substation(b)).get(order);
            run(line(ends), ends, 4);
            assertEquals(400, m.getEnergyStored(), "order " + order);
            assertEquals(0, b.getEnergyStored(), "order " + order + ": no surplus, no charge");
        }
    }

    /** Two buffers, ours or another mod's, never pass FE to each other, with or without a load. */
    @Test
    void twoBuffersNeverExchange() {
        for (var pair : List.of(List.of(substation(store(500, 10_000)), substation(store(500, 0))),
                List.of(foreign(store(500, 10_000)), foreign(store(500, 0))),
                List.of(substation(store(500, 10_000)), foreign(store(500, 0))),
                List.of(foreign(store(500, 10_000)), substation(store(500, 0))))) {
            run(line(pair), pair, 3);
            assertEquals(10_000, pair.get(0).storage().getEnergyStored());
            assertEquals(0, pair.get(1).storage().getEnergyStored());
            var m = load(300);
            var ends = List.of(pair.get(0), motor(m), pair.get(1));
            run(line(ends), ends, 3);
            assertEquals(900, m.getEnergyStored(), "the full buffer feeds the motor");
            assertEquals(0, pair.get(1).storage().getEnergyStored(), "and never the other buffer");
        }
    }

    /** A circuit of a buffer and a consumer, no generator: the buffer feeds the consumer. */
    @Test
    void aBufferAloneFeedsAConsumer() {
        var m = load(300);
        var b = store(500, 1000);
        var ends = List.of(substation(b), motor(m));
        run(line(ends), ends, 4);
        assertEquals(1000, m.getEnergyStored());
        assertEquals(0, b.getEnergyStored());
    }

    /** Another mod's extract-only block is a one-way source: it feeds our motor first, then charges the substation. */
    @Test
    void aForeignExtractOnlyBlockFeedsTheMotorThenChargesTheSubstation() {
        for (int order = 0; order < 6; order++) {
            var g = source(1000, 1_000_000);
            var m = load(300);
            var b = store(500, 0);
            var ends = orders(foreign(g), motor(m), substation(b)).get(order);
            run(line(ends), ends, 2);
            assertEquals(600, m.getEnergyStored(), "order " + order);
            assertEquals(1000, b.getEnergyStored(), "order " + order);
        }
    }

    /**
     * Another mod's receive-only block shares the first pass's rotation with our motor: FE goes where it went with a
     * one-way input port in its place, tick by tick, and so for an extract-only block in place of an output port.
     */
    @Test
    void foreignOneWayBlocksMoveWhatOneWayPortsMoved() {
        for (int order = 0; order < 6; order++)
            for (int ticks = 1; ticks <= 4; ticks++) {
                var g1 = source(150, 1_000_000);
                var a1 = load(100);
                var m1 = load(100);
                var was = orders(generator(g1), motor(a1), motor(m1)).get(order);
                run(line(was), was, ticks);
                var g2 = source(150, 1_000_000);
                var a2 = load(100);
                var m2 = load(100);
                var now = orders(foreign(g2), foreign(a2), motor(m2)).get(order);
                run(line(now), now, ticks);
                assertEquals(a1.getEnergyStored(), a2.getEnergyStored(), "order " + order + ", tick " + ticks + ": the foreign load");
                assertEquals(m1.getEnergyStored(), m2.getEnergyStored(), "order " + order + ", tick " + ticks + ": our motor");
            }
    }

    /** Another mod's two-way storage is a buffer: it takes a surplus, gives a shortfall, and never charges a substation. */
    @Test
    void aForeignTwoWayStorageIsABuffer() {
        var g = source(1000, 1_000_000);
        var m = load(300);
        var f = store(500, 0);
        var ends = List.of(generator(g), foreign(f), motor(m));
        run(line(ends), ends, 2);
        assertEquals(600, m.getEnergyStored());
        assertEquals(1000, f.getEnergyStored(), "it takes the surplus");
        var s = store(500, 0);
        var fed = List.of(foreign(f), substation(s), motor(m));
        run(line(fed), fed, 2);
        assertEquals(1200, m.getEnergyStored(), "it feeds the motor");
        assertEquals(0, s.getEnergyStored(), "and never the substation");
    }

    @Test
    void aFiniteSourceConservesFeAcrossMultipleLoadsAndPortDirections() {
        var source = new EnergyStorage(1000, 0, 1000, 500);
        var first = new EnergyStorage(300, 1000, 0);
        var second = new EnergyStorage(300, 1000, 0);
        var r = rig(source, first, second);
        r.grid().tick();
        assertEquals(500, first.getEnergyStored() + second.getEnergyStored());
        assertEquals(0, source.getEnergyStored());
        assertTrue(r.grid().available(r.site(), true));
        assertTrue(r.grid().available(r.site(), false));
        assertEquals(500, r.grid().total(r.site(), false));
        assertEquals(1600, r.grid().total(r.site(), true));
        assertEquals(
                0,
                r.grid().transfer(r.site(), 100, false, false),
                "receive-only loads cannot feed the cable");
    }

    @Test
    void simulationIsReadOnlyAndRemovedOrReplacedCapabilitiesAreObservedImmediately() {
        var source = new EnergyStorage(1000, 0, 1000, 400);
        var a = new EnergyStorage(200, 1000, 0);
        var b = new EnergyStorage(200, 1000, 0);
        var r = rig(source, a, b);
        assertEquals(300, r.grid().transfer(r.site(), 300, true, true));
        assertEquals(400, r.grid().total(r.site(), false));
        assertEquals(300, r.grid().transfer(r.site(), 300, true, false));
        assertEquals(400, source.getEnergyStored());
        r.stores().remove(r.addresses().get(1));
        r.grid().tick();
        assertEquals(0, a.getEnergyStored());
        assertEquals(200, b.getEnergyStored());
        assertEquals(200, source.getEnergyStored());
        var replacement = new EnergyStorage(200, 1000, 0);
        r.stores().put(r.addresses().get(1), replacement);
        r.grid().tick();
        assertEquals(0, a.getEnergyStored());
        assertEquals(200, replacement.getEnergyStored());
        assertEquals(0, source.getEnergyStored());
    }

    @Test
    void aFullConsumerStillSeesItsLiveSourceWithoutAFeTransfer() {
        var source = new EnergyStorage(1000, 0, 1000, 400);
        var a = new EnergyStorage(200, 1000, 0, 200);
        var b = new EnergyStorage(200, 1000, 0, 200);
        var r = rig(source, a, b);
        var consumer = new UUID(0, 2);
        var producer = new UUID(0, 1);
        assertTrue(r.grid().supplied(consumer));
        assertFalse(r.grid().supplied(producer), "A terminal cannot count itself as its own feed");
        assertFalse(r.grid().supplied(new UUID(0, 99)));
        r.grid().tick();
        assertEquals(400, source.getEnergyStored());
        assertEquals(200, a.getEnergyStored());
        assertTrue(r.grid().supplied(consumer), "A full idle load still has a live circuit");
        assertEquals(400, source.getEnergyStored(), "Checking availability never extracts energy");
        r.stores().remove(r.addresses().getFirst());
        assertFalse(
                r.grid().supplied(consumer),
                "Source removal is observed without waiting for a failed transfer");
        r.stores().put(r.addresses().getFirst(), new EnergyStorage(1000, 0, 1000));
        assertFalse(r.grid().supplied(consumer), "An empty source cannot power the drive");
        r.stores().put(r.addresses().getFirst(), source);
        assertTrue(r.grid().supplied(consumer));
    }

    @Test
    void aCapabilityCallingBackIntoTheGridCannotRecurseOrDuplicateEnergy() {
        var grid = new PowerGrid[1];
        var backing = new EnergyStorage(100, 100, 0);
        IEnergyStorage callback =
                new IEnergyStorage() {
                    @Override
                    public int receiveEnergy(int amount, boolean simulate) {
                        assertFalse(
                                grid[0].available(new DataBus.Site(DIM, BlockPos.ZERO, 0), true));
                        return backing.receiveEnergy(amount, simulate);
                    }

                    @Override
                    public int extractEnergy(int amount, boolean simulate) {
                        return 0;
                    }

                    @Override
                    public int getEnergyStored() {
                        return backing.getEnergyStored();
                    }

                    @Override
                    public int getMaxEnergyStored() {
                        return 100;
                    }

                    @Override
                    public boolean canExtract() {
                        return false;
                    }

                    @Override
                    public boolean canReceive() {
                        return true;
                    }
                };
        var source = new EnergyStorage(100, 0, 100, 100);
        var r = rig(source, callback, new EnergyStorage(0));
        grid[0] = r.grid();
        r.grid().tick();
        assertEquals(100, backing.getEnergyStored());
        assertEquals(0, source.getEnergyStored());
    }
}
