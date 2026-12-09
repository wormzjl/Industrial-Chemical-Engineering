package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.fluid.network.BoilerTable;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A boiler's safety valve lifts (batch 2026-12-09-boiler-revision, plan 2.2 and D4). Where the drum stands over the valve's
 * set P_r, the cycle releases the steam at h_g(P_r) that takes it down to P_r, at most the valve's capacity (1.1 times the
 * drum's rated steam) over the cycle, into the RELIEF account; the account's generator gives it into the
 * valve's outlet pipe, or, where no island holds the outlet, the steam leaves to the air at once, booked as destroyed.
 *
 * <p>The rig ({@link BoilerOperationTest}'s, 4 m³): a drum heated by a stream its controls cannot cut (heater {@code COLUMN},
 * a fixed 1 MW), its steam header shut, its drum set 10.2 bar and its valve set at 10.8 bar, under {@code P_high} (11.22 bar).
 * Expected: the drum rises from 10 bar to 10.8 bar and holds there; the valve relieves the duty's steam, about
 * 1 MW / (h_g(10.8 bar) - h_f(105 °C)) = 0.43 kg/s less the blowdown's share, well under its capacity
 * 1.1 × 1 MW / 2015 kJ/kg = 0.55 kg/s.</p>
 */
class BoilerReliefTest {
    static final double DUTY = 1e6, VALVE = 10.8e5;

    /** The boiler facts of a drum a stream heats (its duty is its rating). */
    static FluidDeviceSpec.Boiler streamHeated() {
        return new FluidDeviceSpec.Boiler(20, 0, FluidDeviceSpec.Heater.COLUMN, BoilerOperationTest.DELIVERY, BoilerOperationTest.SET, BoilerOperationTest.TDS, true);
    }

    /**
     * Fits a safety valve on unit {@code id} of world {@code w} (its outlet a relief port on the node's top, as
     * {@code Placement.reliefValve} fits it) at {@code set} Pa; with {@code piped} its outlet runs a 0.05 m pipe to a void at
     * the ambient, else it is open to the air.
     */
    static void fit(EventPathWorld w, long id, double set, boolean piped) {
        var record = w.registry.registrations().get(id);
        var ports = new ArrayList<>(record.device().ports());
        ports.add(new PhysicalFluidTopology.Port(record.device().position(), PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.VAPOR, PhysicalFluidTopology.ConnectionRole.RELIEF));
        assertTrue(record.spec().reliefTakes(set), "the valve takes " + set);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(
                record.device().withPlacement(record.device().position(), ports), record.spec().withRelief(set, null), record.revision() + 1))), w.ledger.nextIdentity(), null);
        if (!piped) return;
        var p = record.device().position();
        w.place(p.x(), p.y() + 1, p.z(), Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        w.place(p.x(), p.y() + 2, p.z(), Kind.VOID, PhysicalFluidTopology.Direction.NORTH,
                new FluidDeviceSpec(1, 298.15, 101325, FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition()), .05);
    }

    /** The rig: a stream-heated drum at a fixed {@code DUTY}, its header shut, a valve at {@link #VALVE}; {@code heat[0]} the heat given, J. */
    static BoilerOperationTest.Rig rig(boolean piped, double[] heat) {
        var rig = BoilerOperationTest.rig(BoilerOperationTest.LARGE, 0, Set.of(), true, BoilerOperationTest.TDS, 2000e-6, streamHeated());
        var w = rig.w;
        double C = w.model.time().seconds(BoilerOperation.CYCLE_TICKS);
        w.boilers.operation().columns((unit, heater, wanted, tick) -> {
            heat[0] += DUTY * C;
            return DUTY * C;
        }, unit -> false);
        fit(w, rig.id, VALVE, piped);
        return rig;
    }

    /** The RELIEF account's gifts to its island, kg, each booking once (read before the logs are pruned). */
    static final class Relieved {
        final Set<String> seen = new HashSet<>();
        double kg;

        void read(BoilerOperationTest.Rig rig) {
            for (var e : rig.w.boilers.logs(rig.id))
                if (e.nozzle() == BoilerCut.Nozzle.RELIEF && !e.arrival() && e.start() != e.end()
                        && seen.add(e.start() + ":" + e.end() + ":" + Double.doubleToLongBits(e.mass()))) kg += e.mass();
        }
    }

    /**
     * The lift law on the steam table: a drum over the set comes down to it with the release; a drum far over it gives the
     * valve's capacity over the cycle, no more; an account full to two cycles of that capacity takes nothing; a drum at or
     * under the set relieves nothing.
     */
    @Test
    void theLiftTakesTheDrumToTheSetWithinTheValvesCapacity() {
        var w = new EventPathWorld();
        var t = BoilerOperationTest.table(w);
        double volume = 4, temperature = t.saturationTemperature(12e5), liquid = 2.6 / t.liquidVolume(temperature);
        double water = liquid + (volume - 2.6) / t.vapourVolume(temperature), energy = t.energyAt(water, volume, 12e5);
        double h = t.vapourEnthalpy(t.saturationTemperature(VALVE)), C = 20, rated = .5;
        double most = BoilerLaws.RELIEF_CAPACITY * rated * C;
        double needed = t.releaseTo(water, energy, volume, VALVE, h);
        System.out.println(String.format(Locale.ROOT, "BOILER_RELIEF_LAW needed=%.3f kg most=%.3f kg", needed, most));
        assertTrue(needed > 0, "a drum at 12 bar stands over a valve at 10.8 bar");
        double small = BoilerLaws.relief(t, water, energy, volume, VALVE, h, 0, C, 10 * needed / BoilerLaws.RELIEF_CAPACITY / C);
        assertEquals(needed, small, 1e-12 * needed, "a large valve takes the drum down to its set");
        assertEquals(VALVE, t.closure(water - small, energy - small * h, volume).pressure(), 1e-6 * VALVE, "the drum at the valve's set");
        double capped = BoilerLaws.relief(t, water, energy, volume, VALVE, h, 0, C, rated);
        assertEquals(Math.min(most, needed), capped, 1e-12 * needed, "at most the valve's capacity over the cycle: 1.1 times the rated steam");
        assertTrue(needed > most, "the 12 bar drum needs more than one cycle of a 0.5 kg/s boiler's valve: " + needed);
        assertEquals(0, BoilerLaws.relief(t, water, energy, volume, VALVE, h, 2 * most, C, rated), "an account two cycles full holds the valve back");
        assertEquals(.5 * most, BoilerLaws.relief(t, water, energy, volume, VALVE, h, 1.5 * most, C, rated), 1e-12 * most, "the room left in the account");
        assertEquals(0, BoilerLaws.relief(t, water, energy, volume, 12.5e5, t.vapourEnthalpy(t.saturationTemperature(12.5e5)), 0, C, rated), "under the set: no lift");
    }

    /**
     * The lift through the valve's outlet pipe: the drum rises to the valve's set and holds there; the valve relieves the
     * duty's steam, under its capacity; the RELIEF account's generator gives it into the pipe and stays within two cycles of
     * the capacity; no DRUM_PRESSURE_HIGH; over 50 cycles the unit's water and energy change by what its port islands booked
     * plus the heat, to rounding.
     */
    @Test
    void aDrumOverItsValvesSetReliefsThroughTheOutletPipe() {
        double[] heat = {0};
        var rig = rig(true, heat);
        var w = rig.w;
        w.runTo(6000);
        assertNotNull(w.registry.portOwner(BoilerCut.identity(rig.id, BoilerCut.Nozzle.RELIEF, true)), "an island holds the valve's outlet");
        int n = w.model.components().size(), iw = w.model.components().indexOf("Water");
        var bookings = new BoilerOperationTest.Bookings(n + 1 + w.model.tagModel().tagCount());
        var relieved = new Relieved();
        bookings.read(rig);
        relieved.read(rig);
        java.util.Arrays.fill(bookings.in, 0);
        java.util.Arrays.fill(bookings.out, 0);
        relieved.kg = 0;
        double[] start = BoilerOperationTest.held(rig);
        double given = heat[0];
        long from = w.ledger.onlineTick();
        double low = Double.POSITIVE_INFINITY, high = 0, lift = 0, account = 0;
        Set<EquipmentAlarm> seen = EnumSet.noneOf(EquipmentAlarm.class);
        long last = -1;
        int cycles = 0;
        while (w.ledger.onlineTick() < from + 50L * BoilerOperation.CYCLE_TICKS) {
            w.tick();
            bookings.read(rig);
            relieved.read(rig);
            account = Math.max(account, BoilerOperationTest.account(rig, BoilerCut.Nozzle.RELIEF));
            long cycle = w.boilers.operation().nextCycle(rig.id);
            if (cycle == last) continue;
            last = cycle;
            var r = rig.reading();
            seen.addAll(r.alarms());
            low = Math.min(low, r.pressure());
            high = Math.max(high, r.pressure());
            lift += r.relief();
            cycles++;
        }
        double[] end = BoilerOperationTest.held(rig);
        given = heat[0] - given;
        var t = BoilerOperationTest.table(w);
        double C = w.model.time().seconds(BoilerOperation.CYCLE_TICKS);
        double expected = DUTY / (t.vapourEnthalpy(t.saturationTemperature(VALVE)) - t.liquidEnthalpy(BoilerLaws.FEED_TEMPERATURE));
        double capacity = BoilerLaws.RELIEF_CAPACITY * BoilerLaws.capacity(DUTY, t.vapourEnthalpy(t.saturationTemperature(BoilerOperationTest.SET)), t.liquidEnthalpy(t.saturationTemperature(BoilerOperationTest.SET)));
        double water = Math.abs(end[iw] - start[iw] - bookings.in[iw] + bookings.out[iw]) / bookings.in[iw];
        double energy = Math.abs(end[n] - start[n] - bookings.in[n] + bookings.out[n] - given) / given;
        System.out.println(String.format(Locale.ROOT, "BOILER_RELIEF_PIPED low=%.0f high=%.0f lift=%.4f kg/s expected=%.4f capacity=%.4f account=%.3f piped=%.3f kg water=%.2e energy=%.2e alarms=%s %s",
                low, high, lift / cycles, expected, capacity, account, relieved.kg, water, energy, seen, BoilerOperationTest.line(rig)));
        assertTrue(high <= VALVE * (1 + 1e-4) && low >= .97 * VALVE, "the drum holds at the valve's set: " + low + " to " + high);
        assertEquals(expected, lift / cycles, .15 * expected, "the valve relieves the duty's steam");
        assertTrue(lift / cycles < capacity, "under the valve's capacity");
        assertTrue(account <= 2 * capacity * C * (1 + 1e-9), "the RELIEF account within two cycles of the capacity: " + account);
        assertEquals(lift * C, relieved.kg, .05 * lift * C, "the outlet pipe took what the valve relieved");
        assertFalse(seen.contains(EquipmentAlarm.DRUM_PRESSURE_HIGH), "under P_high: " + seen);
        assertTrue(water <= 1e-9, "the water closes: " + water);
        assertTrue(energy <= 1e-9, "the energy closes: " + energy);
        BoilerOperationTest.sound(rig, "a relieving valve");
    }

    /**
     * An open valve (nothing piped to its outlet) vents to the air: the drum holds at its set, the RELIEF account stays empty,
     * and the steam leaves the world booked as destroyed; the unit's water and energy with the destroyed close over 50 cycles.
     */
    @Test
    void anOpenValveVentsToTheAir() {
        double[] heat = {0};
        var rig = rig(false, heat);
        var w = rig.w;
        w.runTo(6000);
        assertNull(w.registry.portOwner(BoilerCut.identity(rig.id, BoilerCut.Nozzle.RELIEF, true)), "no island holds the open outlet");
        int n = w.model.components().size(), iw = w.model.components().indexOf("Water");
        var bookings = new BoilerOperationTest.Bookings(n + 1 + w.model.tagModel().tagCount());
        bookings.read(rig);
        java.util.Arrays.fill(bookings.in, 0);
        java.util.Arrays.fill(bookings.out, 0);
        double[] start = BoilerOperationTest.held(rig);
        double given = heat[0], gone0 = w.ledger.snapshot().destroyed().moles()[iw], joule0 = w.ledger.snapshot().destroyed().totalEnergy();
        long from = w.ledger.onlineTick();
        double high = 0, lift = 0;
        // The cycles that run inside the window: the one standing at its start was booked before it.
        long last = w.boilers.operation().nextCycle(rig.id);
        int cycles = 0;
        while (w.ledger.onlineTick() < from + 50L * BoilerOperation.CYCLE_TICKS) {
            w.tick();
            bookings.read(rig);
            long cycle = w.boilers.operation().nextCycle(rig.id);
            if (cycle == last) continue;
            last = cycle;
            high = Math.max(high, rig.reading().pressure());
            lift += rig.reading().relief();
            cycles++;
        }
        double[] end = BoilerOperationTest.held(rig);
        given = heat[0] - given;
        double gone = w.ledger.snapshot().destroyed().moles()[iw] - gone0, joule = w.ledger.snapshot().destroyed().totalEnergy() - joule0;
        double C = w.model.time().seconds(BoilerOperation.CYCLE_TICKS), mw = BoilerOperationTest.table(w).molarMass();
        double water = Math.abs(end[iw] - start[iw] - bookings.in[iw] + bookings.out[iw] + gone) / bookings.in[iw];
        double energy = Math.abs(end[n] - start[n] - bookings.in[n] + bookings.out[n] - given + joule) / given;
        System.out.println(String.format(Locale.ROOT, "BOILER_RELIEF_OPEN high=%.0f lift=%.4f kg/s vented=%.3f kg water=%.2e energy=%.2e %s",
                high, lift / cycles, gone * mw, water, energy, BoilerOperationTest.line(rig)));
        assertTrue(lift > 0, "the valve lifts");
        assertTrue(high <= VALVE * (1 + 1e-4), "the drum holds at the valve's set: " + high);
        assertEquals(0, BoilerOperationTest.account(rig, BoilerCut.Nozzle.RELIEF), 0, "the open valve's account stays empty");
        assertEquals(lift * C, gone * mw, 1e-9 * lift * C, "what the valve relieved left the world as destroyed water");
        assertTrue(water <= 1e-9, "the water closes with what was vented: " + water);
        assertTrue(energy <= 1e-9, "the energy closes with what was vented: " + energy);
        BoilerOperationTest.sound(rig, "an open valve");
    }

    /** Removes unit {@code id}'s safety valve: its relief port and its set leave the registration. */
    static void unfit(EventPathWorld w, long id) {
        var record = w.registry.registrations().get(id);
        var ports = new ArrayList<>(record.device().ports());
        ports.removeIf(p -> p.role() == PhysicalFluidTopology.ConnectionRole.RELIEF);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(
                record.device().withPlacement(record.device().position(), ports), record.spec().withRelief(0, null), record.revision() + 1))), w.ledger.nextIdentity(), null);
    }

    /**
     * A valve removed after a lift (the review of batch 2026-12-09-boiler-revision): what its RELIEF account held when the
     * valve left is never stranded. No island holds the outlet any more, so at the next cycle the account goes to the air,
     * booked as destroyed, with no valve fitted: the account reads 0 and the destroyed water gains exactly what it held.
     */
    @Test
    void aValveRemovedAfterALiftLeavesNoSteamOnItsAccount() {
        double[] heat = {0};
        var rig = rig(true, heat);
        var w = rig.w;
        w.runTo(6000);
        int iw = w.model.components().indexOf("Water");
        double mw = BoilerOperationTest.table(w).molarMass();
        // At a tick where the account holds steam the valve relieved.
        long stop = w.ledger.onlineTick() + 10L * BoilerOperation.CYCLE_TICKS;
        while (BoilerOperationTest.account(rig, BoilerCut.Nozzle.RELIEF) <= 0 && w.ledger.onlineTick() < stop) w.tick();
        assertTrue(BoilerOperationTest.account(rig, BoilerCut.Nozzle.RELIEF) > 0, "the lifting valve's account holds steam");
        double gone0 = w.ledger.snapshot().destroyed().moles()[iw];
        unfit(w, rig.id);
        double held = 0;
        long from = w.ledger.onlineTick();
        while (w.ledger.onlineTick() < from + 3L * BoilerOperation.CYCLE_TICKS) {
            double a = BoilerOperationTest.account(rig, BoilerCut.Nozzle.RELIEF);
            if (a > 0) held = a;
            w.tick();
        }
        double left = BoilerOperationTest.account(rig, BoilerCut.Nozzle.RELIEF), gone = (w.ledger.snapshot().destroyed().moles()[iw] - gone0) * mw;
        System.out.println(String.format(Locale.ROOT, "BOILER_RELIEF_REMOVED held=%.4f kg left=%.4f kg vented=%.4f kg relief=%.4f %s",
                held, left, gone, rig.reading().relief(), BoilerOperationTest.line(rig)));
        assertNull(w.registry.portOwner(BoilerCut.identity(rig.id, BoilerCut.Nozzle.RELIEF, true)), "no island holds the removed valve's outlet");
        assertNull(w.registry.registrations().get(rig.id).device().reliefPort(), "the valve is gone");
        assertTrue(held > 0, "the account held steam when the valve left");
        assertEquals(0, left, 0, "nothing stays on the RELIEF account");
        assertEquals(held, gone, 1e-9 * held, "what it held left the world as destroyed water");
        assertEquals(0, rig.reading().relief(), 0, "no valve, no lift");
    }

    /**
     * A fired drum over its valve's set (the review of batch 2026-12-09-boiler-revision): a solid drum at 11 bar under a shut
     * header, its burners on, its open valve at 10.8 bar (over the drum's 10.2 bar set, under P_high 11.22 bar). The valve
     * lifts and takes it down to its set; the firing law counts the relieved steam with the outflow, so the burners replace
     * what the valve takes only as far as the drum stands under its own set, never feeding the lift: the drum is held at the
     * lift pressure and the valve closes. The unit's water and energy close with the heat given and the destroyed steam.
     */
    @Test
    void aFiredDrumOverItsValvesSetIsHeldAtTheLiftPressure() {
        var h = BoilerOperationTest.heated(BoilerOperationTest.LARGE, 0, Set.of(), FluidDeviceSpec.Heater.SOLID, true);
        var rig = h.rig();
        var w = rig.w;
        BoilerOperationTest.prefill(w, rig.id, BoilerOperationTest.LARGE, 11e5, BoilerOperationTest.TDS, 2000e-6);
        double[] gave = {0};
        w.boilers.operation().heat(BoilerOperationTest.counted(h.heaters(), gave));
        fit(w, rig.id, VALVE, false);
        int n = w.model.components().size(), iw = w.model.components().indexOf("Water");
        var bookings = new BoilerOperationTest.Bookings(n + 1 + w.model.tagModel().tagCount());
        bookings.read(rig);
        java.util.Arrays.fill(bookings.in, 0);
        java.util.Arrays.fill(bookings.out, 0);
        double[] start = BoilerOperationTest.held(rig);
        double given = gave[0], gone0 = w.ledger.snapshot().destroyed().moles()[iw], joule0 = w.ledger.snapshot().destroyed().totalEnergy();
        long from = w.ledger.onlineTick(), last = w.boilers.operation().nextCycle(rig.id);
        double lift = 0, firing = 0, liftFiring = 0, highAfter = 0, lowAfter = Double.POSITIVE_INFINITY;
        int cycles = 0, lifting = 0, lastLift = -1;
        Set<EquipmentAlarm> seen = EnumSet.noneOf(EquipmentAlarm.class);
        StringBuilder trace = new StringBuilder();
        while (w.ledger.onlineTick() < from + 60L * BoilerOperation.CYCLE_TICKS) {
            w.tick();
            bookings.read(rig);
            long cycle = w.boilers.operation().nextCycle(rig.id);
            if (cycle == last) continue;
            last = cycle;
            var r = rig.reading();
            if (r == null) continue;
            cycles++;
            seen.addAll(r.alarms());
            lift += r.relief();
            firing += r.firing();
            if (r.relief() > 0) {lifting++; lastLift = cycles; liftFiring += r.firing();}
            if (cycles <= 12) trace.append(String.format(Locale.ROOT, " [%.0f %.3f %.0f]", r.pressure(), r.relief(), r.firing()));
            if (lastLift >= 0 && cycles > lastLift) {highAfter = Math.max(highAfter, r.pressure()); lowAfter = Math.min(lowAfter, r.pressure());}
        }
        double[] end = BoilerOperationTest.held(rig);
        given = gave[0] - given;
        double gone = w.ledger.snapshot().destroyed().moles()[iw] - gone0, joule = w.ledger.snapshot().destroyed().totalEnergy() - joule0;
        double C = w.model.time().seconds(BoilerOperation.CYCLE_TICKS), mw = BoilerOperationTest.table(w).molarMass();
        double water = Math.abs(end[iw] - start[iw] - bookings.in[iw] + bookings.out[iw] + gone) / Math.max(1e-9, start[iw]);
        double energy = Math.abs(end[n] - start[n] - bookings.in[n] + bookings.out[n] - given + joule) / Math.max(1, Math.abs(start[n]));
        System.out.println(String.format(Locale.ROOT, "BOILER_RELIEF_FIRED cycles=%d lifting=%d last lift at %d lift=%.3f kg firing while lifting=%.0f W mean firing=%.0f W after the lift %.0f to %.0f Pa vented=%.3f kg water=%.2e energy=%.2e alarms=%s trace[p relief firing]:%s",
                cycles, lifting, lastLift, lift * C, lifting > 0 ? liftFiring / lifting : 0, firing / cycles, lowAfter, highAfter, gone * mw, water, energy, seen, trace));
        assertTrue(lifting > 0, "the valve lifts the drum over its set");
        assertTrue(lastLift < cycles - 10, "the lift ends: the burners never feed it (last lift at cycle " + lastLift + " of " + cycles + ")");
        assertTrue(highAfter <= VALVE * (1 + 1e-4), "held at the lift pressure, never over it: " + highAfter);
        assertTrue(lowAfter >= BoilerOperationTest.SET * (1 - 1e-3), "held at or over its own set: " + lowAfter);
        assertFalse(seen.contains(EquipmentAlarm.DRUM_PRESSURE_HIGH), "under P_high: " + seen);
        assertEquals(lift * C, gone * mw, 1e-9 * lift * C, "what the valve relieved left the world as destroyed water");
        assertTrue(water <= 1e-9, "the water closes: " + water);
        assertTrue(energy <= 1e-9, "the energy closes: " + energy);
    }

    /**
     * A kettle's valve is its shell's (D4): its structure binds the tube side's identity at its fluid cell, so the accessory's
     * host is the tube side; {@code Placement.reliefHost} gives the shell's pool record for it. Fitted there, under a shut
     * header with its valve at 10.8 bar, the kettle in steam service holds at the valve's set (its tubes' duty takes it there,
     * under P_high where the tubes would take less), and the valve relieves through its pipe; nothing holds.
     */
    @Test
    void aKettlesValveIsItsShellsAndLifts() {
        var rig = KettleSteamTest.rig(10.2e5, HeatUnit.Control.OFF, false, false, 0);
        var w = rig.w;
        var regs = w.registry.registrations();
        assertEquals(rig.shell, Placement.reliefHost(regs, rig.tubes).device().id(), "the tube side's valve is the shell's");
        assertEquals(rig.shell, Placement.reliefHost(regs, rig.shell).device().id(), "the shell's is its own");
        assertNull(Placement.reliefHost(regs, 987654321L), "no registration, no host");
        fit(w, Placement.reliefHost(regs, rig.tubes).device().id(), VALVE, true);
        KettleSteamTest.run(rig, 40);
        var r = rig.reading();
        double lift = 0;
        for (var reading : KettleSteamTest.last(rig, 10)) lift += reading.relief();
        System.out.println("BOILER_RELIEF_KETTLE lift=" + lift / 10 + " P=" + r.pressure() + " alarms=" + r.alarms());
        assertTrue(lift > 0, "the kettle's valve lifts");
        assertTrue(r.pressure() <= VALVE * (1 + 1e-4) && r.pressure() >= .97 * VALVE, "the kettle holds at its valve's set: " + r.pressure());
        KettleSteamTest.sound(rig, "a kettle's valve");
    }
}
