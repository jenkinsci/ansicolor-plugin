/*
 * The MIT License
 *
 * Copyright 2018 CloudBees, Inc.
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */

package hudson.plugins.ansicolor;

import hudson.Extension;
import hudson.MarkupText;
import hudson.console.ConsoleAnnotator;
import hudson.console.ConsoleAnnotatorFactory;
import hudson.model.Queue;
import hudson.model.Run;
import hudson.plugins.ansicolor.action.ColorizedAction;
import hudson.plugins.ansicolor.action.LineIdentifier;
import jenkins.model.Jenkins;
import org.apache.commons.io.output.CountingOutputStream;
import org.apache.commons.text.StringEscapeUtils;
import org.jenkinsci.plugins.workflow.actions.ArgumentsAction;
import org.jenkinsci.plugins.workflow.actions.BodyInvocationAction;
import org.jenkinsci.plugins.workflow.flow.FlowExecution;
import org.jenkinsci.plugins.workflow.flow.FlowExecutionOwner;
import org.jenkinsci.plugins.workflow.graph.BlockEndNode;
import org.jenkinsci.plugins.workflow.graph.FlowNode;
import org.jenkinsci.plugins.workflow.graph.StepNode;
import org.jenkinsci.plugins.workflow.steps.StepDescriptor;

import edu.umd.cs.findbugs.annotations.CheckForNull;
import edu.umd.cs.findbugs.annotations.NonNull;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Applies ANSI coloration to log files where requested.
 */
final class ColorConsoleAnnotator extends ConsoleAnnotator<Object> {

    private static final Logger LOGGER = Logger.getLogger(ColorConsoleAnnotator.class.getName());

    private static final long serialVersionUID = 1;

    private static final Factory FACTORY = new Factory();

    /**
     * The note of a node. The attributes after the id are optional: a block that starts or ends has a start id, and a node in a block
     * has the id of that block. When Pipeline writes them in another order they are missed and the flow graph is read for the node.
     */
    private static final Pattern NEW_NODE = Pattern.compile("<span class=\"pipeline-new-node\"[^>]*? nodeId=\"(\\d+)\"(?: startId=\"(\\d+)\")?(?: enclosingId=\"(\\d+)\")?");

    /** The line of a Pipeline node starts with this text, which is cheap to find, while the note itself is only found in the markup. */
    private static final String NODE_LINE = "[Pipeline]";

    /** Stands for a node that is in no ansiColor block in the cache, since a name can be null. */
    private static final String NO_COLOR_MAP = "";

    private static final Pattern TIMESTAMP_PREFIX = Pattern.compile("^\\[\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z] ");

    private final String defaultColorMapName;

    private final LineIdentifier lineIdentifier;

    @CheckForNull
    private String colorMapName;

    @NonNull
    private List<AnsiAttributeElement> openTags = Collections.emptyList();

    /** The colors at the end of the previous line and whether its text was concealed, or null for the initial ones. It goes with {@link #openTags}. */
    @CheckForNull
    private AnsiHtmlOutputStream.ColorState colorState;

    private long lineNo;

    /**
     * The color map of the nodes of a block, by the id of the block, and of the end of a block, by the id of its start. They are the same
     * for all nodes of a block, so the flow graph is read once for each block. It is not part of the state sent to the browser.
     */
    private transient Map<String, String> nodeColorMapNames;

    private ColorConsoleAnnotator(String defaultColorMapName, LineIdentifier lineIdentifier, long startLineNo, @CheckForNull String colorMapName) {
        this.defaultColorMapName = defaultColorMapName;
        this.lineIdentifier = lineIdentifier;
        this.lineNo = startLineNo;
        this.colorMapName = colorMapName;
    }

    @Override
    public ConsoleAnnotator<Object> annotate(@NonNull Object context, @NonNull MarkupText text) {
        lineNo++;
        Run<?, ?> run = runOf(context);
        if (run == null) {
            return this;
        }
        if (run instanceof FlowExecutionOwner.Executable) {
            // The Pipeline marks every node it logs, such as the start and the end of a block, with a note. The color map is the one
            // of the ansiColor block that encloses the node, which the flow graph knows, so the log needs no marker of ours.
            final Matcher node = text.getText().contains(NODE_LINE) ? NEW_NODE.matcher(text.toString(true)) : null;
            if (node != null && node.find()) {
                final String nodeColorMapName = cachedNodeColorMapName(run, node.group(1), node.group(2), node.group(3));
                if (!Objects.equals(nodeColorMapName, colorMapName)) {
                    colorMapName = nodeColorMapName;
                    openTags = Collections.emptyList();
                    colorState = null;
                }
                return this;
            }
            if (colorMapName == null) {
                colorMapName = defaultColorMapName;
            }
        } else {
            final ColorizedAction colorizedAction = lineNo == 1
                ? ColorizedAction.parseAction(text.getText(), lineNo, run, lineIdentifier)
                : ColorizedAction.parseAction(text, run);
            switch (colorizedAction.getCommand()) {
                case START:
                case CURRENT:
                    colorMapName = colorizedAction.getColorMapName();
                    break;
                case STOP:
                    return FACTORY.newInstance(context, lineNo);
                case IGNORE:
                    return this;
                default:
                    if (colorMapName == null) {
                        colorMapName = defaultColorMapName;
                    }
                    break;
            }
        }
        if (colorMapName == null) {
            return this;
        }

        String s = text.getText();
        List<AnsiAttributeElement> nextOpenTags = openTags;
        AnsiColorMap colorMap = Jenkins.get().getDescriptorByType(AnsiColorBuildWrapper.DescriptorImpl.class).getColorMap(colorMapName);
        if (s.indexOf('\u001B') != -1 || !openTags.isEmpty() || (colorState != null && colorState.concealed()) || colorMap.getDefaultBackground() != null || colorMap.getDefaultForeground() != null) {
            final int timestampPrefixLength = timestampPrefixLength(s);
            CountingOutputStream outgoing = new CountingOutputStream(OutputStream.nullOutputStream());
            class EmitterImpl implements AnsiAttributeElement.Emitter {
                CountingOutputStream incoming;
                int adjustment;
                int lastPoint = -1; // multiple HTML tags may be emitted for one control sequence

                @Override
                public void emitHtml(@NonNull String html) {
                    final int inCount = getIncomingCount();
                    LOGGER.log(Level.FINEST, "emitting {0} @{1}/{2}", new Object[]{html, inCount, s.length()});
                    // The default colors start the line, after the timestamp that Timestamper put in front of it. Another annotator,
                    // such as the one of Timestamper that hides the plain-text timestamp, may have started a tag at the beginning
                    // of the line that ends inside it. A tag that starts there and ends later would then overlap it.
                    text.addMarkup(inCount == 0 ? timestampPrefixLength : inCount, html);
                    hideIfNeeded(inCount, "");
                }

                /**
                 * All ANSI escapes sequences contain at least 2 bytes on modern platforms, so any HTML emitted
                 * directly after the first character is received is due to the initialization process of the stream and
                 * belongs at position 0 (i.e. default background/foreground colors).
                 *
                 * @return Incoming chars count
                 */
                private int getIncomingCount() {
                    final int inCount = incoming.getCount();
                    return inCount == 1 ? 0 : inCount;
                }

                private void hideIfNeeded(int inCount, String msg) {
                    if (inCount != lastPoint) {
                        lastPoint = inCount;
                        final int outCount = outgoing.getCount() + adjustment;
                        final int hide = inCount - outCount;
                        // If openTags is not empty, but there are no escape sequences directly on this line, or if we
                        // are emitting closing tags when closing the stream, there is nothing to hide.
                        if (hide != 0) {
                            LOGGER.log(Level.FINEST, "hiding {0} @{1}{2}", new Object[]{hide, outCount, msg});
                            text.addMarkup(outCount, outCount + hide, "<!--", "-->");
                            adjustment += hide;
                        }
                    }
                }

                @Override
                public void emitInvisibleSequence() {
                    hideIfNeeded(getIncomingCount(), " (ANSI sequence with no corresponding HTML tags)");
                }
            }
            EmitterImpl emitter = new EmitterImpl();
            // We need to reopen tags that were still open at the end of the previous line so the stream's state is
            // correct in case those tags are closed in the middle of this line.
            try (
                AnsiHtmlOutputStream ansiOs = new AnsiHtmlOutputStream(outgoing, colorMap, emitter, openTags, timestampPrefixLength > 0);
                CountingOutputStream incoming = new CountingOutputStream(ansiOs)
            ) {
                emitter.incoming = incoming;
                /*
                 * We only use AnsiHtmlOutputStream for its calls to Emitter.emitHtml when it encounters ANSI escape
                 * sequences; the output of the stream will be discarded. To know where to insert HTML in the MarkupText,
                 * we track the number of bytes we have written, and use that as a char (UTF-16 code unit) offset into
                 * the original String. Since all ANSI escape sequences only use ASCII characters, and ASCII characters
                 * in UTF-16BE are all represented using a single code unit whose high byte is 0, and whose low byte is
                 * the same as it would be in an 8-bit ASCII encoding, we write all ASCII chars to the stream as the low
                 * byte of the code unit, and convert any other character into '?' as a placeholder so the number of
                 * bytes written matches the char offset into the String.
                 */
                int i = 0;
                // The timestamp is ASCII text without escape sequences. The colors and the concealing of the previous line continue after it.
                // A comment that starts in front of it would contain the closing tag of the span in which Timestamper hides it.
                for (; i < timestampPrefixLength; i++) {
                    incoming.write(s.charAt(i));
                }
                if (colorState != null) {
                    ansiOs.setColorState(colorState);
                }
                for (; i < s.length(); i++) {
                    char c = s.charAt(i);
                    // The highest ASCII character is 0x7F (DEL). High and low surrogate pairs in UTF-16BE will always
                    // be at least 0xD800 and will be converted to '?'.
                    if (c >= 0x80) {
                        c = '?';
                    }
                    if (c == '\n' && ansiOs.isConcealed()) {
                        // Hide the text before the line break, but not the line break, which would join this line and the next.
                        emitter.hideIfNeeded(incoming.getCount(), " (concealed text)");
                    }
                    incoming.write(c);
                }
                if (ansiOs.isConcealed()) {
                    emitter.hideIfNeeded(incoming.getCount(), " (concealed text)");
                }
                nextOpenTags = ansiOs.getOpenTags();
                colorState = ansiOs.getColorState();
                if (colorMap.getDefaultBackground() != null || colorMap.getDefaultForeground() != null) {
                    // The default color scheme will be opened automatically at the beginning of the stream on the next
                    // line, so we don't want to duplicate it.
                    // AnsiHtmlOutputStream#getOpenTags makes a copy so calling `remove` is safe.
                    nextOpenTags.remove(0);
                }
                // Tags open at the end of the line are closed when the stream is closed by the try-with-resources block.
            } catch (IOException x) {
                LOGGER.log(Level.WARNING, null, x);
            }
            LOGGER.finer(() -> "\"" + StringEscapeUtils.escapeJava(s) + "\" → \"" + StringEscapeUtils.escapeJava(text.toString(true)) + "\"");
        }
        openTags = nextOpenTags;
        return this;
    }

    /**
     * Timestamper writes a timestamp in front of the line and renders it as an inline element later on. A block element
     * must not be used for the default colors then, as it would move the line below the timestamp.
     *
     * @return the length of the timestamp, or 0 without one
     */
    private static int timestampPrefixLength(String line) {
        final Matcher matcher = TIMESTAMP_PREFIX.matcher(line);
        return matcher.find() ? matcher.end() : 0;
    }

    @CheckForNull
    private String cachedNodeColorMapName(Run<?, ?> run, String nodeId, @CheckForNull String startId, @CheckForNull String enclosingId) {
        // The end of a block is in the block of its start, which is known when the log has the start. Any other node is in its enclosing block.
        final boolean isStart = nodeId.equals(startId);
        final String key = enclosingId != null ? "in " + enclosingId : (startId != null && !isStart ? "start " + startId : null);
        if (nodeColorMapNames == null) {
            nodeColorMapNames = new HashMap<>();
        }
        if (key != null) {
            final String known = nodeColorMapNames.get(key);
            if (known != null) {
                return NO_COLOR_MAP.equals(known) ? null : known;
            }
        }
        final String found = nodeColorMapName(run, nodeId);
        if (found != null) { // a failed lookup is not remembered, as the node may be there later
            if (key != null) {
                nodeColorMapNames.put(key, found);
            }
            if (isStart) {
                nodeColorMapNames.put("start " + nodeId, found);
            }
        }
        return NO_COLOR_MAP.equals(found) ? null : found;
    }

    /**
     * Finds the color map of the block that encloses a node, from the flow graph.
     *
     * @return the name, {@link #NO_COLOR_MAP} when the node is in no ansiColor block, or null when the node is not found
     */
    @CheckForNull
    private static String nodeColorMapName(Run<?, ?> run, String nodeId) {
        if (Jenkins.get().getPlugin("workflow-api") == null || !(run instanceof FlowExecutionOwner.Executable)) {
            return null;
        }
        try {
            final FlowExecutionOwner owner = ((FlowExecutionOwner.Executable) run).asFlowExecutionOwner();
            final FlowExecution execution = owner == null ? null : owner.get();
            FlowNode node = execution == null ? null : execution.getNode(nodeId);
            if (node instanceof BlockEndNode) {
                node = ((BlockEndNode<?>) node).getStartNode();
            }
            if (node == null) {
                return null;
            }
            final String colorMapName = Factory.enclosingColorMapName(node);
            return colorMapName == null ? NO_COLOR_MAP : colorMapName;
        } catch (IOException | RuntimeException e) {
            LOGGER.log(Level.WARNING, "Could not find the color map of node " + nodeId + ".", e);
            return null;
        }
    }

    @CheckForNull
    private static Run<?, ?> runOf(Object context) {
        LOGGER.log(Level.FINE, "context={0}", context);
        if (context instanceof Run) {
            return (Run<?, ?>) context;
        } else if (Jenkins.get().getPlugin("workflow-api") != null && context instanceof FlowNode) {
            FlowNode node = (FlowNode) context;
            FlowExecutionOwner owner = node.getExecution().getOwner();
            if (owner != null) {
                Queue.Executable exec = null;
                try {
                    exec = owner.getExecutable();
                } catch (IOException x) {
                    LOGGER.log(Level.WARNING, null, x);
                }
                if (exec instanceof Run) {
                    return (Run<?, ?>) exec;
                }
            }
        }
        return null;
    }

    // Runs after other console annotators (e.g. Line Numbers). They add the closing tag of their markup at the end of the line, which
    // has to end up in front of the end of the HTML comment hiding an escape sequence there, not inside of it.
    @Extension(ordinal = -1000)
    public static final class Factory extends ConsoleAnnotatorFactory<Object> {

        @Override
        public ConsoleAnnotator<Object> newInstance(Object context) {
            // The log of a single step does not contain the note starting the enclosing ansiColor block, so look it up.
            return newInstance(context, 0, enclosingColorMapName(context));
        }

        private ConsoleAnnotator<Object> newInstance(Object context, long startLineNo) {
            return newInstance(context, startLineNo, null);
        }

        private ConsoleAnnotator<Object> newInstance(Object context, long startLineNo, @CheckForNull String colorMapName) {
            return new ColorConsoleAnnotator(Jenkins.get().getDescriptorByType(AnsiColorBuildWrapper.DescriptorImpl.class).getGlobalColorMapName(), new LineIdentifier(), startLineNo, colorMapName);
        }

        private static String defaultColorMapName() {
            final String globalColorMapName = Jenkins.get().getDescriptorByType(AnsiColorBuildWrapper.DescriptorImpl.class).getGlobalColorMapName();
            return globalColorMapName != null ? globalColorMapName : AnsiColorMap.DefaultName;
        }

        /**
         * Finds the color map of the innermost ansiColor block enclosing a step, when only the log of that step is being rendered.
         */
        @CheckForNull
        static String enclosingColorMapName(Object context) {
            if (!(context instanceof FlowNode) || Jenkins.get().getPlugin("workflow-api") == null) {
                return null;
            }
            for (FlowNode block : ((FlowNode) context).iterateEnclosingBlocks()) {
                if (!(block instanceof StepNode)) {
                    continue;
                }
                final StepDescriptor descriptor = ((StepNode) block).getDescriptor();
                final Map<String, Object> arguments = ArgumentsAction.getArguments(block);
                Object colorMapName = null;
                if (descriptor instanceof AnsiColorStep.StepDescriptorImpl) {
                    // The body of a block, shown as "{", has the descriptor of its step, but not the arguments.
                    if (block.getAction(BodyInvocationAction.class) != null) {
                        continue;
                    }
                    // Without an argument the step uses the default of the global configuration.
                    colorMapName = arguments.containsKey("colorMapName") ? arguments.get("colorMapName") : defaultColorMapName();
                } else if (descriptor != null && "wrap".equals(descriptor.getFunctionName()) && arguments.get("delegate") instanceof Map) {
                    final Map<?, ?> delegate = (Map<?, ?>) arguments.get("delegate");
                    if (AnsiColorBuildWrapper.class.getSimpleName().equals(delegate.get("$class"))) {
                        colorMapName = delegate.get("colorMapName");
                    }
                }
                if (colorMapName instanceof String) {
                    return (String) colorMapName;
                }
            }
            return null;
        }
    }
}
