package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.theme.Styles;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.TextArea;
import javafx.scene.control.TitledPane;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.material2.Material2AL;

/** Collapsible, read-only log at the bottom of the window. {@link #append} is safe from any thread. */
public class LogPanel extends TitledPane {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final TextArea area = new TextArea();

    public LogPanel() {
        setText("Log");
        area.setEditable(false);
        area.setWrapText(true);
        area.setPrefRowCount(7);
        area.getStyleClass().add("log-area");

        Button clear = new Button("Clear", new FontIcon(Material2AL.CLEAR_ALL));
        clear.setOnAction(e -> area.clear());
        Button copy = new Button("Copy", new FontIcon(Material2AL.CONTENT_COPY));
        copy.setOnAction(e -> {
            ClipboardContent c = new ClipboardContent();
            c.putString(area.getText());
            Clipboard.getSystemClipboard().setContent(c);
        });
        for (Button b : new Button[] {clear, copy}) {
            b.getStyleClass().addAll(Styles.FLAT, Styles.SMALL);
        }

        VBox box = new VBox(8, new HBox(8, clear, copy), area);
        VBox.setVgrow(area, Priority.ALWAYS);
        setContent(box);
        setExpanded(false); // start collapsed; the status line already shows the self-check result
    }

    /** Something happening or a status detail. */
    public void info(String line) {
        write("[INFO] ", line, false);
    }

    /** An action finished successfully. */
    public void ok(String line) {
        write("[OK]   ", line, false);
    }

    /** Something went partly wrong but the app carries on. Opens the panel so it's seen. */
    public void warn(String line) {
        write("[WARN] ", line, true);
    }

    /** An action failed. Opens the panel so it's seen. */
    public void error(String line) {
        write("[ERROR]", line, true);
    }

    // shortcut: the log grows without limit; trim old lines if Phase 2+ logging gets chatty.
    /** Appends one timestamped line and scrolls to it. Safe from any thread: hops to the FX thread itself. */
    private void write(String tag, String line, boolean reveal) {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(() -> write(tag, line, reveal));
            return;
        }
        if (reveal) {
            setExpanded(true);
        }
        area.appendText(LocalTime.now().format(TIME) + "  " + tag + " " + line + "\n");
        area.setScrollTop(Double.MAX_VALUE);
    }
}
