package com.amalitech.cannery.tally;

import com.amalitech.cannery.run.ProductionRun;
import com.amalitech.cannery.run.ProductionTally;
import com.amalitech.cannery.run.QualityHoldRun;
import com.amalitech.cannery.run.StandardRun;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/** Turns one shift log file into the tally of its production runs, refusing malformed lines. */
public class ShiftLogReader {

    private static final int COLUMNS_PER_LINE = 4;

    // Counts every log opened and closed, so the stress mode can show that none is left open.
    private static final AtomicInteger logsOpened = new AtomicInteger();
    private static final AtomicInteger logsClosed = new AtomicInteger();

    public static int logsOpened() {
        return logsOpened.get();
    }

    public static int logsClosed() {
        return logsClosed.get();
    }

    public static void resetLogCounts() {
        logsOpened.set(0);
        logsClosed.set(0);
    }

    ProductionTally read(Path logFile) throws IOException {
        try (Stream<String> logLines = openLog(logFile)) {
            ProductionTally fileTally = ProductionTally.EMPTY_TALLY;
            Iterator<String> lines = logLines.iterator();
            int lineNumber = 0;
            while (lines.hasNext()) {
                lineNumber++;
                ProductionRun run = parseRun(new LogLine(lineNumber, lines.next()));
                fileTally = fileTally.addTally(run.toTally());
            }
            return fileTally;
        }
    }

    private ProductionRun parseRun(LogLine logLine) {
        String[] columns = splitColumns(logLine);
        String productionLine = columns[0];
        String runId = columns[1];
        String runType = columns[2];
        if (productionLine.isBlank() || runId.isBlank()) {
            throw logLine.refuse("production line and run id must not be blank");
        }
        long cases = parseCases(columns[3], logLine);
        return switch (runType) {
            case "STANDARD" -> new StandardRun(productionLine, cases);
            case "QUALITY_HOLD" -> new QualityHoldRun(productionLine, runId, cases);
            default -> throw logLine.refuse("unknown run type " + runType);
        };
    }

    private String[] splitColumns(LogLine logLine) {
        String[] columns = logLine.text().split(",", -1);
        if (columns.length != COLUMNS_PER_LINE) {
            throw logLine.refuse("expected " + COLUMNS_PER_LINE
                    + " comma-separated columns, found " + columns.length);
        }
        return columns;
    }

    private long parseCases(String casesColumn, LogLine logLine) {
        long cases;
        try {
            cases = Long.parseLong(casesColumn);
        } catch (NumberFormatException e) {
            throw logLine.refuse("cases is not a whole number", e);
        }
        if (cases <= 0) {
            throw logLine.refuse("cases must be more than zero");
        }
        return cases;
    }

    private static Stream<String> openLog(Path logFile) throws IOException {
        logsOpened.incrementAndGet();
        return Files.lines(logFile).onClose(logsClosed::incrementAndGet);
    }

    /** One line of a shift log and its position, so a refusal can say exactly where it is. */
    private record LogLine(int number, String text) {

        IllegalArgumentException refuse(String problem) {
            return new IllegalArgumentException("line " + number + ": " + problem + ": " + text);
        }

        IllegalArgumentException refuse(String problem, Throwable cause) {
            return new IllegalArgumentException(
                    "line " + number + ": " + problem + ": " + text, cause);
        }
    }
}