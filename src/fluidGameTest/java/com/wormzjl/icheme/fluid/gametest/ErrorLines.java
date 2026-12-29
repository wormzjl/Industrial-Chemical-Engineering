package com.wormzjl.icheme.fluid.gametest;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.LongFunction;
import java.util.regex.Pattern;

/** The error lines the mod logs while a review runs, counted by what they say and of which unit: a run that logs one is not clean, whatever its plant reaches. */
final class ErrorLines extends AbstractAppender {
    /** What an error line says, as "column OVERDRAWN BOTTOMS", and the unit it names, -1 where it names none. */
    record Kind(String what, long unit) {
    }

    private static final String OURS = "com.wormzjl.icheme";
    private static final Pattern STATUS = Pattern.compile("^(\\S+).*? status=(\\w+)"), UNIT = Pattern.compile(" unit=(\\d+)"), PORT = Pattern.compile(" port=(\\w+)");

    private final Map<Kind, Integer> counted = new java.util.LinkedHashMap<>();
    private final List<Kind> fresh = new ArrayList<>();

    private ErrorLines() {
        super("icheme-review-errors", null, null, true, Property.EMPTY_ARRAY);
    }

    /** Listens from now on, until {@link #end}. */
    static ErrorLines begin() {
        var out = new ErrorLines();
        out.start();
        ((Logger) LogManager.getRootLogger()).addAppender(out);
        return out;
    }

    void end() {
        ((Logger) LogManager.getRootLogger()).removeAppender(this);
        stop();
    }

    @Override
    public synchronized void append(LogEvent event) {
        if (!event.getLevel().isMoreSpecificThan(Level.ERROR) || !String.valueOf(event.getLoggerName()).startsWith(OURS)) return;
        var kind = kind(event.getMessage().getFormattedMessage());
        if (counted.merge(kind, 1, Integer::sum) == 1) fresh.add(kind);
    }

    static Kind kind(String line) {
        var status = STATUS.matcher(line);
        if (!status.find()) return new Kind(line.length() > 80 ? line.substring(0, 80) : line, -1);
        var unit = UNIT.matcher(line);
        var port = PORT.matcher(line);
        return new Kind(status.group(1) + " " + status.group(2) + (port.find() ? " " + port.group(1) : ""), unit.find() ? Long.parseLong(unit.group(1)) : -1);
    }

    /** The kinds that came for the first time since the last call. */
    synchronized List<Kind> fresh() {
        var out = List.copyOf(fresh);
        fresh.clear();
        return out;
    }

    /** By unit, as {@code named} calls it, how many lines of each kind there were; empty for a clean run. */
    synchronized Map<String, Map<String, Integer>> byUnit(LongFunction<String> named) {
        var out = new TreeMap<String, Map<String, Integer>>();
        counted.forEach((kind, n) -> out.computeIfAbsent(kind.unit() < 0 ? "no unit" : named.apply(kind.unit()), k -> new TreeMap<>()).merge(kind.what(), n, Integer::sum));
        return out;
    }
}
