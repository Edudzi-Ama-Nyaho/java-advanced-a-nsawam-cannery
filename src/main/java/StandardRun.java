import java.util.Map;
import java.util.Set;

/** A normal run: its cases can be shipped. */
record StandardRun(String productionLine, long cases) implements ProductionRun {

    @Override
    public ProductionTally toTally() {
        return new ProductionTally(Map.of(productionLine, cases), 0, Set.of());
    }
}