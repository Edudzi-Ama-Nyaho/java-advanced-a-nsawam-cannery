package com.amalitech.cannery.tally;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.amalitech.cannery.run.ProductionTally;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NightlyTallyTest {

    private static final Path SAMPLE_DATA = Path.of("data");
    private static final int STRESS_THREADS = 16;

    @TempDir
    Path folder;

    private final NightlyTally nightlyTally =
            new NightlyTally(STRESS_THREADS, new ShiftLogReader());

    private static List<Path> logsIn(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.filter(file -> file.toString().endsWith(".log")).sorted().toList();
        }
    }

    @RepeatedTest(20)
    void matchesTheExpectedAnswerForTheSampleNightOnSixteenThreads() throws Exception {
        String expectedAnswer = Files.readString(SAMPLE_DATA.resolve("EXPECTED.txt")).trim();

        ProductionTally night = nightlyTally.tallyAll(logsIn(SAMPLE_DATA));

        assertEquals(expectedAnswer, answerLine(night));
    }

    // Same format as EXPECTED.txt: grand shippable total, held cases, held-run notes.
    private static String answerLine(ProductionTally night) {
        long grandTotal = night.shippableCasesByProductionLine().values().stream()
                .mapToLong(Long::longValue).sum();
        return grandTotal + "," + night.heldCases() + "," + night.heldRunNotes().size();
    }

    @Test
    void failsNamingTheLogThatHasABadLine() throws IOException {
        Files.writeString(folder.resolve("LINE_A_shift01.log"), "LINE_A,R1,STANDARD,76\n");
        Path badLog = Files.writeString(folder.resolve("LINE_B_shift01.log"),
                "LINE_B,R1,STANDARD,-5\n");

        TallyFailedException failure = assertThrows(TallyFailedException.class,
                () -> nightlyTally.tallyAll(logsIn(folder)));

        assertEquals("Could not tally shift log " + badLog, failure.getMessage());
    }

    @Test
    void failsWhenTotalsAcrossLogsAreTooLargeToAdd() throws IOException {
        String largestRun = "LINE_A,R1,STANDARD," + Long.MAX_VALUE + "\n";
        Files.writeString(folder.resolve("LINE_A_shift01.log"), largestRun);
        Path secondLog = Files.writeString(folder.resolve("LINE_A_shift02.log"), largestRun);

        TallyFailedException failure = assertThrows(TallyFailedException.class,
                () -> nightlyTally.tallyAll(logsIn(folder)));

        assertEquals("Case totals too large to add after shift log " + secondLog,
                failure.getMessage());
    }

    @Test
    void keepsTheOriginalCauseOfAFailure() throws IOException {
        Files.writeString(folder.resolve("LINE_B_shift01.log"), "LINE_B,R1,STANDARD,-5\n");

        TallyFailedException failure = assertThrows(TallyFailedException.class,
                () -> nightlyTally.tallyAll(logsIn(folder)));

        assertInstanceOf(IllegalArgumentException.class, failure.getCause());
    }

    @Test
    void failsNamingTheLogThatCannotBeOpened() throws IOException {
        Path unreadableLog = Files.createDirectory(folder.resolve("LINE_C_shift01.log"));

        TallyFailedException failure = assertThrows(TallyFailedException.class,
                () -> nightlyTally.tallyAll(List.of(unreadableLog)));

        assertEquals("Could not tally shift log " + unreadableLog, failure.getMessage());
    }
}