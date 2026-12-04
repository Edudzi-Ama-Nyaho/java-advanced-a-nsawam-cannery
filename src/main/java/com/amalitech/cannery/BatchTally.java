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
import java.util.List;
import java.util.TreeMap;

/**
 * Nsawam Cannery: nightly production tally. Reads the day's shift logs, one file per production
 * line per shift, and totals how many cases each line produced. Quality-hold cases are counted
 * apart, because held stock cannot be shipped yet.
 */
public class BatchTally {

    static final Path DATA = Paths.get("data");
    static final int RUN_THREADS = 8;
    static final int DEFAULT_STRESS_RUNS = 200;
    static final int DEFAULT_STRESS_THREADS = 16;
    private static final String STRESS_USAGE =
            "Usage: stress [runs] [threads], each a whole number above zero";

    public static void main(String[] args) throws Exception {
        String cmd = args.length > 0 ? args[0] : "run";
        try {
            switch (cmd) {
                case "generate" -> StressTester.generate();
                case "stress" -> StressTester.stress(
                        positiveCountArg(args, 1, DEFAULT_STRESS_RUNS),
                        positiveCountArg(args, 2, DEFAULT_STRESS_THREADS));
                default -> runOnce();
            }
        } catch (TallyFailedException e) {
            System.err.println(e.getMessage() + ": " + e.getCause());
            System.exit(1);
        } catch (ArithmeticException e) {
            System.err.println("Grand shippable total too large to add across production lines: "
                    + e.getMessage());
            System.exit(1);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }
    }

    static ProductionTally tally(int threads) throws IOException, InterruptedException {
        NightlyTally nightlyTally = new NightlyTally(threads, new ShiftLogReader());
        return nightlyTally.tallyAll(listData());
    }

    static long grandShippableTotal(ProductionTally night) {
        long grandTotal = 0;
        for (long cases : night.shippableCasesByProductionLine().values()) {
            grandTotal = Math.addExact(grandTotal, cases);
        }
        return grandTotal;
    }

    private static void runOnce() throws IOException, InterruptedException {
        ProductionTally night = tally(RUN_THREADS);
        long grandTotal = grandShippableTotal(night);
        System.out.println("Shippable cases per line:");
        new TreeMap<>(night.shippableCasesByProductionLine()).forEach((productionLine, cases) ->
                System.out.println("  " + productionLine + ": " + cases));
        System.out.println("Held cases: " + night.heldCases() + " ("
                + night.heldRunNotes().size() + " held runs)");
        System.out.println("Grand shippable total: " + grandTotal);
    }

    static List<Path> listData() throws IOException {
        List<Path> out = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(DATA, "*.log")) {
            for (Path p : ds) {
                out.add(p);
            }
        }
        out.sort(Comparator.naturalOrder());
        return out;
    }

    private static int positiveCountArg(String[] args, int index, int fallback) {
        if (args.length <= index) {
            return fallback;
        }
        int count;
        try {
            count = Integer.parseInt(args[index]);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(STRESS_USAGE + ", found " + args[index], e);
        }
        if (count <= 0) {
            throw new IllegalArgumentException(STRESS_USAGE + ", found " + args[index]);
        }
        return count;
    }
}