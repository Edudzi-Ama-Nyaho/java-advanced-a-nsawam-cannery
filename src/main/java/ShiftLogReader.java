import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/** Turns one shift log file into the tally of its production runs. */
class ShiftLogReader {

    // Counts every log opened and closed. The stress mode reports them.
    static final AtomicInteger logsOpened = new AtomicInteger();
    static final AtomicInteger logsClosed = new AtomicInteger();

    ProductionTally read(Path logFile) throws IOException {
        try (Stream<String> logLines = openLog(logFile)) {
            return logLines.map(this::tallyLogLine)
                    .reduce(ProductionTally.EMPTY_TALLY, ProductionTally::addTally);
        }
    }

    private ProductionTally tallyLogLine(String logLine) {
        String[] columns = logLine.split(",");
        String productionLine = columns[0];
        String runId = columns[1];
        String runType = columns[2];
        long cases = Long.parseLong(columns[3]);
        if (runType.equals("STANDARD")) {
            return new ProductionTally(Map.of(productionLine, cases), 0, Set.of());
        } else if (runType.equals("QUALITY_HOLD")) {
            String note = "Held: " + cases + " cases on " + productionLine + ", run " + runId;
            return new ProductionTally(Map.of(), cases, Set.of(note));
        }
        return ProductionTally.EMPTY_TALLY;
    }

    private static Stream<String> openLog(Path logFile) throws IOException {
        logsOpened.incrementAndGet();
        return Files.lines(logFile).onClose(logsClosed::incrementAndGet);
    }
}