package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.theme.Styles;
import com.flynnxchh.scrcpygui.util.LogSink;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.material2.Material2AL;

/**
 * The Logs page: a read-only log with a level and text filter, shown instead of the main page.
 * The logging methods are safe from any thread.
 */
public class LogPanel extends VBox implements LogSink {

    static final int MAX_LINES = 500;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Map<String, String> LEVELS = new LinkedHashMap<>(); // dropdown label → tag
    static {
        LEVELS.put("All levels", "");
        LEVELS.put("Info", "[INFO]");
        LEVELS.put("OK", "[OK]");
        LEVELS.put("Warnings", "[WARN]");
        LEVELS.put("Errors", "[ERROR]");
    }

    private final TextArea area = new TextArea();
    private final ArrayDeque<String> lines = new ArrayDeque<>(); // every line, filtered or not; FX thread only
    private final ComboBox<String> level = new ComboBox<>();
    private final TextField search = new TextField();
    private LogFilter filter = LogFilter.ALL;
    /** A warning or error arrived while this page was hidden; the toolbar marks the Logs button. */
    private final BooleanProperty unseenProblems = new SimpleBooleanProperty();

    public LogPanel() {
        area.setEditable(false);
        area.setWrapText(true);
        area.getStyleClass().add("log-area");

        Button clear = new Button("Clear", new FontIcon(Material2AL.CLEAR_ALL));
        clear.setOnAction(e -> {
            lines.clear();
            area.clear();
        });
        Button copy = new Button("Copy", new FontIcon(Material2AL.CONTENT_COPY));
        copy.setOnAction(e -> {
            ClipboardContent c = new ClipboardContent();
            c.putString(area.getText()); // only what the filter shows
            Clipboard.getSystemClipboard().setContent(c);
        });
        for (Button b : new Button[] {clear, copy}) {
            b.getStyleClass().addAll(Styles.FLAT, Styles.SMALL);
        }

        level.getItems().setAll(LEVELS.keySet());
        level.getSelectionModel().selectFirst();
        level.setAccessibleText("Log level filter");
        level.getStyleClass().add(Styles.SMALL);
        level.valueProperty().addListener((o, a, b) -> applyFilter());
        search.setPromptText("Filter…");
        search.setAccessibleText("Filter log text");
        search.getStyleClass().add(Styles.SMALL);
        search.textProperty().addListener((o, a, b) -> applyFilter());
        HBox.setHgrow(search, Priority.ALWAYS);

        Label title = new Label("Logs");
        title.getStyleClass().add(Styles.TITLE_3);
        setSpacing(12);
        getStyleClass().add("panel");
        getChildren().setAll(title, new HBox(8, clear, copy, level, search), area);
        VBox.setVgrow(area, Priority.ALWAYS);
        // Opening the page counts as seeing what's in it.
        visibleProperty().addListener((o, was, now) -> {
            if (now) {
                unseenProblems.set(false);
            }
        });
    }

    public BooleanProperty unseenProblemsProperty() {
        return unseenProblems;
    }

    /** Something happening or a status detail. */
    @Override
    public void info(String line) {
        write("[INFO] ", line, false);
    }

    /** An action finished successfully. */
    @Override
    public void ok(String line) {
        write("[OK]   ", line, false);
    }

    /** Something went partly wrong but the app carries on. Marks the Logs button while the page is hidden. */
    @Override
    public void warn(String line) {
        write("[WARN] ", line, true);
    }

    /** An action failed. Marks the Logs button while the page is hidden. */
    @Override
    public void error(String line) {
        write("[ERROR]", line, true);
    }

    /** Stores one timestamped line and shows it if it passes the filter. Hops to the FX thread itself. */
    private void write(String tag, String line, boolean reveal) {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(() -> write(tag, line, reveal));
            return;
        }
        if (reveal && !isVisible()) {
            unseenProblems.set(true);
        }
        // TextArea drops '\r', so remove it here too or the trim below cuts the wrong number of characters.
        String text = LocalTime.now().format(TIME) + "  " + tag + " " + line.replace("\r", "");
        lines.addLast(text);
        if (lines.size() > MAX_LINES) {
            String dropped = lines.removeFirst();
            if (filter.matches(dropped)) {
                // The area holds exactly the matching lines in order, so the dropped one is at its start.
                area.deleteText(0, dropped.length() + 1);
            }
        }
        if (filter.matches(text)) {
            area.appendText(text + "\n");
            area.setScrollTop(Double.MAX_VALUE);
        }
    }

    private void applyFilter() {
        filter = new LogFilter(LEVELS.getOrDefault(level.getValue(), ""), search.getText());
        area.setText(lines.stream().filter(filter::matches).map(l -> l + "\n").collect(Collectors.joining()));
        area.setScrollTop(Double.MAX_VALUE);
    }
}
