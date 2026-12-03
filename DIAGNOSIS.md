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
