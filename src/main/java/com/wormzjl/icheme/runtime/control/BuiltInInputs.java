package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.runtime.instrument.*;
import com.wormzjl.icheme.science.equipment.*;

import java.util.*;

/**
 * Stable equipment channels over accepted engine publications. Never samples or solves the process.
 */
final class BuiltInInputs {
    private BuiltInInputs() {}

    record Binding(
            long host,
            EquipmentShape shape,
            PhysicalFluidTopology.Position origin,
            List<Long> nodes) {
        Binding {
            nodes = List.copyOf(nodes);
        }

        long node(int index) {
            return index < nodes.size() ? nodes.get(index) : 0;
        }
    }

    static List<ControlInput> channels(Binding binding) {
        var out = new ArrayList<ControlInput>();
        var shape = binding.shape;
        var kind = shape.kind();
        long host = binding.host;
        if (kind == EquipmentShape.Kind.COLUMN) {
            for (String end : List.of("top", "bottom"))
                stream(out, host, host, end, "COLUMN:" + end, false);
            // The live pressure drop over the trays (batch 2026-11-10-column-failure-modes, W3.3).
            out.add(ControlInput.builtIn(host, host, "differential_pressure", Sensor.Kind.PRESSURE, com.wormzjl.icheme.runtime.fluid.ColumnOperation.DIFFERENTIAL));
            var counts = new EnumMap<EquipmentShape.Role, Integer>(EquipmentShape.Role.class);
            for (var nozzle : shape.nozzles()) counts.merge(nozzle.role(), 1, Integer::sum);
            var seen = new EnumMap<EquipmentShape.Role, Integer>(EquipmentShape.Role.class);
            for (var nozzle : shape.nozzles()) {
                int index = seen.merge(nozzle.role(), 1, Integer::sum) - 1;
                String name =
                        nozzle.role().name().toLowerCase(Locale.ROOT)
                                + (counts.get(nozzle.role()) > 1
                                                || Set.of(
                                                                EquipmentShape.Role.DRAW,
                                                                EquipmentShape.Role.STEAM,
                                                                EquipmentShape.Role.PUMPAROUND_DRAW,
                                                                EquipmentShape.Role.RETURN)
                                                        .contains(nozzle.role())
                                        ? "_" + (index + 1)
                                        : "");
                stream(
                        out,
                        host,
                        host,
                        name,
                        nozzle.role() == EquipmentShape.Role.REFLUX
                                ? "REFLUX"
                                : "COLUMN_PORT:" + nozzle.role().name() + ":" + index,
                        true);
            }
            for (var role : com.wormzjl.icheme.science.plant.column.Port.values()) {
                // The ejector's motive steam is a line of its own to meter: only a column on an ejector has it.
                if (role == com.wormzjl.icheme.science.plant.column.Port.MOTIVE) continue;
                // An absorber has a solvent inlet, and no water or distillate; no other column has a solvent.
                boolean absorber = shape.trays() != null && shape.trays().components() != null && shape.trays().components().absorber();
                if (absorber ? role == com.wormzjl.icheme.science.plant.column.Port.SOUR_WATER || role == com.wormzjl.icheme.science.plant.column.Port.DISTILLATE
                        : role == com.wormzjl.icheme.science.plant.column.Port.SOLVENT) continue;
                int count =
                        role == com.wormzjl.icheme.science.plant.column.Port.STEAM
                                ? counts.getOrDefault(EquipmentShape.Role.STEAM, 0)
                                : role == com.wormzjl.icheme.science.plant.column.Port.DRAW
                                        ? counts.getOrDefault(EquipmentShape.Role.DRAW, 0)
                                        : 1;
                for (int i = 0; i < count; i++)
                    stream(
                            out,
                            host,
                            host,
                            "boundary_"
                                    + role.name().toLowerCase(Locale.ROOT)
                                    + (count > 1 ? "_" + (i + 1) : ""),
                            "COLUMN_PORT:" + role.name() + ":" + i,
                            true);
            }
        } else if (HeatSides.unit(kind) != null) {
            var sides = HeatSides.of(shape);
            for (int i = 0; i < sides.size(); i++)
                for (var role : List.of(sides.get(i).inlet(), sides.get(i).outlet()))
                    stream(
                            out,
                            host,
                            binding.node(i),
                            role.name().toLowerCase(Locale.ROOT),
                            "HEAT:" + role.name(),
                            kind == EquipmentShape.Kind.EXCHANGER
                                    || kind == EquipmentShape.Kind.KETTLE);
            // Each side's duty (brief 9): the heat it moves, whichever way, W; a heat side holds it by its own duty handle.
            for (int i = 0; i < sides.size(); i++)
                out.add(ControlInput.builtIn(host, binding.node(i), sides.get(i).side().name().toLowerCase(Locale.ROOT) + "_duty",
                        Sensor.Kind.POWER, HEAT_DUTY));
            if (kind == EquipmentShape.Kind.KETTLE)
                for (var role :
                        List.of(
                                EquipmentShape.Role.FEED,
                                EquipmentShape.Role.VAPOUR_OUTLET,
                                EquipmentShape.Role.LIQUID_OUTLET))
                    stream(
                            out,
                            host,
                            binding.node(sides.size()),
                            role.name().toLowerCase(Locale.ROOT),
                            "HEAT:" + role.name(),
                            true);
        } else if (kind.coolingTower()) {
            stream(out, host, binding.node(0), "hot_water_inlet", "BASIN:FEED", false);
            stream(out, host, binding.node(0), "cold_water_outlet", "BASIN:LIQUID_OUTLET", false);
            out.add(
                    ControlInput.builtIn(
                            host, binding.node(0), "basin_level", Sensor.Kind.LEVEL, "LEVEL"));
        } else if (kind.mover() || kind == EquipmentShape.Kind.STEAM_TURBINE) {
            stream(out, host, binding.node(0), "inlet", "MOVER:INLET", false);
            stream(out, host, binding.node(0), "outlet", "MOVER:OUTLET", false);
            out.add(
                    ControlInput.builtIn(
                            host, binding.node(0), "flow_rate", Sensor.Kind.FLOW, "MOVER:OUTLET"));
        } else if (kind == EquipmentShape.Kind.BATCH_STILL) {
            // A batch still (batch 2026-11-09-batch-distiller, W5): its pot's and head's temperatures, the pot's level, the
            // distillate's flow and whether it distils (1) or not (0), read from its pot's cached view.
            long pot = binding.node(0);
            out.add(ControlInput.builtIn(host, pot, "pot_temperature", Sensor.Kind.TEMPERATURE, "STILL:POT_TEMPERATURE"));
            out.add(ControlInput.builtIn(host, pot, "head_temperature", Sensor.Kind.TEMPERATURE, "STILL:HEAD_TEMPERATURE"));
            out.add(ControlInput.builtIn(host, pot, "pot_level", Sensor.Kind.LEVEL, "STILL:LEVEL"));
            out.add(ControlInput.builtIn(host, pot, "distillate_flow_rate", Sensor.Kind.FLOW, "STILL:DISTILLATE"));
            out.add(ControlInput.builtIn(host, pot, "distilling", Sensor.Kind.ALARM, "STILL:DISTILLING"));
        } else if (kind == EquipmentShape.Kind.FLARE_STACK) {
            // A flare (batch 2026-11-09-flare-stack): the mass flow it receives, and whether it is flaring (1) or not (0).
            out.add(ControlInput.builtIn(host, binding.node(0), "flow_rate", Sensor.Kind.FLOW, "FLARE:FLOW"));
            out.add(ControlInput.builtIn(host, binding.node(0), "flaring", Sensor.Kind.ALARM, "FLARE:FLARING"));
        } else if (kind.chimney()) {
            // A chimney (batch 2026-11-10-chimney, plan 3.9): its gas flow and solids flow, and whether it vents (1) or not (0).
            out.add(ControlInput.builtIn(host, binding.node(0), "flow_rate", Sensor.Kind.FLOW, "CHIMNEY:FLOW"));
            out.add(ControlInput.builtIn(host, binding.node(0), "solids_rate", Sensor.Kind.FLOW, "CHIMNEY:SOLIDS"));
            out.add(ControlInput.builtIn(host, binding.node(0), "venting", Sensor.Kind.ALARM, "CHIMNEY:VENTING"));
        } else if (kind.converter()) {
            // A fluid converter (batch 2026-11-12-fluid-conversion, W4): its two tanks' levels (the process vessel's from its
            // published state, the Forge tank's from its facts), its booked rate (kg/s, and L/s as its volume flow, positive to
            // IChemE) and its direction (0 none, 1 to IChemE, 2 to Forge).
            long vessel = binding.node(0);
            out.add(ControlInput.builtIn(host, vessel, "level_icheme", Sensor.Kind.LEVEL, "CONVERTER:LEVEL_ICHEME"));
            out.add(ControlInput.builtIn(host, vessel, "level_forge", Sensor.Kind.LEVEL, "CONVERTER:LEVEL_FORGE"));
            out.add(ControlInput.builtIn(host, vessel, "rate", Sensor.Kind.FLOW, "CONVERTER:RATE"));
            out.add(ControlInput.builtIn(host, vessel, "direction", Sensor.Kind.ALARM, "CONVERTER:DIRECTION"));
        } else if (kind == EquipmentShape.Kind.DESALTER) {
            // A desalter's own measurements, which its built-in valves hold (batch 2026-11-24-test-world-desalter, D2): its
            // pressure, and its interface's height over its body bottom (m; % of its height second), read from its vessel's
            // published state as the interface valve reads its state (its free water's volume, no emulsion band); and its
            // contents' temperature (owner, 2026-11-27: "built-in P, T, level"), the three probes it is built with.
            out.add(ControlInput.builtIn(host, binding.node(0), "pressure", Sensor.Kind.PRESSURE, "DESALTER:PRESSURE"));
            out.add(ControlInput.builtIn(host, binding.node(0), "interface", Sensor.Kind.LEVEL, "DESALTER:INTERFACE"));
            out.add(ControlInput.builtIn(host, binding.node(0), "temperature", Sensor.Kind.TEMPERATURE, "DESALTER:TEMPERATURE"));
        } else if (kind == EquipmentShape.Kind.SUBSTATION) {
            // A substation's charge (control system brief 18, 4.4): its store's content over its capacity, read from its buffer
            // unit, the host.
            out.add(ControlInput.builtIn(host, 0, "charge", Sensor.Kind.LEVEL, BUFFER_CHARGE));
        }
        if (kind.mover()
                || kind == EquipmentShape.Kind.STEAM_TURBINE
                || kind == EquipmentShape.Kind.MOTOR
                || kind == EquipmentShape.Kind.GENERATOR) {
            out.add(
                    ControlInput.builtIn(
                            host, binding.node(0), "shaft_speed", Sensor.Kind.SPEED, "SPEED"));
            // The shaft's power, W, read where the speed is (control system, brief 2; ShaftTrains.View): a driver (a motor, a
            // steam turbine) gives its train's demand; a driven machine (a pump, a compressor, a generator) takes its own.
            out.add(ControlInput.builtIn(host, binding.node(0), "shaft_power", Sensor.Kind.POWER, SHAFT_POWER));
            // The train's demand, W: its driven machines' power over their efficiencies, the same on every part of the train.
            out.add(ControlInput.builtIn(host, binding.node(0), "shaft_demand", Sensor.Kind.POWER, SHAFT_DEMAND));
        }
        alarms(out, binding);
        electric(out, binding);
        return List.copyOf(out);
    }

    /** The role of a machine's shaft power channel (W). */
    /** A heat side's duty channel (brief 9): its view's heat, W, as a magnitude. */
    static final String HEAT_DUTY = "HEAT:DUTY";
    static final String SHAFT_POWER = "POWER:SHAFT";
    /** The role of a machine's train demand channel (W). */
    static final String SHAFT_DEMAND = "POWER:DEMAND";
    /** The role of a unit's electric power channel (W). */
    static final String ELECTRIC_POWER = "POWER:ELECTRIC";
    /** The roles of the power channels start with this. */
    static final String POWER = "POWER:";
    /**
     * The role of a substation's charge channel (brief 18): scaled as the other level channels, its value over its span is
     * its fill and its second value the fill in %: the value is the content over the capacity, 0 to 1, over a span of 1.
     */
    static final String BUFFER_CHARGE = "BUFFER:CHARGE";

    /**
     * A powered unit's electric power channel (control system, brief 2), W, beside its no power alarm: a motor's draw and a
     * generator's output (their shaft views); a fired heater's burners', an air cooler's fans', an induced tower's fans' and
     * an electric still's draw (their stores, read as {@link #raised} finds them). A fired still's and a column's no power
     * alarms have no store behind them (a column's stands for its members), so no channel.
     */
    private static void electric(List<ControlInput> out, Binding binding) {
        var kind = binding.shape().kind();
        long source;
        if (HeatSides.burners(kind)) source = binding.node(HeatSides.of(binding.shape()).size());
        else if (kind == EquipmentShape.Kind.AIR_COOLER || kind == EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER) source = binding.node(0);
        // A fired still has no store: only an electric one's pot draws (ElectricStores.powered(StillUnit)).
        else if (kind == EquipmentShape.Kind.BATCH_STILL && binding.shape().still().heater() == BatchStillOptions.Heater.ELECTRIC)
            source = binding.node(0);
        // A substation's net power to its circuit, positive when it discharges (brief 18): its buffer unit's store, the host's.
        else if (kind == EquipmentShape.Kind.MOTOR || kind == EquipmentShape.Kind.GENERATOR || kind == EquipmentShape.Kind.SUBSTATION) source = 0;
        else return;
        out.add(ControlInput.builtIn(binding.host(), source, "electric_power", Sensor.Kind.POWER, ELECTRIC_POWER));
    }

    /**
     * An equipment's alarm channels (batch 2026-11-09-furnace-fuel-power): a fired heater's burners' (no power, no fuel, low
     * fuel, fuel that does not burn), read from its burners' registration, its last node; every other powered unit's no
     * power, read from its store (an air cooler's or induced tower's first node, a motor's shaft unit, the host).
     */
    private static void alarms(List<ControlInput> out, Binding binding) {
        var kind = binding.shape().kind();
        if (HeatSides.burners(kind)) {
            long burners = binding.node(HeatSides.of(binding.shape()).size());
            for (var alarm : com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.HEATER)
                out.add(ControlInput.builtIn(binding.host(), burners, "alarm_" + alarm.name().toLowerCase(Locale.ROOT), Sensor.Kind.ALARM, "ALARM:" + alarm.name()));
        } else if (kind == EquipmentShape.Kind.AIR_COOLER || kind == EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER)
            out.add(ControlInput.builtIn(binding.host(), binding.node(0), "alarm_no_power", Sensor.Kind.ALARM, "ALARM:NO_POWER"));
        else if (kind == EquipmentShape.Kind.MOTOR)
            out.add(ControlInput.builtIn(binding.host(), 0, "alarm_no_power", Sensor.Kind.ALARM, "ALARM:NO_POWER"));
        // A substation's (brief 18), from its buffer unit's store, the host's.
        else if (kind == EquipmentShape.Kind.SUBSTATION)
            for (var alarm : com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.BUFFER)
                out.add(ControlInput.builtIn(binding.host(), 0, "alarm_" + alarm.name().toLowerCase(Locale.ROOT), Sensor.Kind.ALARM, "ALARM:" + alarm.name()));
        else if (kind == EquipmentShape.Kind.BATCH_STILL)
            for (var alarm : com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.STILL)
                out.add(ControlInput.builtIn(binding.host(), binding.node(0), "alarm_" + alarm.name().toLowerCase(Locale.ROOT), Sensor.Kind.ALARM, "ALARM:" + alarm.name()));
        else if (kind == EquipmentShape.Kind.FLARE_STACK)
            for (var alarm : com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.FLARE)
                out.add(ControlInput.builtIn(binding.host(), binding.node(0), "alarm_" + alarm.name().toLowerCase(Locale.ROOT), Sensor.Kind.ALARM, "ALARM:" + alarm.name()));
        else if (kind.converter())
            for (var alarm : com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.CONVERTER)
                out.add(ControlInput.builtIn(binding.host(), binding.node(0), "alarm_" + alarm.name().toLowerCase(Locale.ROOT), Sensor.Kind.ALARM, "ALARM:" + alarm.name()));
        else if (kind.chimney())
            for (var alarm : com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.CHIMNEY)
                out.add(ControlInput.builtIn(binding.host(), binding.node(0), "alarm_" + alarm.name().toLowerCase(Locale.ROOT), Sensor.Kind.ALARM, "ALARM:" + alarm.name()));
        // A running column's (W6.1), answered from its run's last conditions at the binding's origin.
        else if (kind == EquipmentShape.Kind.COLUMN)
            for (var alarm : com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.COLUMN)
                out.add(ControlInput.builtIn(binding.host(), binding.host(), "alarm_" + alarm.name().toLowerCase(Locale.ROOT), Sensor.Kind.ALARM, "ALARM:" + alarm.name()));
    }

    /**
     * Whether alarm channel {@code input} is raised: a column's from its run's conditions at {@code binding}'s origin, its
     * burners' alarm, or its unit's store standing for want of power.
     */
    static boolean raised(ControlInput input, FluidWorldAuthority world, Binding binding) {
        var alarm = com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.valueOf(input.role().substring(6));
        if (binding != null && binding.shape().kind() == EquipmentShape.Kind.COLUMN) return world.columnAlarms(binding.origin()).contains(alarm);
        long unit = input.source() > 0 ? input.source() : input.host();
        var heater = world.burners().alarms(unit);
        if (world.registrations().containsKey(unit) && world.registrations().get(unit).device().burner()) return heater.contains(alarm);
        if (world.registrations().containsKey(unit) && world.registrations().get(unit).device().flare()) return world.flares().alarms(unit).contains(alarm);
        if (world.registrations().containsKey(unit) && world.registrations().get(unit).device().stillPot()) return world.stills().alarms(unit).contains(alarm);
        if (world.registrations().containsKey(unit) && world.registrations().get(unit).device().chimney()) return world.chimneys().alarms(unit).contains(alarm);
        if (world.converters().unit(unit) != null) return world.converterAlarms(unit).contains(alarm);
        var view = world.electric().view(unit);
        if (view != null && view.kind() == ElectricStores.Kind.BUFFER) return world.electric().bufferAlarms(unit).contains(alarm);
        if (alarm != com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.NO_POWER) return false;
        return view != null && view.unpowered();
    }

    /** The role of a pollution monitor's index channel; the channel's name follows (WP10). */
    static final String MONITOR = "MONITOR:";
    /** The role of a pollution monitor's gas alarm (WP10): read 0 clear, 1 GAS, 2 GAS HIGH ({@code MonitorSignals.Alarm}). */
    static final String GAS_ALARM = "ALARM:GAS";

    /**
     * A fixed pollution monitor's channels (batch 2026-11-15-pollution-system, WP10): the four indices of its cube, one per
     * {@link com.wormzjl.icheme.science.pollution.Channel} ({@code toxic}, {@code combustible}, {@code corrosive},
     * {@code particulate}), and its gas alarm ({@code alarm_gas}). Their identities derive from the host alone.
     */
    static List<ControlInput> monitor(long host) {
        var out = new ArrayList<ControlInput>();
        for (var channel : com.wormzjl.icheme.science.pollution.Channel.values())
            out.add(ControlInput.builtIn(host, 0, channel.name().toLowerCase(Locale.ROOT), Sensor.Kind.ANALYSER, MONITOR + channel.name()));
        out.add(ControlInput.builtIn(host, 0, "alarm_gas", Sensor.Kind.ALARM, GAS_ALARM));
        return List.copyOf(out);
    }

    /** Whether {@code input} is one of a pollution monitor's channels. */
    static boolean ofMonitor(ControlInput input) {
        return input.physical() == null && (input.role().startsWith(MONITOR) || input.role().equals(GAS_ALARM));
    }

    /**
     * A monitor channel's reading from its cube's four indices (in {@code Channel} order): an index, or the alarm's ordinal.
     * Available while pollution runs; 0 and unavailable while it is off.
     */
    static Sensor.Reading monitorReading(ControlInput input, double[] indices, boolean enabled, long tick) {
        double value;
        if (input.role().equals(GAS_ALARM))
            value = com.wormzjl.icheme.runtime.pollution.MonitorSignals.alarm(indices).ordinal();
        else
            value = indices[com.wormzjl.icheme.science.pollution.Channel.valueOf(input.role().substring(MONITOR.length())).ordinal()];
        return new Sensor.Reading(input.instance(), input.kind(), input.channel(), enabled && Double.isFinite(value) ? value : 0, 0, 0,
                Math.max(0, tick), enabled ? Instrument.Availability.AVAILABLE : Instrument.Availability.UNAVAILABLE);
    }

    static List<ControlInput> inline(long host) {
        var out = new ArrayList<ControlInput>();
        stream(out, host, host, "inlet", "MOVER:INLET", false);
        stream(out, host, host, "outlet", "MOVER:OUTLET", false);
        out.add(ControlInput.builtIn(host, host, "flow_rate", Sensor.Kind.FLOW, "MOVER:OUTLET"));
        // An in-line mover's electric draw, W (control system, brief 2): its own store, keyed by its device.
        out.add(ControlInput.builtIn(host, host, "electric_power", Sensor.Kind.POWER, ELECTRIC_POWER));
        return List.copyOf(out);
    }

    static List<ControlInput> member(Binding binding) {
        var out = new ArrayList<>(channels(binding));
        var known = new HashSet<String>();
        for (var input : out) {
            int suffix = input.channel().lastIndexOf('_');
            if (suffix > 0) known.add(input.channel().substring(0, suffix));
        }
        var seen = new EnumMap<EquipmentShape.Role, Integer>(EquipmentShape.Role.class);
        for (var p : binding.shape().nozzles()) {
            int index = seen.merge(p.role(), 1, Integer::sum) - 1;
            String name = p.role().name().toLowerCase(Locale.ROOT);
            if (out.stream().anyMatch(i -> i.channel().equals(name + "_pressure"))) continue;
            stream(
                    out,
                    binding.host(),
                    binding.node(0),
                    name + (index > 0 ? "_" + (index + 1) : ""),
                    "PORT:" + p.role() + ":" + index,
                    true);
        }
        if (binding.shape().kind() == EquipmentShape.Kind.AIR_COOLER)
            for (String end : List.of("inlet", "outlet"))
                stream(
                        out,
                        binding.host(),
                        binding.node(0),
                        "air_utility_" + end,
                        "AIR:" + end,
                        true);
        return List.copyOf(out);
    }

    static boolean volumeAvailable(ControlInput input) {
        return !input.role().startsWith("COLUMN")
                && !input.role().startsWith("ALARM:")
                && !input.role().startsWith("FLARE:")
                && !input.role().startsWith("CHIMNEY:")
                && !input.role().startsWith(MONITOR)
                && !input.role().startsWith("CONVERTER:")
                && !input.role().startsWith("STILL:")
                && !input.role().equals("REFLUX")
                && !input.role().startsWith("AIR:")
                && !input.role().startsWith("PORT:")
                && !input.role().startsWith(POWER)
                && !input.role().startsWith(BOILER)
                && !input.role().startsWith(TOWER)
                && !input.role().startsWith(REACTOR)
                && !input.role().startsWith(ADSORBER)
                && !input.role().equals(BUFFER_CHARGE);
    }

    /** The roles of a boiler's channels start with this (steam generation batch, WP8). */
    static final String BOILER = "BOILER:";
    /** The role of a cooling tower's dissolved solids channel (WP8; its value from WP7's blowdown law). */
    static final String TOWER_TDS = "TOWER:TDS";
    /** The roles of a cooling tower's own channels start with this. */
    static final String TOWER = "TOWER:";

    /**
     * Group {@code BOILER}: the channels of boiler unit {@code drum}, hosted by {@code host} (its drum, or the equipment whose
     * drum it is), one set for every boiler kind (plan 3.9): its drum's level (m, % of the drum's height second), its drum's
     * pressure (no delivery pressure since batch 2026-12-11-boiler-one-pressure: the outlet is the drum set less 0.2 bar, so a
     * program reads the drum set's own input), the dissolved solids its water holds (kg/kg; the simple loop form never regulates on a
     * composition, a program's search law may), its steam, blowdown and feed flows, a fired or electric drum's firing (W,
     * {@code fired}), and one {@code alarm_<name>} per alarm of its heater ({@code heater}, {@link #boilerAlarms}; role
     * {@code ALARM:<name>}, as every unit's, so the consoles list them, read from the drum's page).
     */
    static List<ControlInput> boiler(long host, long drum, FluidDeviceSpec.Heater heater) {
        var out = new ArrayList<ControlInput>();
        out.add(ControlInput.builtIn(host, drum, "drum_level", Sensor.Kind.LEVEL, BOILER + "LEVEL"));
        out.add(ControlInput.builtIn(host, drum, "drum_pressure", Sensor.Kind.PRESSURE, BOILER + "PRESSURE"));
        out.add(ControlInput.builtIn(host, drum, "tds", Sensor.Kind.COMPOSITION, BOILER + "TDS"));
        out.add(ControlInput.builtIn(host, drum, "steam_flow", Sensor.Kind.FLOW, BOILER + "STEAM"));
        out.add(ControlInput.builtIn(host, drum, "blowdown_flow", Sensor.Kind.FLOW, BOILER + "BLOWDOWN"));
        out.add(ControlInput.builtIn(host, drum, "feed_flow", Sensor.Kind.FLOW, BOILER + "FEED"));
        if (heater.fired()) out.add(ControlInput.builtIn(host, drum, "firing", Sensor.Kind.POWER, BOILER + "FIRING"));
        for (var alarm : boilerAlarms(heater))
            out.add(ControlInput.builtIn(host, drum, "alarm_" + alarm.name().toLowerCase(Locale.ROOT), Sensor.Kind.ALARM, "ALARM:" + alarm.name()));
        return List.copyOf(out);
    }

    /**
     * The alarms a boiler with heater {@code heater} can raise ({@link EquipmentAlarm#BOILER}): the drum's five on every
     * boiler; NO_FUEL on a fuel or solid fired one; NOT_COMBUSTIBLE on a fuel fired one (its burner's fuel gives no heat);
     * NO_POWER on an electric one; ASH_FULL on a solid fired one (its ash pit full, batch 2026-12-09-boiler-revision D7); LOW_FUEL
     * on a fuel fired one (its buffer drawn down, D9).
     */
    static List<EquipmentAlarm> boilerAlarms(FluidDeviceSpec.Heater heater) {
        return EquipmentAlarm.BOILER.stream().filter(a -> switch (a) {
            case NO_FUEL -> heater == FluidDeviceSpec.Heater.SOLID || heater == FluidDeviceSpec.Heater.FUEL;
            case NOT_COMBUSTIBLE -> heater == FluidDeviceSpec.Heater.FUEL;
            case NO_POWER -> heater == FluidDeviceSpec.Heater.ELECTRIC;
            case ASH_FULL -> heater == FluidDeviceSpec.Heater.SOLID;
            case LOW_FUEL -> heater == FluidDeviceSpec.Heater.FUEL;
            default -> true;
        }).toList();
    }

    /**
     * A boiler channel's reading from its drum's published page {@code page} (null before its view exists), at tick
     * {@code tick}, its last cycle's: that cycle's values (the readings are the last publication's); a value the cycle has not given yet,
     * or no page, reads 0 and unavailable. An alarm reads 1 while the last cycle raised it.
     */
    static Sensor.Reading boilerReading(ControlInput input, FluidView.Boiler page, long tick) {
        Double value = null;
        double secondary = 0, span = 0;
        if (page != null) {
            String role = input.role().startsWith(BOILER) ? input.role().substring(BOILER.length()) : input.role();
            if (role.startsWith("ALARM:")) value = page.alarms().contains(role.substring(6)) ? 1.0 : 0.0;
            else value = switch (role) {
                case "LEVEL" -> {
                    span = page.height();
                    if (page.level() != null && span > 0) secondary = 100 * page.level() / span;
                    yield page.level();
                }
                case "PRESSURE" -> page.pressure();
                case "TDS" -> page.tds();
                case "STEAM" -> page.steam();
                case "BLOWDOWN" -> page.blowdown();
                case "FEED" -> page.feed();
                case "FIRING" -> page.firing();
                default -> null;
            };
        }
        boolean known = value != null && Double.isFinite(value);
        return new Sensor.Reading(input.instance(), input.kind(), input.channel(), known ? value : 0, known ? secondary : 0, known ? span : 0,
                Math.max(0, tick), known ? Instrument.Availability.AVAILABLE : Instrument.Availability.UNAVAILABLE);
    }

    /**
     * A cooling tower's dissolved solids channel ({@code tds}, kg/kg, plan 3.8), hosted by {@code host} and read at its basin
     * {@code basin}.
     */
    static ControlInput towerTds(long host, long basin) {
        return ControlInput.builtIn(host, basin, "tds", Sensor.Kind.COMPOSITION, TOWER_TDS);
    }

    /** The roles of a trickle-bed reactor's channels start with this. */
    static final String REACTOR = "REACTOR:";

    /**
     * Group {@code REACTOR}: the channels of trickle-bed reactor unit {@code vessel}, hosted by {@code host} (its vessel, or the
     * equipment whose vessel it is), from its facts {@code facts}: the bed's inlet and outlet temperatures, its mean
     * temperature and its pressure drop; each thermowell's temperature,
     * {@code thermowell_<n>}, as many as the facts' thermowell list holds (the count {@link #reactorReading} checks); one
     * {@code alarm_<name>} per {@link EquipmentAlarm#REACTOR} (role {@code ALARM:<name>}, as every unit's). Roles
     * {@code REACTOR:<NAME>[:n]}, n from 1; an identity derives from the host and the channel's name, so it stands while the
     * reactor keeps its zones and points.
     */
    static List<ControlInput> reactor(long host, long vessel, FluidDeviceSpec.Reactor facts) {
        var out = new ArrayList<ControlInput>();
        out.add(ControlInput.builtIn(host, vessel, "inlet_temperature", Sensor.Kind.TEMPERATURE, REACTOR + "INLET_TEMPERATURE"));
        out.add(ControlInput.builtIn(host, vessel, "outlet_temperature", Sensor.Kind.TEMPERATURE, REACTOR + "OUTLET_TEMPERATURE"));
        out.add(ControlInput.builtIn(host, vessel, "average_temperature", Sensor.Kind.TEMPERATURE, REACTOR + "AVERAGE_TEMPERATURE"));
        out.add(ControlInput.builtIn(host, vessel, "pressure_drop", Sensor.Kind.PRESSURE, REACTOR + "PRESSURE_DROP"));
        // No zone_<n>_rise: a rise is a difference, and a temperature channel shown in °C would take 273.15 from it (no sensor
        // kind carries a temperature difference). A zone's temperatures are its thermowells'.
        for (int n = 1; n <= facts.wellZones().length; n++)
            out.add(ControlInput.builtIn(host, vessel, "thermowell_" + n, Sensor.Kind.TEMPERATURE, REACTOR + "THERMOWELL:" + n));
        for (var alarm : EquipmentAlarm.REACTOR)
            out.add(ControlInput.builtIn(host, vessel, "alarm_" + alarm.name().toLowerCase(Locale.ROOT), Sensor.Kind.ALARM, "ALARM:" + alarm.name()));
        return List.copyOf(out);
    }

    /**
     * A reactor channel's reading from its vessel's published page {@code page} (null before its view exists) and its facts
     * {@code facts} (null: none), at tick {@code tick}, its last cycle's: that cycle's values. A thermowell or a zone past the facts'
     * count, a value the cycle has not given (the page's arrays are empty before the first cycle, and hold 0 where a value was
     * not finite), or no page reads 0 and unavailable. The inlet and outlet temperatures are the page's (the bed's inlet,
     * and the last zone's inlet plus its rise). An alarm reads 1 while the page's conditions or its table's notices name it, else 0.
     */
    static Sensor.Reading reactorReading(ControlInput input, FluidView.Reactor page, FluidDeviceSpec.Reactor facts, long tick) {
        Double value = null;
        if (page != null) {
            String role = input.role().startsWith(REACTOR) ? input.role().substring(REACTOR.length()) : input.role();
            if (role.startsWith("ALARM:")) {
                String name = role.substring(6);
                value = page.conditions().contains(name) || page.tableNotices().contains(name) ? 1.0 : 0.0;
            } else if (role.startsWith("THERMOWELL:")) {
                int n = Integer.parseInt(role.substring(11));
                // thermowell_<n> reads the well tagged TI-n on the pages (from the bed's top, down: WellNumbers), at its place in
                // the solve's readings.
                int at = facts == null || n > facts.wellZones().length ? -1
                        : com.wormzjl.icheme.science.reactor.WellNumbers.reading(n, facts.zoneHeights(), facts.wellZones(), facts.wellDepths());
                if (at >= 0 && at < page.wellKelvin().length) value = FluidView.Reactor.kelvin(page.wellKelvin()[at]);
            } else value = switch (role) {
                case "AVERAGE_TEMPERATURE" -> FluidView.Reactor.kelvin(page.averageKelvin());
                case "PRESSURE_DROP" -> page.pressureDrop();
                case "INLET_TEMPERATURE" -> FluidView.Reactor.kelvin(page.inletKelvin());
                case "OUTLET_TEMPERATURE" -> FluidView.Reactor.kelvin(page.outletKelvin());
                default -> null;
            };
        }
        boolean known = value != null && Double.isFinite(value);
        return new Sensor.Reading(input.instance(), input.kind(), input.channel(), known ? value : 0, 0, 0, Math.max(0, tick),
                known ? Instrument.Availability.AVAILABLE : Instrument.Availability.UNAVAILABLE);
    }

    /** The roles of an adsorber set's channels start with this. */
    static final String ADSORBER = "ADSORBER:";

    /**
     * Group {@code ADSORBER}: the channels of adsorber set {@code unit}, hosted by {@code host} (batch 2026-12-25-pressure-swing-adsorption, W3): its
     * product's purity (the share, by mole, of the gas its beds let through), its hottest bed's temperature, and one
     * {@code alarm_<name>} per {@link EquipmentAlarm#ADSORBER} (role {@code ALARM:<name>}, as every unit's).
     */
    static List<ControlInput> adsorber(long host, long unit) {
        var out = new ArrayList<ControlInput>();
        out.add(ControlInput.builtIn(host, unit, "product_purity", Sensor.Kind.COMPOSITION, ADSORBER + "PURITY"));
        out.add(ControlInput.builtIn(host, unit, "bed_temperature", Sensor.Kind.TEMPERATURE, ADSORBER + "BED_TEMPERATURE"));
        for (var alarm : EquipmentAlarm.ADSORBER)
            out.add(ControlInput.builtIn(host, unit, "alarm_" + alarm.name().toLowerCase(Locale.ROOT), Sensor.Kind.ALARM, "ALARM:" + alarm.name()));
        return List.copyOf(out);
    }

    /**
     * An adsorber set channel's reading from its published page {@code page} (null before its view exists), at tick
     * {@code tick}, its last cycle's: the bed cycle in force. No page, or no bed cycle yet, reads 0 and unavailable. An alarm reads 1 while the
     * page's list names it, else 0.
     */
    static Sensor.Reading adsorberReading(ControlInput input, FluidView.Purifier page, long tick) {
        Double value = null;
        if (page != null)
            value = input.role().startsWith("ALARM:") ? (Double) (page.alarms().contains(input.role().substring(6)) ? 1.0 : 0.0) : page.bed() == null ? null : switch (input.role()) {
                case ADSORBER + "PURITY" -> page.bed().purity();
                case ADSORBER + "BED_TEMPERATURE" -> page.bed().hottest();
                default -> null;
            };
        boolean known = value != null && Double.isFinite(value);
        return new Sensor.Reading(input.instance(), input.kind(), input.channel(), known ? value : 0, 0, 0, Math.max(0, tick),
                known ? Instrument.Availability.AVAILABLE : Instrument.Availability.UNAVAILABLE);
    }

    /** A tower channel's reading: {@code tds} the basin's dissolved solids, kg/kg (NaN: not known, unavailable). */
    static Sensor.Reading towerReading(ControlInput input, double tds, long tick) {
        boolean known = Double.isFinite(tds) && tds >= 0;
        return new Sensor.Reading(input.instance(), input.kind(), input.channel(), known ? tds : 0, 0, 0, Math.max(0, tick),
                known ? Instrument.Availability.AVAILABLE : Instrument.Availability.UNAVAILABLE);
    }

    private static void stream(
            List<ControlInput> out,
            long host,
            long source,
            String name,
            String role,
            boolean flow) {
        out.add(ControlInput.builtIn(host, source, name + "_pressure", Sensor.Kind.PRESSURE, role));
        out.add(
                ControlInput.builtIn(
                        host, source, name + "_temperature", Sensor.Kind.TEMPERATURE, role));
        if (flow)
            out.add(
                    ControlInput.builtIn(
                            host, source, name + "_flow_rate", Sensor.Kind.FLOW, role));
    }

    static Sensor.Reading read(
            ControlInput input,
            FluidWorldAuthority world,
            Binding binding,
            Map<Long, FluidView> views) {
        // A view this read already holds needs no world (the method reference would bind the world first).
        return read(input, world, binding, views, source -> world.view(source));
    }

    /** {@link #read} with the views it lacks built by {@code viewer} (a cadence's {@link FluidWorldAuthority#viewer}). */
    static Sensor.Reading read(
            ControlInput input,
            FluidWorldAuthority world,
            Binding binding,
            Map<Long, FluidView> views,
            java.util.function.LongFunction<FluidView> viewer) {
        var view = input.source() > 0 ? views.computeIfAbsent(input.source(), viewer::apply) : null;
        long tick = view == null ? world.onlineTick() : view.committedTick();
        double value = 0, secondary = 0, span = 0;
        var quality = Instrument.Availability.UNAVAILABLE;
        if (input.role().startsWith("ALARM:")) {
            // A boiler's alarms (WP8): its drum's last publication; a reactor's: its vessel's; an adsorber set's: its own.
            if (view != null && view.boiler() != null) return boilerReading(input, view.boiler(), world.cycleTick(input.source()));
            if (view != null && view.reactor() != null) return reactorReading(input, view.reactor(), reactorFacts(world, input.source()), world.cycleTick(input.source()));
            if (view != null && view.purifier() != null) return adsorberReading(input, view.purifier(), world.cycleTick(input.source()));
            value = raised(input, world, binding) ? 1 : 0;
            tick = world.onlineTick();
            quality = Instrument.Availability.AVAILABLE;
        } else if (input.role().startsWith("STILL:")) {
            var still = world.stills().view(input.source());
            if (still != null) {
                switch (input.role()) {
                    case "STILL:POT_TEMPERATURE" -> value = still.potTemperature();
                    case "STILL:HEAD_TEMPERATURE" -> value = still.headTemperature();
                    case "STILL:LEVEL" -> {
                        value = still.level();
                        secondary = 100 * still.filled();
                        span = still.filled() > 0 ? still.level() / still.filled() : 0;
                    }
                    case "STILL:DISTILLATE" -> value = still.distillateFlow();
                    default -> value = still.status() == com.wormzjl.icheme.science.plant.still.BatchStill.Status.DISTILLING ? 1 : 0;
                }
                // The head has no temperature until the column first answers: the channel is unavailable until then.
                if (Double.isFinite(value)) {
                    tick = world.onlineTick();
                    quality = Instrument.Availability.AVAILABLE;
                } else value = 0;
            }
        } else if (input.role().startsWith("FLARE:")) {
            var flare = world.flares().view(input.source());
            if (flare != null) {
                value = input.role().equals("FLARE:FLOW") ? flare.massFlow()
                        : flare.status() == com.wormzjl.icheme.runtime.fluid.Flares.Status.FLARING || flare.status() == com.wormzjl.icheme.runtime.fluid.Flares.Status.OVER_CAPACITY ? 1 : 0;
                tick = world.onlineTick();
                quality = Instrument.Availability.AVAILABLE;
            }
        } else if (input.role().startsWith("CONVERTER:")) {
            var converter = world.converters().unit(input.source());
            if (converter != null) {
                double height = binding != null ? binding.shape().levelHeight() : 0;
                switch (input.role()) {
                    case "CONVERTER:LEVEL_ICHEME", "CONVERTER:LEVEL_FORGE" -> {
                        // A level in metres over the tank's height, its fill in % beside it (the tanks are one size).
                        double fill = input.role().endsWith("FORGE") ? converter.forgeFill() : world.converterFill(input.source());
                        if (!Double.isNaN(fill)) {
                            value = fill * height;
                            secondary = 100 * fill;
                            span = height;
                            quality = Instrument.Availability.AVAILABLE;
                        }
                    }
                    case "CONVERTER:RATE" -> {
                        var rate = world.converters().rate(input.source());
                        value = rate.mass();
                        secondary = rate.litres() / 1000;
                        quality = Instrument.Availability.AVAILABLE;
                    }
                    default -> {
                        value = world.converters().direction(input.source()).ordinal();
                        quality = Instrument.Availability.AVAILABLE;
                    }
                }
                tick = world.onlineTick();
            }
        } else if (input.role().startsWith("CHIMNEY:")) {
            var chimney = world.chimneys().view(input.source());
            if (chimney != null) {
                value = switch (input.role()) {
                    case "CHIMNEY:FLOW" -> chimney.massFlow();
                    case "CHIMNEY:SOLIDS" -> chimney.solids();
                    default -> chimney.massFlow() >= com.wormzjl.icheme.science.fluid.network.Chimney.NO_FLOW ? 1 : 0;
                };
                tick = world.onlineTick();
                quality = Instrument.Availability.AVAILABLE;
            }
        } else if (input.role().equals(BUFFER_CHARGE)) {
            // Its content over its capacity, held at 1 when a lower time factor left it above a smaller capacity.
            var store = world.electric().view(input.host());
            if (store != null && store.capacity() > 0) {
                value = Math.clamp(store.joules() / store.capacity(), 0, 1);
                secondary = 100 * value;
                span = 1;
                tick = world.onlineTick();
                quality = Instrument.Availability.AVAILABLE;
            }
        } else if (input.role().equals("SPEED")) {
            var state = shaft(input, world);
            if (state != null) {
                value = state.speed();
                tick = world.onlineTick();
                quality = Instrument.Availability.AVAILABLE;
            }
        } else if (input.role().startsWith(POWER)) {
            var shaft = shaft(input, world);
            var store = input.role().equals(ELECTRIC_POWER) && !electricMachine(shaft)
                    ? world.electric().view(input.source() > 0 ? input.source() : input.host())
                    : null;
            return power(input, shaft, store, world.onlineTick());
        } else if (input.role().startsWith("DESALTER:")) {
            if (view != null && view.tank() != null && view.state() != null && tick > 0) {
                // Its three built-in channels; a role it does not publish gives no reading, as a port's unknown kind.
                switch (input.role()) {
                    case "DESALTER:PRESSURE" -> {
                        value = view.state().pressure();
                        quality = Instrument.Availability.AVAILABLE;
                    }
                    case "DESALTER:TEMPERATURE" -> {
                        value = view.state().temperature();
                        quality = Instrument.Availability.AVAILABLE;
                    }
                    case "DESALTER:INTERFACE" -> {
                        var geometry = view.tank().geometry();
                        span = geometry.height();
                        value = geometry.heightAt(Math.min(view.state().phaseVolumes()[1], geometry.capacity()));
                        secondary = span > 0 ? 100 * value / span : 0;
                        quality = Instrument.Availability.AVAILABLE;
                    }
                    default -> {}
                }
            }
        } else if (input.role().startsWith(BOILER)) {
            return boilerReading(input, view == null ? null : view.boiler(), world.cycleTick(input.source()));
        } else if (input.role().startsWith(REACTOR)) {
            return reactorReading(input, view == null ? null : view.reactor(), reactorFacts(world, input.source()), world.cycleTick(input.source()));
        } else if (input.role().startsWith(ADSORBER)) {
            return adsorberReading(input, view == null ? null : view.purifier(), world.cycleTick(input.source()));
        } else if (input.role().startsWith(TOWER)) {
            var water = view == null || view.tower() == null ? null : view.tower().water();
            return towerReading(input, water == null || water.tds() == null ? Double.NaN : water.tds(), world.onlineTick());
        } else if (input.role().equals("LEVEL")) {
            if (view != null && view.tank() != null && tick > 0) {
                span = view.tank().levelHeight();
                value = view.tank().level(view.state(), world.denseWeight(input.source()));
                secondary = span > 0 ? 100 * value / span : 0;
                quality = Instrument.Availability.AVAILABLE;
            }
        } else if ((input.role().startsWith("COLUMN") || input.role().equals("REFLUX"))
                && binding != null) {
            var sample = world.columnInstrument(binding.origin(), input.role(), input.kind());
            if (sample != null)
                return new Sensor.Reading(
                        input.instance(),
                        input.kind(),
                        input.channel(),
                        sample.value(),
                        0,
                        0,
                        sample.tick(),
                        sample.availability());
        } else if (input.role().startsWith("PORT:") && binding != null) {
            var parts = input.role().split(":");
            var role = EquipmentShape.Role.valueOf(parts[1]);
            int ordinal = Integer.parseInt(parts[2]), seen = 0;
            for (var p : ShapeRasterizer.ports(binding.shape()))
                if (binding.shape().nozzles().get(p.nozzle()).role() == role) {
                    if (seen++ != ordinal) continue;
                    var o = binding.origin();
                    var c = p.cell();
                    var observed =
                            world.instrumentAt(
                                    new PhysicalFluidTopology.Position(
                                            o.dimension(),
                                            o.x() + c.x() + p.dx(),
                                            o.y() + c.y() + p.dy(),
                                            o.z() + c.z() + p.dz()));
                    if (observed != null) {
                        switch (input.kind()) {
                            case PRESSURE -> value = observed.pressure();
                            case TEMPERATURE -> value = observed.temperature();
                            case FLOW -> {
                                value = observed.massFlow();
                                secondary =
                                        observed.volumeFlow() == null ? 0 : observed.volumeFlow();
                            }
                            default -> {}
                        }
                        quality =
                                input.kind() == Sensor.Kind.TEMPERATURE && !observed.flowing()
                                        ? Instrument.Availability.NO_FLOW
                                        : Instrument.Availability.AVAILABLE;
                    }
                    break;
                }
        } else {
            FluidView.Port port = null;
            if (input.role().equals(HEAT_DUTY)) {
                // A side's duty (brief 9): the heat its last slice moved, whichever way.
                if (view != null && view.heat() != null && tick > 0 && Double.isFinite(view.heat().heatWatt())) {
                    value = Math.abs(view.heat().heatWatt());
                    quality = Instrument.Availability.AVAILABLE;
                }
            } else if (input.role().startsWith("HEAT:") && view != null && view.heat() != null)
                port = view.heat().port(input.role().substring(5));
            else if (input.role().startsWith("MOVER:"))
                port = world.instrumentMoverPort(input.source(), input.role().endsWith("OUTLET"));
            else if (input.role().startsWith("BASIN:")) {
                String role = input.role().substring(6);
                port =
                        world.instrumentVesselPorts(input.source()).stream()
                                .filter(p -> p.role().equals(role))
                                .findFirst()
                                .orElse(null);
            }
            if (port != null && tick > 0)
                switch (input.kind()) {
                    case PRESSURE -> {
                        if (port.pressure() != null) {
                            value = port.pressure();
                            quality = Instrument.Availability.AVAILABLE;
                        }
                    }
                    case TEMPERATURE -> {
                        if (port.temperature() != null) {
                            value = port.temperature();
                            quality = Instrument.Availability.AVAILABLE;
                        }
                    }
                    case FLOW -> {
                        value = port.massFlow();
                        secondary = Arrays.stream(port.phaseVolumes()).sum() * Math.signum(value);
                        quality = Instrument.Availability.AVAILABLE;
                    }
                    default -> {}
                }
        }
        return new Sensor.Reading(
                input.instance(),
                input.kind(),
                input.channel(),
                value,
                secondary,
                span,
                tick,
                quality);
    }

    /** The reactor facts of unit {@code vessel}'s registration, null where it is no reactor unit. */
    private static FluidDeviceSpec.Reactor reactorFacts(FluidWorldAuthority world, long vessel) {
        return ReactorCut.facts(world.registrations().get(vessel));
    }

    /** The shaft part a speed or power channel reads: its host's shaft unit, else its source device's; null for none. */
    private static ShaftTrains.View shaft(ControlInput input, FluidWorldAuthority world) {
        var unit = world.shafts().unit(input.host());
        var drive = unit == null ? world.shafts().unitOfDevice(input.source()) : unit;
        return drive == null ? null : world.shafts().view(drive.id());
    }

    /** Whether {@code shaft} is a motor or a generator: its view carries its electric power. */
    private static boolean electricMachine(ShaftTrains.View shaft) {
        return shaft != null && (shaft.kind() == com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR
                || shaft.kind() == com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GENERATOR);
    }

    /**
     * A power channel's reading, W, at online tick {@code tick}: {@code POWER:SHAFT} the shaft power {@code shaft} gives or
     * takes, {@code POWER:DEMAND} its train's demand, {@code POWER:ELECTRIC} a motor's draw or a generator's output where
     * {@code shaft} is one, else {@code store}'s power (drawn, or given). No view, or a value that is not finite: 0 and
     * unavailable.
     */
    static Sensor.Reading power(ControlInput input, ShaftTrains.View shaft, ElectricStores.View store, long tick) {
        double value = Double.NaN;
        switch (input.role()) {
            case SHAFT_POWER -> value = shaft == null ? Double.NaN : shaft.shaftPower();
            case SHAFT_DEMAND -> value = shaft == null ? Double.NaN : shaft.demand();
            case ELECTRIC_POWER -> value = electricMachine(shaft) ? shaft.electricPower() : store == null ? Double.NaN : store.power();
            default -> {}
        }
        boolean available = Double.isFinite(value);
        return new Sensor.Reading(input.instance(), input.kind(), input.channel(), available ? value : 0, 0, 0, Math.max(0, tick),
                available ? Instrument.Availability.AVAILABLE : Instrument.Availability.UNAVAILABLE);
    }
}
