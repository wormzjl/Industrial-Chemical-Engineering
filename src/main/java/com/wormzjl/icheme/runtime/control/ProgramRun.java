package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.ShaftUnit;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.control.SearchLaw;
import com.wormzjl.icheme.science.control.Signal;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A control box's saved program at a cadence (batch 2026-12-01-control-system, brief 3), in place of its one loop. It has no
 * world in its signature: it reads the plant through a {@link Plant} ({@code ControlLaw} on the world; a fake in a unit test).
 * In order:
 * <ol>
 * <li>Tags: a {@code Tag} block reads its input's reading in the unit that gives the dimension it asks (the primary or the
 * secondary one, as {@code ControlLaw.measured} picks; a plain number the primary one); bad where the input is unknown, not
 * wired to the box, without an available reading, or offers no such unit. A state reads on at 1 (a gas alarm's 2 too).</li>
 * <li>Handles before the scan, in program order: the first that holds closes the handle for this scan and is its status:
 * {@link #MISSING_DEVICE} (no registration and no column loop), {@link #OUTPUT_RESERVED}, {@link #NO_DATA_LINK},
 * {@link #NO_SUCH_HANDLE} (the host no longer offers that handle).</li>
 * <li>Holds: a {@code Hold} whose pv is wired straight from a {@code Tag} and whose output reaches only one open
 * {@code Handle}, where the tag's kind is one the simple form regulates ({@link ControlLaw#regulated}) and
 * {@link ControlOutputs#resolve} on that sensor, device and the settings the pair stands for gives that very handle, is a
 * native pair: the engine's law ({@link HoldLaws}) after the simple form's remaining checks, each a refusal
 * of the hold. The output reaches its handle straight, or through {@code Min} and {@code Max} blocks only on a control
 * valve's handle (an override), where the handle's write names the handle as any other hold's does. A level also pairs with
 * its valve's mass-flow handle, where its law's volume flow does not fit. Behind a select (which compares its inputs in one
 * unit) and on that mass-flow handle, the law's answer is put in the hold's own dimension, a flow in the other flow unit by
 * the density in the valve's pipe ({@link #NO_DENSITY} where there is none). Every other hold runs {@link SearchLaw#LAW} on its own cells;
 * a hold whose only handle is closed does not run.</li>
 * <li>One scan on the box's cells, over the process seconds since the box's last scan (0 at its first).</li>
 * <li>Writes, each open handle: a good signal through {@link ControlLaw#write}, the rule both forms share (a native pair's
 * valve as the simple form's; any other valve write of its handle's own source, a negative or non-finite target refused as
 * {@link #INVALID_SETTINGS}); a bad signal, or one a refusal left unwritten, takes the handle's fail action (VALUE its value,
 * RELEASE nothing, HOLD the plan in force). A closed handle holds its plan in force, unless it is reserved.</li>
 * <li>Status: the first closed handle's, else the first refusal, else {@link #NO_SIGNAL} where a handle's signal was bad (brief
 * 4: a dead tag reads as a simple loop's), else {@link #INVALID_SETTINGS} where a write was refused, else the scan's notice,
 * else {@link #CONTROLLING}; with {@link #LAST_SETPOINT} where a plan in force was put again.</li>
 * </ol>
 */
final class ProgramRun {
    private ProgramRun() {}

    static final String CONTROLLING = "CONTROLLING", MISSING_DEVICE = "MISSING DEVICE", OUTPUT_RESERVED = "OUTPUT RESERVED",
            NO_DATA_LINK = "NO DATA LINK", NO_SUCH_HANDLE = "NO SUCH HANDLE", NOT_SAME_PROCESS = "NOT SAME PROCESS",
            // A drive on a pressure more than two unit boundaries from it (CHECK_VALVE_CUT_PLAN.md section 15); ControlColumns names it too.
            TOO_MANY_BOUNDARIES = "TOO MANY UNIT BOUNDARIES",
            UNIT_UNAVAILABLE = "UNIT UNAVAILABLE",
            SELECT_FLOW_OR_LEVEL = "SELECT FLOW OR LEVEL", INVALID_SETTINGS = "INVALID SETTINGS", NO_SIGNAL = "NO SIGNAL",
            // A native answer behind a select that needs the valve pipe's density to reach the hold's unit, with none there.
            NO_DENSITY = "NO DENSITY",
            OUTPUT_CONFLICT = "OUTPUT CONFLICT", LAST_SETPOINT = " · LAST SETPOINT",
            // Brief 9: an exchanger side with no bypass; a fitted bypass whose valves or ties are not in place (the trim's word).
            NO_BYPASS_FITTED = "NO BYPASS FITTED", BYPASS_CONTROL_UNAVAILABLE = "BYPASS CONTROL UNAVAILABLE";

    /** What a program's run reads of the plant: {@code ControlLaw} on the world. */
    interface Plant {
        /** Whether box {@code panel}'s cables reach host {@code host}. */
        boolean wired(UUID panel, long host);

        /** Host {@code host}'s registered device, or null. */
        PhysicalFluidTopology.Device device(long host);

        /** Host {@code host}'s shaft unit (brief 8: a drive or a generator), or null. */
        default ShaftUnit shaft(long host) {
            return null;
        }

        /** The column unit whose loop host {@code host} plans (a column's host or feed valve), 0 for none. */
        long columnLoop(long host);

        /** Whether host {@code host}'s control is reserved by its equipment. */
        boolean reserved(long host);

        /** Whether heat side {@code host}'s fitted bypass cannot act now (brief 9); false where it has none. */
        default boolean trimUnavailable(long host) {
            return false;
        }

        /** The handles host {@code host} offers now ({@link ControlOutputs#channels}). */
        List<ControlOutput> channels(long host);

        /** Whether a sensor whose source is {@code source} and host {@code host} stand on one process (one solve). */
        boolean coupled(long source, long host);

        /** The action the topology gives a valve {@code host} on a sensor at {@code sensorHost}, or null. */
        ControlSettings.Action action(long sensorHost, long host);

        /** The same for a pressure read at {@code sensorSource}, by the gas joined to it ({@code GasPocket}): asked where the lines alone do not tell, as in a loop or at a pipe. Null where that does not either. */
        default ControlSettings.Action gasAction(long sensorSource, long host) {
            return null;
        }

        /** The engine's law of a native pair keyed {@code key}, on {@code settings}. */
        Scan.Regulator nativeLaw(UUID key, ControlSettings settings, ControlInput sensor, Sensor.Reading reading, ControlOutput output,
                                 long unit);

        /** The plan in force for handle {@code output} (as the simple form keeps it as its last setpoint), or null. */
        Put inForce(ControlOutput output);

        /**
         * What handle {@code output} stands at now, in its kind's dimension: where a search hold takes over. A valve's flow or
         * inlet pressure at its island's last solve; any other handle's plan in force, else the device's own set value; NaN where
         * neither is known.
         */
        default double standing(ControlOutput output) {
            return Double.NaN;
        }

        /** The fluid's density, kg/m³, in the pipe of valve {@code host} at its island's last solve; NaN where none is known. */
        default double density(long host) {
            return Double.NaN;
        }
    }

    /** A plan put again: the handle it is kept under and its write. */
    record Put(ControlOutput key, HandleWrite write) {}

    /**
     * A run's outcome: the box's status line, its handle writes, the memory after its scan (cells and delayed outputs), and
     * every block's outputs at that scan by block id (brief 5: the values the Program page shows on its wires); null where
     * the program did not scan; {@code alarms} its {@code Alarm} blocks raised at that scan (brief 15), empty where it did not scan.
     */
    record Result(String status, Map<ControlOutput, HandleWrite> writes, Scan.Memory memory, Map<String, Signal[]> values,
                  List<Scan.Raised> alarms) {
        Result {
            alarms = List.copyOf(alarms);
        }
    }

    /** The refusal of a press of a block that is no {@code Push} block of the box's running program. */
    static final String NO_SUCH_BLOCK = "NO SUCH BLOCK";

    /**
     * {@code memory} with an operator's press of push block {@code block} of {@code facts} pending (brief 5): its cell 0 is 1, so
     * its next scan gives it on and clears it. Null where {@code facts} holds no push block {@code block}.
     */
    static Scan.Memory press(ProgramFacts facts, Scan.Memory memory, String block) {
        return facts.block(block) instanceof Block.Push ? memory.with(block, new double[] {1}) : null;
    }

    /**
     * A native pair: its tag, sensor and reading, the reading's unit for the tag, its handle, device, column unit and action;
     * whether its hold's output goes straight to the handle (else through {@code Min} and {@code Max} blocks); and whether the
     * law's answer is put in the hold's own dimension (behind a select, or a level on a mass-flow handle).
     */
    private record Pair(Block.Tag tag, ControlInput sensor, Sensor.Reading reading, Sensor.Unit unit, ControlOutput output,
                        PhysicalFluidTopology.Device device, long column, ControlSettings.Action action, boolean straight,
                        boolean holdUnit) {}

    /** The one {@code Handle} a hold's output reaches, and whether straight (no {@code Min} or {@code Max} on the way). */
    private record Reach(Block.Handle handle, boolean straight) {}

    /** A program edit's refusal where two of its handles hold one claim (a valve's flow and its pressure; one set point twice). */
    static final String OUTPUT_WRITTEN_TWICE = "OUTPUT WRITTEN TWICE";

    /**
     * Box {@code panel}'s live catalog at an edit's Apply: a tag is known where its input exists and the box's cables reach its
     * host, in the asked dimension where its kind offers it (its primary or secondary unit's), else in its primary one (so the
     * compile refuses a tag block of another dimension); a handle of {@code next} where the box's cables reach its host and
     * the host offers it now.
     */
    static ProgramCompiler.Catalog live(Plant plant, UUID panel, ProgramFacts next, Map<UUID, ControlInput> sensors) {
        return new ProgramCompiler.Catalog() {
            @Override
            public Dimension tag(UUID tag, Dimension asked) {
                var input = sensors.get(tag);
                if (input == null || !plant.wired(panel, input.key().host())) return null;
                var primary = ControlTemplates.dimension(Sensor.primaryUnit(input.kind()));
                var secondary = Sensor.secondaryUnit(input.kind()).map(ControlTemplates::dimension).orElse(null);
                return primary == asked || secondary == asked ? asked : primary;
            }

            @Override
            public Dimension handle(UUID handle) {
                for (var output : next.handles().values())
                    if (output.id().equals(handle))
                        return plant.wired(panel, output.host()) && plant.channels(output.host()).contains(output) ? output.dimension() : null;
                return null;
            }
        };
    }

    /**
     * Why box {@code panel} refuses program {@code next} at Apply, as the operator reads it: the compile's reason in words and
     * its block ({@code UNKNOWN TAG pv}), or {@link #OUTPUT_WRITTEN_TWICE} and the second handle block on one claim; null where
     * it is accepted.
     */
    static String refusal(Plant plant, UUID panel, ProgramFacts next, Map<UUID, ControlInput> sensors) {
        return refusal(plant, panel, next, sensors, com.wormzjl.icheme.science.control.Program.LIMIT);
    }

    /**
     * As {@link #refusal(Plant, UUID, ProgramFacts, Map)} for a panel whose program holds at most {@code limit} blocks (brief 7: a
     * built-in controller's 32): a longer one is refused as the compiler refuses one over its own limit, naming the first block
     * over it.
     */
    static String refusal(Plant plant, UUID panel, ProgramFacts next, Map<UUID, ControlInput> sensors, int limit) {
        var blocks = next.program().blocks();
        if (blocks.size() > limit) return words(ProgramCompiler.Reason.TOO_MANY_BLOCKS) + " " + blocks.get(limit).id();
        try {
            ProgramCompiler.compile(next.program(), live(plant, panel, next, sensors));
        } catch (ProgramCompiler.Refused refused) {
            return words(refused.reason()) + " " + refused.block();
        }
        var claims = new java.util.HashSet<ControlService.Claim>();
        for (var block : next.program().blocks())
            if (block instanceof Block.Handle h && !claims.add(ControlService.Claim.of(next.handles().get(h.id()))))
                return OUTPUT_WRITTEN_TWICE + " " + h.id();
        return null;
    }

    /** A compile refusal's reason as the operator reads it: its name with spaces. */
    static String words(ProgramCompiler.Reason reason) {
        return reason.name().replace('_', ' ');
    }

    /** The state key of a native pair's laws: box {@code panel}'s hold block {@code block}. Never saved. */
    static UUID key(UUID panel, String block) {
        return UUID.nameUUIDFromBytes(("icheme:program-hold:" + panel + ":" + block).getBytes(StandardCharsets.UTF_8));
    }

    /** A scan's memory: {@code last}, the box's last scan, with the box's saved {@code cells} over it (after a load, only those). */
    static Scan.Memory memory(Map<String, double[]> cells, Scan.Memory last) {
        var memory = last;
        for (var e : cells.entrySet()) memory = memory.with(e.getKey(), e.getValue());
        return memory;
    }

    /** The cells of {@code memory} box program {@code facts} keeps (every memory block's but a push's). */
    static Map<String, double[]> cells(ProgramFacts facts, Scan.Memory memory) {
        var out = new HashMap<String, double[]>();
        for (var block : facts.program().blocks()) {
            var cells = memory.cells(block.id());
            if (cells != null && facts.keeps(block.id(), cells)) out.put(block.id(), cells);
        }
        return out;
    }

    /**
     * A program that does not scan this cadence, with status {@code status} (an output conflict, settings a law refused): the
     * plan in force of each of its handles is put again.
     */
    static Result hold(Plant plant, ProgramFacts facts, String status, Scan.Memory memory) {
        var writes = new LinkedHashMap<ControlOutput, HandleWrite>();
        boolean held = false;
        for (var block : facts.program().blocks())
            if (block instanceof Block.Handle h) held |= putAgain(plant, facts.handles().get(h.id()), writes);
        return new Result(held ? status + LAST_SETPOINT : status, writes, memory, null, List.of());
    }

    /**
     * The tick box {@code panel}'s program counts time by at online tick {@code now}: the oldest tick among the readings its tags
     * read, {@code now} where it reads none. A control acts once on a reading: while a network's committed tick stands (it is held,
     * or its solve runs long), so do the timers, ramps, totalizers and searches of the programs that read it. A tag without a good
     * reading counts for nothing (a meter that never read, a thermometer in a line that stands still).
     */
    static long clock(Plant plant, UUID panel, ProgramFacts facts, Map<UUID, ControlInput> sensors, Map<UUID, Sensor.Reading> readings, long now) {
        long oldest = now;
        for (var block : facts.program().blocks())
            if (block instanceof Block.Tag tag && read(plant, panel, sensors, readings, tag.tag(), tag.dimension()).good())
                oldest = Math.min(oldest, readings.get(tag.tag()).tick());
        return oldest;
    }

    /**
     * Box {@code panel}'s program {@code facts} (revision {@code revision}, compiled as {@code compiled}) at one scan, which
     * covers {@code seconds} of process time (brief 4: those its readings moved on since the box's last scan, {@link #clock}; 0 at its first).
     */
    static Result run(Plant plant, UUID panel, long revision, ProgramFacts facts, ProgramCompiler.Compiled compiled,
                      Map<UUID, ControlInput> sensors, Map<UUID, Sensor.Reading> readings, Scan.Memory memory, double seconds) {
        var program = facts.program();
        var blocks = program.blocks();
        // 2. Handles before the scan.
        var closed = new HashMap<String, String>();
        for (var block : blocks)
            if (block instanceof Block.Handle h) {
                var status = closure(plant, panel, facts.handles().get(h.id()));
                if (status != null) closed.put(h.id(), status);
            }
        // 3. Holds: the native pairs, and the holds whose only handle is closed.
        var pairs = new HashMap<String, Pair>();
        var shut = new HashMap<String, String>();
        var reached = new HashMap<String, ControlOutput>();
        // The holds of the search law behind a select, with the handle the select leads to.
        var selected = new HashMap<String, Block.Handle>();
        for (int i = 0; i < blocks.size(); i++)
            if (blocks.get(i) instanceof Block.Hold hold) {
                var reach = reach(facts, hold);
                if (reach == null) continue;
                var handle = reach.handle();
                reached.put(hold.id(), facts.handles().get(handle.id()));
                if (closed.containsKey(handle.id())) shut.put(hold.id(), closed.get(handle.id()));
                else {
                    var pair = pair(plant, compiled, i, facts.handles().get(handle.id()), reach.straight(), sensors, readings);
                    if (pair != null) pairs.put(hold.id(), pair);
                    else if (!reach.straight()) selected.put(hold.id(), handle);
                }
            }
        var regulator = new Scan.Regulator() {
            String refusal;

            @Override
            public Scan.Regulated hold(Block.Hold block, Signal pv, Signal sp, double[] cells, double seconds) {
                var off = shut.get(block.id());
                if (off != null) {
                    // Its output is another's now, not its own last one put again: it takes over anew when it comes back.
                    if (off.equals(OUTPUT_RESERVED)) SearchLaw.restart(cells);
                    return Scan.Regulated.refusal(off, block.out());
                }
                var pair = pairs.get(block.id());
                var answer = pair != null ? nativeHold(plant, panel, pair, block, pv, sp, cells, seconds)
                        : SearchLaw.LAW.hold(block, pv, sp, cells, seconds, SearchLaw.starts(cells) ? standing(block) : Double.NaN);
                if (answer.refused() && refusal == null) refusal = answer.status();
                return answer;
            }

            /** What {@code block}'s output stands at: its handle, or the reading of the hold whose target it is (a cascade). */
            private double standing(Block.Hold block) {
                var output = reached.get(block.id());
                if (output != null) return plant.standing(output);
                String inner = null;
                for (var wire : program.wires())
                    if (wire.from().equals(block.id())) {
                        if (inner != null || wire.in() != 1 || !(facts.block(wire.to()) instanceof Block.Hold)) return Double.NaN;
                        inner = wire.to();
                    }
                for (var wire : program.wires())
                    if (wire.to().equals(inner) && wire.in() == 0 && facts.block(wire.from()) instanceof Block.Tag tag) {
                        var signal = read(plant, panel, sensors, readings, tag.tag(), tag.dimension());
                        return signal.good() ? signal.value() : Double.NaN;
                    }
                return Double.NaN;
            }
        };
        // 1 and 4. The tags, and the scan.
        var result = Scan.run(compiled, new Scan.Inputs() {
            @Override
            public Signal tag(UUID tag, Dimension asked) {
                return read(plant, panel, sensors, readings, tag, asked);
            }

            @Override
            public Scan.Regulator regulator() {
                return regulator;
            }
        }, memory, seconds);
        // A hold whose output a select passed over goes on from the one that won.
        var next = result.memory();
        for (var e : selected.entrySet()) {
            var won = result.handles().get(e.getValue().handle());
            var cells = next.cells(e.getKey());
            if (won != null && won.good() && cells != null && SearchLaw.passedOver(cells, won.value())) next = next.with(e.getKey(), cells);
        }
        // 5. Writes.
        var byHandle = new HashMap<ControlOutput, Pair>();
        for (var pair : pairs.values()) if (pair.straight()) byHandle.put(pair.output(), pair);
        var writes = new LinkedHashMap<ControlOutput, HandleWrite>();
        boolean held = false, invalid = false, bad = false;
        String firstClosed = null;
        for (var block : blocks) {
            if (!(block instanceof Block.Handle h)) continue;
            var output = facts.handles().get(h.id());
            var status = closed.get(h.id());
            if (status != null) {
                if (firstClosed == null) firstClosed = status;
                if (!status.equals(OUTPUT_RESERVED)) held |= putAgain(plant, output, writes);
                continue;
            }
            var pair = byHandle.get(output);
            var identity = pair != null ? pair.sensor().instance() : output.id();
            var signal = result.handles().get(h.handle());
            if (signal != null && signal.good()) {
                var write = write(plant, output, signal.value(), pair != null ? signal.dimension() : output.dimension(), identity, revision);
                if (write != null) {
                    writes.put(output, write);
                    continue;
                }
                invalid = true;
            } else bad = true;
            switch (h.fail()) {
                case VALUE -> {
                    var write = write(plant, output, h.failValue(), output.dimension(), identity, revision);
                    if (write != null) writes.put(output, write);
                    else invalid = true;
                }
                case RELEASE -> {}
                case HOLD -> held |= putAgain(plant, output, writes);
            }
        }
        // 6. Status.
        String status = firstClosed != null ? firstClosed
                : regulator.refusal != null ? regulator.refusal
                : bad ? NO_SIGNAL
                : invalid ? INVALID_SETTINGS
                : result.status() != null ? result.status()
                : CONTROLLING;
        return new Result(held ? status + LAST_SETPOINT : status, writes, next, result.values(), result.alarms());
    }

    /**
     * Why handle {@code output} is closed for box {@code panel}'s scan, in this order; null where it is open. A held hand value
     * (brief 15) is closed by the same rule.
     */
    static String closure(Plant plant, UUID panel, ControlOutput output) {
        long host = output.host();
        if (plant.device(host) == null && plant.columnLoop(host) == 0 && plant.shaft(host) == null) return MISSING_DEVICE;
        if (plant.reserved(host)) return OUTPUT_RESERVED;
        if (!plant.wired(panel, host)) return NO_DATA_LINK;
        // An exchanger side with no bypass (brief 9, owner decision of 2026-12-02): nothing a controller may work there.
        if (output.kind().heat() && ControlOutputs.noBypass(plant.device(host))) return NO_BYPASS_FITTED;
        if (!plant.channels(host).contains(output)) return NO_SUCH_HANDLE;
        if (output.kind().heat() && plant.trimUnavailable(host)) return BYPASS_CONTROL_UNAVAILABLE;
        return null;
    }

    /**
     * The one Handle block {@code hold}'s output reaches, straight or through {@code Min} and {@code Max} blocks only, or null:
     * every wire on the way leads to a select or to that handle, and every select's output leads on.
     */
    private static Reach reach(ProgramFacts facts, Block.Hold hold) {
        Block.Handle only = null;
        boolean straight = true;
        var from = new java.util.ArrayDeque<String>(List.of(hold.id()));
        var seen = new java.util.HashSet<String>();
        while (!from.isEmpty()) {
            var id = from.poll();
            if (!seen.add(id)) continue;
            int wires = 0;
            for (var wire : facts.program().wires()) {
                if (!wire.from().equals(id)) continue;
                wires++;
                switch (facts.block(wire.to())) {
                    case Block.Handle h -> {
                        if (only != null && !only.id().equals(h.id())) return null;
                        only = h;
                    }
                    case Block.Min m -> {
                        straight = false;
                        from.add(m.id());
                    }
                    case Block.Max m -> {
                        straight = false;
                        from.add(m.id());
                    }
                    case null, default -> {
                        return null;
                    }
                }
            }
            if (wires == 0) return null;
        }
        return only == null ? null : new Reach(only, straight);
    }

    /** The one output hold {@code hold} of program {@code facts} reaches, or null where it reaches none or several. */
    static ControlOutput reached(ProgramFacts facts, Block.Hold hold) {
        var reach = reach(facts, hold);
        return reach == null ? null : facts.handles().get(reach.handle().id());
    }

    /**
     * The native pair of the hold at {@code hold} in the program and its handle {@code output}, which its output reaches
     * {@code straight} or through selects, or null where it is none.
     */
    private static Pair pair(Plant plant, ProgramCompiler.Compiled compiled, int hold, ControlOutput output, boolean straight,
                             Map<UUID, ControlInput> sensors, Map<UUID, Sensor.Reading> readings) {
        var pv = compiled.sources().get(hold).get(0);
        if (pv.delayed() || !(compiled.program().blocks().get(pv.block()) instanceof Block.Tag tag)) return null;
        if (output.kind() == ControlOutput.Kind.VALVE_SWITCH || output.kind() == ControlOutput.Kind.DIVERTER_OUTLET) return null;
        // Behind a select only a control valve's set point: its answer can be put in the hold's unit (nativeHold).
        if (!straight && !valveSetPoint(output.kind())) return null;
        var sensor = sensors.get(tag.tag());
        var reading = readings.get(tag.tag());
        var unit = reading == null ? null : unit(reading, tag.dimension());
        if (sensor == null || unit == null) return null;
        // A drive's pair (brief 8) is native where the simple form's would resolve the same handle: its own speed and a
        // generator's own power too.
        var shaft = plant.shaft(output.host());
        if (shaft != null) {
            var stands = new ControlSettings("", false, sensor.instance(), output.host(), unit, 0, ControlSettings.Action.OUTLET);
            return output.equals(ControlOutputs.drive(stands, sensor, shaft))
                    ? new Pair(tag, sensor, reading, unit, output, null, 0, ControlSettings.Action.OUTLET, straight, !straight) : null;
        }
        // A pair is native only where the simple form's law regulates the tag's kind; any other tag (a composition, a power,
        // an index, an alarm) is held by the search law on any handle (brief 6: a still's reflux held by a composition).
        if (!ControlLaw.regulated(sensor.kind())) return null;
        long host = output.host();
        var device = plant.device(host);
        long column = plant.columnLoop(host);
        var action = switch (output.kind()) {
            case STILL_FIRING -> ControlSettings.Action.INLET;
            case VALVE_MASS_FLOW, VALVE_VOLUME_FLOW, VALVE_PRESSURE -> {
                var topology = plant.action(sensor.key().host(), host);
                if (topology == null && sensor.kind() == Sensor.Kind.PRESSURE) topology = plant.gasAction(sensor.source(), host);
                yield topology != null ? topology : ControlSettings.Action.OUTLET;
            }
            default -> ControlSettings.Action.OUTLET;
        };
        var stands = new ControlSettings("", false, sensor.instance(), host, unit, 0, action);
        var resolved = ControlOutputs.resolve(stands, sensor, device, column);
        // A level's law answers its valve's volume flow; the same valve's mass-flow handle takes it in kg/s (nativeHold).
        boolean levelOnMass = sensor.kind() == Sensor.Kind.LEVEL && output.kind() == ControlOutput.Kind.VALVE_MASS_FLOW
                && ControlOutput.of(host, ControlOutput.Kind.VALVE_VOLUME_FLOW).equals(resolved);
        // A pressure's law on a valve that lets gas in answers a mass flow, which the valve takes on any of its handles; a select compares it only as that.
        boolean filling = sensor.kind() == Sensor.Kind.PRESSURE && action == ControlSettings.Action.INLET && straight && valveSetPoint(output.kind())
                && ControlOutput.of(host, ControlOutput.Kind.VALVE_MASS_FLOW).equals(resolved);
        return output.equals(resolved) || levelOnMass || filling
                ? new Pair(tag, sensor, reading, unit, output, device, column, action, straight, !straight || levelOnMass) : null;
    }

    /** A control valve's flow or pressure set point: the handles whose native answer a select may compare. */
    private static boolean valveSetPoint(ControlOutput.Kind kind) {
        return kind == ControlOutput.Kind.VALVE_MASS_FLOW || kind == ControlOutput.Kind.VALVE_VOLUME_FLOW
                || kind == ControlOutput.Kind.VALVE_PRESSURE;
    }

    /**
     * A native pair's hold: the simple form's remaining checks in its order, each a refusal (a cadenced output needs no
     * coupling; a column loop's sensor is a flow or a level), then the engine's law on the settings the pair stands for, with
     * the sp's value as the target ({@link #INVALID_SETTINGS} where the record refuses it).
     */
    private static Scan.Regulated nativeHold(Plant plant, UUID panel, Pair pair, Block.Hold block, Signal pv, Signal sp, double[] cells, double seconds) {
        var sensor = pair.sensor();
        long host = pair.output().host();
        if (pair.device() == null && pair.column() == 0) {
            // A drive's pair (brief 8): its law checks the coupling on the regulated casing.
            if (sensor.physical() == null && pair.unit() == Sensor.Unit.CUBIC_METRE_PER_SECOND && !BuiltInInputs.volumeAvailable(sensor))
                return Scan.Regulated.refusal(UNIT_UNAVAILABLE, block.out());
        } else if (pair.column() == 0) {
            var device = pair.device();
            boolean onOff = device.control() instanceof FlowControl.ControlValve valve && valve.onOffValve();
            boolean cadenced = device.stillPot() || device.kind() == TopologyCompiler.Kind.DIVERTER_VALVE || onOff;
            if (!cadenced && !plant.coupled(sensor.source(), host)) return Scan.Regulated.refusal(NOT_SAME_PROCESS, block.out());
            if (sensor.physical() == null && pair.unit() == Sensor.Unit.CUBIC_METRE_PER_SECOND && !BuiltInInputs.volumeAvailable(sensor))
                return Scan.Regulated.refusal(UNIT_UNAVAILABLE, block.out());
        } else if (sensor.kind() != Sensor.Kind.FLOW && sensor.kind() != Sensor.Kind.LEVEL)
            return Scan.Regulated.refusal(SELECT_FLOW_OR_LEVEL, block.out());
        ControlSettings settings;
        try {
            settings = new ControlSettings("", true, sensor.instance(), host, pair.unit(), sp.value(), pair.action());
        } catch (IllegalArgumentException refused) {
            return Scan.Regulated.refusal(INVALID_SETTINGS, block.out());
        }
        var answer = plant.nativeLaw(key(panel, block.id()), settings, sensor, pair.reading(), pair.output(), pair.column())
                .hold(block, pv, sp, cells, seconds);
        return pair.holdUnit() ? inHoldUnit(plant, host, block, answer) : answer;
    }

    /**
     * A native answer in hold {@code block}'s own dimension (behind a select, which compares it; a level's on a mass-flow handle,
     * whose plan in force is a mass flow): a mass flow and a volume
     * flow turn into each other by the density in valve {@code host}'s pipe ({@link #NO_DENSITY} where none is known); an answer
     * already in that dimension, or refused, stays.
     */
    private static Scan.Regulated inHoldUnit(Plant plant, long host, Block.Hold block, Scan.Regulated answer) {
        var out = answer.out();
        if (answer.refused() || !out.good() || out.dimension() == block.out()) return answer;
        boolean toMass = out.dimension() == Dimension.VOLUME_FLOW && block.out() == Dimension.MASS_FLOW;
        boolean toVolume = out.dimension() == Dimension.MASS_FLOW && block.out() == Dimension.VOLUME_FLOW;
        if (!toMass && !toVolume) return answer;
        double density = plant.density(host);
        if (!(density > 0) || !Double.isFinite(density)) return Scan.Regulated.refusal(NO_DENSITY, block.out());
        double value = toMass ? out.value() * density : out.value() / density;
        return new Scan.Regulated(Signal.of(value, block.out()), answer.status(), false);
    }

    /** Tag {@code tag} in dimension {@code asked}, as box {@code panel} reads it. */
    static Signal read(Plant plant, UUID panel, Map<UUID, ControlInput> sensors, Map<UUID, Sensor.Reading> readings,
                               UUID tag, Dimension asked) {
        var input = sensors.get(tag);
        if (input == null || !plant.wired(panel, input.key().host())) return Signal.bad(asked);
        var reading = readings.get(tag);
        if (reading == null || reading.availability() != Instrument.Availability.AVAILABLE) return Signal.bad(asked);
        var unit = unit(reading, asked);
        if (unit == null) return Signal.bad(asked);
        double value = unit == reading.unit() ? reading.value() : reading.secondary();
        return asked == Dimension.STATE ? Signal.state(value >= 1) : Signal.of(value, asked);
    }

    /** The unit of {@code reading} that gives dimension {@code asked}: its own, its secondary one, or for a plain number its own. */
    static Sensor.Unit unit(Sensor.Reading reading, Dimension asked) {
        if (ControlTemplates.dimension(reading.unit()) == asked) return reading.unit();
        var secondary = reading.secondaryUnit().orElse(null);
        if (secondary != null && ControlTemplates.dimension(secondary) == asked) return secondary;
        return asked == Dimension.NUMBER && ControlTemplates.dimension(reading.unit()).numeric() ? reading.unit() : null;
    }

    /**
     * The write of {@code value} to open handle {@code output}; null where it is refused (a valve's target below 0 or not finite).
     * A held hand value (brief 15) is written by this one rule too.
     */
    static HandleWrite write(Plant plant, ControlOutput output, double value, Dimension dimension, UUID identity, long revision) {
        var kind = output.kind();
        boolean valve = kind == ControlOutput.Kind.VALVE_MASS_FLOW || kind == ControlOutput.Kind.VALVE_VOLUME_FLOW
                || kind == ControlOutput.Kind.VALVE_PRESSURE;
        if (valve && !(value >= 0 && Double.isFinite(value))) return null;
        try {
            long host = output.host();
            return ControlLaw.write(output, value, dimension, plant.device(host), identity, revision, plant.columnLoop(host)).write();
        } catch (IllegalArgumentException refused) {
            return null;
        }
    }

    /** Puts handle {@code output}'s plan in force again into {@code writes}; whether there was one. */
    private static boolean putAgain(Plant plant, ControlOutput output, Map<ControlOutput, HandleWrite> writes) {
        var put = plant.inForce(output);
        if (put == null) return false;
        writes.put(put.key(), put.write());
        return true;
    }
}
