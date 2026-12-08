package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.scrcpy.ScrcpyVersion;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.util.ToolPaths;
import com.flynnxchh.scrcpygui.util.ToolValidator;
import java.awt.Desktop;
import java.io.File;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.material2.Material2AL;

/** The Tool paths dialog and the missing-tool error dialog. Call on the FX thread. */
public final class Dialogs {

    private final Window owner;
    private final AppConfig config;
    private final ToolValidator validator;
    private final LogPanel log;
    private final Runnable onSaved;

    /** @param onSaved runs after the Tool paths dialog saved a new folder (App re-runs its self-check) */
    public Dialogs(Window owner, AppConfig config, ToolValidator validator, LogPanel log, Runnable onSaved) {
        this.owner = owner;
        this.config = config;
        this.validator = validator;
        this.log = log;
        this.onSaved = onSaved;
    }

    /** Error popup shown when scrcpy isn't found in Drop/, is incomplete, has the wrong version, or adb fails. */
    public void showMissingTools(ToolValidator.Result result, boolean offerToolPaths) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(owner);
        alert.setTitle("scrcpy not ready");
        alert.setHeaderText(result.scrcpyFound()
                ? "scrcpy can't be used yet"
                : "scrcpy wasn't found in the Drop folder");
        alert.setContentText(String.join("\n\n", result.problems()));
        ButtonType readme = new ButtonType("Open Drop/README.md");
        ButtonType paths = new ButtonType("Open tool paths");
        ButtonType close = new ButtonType("Close", ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(offerToolPaths ? new ButtonType[] {readme, paths, close}
                : new ButtonType[] {readme, close});
        alert.showAndWait().ifPresent(b -> {
            if (b == readme) {
                openReadme();
            } else if (b == paths) {
                showToolPaths();
            }
        });
    }

    /** Lets the user pick the scrcpy folder, validate it, and save it to the config. */
    public void showToolPaths() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Tool paths");
        dialog.setHeaderText("Folder that contains scrcpy.exe (scrcpy " + ScrcpyVersion.PINNED + ")");

        TextField folder = new TextField(config.scrcpyDir().map(Path::toString).orElse(""));
        folder.setPromptText("Empty: use Drop/ next to the app");
        HBox.setHgrow(folder, Priority.ALWAYS);
        Button browse = new Button("Browse…", new FontIcon(Material2AL.FOLDER_OPEN));
        browse.setOnAction(e -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("Choose the scrcpy folder");
            parse(folder.getText()).filter(Files::isDirectory).map(Path::toFile).ifPresent(chooser::setInitialDirectory);
            File picked = chooser.showDialog(dialog.getDialogPane().getScene().getWindow());
            if (picked != null) {
                folder.setText(picked.getAbsolutePath());
            }
        });

        Label adb = new Label();
        adb.getStyleClass().add("text-muted");
        Runnable updateAdb = () -> adb.setText("adb: " + config.adbOverride().map(p -> p + " (override)")
                .or(() -> resolveFor(folder.getText()).map(r -> r.adb().toString()))
                .orElse("derived from the scrcpy folder once found"));
        folder.textProperty().addListener((obs, old, now) -> updateAdb.run());
        updateAdb.run();

        TextArea results = new TextArea();
        results.setEditable(false);
        results.setWrapText(true);
        results.setPrefRowCount(6);
        Button validate = new Button("Validate", new FontIcon(Material2AL.CHECK));
        validate.setOnAction(e -> {
            validate.setDisable(true);
            results.setText("Validating…");
            String text = folder.getText();
            Thread.ofVirtual().start(() -> {
                ToolValidator.Result r = validator.validate(resolveFor(text), config);
                Platform.runLater(() -> {
                    List<String> lines = new ArrayList<>(r.summaryLines());
                    r.problems().forEach(p -> lines.add("Problem: " + p));
                    results.setText(String.join("\n", lines));
                    validate.setDisable(false);
                    String where = text.isBlank() ? "default Drop/ search" : text.trim();
                    if (r.ok()) {
                        log.ok("Validation passed for " + where + ".");
                    } else {
                        log.warn("Validation failed for " + where + ": " + String.join(" ", r.problems()));
                        showMissingTools(r, false);
                    }
                });
            });
        });

        dialog.getDialogPane().setContent(new VBox(12, new HBox(8, folder, browse), adb, validate, results));
        dialog.getDialogPane().setPrefWidth(620);
        ButtonType save = new ButtonType("Save", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);

        if (dialog.showAndWait().filter(b -> b == save).isPresent()) {
            config.scrcpyDir(parse(folder.getText()).orElse(null));
            try {
                config.save();
                log.ok("Saved tool paths to " + config.file());
            } catch (UncheckedIOException ex) {
                log.error("Could not save settings: " + ex.getMessage());
            }
            onSaved.run();
        }
    }

    /** A typed folder is checked on its own (no fallback, so a wrong folder is reported); blank = default search. */
    private static Optional<ToolPaths.Resolved> resolveFor(String folderText) {
        return parse(folderText).map(ToolPaths::inFolder).orElseGet(() -> ToolPaths.resolve(Optional.empty(),
                ToolPaths.runningAppDir(), Path.of("").toAbsolutePath()));
    }

    private static Optional<Path> parse(String text) {
        try {
            return text == null || text.isBlank() ? Optional.empty() : Optional.of(Path.of(text.trim()));
        } catch (InvalidPathException e) {
            return Optional.empty();
        }
    }

    private void openReadme() {
        Optional<Path> readme = Stream.of(ToolPaths.runningAppDir(), Path.of("").toAbsolutePath())
                .map(d -> d.resolve("Drop").resolve("README.md"))
                .filter(Files::isRegularFile)
                .findFirst();
        if (readme.isEmpty()) {
            log.error("Drop/README.md not found next to the app or in the working folder.");
            return;
        }
        // Desktop.open can block while Windows picks an app, so keep it off the FX thread.
        Thread.ofVirtual().start(() -> {
            try {
                Desktop.getDesktop().open(readme.get().toFile());
                log.ok("Opened " + readme.get());
            } catch (Exception e) {
                log.error("Could not open " + readme.get() + ": " + e.getMessage());
            }
        });
    }
}
