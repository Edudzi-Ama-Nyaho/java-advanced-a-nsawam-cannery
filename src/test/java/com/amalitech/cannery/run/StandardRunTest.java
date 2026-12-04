package com.amalitech.cannery.run;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StandardRunTest {

    @Test
    void countsItsCasesAsShippableForItsProductionLine() {
        StandardRun run = new StandardRun("LINE_A", 76);

        assertEquals(new ProductionTally(Map.of("LINE_A", 76L), 0, Set.of()), run.toTally());
    }
}