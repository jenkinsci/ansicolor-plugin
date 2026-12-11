package hudson.plugins.ansicolor.action;

import hudson.Functions;
import hudson.console.ConsoleNote;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.URL;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShortlogActionCreatorTest {
    private ShortlogActionCreator shortlogActionCreator;

    @Mock(strictness = Mock.Strictness.LENIENT)
    private LineIdentifier lineIdentifier;

    @BeforeEach
    void setUp() throws Exception {
        shortlogActionCreator = new ShortlogActionCreator(lineIdentifier, "\n");
    }

    @Test
    void canCreateActionForShortlog() {
        final String shortlogLine = "\u001B[3B\u001B[2A\u001B[2K \u001B[92m\u001B[1mlightgreen bold \u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold " +
            "\u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold \u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold " +
            "\u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold \u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold " +
            "\u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold \u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold " +
            "\u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold \u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold " +
            "\u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold\n";
        canCreateActionForShortlog(shortlogActionCreator, shortlogLine, "testlog.log", true);
    }

    @Test
    void canCreateActionForShortlogBreakLines() {
        canCreateActionForShortlog(shortlogActionCreator, "[Pipeline] echo\n", "testlog.log", false);
    }

    @Test
    void canCreateActionForShortlogForWindows() {
        final String shortlogLine = "\u001B[3B\u001B[2A\u001B[2K \u001B[92m\u001B[1mlightgreen bold \u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold " +
            "\u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold \u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold " +
            "\u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold \u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold " +
            "\u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold \u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold " +
            "\u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold \u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mlightgreen bold " +
            "\u001B[92m\u001B[22mlightgreen normal\u001B[0m \u001B[92m\u001B[1mligh";
        final String eol = "\r\n";
        canCreateActionForShortlog(new ShortlogActionCreator(lineIdentifier, eol), shortlogLine + eol, "testlog-crlf.log", true);
    }

    @Test
    void canCreateActionForShortlogForWindowsBreakLines() {
        final String eol = "\r\n";
        canCreateActionForShortlog(new ShortlogActionCreator(lineIdentifier, eol), "[Pipeline] echo" + eol, "testlog-crlf.log", false);
    }

    private void canCreateActionForShortlog(ShortlogActionCreator shortlogActionCreator, String shortlogLine, String logFile, boolean keepLinesWhole) {
        final String lineHash = "mock-line-hash";
        final ColorizedAction colorizedAction = new ColorizedAction("xterm", ColorizedAction.Command.START);
        final String serializedNote = "<mock-serialized-note-start>";
        when(lineIdentifier.hash(eq(shortlogLine), eq(1L))).thenReturn(lineHash);

        final URL inputFile = getClass().getResource(String.join("/", "", getClass().getName().replace('.', '/'), logFile));
        assumeTrue(inputFile != null);
        final File file = new File(inputFile.getFile());
        final HashMap<String, ColorizedAction> startActions = new HashMap<>();
        startActions.put(ConsoleNote.PREAMBLE_STR + "<mock-serialized-note-start0>", new ColorizedAction("css", ColorizedAction.Command.START));
        startActions.put(ConsoleNote.PREAMBLE_STR + "<mock-serialized-note-stop0>", new ColorizedAction("css", ColorizedAction.Command.STOP));
        startActions.put(ConsoleNote.PREAMBLE_STR + serializedNote, colorizedAction);
        startActions.put(ConsoleNote.PREAMBLE_STR + "<mock-serialized-note-stop>", new ColorizedAction("xterm", ColorizedAction.Command.STOP));
        startActions.put(ConsoleNote.PREAMBLE_STR + "<mock-serialized-note-start1>", new ColorizedAction("gnome-terminal", ColorizedAction.Command.START));
        final ColorizedAction shortlogAction = shortlogActionCreator.createActionForShortlog(file, startActions, 3, keepLinesWhole, 0);
        assertEquals(colorizedAction.getColorMapName(), shortlogAction.getColorMapName());
        assertEquals(colorizedAction.getCommand(), shortlogAction.getCommand());
        assertNotEquals(colorizedAction.getId(), shortlogAction.getId());
        // TODO needs triage
        if (!Functions.isWindows()) {
            assertEquals(lineHash, shortlogAction.getId());
        }
    }

    @Test
    void wontCreateActionForLogFileShorterThanShortlogLimit() {
        final boolean[] keepLinesWholeOptions = {true, false};
        for (boolean keepLinesWhole : keepLinesWholeOptions) {
            final String serializedNote = "<mock-serialized-note-start>";
            final ColorizedAction colorizedAction = new ColorizedAction("xterm", ColorizedAction.Command.START);
            final URL inputFile = getClass().getResource(String.join("/", "", getClass().getName().replace('.', '/'), "testlog.log"));
            assumeTrue(inputFile != null);
            final File file = new File(inputFile.getFile());
            final HashMap<String, ColorizedAction> startActions = new HashMap<>();
            startActions.put(ConsoleNote.PREAMBLE_STR + "<mock-serialized-note-start0>", new ColorizedAction("css", ColorizedAction.Command.START));
            startActions.put(ConsoleNote.PREAMBLE_STR + serializedNote, colorizedAction);
            assertNull(shortlogActionCreator.createActionForShortlog(file, startActions, 256, keepLinesWhole, 0));
            verify(lineIdentifier, never()).hash(anyString(), anyLong());
        }
    }

    @Test
    void wontCreateActionIfBuildHasNoStartActions() {
        final boolean[] keepLinesWholeOptions = {true, false};
        for (boolean keepLinesWhole : keepLinesWholeOptions) {
            final URL inputFile = getClass().getResource(String.join("/", "", getClass().getName().replace('.', '/'), "testlog.log"));
            assumeTrue(inputFile != null);
            final File file = new File(inputFile.getFile());
            assertNull(shortlogActionCreator.createActionForShortlog(file, new HashMap<>(), 3, keepLinesWhole, 0));
            verify(lineIdentifier, never()).hash(anyString(), anyLong());
        }
    }

    @Test
    void wontCreateActionIfNoCorrespondingNotesArePresent() {
        final boolean[] keepLinesWholeOptions = {true, false};
        for (boolean keepLinesWhole : keepLinesWholeOptions) {
            final HashMap<String, ColorizedAction> startActions = new HashMap<>();
            startActions.put(ConsoleNote.PREAMBLE_STR + "<mock-serialized-note-start0>", new ColorizedAction("css", ColorizedAction.Command.START));
            startActions.put(ConsoleNote.PREAMBLE_STR + "<mock-serialized-note-stop0>", new ColorizedAction("css", ColorizedAction.Command.STOP));
            final URL inputFile = getClass().getResource(String.join("/", "", getClass().getName().replace('.', '/'), "testlog-no-notes.log"));
            assumeTrue(inputFile != null);
            final File file = new File(inputFile.getFile());
            assertNull(shortlogActionCreator.createActionForShortlog(file, startActions, 3, keepLinesWhole, 0));
            verify(lineIdentifier, never()).hash(anyString(), anyLong());
        }
    }

    @Test
    void wontCreateActionIfNoLogFileIsPresent() {
        final boolean[] keepLinesWholeOptions = {true, false};
        for (boolean keepLinesWhole : keepLinesWholeOptions) {
            final HashMap<String, ColorizedAction> startActions = new HashMap<>();
            startActions.put(ConsoleNote.PREAMBLE_STR + "<mock-serialized-note-start0>", new ColorizedAction("css", ColorizedAction.Command.START));
            final File file = new File("non-existing.log");
            assertNull(shortlogActionCreator.createActionForShortlog(file, startActions, 3, keepLinesWhole, 0));
            verify(lineIdentifier, never()).hash(anyString(), anyLong());
        }
    }

    @Test
    void wontCreateActionIfActionIsNotActiveAtShortlogLimit() {
        final boolean[] keepLinesWholeOptions = {true, false};
        for (boolean keepLinesWhole : keepLinesWholeOptions) {
            final URL inputFile = getClass().getResource(String.join("/", "", getClass().getName().replace('.', '/'), "testlog-action-not-active.log"));
            assumeTrue(inputFile != null);
            final File file = new File(inputFile.getFile());
            final HashMap<String, ColorizedAction> startActions = new HashMap<>();
            startActions.put(ConsoleNote.PREAMBLE_STR + "<mock-serialized-note-start>", new ColorizedAction("css", ColorizedAction.Command.START));
            startActions.put(ConsoleNote.PREAMBLE_STR + "<mock-serialized-note-stop>", new ColorizedAction("css", ColorizedAction.Command.STOP));

            assertNull(shortlogActionCreator.createActionForShortlog(file, startActions, 3, keepLinesWhole, 0));
            verify(lineIdentifier, never()).hash(anyString(), anyLong());
        }
    }

    @Test
    void canCreateActionForShortlogOnLogLineExceedingBufferSize() {
        final String s = "[Pipeline]  echo a very very very long line,a very very very long line,a very very very long line,a very very very long line,a very very very long line";
        canCreateActionForShortlog(shortlogActionCreator, s + "\n", "testlog-long.log", true);
    }

    @Test
    void canCreateActionForShortlogOnLogLineExceedingBufferSizeBreakLines() {
        final String s = "[Pipeline]  echo a very very very long line,a very very very long line,a very very very long line,a very very very long line,a very very very long line";
        canCreateActionForShortlog(shortlogActionCreator, s + "\n", "testlog-long.log", false);
    }

    @Test
    void doesNotFailWhenLastLineEndsNearBufferBoundary(@TempDir Path tempDir) throws Exception {
        // The shortlog starts shortly before the end of the first 16 KB buffer, which holds one line break but not the next one.
        final String note = ConsoleNote.PREAMBLE_STR + "<mock-serialized-note-start>";
        final StringBuilder log = new StringBuilder(note);
        while (log.length() < 16350) {
            log.append('x');
        }
        log.append('\n');
        while (log.length() < 16384 + 1024 - 60) {
            log.append('y');
        }
        final Path file = tempDir.resolve("log");
        Files.write(file, log.toString().getBytes(StandardCharsets.UTF_8));
        final HashMap<String, ColorizedAction> startActions = new HashMap<>();
        startActions.put(note, new ColorizedAction("xterm", ColorizedAction.Command.START));
        for (boolean keepLinesWhole : new boolean[]{true, false}) {
            assertDoesNotThrow(() -> shortlogActionCreator.createActionForShortlog(file.toFile(), startActions, 1, keepLinesWhole, 0));
        }
    }
}
