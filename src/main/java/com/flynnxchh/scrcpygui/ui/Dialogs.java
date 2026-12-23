package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.scrcpy.ScrcpyVersion;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.util.ErrorDiagnostics;
import com.flynnxchh.scrcpygui.util.Os;
import com.flynnxchh.scrcpygui.util.ToolPaths;
import com.flynnxchh.scrcpygui.util.ToolValidator;
import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javafx.animation.FadeTransition;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.DirectoryChooser;
import javafx.stage.StageStyle;
import javafx.stage.Window;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.feather.Feather;

/** The app's dialogs (the Wi-Fi one is {@link WifiDialog}) and the frame they share. Call on the FX thread. */
public final class Dialogs {

    /** Same as the version in pom.xml (checked by a test). */
    static final String APP_VERSION = "0.1.0";
    private static final ButtonType CLOSE = new ButtonType("Close", ButtonBar.ButtonData.CANCEL_CLOSE);

    private static int open; // dialogs on screen; FX thread only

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

    /**
     * The look all dialogs share (DESIGN-GUI.md §6.9): a rounded sheet without a title bar over a dimmed app window.
     * Every dialog needs a cancel-type button, since there is no window X: Esc and that button close it.
     */
    static void frame(Dialog<?> dialog, Window owner, String title, String text) {
        dialog.initOwner(owner);
        dialog.initStyle(StageStyle.TRANSPARENT);
        dialog.setTitle(title); // still read by the taskbar and screen readers
        Label heading = new Label(title);
        heading.getStyleClass().add("card-title");
        DialogPane pane = dialog.getDialogPane();
        pane.setHeader(new VBox(6, heading, muted(text)));
        pane.getHeader().getStyleClass().add("dialog-header");
        pane.getStyleClass().add("app-dialog");
        pane.getScene().setFill(Color.TRANSPARENT);
        Node scrim = owner == null || owner.getScene() == null ? null : owner.getScene().lookup("#scrim");
        dialog.showingProperty().addListener((o, was, showing) -> {
            open += showing ? 1 : -1;
            if (scrim != null) {
                if (open == 1 && showing && !Motion.reduced()) {
                    FadeTransition fade = new FadeTransition(Motion.BASE, scrim);
                    fade.setFromValue(0);
                    fade.setToValue(1);
                    fade.play();
                }
                scrim.setVisible(open > 0);
            }
        });
    }

    /** Sets the buttons, the OK-type one as the primary pill on the right. */
    static void buttons(Dialog<ButtonType> dialog, ButtonType... types) {
        DialogPane pane = dialog.getDialogPane();
        pane.getButtonTypes().setAll(types);
        if (pane.lookup(".button-bar") instanceof ButtonBar bar) {
            bar.setButtonOrder("L+UCO");
        }
        for (ButtonType t : types) {
            Node b = pane.lookupButton(t);
            ButtonBar.setButtonUniformSize(b, false);
            b.getStyleClass().add(t.getButtonData() == ButtonBar.ButtonData.OK_DONE ? "btn-primary" : "btn-outline");
        }
    }

    /** Error popup shown when scrcpy isn't found in Drop/, is incomplete, or adb fails. */
    public void showMissingTools(ToolValidator.Result result, boolean offerToolPaths) {
        Dialog<ButtonType> dialog = new Dialog<>();
        frame(dialog, owner, result.scrcpyFound() ? "scrcpy can't be used yet" : "scrcpy wasn't found",
                String.join("\n\n", result.problems()));
        ButtonType readme = new ButtonType("Open Drop/README.md");
        ButtonType paths = new ButtonType("Open tool paths");
        buttons(dialog, offerToolPaths ? new ButtonType[] {readme, paths, CLOSE} : new ButtonType[] {readme, CLOSE});
        dialog.getDialogPane().setPrefWidth(560);
        dialog.showAndWait().ifPresent(b -> {
            if (b == readme) {
                openReadme();
            } else if (b == paths) {
                showToolPaths();
            }
        });
    }

    /**
     * What went wrong, the likely cause, the fix, and the last output lines to copy.
     *
     * @return false if another dialog is open: errors never stack up, the caller shows a toast instead
     */
    boolean showDiagnosis(ErrorDiagnostics.Diagnosis d, Runnable openLogs) {
        if (open > 0) {
            return false;
        }
        Dialog<ButtonType> dialog = new Dialog<>();
        frame(dialog, owner, d.title(), d.cause());
        Label fix = new Label(d.fix());
        fix.setWrapText(true);
        VBox content = new VBox(12, fix);
        if (!d.tail().isEmpty()) {
            TextArea details = new TextArea(String.join("\n", d.tail()));
            details.setEditable(false);
            details.setWrapText(true);
            details.setPrefRowCount(5);
            details.getStyleClass().add("mono");
            details.setAccessibleText("Last output lines");
            Button copy = new Button("Copy details", new FontIcon(Feather.COPY));
            copy.getStyleClass().add("btn-outline");
            copy.setOnAction(e -> {
                ClipboardContent c = new ClipboardContent();
                c.putString(d.title() + "\n" + details.getText());
                Clipboard.getSystemClipboard().setContent(c);
            });
            content.getChildren().addAll(details, copy);
        }
        ButtonType readme = new ButtonType("Open Drop/README.md");
        ButtonType logs = new ButtonType("Open logs");
        buttons(dialog, d.kind() == ErrorDiagnostics.Kind.MISSING_FILES ? new ButtonType[] {readme, logs, CLOSE}
                : new ButtonType[] {logs, CLOSE});
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setPrefWidth(600);
        dialog.setOnHidden(e -> {
            if (dialog.getResult() == readme) {
                openReadme();
            } else if (dialog.getResult() == logs) {
                openLogs.run();
            }
        });
        dialog.show(); // not showAndWait: this runs inside a status update
        return true;
    }

    /** Versions, credits and licenses (CLAUDE.md §15). */
    void showAbout() {
        Dialog<ButtonType> dialog = new Dialog<>();
        frame(dialog, owner, "scrcpy GUI " + APP_VERSION, "Controls scrcpy " + ScrcpyVersion.PINNED
                + ". This is an independent app, not the official scrcpy and not affiliated with its authors.");
        GridPane credits = new GridPane();
        credits.getStyleClass().add("credits");
        String[][] rows = {
                {"scrcpy", "Genymobile and Romain Vimont", "Apache-2.0"},
                {"JavaFX", "OpenJFX contributors", "GPL v2 with Classpath Exception"},
                {"AtlantaFX", "mkpaz", "MIT"},
                {"Ikonli", "Andres Almiray", "Apache-2.0"},
                {"Feather icons", "Cole Bemis", "MIT"},
                {"Inter (modified)", "The Inter Project Authors", "SIL OFL 1.1"},
                {"adbtop (inspiration)", "aabolfazl", "MIT"}};
        for (int i = 0; i < rows.length; i++) {
            for (int col = 0; col < 3; col++) {
                Label cell = new Label(rows[i][col]);
                cell.setMinWidth(Region.USE_PREF_SIZE);
                cell.getStyleClass().add(col == 0 ? "fact-value" : "fact-label");
                credits.add(cell, col, i);
            }
        }
        Optional<Path> license = ToolPaths.forThisPc().resolve(config.scrcpyDir()).stream()
                .flatMap(r -> Stream.of("LICENSE.txt", "LICENSE").map(r.scrcpyDir()::resolve)) // Windows, Linux release
                .filter(Files::isRegularFile).findFirst();
        Button scrcpyLicense = new Button("Open scrcpy's license", new FontIcon(Feather.EXTERNAL_LINK));
        scrcpyLicense.getStyleClass().add("btn-outline");
        scrcpyLicense.setDisable(license.isEmpty());
        scrcpyLicense.setOnAction(e -> open(license.orElseThrow(), log));
        dialog.getDialogPane().setContent(new VBox(16, credits, scrcpyLicense));
        dialog.getDialogPane().setPrefWidth(660);
        buttons(dialog, CLOSE);
        dialog.show();
    }

    /** Lets the user pick the scrcpy folder, validate it, and save it to the config. */
    public void showToolPaths() {
        Dialog<ButtonType> dialog = new Dialog<>();
        frame(dialog, owner, "Tool paths", "Folder that contains " + Os.current().exe("scrcpy") + " (scrcpy " + ScrcpyVersion.PINNED + ")");

        TextField folder = new TextField(config.scrcpyDir().map(Path::toString).orElse(""));
        folder.setPromptText("Empty: use Drop/, then the PATH");
        HBox.setHgrow(folder, Priority.ALWAYS);
        Button browse = new Button("Browse…", new FontIcon(Feather.FOLDER));
        browse.getStyleClass().add("btn-outline");
        browse.setMinWidth(Region.USE_PREF_SIZE);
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
        Button validate = new Button("Validate", new FontIcon(Feather.CHECK));
        validate.getStyleClass().add("btn-outline");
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
                    String where = text.isBlank() ? "the default search" : text.trim();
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
        buttons(dialog, save, ButtonType.CANCEL);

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

    /**
     * Where recordings and screenshots go (global, in config.properties). A blank field means the default folder.
     *
     * @param onSaved runs after a change was saved (the command preview shows the record path)
     */
    public void showSaveFolders(Runnable onSaved) {
        Dialog<ButtonType> dialog = new Dialog<>();
        frame(dialog, owner, "Save folders", "Where recordings and screenshots are saved");

        TextField recordings = folderField(config.recordDir(), AppConfig.defaultRecordDir());
        TextField screenshots = folderField(config.screenshotDir(), AppConfig.defaultScreenshotDir());
        ButtonType save = new ButtonType("Save", ButtonBar.ButtonData.OK_DONE);
        buttons(dialog, save, ButtonType.CANCEL);
        Label invalid = new Label("That isn't a valid folder path.");
        invalid.getStyleClass().add("danger");
        Runnable check = () -> {
            boolean bad = !validFolderText(recordings.getText()) || !validFolderText(screenshots.getText());
            invalid.setVisible(bad);
            dialog.getDialogPane().lookupButton(save).setDisable(bad);
        };
        recordings.textProperty().addListener((o, a, b) -> check.run());
        screenshots.textProperty().addListener((o, a, b) -> check.run());
        check.run();

        dialog.getDialogPane().setContent(new VBox(12,
                folderRow("Recordings", recordings, AppConfig.defaultRecordDir(), dialog),
                folderRow("Screenshots", screenshots, AppConfig.defaultScreenshotDir(), dialog), invalid,
                muted("Leave a field empty to use the default folder.")));
        dialog.getDialogPane().setPrefWidth(620);

        if (dialog.showAndWait().filter(b -> b == save).isEmpty()) {
            return;
        }
        config.recordDir(parse(recordings.getText()).orElse(null));
        config.screenshotDir(parse(screenshots.getText()).orElse(null));
        try {
            config.save();
            log.ok("Save folders: recordings in " + config.effectiveRecordDir() + ", screenshots in "
                    + config.effectiveScreenshotDir() + ".");
        } catch (UncheckedIOException ex) {
            log.error("Could not save settings: " + ex.getMessage());
        }
        onSaved.run();
    }

    private TextField folderField(Optional<Path> chosen, Path defaultDir) {
        TextField f = new TextField(chosen.map(Path::toString).orElse(""));
        f.setPromptText("Default: " + defaultDir);
        HBox.setHgrow(f, Priority.ALWAYS);
        return f;
    }

    private VBox folderRow(String title, TextField field, Path defaultDir, Dialog<?> dialog) {
        Button browse = new Button("Browse…", new FontIcon(Feather.FOLDER));
        browse.setAccessibleText("Browse for the " + title.toLowerCase() + " folder");
        browse.setOnAction(e -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle(title + " folder");
            parse(field.getText()).filter(Files::isDirectory).map(Path::toFile).ifPresent(chooser::setInitialDirectory);
            File picked = chooser.showDialog(dialog.getDialogPane().getScene().getWindow());
            if (picked != null) {
                field.setText(picked.getAbsolutePath());
            }
        });
        Button open = new Button("Open");
        open.setAccessibleText("Open the " + title.toLowerCase() + " folder");
        open.setOnAction(e -> openFolder(parse(field.getText()).orElse(defaultDir), log));
        for (Button b : List.of(browse, open)) {
            b.getStyleClass().add("btn-outline");
            b.setMinWidth(Region.USE_PREF_SIZE);
        }
        Label label = new Label(title);
        label.setLabelFor(field);
        field.setAccessibleText(title + " folder");
        return new VBox(4, label, new HBox(8, field, browse, open));
    }

    private static Label muted(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("text-muted");
        l.setWrapText(true);
        return l;
    }

    private static boolean validFolderText(String text) {
        return text == null || text.isBlank() || parse(text).isPresent();
    }

    /** Creates the folder if needed and opens it in the file manager. */
    static void openFolder(Path dir, LogPanel log) {
        Thread.ofVirtual().start(() -> {
            try {
                Files.createDirectories(dir);
            } catch (IOException e) {
                log.error("Could not create " + dir + ": " + e.getMessage());
                return;
            }
            open(dir, log);
        });
    }

    /** Opens a file or folder with its default app, off the FX thread (Desktop calls can block). */
    static void open(Path path, LogPanel log) {
        Thread.ofVirtual().start(() -> {
            try {
                if (Os.current() == Os.LINUX) {
                    openOnLinux(path, log);
                    return;
                }
                if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                    log.warn("Opening files isn't supported here: " + path);
                    return;
                }
                Desktop.getDesktop().open(path.toFile());
            } catch (Exception e) {
                log.error("Could not open " + path + ": " + e.getMessage());
            }
        });
    }

    /** xdg-open, because Java's Desktop is often unsupported or hangs beside JavaFX on Linux. */
    private static void openOnLinux(Path path, LogPanel log) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(openCommand(path)).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        // It may keep running as long as the opened app does; a failure shows up right away.
        if (p.waitFor(5, TimeUnit.SECONDS) && p.exitValue() != 0) {
            log.error("Could not open " + path + ": xdg-open exit code " + p.exitValue());
        }
    }

    static List<String> openCommand(Path path) {
        return List.of("xdg-open", path.toAbsolutePath().toString());
    }

    /** A typed folder is checked on its own (no fallback, so a wrong folder is reported); blank = default search. */
    private static Optional<ToolPaths.Resolved> resolveFor(String folderText) {
        ToolPaths paths = ToolPaths.forThisPc();
        return parse(folderText).map(paths::inFolder).orElseGet(() -> paths.resolve(Optional.empty()));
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
        open(readme.get(), log);
    }
}
