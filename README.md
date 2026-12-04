# Nsawam Cannery nightly tally

Every night this program reads the day's shift logs (one file per production line per shift) and
works out how many cases each line produced. Cases on quality hold are counted apart, because held
stock cannot be shipped yet. The morning shift uses these totals to know where each line stands.

The original job gave different wrong totals from night to night, sometimes crashed, and after a
while ran out of open files. This version fixes all of that and proves it with the stress harness
and a test suite. The diagnosis, evidence and design notes are in `DIAGNOSIS.md`.

## Summary of what was wrong and what changed

Ranked by risk to the cannery (causes and risk in `DIAGNOSIS.md` Part 1, fixes and evidence in
Part 2):

1. **Failures were hidden:** errors were printed and skipped, crashed workers were lost, and the job
   still exited 0. Now any failure stops the run, names the file and exits 1.
2. **A shared list crashed workers** mid-file (`ConcurrentModificationException`), losing the rest
   of the file.
3. **Lost updates on line totals:** threads overwrote each other's additions; under load this lost
   tens of thousands of cases.
4. **Lost updates on held cases.**
5. **Lost held-run notes.**
6. **Log files were never closed:** 30,000 opened, 0 closed per stress run.
7. **Unknown run types were silently ignored**, so the coming rework runs would have vanished.

Ranks 2 to 5 were fixed by not sharing anything between threads: each file is counted on its own
and only the main thread adds the results. Rank 6 by try-with-resources, rank 1 by collecting
results with `Future.get()`, rank 7 by a sealed interface of run records.

**The one improvement:** every log line is validated before it is counted. A line with the wrong
number of columns, a blank production line or run id, or a case count that is not a whole number
above zero stops the run with the file name and line number, instead of being counted. Case totals
are also checked as they are added, so a total too large for a `long` stops the run instead of
wrapping to a negative number.

## What you need

- JDK 21 or newer (developed on JDK 25, compiled for Java 21). Check with `java -version`.
- Maven 3.6.3 or newer for the tests. IntelliJ IDEA's built-in Maven works (Maven tool window).

## How to run it

From the project folder (the one containing `data`), on Windows PowerShell:

```powershell
javac --release 21 -d target\classes (Get-ChildItem src\main\java -Recurse -Filter *.java).FullName

# run the job once and print the line totals
java -cp target\classes com.amalitech.cannery.BatchTally run

# stress harness: by default 200 runs on 16 threads, each compared with the known answer
java -cp target\classes com.amalitech.cannery.BatchTally stress
java -cp target\classes com.amalitech.cannery.BatchTally stress 500 8  # 500 runs, 8 threads

# regenerate the sample data (optional; rewrites data and the expected answer)
java -cp target\classes com.amalitech.cannery.BatchTally generate
```

On any operating system with Maven, build with Maven instead and run the same commands:

```bash
mvn -q compile
java -cp target/classes com.amalitech.cannery.BatchTally run
```

`stress` given anything other than whole numbers above zero prints a usage line and exits 1.

Expected output of `run`:

```text
Shippable cases per line:
  LINE_A: 272569
  LINE_B: 275978
  LINE_C: 273710
Held cases: 73815 (740 held runs)
Grand shippable total: 822257
```

Expected end of `stress`:

```text
--- 200 runs on 16 threads: 0 wrong, 0 with a crashed worker, 200 correct
--- log readers opened: 30000, closed: 30000
```

If a log cannot be read or contains a bad line, nothing is printed except one message on the error
stream, and the exit code is 1, for example:

```text
Could not tally shift log data\LINE_Z_shift99.log: java.lang.IllegalArgumentException: line 2: cases must be more than zero: LINE_Z,LINE_Z-S99-2,STANDARD,-5
```

## How to run the tests

In IntelliJ: Maven tool window, Lifecycle, `test`. From a terminal with Maven installed: `mvn test`.
Passing looks like `Tests run: 47, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`.

| Test class | What it proves |
|---|---|
| `ProductionTallyTest` (7) | Combining tallies sums each line, keeps lines found in only one, adds held cases, keeps one copy of a repeated note, never changes the original, refuses totals too large to add |
| `StandardRunTest` (1) | A standard run counts as shippable for its line |
| `QualityHoldRunTest` (1) | A held run counts as held, with the exact note for the morning shift |
| `ShiftLogReaderTest` (14) | A log becomes the exact hand-worked tally; an empty log gives an empty tally; the file is counted as opened and is closed, even after a refusal; every kind of bad line is refused with its exact message; 1 case is accepted, 0 and -5 are not |
| `NightlyTallyTest` (24) | The real sample night matches `data/EXPECTED.txt` on 16 threads, 20 times in a row; a bad or unreadable log fails naming that file and keeps the cause; totals across logs too large to add fail naming the log |

Coverage and mutation testing run with `mvn clean test org.pitest:pitest-maven:mutationCoverage`.
JaCoCo: 100% of instructions and branches in the `run` and `tally` packages
(`evidence/improvement/coverage/index.html`). PIT mutates only those two packages (5 classes) and
the tests killed every mutant (`evidence/improvement/mutation/index.html`). `BatchTally` (the entry
point) and `StressTester` (the course's stress harness) are checked by the stress runs, not unit
tests, so JaCoCo shows them at 0%.

Which test catches which defect if it comes back: shared tallies, the 16-thread sample-night test;
unclosed files, the two "closes the log" tests; hidden failures, the two "fails naming" tests;
unknown run types, `refusesAnUnknownRunType`.

## Files

| Path | What it is |
|---|---|
| `src/main/java/com/amalitech/cannery/BatchTally.java` | Entry point: chooses the mode, runs the night once and prints the report |
| `src/main/java/com/amalitech/cannery/StressTester.java` | The course's measuring tools: `stress` and `generate`, moved out of the starter's `BatchTally` with their checks unchanged; still run as `BatchTally stress` |
| `src/main/java/com/amalitech/cannery/run/` | What is counted: `ProductionRun` (sealed), `StandardRun`, `QualityHoldRun`, `ProductionTally` |
| `src/main/java/com/amalitech/cannery/tally/` | How a night is counted: `ShiftLogReader`, `NightlyTally`, `TallyFailedException` |
| `src/test/java/` | The JUnit 5 tests, in the same packages as the code they test |
| `data/` | 150 sample shift logs and `EXPECTED.txt` (grand total, held cases, held-run notes) |
| `evidence/` | Stress harness output before the fixes and after each one, plus the test, coverage and mutation results |
| `DIAGNOSIS.md` | Observations, ranked diagnosis, fixes with evidence, design notes, known limits |

## How to add rework runs

1. Create `ReworkRun` in `com.amalitech.cannery.run`, implementing `ProductionRun`, with its own
   fields and its own `toTally()` rule. The build fails until the rule exists.
2. Add `ReworkRun` to the `permits` list of `ProductionRun`.
3. Add a `case "REWORK"` to `ShiftLogReader.parseRun`. Until then, any REWORK line stops the run
   naming the file and line, so it can never be skipped silently.
4. Add a `ReworkRunTest`. No existing test needs to change.

## Design decisions and known limits

The reasons for each choice are in `DIAGNOSIS.md`, Part 3, Design notes D1 to D8. In short: nothing
is shared between threads; results are collected with `Future.get()`; files are read with
`Files.lines` inside try-with-resources; run kinds are a sealed interface of records that each carry
their own rule; failures are unchecked and caught once in `main`.

Known limits: the printed report is not checked by the compiler for new totals; the run type word is
checked when the program runs, not when it compiles; the stress and generate modes keep the
starter's names and literal numbers; there is no business limit on cases per run because the brief
gives none, only the largest `long`, past which the run stops with exit 1; timing on the test laptop
varies too much to claim a speed change either way (`evidence/timing/`), and the fixes add no locks,
so the job is not serialised.