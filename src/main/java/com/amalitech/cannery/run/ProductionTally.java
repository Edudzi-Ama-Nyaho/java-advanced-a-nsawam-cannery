package com.amalitech.cannery.run;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** The cases counted from one shift log, or from a whole night of them. */
public record ProductionTally(Map<String, Long> shippableCasesByProductionLine, long heldCases,
        Set<String> heldRunNotes) {

    public static final ProductionTally EMPTY_TALLY = new ProductionTally(Map.of(), 0, Set.of());

    public ProductionTally {
        shippableCasesByProductionLine = Map.copyOf(shippableCasesByProductionLine);
        heldRunNotes = Set.copyOf(heldRunNotes);
    }

    public ProductionTally addTally(ProductionTally other) {
        Map<String, Long> mergedCases = new HashMap<>(shippableCasesByProductionLine);
        other.shippableCasesByProductionLine.forEach((productionLine, cases) ->
                mergedCases.merge(productionLine, cases, Math::addExact));
        Set<String> mergedNotes = new HashSet<>(heldRunNotes);
        mergedNotes.addAll(other.heldRunNotes);
        return new ProductionTally(mergedCases, Math.addExact(heldCases, other.heldCases),
                mergedNotes);
    }
}