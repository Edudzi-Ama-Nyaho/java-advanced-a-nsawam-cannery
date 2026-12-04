package com.amalitech.cannery;

import com.amalitech.cannery.run.ProductionTally;
import com.amalitech.cannery.tally.ShiftLogReader;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/** The course's measuring tools: regenerates the sample night and stress-tests the tally on it. */
class StressTester {

    static final int FILES = 150;
    static final int RECORDS_PER_FILE = 60;

    static void generate() throws IOException {
        Files.createDirectories(BatchTally.DATA);
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(BatchTally.DATA, "*.log")) {
            for (Path p : ds) {
                Files.delete(p);
            }
        }
        Random rnd = new Random(42);
        long expectedGrand = 0;
        long expectedScalar = 0;
        Set<String> expectedWarnings = new HashSet<>();
        for (int i = 0; i < FILES; i++) {
            StringBuilder sb = new StringBuilder();
            String lineId = "LINE_" + (char) ('A' + (i % 3));
            int shift = i / 3 + 1;
            for (int j = 0; j < RECORDS_PER_FILE; j++) {
                String runId = lineId + "-S" + shift + "-" + (j + 1);
                long cases = 40 + rnd.nextInt(121);
                if (rnd.nextInt(12) == 0) {
                    sb.append(lineId).append(',').append(runId).append(",QUALITY_HOLD,")
                            .append(cases).append('\n');
                    expectedScalar += cases;
                    expectedWarnings.add(
                            "Held: " + cases + " cases on " + lineId + ", run " + runId);
                } else {
                    sb.append(lineId).append(',').append(runId).append(",STANDARD,")
                            .append(cases).append('\n');
                    expectedGrand += cases;
                }
            }
            Path logFile =
                    BatchTally.DATA.resolve(String.format("%s_shift%02d.log", lineId, shift));
            Files.writeString(logFile, sb.toString());
        }
        Files.writeString(BatchTally.DATA.resolve("EXPECTED.txt"),
                expectedGrand + "," + expectedScalar + "," + expectedWarnings.size() + "\n");
        System.out.println("Generated " + FILES + " files. Expected: grand total " + expectedGrand
                + ", held cases " + expectedScalar + ", " + expectedWarnings.size()
                + " held-run notes.");
    }

    static void stress(int runs, int threads) throws IOException, InterruptedException {
        String[] e = Files.readString(BatchTally.DATA.resolve("EXPECTED.txt")).trim().split(",");
        long expGrand = Long.parseLong(e[0]);
        long expScalar = Long.parseLong(e[1]);
        int expWarnings = Integer.parseInt(e[2]);
        AtomicInteger crashedWorkers = new AtomicInteger();
        Thread.setDefaultUncaughtExceptionHandler((t, ex) -> crashedWorkers.incrementAndGet());
        ShiftLogReader.resetLogCounts();
        int wrong = 0;
        int crashedRuns = 0;
        int shown = 0;
        for (int i = 0; i < runs; i++) {
            int before = crashedWorkers.get();
            ProductionTally night = BatchTally.tally(threads);
            long grand = BatchTally.grandShippableTotal(night);
            boolean crashed = crashedWorkers.get() > before;
            boolean bad = grand != expGrand || night.heldCases() != expScalar
                    || night.heldRunNotes().size() != expWarnings;
            if (crashed) {
                crashedRuns++;
            }
            if (bad) {
                wrong++;
            }
            if ((crashed || bad) && shown++ < 10) {
                System.out.println("run " + i + ": grand " + grand + " (expected " + expGrand
                        + "), held cases " + night.heldCases() + " (expected " + expScalar
                        + "), held-run notes " + night.heldRunNotes().size()
                        + " (expected " + expWarnings + ")"
                        + (crashed ? ", a worker thread crashed" : ""));
            }
        }
        System.out.println("--- " + runs + " runs on " + threads + " threads: " + wrong + " wrong, "
                + crashedRuns + " with a crashed worker, " + (runs - wrong) + " correct");
        System.out.println("--- log readers opened: " + ShiftLogReader.logsOpened()
                + ", closed: " + ShiftLogReader.logsClosed());
    }
}