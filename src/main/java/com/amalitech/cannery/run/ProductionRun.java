package com.amalitech.cannery.run;

/** One production run from a shift log; each kind of run knows how it counts. */
public sealed interface ProductionRun permits StandardRun, QualityHoldRun {

    ProductionTally toTally();
}