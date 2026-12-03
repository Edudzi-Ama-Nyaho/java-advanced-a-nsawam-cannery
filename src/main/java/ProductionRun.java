/** One production run from a shift log; each kind of run knows how it counts. */
sealed interface ProductionRun permits StandardRun, QualityHoldRun {

    ProductionTally toTally();
}