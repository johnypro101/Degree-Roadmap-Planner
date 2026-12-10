# Course dataset (`courses.csv`)

**The dataset is synthetic.** Every course ID, unit value, prerequisite and offering in
`courses.csv` was made up for this project. It does **not** reflect official CSUN course
offerings, catalog numbers or degree requirements, and it is not a degree audit.

## Format

```
id,units,prerequisites,offered
CS182,4,CS101;CS120,BOTH
```

| Column | Rule |
|---|---|
| `id` | Letters, digits, `_` or `-` (e.g. `CS182`). Must be unique. |
| `units` | Positive whole number. |
| `prerequisites` | Course IDs separated by `;`, or empty. Every ID must exist in the file. |
| `offered` | `FALL`, `SPRING` or `BOTH` (case-insensitive). |

`CourseData.load(Path)` rejects, with an `IllegalArgumentException` naming the line:
a missing or wrong header, rows without exactly 4 fields, missing or invalid IDs, duplicate
IDs, non-numeric / zero / negative units, unknown offerings, empty or repeated prerequisite
entries, and prerequisites that are not in the file. Blank lines, surrounding spaces, a UTF-8
BOM and forward references are accepted. The loader checks format only: a prerequisite cycle
loads normally and is reported by `GraphAlgorithms.findCycle`.

## Catalog design

21 courses (66 units), all 3 or 4 units:

- **Introductory (no prerequisites):** `CS100`, `MATH150`
- **Multiple prerequisites:** `CS182`, `CS256`, `CS322`, `CS382`, `CS420`, `CS490`
- **Branching:** `CS182` and `CS282` each unlock 3 courses
- **Offerings:** Fall only `CS200 CS222 CS310 CS380 CS410 CS490`;
  Spring only `MATH250 CS322 CS382 CS440 CS491`; the rest both terms
- **Longest prerequisite chain (7):** `CS100 → CS101 → CS182 → CS282 → CS382 → CS490 → CS491`
  (also `MATH150 → CS120 → CS182 → …`), so no plan can finish in fewer than 7 terms.

The main catalog is acyclic.

## Static baseline roadmap

A hand-made, fixed sample plan starting in Fall (18-unit cap), used to compare against the
planner's output and against an off-track student. `CourseDataTest` checks that it is valid
(every course once, prerequisites in earlier terms, offerings respected, cap respected).

| Term | Courses | Units |
|---|---|---|
| 1 Fall | CS100, MATH150 | 7 |
| 2 Spring | CS101, MATH151, CS120 | 10 |
| 3 Fall | CS182, CS200 | 7 |
| 4 Spring | CS256, CS282, MATH250 | 9 |
| 5 Fall | CS222, CS310, CS333, CS380 | 12 |
| 6 Spring | CS322, CS382 | 6 |
| 7 Fall | CS410, CS420, CS490 | 9 |
| 8 Spring | CS440, CS491 | 6 |

8 terms, one more than the 7-term lower bound. A static plan like this cannot adapt: a student
who fails `CS182` in term 3 delays its whole chain (and the Fall-only/Spring-only courses after
it), which is the "off-track" case the planner should recompute.

## Tests

```
javac *.java
java CourseDataTest
```
