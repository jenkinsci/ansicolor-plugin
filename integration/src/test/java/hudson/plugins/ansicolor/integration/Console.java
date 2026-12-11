package hudson.plugins.ansicolor.integration;

import com.microsoft.playwright.Page;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** What a browser shows in the console of a build. */
class Console {
    static final String SELECTOR = "pre.console-output, pre";
    private static final Pattern TIMESTAMP = Pattern.compile("^\\d{2}:\\d{2}:\\d{2}\\s?");
    private static final Pattern LINE_NUMBER = Pattern.compile("^\\d+\\s");

    private final Page page;

    Console(Page page) {
        this.page = page;
    }

    List<String> lines() {
        return Arrays.stream(page.innerText(SELECTOR).split("\n", -1)).map(String::stripTrailing).toList();
    }

    /** The lines without a timestamp or a line number in front. */
    List<String> plainLines() {
        return lines().stream().map(line -> LINE_NUMBER.matcher(TIMESTAMP.matcher(line).replaceFirst("")).replaceFirst("").strip()).toList();
    }

    static boolean hasTimestamp(String line) {
        return TIMESTAMP.matcher(line).find();
    }

    /** The computed colors of the elements that directly hold the text. */
    List<String> colorsOf(String token) {
        Object result = page.evaluate("t => [...document.querySelectorAll('pre *')].filter(e => [...e.childNodes].some(n => n.nodeType === 3 && n.textContent.includes(t))).map(e => getComputedStyle(e).color)", token);
        return ((List<?>) result).stream().map(String::valueOf).toList();
    }

    String html() {
        return String.valueOf(page.evaluate("document.querySelector('pre').innerHTML"));
    }
}
