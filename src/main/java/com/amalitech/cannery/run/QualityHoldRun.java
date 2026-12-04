package com.amalitech.cannery.run;

import java.util.Map;
import java.util.Set;

/** A run on quality hold: its cases cannot ship yet, so they are counted apart with a note. */
public record QualityHoldRun(String productionLine, String runId, long cases)
        implements ProductionRun {

    @Override
    public ProductionTally toTally() {
        String note = "Held: " + cases + " cases on " + productionLine + ", run " + runId;
        return new ProductionTally(Map.of(), cases, Set.of(note));
    }
}