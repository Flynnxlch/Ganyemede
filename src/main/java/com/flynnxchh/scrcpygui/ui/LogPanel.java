package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.util.LogSink;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.css.PseudoClass;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;

/**
 * The Logs page: colored log lines with device, level and text filters, one of the pages.
 * The logging methods are safe from any thread.
 */
public class LogPanel extends VBox implements LogSink {

    static final int MAX_LINES = 500;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final String ALL_DEVICES = "All devices";
    private static final KeyCombination COPY = new KeyCodeCombination(KeyCode.C, KeyCombination.SHORTCUT_DOWN);
    private static final PseudoClass WARNING = PseudoClass.getPseudoClass("warning");
    private static final PseudoClass ERROR = PseudoClass.getPseudoClass("error");
    private static final Map<String, String> LEVELS = new LinkedHashMap<>(); // dropdown label → tag
    static {
        LEVELS.put("All levels", "");
        LEVELS.put("Info", "[INFO]");
        LEVELS.put("OK", "[OK]");
        LEVELS.put("Warnings", "[WARN]");
        LEVELS.put("Errors", "[ERROR]");
    }

    private final ObservableList<String> lines = FXCollections.observableArrayList(); // every line; FX thread only
    private final FilteredList<String> shown = new FilteredList<>(lines);
    private final ListView<String> list = new ListView<>(shown);
    private final ComboBox<String> device = new ComboBox<>();
    private final ComboBox<String> level = new ComboBox<>();
    private final TextField search = new TextField();
    private final ToggleButton pause = new ToggleButton("Pause", new FontIcon("fth-pause"));
    private final Map<String, String> serials = new LinkedHashMap<>(); // dropdown label → serial, every phone seen
    /** A warning or error arrived while this page was hidden; the navigation rail marks Logs. */
    private final BooleanProperty unseenProblems = new SimpleBooleanProperty();

    public LogPanel() {
        list.getStyleClass().addAll("log-area", "tile");
        list.setAccessibleText("Log");
        list.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        list.setCellFactory(v -> new LineCell());
        list.setOnKeyPressed(e -> {
            if (COPY.match(e)) {
                copy(list.getSelectionModel().getSelectedItems());
                e.consume();
            }
        });

        device.getItems().setAll(ALL_DEVICES);
        device.setValue(ALL_DEVICES);
        device.setAccessibleText("Device filter");
        device.setMaxWidth(200);
        level.getItems().setAll(LEVELS.keySet());
        level.getSelectionModel().selectFirst();
        level.setAccessibleText("Log level filter");
        search.setPromptText("Filter…");
        search.setAccessibleText("Filter log text");
        HBox.setHgrow(search, Priority.ALWAYS);
        device.valueProperty().addListener((o, a, b) -> applyFilter());
        level.valueProperty().addListener((o, a, b) -> applyFilter());
        search.textProperty().addListener((o, a, b) -> applyFilter());

        pause.getStyleClass().add("btn-outline");
        pause.setMinWidth(USE_PREF_SIZE);
        pause.setTooltip(new Tooltip("Stop scrolling to new lines"));
        pause.selectedProperty().addListener((o, a, paused) -> {
            pause.setText(paused ? "Resume" : "Pause");
            ((FontIcon) pause.getGraphic()).setIconLiteral(paused ? "fth-play" : "fth-pause");
            scrollToEnd();
        });
        Button copy = iconButton("fth-copy", "Copy the lines shown");
        copy.setOnAction(e -> copy(shown));
        Button clear = iconButton("fth-trash-2", "Clear");
        clear.setOnAction(e -> lines.clear());

        HBox bar = new HBox(device, level, search, pause, copy, clear);
        bar.getStyleClass().add("card-header");
        getStyleClass().add("card");
        getChildren().setAll(bar, list);
        VBox.setVgrow(list, Priority.ALWAYS);
        // Opening the page counts as seeing what's in it.
        visibleProperty().addListener((o, was, now) -> {
            if (now) {
                unseenProblems.set(false);
                scrollToEnd();
            }
        });
    }

    private static Button iconButton(String icon, String text) {
        Button b = new Button(null, new FontIcon(icon));
        b.getStyleClass().add("btn-icon");
        b.setTooltip(new Tooltip(text));
        b.setAccessibleText(text);
        return b;
    }

    /** One line, wrapped, in the color of its level. */
    private static final class LineCell extends ListCell<String> {
        LineCell() {
            setWrapText(true);
            setPrefWidth(0); // wraps at the list's width instead of scrolling sideways
        }

        @Override
        protected void updateItem(String line, boolean empty) {
            super.updateItem(line, empty);
            setText(empty ? null : line);
            pseudoClassStateChanged(WARNING, !empty && LogFilter.hasTag(line, "[WARN]"));
            pseudoClassStateChanged(ERROR, !empty && LogFilter.hasTag(line, "[ERROR]"));
        }
    }

    public BooleanProperty unseenProblemsProperty() {
        return unseenProblems;
    }

    /** Adds new phones to the device filter; gone ones stay, their lines are still in the log. FX thread. */
    void addDevices(List<Device> devices) {
        for (Device d : devices) {
            if (!serials.containsValue(d.serial())) {
                String label = d.displayName().equals(d.serial()) ? d.serial() : d.displayName() + " (" + d.serial() + ")";
                serials.put(label, d.serial());
                device.getItems().add(label);
            }
        }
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

    /** Stores one timestamped line; it shows if it passes the filter. Hops to the FX thread itself. */
    private void write(String tag, String line, boolean reveal) {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(() -> write(tag, line, reveal));
            return;
        }
        if (reveal && !isVisible()) {
            unseenProblems.set(true);
        }
        lines.add(LocalTime.now().format(TIME) + "  " + tag + " " + line);
        if (lines.size() > MAX_LINES) {
            lines.remove(0);
        }
        scrollToEnd();
    }

    private void scrollToEnd() {
        if (isVisible() && !pause.isSelected() && !shown.isEmpty()) {
            list.scrollTo(shown.size() - 1);
        }
    }

    private void applyFilter() {
        Predicate<String> f = new LogFilter(LEVELS.getOrDefault(level.getValue(), ""),
                serials.getOrDefault(device.getValue(), ""), search.getText())::matches;
        shown.setPredicate(f);
        scrollToEnd();
    }

    private static void copy(List<String> text) {
        ClipboardContent c = new ClipboardContent();
        c.putString(String.join("\n", text));
        Clipboard.getSystemClipboard().setContent(c);
    }
}
