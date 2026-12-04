package com.amalitech.cannery.run;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class QualityHoldRunTest {

    @Test
    void countsItsCasesAsHeldWithANoteForTheMorningShift() {
        QualityHoldRun run = new QualityHoldRun("LINE_A", "LINE_A-S5-12", 61);

        assertEquals(new ProductionTally(Map.of(), 61,
                Set.of("Held: 61 cases on LINE_A, run LINE_A-S5-12")), run.toTally());
    }
}