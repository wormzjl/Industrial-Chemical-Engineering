package com.wormzjl.icheme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The import rules between the top-level layers of {@code com.wormzjl.icheme} (codebase review, CODEBASE_REVIEW
 * section 3.1; DOCS_AND_COLLABORATION_PLAN section 2.4). It reads the sources of {@code src/main/java} as text and
 * loads no production class. A reference is an {@code import} line, or a code line (comments, strings and text
 * blocks stripped) that names another layer's type by its full name. The root layer is the classes directly in
 * {@code com.wormzjl.icheme} ({@code IChemE}).
 *
 * <p>Each rule held with no violation when it was added. A rule never leaves the test: a change that breaks one
 * moves the reference to the layer it belongs to. A rule joins when a cycle of section 3.1 is removed;
 * {@code tools/code-guide/map.mjs} prints the matrix and the rules that do not hold yet ({@code FORBIDDEN} there,
 * kept in step with {@link #RULES}).
 */
class LayeringTest {
    private static final Path ROOT = Path.of("src/main/java/com/wormzjl/icheme");
    private static final String PREFIX = "com.wormzjl.icheme.";
    private static final String ROOT_LAYER = "(root)";

    /** A layer that must not reference another, and why. */
    record Rule(String name, String from, String to, String reason) {}

    static final List<Rule> RULES = List.of(
            new Rule("science-free-of-runtime", "science", "runtime", "science is Minecraft-free and below the engine"),
            new Rule("science-free-of-world", "science", "world", "science is Minecraft-free"),
            new Rule("science-free-of-network", "science", "network", "science is Minecraft-free"),
            new Rule("science-free-of-client", "science", "client", "science is Minecraft-free"),
            new Rule("science-free-of-registry", "science", "registry", "science is Minecraft-free"),
            new Rule("science-free-of-compat", "science", "compat", "science is Minecraft-free"),
            new Rule("science-free-of-mixin", "science", "mixin", "science is Minecraft-free"),
            new Rule("science-free-of-mod-class", "science", ROOT_LAYER, "science is Minecraft-free"),
            new Rule("material-free-of-runtime", "material", "runtime", "the catalog loader sits below the engine"),
            new Rule("material-free-of-world", "material", "world", "the catalog loader sits below the world"),
            new Rule("material-free-of-network", "material", "network", "the catalog loader sits below the wire"),
            new Rule("material-free-of-client", "material", "client", "the catalog loader is common code"),
            new Rule("runtime-free-of-client", "runtime", "client", "the engine runs on the server"),
            new Rule("registry-free-of-client", "registry", "client", "registration is common code"),
            new Rule("compat-free-of-client", "compat", "client", "integrations are common code"));

    /**
     * A rule between two packages inside a layer: no file under {@code from} (a path under the root) names a type of
     * package {@code to} or of a package below it. The two solvers stand side by side (SOLVER_DECOUPLING_PLAN, section 2):
     * the column and the network share the kernel, the water module, the catalog and the plant layer above them, and
     * nothing else.
     */
    record PackageRule(String name, String from, String to, String reason) {}

    static final List<PackageRule> PACKAGE_RULES = List.of(
            new PackageRule("column-free-of-fluid", "science/column", "science.fluid", "the column solver does not read the network"),
            new PackageRule("column-free-of-equipment", "science/column", "science.equipment", "the column solver is below the equipment"),
            new PackageRule("column-free-of-machine", "science/column", "science.machine", "the column solver is beside the machines"),
            new PackageRule("column-free-of-plant", "science/column", "science.plant", "the plant layer is above the solvers"),
            new PackageRule("column-free-of-flowsheet", "science/column", "science.flowsheet", "the sheet is above the plant"),
            new PackageRule("fluid-free-of-column", "science/fluid", "science.column", "the network does not read the column solver"),
            new PackageRule("fluid-free-of-equipment", "science/fluid", "science.equipment", "the network is below the equipment"),
            new PackageRule("fluid-free-of-plant", "science/fluid", "science.plant", "the plant layer is above the solvers"),
            new PackageRule("fluid-free-of-flowsheet", "science/fluid", "science.flowsheet", "the sheet is above the plant"),
            new PackageRule("fluid-thermo-below-solver", "science/fluid/thermo", "science.fluid.solver", "the thermodynamics port is below the step solver that calls it"),
            new PackageRule("machine-free-of-column", "science/machine", "science.column", "the machines are beside the column solver"),
            new PackageRule("machine-free-of-plant", "science/machine", "science.plant", "the plant layer is above the solvers"),
            new PackageRule("machine-free-of-fluid", "science/machine", "science.fluid", "the machine laws are below the network"),
            new PackageRule("machine-free-of-flowsheet", "science/machine", "science.flowsheet", "the sheet is above the machines"),
            new PackageRule("machine-free-of-equipment", "science/machine", "science.equipment", "the machines are below the geometry"),
            new PackageRule("material-below-column", "science/material", "science.column", "the catalog is below the column solver; the column reads its presets"),
            new PackageRule("material-below-fluid", "science/material", "science.fluid", "the catalog is below the network; the network checks its inventories"),
            new PackageRule("material-below-equipment", "science/material", "science.equipment", "the catalog is below the equipment"),
            new PackageRule("material-below-machine", "science/material", "science.machine", "the catalog is below the machines"),
            new PackageRule("material-below-flowsheet", "science/material", "science.flowsheet", "the catalog is below the sheet"),
            new PackageRule("material-below-plant", "science/material", "science.plant", "the catalog is below the plant layer"),
            new PackageRule("integrity-below-machine", "science/integrity", "science.machine", "the integrity laws are pure, below the machine layer that books them"),
            new PackageRule("integrity-below-fluid", "science/integrity", "science.fluid", "the integrity laws are pure, below the fluid layer that books them"),
            new PackageRule("integrity-below-column", "science/integrity", "science.column", "the integrity laws are pure, below the column layer that books them"),
            new PackageRule("integrity-below-plant", "science/integrity", "science.plant", "the integrity laws are pure, below the plant layer that books them"),
            new PackageRule("integrity-below-flowsheet", "science/integrity", "science.flowsheet", "the integrity laws are pure, below the flowsheet layer that books them"),
            new PackageRule("integrity-below-equipment", "science/integrity", "science.equipment", "the integrity laws are pure, below the equipment layer that books them"),
            new PackageRule("solute-below-fluid", "science/solute", "science.fluid", "the tag records and the content function are pure, below the network that carries them"),
            new PackageRule("reaction-below-fluid", "science/reaction", "science.fluid", "the transformation records, rate laws and plan are pure, beside the tags and below the network whose tag pass applies them"));

    private static final Pattern IMPORT =
            Pattern.compile("^\\s*import\\s+(?:static\\s+)?com\\.wormzjl\\.icheme\\.([A-Za-z_]\\w*)[\\w.*]*\\s*;");
    private static final Pattern QUALIFIED = Pattern.compile("com\\.wormzjl\\.icheme\\.([A-Za-z_]\\w*)");

    /** A reference from one source line to a layer. */
    record Reference(Path file, int line, String layer, String text) {}

    @Test
    void layersReferenceOnlyWhatTheLayeringAllows() {
        Map<Path, List<Reference>> sources = scan();
        assertTrue(sources.size() > 100, "no sources found under " + ROOT.toAbsolutePath());
        var violations = new ArrayList<String>();
        for (var rule : RULES) {
            for (var entry : sources.entrySet()) {
                if (!layerOf(entry.getKey()).equals(rule.from())) continue;
                for (var ref : entry.getValue()) {
                    if (!ref.layer().equals(rule.to())) continue;
                    violations.add(rule.name() + " (" + rule.reason() + "): "
                            + ROOT.relativize(ref.file()).toString().replace('\\', '/') + ":" + ref.line()
                            + " " + ref.text());
                }
            }
        }
        if (!violations.isEmpty()) {
            fail(violations.size() + " forbidden references between layers:\n  " + String.join("\n  ", violations));
        }
    }

    @Test
    void packagesInsideALayerReferenceOnlyWhatTheLayeringAllows() {
        var violations = new ArrayList<String>();
        for (var rule : PACKAGE_RULES) {
            Path from = ROOT.resolve(rule.from());
            assertTrue(Files.isDirectory(from), rule.name() + ": no package " + rule.from());
            String forbidden = "com.wormzjl.icheme." + rule.to() + ".";
            for (var entry : scan().entrySet()) {
                if (!entry.getKey().startsWith(from)) continue;
                for (var ref : entry.getValue()) {
                    if (!ref.text().contains(forbidden)) continue;
                    violations.add(rule.name() + " (" + rule.reason() + "): "
                            + ROOT.relativize(ref.file()).toString().replace('\\', '/') + ":" + ref.line() + " " + ref.text());
                }
            }
        }
        if (!violations.isEmpty()) {
            fail(violations.size() + " forbidden references between packages:\n  " + String.join("\n  ", violations));
        }
    }

    @Test
    void everyRuleNamesALayerThatExists() {
        var layers = new java.util.TreeSet<String>();
        for (var file : scan().keySet()) layers.add(layerOf(file));
        for (var rule : RULES) {
            assertTrue(layers.contains(rule.from()), rule.name() + ": no layer " + rule.from() + " in " + layers);
            assertTrue(layers.contains(rule.to()), rule.name() + ": no layer " + rule.to() + " in " + layers);
        }
    }

    private static Map<Path, List<Reference>> scan() {
        var out = new TreeMap<Path, List<Reference>>();
        try (Stream<Path> files = Files.walk(ROOT)) {
            for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java")).sorted()::iterator) {
                out.put(file, references(file, Files.readString(file, StandardCharsets.UTF_8)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    private static String layerOf(Path file) {
        Path rel = ROOT.relativize(file);
        return rel.getNameCount() == 1 ? ROOT_LAYER : rel.getName(0).toString();
    }

    private static String layerName(String segment) {
        return Character.isUpperCase(segment.charAt(0)) ? ROOT_LAYER : segment;
    }

    static List<Reference> references(Path file, String source) {
        var refs = new ArrayList<Reference>();
        String[] lines = stripJava(source).split("\n", -1);
        for (int k = 0; k < lines.length; k++) {
            String line = lines[k];
            Matcher imp = IMPORT.matcher(line);
            if (imp.find()) {
                refs.add(new Reference(file, k + 1, layerName(imp.group(1)), line.trim()));
                continue;
            }
            if (line.stripLeading().startsWith("package ")) continue;
            Matcher q = QUALIFIED.matcher(line);
            var seen = new java.util.HashSet<String>();
            while (q.find()) {
                String layer = layerName(q.group(1));
                if (seen.add(layer)) refs.add(new Reference(file, k + 1, layer, line.trim()));
            }
        }
        return refs;
    }

    /** The code of a Java source with comments, strings, text blocks and char literals blanked; newlines kept. */
    static String stripJava(String src) {
        var out = new StringBuilder(src.length());
        int n = src.length();
        int i = 0;
        while (i < n) {
            char c = src.charAt(i);
            char d = i + 1 < n ? src.charAt(i + 1) : '\0';
            if (c == '/' && d == '/') {
                while (i < n && src.charAt(i) != '\n') i++;
                continue;
            }
            if (c == '/' && d == '*') {
                i += 2;
                while (i < n && !(src.charAt(i) == '*' && i + 1 < n && src.charAt(i + 1) == '/')) {
                    if (src.charAt(i) == '\n') out.append('\n');
                    i++;
                }
                i += 2;
                continue;
            }
            if (c == '"' && d == '"' && i + 2 < n && src.charAt(i + 2) == '"') {
                i += 3;
                while (i < n && !(src.charAt(i) == '"' && i + 2 < n && src.charAt(i + 1) == '"' && src.charAt(i + 2) == '"')) {
                    if (src.charAt(i) == '\\') i++;
                    else if (src.charAt(i) == '\n') out.append('\n');
                    i++;
                }
                i += 3;
                out.append("\"\"");
                continue;
            }
            if (c == '"' || c == '\'') {
                i++;
                while (i < n && src.charAt(i) != c && src.charAt(i) != '\n') {
                    if (src.charAt(i) == '\\') i++;
                    i++;
                }
                i++;
                out.append(c).append(c);
                continue;
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /**
     * The water's chemistry is its records' (batch 2026-12-25-amine-absorption, the owner's rule of 2026-12-26: one model for any mixture): no
     * class of the solvers, the plant's columns, the sheet or the walls names an amine, ammonia or an acid gas by id. What it reads of one it asks the records.
     * The two that may: the air's own composition, and a bed whose solid takes up hydrogen sulfide.
     */
    @Test
    void theSolversNameNoGasOfTheWater() throws IOException {
        // Every id the records state: the masters, their compounds, bound compounds and ion tags, and the species but the hydrogen ion, which the law itself balances.
        var records = com.wormzjl.icheme.science.material.MaterialCatalog.bundled().aqueous();
        var ids = new java.util.TreeSet<String>(records.species().keySet());
        ids.remove("hydrogen_ion");
        for (var m : records.masters().values()) {
            ids.add(m.id());
            ids.add(m.compound());
            ids.addAll(m.bound().values());
            if (m.ionTag() != null) ids.add(m.ionTag());
        }
        assertTrue(ids.containsAll(List.of("carbon_dioxide", "CarbonDioxide", "MonoethanolamineCarbonDioxide", "acid_chloride", "bisulfide")), ids::toString);
        var named = Pattern.compile("\"(" + String.join("|", ids) + ")\"");
        var allowed = java.util.Set.of("science/fluid/network/Air.java", "science/flowsheet/unit/PurifierUnit.java");
        var found = new ArrayList<String>();
        for (String folder : List.of("science/column", "science/plant/column", "science/flowsheet", "science/fluid", "science/integrity", "science/aqueous")) try (Stream<Path> files = Files.walk(ROOT.resolve(folder))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).sorted().toList()) {
                String at = ROOT.relativize(file).toString().replace('\\', '/');
                Matcher match = named.matcher(Files.readString(file, StandardCharsets.UTF_8));
                while (match.find()) if (!allowed.contains(at)) found.add(at + ": " + match.group(1));
            }
        }
        assertTrue(found.isEmpty(), () -> "compounds of the water's chemistry named in code: " + found);
    }

    /** One pH (stage A4): what a stock's water is comes from the water chemistry; the netted closed form is the soil's alone. */
    @Test
    void onlyTheSoilReadsTheNettedPh() throws IOException {
        try (Stream<Path> files = Files.walk(ROOT)) {
            var users = files.filter(f -> f.toString().endsWith(".java")).filter(f -> {
                try { return Files.readString(f, StandardCharsets.UTF_8).contains("acidSidePh("); } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
            }).map(f -> ROOT.relativize(f).toString().replace('\\', '/')).sorted().toList();
            assertEquals(List.of("science/pollution/SoilWater.java", "science/solute/Speciation.java"), users);
        }
    }
}
