package com.amalitech.cannery.tally;

import com.amalitech.cannery.run.ProductionRun;
import com.amalitech.cannery.run.ProductionTally;
import com.amalitech.cannery.run.QualityHoldRun;
import com.amalitech.cannery.run.StandardRun;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/** Turns one shift log file into the tally of its production runs. */
public class ShiftLogReader {

    // Counts every log opened and closed. The stress mode reports them.
    public static final AtomicInteger logsOpened = new AtomicInteger();
    public static final AtomicInteger logsClosed = new AtomicInteger();

    ProductionTally read(Path logFile) throws IOException {
        try (Stream<String> logLines = openLog(logFile)) {
            return logLines.map(this::parseRun)
                    .map(ProductionRun::toTally)
                    .reduce(ProductionTally.EMPTY_TALLY, ProductionTally::addTally);
        }
    }

    private ProductionRun parseRun(String logLine) {
        String[] columns = logLine.split(",");
        String productionLine = columns[0];
        String runId = columns[1];
        String runType = columns[2];
        long cases = Long.parseLong(columns[3]);
        return switch (runType) {
            case "STANDARD" -> new StandardRun(productionLine, cases);
            case "QUALITY_HOLD" -> new QualityHoldRun(productionLine, runId, cases);
            default -> throw new IllegalArgumentException(
                    "Unknown run type " + runType + " in line: " + logLine);
        };
    }

    private static Stream<String> openLog(Path logFile) throws IOException {
        logsOpened.incrementAndGet();
        return Files.lines(logFile).onClose(logsClosed::incrementAndGet);
    }
}