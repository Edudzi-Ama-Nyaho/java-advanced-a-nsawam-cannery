package com.amalitech.cannery.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProductionTallyTest {

    private final ProductionTally first = new ProductionTally(
            Map.of("LINE_A", 100L), 5, Set.of("Held: 5 cases on LINE_A, run R1"));
    private final ProductionTally second = new ProductionTally(
            Map.of("LINE_A", 20L, "LINE_B", 7L), 3, Set.of("Held: 3 cases on LINE_B, run R2"));

    @Test
    void addTallySumsCasesForTheSameProductionLine() {
        ProductionTally combined = first.addTally(second);

        assertEquals(120L, combined.shippableCasesByProductionLine().get("LINE_A").longValue());
    }

    @Test
    void addTallyKeepsAProductionLineFoundInOnlyOneTally() {
        ProductionTally combined = first.addTally(second);

        assertEquals(7L, combined.shippableCasesByProductionLine().get("LINE_B").longValue());
    }

    @Test
    void addTallyAddsHeldCases() {
        assertEquals(8, first.addTally(second).heldCases());
    }

    @Test
    void addTallyKeepsOneCopyOfARepeatedNote() {
        ProductionTally combined = first.addTally(first);

        assertEquals(Set.of("Held: 5 cases on LINE_A, run R1"), combined.heldRunNotes());
    }

    @Test
    void addTallyRefusesShippableCasesTooLargeToAdd() {
        ProductionTally fullLine =
                new ProductionTally(Map.of("LINE_A", Long.MAX_VALUE), 0, Set.of());

        assertThrows(ArithmeticException.class, () -> fullLine.addTally(first));
    }

    @Test
    void addTallyRefusesHeldCasesTooLargeToAdd() {
        ProductionTally fullHold = new ProductionTally(Map.of(), Long.MAX_VALUE, Set.of());

        assertThrows(ArithmeticException.class, () -> fullHold.addTally(first));
    }

    @Test
    void addTallyLeavesTheOriginalTallyUnchanged() {
        first.addTally(second);

        assertEquals(new ProductionTally(Map.of("LINE_A", 100L), 5,
                Set.of("Held: 5 cases on LINE_A, run R1")), first);
    }
}