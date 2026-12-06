package com.wormzjl.icheme;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * No common class names a client class, so a dedicated server never loads one: a common class reaches the client
 * through {@link ClientHooks} (code guide, client-rendering.md). It reads the sources of {@code src/main/java} as text
 * (comments, strings and text blocks stripped by {@link LayeringTest#stripJava}) and loads no production class.
 *
 * <p>The client side is the package {@code client}, the client classes of the integrations ({@link #CLIENT_COMPAT}) and
 * the client mixins ({@code icheme.mixins.json}'s {@code client} list).
 * A common class may not name {@code net.minecraft.client}, {@code net.neoforged.neoforge.client} (its model data
 * excepted: NeoForge ships it on both sides), a type of the {@code client} package, or a client integration class.
 * The exceptions are named, each with its reason.
 */
class ClientBoundaryTest {
    private static final Path ROOT = Path.of("src/main/java/com/wormzjl/icheme");

    /** Client classes of the integrations, reached only from client code or behind a dist check. */
    static final Set<String> CLIENT_COMPAT = Set.of(
            "compat/create/CreateCompatClient.java",
            "compat/create/CreateCouplingRenderer.java",
            "compat/curios/CuriosRespiratorClient.java",
            "compat/jei/IChemEJeiPlugin.java");

    /** Common files that may name a client class, and why. */
    static final Map<String, String> ALLOWED_FILES = Map.of(
            "compat/create/CreateCompat.java",
            "registers its client renderers behind FMLEnvironment.dist.isClient() at mod construction, before ClientHooks is installed");

    /**
     * Classes of the {@code client} package that hold plain data and name no client class (checked below), so a
     * server may load them; common code may name them. Their move out of {@code client} is an open item.
     */
    static final Map<String, String> NEUTRAL = Map.of(
            "client.ClientConfig", "the client config's spec is registered on both sides (IChemE)",
            "client.gui.control.ProgramDraft", "the test world builds control programs (testworld.ControlExamples)",
            "client.gui.control.ProgramTemplates", "the test world builds control programs (testworld.ControlExamples)",
            "client.gui.flowsheet.SimulatorHost", "the simulator's results record (network.SimulatorResults, testworld.CrudeUnitPlant)");

    private static final Pattern CLIENT_TYPE = Pattern.compile("com\\.wormzjl\\.icheme\\.(client(?:\\.[a-z_]\\w*)*\\.[A-Z]\\w*|client\\.\\*|client(?:\\.[a-z_]\\w*)*\\.\\*)");
    private static final Pattern VANILLA_CLIENT = Pattern.compile("net\\.minecraft\\.client\\.");
    private static final Pattern NEOFORGE_CLIENT = Pattern.compile("net\\.neoforged\\.neoforge\\.client\\.(?!model\\.data\\.)|com\\.mojang\\.blaze3d\\.");
    private static final Pattern COMPAT_NAME = Pattern.compile("\\b(CreateCompatClient|CreateCouplingRenderer|CuriosRespiratorClient|IChemEJeiPlugin)\\b");

    @Test
    void commonClassesNameNoClientClass() {
        var violations = new ArrayList<String>();
        for (var entry : sources().entrySet()) {
            var file = entry.getKey();
            if (clientSide(file) || ALLOWED_FILES.containsKey(file)) continue;
            violations.addAll(violations(file, entry.getValue()));
        }
        if (!violations.isEmpty())
            fail("common classes name client classes; route them through ClientHooks:\n  " + String.join("\n  ", violations));
    }

    /** The scan finds each kind of client reference and passes the allowed ones. */
    @Test
    void theScanFindsEachKindOfClientReference() {
        var source = LayeringTest.stripJava(String.join("\n",
                "import com.wormzjl.icheme.client.DataControlRenderer;",
                "import com.wormzjl.icheme.client.gui.*;",
                "import net.minecraft.client.Minecraft;",
                "import net.neoforged.neoforge.client.event.ScreenEvent;",
                "import net.neoforged.neoforge.client.model.data.ModelData;",
                "import com.mojang.blaze3d.vertex.PoseStack;",
                "class A { void f() { com.wormzjl.icheme.client.MoverSounds.track(this); }",
                "  void g() { CreateCompatClient.register(null); }",
                "  Object c = com.wormzjl.icheme.client.ClientConfig.SPEC;",
                "  void h() { com.wormzjl.icheme.ClientHooks.client().openGuide(); }",
                "  // com.wormzjl.icheme.client.WallWeeps.track(this);",
                "  String s = \"net.minecraft.client.Minecraft\"; }"));
        var found = violations("x/A.java", source);
        assertTrue(found.size() == 7, "seven: a client import, a wildcard, vanilla, a NeoForge event, blaze3d, a full-name call and a"
                + " client integration class; not the model data, the neutral class, the hook, the comment or the string: " + found);
    }

    private static java.util.List<String> violations(String file, String stripped) {
        var out = new ArrayList<String>();
        var lines = stripped.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            var line = lines[i];
            if (VANILLA_CLIENT.matcher(line).find() || NEOFORGE_CLIENT.matcher(line).find()) out.add(file + ":" + (i + 1) + " " + line.strip());
            var client = CLIENT_TYPE.matcher(line);
            while (client.find())
                if (!NEUTRAL.containsKey(client.group(1))) out.add(file + ":" + (i + 1) + " " + client.group());
            var compat = COMPAT_NAME.matcher(line);
            if (compat.find()) out.add(file + ":" + (i + 1) + " " + compat.group());
        }
        return out;
    }

    /** The neutral classes, and the client classes they import in turn, name no Minecraft or NeoForge client class. */
    @Test
    void neutralClassesNameNoClientClass() {
        var sources = sources();
        var open = new ArrayList<>(NEUTRAL.keySet());
        var seen = new java.util.HashSet<String>();
        var violations = new ArrayList<String>();
        while (!open.isEmpty()) {
            var name = open.removeLast();
            if (!seen.add(name)) continue;
            var file = name.replace('.', '/') + ".java";
            var source = sources.get(file);
            assertTrue(source != null, "no source for " + name);
            if (VANILLA_CLIENT.matcher(source).find() || NEOFORGE_CLIENT.matcher(source).find()) violations.add(name);
            var client = CLIENT_TYPE.matcher(source);
            while (client.find()) {
                if (client.group(1).endsWith("*")) violations.add(name + " imports " + client.group());
                else open.add(client.group(1));
            }
        }
        assertTrue(violations.isEmpty(), "neutral classes reach client classes: " + violations);
    }

    private static boolean clientSide(String file) {
        return file.startsWith("client/") || CLIENT_COMPAT.contains(file) || packetHandler(file) || CLIENT_MIXINS.contains(file);
    }

    /** The mixins of {@code icheme.mixins.json}'s {@code client} list: Mixin applies them on the client only. */
    private static final Set<String> CLIENT_MIXINS = clientMixins();

    private static Set<String> clientMixins() {
        try {
            var json = Files.readString(Path.of("src/main/resources/icheme.mixins.json"));
            var list = Pattern.compile("\"client\"\\s*:\\s*\\[([^\\]]*)]").matcher(json);
            if (!list.find()) return Set.of();
            var names = Pattern.compile("\"([A-Za-z_]\\w*)\"").matcher(list.group(1));
            var out = new java.util.HashSet<String>();
            while (names.find()) out.add("mixin/" + names.group(1) + ".java");
            return Set.copyOf(out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The client-bound packet handlers of {@code network}: NeoForge's lambdas, run only on the client's side. */
    private static boolean packetHandler(String file) {
        return file.startsWith("network/") && file.endsWith("Network.java") && file.indexOf('/', "network/".length()) < 0;
    }

    private static Map<String, String> sources() {
        var out = new java.util.TreeMap<String, String>();
        try (Stream<Path> files = Files.walk(ROOT)) {
            for (var path : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator)
                out.put(ROOT.relativize(path).toString().replace('\\', '/'), LayeringTest.stripJava(Files.readString(path)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }
}
