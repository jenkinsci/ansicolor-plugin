package hudson.plugins.ansicolor;

import hudson.model.Action;
import hudson.model.Describable;
import hudson.model.Descriptor;
import hudson.model.Saveable;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.ObjectStreamClass;
import java.io.Serializable;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks that every class that Jenkins may have persisted with an earlier release of the plugin can still be read.
 * <p>
 * Pipelines in progress keep step executions and body callbacks in {@code program.dat}, build logs keep console notes,
 * and build records and configuration keep actions, describables and descriptors as XML. A build in progress fails to
 * resume after an upgrade when a class in {@code program.dat} is removed or renamed, and a console note no longer
 * renders when its class is removed or its serialVersionUID changes.
 * <p>
 * {@code persisted-forms.txt} lists these classes as they were released, with their serialVersionUID, or
 * {@code xstream} for classes that XML stores by name. Run with {@code -Dansicolor.updatePersistedForms=true} to add new
 * classes to it; recorded classes are never dropped or changed. The constants of enums are not checked.
 */
class PersistedFormsTest {

    private static final String XSTREAM = "xstream";

    private static final Path EXPECTED = Paths.get("src/test/resources/hudson/plugins/ansicolor/persisted-forms.txt");

    @Test
    void persistedClassesCanStillBeRead() throws Exception {
        Map<String, String> expected = read(EXPECTED);
        Map<String, String> actual = scan();
        List<String> errors = new ArrayList<>();
        for (Map.Entry<String, String> entry : expected.entrySet()) {
            String name = entry.getKey();
            String form = actual.get(name);
            if (form == null) {
                errors.add(name + " was removed or no longer persists, but a build in progress, a build log or a build record may still hold it. Keep the class, deprecated, so that it can be read.");
            } else if (!form.equals(entry.getValue())) {
                errors.add(name + " changed its serialized form from " + entry.getValue() + " to " + form + ". Declare serialVersionUID = " + entry.getValue() + "L, so that console notes and other state written by an earlier release can still be read.");
            }
        }
        List<String> added = new ArrayList<>();
        for (String name : actual.keySet()) {
            if (!expected.containsKey(name)) {
                added.add(name);
            }
        }
        if (Boolean.getBoolean("ansicolor.updatePersistedForms")) {
            Map<String, String> updated = new TreeMap<>(expected);
            added.forEach(name -> updated.put(name, actual.get(name)));
            write(EXPECTED, updated);
        } else {
            added.forEach(name -> errors.add(name + " is persisted but is not in " + EXPECTED + ". Declare its serialVersionUID if it is serializable, and run with -Dansicolor.updatePersistedForms=true to add it."));
        }
        assertTrue(errors.isEmpty(), String.join("\n", errors));
    }

    /**
     * Finds the classes of the plugin that Jenkins may persist: serializable classes with their serialVersionUID, and
     * actions, describables, descriptors and other saveable classes, which XStream stores by class name.
     */
    private static Map<String, String> scan() throws IOException, URISyntaxException, ClassNotFoundException {
        Path root = Paths.get(AnsiColorStep.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        List<String> names = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(root)) {
            paths.map(path -> root.relativize(path).toString())
                .filter(path -> path.endsWith(".class"))
                .map(path -> path.substring(0, path.length() - ".class".length()).replace('/', '.').replace('\\', '.'))
                .forEach(names::add);
        }
        Map<String, String> forms = new TreeMap<>();
        List<String> anonymous = new ArrayList<>();
        for (String name : names) {
            Class<?> type = Class.forName(name, false, AnsiColorStep.class.getClassLoader());
            if (type.isInterface()) {
                continue;
            }
            ObjectStreamClass descriptor = ObjectStreamClass.lookup(type);
            boolean serializable = descriptor != null && Serializable.class.isAssignableFrom(type);
            if (serializable && (type.isAnonymousClass() || type.isLocalClass())) {
                anonymous.add(name);
            } else if (serializable) {
                forms.put(name, Long.toString(descriptor.getSerialVersionUID()));
            } else if (Action.class.isAssignableFrom(type) || Describable.class.isAssignableFrom(type) || Saveable.class.isAssignableFrom(type) || Descriptor.class.isAssignableFrom(type)) {
                forms.put(name, XSTREAM);
            }
        }
        if (!anonymous.isEmpty()) {
            throw new AssertionError(String.join(", ", anonymous) + " are serializable but have no stable name. Make them named classes and declare their serialVersionUID.");
        }
        return forms;
    }

    private static Map<String, String> read(Path path) throws IOException {
        Map<String, String> forms = new TreeMap<>();
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\\s+");
            forms.put(parts[0], parts[1]);
        }
        return forms;
    }

    private static void write(Path path, Map<String, String> forms) throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("# Classes that a release of the plugin may have persisted, with their serialVersionUID, or xstream for classes stored in XML by name.");
        lines.add("# Never remove a line or change a value: PersistedFormsTest describes how to keep a class readable.");
        forms.forEach((name, form) -> lines.add(name + " " + form));
        Files.write(path, lines, StandardCharsets.UTF_8);
    }
}
