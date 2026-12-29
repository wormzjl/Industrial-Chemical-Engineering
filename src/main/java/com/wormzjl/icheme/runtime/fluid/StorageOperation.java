package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.network.StorageTable;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import org.jetbrains.annotations.Nullable;

/**
 * The storage tanks' cycles (batch 2026-12-25-amine-absorption, {@code STORAGE_CUT_PLAN.md} section 2). What the lines brought and took is on the
 * contents already ({@link StorageCut}); every {@link #CYCLE_TICKS} a cycle, on the server thread and arithmetic only:
 * <ol>
 * <li>makes the change the table that applies now found in the contents it was asked on ({@link StorageTable.Change}: ions, salts, solids), scaled to
 * what is left of them;</li>
 * <li>vents the gas through the roof and spills the liquid over the shell's top, by an open vessel's laws, and books both as gone from the world;</li>
 * <li>shares what stands over the fill height to the overflow and the rest to the outlets that have a line, each at what its foot draws of the liquids'
 * layers. No outlet gives more until the next cycle, so two never take the same;</li>
 * <li>states the head over the foot;</li>
 * <li>asks the next {@link StorageTable} on a worker, where the contents moved and none is in flight: one asked on contents whose change is still to come
 * would find that change twice.</li>
 * </ol>
 * Mass, components, tags and energy only move: exact by construction. A tank gives nothing until its first table is in. What a held network's outlet may
 * still give stays in the contents: nothing here takes of it, however long the network is held.
 */
public final class StorageOperation extends HoldupCycles<StorageTable.Job, StorageTable.Outcome, StorageOperation.Run> {
    /** The temperature a first table starts from, K: the job's guess only. */
    private static final double GUESS = 298.15;
    /** The notices a tank's status names. */
    public static final String TABLE_REFUSED = "TABLE REFUSED", FIRST_READING = "WAITING FOR THE FIRST READING";
    private static final int GAS = HoldupPrices.GAS, OIL = HoldupPrices.OIL, AQ = HoldupPrices.AQ;

    /** Solves each table at once on the calling thread: a test world's, or a world with no worker service. */
    public static final Solves<StorageTable.Job, StorageTable.Outcome> INLINE = (unit, model, job, done) -> {
        done.accept(StorageTable.solve(model, job, () -> { }));
        return true;
    };

    /** Told of what a tank's cycle at {@code tick} let out of the world: its gas by the roof ({@code spill} false) or its liquid over the shell. */
    @FunctionalInterface
    interface Losses {
        void lost(WorldTopologyLedger.Registration tank, boolean spill, UnitCut.Contents out, double kilograms);
    }

    /** A table in force on the world list: its phases and prices ({@link HoldupPrices}), and whether the water is the lower of two liquids. */
    record Priced(Pending<StorageTable.Job, StorageTable.Outcome> from, double temperature, double pressure, HoldupPrices prices, boolean waterBelow, double pH) {
    }

    /** A table's change on the world list, still to be made: {@code from}, the moles it was found on. */
    private record Due(double[] from, double[] moles, double energy, double @Nullable [][] tags, SolidInventory gained, SolidInventory lost) {
    }

    /** One tank's run (state). */
    static final class Run extends HoldupCycles.Run<StorageTable.Job, StorageTable.Outcome> {
        @Nullable Priced table;
        @Nullable Due change;
        /** The tick of the table whose change is made: one solved again on a load changes nothing twice. */
        long made = -1;
        /** The contents the last table was asked on: the same holding asks none. */
        DesalterUnit.@Nullable Held asked;
        /** The head over the foot, Pa, and what the last cycle vented and spilled, kg. */
        double head, vented, spilled;
        /** The density of the gas the last cycle vented, kg/m³ at the atmosphere; NaN for none, or for a cycle before a load. */
        double ventDensity = Double.NaN;

        Run(long unit, long nextCycle) {
            super(unit, nextCycle);
        }
    }

    private final StorageCut cut;
    private final WorldTopologyLedger topology;
    private final FluidThermodynamics world;
    private final List<String> axis;
    private final double[] weights;
    private final TagModel tags;
    private final int water;
    private Losses losses = (tank, spill, out, kilograms) -> { };

    StorageOperation(StorageCut cut, WorldTopologyLedger topology, IslandCoordinator coordinator, FluidThermodynamics world) {
        super(cut, coordinator, IslandScheduler.Kind.STORAGE_CYCLE, INLINE);
        this.cut = cut;
        this.topology = topology;
        this.world = world;
        axis = List.copyOf(world.components());
        weights = world.molecularWeights();
        tags = world.tagModel();
        water = axis.indexOf(CubicPhaseEvaluator.WATER);
    }

    /** Where this world's vents and spills are told. */
    void losses(Losses value) {
        losses = Objects.requireNonNull(value);
    }

    // ---------------- runs ----------------

    @Override @Nullable Long savedCycle(long unit) {
        var u = topology.storage(unit);
        return u == null || u.state() == null ? null : (Long) u.state().nextCycle();
    }

    /**
     * The run of a tank from its saved state: its next cycle, its head, its logs, and the tables of its two jobs, asked again. The change of the one in
     * force is in the contents already. A job on a list this world does not carry is dropped.
     */
    @Override Run restore(long unit) {
        var u = topology.storage(unit);
        var s = u == null ? null : u.state();
        if (s == null) return new Run(unit, PortAccounts.cycleAfter(coordinator.now()));
        var r = new Run(unit, PortAccounts.cycleAt(s.nextCycle()));
        r.head = s.head();
        r.vented = s.vented();
        r.spilled = s.spilled();
        cut.restore(unit, s.logs());
        var reg = topology.active().get(unit);
        if (!StorageCut.cut(reg)) return r;
        if (s.inForce() != null) r.made = s.inForce().tick();
        for (var job : new StorageUnit.Saved[] {s.inForce(), s.pending()}) {
            var p = job == null ? null : pending(job, reg);
            if (p != null) r.pending.addLast(p);
        }
        return r;
    }

    private @Nullable Pending<StorageTable.Job, StorageTable.Outcome> pending(StorageUnit.Saved s, WorldTopologyLedger.Registration reg) {
        try {
            var model = world.on(s.compounds().stream().filter(c -> !c.equals(CubicPhaseEvaluator.WATER)).toList());
            if (!model.components().equals(s.compounds())) return null;
            return new Pending<>(s.tick(), s.applyAt(), model, job(s.moles(), s.energy(), s.solids(), AccountTags.onAxis(s.tags(), model.tagModel()), s.temperatureGuess(), reg));
        } catch (IllegalArgumentException refused) {
            return null;
        }
    }

    private static StorageTable.Job job(double[] moles, double energy, SolidInventory solids, @Nullable TagSet tags, double guess, WorldTopologyLedger.Registration reg) {
        return new StorageTable.Job(moles, energy, solids, tags, guess, reg.device().position().y(), reg.spec().levelHeight(), reg.spec().geometry());
    }

    private static StorageUnit.@Nullable Saved saved(@Nullable Pending<StorageTable.Job, StorageTable.Outcome> p) {
        if (p == null) return null;
        var j = p.job;
        return new StorageUnit.Saved(p.tick, p.applyAt, p.model.components(), j.moles(), j.energy(), j.solids(), j.tags() == null ? null : AccountTags.of(j.tags(), null, p.model.tagModel()), j.temperatureGuess());
    }

    /** What the cycle left each nozzle to give, until {@link #save} puts it with the rest. */
    private List<DesalterUnit.Held> allotted = List.of();

    @Override void save(Run r) {
        var u = cut.unit(r.unit);
        var each = allotted.isEmpty() ? nothing() : allotted;
        allotted = List.of();
        topology.storage(u.withState(new StorageUnit.State(r.nextCycle, r.table == null ? null : saved(r.table.from), saved(r.pending.peekFirst()), r.head, each, r.vented, r.spilled, cut.logs(r.unit))));
    }

    /** An empty allotment for every nozzle. */
    private List<DesalterUnit.Held> nothing() {
        var none = new DesalterUnit.Held[StorageCut.Nozzle.values().length];
        Arrays.fill(none, DesalterUnit.Held.empty(axis.size()));
        return List.of(none);
    }

    // ---------------- the tables ----------------

    @Override void install(Run r, Pending<StorageTable.Job, StorageTable.Outcome> p, StorageTable.Outcome outcome) {
        switch (outcome) {
            case StorageTable.Table t -> {
                r.table = new Priced(p, t.temperature(), t.pressure(), HoldupPrices.of(axis, weights, water, p.model, t.moles(), t.phases()), t.waterBelow(), t.pH());
                r.notices = without(r.notices, TABLE_REFUSED);
                if (p.tick > r.made) {
                    r.made = p.tick;
                    r.change = t.change() == null ? null : due(p, t.change());
                }
            }
            case StorageTable.Refused refused -> {
                if (!StorageTable.EMPTY.equals(refused.reason())) r.notices = with(r.notices, TABLE_REFUSED, TABLE_REFUSED + ": " + refused.reason() + "; the last table kept");
            }
        }
    }

    @Override StorageTable.Outcome unfinished() {
        return new StorageTable.Refused("worker did not finish");
    }

    private Due due(Pending<StorageTable.Job, StorageTable.Outcome> p, StorageTable.Change c) {
        var list = p.model.components();
        double[] asked = p.job.moles(), from = new double[axis.size()], moles = new double[axis.size()];
        double[][] kg = c.tags() == null ? null : new double[tags.tagCount()][axis.size()];
        for (int k = 0; k < list.size(); k++) {
            int w = axis.indexOf(list.get(k));
            if (w < 0) continue;
            from[w] = asked[k];
            moles[w] = c.moles()[k];
            if (kg != null) for (int q = 0; q < kg.length; q++) kg[q][w] = c.tags()[q][k];
        }
        return new Due(from, moles, c.energy(), kg, c.gained(), c.lost());
    }

    // ---------------- the cycle ----------------

    /** The contents through a cycle, on the world list. */
    private static final class Stock {
        final double[] moles;
        double energy;
        SolidInventory solids;
        double @Nullable [][] kg;

        Stock(double[] moles, double energy, SolidInventory solids, double @Nullable [][] kg) {
            this.moles = moles;
            this.energy = energy;
            this.solids = solids;
            this.kg = kg;
        }

        void less(TagModel tags, UnitCut.Contents out) {
            for (int w = 0; w < moles.length; w++) moles[w] = Math.max(0, moles[w] - out.moles()[w]);
            energy -= out.energy();
            solids = solids.less(out.solids());
            if (kg != null && out.tags() != null) kg = tags.less(kg, out.tags().kg());
        }
    }

    /** One cycle at online tick {@code tick}. */
    @Override void cycle(Run r, long tick) {
        var reg = topology.active().get(r.unit);
        if (!StorageCut.cut(reg)) return;
        var spec = reg.spec();
        double seconds = coordinator.time().seconds(CYCLE_TICKS), volume = spec.volume(), footprint = volume / spec.levelHeight();
        var u = cut.unit(r.unit);
        var c = u.contents();
        var s = new Stock(c.account().moles().clone(), c.account().energy(), c.solids(), tags.tagCount() > 0 ? cut.tagsOf(c).kg() : null);
        var kept = kept(r.unit, tick);
        boolean changed = change(r, s, kept);
        var t = r.table;
        r.vented = r.spilled = 0;
        var each = new DesalterUnit.Held[StorageCut.Nozzle.values().length];
        Arrays.fill(each, DesalterUnit.Held.empty(axis.size()));
        if (t != null) {
            var layers = new Layers(t, s, volume, StorageTable.topVolume(volume, spec.levelHeight()));
            var vent = layers.draw(StorageTable.ventShare(layers.gas, footprint, seconds), 0, 0);
            var spill = layers.draw(0, layers.band(OIL, layers.top, layers.liquid), layers.band(AQ, layers.top, layers.liquid));
            r.vented = lose(reg, s, vent, kept, false);
            r.ventDensity = vent == null ? Double.NaN : density(vent.moles(), t.temperature);
            r.spilled = lose(reg, s, spill, kept, true);
            changed |= r.vented > 0 || r.spilled > 0;
            allot(r.unit, spec, layers, s, kept, each);
        }
        for (var e : kept.each.entrySet()) each[e.getKey().ordinal()] = e.getValue();
        // What stands at the foot: the liquids and their solids. A gas the vent has not taken yet weighs nothing here.
        double kg = PortAccounts.mass(weights, s.moles) + s.solids.massKg();
        if (t != null) {
            var split = t.prices.split(s.moles);
            for (int w = 0; w < s.moles.length; w++) if (s.moles[w] > 0) kg -= s.moles[w] * split[GAS][w] * weights[w];
        }
        r.head = StorageTable.head(Math.max(0, kg), footprint);
        allotted = List.of(each);
        if (changed) {
            var held = new DesalterUnit.Held(new Account(s.moles, s.energy), s.solids, s.kg == null ? null : AccountTags.of(tags.adopt(s.kg), c.tags(), tags));
            topology.storage(u.withContents(held));
        }
        request(r, tick, reg);
    }

    /** What is set aside for the outlets whose networks a cycle runs past: what each may still give, and their sums, mol and kg of tag. */
    private final class Kept {
        final TreeMap<StorageCut.Nozzle, DesalterUnit.Held> each = new TreeMap<>();
        final double[] moles = new double[axis.size()];
        final double[][] kg = new double[tags.tagCount()][axis.size()];

        void add(StorageCut.Nozzle nozzle, DesalterUnit.Held held) {
            each.put(nozzle, held);
            var n = held.account().moles();
            for (int w = 0; w < n.length; w++) moles[w] += n[w];
            if (kg.length == 0) return;
            var tag = cut.tagsOf(held);
            for (int q = 0; q < kg.length; q++) for (int w = 0; w < n.length; w++) kg[q][w] += tag.get(q, w);
        }

        /** The share of {@code out}, at most 1, that {@code s} holds beside what is set aside: of every compound and of every tag that is no account, what rounds away in them aside ({@link PortPlan#DUST}). */
        double covers(Stock s, double[] out, double @Nullable [][] tag) {
            double f = 1, dust = 0;
            for (double n : out) dust += PortPlan.DUST * Math.max(0, n);
            for (int w = 0; w < out.length; w++) if (out[w] > dust) f = Math.min(f, Math.max(0, s.moles[w] - moles[w]) / out[w]);
            if (tag != null && s.kg != null) for (int q = 0; q < tag.length; q++) {
                if (tags.accountAt(q)) continue;
                for (int w = 0; w < out.length; w++) if (tag[q][w] > dust) f = Math.min(f, Math.max(0, s.kg[q][w] - kg[q][w]) / tag[q][w]);
            }
            return f;
        }
    }

    private Kept kept(long unit, long tick) {
        var out = new Kept();
        var state = cut.unit(unit).state();
        if (state != null) for (var n : StorageCut.Nozzle.values()) {
            if (n.inlet()) continue;
            Long island = cut.owner.apply(StorageCut.identity(unit, n, true));
            if (island != null && !coordinator.through(island, tick)) out.add(n, state.allotted().get(n.ordinal()));
        }
        return out;
    }

    /**
     * Makes the change that is due, if any, on the contents: they have moved since it was found, so by the share of them left where they are fewer now, and
     * by no more than they cover beside what is set aside. Whether anything changed. Crystals melt into the liquid, as in every unit's account.
     */
    private boolean change(Run r, Stock s, Kept kept) {
        var d = r.change;
        r.change = null;
        if (d == null) return false;
        double was = 0, now = 0;
        for (double n : d.from) was += n;
        for (double n : s.moles) now += n;
        double f = Math.min(was > 0 ? Math.min(1, now / was) : 1, kept.covers(s, negative(d.moles), d.tags == null ? null : Arrays.stream(d.tags).map(StorageOperation::negative).toArray(double[][]::new)));
        if (!(f > 0)) return false;
        var made = new double[s.moles.length];
        for (int w = 0; w < made.length; w++) made[w] = f * d.moles[w];
        var gained = d.gained.scale(f);
        var melted = PortAccounts.melt(gained, axis, weights, made);
        gained = melted.inert();
        var lost = d.lost.scale(f);
        double joule = f * d.energy + melted.energy();
        for (int w = 0; w < made.length; w++) {
            made[w] = Math.max(-s.moles[w], made[w]);
            s.moles[w] += made[w];
        }
        s.energy += joule;
        s.solids = s.solids.less(lost).plus(gained);
        var consumed = new TreeMap<String, Double>();
        if (d.tags != null && s.kg != null) for (int q = 0; q < s.kg.length; q++) {
            double sum = 0;
            for (int w = 0; w < s.moles.length; w++) {
                double kg = f * d.tags[q][w];
                if (!tags.accountAt(q)) kg = Math.max(-s.kg[q][w], kg);
                s.kg[q][w] += kg;
                sum -= kg;
            }
            if (sum != 0) consumed.put(tags.tags().get(q).id(), sum);
        }
        topology.converted(made, joule, consumed, gained, lost);
        return true;
    }

    private static double[] negative(double[] a) {
        var out = new double[a.length];
        for (int i = 0; i < a.length; i++) out[i] = -a[i];
        return out;
    }

    /** The liquids' layers and the gas over them as the cycle finds them, m³: every draw of the cycle is a share of these. */
    private final class Layers {
        final Priced table;
        final double[] moles;
        final double[][] split;
        final SolidInventory solids;
        final @Nullable TagSet held;
        final double fill, top, gas, oil, aqueous, liquid;
        /**
         * What the contents hold over the table's prices, J/kg: the heat of what came and went since it was asked. Every draw takes its share. A tank near dry
         * renews itself each cycle: at the bare prices of a table some cycles old what stayed behind kept each error, and the temperature of 10 kg swung
         * between 273 and 373 K under a feed of 298.
         */
        final double beyond;

        Layers(Priced table, Stock s, double fill, double top) {
            this.table = table;
            moles = s.moles.clone();
            split = table.prices.split(moles);
            solids = s.solids;
            held = s.kg == null ? null : tags.set(s.kg);
            this.fill = fill;
            this.top = top;
            gas = table.prices.phaseVolume(split, moles, GAS);
            double o = table.prices.phaseVolume(split, moles, OIL), a = table.prices.phaseVolume(split, moles, AQ);
            // Each liquid carries the solids by its share of the volume, as a vessel's do.
            double with = o + a > 0 ? 1 + solids.volume() / (o + a) : 1;
            oil = o * with;
            aqueous = a * with;
            liquid = oil + aqueous;
            double joule = solids.empty() ? 0 : solids.moments().enthalpy(table.temperature, table.pressure);
            for (int w = 0; w < moles.length; w++) if (moles[w] > 0) for (int q = 0; q < 3; q++) joule += split[q][w] * moles[w] * table.prices.enthalpy()[q][w];
            double kg = PortAccounts.mass(weights, moles) + solids.massKg();
            beyond = kg > 0 ? (s.energy - joule + table.pressure * (gas + o + a + solids.volume())) / kg : 0;
        }

        double volume(int phase) {
            return phase == OIL ? oil : aqueous;
        }

        /** The share of liquid {@code phase} that stands between the volumes {@code from} and {@code to} from the floor. */
        double band(int phase, double from, double to) {
            double height = volume(phase), foot = (phase == AQ) == table.waterBelow ? 0 : liquid - height;
            return height > 0 ? Math.max(0, Math.min(to, foot + height) - Math.max(from, foot)) / height : 0;
        }

        /** The shares {@code g} of the gas, {@code o} of the oil and {@code a} of the water, at the table's prices; null for none. */
        UnitCut.@Nullable Contents draw(double g, double o, double a) {
            if (!(g > 0) && !(o > 0) && !(a > 0)) return null;
            double[] part = {0, 0, 0}, out = new double[moles.length];
            part[GAS] = g;
            part[OIL] = o;
            part[AQ] = a;
            double joule = 0, total = 0;
            for (int w = 0; w < out.length; w++) for (int q = 0; q < 3; q++) {
                double n = part[q] * split[q][w] * moles[w];
                out[w] += n;
                joule += n * table.prices.enthalpy()[q][w];
                total += n;
            }
            if (!(total > 0)) return null;
            var grit = SolidInventory.EMPTY;
            if (!solids.empty() && liquid > 0) {
                grit = solids.scale(Math.min(1, (o * oil + a * aqueous) / liquid));
                joule += grit.moments().enthalpy(table.temperature, table.pressure);
            }
            joule += beyond * (PortAccounts.mass(weights, out) + grit.massKg());
            boolean free = water >= 0 && table.prices.holds(AQ) && moles[water] > 0 && split[AQ][water] > 0;
            return new UnitCut.Contents(out, joule, grit, held == null ? null : HoldupPrices.drawn(tags, held, moles, out, water, free, a));
        }
    }

    /** {@code out} at the most the contents cover beside what is set aside: itself, or its share. */
    private UnitCut.@Nullable Contents covered(UnitCut.@Nullable Contents out, Stock s, Kept kept) {
        if (out == null) return null;
        double f = kept.covers(s, out.moles(), out.tags() == null ? null : out.tags().kg());
        out = share(out, f);
        if (out == null) return null;
        // What rounds away in it is taken as far as it is there.
        for (int w = 0; w < s.moles.length; w++) out.moles()[w] = Math.min(out.moles()[w], Math.max(0, s.moles[w] - kept.moles[w]));
        return out;
    }

    private UnitCut.@Nullable Contents share(UnitCut.Contents c, double f) {
        if (!(f > 0)) return null;
        var moles = c.moles().clone();
        for (int w = 0; w < moles.length; w++) moles[w] *= f;
        return new UnitCut.Contents(moles, c.energy() * f, c.solids().scale(f), c.tags() == null ? null : cut.times(c.tags(), f));
    }

    /** Takes {@code out} from the contents and out of the world; its mass, kg. */
    private double lose(WorldTopologyLedger.Registration reg, Stock s, UnitCut.@Nullable Contents out, Kept kept, boolean spill) {
        out = covered(out, s, kept);
        double kg = out == null ? 0 : PortAccounts.mass(weights, out.moles()) + out.solids().massKg();
        if (!(kg > 0)) return 0;
        s.less(tags, out);
        topology.destroyed(cut.held(out));
        losses.lost(reg, spill, out, kg);
        return kg;
    }

    /**
     * What each outlet with a line may give until the next cycle, into {@code each}: the overflow what stands between the fill height and the shell's top,
     * the bottom outlets an equal share each of the rest, at the layers' heights over its bore ({@link StorageTable#lowerShare}), until one of its two
     * liquids is spent. All of them together are at most what the contents hold beside what is set aside.
     */
    private void allot(long unit, FluidDeviceSpec spec, Layers layers, Stock s, Kept kept, DesalterUnit.Held[] each) {
        var open = new ArrayList<StorageCut.Nozzle>();
        for (var n : StorageCut.Nozzle.values()) if (!n.inlet() && !kept.each.containsKey(n) && cut.owner.apply(StorageCut.identity(unit, n, true)) != null) open.add(n);
        boolean over = open.remove(StorageCut.Nozzle.OVERFLOW);
        var draws = new TreeMap<StorageCut.Nozzle, UnitCut.Contents>();
        double most = Math.min(layers.liquid, layers.top), left = over ? Math.min(most, layers.fill) : most;
        if (over) {
            var skim = layers.draw(0, layers.band(OIL, layers.fill, most), layers.band(AQ, layers.fill, most));
            if (skim != null) draws.put(StorageCut.Nozzle.OVERFLOW, skim);
        }
        int below = layers.table.waterBelow ? AQ : OIL, above = below == AQ ? OIL : AQ;
        double lower = layers.band(below, 0, left) * layers.volume(below), upper = layers.band(above, 0, left) * layers.volume(above);
        for (var n : open) {
            double share = StorageTable.lowerShare(spec.geometry(), bore(unit, n), lower, upper);
            double taken = Double.POSITIVE_INFINITY;
            if (share > 0) taken = lower / open.size() / share;
            if (share < 1) taken = Math.min(taken, upper / open.size() / (1 - share));
            if (!(taken > 0) || Double.isInfinite(taken)) continue;
            double[] part = new double[3];
            if (lower > 0) part[below] = taken * share / layers.volume(below);
            if (upper > 0) part[above] = taken * (1 - share) / layers.volume(above);
            var draw = layers.draw(0, part[OIL], part[AQ]);
            if (draw != null) draws.put(n, draw);
        }
        double[] moles = new double[s.moles.length];
        double[][] kg = s.kg == null ? null : new double[s.kg.length][moles.length];
        for (var d : draws.values()) {
            for (int w = 0; w < moles.length; w++) moles[w] += d.moles()[w];
            if (kg != null) {
                var tag = d.tags().kg();
                for (int q = 0; q < kg.length; q++) for (int w = 0; w < moles.length; w++) kg[q][w] += tag[q][w];
            }
        }
        double f = kept.covers(s, moles, kg);
        for (var e : draws.entrySet()) {
            var d = f >= 1 ? e.getValue() : share(e.getValue(), f);
            if (d != null) each[e.getKey().ordinal()] = cut.held(d);
        }
    }

    /** The narrowest bore of the line on outlet {@code n}, m, as a vessel's bottom end reads it; 0, the layers by volume, for none. */
    private double bore(long unit, StorageCut.Nozzle n) {
        long node = StorageCut.identity(unit, n, true);
        var graph = coordinator.observe(Objects.requireNonNull(cut.owner.apply(node))).graph();
        double least = Double.POSITIVE_INFINITY;
        for (var pipe : graph.pipes()) {
            if (graph.reservoirs().get(pipe.first()).id() != node && graph.reservoirs().get(pipe.second()).id() != node) continue;
            for (var section : pipe.sections()) least = Math.min(least, section.diameter());
        }
        return Double.isFinite(least) ? least : 0;
    }

    /** Asks the table of the contents as the cycle at {@code tick} left them, where they are not what the last was asked on and none is in flight. */
    private void request(Run r, long tick, WorldTopologyLedger.Registration reg) {
        var c = cut.unit(r.unit).contents();
        if (c == r.asked || !r.pending.isEmpty()) return;
        r.asked = c;
        double[] n = c.account().moles();
        double total = 0;
        for (double x : n) total += x;
        if (!(total > 0)) {
            r.table = null;
            return;
        }
        var model = world.island(compounds(reg.spec(), c));
        var moles = PortAccounts.onIsland(model.components(), axis, n);
        if (moles == null) return;
        var held = tags.tagCount() > 0 ? PortAccounts.tagsOnIsland(model.components(), axis, cut.tagsOf(c), model.tagModel()) : null;
        ask(r, tick, model, job(moles, c.account().energy(), c.solids(), held, r.table != null ? r.table.temperature : GUESS, reg));
    }

    /** The compounds a tank's contents are solved on: those they hold and those what they hold may turn into, as an island's vessel brings to its list. */
    private TreeSet<String> compounds(FluidDeviceSpec spec, DesalterUnit.Held c) {
        var set = new TreeSet<String>();
        set.add(CubicPhaseEvaluator.WATER);
        double[] n = c.account().moles();
        for (int w = 0; w < n.length; w++) if (n[w] > 0) set.add(axis.get(w));
        IslandSets.turns(new PassiveNetwork.Inventory(spec.volume(), n, c.account().energy(), c.solids(), spec.levelHeight()).withTags(tags.tagCount() > 0 ? cut.tagsOf(c) : null), world, set);
        IslandSets.boundGas(set, world);
        return set;
    }

    private double density(double[] moles, double temperature) {
        double total = 0;
        for (double n : moles) total += n;
        return Noise.ventDensity(PortAccounts.mass(weights, moles) / total, temperature);
    }

    // ---------------- reads ----------------

    /** What tank {@code unit}'s last cycle vented: its rate, kg/s, and its density, kg/m³; null for nothing. For the noise. */
    double @Nullable [] vent(long unit) {
        var r = runs.get(unit);
        return r == null || !(r.vented > 0) || !(r.ventDensity > 0) ? null : new double[] {r.vented / coordinator.time().seconds(CYCLE_TICKS), r.ventDensity};
    }

    /** The pressure at tank {@code r}'s {@code nozzle}, Pa: the atmosphere over the liquid, and at the foot the liquid's head, as the last cycle left it. */
    double pressure(long unit, StorageCut.Nozzle nozzle, WorldTopologyLedger.Registration r) {
        return StorageTable.surface(r.device().position().y(), r.spec().levelHeight()) + (nozzle == StorageCut.Nozzle.OVERFLOW ? 0 : unit(unit).head);
    }

    /** What tank {@code unit} holds, on the world list: its gas and its liquid, mol; all of it liquid before its first table. */
    double[][] held(long unit) {
        var r = runs.get(unit);
        double[] liquid = cut.unit(unit).contents().account().moles().clone(), gas = new double[liquid.length];
        if (r != null && r.table != null) {
            var split = r.table.prices.split(liquid);
            for (int w = 0; w < gas.length; w++) {
                gas[w] = liquid[w] * split[GAS][w];
                liquid[w] -= gas[w];
            }
        }
        return new double[][] {gas, liquid};
    }

    /**
     * What a view shows of a tank: the tick of its last cycle; its contents as its table in force states them, in the view's rows (oil, aqueous, gas),
     * null without a table or contents; their tags on the world list (null untagged) and their water's pH; the head over the foot, Pa; what the last cycle
     * vented and spilled, kg/s; and its notices.
     */
    public record Shown(long tick, FluidView.@Nullable State state, @Nullable TagSet tags, double pH, double head, double vented, double spilled, List<String> notices) {
    }

    /** Tank {@code unit}'s {@link Shown} in a vessel of {@code capacity} m³, or null for one with no run: arithmetic on the table's shares and molar volumes, never a flash. */
    public @Nullable Shown shown(long unit, double capacity) {
        var r = runs.get(unit);
        if (r == null) return null;
        long tick = Math.max(0, r.nextCycle - CYCLE_TICKS);
        double seconds = coordinator.time().seconds(CYCLE_TICKS);
        var held = cut.unit(unit).contents();
        double[] n = held.account().moles();
        double total = 0, mass = 0;
        for (double x : n) total += x;
        var t = r.table;
        if (t == null || !(total > 0)) return new Shown(tick, null, null, Double.NaN, r.head, r.vented / seconds, r.spilled / seconds, total > 0 ? with(r.notices, FIRST_READING, FIRST_READING) : r.notices);
        int[] rows = {OIL, AQ, GAS};
        double[][] moles = new double[3][n.length], split = t.prices.split(n);
        double[] volumes = new double[3];
        for (int k = 0; k < 3; k++) {
            for (int w = 0; w < n.length; w++) if (n[w] > 0) moles[k][w] = n[w] * split[rows[k]][w];
            volumes[k] = t.prices.phaseVolume(split, n, rows[k]);
        }
        for (int w = 0; w < n.length; w++) if (n[w] > 0) mass += n[w] * weights[w];
        var state = new FluidView.State(t.pressure, t.temperature, volumes[0] + volumes[1] + volumes[2], mass, volumes, moles, held.solids(), capacity);
        return new Shown(tick, state, tags.tagCount() > 0 ? cut.tagsOf(held) : null, t.pH, r.head, r.vented / seconds, r.spilled / seconds, r.notices);
    }
}
