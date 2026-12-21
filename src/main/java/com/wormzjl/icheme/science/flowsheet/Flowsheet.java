package com.wormzjl.icheme.science.flowsheet;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A flowsheet's facts (batch 2026-11-02-process-simulator, plan section 3.9): what the player drew and set. Results are state
 * and live in a {@link FlowsheetRun}; {@link FlowsheetFile} is the format. Each record's {@code unknown} holds the fields a later
 * version put there, which this one keeps and writes back.
 *
 * @param basis    the package the sheet's streams flash on
 * @param units    the tiles, in sheet order
 * @param streams  the lines between ports; an end with no port is a pill
 * @param settings the solver's numbers
 * @param sizing   what the player keeps of sizing: sizes, modes, types and entries, by item id (sizing plan section 3.9)
 * @param catalysts the sheet's catalyst library (batch 2026-12-11-catalyst-trickle-bed, S1.3): designs by value under the names a
 *                  trickle bed's zones give; empty in a file before the field
 */
public record Flowsheet(Basis basis, List<Unit> units, List<Stream> streams, FlowsheetSolver.Settings settings, SizingFacts sizing, JsonObject unknown,
                        List<Catalyst> catalysts) {
    /**
     * A catalyst of the sheet's library (S1.3): its name, which a trickle bed's zone names, and its design by value, as a
     * catalyst item carries it. {@code unknown} holds what a later version put in the row.
     */
    public record Catalyst(String name, com.wormzjl.icheme.science.catalyst.CatalystDesign design, JsonObject unknown) {
        public Catalyst {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(design, "design");
            Objects.requireNonNull(unknown, "unknown");
            if (name.isBlank()) throw new IllegalArgumentException("A catalyst's name is blank");
        }

        public Catalyst(String name, com.wormzjl.icheme.science.catalyst.CatalystDesign design) {
            this(name, design, new JsonObject());
        }
    }

    /** The package, by its id, the identity of the data the sheet's compounds ran on when its file was written
     * ({@link RevisionNotice#stamped}; a file of an earlier version holds the package's declared revision), and the component
     * ids the sheet was drawn on. */
    public record Basis(String packageId, String revision, List<String> components, JsonObject unknown) {
        public Basis {
            Objects.requireNonNull(packageId, "packageId");
            Objects.requireNonNull(revision, "revision");
            components = List.copyOf(components);
            Objects.requireNonNull(unknown, "unknown");
        }

        public Basis(String packageId, String revision, List<String> components) {
            this(packageId, revision, components, new JsonObject());
        }
    }

    /**
     * A tile.
     *
     * @param id   stable, unique in the sheet: what a stream's end names
     * @param type the stable type string, {@link UnitTypes}
     * @param name its tag, which the player may change
     */
    public record Unit(String id, String type, String name, int x, int y, Params params, JsonObject unknown) {
        public Unit {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(params, "params");
            Objects.requireNonNull(unknown, "unknown");
        }

        public Unit(String id, String type, String name, int x, int y, Params params) {
            this(id, type, name, x, y, params, new JsonObject());
        }
    }

    /** One end of a stream: a unit's port by their stable strings. */
    public record End(String unit, String port, JsonObject unknown) {
        public End {
            Objects.requireNonNull(unit, "unit");
            Objects.requireNonNull(port, "port");
            Objects.requireNonNull(unknown, "unknown");
        }

        public End(String unit, String port) {
            this(unit, port, new JsonObject());
        }
    }

    /** A corner of a stream's line on the sheet. */
    public record Point(int x, int y, JsonObject unknown) {
        public Point {
            Objects.requireNonNull(unknown, "unknown");
        }

        public Point(int x, int y) {
            this(x, y, new JsonObject());
        }
    }

    /**
     * A stream. With no {@code from} it is a feed pill and needs {@code feed}; with no {@code to} it is a product pill. A line
     * between two ports may hold a {@code feed} too: its first estimate, for a loop that cannot start from no flow
     * ({@link FlowsheetCompiler#estimates}).
     *
     * @param id    unique in the sheet
     * @param route the corners the player gave its line; none is the shortest way
     */
    public record Stream(String id, String name, @Nullable End from, @Nullable End to, @Nullable Feed feed, List<Point> route, JsonObject unknown) {
        public Stream {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(name, "name");
            route = List.copyOf(route);
            Objects.requireNonNull(unknown, "unknown");
        }

        public Stream(String id, String name, @Nullable End from, @Nullable End to, @Nullable Feed feed) {
            this(id, name, from, to, feed, List.of(), new JsonObject());
        }
    }

    /**
     * A feed's conditions, as the Fluid Generator's page sets them.
     *
     * @param temperature K
     * @param pressure    Pa
     * @param amounts     mol/s by component id, in the order the file holds them, so a sheet survives a change of the axis
     * @param solids      what it carries as a slurry
     * @param crude       its crude stated by value (batch 2026-11-16-solute-reaction-system, WP8a, D13), null for none: the
     *                    feed then states no contents
     */
    public record Feed(double temperature, double pressure, Map<String, Double> amounts, List<Solid> solids, JsonObject unknown, @Nullable Crude crude) {
        public Feed {
            amounts = Collections.unmodifiableMap(new LinkedHashMap<>(amounts));
            solids = List.copyOf(solids);
            Objects.requireNonNull(unknown, "unknown");
        }

        public Feed(double temperature, double pressure, Map<String, Double> amounts, List<Solid> solids, JsonObject unknown) {
            this(temperature, pressure, amounts, solids, unknown, null);
        }

        public Feed(double temperature, double pressure, Map<String, Double> amounts, List<Solid> solids) {
            this(temperature, pressure, amounts, solids, new JsonObject());
        }

        /** This feed with {@code value} as its crude (null: none). */
        public Feed withCrude(@Nullable Crude value) {
            return new Feed(temperature, pressure, amounts, solids, unknown, value);
        }
    }

    /**
     * A feed's crude stated by value (batch 2026-11-16-solute-reaction-system, WP8a, D13): what the player typed. Its contents
     * are the default profile of the feed's cuts times one factor per tag ({@code ContentProfile.contents}); no grade is named.
     *
     * @param label   an assay's id or the player's own name for the crude: a label only, never a key
     * @param factors one factor per tag id, not negative (absent: 1); a factor on a tag spread evenly over the cuts
     *                ({@code EVEN}, salt and hydrolysable chloride) has no effect: such a tag has no profile
     * @param targets per tag spread evenly over the cuts, kg of tag per kg of the feed's oil (its hydrocarbons, the water left
     *                out), not negative (WP8b); placed as an assay's targets are; absent: none of the tag
     * @param carriers per tag id, its contents on each carrier by component id, kg of tag per kg of the carrier, not negative
     *                 (a pasted stream's own tags, the owner's 2026-11-22 "the copy function should copy tags as well"):
     *                 placed exactly, ahead of the factors and targets, for the tags it states; such a tag takes no factor
     *                 and no target. A tag stated with no carrier is none of it. Absent: none stated, as before the field
     */
    public record Crude(String label, Map<String, Double> factors, JsonObject unknown, Map<String, Double> targets,
                        Map<String, Map<String, Double>> carriers) {
        public Crude {
            Objects.requireNonNull(label, "label");
            factors = Collections.unmodifiableMap(new LinkedHashMap<>(factors));
            targets = Collections.unmodifiableMap(new LinkedHashMap<>(targets));
            for (var entry : factors.entrySet())
                if (!(entry.getValue() >= 0) || !Double.isFinite(entry.getValue())) throw new IllegalArgumentException("Invalid crude factor " + entry.getKey());
            for (var entry : targets.entrySet())
                if (!(entry.getValue() >= 0) || !Double.isFinite(entry.getValue())) throw new IllegalArgumentException("Invalid crude target " + entry.getKey());
            var stated = new LinkedHashMap<String, Map<String, Double>>();
            for (var tag : carriers.entrySet()) {
                var row = new LinkedHashMap<>(tag.getValue());
                for (var entry : row.entrySet())
                    if (!(entry.getValue() >= 0) || !Double.isFinite(entry.getValue())) throw new IllegalArgumentException("Invalid crude content " + tag.getKey() + " on " + entry.getKey());
                stated.put(tag.getKey(), Collections.unmodifiableMap(row));
            }
            carriers = Collections.unmodifiableMap(stated);
            Objects.requireNonNull(unknown, "unknown");
        }

        public Crude(String label, Map<String, Double> factors, JsonObject unknown, Map<String, Double> targets) {
            this(label, factors, unknown, targets, Map.of());
        }

        public Crude(String label, Map<String, Double> factors, JsonObject unknown) {
            this(label, factors, unknown, Map.of());
        }

        public Crude(String label, Map<String, Double> factors) {
            this(label, factors, new JsonObject());
        }
    }

    /**
     * One particle grade of a slurry feed.
     *
     * @param material    the solid material's id
     * @param micrometres its diameter, as the world's particle size reads it
     * @param massFlow    kg/s
     */
    public record Solid(String material, String micrometres, double massFlow, JsonObject unknown) {
        public Solid {
            Objects.requireNonNull(material, "material");
            Objects.requireNonNull(micrometres, "micrometres");
            Objects.requireNonNull(unknown, "unknown");
        }

        public Solid(String material, String micrometres, double massFlow) {
            this(material, micrometres, massFlow, new JsonObject());
        }
    }

    public Flowsheet {
        Objects.requireNonNull(basis, "basis");
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(sizing, "sizing");
        units = List.copyOf(units);
        streams = List.copyOf(streams);
        Objects.requireNonNull(unknown, "unknown");
        catalysts = List.copyOf(catalysts);
        var names = new java.util.HashSet<String>();
        for (var catalyst : catalysts) if (!names.add(catalyst.name())) throw new IllegalArgumentException("Two catalysts named " + catalyst.name());
    }

    /** A sheet with no catalyst library. */
    public Flowsheet(Basis basis, List<Unit> units, List<Stream> streams, FlowsheetSolver.Settings settings, SizingFacts sizing, JsonObject unknown) {
        this(basis, units, streams, settings, sizing, unknown, List.of());
    }

    public Flowsheet(Basis basis, List<Unit> units, List<Stream> streams, FlowsheetSolver.Settings settings) {
        this(basis, units, streams, settings, SizingFacts.NONE, new JsonObject());
    }

    /** This sheet with its sizing facts at {@code sizing}. */
    public Flowsheet with(SizingFacts sizing) {
        return new Flowsheet(basis, units, streams, settings, sizing, unknown, catalysts);
    }

    /** This sheet on {@code basis}. */
    public Flowsheet with(Basis basis) {
        return new Flowsheet(basis, units, streams, settings, sizing, unknown, catalysts);
    }

    /** This sheet with its catalyst library at {@code catalysts}. */
    public Flowsheet withCatalysts(List<Catalyst> catalysts) {
        return new Flowsheet(basis, units, streams, settings, sizing, unknown, catalysts);
    }

    /** The library's catalyst named {@code name}, null where it holds none. */
    public @Nullable Catalyst catalyst(String name) {
        for (var catalyst : catalysts) if (catalyst.name().equals(name)) return catalyst;
        return null;
    }

    /** A copy that shares nothing mutable: a {@link Params} and every {@code unknown} wrap a {@link JsonObject}. */
    public Flowsheet copy() {
        var units = this.units.stream().map(u -> new Unit(u.id(), u.type(), u.name(), u.x(), u.y(), new Params(u.params().json().deepCopy()), u.unknown().deepCopy())).toList();
        var streams = this.streams.stream().map(s -> new Stream(s.id(), s.name(), copy(s.from()), copy(s.to()), copy(s.feed()), s.route().stream().map(p -> new Point(p.x(), p.y(), p.unknown().deepCopy())).toList(), s.unknown().deepCopy())).toList();
        var catalysts = this.catalysts.stream().map(c -> new Catalyst(c.name(), c.design(), c.unknown().deepCopy())).toList();
        return new Flowsheet(new Basis(basis.packageId(), basis.revision(), basis.components(), basis.unknown().deepCopy()), units, streams, settings, sizing.copy(), unknown.deepCopy(), catalysts);
    }

    private static @Nullable End copy(@Nullable End end) {
        return end == null ? null : new End(end.unit(), end.port(), end.unknown().deepCopy());
    }

    private static @Nullable Feed copy(@Nullable Feed feed) {
        return feed == null ? null : new Feed(feed.temperature(), feed.pressure(), feed.amounts(), feed.solids().stream().map(s -> new Solid(s.material(), s.micrometres(), s.massFlow(), s.unknown().deepCopy())).toList(), feed.unknown().deepCopy(),
                feed.crude() == null ? null : new Crude(feed.crude().label(), feed.crude().factors(), feed.crude().unknown().deepCopy(), feed.crude().targets(), feed.crude().carriers()));
    }
}
