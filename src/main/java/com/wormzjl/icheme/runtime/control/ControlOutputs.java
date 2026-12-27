package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.machine.ShaftNetwork;
import com.wormzjl.icheme.science.plant.column.Setpoints;

import java.util.ArrayList;
import java.util.List;

/**
 * The handle catalog (batch 2026-12-01-control-system, CONTROL_SYSTEM_PLAN.md section 4), beside {@link BuiltInInputs}: what
 * each host offers a controller, and the handle a controller's settings mean today.
 */
final class ControlOutputs {
    private ControlOutputs() {}

    /** The handles host {@code host} offers. */
    static List<ControlOutput> channels(FluidWorldAuthority world, ControlHosts hosts, long host) {
        var record = world.registrations().get(host);
        if (record == null) {
            // A shaft unit is a host of its own (brief 8): its handles, no fluid device's.
            var unit = world.shafts().unit(host);
            if (unit != null) return drive(host, unit.kind());
        }
        var device = record == null ? null : record.device();
        boolean refluxes = device != null && device.stillPot() && world.stills().refluxes(host);
        // A heat side or an in-line mover that a column or a ratio works (brief 9: world.controlReserved) offers none; a mover
        // that is a shaft unit's casing is its drive's.
        boolean served = device != null && (device.heat() != null || device.control() instanceof FlowControl.Mover);
        var master = hosts.columnMaster(host);
        long unit = world.columnLoop(host, master);
        var out = channels(host, device, refluxes, unit != 0,
                served && world.controlReserved(host), device != null && world.shafts().unitOf(host), sets(world, record, hosts.unitRecord(host, record), master, unit));
        var column = master != null ? world.column(master) : null;
        long own = column != null ? column.id() : unit;
        return own == 0 ? out : inService(out, world.columnOverhead(own));
    }

    /**
     * What of {@code out} a column with {@code overhead} offers: one that returns all of its condensate has no reflux ratio to set. An
     * absorber has no set of its own to offer: its gas inlet takes what its line gives, and a loop on its solvent works a valve in
     * the solvent's line.
     */
    static List<ControlOutput> inService(List<ControlOutput> out, com.wormzjl.icheme.science.equipment.Overhead overhead) {
        return switch (overhead) {
            case REFLUX_RATIO -> out;
            case RETURNS_ALL -> out.stream().filter(o -> o.kind() != ControlOutput.Kind.COLUMN_REFLUX).toList();
            case NONE -> out.stream().filter(o -> o.kind() != ControlOutput.Kind.COLUMN_REFLUX && o.kind() != ControlOutput.Kind.COLUMN_CONDENSER && o.kind() != ControlOutput.Kind.COLUMN_FEED).toList();
        };
    }

    /**
     * The set points host {@code host} offers beside its devices' (control system brief 17, 4.1): a running column's, the
     * column whose host it is ({@code master}, null for none) or whose feed valve it is ({@code unit}, 0 for none); a
     * converter's on its vessel; a desalter's on a vessel with its built-in valves.
     */
    private static Sets sets(FluidWorldAuthority world, com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.Registration record,
                             com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.Registration cut, PhysicalFluidTopology.Position master, long unit) {
        // A column's host (its master) or its feed valve (the column loop's unit): both offer its set points (brief 17, step 3).
        var column = master != null ? world.column(master) : unit != 0 ? world.columnUnit(unit) : null;
        long host = record == null ? 0 : record.device().id();
        return new Sets(column != null && column.running() ? column.setpoints() : null,
                host != 0 && world.converters().unit(host) != null && !world.converters().unit(host).hopper(), record != null && record.spec().desalterControls(),
                // A boiler's, a tower's, a reactor's and an adsorber set's on their equipment's host, whichever node holds the unit (ControlHosts.unitRecord).
                boiler(cut), com.wormzjl.icheme.runtime.fluid.TowerCut.tower(cut), com.wormzjl.icheme.runtime.fluid.ReactorCut.facts(cut), com.wormzjl.icheme.runtime.fluid.PurifierCut.cut(cut));
    }

    /**
     * What set points a host offers beside its devices' handles (brief 17): a running column's {@code column} set points (null
     * for none), a converter's run and rate, a desalter's four, a boiler's two, a tower's one; and a trickle-bed reactor's
     * quench flow sets, one for each distributor that injects ({@code reactor}, its facts; null for none); an adsorber set's four
     * ({@code adsorber}).
     */
    record Sets(Setpoints column, boolean converter, boolean desalter, boolean boiler, boolean tower, com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Reactor reactor, boolean adsorber) {
        static final Sets NONE = new Sets(null, false, false);
        /** No boiler's, tower's or reactor's set points. */
        Sets(Setpoints column, boolean converter, boolean desalter) {
            this(column, converter, desalter, false, false);
        }

        /** No reactor's set points. */
        Sets(Setpoints column, boolean converter, boolean desalter, boolean boiler, boolean tower) {
            this(column, converter, desalter, boiler, tower, null);
        }

        /** No adsorber set's settings. */
        Sets(Setpoints column, boolean converter, boolean desalter, boolean boiler, boolean tower, com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Reactor reactor) {
            this(column, converter, desalter, boiler, tower, reactor, false);
        }
    }

    /**
     * Whether {@code record} is a boiler unit's drum (steam generation batch, plan 3.9): a fired or electric drum, a kettle in
     * steam service or a shell boiler, one handle set for all three.
     */
    private static boolean boiler(com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.Registration record) {
        return record != null && record.spec().boiler() != null;
    }

    /**
     * The handles host {@code host} has, whoever works them (brief 14, 6.4: the console's Outputs): as {@link #channels(FluidWorldAuthority,
     * ControlHosts, long)}, but a heat side or an in-line mover a column or a ratio works still lists its handles.
     */
    static List<ControlOutput> offered(FluidWorldAuthority world, ControlHosts hosts, long host) {
        var record = world.registrations().get(host);
        if (record == null) {
            var unit = world.shafts().unit(host);
            return unit != null ? drive(host, unit.kind()) : List.of();
        }
        var device = record.device();
        var master = hosts.columnMaster(host);
        long unit = world.columnLoop(host, master);
        return channels(host, device, device.stillPot() && world.stills().refluxes(host), unit != 0,
                false, world.shafts().unitOf(host), sets(world, record, hosts.unitRecord(host, record), master, unit));
    }

    /**
     * The handles of shaft unit {@code host} of kind {@code kind} (brief 8): a driver's run and set speed (a motor, a creative
     * motor, a steam turbine, a combustion engine, a gas turbine), and a motor's and a creative motor's casing flow and
     * discharge pressure; a generator's run and power; none for a shaft, a gearbox, a casing or a Create coupling.
     */
    static List<ControlOutput> drive(long host, ShaftNetwork.Kind kind) {
        return switch (kind) {
            case MOTOR, CREATIVE_MOTOR -> List.of(ControlOutput.of(host, ControlOutput.Kind.DRIVE_RUN), ControlOutput.of(host, ControlOutput.Kind.DRIVE_SPEED),
                    ControlOutput.of(host, ControlOutput.Kind.DRIVE_FLOW), ControlOutput.of(host, ControlOutput.Kind.DRIVE_PRESSURE));
            case STEAM_TURBINE, COMBUSTION_ENGINE, GAS_TURBINE ->
                    List.of(ControlOutput.of(host, ControlOutput.Kind.DRIVE_RUN), ControlOutput.of(host, ControlOutput.Kind.DRIVE_SPEED));
            case GENERATOR -> List.of(ControlOutput.of(host, ControlOutput.Kind.GENERATOR_RUN), ControlOutput.of(host, ControlOutput.Kind.GENERATOR_POWER));
            case SHAFT, GEARBOX, CASING, CREATE_COUPLING -> List.of();
        };
    }

    /**
     * The handles of host {@code host}, registered as {@code device} (null for none): a control valve's flow and pressure (an
     * automated shutoff valve's switch; none for a valve its equipment works), a diverter's outlet, a controllable heat side's
     * outlet temperature, a still's firing and, where it has a reflux valve ({@code refluxes}), its reflux ratio, and a
     * running column's feed rate where it is a column's host or feed valve ({@code column}).
     */
    static List<ControlOutput> channels(long host, PhysicalFluidTopology.Device device, boolean refluxes, boolean column) {
        return channels(host, device, refluxes, column, false, false);
    }

    /**
     * The same, where a heat side or an in-line mover is {@code reserved} (a column or a ratio works it: no handle) and where the
     * device is a shaft unit's casing ({@code shaftUnit}: a mover there is its drive's). A heat side with an actuator a
     * controller may work ({@link BuiltInHosts#heat}) offers its outlet temperature, its duty and its effort (brief 9); an
     * in-line pump or compressor ({@link BuiltInHosts#mover}) its run and its set flow.
     */
    static List<ControlOutput> channels(long host, PhysicalFluidTopology.Device device, boolean refluxes, boolean column,
                                        boolean reserved, boolean shaftUnit) {
        return channels(host, device, refluxes, column, reserved, shaftUnit, Sets.NONE);
    }

    /**
     * The same, with the set points {@code sets} the host offers (brief 17, 4.1): after a column's feed rate its condenser
     * temperature, its reflux ratio, its reboiler duty where it has a reboiler (as its Operation tab shows the entry), and each
     * steam inlet, side draw and pumparound its set points hold, numbered from 1; a converter's run and rate; a desalter's
     * pressure, interface height, feed rate and wash ratio.
     */
    static List<ControlOutput> channels(long host, PhysicalFluidTopology.Device device, boolean refluxes, boolean column,
                                        boolean reserved, boolean shaftUnit, Sets sets) {
        var out = new ArrayList<ControlOutput>();
        if (device != null) {
            if (device.control() instanceof FlowControl.ControlValve valve) {
                if (valve.onOffValve()) out.add(ControlOutput.of(host, ControlOutput.Kind.VALVE_SWITCH));
                else if (!valve.source().planned())
                    for (var kind : List.of(ControlOutput.Kind.VALVE_MASS_FLOW, ControlOutput.Kind.VALVE_VOLUME_FLOW,
                            ControlOutput.Kind.VALVE_PRESSURE))
                        out.add(ControlOutput.of(host, kind));
            }
            if (device.kind() == TopologyCompiler.Kind.DIVERTER_VALVE) out.add(ControlOutput.of(host, ControlOutput.Kind.DIVERTER_OUTLET));
            if (!reserved && BuiltInHosts.heat(device.heat()))
                for (var kind : List.of(ControlOutput.Kind.HEAT_OUTLET, ControlOutput.Kind.HEAT_EFFORT))
                    out.add(ControlOutput.of(host, kind));
            if (!reserved && BuiltInHosts.mover(device.control(), !device.ports().isEmpty(), shaftUnit)) {
                out.add(ControlOutput.of(host, ControlOutput.Kind.MOVER_RUN));
                out.add(ControlOutput.of(host, ControlOutput.Kind.MOVER_FLOW));
            }
            if (device.stillPot()) {
                out.add(ControlOutput.of(host, ControlOutput.Kind.STILL_FIRING));
                if (refluxes) out.add(ControlOutput.of(host, ControlOutput.Kind.STILL_REFLUX));
            }
        }
        if (column) out.add(ControlOutput.of(host, ControlOutput.Kind.COLUMN_FEED));
        var s = sets.column();
        if (column && s != null) {
            out.add(ControlOutput.of(host, ControlOutput.Kind.COLUMN_CONDENSER));
            out.add(ControlOutput.of(host, ControlOutput.Kind.COLUMN_REFLUX));
            if (s.reboilerPerFeed() != 0) out.add(ControlOutput.of(host, ControlOutput.Kind.COLUMN_REBOILER));
            for (int j = 1; j <= s.steamPerFeed().length; j++) out.add(ControlOutput.of(host, ControlOutput.Kind.COLUMN_STEAM, j));
            for (int j = 1; j <= s.drawsPerFeed().length; j++) out.add(ControlOutput.of(host, ControlOutput.Kind.COLUMN_DRAW, j));
            for (int j = 1; j <= s.pumparoundsPerFeed().length; j++) out.add(ControlOutput.of(host, ControlOutput.Kind.COLUMN_PUMPAROUND, j));
        }
        if (sets.converter()) {
            out.add(ControlOutput.of(host, ControlOutput.Kind.CONVERTER_RUN));
            out.add(ControlOutput.of(host, ControlOutput.Kind.CONVERTER_RATE));
        }
        if (sets.desalter())
            for (var kind : List.of(ControlOutput.Kind.DESALTER_PRESSURE, ControlOutput.Kind.DESALTER_INTERFACE,
                    ControlOutput.Kind.DESALTER_FEED, ControlOutput.Kind.DESALTER_RATIO))
                out.add(ControlOutput.of(host, kind));
        // A boiler's drum set and blowdown target (steam generation, plan 3.9).
        if (sets.boiler()) {
            out.add(ControlOutput.of(host, ControlOutput.Kind.BOILER_PRESSURE));
            out.add(ControlOutput.of(host, ControlOutput.Kind.BOILER_TDS));
        }
        // A cooling tower's blowdown target (plan 3.8).
        if (sets.tower()) out.add(ControlOutput.of(host, ControlOutput.Kind.TOWER_TDS));
        // A trickle-bed reactor's quench flow sets: one for each distributor that injects, numbered by its place from
        // the top (the distributor under zone k + 1 is k + 1; one that does not inject has no valve and its number is skipped).
        // Its pages' valve tags (FV-n, ReactorColumn.Input.valves) and its sets' index carry the same number.
        var reactor = sets.reactor();
        if (reactor != null)
            for (int k = 0; k < reactor.zones() - 1; k++)
                if (reactor.injects(k)) out.add(ControlOutput.of(host, ControlOutput.Kind.REACTOR_QUENCH, k + 1));
        // An adsorber set's sequencer (batch 2026-12-25-pressure-swing-adsorption, W3). Its two pressures are its ports' and have no plan.
        if (sets.adsorber())
            for (var kind : List.of(ControlOutput.Kind.ADSORBER_STEP_TIME, ControlOutput.Kind.ADSORBER_STEP_FEED,
                    ControlOutput.Kind.ADSORBER_PURGE, ControlOutput.Kind.ADSORBER_RUN))
                out.add(ControlOutput.of(host, kind));
        return List.copyOf(out);
    }

    /**
     * The handle settings {@code s} mean, by the branches {@code ControlLaw} takes and in its order: a column loop's feed
     * ({@code unit} its column unit, 0 for none); then on the output's {@code device} an automated shutoff valve's switch; a
     * still's firing (action INLET) or reflux (OUTLET); a diverter's outlet; on a temperature sensor, the heat side's outlet it
     * reads; a control valve by the sensor's kind and the settings' unit (FLOW: volume in m3/s, else mass; PRESSURE: the inlet pressure, or
     * with action INLET mass; LEVEL: volume). Null where the law answers with a status instead (no heat outlet for that sensor, no control valve, a sensor
     * a valve does not regulate on).
     */
    static ControlOutput resolve(ControlSettings s, ControlInput sensor, PhysicalFluidTopology.Device device, long unit) {
        long host = s.output();
        if (unit != 0) return ControlOutput.of(host, ControlOutput.Kind.COLUMN_FEED);
        if (sensor == null || device == null) return null;
        if (device.control() instanceof FlowControl.ControlValve valve && valve.onOffValve())
            return ControlOutput.of(host, ControlOutput.Kind.VALVE_SWITCH);
        if (device.stillPot())
            return ControlOutput.of(host, s.action() == ControlSettings.Action.INLET
                    ? ControlOutput.Kind.STILL_FIRING : ControlOutput.Kind.STILL_REFLUX);
        if (device.kind() == TopologyCompiler.Kind.DIVERTER_VALVE) return ControlOutput.of(host, ControlOutput.Kind.DIVERTER_OUTLET);
        if (sensor.kind() == Sensor.Kind.TEMPERATURE)
            return BuiltInHosts.heat(device.heat())
                    && sensor.source() == host
                    && (sensor.physical() != null || sensor.role().endsWith("OUTLET"))
                    ? ControlOutput.of(host, ControlOutput.Kind.HEAT_OUTLET) : null;
        // An in-line pump or compressor (brief 9): a flow or a level held by its set flow.
        if (BuiltInHosts.mover(device.control(), !device.ports().isEmpty(), false))
            return sensor.kind() == Sensor.Kind.FLOW || sensor.kind() == Sensor.Kind.LEVEL
                    ? ControlOutput.of(host, ControlOutput.Kind.MOVER_FLOW) : null;
        if (!(device.control() instanceof FlowControl.ControlValve)) return null;
        return switch (sensor.kind()) {
            case FLOW -> ControlOutput.of(host, s.unit() == Sensor.Unit.CUBIC_METRE_PER_SECOND
                    ? ControlOutput.Kind.VALVE_VOLUME_FLOW : ControlOutput.Kind.VALVE_MASS_FLOW);
            // A valve that lets gas out holds the pressure before it; one that lets gas in passes the flow that holds the sensor's (HoldLaws).
            case PRESSURE -> ControlOutput.of(host, s.action() == ControlSettings.Action.INLET ? ControlOutput.Kind.VALVE_MASS_FLOW : ControlOutput.Kind.VALVE_PRESSURE);
            case LEVEL -> ControlOutput.of(host, ControlOutput.Kind.VALVE_VOLUME_FLOW);
            default -> null;
        };
    }

    /**
     * The handle a loop on shaft unit {@code unit} means, by its sensor's kind (brief 8): FLOW and LEVEL a motor's or a creative
     * motor's casing flow, PRESSURE its discharge pressure; SPEED a driver's speed on its own {@code shaft_speed} only; on a
     * generator POWER its power on its own {@code electric_power} only. Anything else null: SELECT A MEASUREMENT.
     */
    static ControlOutput drive(ControlSettings s, ControlInput sensor, com.wormzjl.icheme.runtime.fluid.ShaftUnit unit) {
        if (sensor == null || unit == null) return null;
        long host = s.output();
        var kind = unit.kind();
        boolean pump = kind == ShaftNetwork.Kind.MOTOR || kind == ShaftNetwork.Kind.CREATIVE_MOTOR;
        if (kind == ShaftNetwork.Kind.GENERATOR)
            return sensor.kind() == Sensor.Kind.POWER && sensor.channel().equals("electric_power") && own(sensor, unit)
                    ? ControlOutput.of(host, ControlOutput.Kind.GENERATOR_POWER) : null;
        if (!kind.driver() || kind == ShaftNetwork.Kind.CREATE_COUPLING) return null;
        return switch (sensor.kind()) {
            case FLOW, LEVEL -> pump ? ControlOutput.of(host, ControlOutput.Kind.DRIVE_FLOW) : null;
            case PRESSURE -> pump ? ControlOutput.of(host, ControlOutput.Kind.DRIVE_PRESSURE) : null;
            case SPEED -> sensor.channel().equals("shaft_speed") && own(sensor, unit) ? ControlOutput.of(host, ControlOutput.Kind.DRIVE_SPEED) : null;
            default -> null;
        };
    }

    /** Whether built-in channel {@code sensor} is unit {@code unit}'s own: hosted by it, or by or on its fluid device (a turbine). */
    private static boolean own(ControlInput sensor, com.wormzjl.icheme.runtime.fluid.ShaftUnit unit) {
        return sensor.physical() == null && (sensor.host() == unit.id()
                || unit.fluid() != 0 && (sensor.host() == unit.fluid() || sensor.source() == unit.fluid()));
    }

    /**
     * Whether {@code device} is an exchanger side with no bypass fitted (owner decision of 2026-12-02): nothing a controller may
     * work, NO BYPASS FITTED; its other side whose partner holds the bypass too.
     */
    static boolean noBypass(PhysicalFluidTopology.Device device) {
        var heat = device == null ? null : device.heat();
        return heat != null && heat.physicalBypassOnly() && !heat.fittedBypass();
    }

    /** The valve handle a planned law answers, by its source: the key of a valve plan kept as the last setpoint. */
    static ControlOutput.Kind valveKind(FlowControl.ControlValve law) {
        return switch (law.source()) {
            case PRESSURE -> ControlOutput.Kind.VALVE_PRESSURE;
            case VOLUME_FLOW -> ControlOutput.Kind.VALVE_VOLUME_FLOW;
            case ON_OFF -> ControlOutput.Kind.VALVE_SWITCH;
            default -> ControlOutput.Kind.VALVE_MASS_FLOW;
        };
    }
}
