package com.wormzjl.icheme.science.flowsheet;

import com.wormzjl.icheme.science.column.v3.V3ColumnDisplayResult;
import com.wormzjl.icheme.science.column.v3.V3NeuralSeed;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * What one calculation says about its last solve (batch 2026-11-02-process-simulator, plan section 3.1): its readings, its
 * notes and what crosses the sheet's boundary there, which closes the run's mass and heat. A feed or a free utility stream
 * {@linkplain #enters enters}; a duty the sheet's streams do not carry is a {@linkplain #duty duty}; a filter's cake
 * {@linkplain #leaves leaves}. A stream through a block's port is no boundary: the block's side books the same heat with the
 * opposite sign. Each solve starts a new report, so a loop's last pass is what stays.
 */
public final class Report {
    /** Where a block's solve sets out from. */
    public enum Start {
        /** Nothing of its own yet: the learned start. */
        LEARNED,
        /** Its last solve's state. */
        LAST
    }

    /**
     * Where a column's last solve ended, which the next run's solve of it starts from (owner 2026-11-04, P2): state in this client's
     * memory only. A run's stored results never carry it, so a stored run's columns start from the learned start. The calculator
     * judges whether it still fits the column it is offered to, and solves from the learned start where it does not.
     *
     * @param seed     the calculator's warm start, on the package revision it names
     * @param feedTray the feed tray's pressure (Pa)
     * @param stages   each steam row's stage pressure (Pa, by stage)
     * @param absorber what an absorber's solve left to its next, whose profile {@code seed} is; null for every other column
     */
    public record Warm(V3NeuralSeed seed, double feedTray, Map<Integer, Double> stages, com.wormzjl.icheme.science.column.v3.V3AbsorberRun.@Nullable Lagged absorber) {
        public Warm(V3NeuralSeed seed, double feedTray, Map<Integer, Double> stages) {
            this(seed, feedTray, stages, null);
        }

        public Warm {
            stages = Map.copyOf(stages);
        }

        /**
         * Whether its package on {@code catalog} still stands at the column identity it was solved on (the scientific revision and the
         * derivation of the pairs the column evaluates, F1 of batch 2026-11-13-codebase-review): a new identity starts from the learned
         * start. A run offers it on the network's view of the sheet's compounds ({@code SheetCompounds}), whose identity names only
         * those compounds' records, the derivation's among them, so another compound's edit keeps it, and a sheet whose list changed
         * starts from the learned start. So does a sheet that no longer holds the solvent the seed was solved on.
         */
        public boolean current(MaterialCatalog catalog) {
            String id = seed.input().packageId();
            if (catalog.packages().get(id) == null) return false;
            var chemistry = seed.input().chemistry();
            if (chemistry != null && chemistry.kind() == com.wormzjl.icheme.science.column.v3.V3Chemistry.Kind.AMINE_SOLVENT
                    && !com.wormzjl.icheme.science.column.v3.thermo.V3AmineProperties.covers(catalog, seed.input())) return false;
            // A chemistry's model has its own identity, the package's within it: the model says it.
            String identity = chemistry == null ? com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo.columnIdentity(catalog, id)
                    : com.wormzjl.icheme.science.material.MaterialRuntime.with(catalog, id, () -> com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties.of(seed.input()).datasetRevision());
            return identity.equals(seed.propertyRevision());
        }
    }

    /**
     * Where an adsorber set's last solve ended ({@code AdsorberUnit}, batch 2026-12-25-pressure-swing-adsorption), which the next
     * run's solve of it starts from: the model bed after its steady cycle. State in this client's memory only, as {@link Warm} is.
     *
     * @param key      the bed it is the state of: its adsorbent, compounds and size
     * @param pressure Pa
     * @param g        the gas, mol by cell then compound
     * @param q        the loading, mol/kg by cell then compound
     * @param kelvin   the temperature by cell, K
     * @param eq       the pressures its equalizations ended at, Pa
     */
    public record Bed(String key, double pressure, double[] g, double[] q, double[] kelvin, double[] eq) {
    }

    /**
     * A curve over a unit's own time (batch 2026-11-09-batch-distiller, W7): a batch still's pot and head temperatures, distillate rate and
     * composition through its batch. One time axis (s, rising) and channels by key, each one value a time, NaN where it has none, in the
     * order they were given. A reading of a stored run, as the scalar readings are: state, which a run rebuilds.
     */
    public record Series(double[] time, Map<String, double[]> channels) {
        public Series {
            time = time.clone();
            var copy = new LinkedHashMap<String, double[]>();
            for (var channel : channels.entrySet()) {
                if (channel.getValue().length != time.length) throw new IllegalArgumentException("A channel takes one value a time: " + channel.getKey());
                copy.put(channel.getKey(), channel.getValue().clone());
            }
            for (int i = 0; i < time.length; i++)
                if (!Double.isFinite(time[i]) || i > 0 && time[i] < time[i - 1]) throw new IllegalArgumentException("A series' time rises");
            channels = Collections.unmodifiableMap(copy);
        }

        @Override public double[] time() {
            return time.clone();
        }

        /** Channel {@code key}'s values, null if it has none. */
        public double @Nullable [] channel(String key) {
            var values = channels.get(key);
            return values == null ? null : values.clone();
        }

        public int size() {
            return time.length;
        }
    }

    private final Map<String, Double> readings = new LinkedHashMap<>();
    private final Map<String, Series> series = new LinkedHashMap<>();
    private final List<Note> notes = new ArrayList<>();
    private double duty, massIn, enthalpyIn, massOut, enthalpyOut;
    private @Nullable V3ColumnDisplayResult display;
    private @Nullable Warm warm;
    private @Nullable Bed bed;
    private @Nullable FlowsheetFailure unsettled;
    private @Nullable Start start;
    private final @Nullable Consumer<Start> told;

    public Report() {
        this(null);
    }

    /** {@code told} hears a block's start as it sets out, while the solve is still to come. */
    Report(@Nullable Consumer<Start> told) {
        this.told = told;
    }

    public void start(Start start) {
        this.start = start;
        if (told != null) told.accept(start);
    }

    public @Nullable Start start() {
        return start;
    }

    public void reading(String key, double value) {
        readings.put(key, value);
    }

    /** A time-series reading under {@code key}: a curve the unit's own calculation integrated ({@link Series}). */
    public void series(String key, Series value) {
        series.put(key, value);
    }

    /** The time-series readings by key, in the order they were given. */
    public Map<String, Series> series() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(series));
    }

    /** What a column's last solve shows on its door's Results pages: a state, kept here because a stream or reading cannot hold a profile. */
    public void display(V3ColumnDisplayResult display) {
        this.display = display;
    }

    public @Nullable V3ColumnDisplayResult display() {
        return display;
    }

    public void warm(Warm warm) {
        this.warm = warm;
    }

    public @Nullable Warm warm() {
        return warm;
    }

    public void bed(Bed bed) {
        this.bed = bed;
    }

    public @Nullable Bed bed() {
        return bed;
    }

    /** This report without its warm start ({@link #warm()} or {@link #bed()}): the same readings, series, notes, boundary, display and start. */
    Report cold() {
        if (warm == null && bed == null) return this;
        var cold = new Report();
        cold.readings.putAll(readings);
        cold.series.putAll(series);
        cold.notes.addAll(notes);
        cold.duty = duty;
        cold.massIn = massIn;
        cold.enthalpyIn = enthalpyIn;
        cold.massOut = massOut;
        cold.enthalpyOut = enthalpyOut;
        cold.display = display;
        cold.unsettled = unsettled;
        cold.start = start;
        return cold;
    }

    public void note(Note note) {
        notes.add(note);
    }

    /**
     * A refusal that stands only if the unit's last solve still makes it: while a recycle fills, a unit may get less than it
     * needs and solve on what arrives (a set-flow splitter, batch 2026-12-23). A finished run whose last report of the unit holds
     * one names the unit with it and fails ({@link FlowsheetSolver}).
     */
    public void unsettled(FlowsheetFailure refusal) {
        unsettled = refusal;
    }

    public @Nullable FlowsheetFailure unsettled() {
        return unsettled;
    }

    /** Heat or work across the boundary (W), positive into the sheet. */
    public void duty(double watts) {
        duty += watts;
    }

    /** Mass (kg/s) and enthalpy (W) that come into the sheet here. */
    public void enters(double mass, double enthalpy) {
        massIn += mass;
        enthalpyIn += enthalpy;
    }

    /** Mass (kg/s) and enthalpy (W) that leave the sheet here, not as a stream. */
    public void leaves(double mass, double enthalpy) {
        massOut += mass;
        enthalpyOut += enthalpy;
    }

    public Map<String, Double> readings() {
        return Map.copyOf(readings);
    }

    public List<Note> notes() {
        return List.copyOf(notes);
    }

    public double duty() {
        return duty;
    }

    public double massIn() {
        return massIn;
    }

    public double enthalpyIn() {
        return enthalpyIn;
    }

    public double massOut() {
        return massOut;
    }

    public double enthalpyOut() {
        return enthalpyOut;
    }
}
