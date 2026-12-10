import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Self-tests for CourseData.load and courses.csv. Run with:
 *   javac *.java && java CourseDataTest
 * Exits with status 1 if any check fails.
 */
public final class CourseDataTest {
    private static int passed;
    private static int failed;

    private CourseDataTest() { }

    /** Hand-made static roadmap for courses.csv (Fall start, alternating terms), used as the baseline. */
    static final List<List<String>> STATIC_ROADMAP = List.of(
            List.of("CS100", "MATH150"),
            List.of("CS101", "MATH151", "CS120"),
            List.of("CS182", "CS200"),
            List.of("CS256", "CS282", "MATH250"),
            List.of("CS222", "CS310", "CS333", "CS380"),
            List.of("CS322", "CS382"),
            List.of("CS410", "CS420", "CS490"),
            List.of("CS440", "CS491")
    );

    public static void main(String[] args) throws IOException {
        Path dir = Files.createTempDirectory("coursedata-test");
        try {
            validFiles(dir);
            invalidFiles(dir);
            realCatalog();
        } finally {
            try (var files = Files.list(dir)) {
                for (Path p : (Iterable<Path>) files::iterator) {
                    Files.deleteIfExists(p);
                }
            }
            Files.deleteIfExists(dir);
        }
        System.out.println();
        System.out.printf("PASS %d, FAIL %d%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void validFiles(Path dir) throws IOException {
        List<Course> courses = CourseData.load(write(dir, "basic",
                "id,units,prerequisites,offered",
                "A,3,,BOTH",
                "B,4,A,FALL",
                "C,3,A;B,SPRING"));
        check("loads three courses in file order",
                courses.size() == 3 && courses.get(0).id().equals("A") && courses.get(2).id().equals("C"));
        check("parses units", courses.get(1).units() == 4);
        check("empty prerequisites become an empty list", courses.get(0).prerequisites().isEmpty());
        check("splits prerequisites on ';'", courses.get(2).prerequisites().equals(List.of("A", "B")));
        check("BOTH means Fall and Spring", courses.get(0).offeredIn().equals(Set.of(Term.FALL, Term.SPRING)));
        check("FALL means Fall only", courses.get(1).offeredIn().equals(Set.of(Term.FALL)));
        check("SPRING means Spring only", courses.get(2).offeredIn().equals(Set.of(Term.SPRING)));

        List<Course> loose = CourseData.load(write(dir, "loose",
                "﻿ID,Units,Prerequisites,Offered",
                "",
                "  B , 3 , A ; C , both ",
                "A,3,,fall",
                "C,3,,Spring",
                ""));
        check("tolerates BOM, spaces, blank lines, lower case and forward references",
                loose.size() == 3 && loose.get(0).prerequisites().equals(List.of("A", "C"))
                        && loose.get(1).offeredIn().equals(Set.of(Term.FALL)));

        List<Course> headerOnly = CourseData.load(write(dir, "header-only", "id,units,prerequisites,offered"));
        check("header with no rows gives an empty catalog", headerOnly.isEmpty());

        List<Course> selfLoop = CourseData.load(write(dir, "self-loop",
                "id,units,prerequisites,offered", "A,3,A,BOTH"));
        check("cycles are loaded (left for findCycle to report)",
                selfLoop.size() == 1 && selfLoop.get(0).prerequisites().equals(List.of("A")));

        boolean immutable;
        try {
            courses.get(0).offeredIn().add(Term.FALL);
            immutable = false;
        } catch (UnsupportedOperationException e) {
            immutable = true;
        }
        check("returned data cannot be modified", immutable);
    }

    private static void invalidFiles(Path dir) throws IOException {
        String header = "id,units,prerequisites,offered";
        rejects(dir, "empty file", "empty");
        rejects(dir, "blank file", "empty", "", "   ");
        rejects(dir, "wrong header", "expected header", "id,units,prereqs,offered", "A,3,,BOTH");
        rejects(dir, "missing header", "expected header", "A,3,,BOTH");
        rejects(dir, "too few fields", "4 comma-separated", header, "A,3,BOTH");
        rejects(dir, "too many fields", "4 comma-separated", header, "A,3,,BOTH,extra");
        rejects(dir, "missing id", "missing course id", header, ",3,,BOTH");
        rejects(dir, "id with a space", "invalid course id", header, "CS 100,3,,BOTH");
        rejects(dir, "duplicate id", "duplicate", header, "A,3,,BOTH", "A,4,,FALL");
        rejects(dir, "non-numeric units", "whole number", header, "A,three,,BOTH");
        rejects(dir, "fractional units", "whole number", header, "A,3.5,,BOTH");
        rejects(dir, "missing units", "whole number", header, "A,,,BOTH");
        rejects(dir, "zero units", "positive", header, "A,0,,BOTH");
        rejects(dir, "negative units", "positive", header, "A,-3,,BOTH");
        rejects(dir, "unknown offering", "FALL, SPRING or BOTH", header, "A,3,,SUMMER");
        rejects(dir, "missing offering", "FALL, SPRING or BOTH", header, "A,3,,");
        rejects(dir, "unknown prerequisite", "unknown prerequisite 'Z'", header, "A,3,,BOTH", "B,3,Z,BOTH");
        rejects(dir, "empty prerequisite between ';'", "empty prerequisite", header, "A,3,,BOTH", "B,3,A;;A,BOTH");
        rejects(dir, "trailing ';'", "empty prerequisite", header, "A,3,,BOTH", "B,3,A;,BOTH");
        rejects(dir, "repeated prerequisite", "listed twice", header, "A,3,,BOTH", "B,3,A;A,BOTH");

        try {
            CourseData.load(dir.resolve("does-not-exist.csv"));
            check("missing file throws IOException", false);
        } catch (IOException e) {
            check("missing file throws IOException", true);
        }
    }

    private static void realCatalog() throws IOException {
        Path csv = Path.of(Main.DEFAULT_DATA_FILE);
        if (!Files.exists(csv)) {
            check("courses.csv exists in the working directory", false);
            return;
        }
        List<Course> catalog = CourseData.load(csv);
        check("courses.csv has 15-25 courses", catalog.size() >= 15 && catalog.size() <= 25);

        long typicalUnits = catalog.stream().filter(c -> c.units() == 3 || c.units() == 4).count();
        check("courses.csv is mostly 3-4 unit courses", typicalUnits * 2 > catalog.size());
        check("courses.csv has introductory courses", catalog.stream().anyMatch(c -> c.prerequisites().isEmpty()));
        check("courses.csv has courses with several prerequisites",
                catalog.stream().anyMatch(c -> c.prerequisites().size() >= 2));
        check("courses.csv has Fall-only, Spring-only and both-term courses",
                catalog.stream().anyMatch(c -> c.offeredIn().equals(Set.of(Term.FALL)))
                        && catalog.stream().anyMatch(c -> c.offeredIn().equals(Set.of(Term.SPRING)))
                        && catalog.stream().anyMatch(c -> c.offeredIn().size() == 2));

        Map<String, Integer> dependents = new HashMap<>();
        for (Course c : catalog) {
            for (String p : c.prerequisites()) {
                dependents.merge(p, 1, Integer::sum);
            }
        }
        check("courses.csv has branching (a course that unlocks 2+ courses)",
                dependents.values().stream().anyMatch(n -> n >= 2));

        check("courses.csv is acyclic", isAcyclic(catalog));

        List<String> problems = checkStaticRoadmap(catalog, STATIC_ROADMAP, Main.DEFAULT_MAX_UNITS);
        check("static baseline roadmap is valid" + (problems.isEmpty() ? "" : " -> " + problems), problems.isEmpty());
    }

    /** Kahn's algorithm, written here so the test does not depend on GraphAlgorithms. */
    private static boolean isAcyclic(List<Course> catalog) {
        Map<String, Integer> indegree = new HashMap<>();
        Map<String, List<String>> next = new HashMap<>();
        for (Course c : catalog) {
            indegree.put(c.id(), c.prerequisites().size());
            for (String p : c.prerequisites()) {
                next.computeIfAbsent(p, k -> new ArrayList<>()).add(c.id());
            }
        }
        List<String> ready = new ArrayList<>();
        indegree.forEach((id, d) -> { if (d == 0) ready.add(id); });
        int seen = 0;
        while (!ready.isEmpty()) {
            String id = ready.remove(ready.size() - 1);
            seen++;
            for (String n : next.getOrDefault(id, List.of())) {
                if (indegree.merge(n, -1, Integer::sum) == 0) {
                    ready.add(n);
                }
            }
        }
        return seen == catalog.size();
    }

    /** Checks a hand-made roadmap: every course once, prerequisites in earlier terms, offerings and unit cap. */
    static List<String> checkStaticRoadmap(List<Course> catalog, List<List<String>> terms, int maxUnits) {
        Map<String, Course> byId = new HashMap<>();
        catalog.forEach(c -> byId.put(c.id(), c));
        Map<String, Integer> termOf = new HashMap<>();
        List<String> problems = new ArrayList<>();
        for (int t = 0; t < terms.size(); t++) {
            for (String id : terms.get(t)) {
                if (!byId.containsKey(id)) {
                    problems.add("unknown course " + id);
                } else if (termOf.putIfAbsent(id, t) != null) {
                    problems.add(id + " scheduled twice");
                }
            }
        }
        Set<String> missing = new HashSet<>(byId.keySet());
        missing.removeAll(termOf.keySet());
        if (!missing.isEmpty()) {
            problems.add("missing " + missing);
        }
        for (int t = 0; t < terms.size(); t++) {
            Term term = t % 2 == 0 ? Term.FALL : Term.SPRING;
            int units = 0;
            for (String id : terms.get(t)) {
                Course c = byId.get(id);
                if (c == null) {
                    continue;
                }
                units += c.units();
                if (!c.offeredIn().contains(term)) {
                    problems.add(id + " not offered in " + term);
                }
                for (String p : c.prerequisites()) {
                    Integer pt = termOf.get(p);
                    if (pt == null || pt >= t) {
                        problems.add(id + " scheduled before prerequisite " + p);
                    }
                }
            }
            if (units > maxUnits) {
                problems.add("term " + (t + 1) + " has " + units + " units");
            }
        }
        return problems;
    }

    private static void rejects(Path dir, String name, String expectedMessage, String... lines) throws IOException {
        Path file = write(dir, name.replaceAll("[^A-Za-z0-9]+", "-"), lines);
        try {
            List<Course> result = CourseData.load(file);
            check("rejects " + name + " (returned " + result.size() + " courses)", false);
        } catch (IllegalArgumentException e) {
            boolean ok = e.getMessage().contains(expectedMessage);
            check("rejects " + name + (ok ? "" : " -> message was: " + e.getMessage()), ok);
        }
    }

    private static Path write(Path dir, String name, String... lines) throws IOException {
        Path file = dir.resolve(name + ".csv");
        Files.write(file, List.of(lines), StandardCharsets.UTF_8);
        return file;
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("PASS  " + name);
        } else {
            failed++;
            System.out.println("FAIL  " + name);
        }
    }
}
