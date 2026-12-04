package com.amalitech.cannery.run;

import java.util.Map;
import java.util.Set;

/** A normal run: its cases can be shipped. */
public record StandardRun(String productionLine, long cases) implements ProductionRun {

    @Override
    public ProductionTally toTally() {
        return new ProductionTally(Map.of(productionLine, cases), 0, Set.of());
    }
}