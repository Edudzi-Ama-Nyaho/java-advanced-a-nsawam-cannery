package com.amalitech.cannery;

import com.amalitech.cannery.run.ProductionTally;
import com.amalitech.cannery.tally.NightlyTally;
import com.amalitech.cannery.tally.ShiftLogReader;
import com.amalitech.cannery.tally.TallyFailedException;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Nsawam Cannery: nightly production tally. Reads the day's shift logs, one file per production
 * line per shift, and totals how many cases each line produced. Quality-hold cases are counted
 * apart, because held stock cannot be shipped yet.
 */
public class BatchTally {

    static final int FILES = 150;
    static final int RECORDS_PER_FILE = 60;
    static final int DEFAULT_STRESS_RUNS = 200;
    static final int DEFAULT_STRESS_THREADS = 16;
    static final int RUN_THREADS = 8;
    static final Path DATA = Paths.get("data");

    // The night's result, written only by tally() on the main thread; the stress mode reads them.
    final Map<String, Long> totals = new HashMap<>(); // shippable cases per production line
    long heldCases = 0; // quality-hold cases, counted apart
    final List<String> warnings = new ArrayList<>(); // one note per held run, for the morning shift

    public static void main(String[] args) throws Exception {
        String cmd = args.length > 0 ? args[0] : "run";
        try {
            switch (cmd) {
                case "generate" -> generate();
                case "stress" -> stress(
                        args.length > 1 ? Integer.parseInt(args[1]) : DEFAULT_STRESS_RUNS,
                        args.length > 2 ? Integer.parseInt(args[2]) : DEFAULT_STRESS_THREADS);
                default -> new BatchTally().runOnce();
            }
        } catch (TallyFailedException e) {
            System.err.println(e.getMessage() + ": " + e.getCause());
            System.exit(1);
        } catch (ArithmeticException e) {
            System.err.println("Grand shippable total too large to add: " + e);
            System.exit(1);
        }
    }

    long tally(int threads) throws Exception {
        NightlyTally nightlyTally = new NightlyTally(threads, new ShiftLogReader());
        ProductionTally nightTally = nightlyTally.tallyAll(listData());
        totals.clear();
        totals.putAll(nightTally.shippableCasesByProductionLine());
        heldCases = nightTally.heldCases();
        warnings.clear();
        warnings.addAll(nightTally.heldRunNotes());
        long grand = 0;
        for (long v : totals.values()) {
            grand = Math.addExact(grand, v);
        }
        return grand;
    }

    void runOnce() throws Exception {
        long grand = tally(RUN_THREADS);
        System.out.println("Shippable cases per line:");
        new TreeMap<>(totals).forEach((k, v) -> System.out.println("  " + k + ": " + v));
        System.out.println("Held cases: " + heldCases + " (" + warnings.size() + " held runs)");
        System.out.println("Grand shippable total: " + grand);
    }

    static List<Path> listData() throws IOException {
        List<Path> out = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(DATA, "*.log")) {
            for (Path p : ds) out.add(p);
        }
        out.sort(Comparator.naturalOrder());
        return out;
    }

    // ---------------------------------------------------------------- generate
    static void generate() throws IOException {
        Files.createDirectories(DATA);
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(DATA, "*.log")) {
            for (Path p : ds) Files.delete(p);
        }
        Random rnd = new Random(42);
        long expectedGrand = 0, expectedScalar = 0;
        Set<String> expectedWarnings = new HashSet<>();
        for (int i = 0; i < FILES; i++) {
            StringBuilder sb = new StringBuilder();
            String lineId = "LINE_" + (char) ('A' + (i % 3));
            int shift = i / 3 + 1;
            for (int j = 0; j < RECORDS_PER_FILE; j++) {
                String runId = lineId + "-S" + shift + "-" + (j + 1);
                long cases = 40 + rnd.nextInt(121);
                if (rnd.nextInt(12) == 0) {
                    sb.append(lineId).append(',').append(runId).append(",QUALITY_HOLD,").append(cases).append('\n');
                    expectedScalar += cases;
                    expectedWarnings.add("Held: " + cases + " cases on " + lineId + ", run " + runId);
                } else {
                    sb.append(lineId).append(',').append(runId).append(",STANDARD,").append(cases).append('\n');
                    expectedGrand += cases;
                }
            }
            Files.writeString(DATA.resolve(String.format("%s_shift%02d.log", lineId, shift)), sb.toString());
        }
        Files.writeString(DATA.resolve("EXPECTED.txt"),
                expectedGrand + "," + expectedScalar + "," + expectedWarnings.size() + "\n");
        System.out.println("Generated " + FILES + " files. Expected: grand total " + expectedGrand
                + ", held cases " + expectedScalar + ", " + expectedWarnings.size() + " held-run notes.");
    }

    // ---------------------------------------------------------------- stress
    static void stress(int runs, int threads) throws Exception {
        String[] e = Files.readString(DATA.resolve("EXPECTED.txt")).trim().split(",");
        long expGrand = Long.parseLong(e[0]), expScalar = Long.parseLong(e[1]);
        int expWarnings = Integer.parseInt(e[2]);
        AtomicInteger crashedWorkers = new AtomicInteger();
        Thread.setDefaultUncaughtExceptionHandler((t, ex) -> crashedWorkers.incrementAndGet());
        ShiftLogReader.logsOpened.set(0);
        ShiftLogReader.logsClosed.set(0);
        int wrong = 0, crashedRuns = 0, shown = 0;
        for (int i = 0; i < runs; i++) {
            int before = crashedWorkers.get();
            BatchTally job = new BatchTally();
            long grand = job.tally(threads);
            boolean crashed = crashedWorkers.get() > before;
            boolean bad = grand != expGrand || job.heldCases != expScalar || job.warnings.size() != expWarnings;
            if (crashed) crashedRuns++;
            if (bad) wrong++;
            if ((crashed || bad) && shown++ < 10) {
                System.out.println("run " + i + ": grand " + grand + " (expected " + expGrand + "), held cases "
                        + job.heldCases + " (expected " + expScalar + "), held-run notes " + job.warnings.size()
                        + " (expected " + expWarnings + ")" + (crashed ? ", a worker thread crashed" : ""));
            }
        }
        System.out.println("--- " + runs + " runs on " + threads + " threads: " + wrong + " wrong, "
                + crashedRuns + " with a crashed worker, " + (runs - wrong) + " correct");
        System.out.println("--- log readers opened: " + ShiftLogReader.logsOpened.get()
                + ", closed: " + ShiftLogReader.logsClosed.get());
    }
}