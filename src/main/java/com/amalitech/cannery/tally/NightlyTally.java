package com.amalitech.cannery.tally;

import com.amalitech.cannery.run.ProductionTally;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Counts all of a night's shift logs in parallel and combines them into one tally. */
public class NightlyTally {

    private final int threads;
    private final ShiftLogReader reader;

    public NightlyTally(int threads, ShiftLogReader reader) {
        this.threads = threads;
        this.reader = reader;
    }

    public ProductionTally tallyAll(List<Path> logFiles) throws InterruptedException {
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            Map<Path, Future<ProductionTally>> fileTallies = new LinkedHashMap<>();
            for (Path logFile : logFiles) {
                fileTallies.put(logFile, pool.submit(() -> reader.read(logFile)));
            }
            return combine(fileTallies);
        }
    }

    private ProductionTally combine(Map<Path, Future<ProductionTally>> fileTallies)
            throws InterruptedException {
        ProductionTally nightTally = ProductionTally.EMPTY_TALLY;
        for (Map.Entry<Path, Future<ProductionTally>> fileTally : fileTallies.entrySet()) {
            try {
                nightTally = nightTally.addTally(fileTally.getValue().get());
            } catch (ExecutionException e) {
                throw new TallyFailedException(
                        "Could not tally shift log " + fileTally.getKey(), e.getCause());
            } catch (ArithmeticException e) {
                throw new TallyFailedException(
                        "Case totals too large to add after shift log " + fileTally.getKey(), e);
            }
        }
        return nightTally;
    }
}