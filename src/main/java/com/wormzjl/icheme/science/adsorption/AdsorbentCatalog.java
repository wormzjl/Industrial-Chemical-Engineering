package com.wormzjl.icheme.science.adsorption;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.material.JsonFields;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The adsorbents and the processes that run on them (kinds {@code adsorbents} and {@code adsorption_processes}), read apart
 * from the thermodynamic catalog. Each record declares its own {@code revision}; none is in a package identity.
 * {@link #parse} refuses a process whose adsorbent is missing or has no entry for a gas of the trial's feed;
 * {@link #checkComponents} refuses a gas that is no component.
 */
public final class AdsorbentCatalog {
    private final Map<String, Adsorbent> adsorbents;
    private final Map<String, AdsorptionProcess> processes;
    /** The file of each record, for a refusal. */
    private final Map<String, String> adsorbentFiles, processFiles;

    private AdsorbentCatalog(TreeMap<String, Adsorbent> adsorbents, TreeMap<String, AdsorptionProcess> processes, Map<String, String> adsorbentFiles,
            Map<String, String> processFiles) {
        this.adsorbents = Collections.unmodifiableMap(adsorbents); this.processes = Collections.unmodifiableMap(processes);
        this.adsorbentFiles = Map.copyOf(adsorbentFiles); this.processFiles = Map.copyOf(processFiles);
    }

    /** The adsorbents by id, in the order of their ids. */
    public Map<String, Adsorbent> adsorbents() { return adsorbents; }
    /** The processes by id, in the order of their ids. */
    public Map<String, AdsorptionProcess> processes() { return processes; }

    /**
     * The records among {@code resources} (path to JSON text) under {@code /materials/adsorbents/} and
     * {@code /materials/adsorption_processes/}; a refusal names the file and the field.
     */
    public static AdsorbentCatalog parse(Map<String, String> resources) {
        var adsorbents = new TreeMap<String, Adsorbent>();
        var processes = new TreeMap<String, AdsorptionProcess>();
        var adsorbentFiles = new TreeMap<String, String>();
        var processFiles = new TreeMap<String, String>();
        for (var entry : new TreeMap<>(resources).entrySet()) {
            String path = entry.getKey();
            boolean adsorbent = path.contains("/materials/adsorbents/"), process = path.contains("/materials/adsorption_processes/");
            if (!adsorbent && !process) continue;
            try {
                var o = JsonParser.parseString(entry.getValue()).getAsJsonObject();
                if (JsonFields.number(o, "schema_version") != 1) throw new IllegalArgumentException("schema_version: must be 1");
                if (adsorbent) {
                    var a = AdsorbentJson.adsorbent(o);
                    if (adsorbents.putIfAbsent(a.id(), a) != null) throw new IllegalArgumentException("id: duplicate adsorbent " + a.id());
                    adsorbentFiles.put(a.id(), path);
                } else {
                    var p = AdsorbentJson.process(o);
                    if (processes.putIfAbsent(p.id(), p) != null) throw new IllegalArgumentException("id: duplicate adsorption process " + p.id());
                    processFiles.put(p.id(), path);
                }
            } catch (RuntimeException invalid) { throw new IllegalArgumentException(path + ": " + invalid.getMessage(), invalid); }
        }
        for (var p : processes.values()) {
            String path = processFiles.get(p.id());
            var a = adsorbents.get(p.adsorbent());
            if (a == null) throw new IllegalArgumentException(path + ": adsorbent: unknown adsorbent " + p.adsorbent());
            for (var gas : p.trial().feed().keySet()) if (!a.gases().containsKey(gas))
                throw new IllegalArgumentException(path + ": trial.feed." + gas + ": the adsorbent " + a.id() + " has no entry for it");
        }
        return new AdsorbentCatalog(adsorbents, processes, adsorbentFiles, processFiles);
    }

    /**
     * Refuses a gas of an adsorbent, or a feed gas of a process, that is not among {@code components}; the refusal names the
     * file and the field. A process's product is one of its feed gases, so it is checked with them.
     */
    public void checkComponents(Set<String> components) {
        for (var a : adsorbents.values()) for (var gas : a.gases().keySet()) if (!components.contains(gas))
            throw new IllegalArgumentException(adsorbentFiles.get(a.id()) + ": gases." + gas + ": unknown component");
        for (var p : processes.values()) for (var gas : p.trial().feed().keySet()) if (!components.contains(gas))
            throw new IllegalArgumentException(processFiles.get(p.id()) + ": trial.feed." + gas + ": unknown component");
    }
}
