package com.example.knowledge_assistant.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Turns tab-separated tables in plain text into self-contained lines.
 *
 * A text file loses the table grid, so a row like "Debit card" under
 * "Up to 10 business days" only means something because of its position.
 * Once the text is cut into chunks or read by a small model, that position
 * is easy to lose. This class writes the link out in words, for example:
 * "Refund Method: Debit card; Refund Timeline: Up to 10 business days".
 *
 * Text that is not a recognised table is left unchanged, except that tabs
 * inside unknown tables become " | " so cells stay separated.
 */
public final class TableNormalizer {

    private static final Set<String> SMALL_WORDS = Set.of(
            "a", "an", "and", "at", "by", "for", "from", "in", "of", "on", "or", "the", "to", "with");

    private TableNormalizer() {}

    public static String normalize(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        List<String> out = new ArrayList<>();

        int i = 0;
        while (i < lines.length) {
            if (lines[i].indexOf('\t') < 0) {
                out.add(lines[i]);
                i++;
                continue;
            }
            int end = regionEnd(lines, i);
            out.addAll(rewriteRegion(lines, i, end, headingBefore(lines, i)));
            i = end;
        }
        return String.join("\n", out);
    }

    // A table region starts at a line with a tab. It continues over more tab lines
    // and over plain lines (extra cells) until a blank line or a heading.
    private static int regionEnd(String[] lines, int start) {
        int j = start + 1;
        while (j < lines.length) {
            String line = lines[j];
            if (line.isBlank()) {
                break;
            }
            if (line.indexOf('\t') < 0 && isHeading(lines, j)) {
                break;
            }
            j++;
        }
        return j;
    }

    private static List<String> rewriteRegion(String[] lines, int start, int end, String label) {
        List<String[]> tabRows = new ArrayList<>();
        int maxCells = 0;
        for (int i = start; i < end; i++) {
            if (lines[i].indexOf('\t') >= 0) {
                String[] cells = splitCells(lines[i]);
                tabRows.add(cells);
                maxCells = Math.max(maxCells, cells.length);
            }
        }

        // Three or more columns: too ambiguous to rewrite safely
        if (maxCells > 2) {
            return fallback(lines, start, end);
        }

        boolean allKeyOnly = tabRows.stream().allMatch(c -> c[1].isEmpty());
        if (allKeyOnly) {
            return keyWithItems(lines, start, end, label);
        }

        boolean headed = tabRows.size() >= 2
                && looksLikeHeader(tabRows.get(0))
                && tabRows.stream().skip(1).noneMatch(c -> c[1].isEmpty());
        if (headed) {
            return headedRows(lines, start, end, tabRows.get(0));
        }
        return fallback(lines, start, end);
    }

    // Shape: "Refund Timeline <tab> Refund Method", then "value <tab> value" rows,
    // where extra plain lines belong to the key of the row above them.
    private static List<String> headedRows(String[] lines, int start, int end, String[] header) {
        List<String> out = new ArrayList<>();
        String currentKey = null;
        boolean headerSkipped = false;
        for (int i = start; i < end; i++) {
            String line = lines[i];
            if (line.indexOf('\t') >= 0) {
                String[] cells = splitCells(line);
                if (!headerSkipped) {
                    headerSkipped = true;
                    continue;
                }
                currentKey = cells[0];
                out.add(header[1] + ": " + cells[1] + "; " + header[0] + ": " + currentKey);
            } else if (currentKey != null) {
                out.add(header[1] + ": " + line.trim() + "; " + header[0] + ": " + currentKey);
            }
        }
        return out;
    }

    // Shape: "7 days <tab>" followed by plain lines that all belong to "7 days".
    private static List<String> keyWithItems(String[] lines, int start, int end, String label) {
        List<String> out = new ArrayList<>();
        String currentKey = null;
        boolean currentHasItems = false;
        for (int i = start; i < end; i++) {
            String line = lines[i];
            if (line.indexOf('\t') >= 0) {
                if (currentKey != null && !currentHasItems) {
                    out.add(currentKey);
                }
                currentKey = splitCells(line)[0];
                currentHasItems = false;
            } else if (currentKey != null && !line.isBlank()) {
                String prefix = label.isEmpty() ? currentKey : label + " (" + currentKey + ")";
                out.add(prefix + ": " + line.trim());
                currentHasItems = true;
            }
        }
        if (currentKey != null && !currentHasItems) {
            out.add(currentKey);
        }
        return out;
    }

    private static List<String> fallback(String[] lines, int start, int end) {
        List<String> out = new ArrayList<>();
        for (int i = start; i < end; i++) {
            String line = lines[i];
            if (line.indexOf('\t') >= 0) {
                line = String.join(" | ", splitCells(line)).replaceAll("( \\| )+$", "");
            }
            out.add(line);
        }
        return out;
    }

    private static String[] splitCells(String line) {
        String[] raw = line.split("\t", -1);
        List<String> cells = new ArrayList<>();
        for (String cell : raw) {
            cells.add(cell.trim());
        }
        // Always return at least two cells so callers can read cells[1]
        while (cells.size() < 2) {
            cells.add("");
        }
        return cells.toArray(new String[0]);
    }

    private static boolean looksLikeHeader(String[] cells) {
        if (cells.length != 2 || cells[0].isEmpty() || cells[1].isEmpty()) {
            return false;
        }
        for (String cell : cells) {
            if (cell.split("\\s+").length > 4 || cell.matches(".*\\d.*")) {
                return false;
            }
        }
        return true;
    }

    // Nearest heading above the table (looks back over at most three non-blank lines)
    private static String headingBefore(String[] lines, int regionStart) {
        int seen = 0;
        for (int i = regionStart - 1; i >= 0 && seen < 3; i--) {
            if (lines[i].isBlank()) {
                continue;
            }
            seen++;
            if (isHeading(lines, i)) {
                return lines[i].trim();
            }
        }
        return "";
    }

    // A heading is a short Title Case line with no end punctuation that is followed by a
    // real sentence. The sentence rule keeps list items like "EBT Card" from counting.
    private static boolean isHeading(String[] lines, int index) {
        String line = lines[index].trim();
        if (line.isEmpty() || line.indexOf('\t') >= 0 || line.length() > 60) {
            return false;
        }
        char last = line.charAt(line.length() - 1);
        if (".,:;".indexOf(last) >= 0) {
            return false;
        }
        String[] words = line.split("\\s+");
        if (words.length > 8) {
            return false;
        }
        for (String word : words) {
            char first = word.charAt(0);
            boolean titleCase = Character.isUpperCase(first) || Character.isDigit(first);
            if (!titleCase && !SMALL_WORDS.contains(word.toLowerCase())) {
                return false;
            }
        }
        for (int j = index + 1; j < lines.length; j++) {
            String next = lines[j].trim();
            if (next.isEmpty()) {
                continue;
            }
            char end = next.charAt(next.length() - 1);
            return end == '.' || end == ':' || next.split("\\s+").length >= 8;
        }
        return false;
    }
}