# Diagnosis: Nsawam Cannery nightly tally

## Part 1: Observation check-in (before any code change)

**Expected answer** (`data/EXPECTED.txt`): grand shippable total 822,257; held cases 73,815;
740 held-run notes.

### What I ran

| Command | Result | Raw output |
|---|---|---|
| `stress` (200 runs, 16 threads), three times | 200, 200 and 200 runs wrong; 45, 29 and 48 runs with a crashed worker; log readers opened 30,000, closed 0 each time | `evidence/before/stress-1.txt` to `stress-3.txt` |
| `stress 50 1` (one thread) | 0 runs wrong, 0 crashed workers, 50 correct; log readers opened 7,500, closed 0 | `evidence/before/stress-1-thread.txt` |
| `run` | Different totals each time, `ConcurrentModificationException` stack traces from `addWarning`, totals printed anyway, exit code 0 | `evidence/before/run.txt` |

### Observations, sorted

**Only under load (several threads), and intermittent: the amount and the place change every run.**
With one thread none of these appear.

1. The grand shippable total is short in every 16-thread run, by a different amount each time
   (for example 786,515 and 571,926 against 822,257).
2. Held cases are sometimes exactly right (73,815) and sometimes short (73,763; 64,481).
3. Held-run notes are always too few, from 323 to 678 against 740, even in runs where the held
   cases are exactly right.
4. Some runs report a crashed worker thread: a `ConcurrentModificationException` thrown at line 62,
   inside the loop in `addWarning`.
5. In `run` mode the thread names reach `pool-1-thread-32` although the pool has 8 threads, so
   crashed workers are being replaced.
6. Some runs are far short of the grand total with no crash reported (run 9: 620,159). To explain in
   the full diagnosis.

**Deterministic: the same every run, with 1 thread or 16.**

7. Every log reader is opened and none is closed: 150 per run, 30,000 over 200 runs. The reader
   opened at line 40 is never closed in `processFile`.
8. When a file cannot be read, `processFile` prints a message and carries on (lines 55 to 57), so
   the totals are reported without that file.
9. `run` prints its totals and exits with code 0 even when workers crashed and the totals are
   wrong. Nothing tells the morning shift the numbers are not complete.
10. The run type is decided by comparing strings (lines 48 to 53). A type that is neither
    `STANDARD` nor `QUALITY_HOLD`, such as the rework runs that are coming, would be skipped
    without any error.

### Defects, ranked by risk to the cannery

Short notes only; the full report follows at the end of this document.

| Rank | Defect | Lines | Standard | Why it fails only sometimes (or every time) | Risk to the cannery |
|---|---|---|---|---|---|
| 1 | **Failures are hidden.** A read error is printed and skipped; a crashed worker's exception is lost because `execute` returns no result; the `awaitTermination` result is ignored; `run` exits 0 | 55–57, 71, 73, 80–84 | §6.1, §5.2, §6.2 | Every time another failure happens; nothing reports it | Wrong totals look normal, so the morning shift plans on them and nobody knows to recount. This is why the team no longer trusts the job |
| 2 | **Shared `warnings` list crashes a worker.** `addWarning` is a check-then-act race: it loops over the list to check for the note, then adds it. One thread looping while another adds throws `ConcurrentModificationException`; the rest of that file is never counted | 21, 60–66 | §5.3 | Needs two threads in `addWarning` at the same moment, so it depends on timing; never with one thread | A whole shift log can drop out of a line's total, which is the largest error seen |
| 3 | **Lost updates on line totals.** `getOrDefault` then `put` on a shared `HashMap` is a read-modify-write race: the two threads' steps interleave and one overwrites the other (thread interference) | 19, 49 | §5.3 | Needs two threads updating the same line inside those steps; only 3 lines shared by 16 threads, so it happens often under load and never with one thread | Line totals off by "a few cases", differently each morning |
| 4 | **Lost updates on held cases.** `heldCases = heldCases + value` is the same read-modify-write race | 20, 51 | §5.3 | As rank 3 | Under-counts stock on quality hold, so the plant may think less stock is held than really is |
| 5 | **Lost held-run notes.** Two threads adding to the same `ArrayList` at once overwrite each other's entries | 21, 65 | §5.3 | As rank 2 | The morning shift misses some held runs it should check |
| 6 | **Log readers are never closed.** Every file opened stays open | 40, 87–95 | none | Every run (150 per run, closed 0). The crash itself comes late and at no fixed point, because a leaked file is only released when the garbage collector happens to run | After enough nights the job stops with "too many open files" and no totals at all |
| 7 | **Run type decided by strings, unknown types ignored.** No branch for any other type | 48–53 | §12.2 | Every time, but harmless until a new type arrives | When rework runs start, their cases would vanish from the totals with no error |

**Most dangerous for the cannery: rank 1, hidden failures.** Every other defect makes the totals
wrong; this one makes sure nobody finds out. The morning shift plans the day on the line totals and
the held-stock count, and a short or partial night looks exactly like a correct one, with exit code 0.
That is why the team has gone back to counting by hand, and it is the one defect that would also
hide any new mistake, including rework runs being dropped.

## Part 2: Fixes and evidence

The fix applied to each defect ranked in Part 1, and the evidence that it holds.

| Rank | Fix (commit) | Proof |
|---|---|---|
| 1 Hidden failures | "Stop hiding failures: an unreadable log stops the run with its name". Each file's result is collected with `Future.get()`; any failure becomes a `TallyFailedException` naming the file and keeping the cause (§6.3); `main` prints it and exits 1. The print-and-skip catch is gone (§6.1, §5.2, §6.2) | `evidence/after-fix-3/unreadable-log-after.txt`: exit 1 naming the file. Before: `evidence/before/run.txt`, crashes then totals then exit 0 |
| 2 to 5 Shared state | "Stop threads sharing tallies: each file returns its own result" (D1). One change removes all four races, because nothing is shared any more | `evidence/after-fix-2/stress.txt`: 0 wrong, 0 crashed, from 200 wrong |
| 6 Unclosed readers | "Close every log reader with try-with-resources" (D3) | `evidence/after-fix-1/stress.txt`: 30,000 opened, 30,000 closed, from 0 closed |
| 7 Unknown run types | "Model run types as a sealed interface so rework cannot be missed" (D4) | `evidence/after-fix-4/rework-log.txt`: a REWORK line stops the run naming the file and line (wording at that commit; the improvement later gave every refusal the "line N: problem: text" form) |

### Revised assessment of rank 3

Observation 6 (a run 200,000 cases short with no crash) is rank 3. On a copy of the starter,
counting every exception inside the task showed the harness's crash count was accurate (116 of
116), and making only `totals` thread-safe made all 539 crash-free runs exact. A thread that the
operating system pauses between its read and its write overwrites everything other threads added to
that line in the meantime, so this defect alone could lose tens of thousands of cases in a night.
The pause is reasoning from the mechanism; the experiment proves only that `totals` is the cause.

### Evidence summary

All runs are the provided stress harness on the same 8-core laptop (JDK 25 compiling for Java 21).
Expected answer: 822,257 shippable, 73,815 held, 740 notes.

| Stage | Wrong runs (of 200, 16 threads) | Runs with a crashed worker | Readers opened / closed |
|---|---|---|---|
| Before, three runs | 200, 200, 200 | 45, 29, 48 | 30,000 / 0 |
| After closing readers | 200 | 31 | 30,000 / 30,000 |
| After no sharing | 0 | 0 | 30,000 / 30,000 |
| After visible failures | 0 | 0 | 30,000 / 30,000 |
| After sealed run types | 0 | 0 | 30,000 / 30,000 |
| After packages | 0 | 0 | 30,000 / 30,000 |
| After the improvement | 0 | 0 | 30,000 / 30,000 |
| After the hygiene fixes (harness split out) | 0 | 0 | 30,000 / 30,000 |

One thread, before and after: 0 wrong of 50 both times, which shows the wrong totals came from
sharing. Raw output for every row is in `evidence/`, one folder per stage.

From "After no sharing" on, the crashed-worker column reads 0 by construction: a worker's exception
no longer reaches the harness's crash counter, because it comes back through `Future.get()` and
stops the stress run with exit 1. The proof that no worker failed is that all 200 runs completed.

**Running time** (200 runs, 16 threads, three runs each, timed back to back on 4 Dec): before 7.5,
8.3 and 6.0 seconds; after 4.7, 14.1 and 15.1 seconds (`evidence/timing/before.txt` and
`after.txt`). Timing on this laptop varies too much to claim a speed change either way: the fastest
fixed run beat every starter run, and the slowest took about twice as long as the slowest starter
run. Runs timed on 3 Dec, but not saved, pointed to about 20 ms more per night (before 7.1, 5.2 and
6.0 seconds; after 10.3, 9.9 and 9.6), which fits two causes: crashed workers in the starter
abandoned the rest of their files, so it did less work, and the fixed code builds small immutable
objects per line (Design note D1). Either way, the fixes did not serialise the job: there are no
locks, and every file still runs on the pool.

## Part 3: Design notes

**D1. Stop sharing rather than protect sharing.** The course lists the ways to make shared data
safe in order: share nothing (stateless or immutable), then thread-local data, then concurrent
collections and atomics, and locks last. I took the first: each file is a task that reads its log
into its own immutable `ProductionTally`, and only the main thread adds the results together. The
alternative I considered was keeping the three shared variables and making them safe
(`ConcurrentHashMap.merge`, an `AtomicLong` and a concurrent set). It would also have worked, but the
next person to add a field could reintroduce a race; with nothing shared there is nothing to race
on (§5.3). Locking the whole job was rejected because it would serialise the work. The likely
cost is a little speed (Part 2, running time).

**D2. Collect results with Future.get(), not awaitTermination.** The `java.util.concurrent`
documentation lists the completion of a task followed by `Future.get()` returning as a point after
which everything the task did is visible to the caller; `awaitTermination` is not on that list.
`get()` is also how a task's exception reaches the caller, wrapped in `ExecutionException`, which is
what lets `NightlyTally` name the failed file. The pool lives in try-with-resources, so it is always
shut down and waited for (§5.1).

**D3. Read with Files.lines, but keep the counter.** The course's file chapter recommends
`Files.lines` over `BufferedReader.readLine`, and the stream must be closed, so it sits in
try-with-resources. The starter counted opened and closed readers for the stress harness; that
counter is the leak evidence, so I kept it (Chesterton's Fence) by attaching it to the stream's
close hook instead of removing it.

**D4. Run kinds are a sealed interface of records, and each kind owns its rule.**
`ProductionRun` permits `StandardRun` and `QualityHoldRun`, and declares `toTally()`, which each
record implements with its own rule. The counting rule lives with the variant, not in an engine full
of ifs (§12.2). `ProductionTally` holds counts only and has no run-type logic.

How rework slots in, and what catches each missed step:

1. Add `ReworkRun` with its own fields and its own `toTally()` rule. If the rule is missing, the
   build fails: "ReworkRun is not abstract and does not override abstract method toTally() in
   ProductionRun" (`evidence/after-fix-4/rework-compile-errors.txt`).
2. Add it to the `permits` list. A class that implements a sealed interface without being permitted
   does not compile.
3. Add `case "REWORK"` to `ShiftLogReader.parseRun`. Until then, the first REWORK line stops the run
   naming the file and the line, instead of being skipped.
4. Add a `ReworkRunTest`. No existing test file changes.

**D5. Why the run type word is not an enum.** The two kinds carry different data (a held run needs
its run id for the note), which records hold and enum constants do not. The compile-time guarantee
that matters, that every kind has a counting rule, comes from the sealed interface. The type word
comes from a text file, so it needs a runtime check either way, and the message here names the line.
The trade-off I accepted: with an enum and a switch without a default, the compiler would also flag
the parser; instead a missing parser case fails loudly on the first REWORK line.

**D6. Failures are unchecked and caught once, at the edge.** `TallyFailedException` extends
`RuntimeException`, so the compiler does not force callers to catch it. Nothing can recover in the
middle of a night run: it should stop. `main` is the one place that catches it, prints a message
naming the file and the reason, and exits 1, so a scheduler sees the failure.

**D7. Packages by layer, public only where needed.** `com.amalitech.cannery` holds the entry point
(`BatchTally`) and the course's stress harness (`StressTester`), `.run` holds what is counted (the
sealed interface must have its records in the same package), and `.tally` holds how a night is
counted (§3, §11.1). Only what another package uses is public; `ShiftLogReader.read` and the
exception's constructor stay package-private. `stress` and `generate` moved from the starter's
`BatchTally` into `StressTester` so the entry point only runs the job; their checks are unchanged
(expected answer, crashed-worker count, readers opened and closed), and the command is still
`BatchTally stress`.

**D8. The one improvement: the night job validates its input instead of counting bad lines.** Every
line is checked before it is counted: four columns, a production line and run id that are not blank,
and a case count that is a whole number above zero. A bad line stops the run naming the file and the
line number, for example "line 2: cases must be more than zero"
(`evidence/improvement/bad-line.txt`). Before, a negative count quietly subtracted cases and a
broken line crashed a worker with no line number. This matters because the brief's worry is that
changes "quietly broke the counting"; the night shift is now told exactly which line to fix. Totals
are also checked as they are added: two valid lines of 9,000,000,000,000,000,000 cases used to wrap
past the largest `long` and print a negative total with exit 0
(`evidence/improvement/too-large-before.txt`). `Math.addExact` now refuses the sum, and the run
stops naming the log (`evidence/improvement/too-large-after.txt`). The 47 JUnit tests are the proof:
they check each refusal message exactly, the boundaries (0 refused, 1 accepted; 3 and 5 columns
refused, 4 accepted), that a file is counted as opened and is still closed after a refusal, that the
real sample night is exact on 16 threads 20 times in a row, and that totals too large to add are
refused (`evidence/improvement/mvn-test.txt`). Planted bugs (allowing zero cases, dropping held
cases, not closing the file) each turned tests red. JaCoCo shows every instruction and branch of the
`run` and `tally` packages covered (`evidence/improvement/coverage/index.html`); the coverage report
first showed one missed branch, a blank run id, which `refusesABlankRunId` now tests. PIT made 25
mutants of those packages with its default mutators and the tests killed all 25
(`evidence/improvement/mutation/index.html`). `BatchTally` and `StressTester` show 0%: they are the
entry point and the course's stress harness, checked by the stress runs rather than unit tests.

### Known limits

- The printed report is not checked by the compiler: a new total added to `ProductionTally` would
  not appear in the report until someone adds the line.
- The parser's switch on the type word has a default branch, because a word from a file can only be
  checked when the program runs; it throws rather than skipping.
- `StressTester`, the course's measuring tool, keeps the starter's short names and literal numbers
  (seed, case range, share of held runs, bad runs shown). I changed it only where a fix or the
  100-column rule required it.
- `NightlyTallyTest` reads the real `data/` folder and `EXPECTED.txt` on purpose: the brief's
  sample night is the case that must be exact, and `generate` recreates the same files (fixed seed).
- `InterruptedException` is passed up to `main` rather than caught: nothing in this program
  interrupts the main thread, so a handler would change no behaviour.
- A failure prints one line naming the file and the cause rather than a stack trace, because the
  morning shift reads it; the cause's type and message are kept in that line.
- There is no business limit on cases per run: the brief gives none, and inventing one could refuse
  real data. The only limit is the largest `long`; a count or total beyond it stops the run with
  exit 1.
- IntelliJ's suggestions to replace `System.out.println` with logpoints were ignored: logpoints are a
  debugger feature, and these lines are the report the morning shift reads.