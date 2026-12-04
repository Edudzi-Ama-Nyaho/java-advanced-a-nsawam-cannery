package com.amalitech.cannery.tally;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.amalitech.cannery.run.ProductionTally;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ShiftLogReaderTest {

    @TempDir
    Path folder;

    private final ShiftLogReader reader = new ShiftLogReader();

    @BeforeEach
    void resetLogCounts() {
        ShiftLogReader.resetLogCounts();
    }

    private Path writeLog(String... lines) throws IOException {
        return Files.write(folder.resolve("LINE_A_shift01.log"), List.of(lines));
    }

    @Test
    void readsStandardAndHeldRunsIntoOneTally() throws IOException {
        Path log = writeLog("LINE_A,R1,STANDARD,76", "LINE_A,R2,QUALITY_HOLD,61",
                "LINE_A,R3,STANDARD,50");

        ProductionTally tally = reader.read(log);

        assertEquals(new ProductionTally(Map.of("LINE_A", 126L), 61,
                Set.of("Held: 61 cases on LINE_A, run R2")), tally);
    }

    @Test
    void countsTheLogAsOpenedWhenReadingIt() throws IOException {
        Path log = writeLog("LINE_A,R1,STANDARD,76");

        reader.read(log);

        assertEquals(1, ShiftLogReader.logsOpened());
    }

    @Test
    void closesTheLogAfterReadingIt() throws IOException {
        Path log = writeLog("LINE_A,R1,STANDARD,76");

        reader.read(log);

        assertEquals(1, ShiftLogReader.logsClosed());
    }

    @Test
    void closesTheLogEvenWhenALineIsRefused() throws IOException {
        Path log = writeLog("LINE_A,R1,STANDARD,-5");

        assertThrows(IllegalArgumentException.class, () -> reader.read(log));

        assertEquals(1, ShiftLogReader.logsClosed());
    }

    @Test
    void readsAnEmptyLogAsAnEmptyTally() throws IOException {
        Path log = writeLog();

        assertEquals(ProductionTally.EMPTY_TALLY, reader.read(log));
    }

    @Test
    void refusesALineWithAnExtraColumn() throws IOException {
        Path log = writeLog("LINE_A,R1,STANDARD,76,extra");

        IllegalArgumentException refusal =
                assertThrows(IllegalArgumentException.class, () -> reader.read(log));

        assertEquals("line 1: expected 4 comma-separated columns, found 5: "
                + "LINE_A,R1,STANDARD,76,extra", refusal.getMessage());
    }

    @Test
    void refusesALineWithAMissingColumn() throws IOException {
        Path log = writeLog("LINE_A,R1,STANDARD,76", "LINE_A,R2,STANDARD");

        IllegalArgumentException refusal =
                assertThrows(IllegalArgumentException.class, () -> reader.read(log));

        assertEquals("line 2: expected 4 comma-separated columns, found 3: LINE_A,R2,STANDARD",
                refusal.getMessage());
    }

    @Test
    void refusesCasesThatAreNotAWholeNumber() throws IOException {
        Path log = writeLog("LINE_A,R1,STANDARD,abc");

        IllegalArgumentException refusal =
                assertThrows(IllegalArgumentException.class, () -> reader.read(log));

        assertEquals("line 1: cases is not a whole number: LINE_A,R1,STANDARD,abc",
                refusal.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5"})
    void refusesCasesThatAreNotMoreThanZero(String cases) throws IOException {
        Path log = writeLog("LINE_A,R1,STANDARD," + cases);

        IllegalArgumentException refusal =
                assertThrows(IllegalArgumentException.class, () -> reader.read(log));

        assertEquals("line 1: cases must be more than zero: LINE_A,R1,STANDARD," + cases,
                refusal.getMessage());
    }

    @Test
    void acceptsOneCaseAsTheSmallestValidCount() throws IOException {
        Path log = writeLog("LINE_A,R1,STANDARD,1");

        assertEquals(Map.of("LINE_A", 1L), reader.read(log).shippableCasesByProductionLine());
    }

    @Test
    void refusesABlankProductionLine() throws IOException {
        Path log = writeLog(",R1,STANDARD,5");

        IllegalArgumentException refusal =
                assertThrows(IllegalArgumentException.class, () -> reader.read(log));

        assertEquals("line 1: production line and run id must not be blank: ,R1,STANDARD,5",
                refusal.getMessage());
    }

    @Test
    void refusesABlankRunId() throws IOException {
        Path log = writeLog("LINE_A, ,STANDARD,5");

        IllegalArgumentException refusal =
                assertThrows(IllegalArgumentException.class, () -> reader.read(log));

        assertEquals("line 1: production line and run id must not be blank: LINE_A, ,STANDARD,5",
                refusal.getMessage());
    }

    @Test
    void refusesAnUnknownRunType() throws IOException {
        Path log = writeLog("LINE_A,R1,REWORK,30");

        IllegalArgumentException refusal =
                assertThrows(IllegalArgumentException.class, () -> reader.read(log));

        assertEquals("line 1: unknown run type REWORK: LINE_A,R1,REWORK,30",
                refusal.getMessage());
    }
}