package hudson.plugins.ansicolor.integration;

import java.util.List;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** An assertion about the console. It throws an AssertionError with a message when it fails. */
@FunctionalInterface
interface Check {
    Pattern RAW_ESCAPE = Pattern.compile("\\[\\d+(;\\d+)*m");

    void run(Console console);

    static void require(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }

    /** Every place that shows the token has the color. */
    static Check colored(String token, String color) {
        return console -> {
            List<String> colors = console.colorsOf(token);
            require(!colors.isEmpty(), "'" + token + "' was not found in the console.");
            var wrong = new TreeSet<>(colors.stream().filter(c -> !c.equals(color)).toList());
            require(wrong.isEmpty(), "'" + token + "' should be " + color + " but is " + wrong + " in " + colors.size() + " places.");
        };
    }

    static Check noRawEscapes() {
        return console -> {
            List<String> found = console.lines().stream().filter(line -> RAW_ESCAPE.matcher(line).find()).limit(3).toList();
            require(found.isEmpty(), "Raw escape sequences are shown: " + found);
        };
    }

    /** No line is empty before the Finished line. */
    static Check noEmptyLines() {
        return console -> {
            List<String> lines = console.plainLines();
            int end = lines.size();
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).startsWith("Finished:")) {
                    end = i;
                    break;
                }
            }
            List<Integer> empty = new java.util.ArrayList<>();
            for (int i = 0; i < end; i++) {
                if (lines.get(i).isEmpty()) {
                    empty.add(i + 1);
                }
            }
            require(empty.isEmpty(), "Empty lines at " + empty + ".");
        };
    }

    static Check hasTimestamps() {
        return console -> require(console.lines().stream().anyMatch(Console::hasTimestamp), "No timestamps are shown.");
    }

    /** The text is on the same line as its timestamp. */
    static Check timestampOnTextLine(String text) {
        return console -> {
            List<String> matching = console.lines().stream().filter(line -> line.contains(text)).toList();
            require(!matching.isEmpty(), "'" + text + "' was not found.");
            require(matching.stream().allMatch(Console::hasTimestamp), "The text is not on the line of its timestamp: " + matching.stream().limit(3).toList());
        };
    }

    /** No line has the token twice, which would mean that two lines ran together. */
    static Check oneMarkerPerLine(String token) {
        return console -> {
            List<String> merged = console.lines().stream().filter(line -> line.split(Pattern.quote(token), -1).length - 1 > 1).limit(3).toList();
            require(merged.isEmpty(), "Lines run together: " + merged);
        };
    }
}
