package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.client.gui.control.ProgramDraft;
import com.wormzjl.icheme.client.gui.control.ProgramTemplates;
import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.runtime.control.ProgramFacts;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Block.Compare;
import com.wormzjl.icheme.science.control.Block.Timer;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Wire;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * The programs of the reaction test world's controller boxes (batch 2026-12-23-test-world-hydroprocessing, CONTROL_SCHEME.md): what lets a pump, a
 * fuel valve or a flow run, on from the build. One box works one device, so every condition of a pump stands in its one program. Each program lets
 * go and comes back by itself. A flow is compared by its size, so the way a meter's pipe was laid does not matter. With no reading a pump stands and
 * a fuel valve shuts.
 */
public final class HydroControls {
    private HydroControls() {}

    /**
     * The process time the hydrogen stands before the oil may come, the time it is short before the oil goes, three cycles of a reactor and its
     * controller, and the time it is gone, two cycles, s: when the oil or a compressor starts a reactor's inlet gives under half of its hydrogen for one cycle, whose one
     * reading a program can scan at both its ends, 20 s apart.
     */
    static final double STANDS = 60, SHORT = 60, GONE = 40;
    /**
     * The share of the high mark under which the hydrogen is short, 0.75 of the sheet's flow where the mark is 0.9. A compressor takes a volume: on gas at 80 °C, as it
     * comes back after an outage, the same flow weighs a tenth less, and with one mark for both the pump stopped and started for good (measured, U-300: 0.44 to 0.46 kg/s of 0.506).
     */
    static final double SCARCE = 5 / 6.;
    /** The level a drum behind a pump stops it at, and the one that lets it run again, percent. */
    static final double DRUM_FULL = 85, DRUM_ROOM = 65;
    /**
     * The thermowell the station's board calls hot and the one that stops the oil, K ({@code HYDROPROCESSING_DESIGN_BASIS.md}): 416 and 427 °C in the units whose vessels are
     * designed for 440 °C, 425 and 440 °C in the residue unit, whose reactors run hotter. The limits are the vessel's, whatever the bed runs at.
     */
    static final Limits TREATING = new Limits(689.15, 700.15), RESIDUE = new Limits(698.15, 713.15);
    /** The process time a bed stands under the limit before the oil comes back, s. */
    static final double BED_COOL = 120;
    /** The level a pump runs on and the one it stands under, percent: the liquid at its eye. */
    static final double HOLDS_OIL = 6, RUNS_DRY = 3;
    /** The suction pressure a wash pump runs on and the one it stands under, Pa: half of its header's 5 bar, and water that still fills its cylinders. */
    static final double HEADER_STANDS = 2.5e5, HEADER_GONE = 1.5e5;
    /**
     * The layer of oil on a drum's water that opens its oil valve and the one that shuts it, m; and the least liquid it is looked for in, m over the body's bottom: an
     * empty drum reads 0 on both levels, which is no layer.
     */
    static final double SKIM_HIGH = .10, SKIM_LOW = .05, SKIM_LEAST = .3;
    /** What the station's board calls a drum high, percent; the hydrogen sulfide it calls a treated gas sour at, by moles, and the band on each side of it. */
    static final double DRUM_HIGH = 75, GAS_SOUR = 50e-6, SOUR_BAND = 5e-6;
    /** An alarm's priority: a pump or a fuel valve that was stopped, and a reading on its way there. */
    private static final int STOPPED = 1, WARNS = 2;

    /** The hydrogen a pump's oil waits for: the line's meter, and the marks, kg/s, over which it stands and under which it is gone; it is short under {@link #SCARCE} of the first. */
    record Hydrogen(UUID meter, double high, double low) {
        Hydrogen {
            if (!(low > 0 && low < high)) throw new IllegalArgumentException("Marks " + high + ", " + low);
        }
    }

    /** A drum behind the pump, by its level's reading. */
    record Drum(String tag, UUID level) {
    }

    /** A reactor's limits, by its hottest thermowell, K: the alarm's and the one that stops its oil. */
    record Limits(double alarm, double stop) {
        Limits {
            if (!(alarm > 273.15 && alarm < stop)) throw new IllegalArgumentException("Limits " + alarm + ", " + stop);
        }
    }

    /** A reactor on the pump's oil, by its thermowells. */
    record Bed(String tag, List<UUID> wells, Limits limits) {
        Bed {
            Objects.requireNonNull(limits);
            wells = List.copyOf(wells);
            if (wells.isEmpty()) throw new IllegalArgumentException(tag + " has no thermowell");
        }
    }

    /** The gas an absorber treats, by its hydrogen sulfide's reading. */
    record Treated(String absorber, UUID sulfide) {
    }

    /** A drum ahead of a pump whose level, percent, the pump's flow holds, m³/s at most {@code most}. */
    record Holds(UUID level, double percent, double most) {
    }

    /**
     * What a pump takes of a column's bottoms: {@code share} of what their line passes, by the flowmeter {@code passes} at the column's outlet, and never over {@code most}, kg/s, let
     * through by the flow valve {@code valve} behind it; it runs once the column makes {@code high} of them, kg/s by its own reading {@code made}, and stands under
     * {@code low}; {@code what} its alarm calls them.
     */
    record Takes(UUID passes, long valve, UUID made, double share, double most, double high, double low, String what) {
        Takes {
            if (!(share > 0 && share <= 1 && low > 0 && low < high && most > 0)) throw new IllegalArgumentException("Share " + share + ", marks " + high + ", " + low + ", most " + most);
        }
    }

    /** A water that goes in ratio to an oil: {@code share} kg for each kg through the meters {@code oils}, at most {@code most} kg/s; the water's density, kg/m³, for a drive that holds a volume. */
    record Follows(List<UUID> oils, double share, double most, double density) {
        Follows {
            oils = List.copyOf(oils);
        }
    }

    /** The box of draft {@code draft}: its program on. */
    static ProgramFacts on(ProgramDraft draft) {
        return ControlExamples.programFacts(draft, true);
    }

    /**
     * The permissive of oil pump {@code pump} on drive {@code driver}. It runs while the hydrogen {@code hydrogen} stands, the drum {@code drum} has
     * room and the reactor {@code bed} is not near its limit (null: one whose oil cannot bring it there); {@code holds}: its flow holds the level of the drum ahead of it, and it runs from {@link #HOLDS_OIL} percent of
     * it down to {@link #RUNS_DRY} (null: the flow is its page's).
     * A thermowell reads nothing while nothing flows: it counts as cool until the hydrogen stands.
     */
    static ProgramDraft permissive(String pump, long driver, Hydrogen hydrogen, Drum drum, @Nullable Bed bed, @Nullable Holds holds) {
        return permissive(pump, driver, hydrogen, drum, bed, holds, null);
    }

    /**
     * The same for a pump that takes a column's bottoms, {@code takes}: the valve behind it lets through its share of what the outlet gives, and it runs while the column makes enough. The
     * outlet gives what the column makes less what its sump keeps to fill, so a pump that asked for its share of the make would draw its suction line dry. The outlet's own valve sets what the meter
     * reads while the bleed behind it holds the line's pressure and takes the rest, so the pump does not follow itself. A standing pump leaves the bleed's flow alone, so the run asks the make.
     * The drive keeps its page's set flow and trims itself to the valve. It sets its speed by the oil of the slice before, and the first oil gets 1 % lighter in each: at a small flow, where the
     * pump's curve is flat, that took a drive that held the flow itself under the speed the pump lifts at.
     */
    static ProgramDraft permissive(String pump, long driver, Hydrogen hydrogen, Drum drum, @Nullable Bed bed, @Nullable Holds holds, @Nullable Takes takes) {
        if (holds != null && takes != null) throw new IllegalArgumentException(pump + "'s flow has two masters");
        var s = new Sheet();
        s.size("flow", hydrogen.meter(), 0, 0);
        s.add(new Block.Constant("high", Dimension.MASS_FLOW, hydrogen.high()), 200, 40).add(new Block.Constant("scarce", Dimension.MASS_FLOW, SCARCE * hydrogen.high()), 200, 80)
                .add(new Block.Constant("low", Dimension.MASS_FLOW, hydrogen.low()), 200, 120)
                .add(new Compare("enough", Compare.Mode.ABOVE, 0, true), 320, 0, "flow", "high").add(new Compare("little", Compare.Mode.BELOW, 0, false), 320, 90, "flow", "low")
                .add(new Compare("too_little", Compare.Mode.BELOW, 0, false), 320, 45, "flow", "scarce")
                .add(new Timer("stands", Timer.Mode.ON_DELAY, STANDS), 560, 0, "enough").add(new Timer("short", Timer.Mode.ON_DELAY, SHORT), 560, 45, "too_little")
                .add(new Timer("gone", Timer.Mode.ON_DELAY, GONE), 560, 90, "little")
                .add(new Block.Or("off"), 680, 60, "short", "gone").add(new Block.Latch("hydrogen"), 800, 10, "stands", "off");
        s.add(new Block.Tag("level", drum.level(), Dimension.LEVEL_SHARE), 0, 200).add(new Block.Constant("full", Dimension.LEVEL_SHARE, (DRUM_FULL + DRUM_ROOM) / 2), 0, 245)
                .add(new Compare("drum_full", Compare.Mode.ABOVE, (DRUM_FULL - DRUM_ROOM) / 2, false), 320, 210, "level", "full").add(new Block.Not("room"), 440, 210, "drum_full");
        s.add(new Block.And("oil_may"), 920, 60, "hydrogen", "room");
        String run = "oil_may";
        if (bed != null) {
            var hottest = s.hottest(bed.wells(), 0, 320);
            s.add(new Block.Constant("cool", Dimension.TEMPERATURE, 293.15), 320, 420).add(new Block.Constant("most", Dimension.TEMPERATURE, bed.limits().stop()), 560, 420)
                    .add(new Block.Select("bed"), 440, 330, "hydrogen", hottest, "cool").add(new Compare("too_hot", Compare.Mode.ABOVE, 0, false), 680, 340, "bed", "most")
                    .add(new Timer("hot", Timer.Mode.OFF_DELAY, BED_COOL), 800, 340, "too_hot").add(new Block.Not("bed_fit"), 920, 340, "hot")
                    .add(new Block.And("run"), 1040, 90, "oil_may", "bed_fit").add(new Block.Alarm("hot_alarm", STOPPED, "OIL OFF: BED HOT (" + bed.tag() + ")"), 920, 390, "hot");
            run = "run";
        }
        if (holds != null) {
            // A centrifugal pump that turns on an empty drum draws gas into its suction, and does not prime itself again.
            s.holds(driver, holds, 620);
            s.add(new Block.Constant("low_level", Dimension.LEVEL_SHARE, (HOLDS_OIL + RUNS_DRY) / 2), 0, 710).add(new Compare("holds_oil", Compare.Mode.ABOVE, (HOLDS_OIL - RUNS_DRY) / 2, false), 200, 700, "held_level", "low_level")
                    .add(new Block.And("fed"), 1100, 160, run, "holds_oil").lost("dry", "holds_oil", pump + " OFF: LOW LEVEL", 440, 720);
            run = "fed";
        }
        if (takes != null) {
            s.size("passes", takes.passes(), 0, 620);
            s.size("made", takes.made(), 0, 740);
            s.add(new Block.Entry("share", Dimension.NUMBER, takes.share()), 200, 665).add(new Block.Ratio("ratio"), 320, 620, "passes", "share").add(new Block.Limit("range", 0, takes.most()), 440, 620, "ratio")
                    .handle("oil_flow", ControlOutput.of(takes.valve(), ControlOutput.Kind.VALVE_MASS_FLOW), 560, 620, "range");
            s.add(new Block.Constant("least_made", Dimension.MASS_FLOW, (takes.high() + takes.low()) / 2), 200, 755)
                    .add(new Compare("makes", Compare.Mode.ABOVE, (takes.high() - takes.low()) / 2, false), 320, 740, "made", "least_made")
                    .add(new Block.And("supplied"), 1100, 160, run, "makes").lost("no_feed", "makes", pump + " OFF: NO " + takes.what(), 560, 740);
            run = "supplied";
        }
        s.handle("pump", ControlOutput.of(driver, ControlOutput.Kind.DRIVE_RUN), 1160, 100, run);
        // The start is no fault: the hydrogen's alarm waits until it has stood once.
        s.lost("no_hydrogen", "hydrogen", "OIL OFF: NO HYDROGEN (" + pump + ")", 920, 150)
                .add(new Block.Alarm("full_alarm", STOPPED, "OIL OFF: DRUM HIGH (" + drum.tag() + ")"), 440, 255, "drum_full");
        return s.draft();
    }

    /**
     * The low level permissive of pump {@code pump} on drive {@code driver}: it runs once the drum {@code drum} ahead of it holds {@link #HOLDS_OIL} percent and stands
     * under {@link #RUNS_DRY}; {@code holds}: its flow holds that drum's level (null: what the drive holds is its machine's page's own, as a discharge pressure).
     */
    static ProgramDraft lowLevel(String pump, long driver, Drum drum, @Nullable Holds holds) {
        var s = new Sheet();
        s.add(new Block.Tag("level", drum.level(), Dimension.LEVEL_SHARE), 0, 0).add(new Block.Constant("low", Dimension.LEVEL_SHARE, (HOLDS_OIL + RUNS_DRY) / 2), 0, 45)
                .add(new Compare("holds_oil", Compare.Mode.ABOVE, (HOLDS_OIL - RUNS_DRY) / 2, false), 200, 10, "level", "low")
                .handle("pump", ControlOutput.of(driver, ControlOutput.Kind.DRIVE_RUN), 440, 20, "holds_oil")
                .lost("dry", "holds_oil", pump + " OFF: LOW LEVEL (" + drum.tag() + ")", 440, 70);
        if (holds != null) s.holds(driver, holds, 180);
        return s.draft();
    }

    /**
     * The low-low level switch of the drum {@code drum}, whose gas must not follow its last oil: the shutoff valves {@code valves} are open once it holds {@link #HOLDS_OIL} percent and shut
     * under {@link #RUNS_DRY}, {@code what} they let through named by its alarm. It resets by itself; with no reading they shut.
     */
    static ProgramDraft lowLow(Drum drum, List<Long> valves, String what) {
        if (valves.isEmpty()) throw new IllegalArgumentException(drum.tag() + " shuts no valve");
        var s = new Sheet();
        s.add(new Block.Tag("level", drum.level(), Dimension.LEVEL_SHARE), 0, 0).add(new Block.Constant("low", Dimension.LEVEL_SHARE, (HOLDS_OIL + RUNS_DRY) / 2), 0, 45)
                .add(new Compare("holds_oil", Compare.Mode.ABOVE, (HOLDS_OIL - RUNS_DRY) / 2, false), 200, 10, "level", "low");
        for (int i = 0; i < valves.size(); i++) s.handle("valve_" + (i + 1), ControlOutput.of(valves.get(i), ControlOutput.Kind.VALVE_SWITCH), 440, 20 + 90 * i, "holds_oil");
        s.lost("dry", "holds_oil", what + " OFF: LOW LEVEL (" + drum.tag() + ")", 440, 20 + 90 * valves.size());
        return s.draft();
    }

    /**
     * The low suction permissive of the plunger pump {@code pump} on drive {@code driver}: it runs once its suction line {@code suction} stands over {@link #HEADER_STANDS} and stands under
     * {@link #HEADER_GONE}. The pump behind the drum its water comes from stops on that drum's level; the header's pressure tells the pumps it feeds. {@code follows}: its flow follows an oil's
     * (null: what its drive holds is its page's own).
     */
    static ProgramDraft lowSuction(String pump, long driver, UUID suction, @Nullable Follows follows) {
        var s = new Sheet();
        int y = 0;
        if (follows != null) {
            s.add(new Block.Linear("volume", 1 / follows.density(), 0, Dimension.VOLUME_FLOW), 680, 20, s.inRatio(follows.oils(), follows.share(), follows.most()))
                    .handle("pump_flow", ControlOutput.of(driver, ControlOutput.Kind.DRIVE_FLOW), 800, 30, "volume");
            y = 90 * follows.oils().size() + 90;
        }
        s.add(new Block.Tag("suction", suction, Dimension.PRESSURE), 0, y).add(new Block.Constant("least_suction", Dimension.PRESSURE, (HEADER_STANDS + HEADER_GONE) / 2), 0, y + 45)
                .add(new Compare("water", Compare.Mode.ABOVE, (HEADER_STANDS - HEADER_GONE) / 2, false), 200, y + 10, "suction", "least_suction")
                .handle("pump", ControlOutput.of(driver, ControlOutput.Kind.DRIVE_RUN), 440, y + 20, "water").lost("no_water", "water", pump + " OFF: LOW SUCTION PRESSURE", 440, y + 70);
        return s.draft();
    }

    /**
     * The skimming of a lying drum that is there for its water (an amine solution's): its oil valve {@code valve} is open while oil stands on the water, from {@link #SKIM_HIGH} m
     * of it down to {@link #SKIM_LOW}. The layer is the body's level less the water's. {@code body} reads metres from the body's bottom and {@code boot} the water from the
     * boot's, {@code bootDepth} m lower, on over the boot's top.
     */
    static ProgramDraft skim(UUID body, UUID boot, double bootDepth, long valve) {
        var s = new Sheet();
        s.add(new Block.Tag("body", body, Dimension.LEVEL), 0, 0).add(new Block.Tag("water", boot, Dimension.LEVEL), 0, 45).add(new Block.Constant("boot_depth", Dimension.LEVEL, bootDepth), 0, 90)
                .add(new Block.Subtract("body_less_water"), 200, 10, "body", "water").add(new Block.Add("layer"), 320, 10, "body_less_water", "boot_depth")
                .add(new Block.Constant("skim_at", Dimension.LEVEL, (SKIM_HIGH + SKIM_LOW) / 2), 320, 70).add(new Compare("oil", Compare.Mode.ABOVE, (SKIM_HIGH - SKIM_LOW) / 2, false), 440, 10, "layer", "skim_at")
                .add(new Block.Constant("least", Dimension.LEVEL, SKIM_LEAST), 320, 130).add(new Compare("filled", Compare.Mode.ABOVE, 0, false), 440, 100, "body", "least")
                .add(new Block.And("skims"), 560, 40, "oil", "filled").handle("oil_valve", ControlOutput.of(valve, ControlOutput.Kind.VALVE_SWITCH), 680, 40, "skims");
        return s.draft();
    }

    /** A solution's strength {@code strength}, a composition channel's fraction, held at {@code share} by the water through metered valve {@code valve}, at most {@code most} kg/s: more water, less strength. With no reading, no water. */
    static ProgramDraft dilute(UUID strength, long valve, double share, double most) {
        var s = new Sheet();
        s.add(new Block.Tag("strength", strength, Dimension.FRACTION), 0, 0).add(new Block.Entry("strength_set", Dimension.FRACTION, share), 0, 45)
                .add(new Block.Hold("hold_strength", 0, most, Block.Hold.Action.REVERSE, Dimension.MASS_FLOW), 200, 10, "strength", "strength_set")
                .handle("water_valve", ControlOutput.of(valve, ControlOutput.Kind.VALVE_MASS_FLOW), 440, 10, "hold_strength");
        return s.draft();
    }

    /** The permissive of a heater's fuel valve {@code valve}: open while the coil's oil {@code meter} passes over {@code high}, kg/s, shut under {@code low}. */
    static ProgramDraft fuel(UUID meter, long valve, double high, double low) {
        if (!(low > 0 && low < high)) throw new IllegalArgumentException("Marks " + high + ", " + low);
        var s = new Sheet();
        s.size("flow", meter, 0, 0);
        s.add(new Block.Constant("least", Dimension.MASS_FLOW, (high + low) / 2), 200, 40).add(new Compare("oil", Compare.Mode.ABOVE, (high - low) / 2, false), 320, 0, "flow", "least")
                .handle("fuel", ControlOutput.of(valve, ControlOutput.Kind.VALVE_SWITCH), 560, 10, "oil").lost("no_oil", "oil", "FUEL OFF: NO OIL", 440, 60);
        return s.draft();
    }

    /** Valve {@code valve}'s flow in the ratio {@code share}, kg/kg, to the sum of the flows {@code meters}, kg/s, at most {@code most}. No oil, no steam. */
    static ProgramDraft ratio(List<UUID> meters, long valve, double share, double most) {
        var s = new Sheet();
        return s.handle("valve", ControlOutput.of(valve, ControlOutput.Kind.VALVE_MASS_FLOW), 680, 30, s.inRatio(meters, share, most)).draft();
    }

    /**
     * A temperature {@code temperature} held at {@code kelvin} by the flow of metered valve {@code valve}, {@code least} to {@code most} kg/s; {@code warms}
     * where more flow raises it. The control yard's cascade. Until the temperature reads, the valve keeps its page's own set.
     */
    static ProgramDraft cascade(UUID temperature, UUID meter, long valve, double kelvin, double least, double most, boolean warms) {
        var draft = ProgramTemplates.of(ProgramTemplates.Template.CASCADE, Map.of("pv", temperature, "flow", meter), Map.of("out", ControlOutput.of(valve, ControlOutput.Kind.VALVE_MASS_FLOW)));
        draft = ControlExamples.hold(draft, "outer", least, most, warms ? Block.Hold.Action.DIRECT : Block.Hold.Action.REVERSE);
        return ControlExamples.set(ControlExamples.hold(draft, "inner", 0, most, Block.Hold.Action.DIRECT), "sp", kelvin);
    }

    /**
     * What a bypass valve passes by the temperature of the stream it takes round the exchanger: {@code flow} kg/s at {@code kelvin}, {@code perKelvin} more for each K, and the
     * {@code trim}, kg/s, the loop on the other side's outlet may add to that or take off it.
     */
    record Ahead(double kelvin, double flow, double perKelvin, double trim) {
    }

    /**
     * {@link #cascade} for an exchanger whose hot side the reactor behind it heats: the valve follows the hot stream's temperature {@code hot} ({@code ahead}), and the loop on
     * {@code temperature} only trims it. The loop alone comes too late: more heat makes the feed hotter, the feed the reactor, and the reactor more heat, while the loop waits for the
     * answer to its last move. Until both temperatures read, the valve keeps its page's own set.
     */
    static ProgramDraft cascade(UUID temperature, UUID hot, long valve, double kelvin, Ahead ahead, double least, double most) {
        var s = new Sheet();
        s.add(new Block.Tag("hot", hot, Dimension.TEMPERATURE), 0, 0).add(new Block.Linear("ahead", ahead.perKelvin(), ahead.flow() - ahead.perKelvin() * ahead.kelvin(), Dimension.MASS_FLOW), 200, 0, "hot")
                .add(new Block.Tag("temperature", temperature, Dimension.TEMPERATURE), 0, 90).add(new Block.Entry("temperature_set", Dimension.TEMPERATURE, kelvin), 0, 135)
                .add(new Block.Hold("trim", -ahead.trim(), ahead.trim(), Block.Hold.Action.REVERSE, Dimension.MASS_FLOW), 200, 100, "temperature", "temperature_set")
                .add(new Block.Add("asked"), 440, 40, "ahead", "trim").add(new Block.Limit("range", least, most), 560, 40, "asked");
        var out = ControlOutput.of(valve, ControlOutput.Kind.VALVE_MASS_FLOW);
        return s.add(new ProgramDraft.Node(new Block.Handle("bypass", out.id(), Block.Handle.Fail.HOLD, 0), 680, 50, out), "range").draft();
    }

    /**
     * A quench valve's work: what it passes by the temperature the bed above comes out at ({@code ahead}), the temperature {@code kelvin} of the bed under it, just below that bed's
     * top, which its loop holds with the trim, and the {@code most} it passes, kg/s. {@code over}: the temperature at the bottom of the bed under it from which it cools that bed whatever its top
     * reads, K; null: none.
     */
    record Quench(Ahead ahead, double kelvin, double most, @Nullable Double over) {
        Quench(Ahead ahead, double kelvin, double most) {
            this(ahead, kelvin, most, null);
        }

        Quench {
            if (over != null && !(over > kelvin)) throw new IllegalArgumentException("A bed held at " + kelvin + " and cooled from " + over);
            if (!(ahead.perKelvin() > 0) || !(ahead.trim() > 0) || !(kelvin > 0) || !(most > 0)) throw new IllegalArgumentException("Invalid quench: " + ahead + ", " + kelvin + ", " + most);
        }
    }

    /**
     * The gas the quench valves share with the reactors' tops, by its compressor's own reading {@code flow} and its density on the sheet, kg/m³, that the valves' sets are stated for. A
     * compressor moves a volume, so its gas is a share of that volume: fresh hydrogen weighs half of what the loop's gas weighs once light gas has built up in it, and sets in kilograms then
     * took nearly all of it from the first bed (U-400 on its way up: R-401's hydrogen from 2.48 to 0.64 kg/s, R-402 at 546 °C).
     */
    record Loop(UUID flow, double density) {
        Loop {
            if (!(density > 0)) throw new IllegalArgumentException("A gas of " + density + " kg/m3");
        }
    }

    /**
     * The quench valves of reactor {@code reactor}, from the top: each holds the temperature {@code inlets} reads at the top of the bed under it. What it has to pass is the heat the bed above
     * comes out with ({@code outlets}, its last thermowell) over what the gas takes up, so it follows that by itself, and the loop only trims it: a loop alone waits for the answer to each move
     * while the bed runs away (U-400 on its way up: 446 °C). A bed above that is still cool gets no quench. Where a thermowell reads nothing the valve stands as it last stood: shut, it would take
     * the cooling off a hot bed.
     */
    static ProgramDraft quench(long reactor, List<UUID> outlets, List<UUID> inlets, List<Quench> valves) {
        return quench(IntStream.rangeClosed(1, valves.size()).mapToObj(i -> ControlOutput.of(reactor, ControlOutput.Kind.REACTOR_QUENCH, i)).toList(), outlets, inlets, List.of(), valves, null);
    }

    /**
     * The same for the valves {@code outs}, one of which may stand in a line ahead of the reactor. {@code own}: the last thermowell of the bed under each valve, read where a valve has a temperature it
     * cools that bed from ({@link Quench#over}). A valve opens at once and closes slowly ({@link #QUENCH_CLOSES}). A bed that runs away grows hot from its bottom, and its top says nothing of it: the valve then passes the larger of what its loop asks and what the bottom's
     * excess takes up. {@code loop}: the gas they draw on, by whose density each set is corrected (null: none).
     */
    static ProgramDraft quench(List<ControlOutput> outs, List<UUID> outlets, List<UUID> inlets, List<UUID> own, List<Quench> valves, @Nullable Loop loop) {
        if (inlets.size() != valves.size() || outlets.size() != valves.size() || outs.size() != valves.size()) throw new IllegalArgumentException(outlets.size() + " and " + inlets.size() + " beds, " + valves.size() + " valves");
        var s = new Sheet().add(new Block.Toggle("never", false), 0, -135);
        if (loop != null) s.add(new Block.Tag("gas_mass", loop.flow(), Dimension.MASS_FLOW), 0, -90).add(new Block.Tag("gas_volume", loop.flow(), Dimension.VOLUME_FLOW), 0, -45)
                .add(new Block.Divide("gas_density"), 200, -75, "gas_mass", "gas_volume").add(new Block.Linear("gas_weight", 1 / loop.density(), 0, Dimension.NUMBER), 320, -75, "gas_density")
                .add(new Block.Limit("gas_weight_range", LIGHTEST, HEAVIEST), 440, -75, "gas_weight");
        for (int i = 0; i < valves.size(); i++) {
            String valve = "quench_" + (i + 1);
            var v = valves.get(i);
            var a = v.ahead();
            var out = outs.get(i);
            int y = 180 * i;
            if (v.over() != null)
                s.add(new Block.Tag(valve + "_bottom", own.get(i), Dimension.TEMPERATURE), 200, y + 135).add(new Block.Linear(valve + "_excess", a.perKelvin(), -a.perKelvin() * v.over(), Dimension.MASS_FLOW), 440, y + 135, valve + "_bottom")
                        .add(new Block.Max(valve + "_larger"), 560, y + 90, valve + "_asked", valve + "_excess");
            s.add(new Block.Tag(valve + "_above", outlets.get(i), Dimension.TEMPERATURE), 0, y).add(new Block.Linear(valve + "_ahead", a.perKelvin(), a.flow() - a.perKelvin() * a.kelvin(), Dimension.MASS_FLOW), 200, y, valve + "_above")
                    .add(new Block.Tag(valve + "_bed", inlets.get(i), Dimension.TEMPERATURE), 0, y + 45).add(new Block.Entry(valve + "_set", Dimension.TEMPERATURE, v.kelvin()), 0, y + 90)
                    .add(new Block.Hold(valve + "_trim", -a.trim(), a.trim(), Block.Hold.Action.REVERSE, Dimension.MASS_FLOW), 200, y + 55, valve + "_bed", valve + "_set")
                    .add(new Block.Add(valve + "_asked"), 440, y, valve + "_ahead", valve + "_trim").add(new Block.Limit(valve + "_range", 0, v.most()), 560, y, v.over() == null ? valve + "_asked" : valve + "_larger");
            s.add(new Block.Subtract(valve + "_over"), 560, y + 50, valve + "_range", valve + "_memory").add(new Block.Linear(valve + "_rate", 1 / QUENCH_OPENS, 0, Dimension.MASS_FLOW), 640, y + 50, valve + "_over")
                    .add(new Block.Limit(valve + "_rates", -QUENCH_CLOSES * a.flow(), v.most()), 720, y + 50, valve + "_rate").add(new Block.Totalizer(valve + "_memory"), 800, y + 50, valve + "_rates", "never")
                    .add(new Block.Max(valve + "_held"), 800, y, valve + "_range", valve + "_memory");
            if (loop != null) s.add(new Block.Multiply(valve + "_weighed"), 920, y + 5, valve + "_held", "gas_weight_range");
            s.add(new ProgramDraft.Node(new Block.Handle(valve, out.id(), Block.Handle.Fail.HOLD, 0), loop == null ? 920 : 1040, y + 10, out), valve + (loop == null ? "_held" : "_weighed"));
        }
        return s.draft();
    }

    /**
     * How fast a quench falls to what is asked of it, its set in a process second: all of it in 200 s, ten cycles. A thermowell's reading comes a cycle or two late and the bed answers at once, so a valve
     * that closed as fast as it opens took a swing of four cycles twice as large to the next bed, and that bed half as large again to the one after it (U-400 at 373 to 469 °C, all five valves
     * between shut and wide open).
     */
    static final double QUENCH_CLOSES = 1 / 200.;
    /** The process time a valve's memory takes up what it passes in, s: two scans. The valve itself passes at once what is asked. */
    static final double QUENCH_OPENS = 40;

    /** What a loop's gas may weigh over its weight on the sheet: from pure hydrogen in a heavy loop up to a loop that no purge keeps clean. */
    private static final double LIGHTEST = .25, HEAVIEST = 2;

    /** The pressures, as shares of a loop's set, a purge opens at and passes its most at: well under the safety valve, some 11 % over the set. */
    static final double VENT_OPENS = 1.02, VENT_WIDE = 1.05;

    /** A loop's purge through metered valve {@code valve}: {@code purity} kg/s at all times, for what builds up in the gas, and by the loop's pressure up to {@code most}. */
    record Vent(long valve, double purity, double most) {
        Vent {
            if (!(purity >= 0 && purity < most)) throw new IllegalArgumentException("A purge of " + purity + " to " + most + " kg/s");
        }
    }

    /**
     * A valve that lets gas into a loop, by the pressure {@code pressure} it holds there at {@code set}, Pa: at most {@code most} kg/s. The pair is the engine's own, by the balance of the
     * gas. {@code vent}: the other half of the split range (null: none). A loop that warms up goes over its set with the make-up shut, so its purge opens on the same pressure, from
     * {@link #VENT_OPENS} of the set to {@link #VENT_WIDE}, and passes the larger of that and its purity flow. It goes by the pressure as it reads, so it comes at once and waits for no answer.
     */
    static ProgramDraft fill(UUID pressure, long valve, double set, double most, @Nullable Vent vent) {
        var out = ControlOutput.of(valve, ControlOutput.Kind.VALVE_MASS_FLOW);
        var s = new Sheet().add(new Block.Tag("pressure", pressure, Dimension.PRESSURE), 0, 0).add(new Block.Entry("pressure_set", Dimension.PRESSURE, set), 0, 45)
                .add(new Block.Hold("hold_pressure", 0, most, Block.Hold.Action.AUTO, Dimension.MASS_FLOW), 200, 10, "pressure", "pressure_set")
                .add(new ProgramDraft.Node(new Block.Handle("fill_valve", out.id(), Block.Handle.Fail.HOLD, 0), 440, 10, out), "hold_pressure");
        if (vent != null) {
            double perPascal = vent.most() / ((VENT_WIDE - VENT_OPENS) * set);
            var purge = ControlOutput.of(vent.valve(), ControlOutput.Kind.VALVE_MASS_FLOW);
            s.add(new Block.Linear("over_set", perPascal, -perPascal * VENT_OPENS * set, Dimension.MASS_FLOW), 200, 100, "pressure").add(new Block.Constant("purity", Dimension.MASS_FLOW, vent.purity()), 200, 145)
                    .add(new Block.Max("purge"), 320, 110, "over_set", "purity").add(new Block.Limit("purge_range", 0, vent.most()), 440, 110, "purge")
                    .add(new ProgramDraft.Node(new Block.Handle("purge_valve", purge.id(), Block.Handle.Fail.HOLD, 0), 560, 110, purge), "purge_range");
        }
        return s.draft();
    }

    /**
     * The board of a unit's station: it works nothing; an alarm for each drum over {@link #DRUM_HIGH} percent, each reactor with a thermowell over its alarm's limit, and each treated gas over
     * {@link #GAS_SOUR}, from the first time it was under.
     */
    static ProgramDraft board(List<Drum> drums, List<Bed> beds, List<Treated> gases) {
        var s = new Sheet();
        s.add(new Block.Constant("drum_high", Dimension.LEVEL_SHARE, DRUM_HIGH), 0, 0);
        int y = 45;
        for (int i = 0; i < drums.size(); i++, y += 45)
            s.add(new Block.Tag("level_" + i, drums.get(i).level(), Dimension.LEVEL_SHARE), 0, y).add(new Compare("high_" + i, Compare.Mode.ABOVE, 1, false), 200, y, "level_" + i, "drum_high")
                    .add(new Block.Alarm("drum_" + i, WARNS, "LEVEL OVER " + Math.round(DRUM_HIGH) + " % (" + drums.get(i).tag() + ")"), 320, y, "high_" + i);
        for (int i = 0; i < beds.size(); y += 45 * beds.get(i++).wells().size()) {
            var part = new Sheet("r" + i + "_");
            var hottest = part.hottest(beds.get(i).wells(), 0, y);
            s.nodes.addAll(part.nodes);
            s.wires.addAll(part.wires);
            double alarm = beds.get(i).limits().alarm();
            s.add(new Block.Constant("bed_warm_" + i, Dimension.TEMPERATURE, alarm), 370, y + 20).add(new Compare("warm_" + i, Compare.Mode.ABOVE, 1, false), 480, y, hottest, "bed_warm_" + i)
                    .add(new Block.Alarm("bed_" + i, WARNS, "BED OVER " + Math.round(alarm - 273.15) + " °C (" + beds.get(i).tag() + ")"), 600, y, "warm_" + i);
        }
        // An ABOVE stands off until its first reading, a BELOW on: the clean gas is the one whose share, turned round, stands over the limit turned round.
        for (int i = 0; i < gases.size(); i++, y += 90)
            s.add(new Block.Tag("sulfide_" + i, gases.get(i).sulfide(), Dimension.FRACTION), 0, y).add(new Block.Linear("turned_" + i, -1, 0, Dimension.FRACTION), 200, y, "sulfide_" + i)
                    .add(new Block.Constant("sour_" + i, Dimension.FRACTION, -GAS_SOUR), 200, y + 45).add(new Compare("clean_" + i, Compare.Mode.ABOVE, SOUR_BAND, false), 320, y, "turned_" + i, "sour_" + i)
                    .lost("treated_" + i, "clean_" + i, WARNS, "TREATED GAS OVER " + Math.round(GAS_SOUR * 1e6) + " ppm (" + gases.get(i).absorber() + ")", 560, y);
        return s.draft();
    }

    /** A draft in the making: each block named with the blocks its inputs read. */
    private static final class Sheet {
        final List<ProgramDraft.Node> nodes = new ArrayList<>();
        final List<Wire> wires = new ArrayList<>();
        private final String prefix;

        Sheet() {
            this("");
        }

        /** Its thermowells' blocks named with {@code prefix}. */
        Sheet(String prefix) {
            this.prefix = prefix;
        }

        Sheet(ProgramDraft draft) {
            this("");
            nodes.addAll(draft.nodes());
            wires.addAll(draft.wires());
        }

        Sheet add(Block block, int x, int y, String... from) {
            return add(new ProgramDraft.Node(block, x, y, null), from);
        }

        private Sheet add(ProgramDraft.Node node, String... from) {
            nodes.add(node);
            for (int i = 0; i < from.length; i++) wires.add(new Wire(from[i], 0, node.id(), i));
            return this;
        }

        /** Output {@code output} written from the block {@code from}; with no reading it goes to 0. */
        Sheet handle(String id, ControlOutput output, int x, int y, String from) {
            return add(new ProgramDraft.Node(new Block.Handle(id, output.id(), Block.Handle.Fail.VALUE, 0), x, y, output), from);
        }

        /** The size of the flow {@code meter}, kg/s, whichever way it reads, as the block {@code id}. */
        void size(String id, UUID meter, int x, int y) {
            size(id, meter, Dimension.MASS_FLOW, x, y);
        }

        /** The same of the unit {@code unit}. */
        Sheet size(String id, UUID meter, Dimension unit, int x, int y) {
            return add(new Block.Tag(id + "_meter", meter, unit), x, y).add(new Block.Linear(id + "_back", -1, 0, unit), x + 100, y + 30, id + "_meter").add(new Block.Max(id), x + 200, y, id + "_meter", id + "_back");
        }

        /** The sizes of the flows {@code meters}, kg/s, together; the block that gives it. */
        String sum(List<UUID> meters) {
            String sum = null;
            for (int i = 0; i < meters.size(); i++) {
                String flow = "flow_" + (i + 1);
                size(flow, meters.get(i), 0, 90 * i);
                if (sum != null) add(new Block.Add("sum_" + i), 320, 90 * i - 45, sum, flow);
                sum = sum == null ? flow : "sum_" + i;
            }
            return sum;
        }

        /** The flow in the ratio {@code share}, kg/kg, to {@link #sum}, at most {@code most} kg/s; the block that gives it. */
        String inRatio(List<UUID> meters, double share, double most) {
            String sum = sum(meters);
            add(new Block.Entry("share", Dimension.NUMBER, share), 320, 90 * meters.size()).add(new Block.Ratio("ratio"), 440, 20, sum, "share").add(new Block.Limit("range", 0, most), 560, 20, "ratio");
            return "range";
        }

        /** The hottest of {@code wells}; the block that gives it. */
        String hottest(List<UUID> wells, int x, int y) {
            String so = null;
            for (int i = 0; i < wells.size(); i++) {
                String well = prefix + "well_" + (i + 1);
                add(new Block.Tag(well, wells.get(i), Dimension.TEMPERATURE), x + 110 * (i % 2), y + 45 * i);
                if (so != null) {
                    add(new Block.Max(prefix + "hottest_" + i), x + 220, y + 45 * i, so, well);
                    so = prefix + "hottest_" + i;
                } else so = well;
            }
            return so;
        }

        /** An alarm {@code text} while the state {@code state} is off, from the first time it was on. */
        Sheet lost(String id, String state, String text, int x, int y) {
            return lost(id, state, STOPPED, text, x, y);
        }

        Sheet lost(String id, String state, int priority, String text, int x, int y) {
            return add(new Block.Toggle(id + "_0", false), x - 120, y + 45).add(new Block.Latch(id + "_been"), x, y + 45, state, id + "_0").add(new Block.Not(id + "_off"), x, y, state)
                    .add(new Block.And(id + "_now"), x + 120, y + 20, id + "_been", id + "_off").add(new Block.Alarm(id, priority, text), x + 240, y + 20, id + "_now");
        }

        /** Drive {@code driver}'s flow by the level of {@code holds}: its reading straight into the hold and the hold straight into the handle, so the engine's own level law works it. */
        void holds(long driver, Holds holds, int y) {
            var out = ControlOutput.of(driver, ControlOutput.Kind.DRIVE_FLOW);
            add(new Block.Tag("held_level", holds.level(), Dimension.LEVEL_SHARE), 0, y).add(new Block.Entry("level_set", Dimension.LEVEL_SHARE, holds.percent()), 0, y + 45)
                    .add(new Block.Hold("hold_level", 0, holds.most(), Block.Hold.Action.DIRECT, Dimension.VOLUME_FLOW), 200, y + 10, "held_level", "level_set")
                    .add(new ProgramDraft.Node(new Block.Handle("pump_flow", out.id(), Block.Handle.Fail.HOLD, 0), 440, y + 20, out), "hold_level");
        }

        ProgramDraft draft() {
            return new ProgramDraft(true, nodes, wires);
        }
    }
}
