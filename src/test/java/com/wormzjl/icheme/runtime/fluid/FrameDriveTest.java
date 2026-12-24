package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;
import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.equipment.MachineDuty;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.machine.ShaftNetwork;
import com.wormzjl.icheme.science.machine.ShaftTrain;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A piston compressor on a motor whose supply is short (batch 2026-12-23-test-world-hydroprocessing): the hydrocracker's compressor drew its suction from
 * 130 to 45 bar, its pressure ratio's own limit, sped up to one and a half times its rated speed and took three times its motor's rating.
 */
class FrameDriveTest {
    private static final int Y = 64;
    private static final double SUPPLY = 20e5, DISCHARGE = 22e5, DISPLACEMENT = .05, SET = .04, RATED = 20e3, RPM = 600, BORE = .1, HEADER = 23e5, GEAR = 6e3;

    /** What turns the compressor: a motor; one with an idle Create shaft on its line; one through a gearbox rated {@link #GEAR}; a creative motor. */
    private enum Train { MOTOR, SHARED, GEARED, CREATIVE }

    private static ShaftUnit.Settings speed(double powerLimit) {
        return new ShaftUnit.Settings(true, ShaftTrain.Mode.SPEED, 0, powerLimit, 0);
    }

    private static PhysicalFluidTopology.Position at(int x) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, Y, 0);
    }

    private static PhysicalFluidTopology.Position shaft(int x) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, Y, 40);
    }

    /** Nitrogen at 20 bar through a metering valve to a frame that lifts it to 22 bar, its motor told to hold its flow. */
    private static final class Rig {
        final EventPathWorld w = new EventPathWorld();
        final long valve, compressor, motor;
        final ShaftTrains trains;
        double flow, power, suction, discharge;

        Rig(double supply) {
            this(supply, Train.MOTOR, new ShaftUnit.Settings(true, ShaftTrain.Mode.REGULATE_FLOW, 0, 0, 0), false);
        }

        /** {@code settings}: the driver's; {@code thin}: whether a wide open valve, before which the line has a node, and four thin pipes lead to the void, so the discharge pressure follows the flow. */
        Rig(double supply, Train train, ShaftUnit.Settings settings, boolean thin) {
            w.runTo(100);
            var gas = new FluidDeviceSpec(1, 298.15, SUPPLY, FluidDeviceSpec.nitrogen(w.catalog).composition());
            w.place(0, Y, 0, Kind.GENERATOR, EAST, gas, BORE);
            w.place(1, Y, 0, Kind.PIPE, EAST, BORE);
            valve = w.place(2, Y, 0, Kind.VALVE, EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, supply, new UUID(8, 1), 1), null, BORE);
            w.place(3, Y, 0, Kind.PIPE, EAST, BORE);
            compressor = w.ledger.nextIdentity();
            var ports = List.of(new PhysicalFluidTopology.Port(at(4), WEST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.SUCTION),
                    new PhysicalFluidTopology.Port(at(5), EAST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.DISCHARGE));
            var device = PhysicalFluidTopology.Device.builder(compressor, at(4), Kind.COMPRESSOR, EAST, new PipeResistance.Geometry(1, BORE, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0),
                    new FlowControl.Compressor(DISPLACEMENT, 3, true, SET, HEADER)).ports(ports).build();
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(compressor, new WorldTopologyLedger.Registration(device, gas, 0))), compressor + 1, null);
            w.place(6, Y, 0, Kind.PIPE, EAST, BORE);
            if (thin) w.place(7, Y, 0, Kind.VALVE, EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 9, new UUID(8, 2), 1), null, BORE);
            for (int x = 8; thin && x < 12; x++) w.place(x, Y, 0, Kind.PIPE, EAST, .025);
            w.place(thin ? 12 : 7, Y, 0, Kind.VOID, EAST, new FluidDeviceSpec(1, 298.15, DISCHARGE, gas.composition()), BORE);
            motor = w.ledger.reserve(5);
            var fixed = MachineDuty.Drive.FIXED;
            var none = ShaftTrain.Trip.NONE;
            w.ledger.shaft(train == Train.CREATIVE
                    ? new ShaftUnit(motor, ShaftNetwork.Kind.CREATIVE_MOTOR, shaft(0), 0, List.of(new ShaftUnit.End(shaft(0), 1, 0, 0, true)), 0, 0, 0, 0, fixed, settings, none, null)
                    : new ShaftUnit(motor, ShaftNetwork.Kind.MOTOR, shaft(0), 0, List.of(new ShaftUnit.End(shaft(0), 1, 0, 0, true)), 0, RATED, RPM, 8,
                            MachineDuty.Drive.VARIABLE, settings, none, null));
            // The line runs along x: the driver, a shaft, a gearbox and a second shaft where there is one, the compressor.
            w.ledger.shaft(ShaftUnit.shaft(motor + 1, shaft(1), 0));
            int at = 2;
            if (train == Train.GEARED) {
                w.ledger.shaft(new ShaftUnit(motor + 3, ShaftNetwork.Kind.GEARBOX, shaft(2), 0, List.of(new ShaftUnit.End(shaft(2), -1, 0, 0, false), new ShaftUnit.End(shaft(2), 1, 0, 0, true)), 0, GEAR, 0, 0, fixed,
                        new ShaftUnit.Settings(true, ShaftTrain.Mode.SPEED, 0, 0, 1), none, null));
                w.ledger.shaft(ShaftUnit.shaft(motor + 4, shaft(3), 0));
                at = 4;
            }
            w.ledger.shaft(new ShaftUnit(motor + 2, ShaftNetwork.Kind.CASING, shaft(at), 0, List.of(new ShaftUnit.End(shaft(at), -1, 0, 0, false)), compressor, 0, RPM, 0, fixed, ShaftUnit.Settings.DEFAULT, none, null));
            trains = new ShaftTrains(w.ledger, w.registry::owner, w.coordinator);
            w.coordinator.shafts(trains);
            trains.host(new ShaftTrains.Host() {
                @Override public void edit(long at, FlowControl.ControlValve control) {
                }

                @Override public UUID speedSensor(long turbine) {
                    return null;
                }

                @Override public void resize(PhysicalFluidTopology.Position at, int pixels) {
                }

                @Override public Set<Long> linked(long of) {
                    return Set.of(compressor);
                }
            });
        }

        void supply(double massFlow) {
            var was = w.registry.registrations().get(valve);
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(valve, new WorldTopologyLedger.Registration(
                    was.device().withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, massFlow, new UUID(8, 1), 1)), was.spec(), was.revision() + 1))), w.ledger.nextIdentity(), null);
        }

        void read(String label) {
            var last = w.coordinator.observe(w.registry.owner(compressor)).lastResult().orElseThrow();
            var graph = last.graph();
            for (int e = 0; e < graph.pipes().size(); e++) {
                if (!(graph.pipes().get(e).control() instanceof FlowControl.Compressor c)) continue;
                flow = last.averageMassFlows()[e];
                suction = graph.reservoirs().get(graph.pipes().get(e).first()).state().pressure();
                discharge = graph.reservoirs().get(graph.pipes().get(e).second()).state().pressure();
                System.out.printf(Locale.ROOT, "FRAME_DRIVE %s flow=%.4f kg/s suction=%.3f bar displacement=%.5f limit=%.0f W", label, flow, suction / 1e5, c.requestedVolumeFlow(), c.power());
            }
            var view = trains.view(motor);
            power = view.demand();
            System.out.printf(Locale.ROOT, " power=%.0f W speed=%.2f rpm discharge=%.3f bar %s%n", power, view.speed(), discharge / 1e5, view.status());
        }

        void cycles(int cycles, String label) {
            for (int i = 0; i < cycles; i++) {
                w.runTo(w.ledger.onlineTick() + 100);
                read(label);
            }
            assertTrue(w.held.isEmpty(), label + ": no held island: " + w.held);
        }

        /** Runs {@code cycles} cycles; at none of them does the motor give more than it has. */
        void run(int cycles, String label) {
            for (int i = 0; i < cycles; i++) {
                w.runTo(w.ledger.onlineTick() + 100);
                read(label);
                assertTrue(power <= RATED * trains.view(motor).speed() / RPM * (1 + 1e-6) + 1, label + ": the motor gives what it has: " + power);
            }
            assertTrue(w.held.isEmpty(), label + ": no held island: " + w.held);
        }
    }

    /** A third of the flow it is set to: its line falls to where its motor can no longer turn it, not to its pressure ratio, at the speed its flow asks. */
    @Test
    void aFrameOnAShortSupplyStopsWhereItsMotorStalls() {
        var rig = new Rig(.3);
        rig.run(20, "short");
        assertEquals(.3, rig.flow, 3e-3, "it passes what comes");
        assertTrue(rig.suction > 18e5 && rig.suction < 20e5, "its line stands where the motor stalls, far above 22/3 bar: " + rig.suction);
        assertEquals(SET / DISPLACEMENT * RPM, rig.trains.view(rig.motor).speed(), 5, "no faster than its flow asks");
        assertEquals("CURRENT LIMITED", rig.trains.view(rig.motor).status());
        // The supply returns, and the flow with it.
        rig.supply(3);
        rig.run(20, "supplied");
        assertEquals("RUNNING", rig.trains.view(rig.motor).status());
        assertTrue(rig.suction > 19.5e5, "the line is back: " + rig.suction);
        assertTrue(rig.flow > .85, "its whole flow: " + rig.flow);
    }

    /** A machine beside it that takes no load leaves it the whole motor: an even share, half of it, could not open it. */
    @Test
    void aMachineAtNoLoadLeavesTheFrameTheWholeMotor() {
        var rig = new Rig(3, Train.SHARED, new ShaftUnit.Settings(true, ShaftTrain.Mode.REGULATE_FLOW, 0, 0, 0), false);
        rig.trains.queue(new ShaftTrains.CreateInput(shaft(1), 0, 0, 0, true));
        rig.trains.apply();
        rig.run(12, "shared");
        assertTrue(rig.power > .5 * RATED * rig.trains.view(rig.motor).speed() / RPM, "it takes more than half of what the motor gives: " + rig.power);
        assertTrue(rig.flow > .85, "its whole flow: " + rig.flow);
        assertEquals("RUNNING", rig.trains.view(rig.motor).status());
    }

    /** A driver short of power, and a gearbox under its load, slow the frame until its load fits: slower it turns against the same rise, with less flow. */
    @Test
    void aLimitOfPowerSlowsTheFrame() {
        double needed = DISPLACEMENT * 1e5 * 1.95 / .78;
        for (var train : List.of(Train.CREATIVE, Train.GEARED)) {
            var rig = new Rig(3, train, speed(train == Train.CREATIVE ? GEAR : 0), false);
            rig.cycles(40, train.name());
            assertEquals(GEAR, rig.power, .03 * GEAR, train + ": it takes the limit");
            assertEquals(GEAR / needed * RPM, rig.trains.view(rig.motor).speed(), .1 * RPM, train + ": at the speed that asks for it");
            assertTrue(rig.flow > .4, train + ": and gives that share of its flow: " + rig.flow);
        }
    }

    /** A motor at its limit whose limit is raised turns the frame again, though its speed never moved and its island was at rest. */
    @Test
    void aRaisedLimitWakesAStalledFrame() {
        var rig = new Rig(3, Train.MOTOR, speed(8e3), false);
        rig.run(40, "limited");
        assertEquals("CURRENT LIMITED", rig.trains.view(rig.motor).status());
        assertEquals(0, rig.flow, 1e-9, "8 kW do not turn it against 22 bar");
        rig.trains.queue(new ShaftTrains.Configure(rig.motor, speed(0)));
        rig.trains.apply();
        rig.run(4, "raised");
        assertTrue(rig.flow > 1, "its whole flow: " + rig.flow);
        assertEquals("RUNNING", rig.trains.view(rig.motor).status());
    }

    /** On its discharge pressure a frame finds the speed that holds it against its line, speeds up while its supply is short, and holds it again when the supply is back. */
    @Test
    void aFrameHoldsItsDischargePressure() {
        var rig = new Rig(3, Train.MOTOR, new ShaftUnit.Settings(true, ShaftTrain.Mode.REGULATE_PRESSURE, 0, 0, 0), true);
        rig.cycles(20, "pressure");
        assertEquals(HEADER, rig.discharge, .005 * HEADER);
        double speed = rig.trains.view(rig.motor).speed();
        assertTrue(speed > .2 * RPM && speed < .95 * RPM, "at the speed its line asks for: " + speed);
        rig.supply(.3);
        rig.cycles(10, "short");
        assertTrue(rig.trains.view(rig.motor).speed() > speed, "its pressure is short, so it speeds up");
        rig.supply(3);
        rig.cycles(20, "supplied");
        assertEquals(HEADER, rig.discharge, .005 * HEADER, "it holds its pressure again");
        assertEquals(speed, rig.trains.view(rig.motor).speed(), .02 * RPM);
    }

    /** The law itself: a machine's work never passes its driver's power, at nine tenths of it the machine gives its displacement, and a strong driver changes nothing. */
    @Test
    void theLawGivesNoMoreThanTheDriver() {
        double q = .05, power = 20e3, k = 1.4, density = 22.6;
        var free = new FlowControl.Compressor(q, 3, true, 0, 0);
        var driven = free.withDisplacement(q, power);
        for (double suction = 5e5; suction <= 40e5; suction += 2.5e5) {
            double limit = driven.riseLimit(density, suction, density, k), most = 0;
            assertTrue(limit <= free.riseLimit(density, suction, density, k));
            for (int i = 0; i <= 1000; i++) {
                double u = i / 1000., rise = driven.lawRise(u * q, density, suction, density, k);
                if (rise < 0) continue;
                double work = driven.power(u * q * density, rise, density, suction, k);
                most = Math.max(most, work);
                assertTrue(work <= power * (1 + 1e-9), "work " + work + " at " + u + " of the displacement on " + suction + " Pa");
            }
            if (limit < free.riseLimit(density, suction, density, k)) assertTrue(most > .95 * power, "and nearly all of it is there: " + most);
        }
        // Its row falls with its line: at no flow on the way down from rest, and where the driver does not bind it is the row without one.
        for (double suction = 5e5; suction <= 40e5; suction += 2.5e5) {
            assertEquals(free.lawResidual(0, 0, density, suction, density, k), driven.lawResidual(0, 0, density, suction, density, k), 1e-3 * suction);
            assertTrue(-driven.lawResidual(0, 0, density, suction, density, k) < -driven.lawResidual(0, 0, density, suction + 1e5, density, k), "it grows as the suction falls to " + suction);
        }
        var strong = free.withDisplacement(q, 1e9);
        assertEquals(free.lawRise(.03, density, 20e5, density, k), strong.lawRise(.03, density, 20e5, density, k), 0);
        assertEquals(free.lawResidual(.03, 2e5, density, 20e5, density, k), strong.lawResidual(.03, 2e5, density, 20e5, density, k), 0);
    }
}
