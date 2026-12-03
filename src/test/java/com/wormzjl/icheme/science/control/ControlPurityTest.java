package com.wormzjl.icheme.science.control;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The control model is pure (batch 2026-12-01-control-system, brief 1): no file of {@code science/control} names Minecraft
 * or the mod's runtime, client, world or network packages, by an import or a qualified name. Read from the sources.
 */
class ControlPurityTest {
    private static final Pattern FORBIDDEN =
            Pattern.compile("net\\.minecraft|com\\.mojang|net\\.neoforged|com\\.wormzjl\\.icheme\\.(runtime|client|world|network)\\b");

    @Test
    void noControlSourceNamesTheGameOrTheRuntime() throws Exception {
        var folder = Path.of("src/main/java/com/wormzjl/icheme/science/control");
        var found = new ArrayList<String>();
        int files = 0;
        try (var paths = Files.list(folder)) {
            for (var path : paths.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                files++;
                var lines = Files.readAllLines(path);
                for (int i = 0; i < lines.size(); i++)
                    if (FORBIDDEN.matcher(lines.get(i)).find()) found.add(path.getFileName() + ":" + (i + 1) + " " + lines.get(i).strip());
            }
        }
        assertTrue(files >= 8, "the model's sources were read: " + files);
        assertEquals(java.util.List.of(), found);
    }
}
