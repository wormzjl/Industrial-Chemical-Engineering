package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.RelativeComposition;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Keeps the simulator's relative entry drafts separate from the absolute carrier flow on the sheet. */
final class FeedMixture {
    private Map<String, Double> written;
    private List<String> axis = List.of();
    private RelativeComposition composition;

    RelativeComposition get(StreamProps.Fluids fluids, Flowsheet.Feed feed) {
        if (composition == null || !axis.equals(fluids.axis()) || !feed.amounts().equals(written)) {
            boolean mass = composition != null && composition.mass();
            written = feed.amounts();
            axis = List.copyOf(fluids.axis());
            double[] amounts = axis.stream().mapToDouble(id -> written.getOrDefault(id, 0.0)).toArray();
            var weights = IntStream.range(0, axis.size()).mapToObj(fluids::weight).toList();
            composition = new RelativeComposition(axis, weights, amounts);
            for (int i = 0; i < amounts.length; i++)
                if (amounts[i] == 0 && written.containsKey(axis.get(i))) composition.add(i);
            if (mass) composition.toggleBasis();
        }
        return composition;
    }

    void write(SheetContext x, String id, String step) {
        var feed = x.editor().stream(id).feed();
        var edit = get(x.fluids(), feed);
        var amounts = new LinkedHashMap<>(feed.amounts());
        double flow = 0;
        for (var component : axis) {
            var old = amounts.remove(component);
            if (old != null) flow += old;
        }
        double relativeTotal;
        double[] fractions;
        try {
            relativeTotal = edit.total();
            fractions = relativeTotal == 0 ? new double[axis.size()] : edit.moleFractions();
        } catch (IllegalArgumentException invalid) {
            return;
        }
        if (flow == 0) {
            flow = relativeTotal * SheetUnits.KMOL_PER_HOUR;
            if (edit.mass() && flow > 0) {
                double weight = 0;
                for (int i = 0; i < fractions.length; i++) weight += fractions[i] * x.fluids().weight(i);
                flow = relativeTotal / 3600 / weight;
            }
        }
        if (!Double.isFinite(flow)) return;
        for (int i : edit.rows()) amounts.put(axis.get(i), fractions[i] * flow);
        var next = new Flowsheet.Feed(feed.temperature(), feed.pressure(), amounts, feed.solids(), feed.unknown(), feed.crude());
        if (x.editor().setFeed(id, next, step)) written = next.amounts();
    }
}
