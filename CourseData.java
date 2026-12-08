import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Loads the course catalog from a CSV file with the columns
 * {@code id,units,prerequisites,offered}.
 *
 * <ul>
 *   <li>{@code id}: letters, digits, '_' or '-' (for example CS182); unique in the file.</li>
 *   <li>{@code units}: a positive whole number.</li>
 *   <li>{@code prerequisites}: course IDs separated by ';', or empty for none.
 *       Every ID must appear somewhere in the file (earlier or later rows).</li>
 *   <li>{@code offered}: FALL, SPRING or BOTH (case-insensitive).</li>
 * </ul>
 *
 * Blank lines are ignored. Any other problem stops the load with an
 * {@link IllegalArgumentException} naming the line. The loader checks the
 * file's format only; prerequisite cycles are left for
 * {@link GraphAlgorithms#findCycle} to report.
 */
public final class CourseData {
    static final String HEADER = "id,units,prerequisites,offered";
    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9_-]+");

    private CourseData() { }

    public static List<Course> load(Path csvPath) throws IOException {
        List<String> lines = Files.readAllLines(csvPath, StandardCharsets.UTF_8);
        return parse(lines, csvPath.toString());
    }

    /** Parses CSV lines; {@code source} only names the input in error messages. */
    static List<Course> parse(List<String> lines, String source) {
        int headerIndex = firstNonBlank(lines);
        if (headerIndex < 0) {
            throw new IllegalArgumentException(source + ": file is empty (expected header '" + HEADER + "')");
        }
        String header = stripBom(lines.get(headerIndex)).trim();
        if (!header.equalsIgnoreCase(HEADER)) {
            throw error(source, headerIndex, "expected header '" + HEADER + "' but found '" + header + "'");
        }

        Map<String, Course> byId = new LinkedHashMap<>();
        Map<String, Integer> lineOfId = new LinkedHashMap<>();
        for (int i = headerIndex + 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            Course course = parseRow(line, source, i);
            if (byId.containsKey(course.id())) {
                throw error(source, i, "duplicate course id '" + course.id()
                        + "' (first defined on line " + (lineOfId.get(course.id()) + 1) + ")");
            }
            byId.put(course.id(), course);
            lineOfId.put(course.id(), i);
        }

        for (Course course : byId.values()) {
            for (String prerequisite : course.prerequisites()) {
                if (!byId.containsKey(prerequisite)) {
                    throw error(source, lineOfId.get(course.id()),
                            "course '" + course.id() + "' lists unknown prerequisite '" + prerequisite + "'");
                }
            }
        }
        return List.copyOf(byId.values());
    }

    private static Course parseRow(String line, String source, int index) {
        String[] fields = line.split(",", -1);
        if (fields.length != 4) {
            throw error(source, index, "expected 4 comma-separated fields but found " + fields.length);
        }

        String id = fields[0].trim();
        if (id.isEmpty()) {
            throw error(source, index, "missing course id");
        }
        if (!ID_PATTERN.matcher(id).matches()) {
            throw error(source, index, "invalid course id '" + id + "' (use letters, digits, '_' or '-')");
        }

        int units;
        String unitsText = fields[1].trim();
        try {
            units = Integer.parseInt(unitsText);
        } catch (NumberFormatException e) {
            throw error(source, index, "units for '" + id + "' must be a whole number, found '" + unitsText + "'");
        }
        if (units <= 0) {
            throw error(source, index, "units for '" + id + "' must be positive, found " + units);
        }

        List<String> prerequisites = parsePrerequisites(fields[2].trim(), id, source, index);
        Set<Term> offeredIn = parseOffered(fields[3].trim(), id, source, index);
        return new Course(id, units, prerequisites, offeredIn);
    }

    private static List<String> parsePrerequisites(String text, String id, String source, int index) {
        if (text.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String part : text.split(";", -1)) {
            String prerequisite = part.trim();
            if (prerequisite.isEmpty()) {
                throw error(source, index, "empty prerequisite in '" + text + "' for '" + id + "'");
            }
            if (!ID_PATTERN.matcher(prerequisite).matches()) {
                throw error(source, index, "invalid prerequisite id '" + prerequisite + "' for '" + id + "'");
            }
            if (!seen.add(prerequisite)) {
                throw error(source, index, "prerequisite '" + prerequisite + "' listed twice for '" + id + "'");
            }
            result.add(prerequisite);
        }
        return List.copyOf(result);
    }

    private static Set<Term> parseOffered(String text, String id, String source, int index) {
        switch (text.toUpperCase()) {
            case "FALL":
                return Collections.unmodifiableSet(EnumSet.of(Term.FALL));
            case "SPRING":
                return Collections.unmodifiableSet(EnumSet.of(Term.SPRING));
            case "BOTH":
                return Collections.unmodifiableSet(EnumSet.allOf(Term.class));
            default:
                throw error(source, index,
                        "offered for '" + id + "' must be FALL, SPRING or BOTH, found '" + text + "'");
        }
    }

    private static int firstNonBlank(List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            if (!stripBom(lines.get(i)).isBlank()) {
                return i;
            }
        }
        return -1;
    }

    private static String stripBom(String line) {
        return line.startsWith("﻿") ? line.substring(1) : line;
    }

    private static IllegalArgumentException error(String source, int index, String message) {
        return new IllegalArgumentException(source + " line " + (index + 1) + ": " + message);
    }
}
