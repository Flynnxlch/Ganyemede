package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.scrcpy.ScrcpyVersion;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.util.Os;
import com.flynnxchh.scrcpygui.util.ToolPaths;
import com.flynnxchh.scrcpygui.util.ToolValidator;
import java.io.File;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.DragEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.StackPane;
import javafx.stage.DirectoryChooser;

/** The Setup page: what the app needs, what was found, and a way to point it at the scrcpy folder. */
public class SetupController {

    private static final String DOWNLOAD = "https://github.com/Genymobile/scrcpy/releases/tag/v" + ScrcpyVersion.PINNED;

    @FXML private StackPane setupRoot;
    @FXML private Label setupJava;
    @FXML private StatusText setupJavaStatus;
    @FXML private Label setupScrcpy;
    @FXML private StatusText setupScrcpyStatus;
    @FXML private Label setupFiles;
    @FXML private StatusText setupFilesStatus;
    @FXML private Label setupAdb;
    @FXML private StatusText setupAdbStatus;
    @FXML private Label setupHint;
    @FXML private Button setupChoose;
    @FXML private Button setupDownload;
    @FXML private Button setupCheck;
    @FXML private Button setupSkip;
    @FXML private Button setupContinue;
    private ToolValidator validator;
    private AppConfig config;
    private Runnable onCheck = () -> { };

    @FXML
    private void initialize() {
        setupJava.setText(System.getProperty("java.home"));
        setupJavaStatus.show(this, StatusText.Tone.READY, "Ready"); // the launcher checked it, or this wouldn't run
        setupChoose.setOnAction(e -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("Choose the scrcpy folder");
            File picked = chooser.showDialog(setupRoot.getScene().getWindow());
            if (picked != null) {
                choose(picked.toPath());
            }
        });
        setupRoot.setOnDragOver(e -> {
            if (e.getDragboard().hasFiles()) {
                e.acceptTransferModes(TransferMode.COPY_OR_MOVE);
            }
            e.consume();
        });
        setupRoot.setOnDragDropped(this::dropped);
    }

    /**
     * @param checkAgain runs the app's full tool check, which reports back through {@link #show}
     * @param openUrl    opens the browser
     */
    void init(ToolValidator toolValidator, AppConfig appConfig, Runnable checkAgain, Consumer<String> openUrl,
              Runnable onClose) {
        validator = toolValidator;
        config = appConfig;
        onCheck = checkAgain;
        setupDownload.setOnAction(e -> openUrl.accept(DOWNLOAD));
        setupCheck.setOnAction(e -> {
            checking();
            checkAgain.run();
        });
        setupSkip.setOnAction(e -> onClose.run());
        setupContinue.setOnAction(e -> onClose.run());
    }

    private void dropped(DragEvent e) {
        List<File> files = e.getDragboard().getFiles();
        e.setDropCompleted(!files.isEmpty());
        e.consume();
        if (!files.isEmpty()) {
            choose(files.getFirst().toPath());
        }
    }

    /** Checks a folder and keeps it only if everything in it works. A file inside the folder is fine too. */
    void choose(Path picked) {
        String name = picked.getFileName() == null ? "" : picked.getFileName().toString().toLowerCase(Locale.ROOT);
        if (Files.isRegularFile(picked) && (name.endsWith(".zip") || name.endsWith(".gz"))) {
            setupHint.setText("Extract that file first, then choose the folder it was extracted into.");
            return;
        }
        Path folder = Files.isRegularFile(picked) ? picked.getParent() : picked;
        checking();
        Thread.ofVirtual().start(() -> {
            Optional<ToolPaths.Resolved> found = ToolPaths.forThisPc().inFolder(folder);
            ToolValidator.Result r = validator.validate(found, config);
            Platform.runLater(() -> {
                show(r);
                if (found.isEmpty()) {
                    setupHint.setText("There is no " + Os.current().exe("scrcpy") + " in " + folder
                            + ". Choose the folder the whole download was extracted into.");
                } else if (r.ok()) {
                    config.scrcpyDir(folder);
                    try {
                        config.save();
                    } catch (UncheckedIOException e) {
                        setupHint.setText("The folder works, but it could not be saved for the next start: "
                                + e.getMessage());
                    }
                    onCheck.run();
                }
            });
        });
    }

    private void checking() {
        setupHint.setText("Checking…");
    }

    void show(ToolValidator.Result r) {
        boolean found = r.scrcpyFound();
        boolean complete = r.missingFiles().isEmpty();
        setupScrcpy.setText(found ? r.versionLine().map(v -> v + " · ").orElse("") + r.scrcpyDir().get()
                : "Not found");
        if (!found) {
            setupScrcpyStatus.show(this, StatusText.Tone.ERROR, "Missing");
        } else if (r.versionLine().isPresent() || !complete) { // incomplete: it's there, but wasn't started
            setupScrcpyStatus.show(this, StatusText.Tone.READY, complete ? "Ready" : "Found");
        } else {
            setupScrcpyStatus.show(this, StatusText.Tone.ERROR, "Not working");
        }
        setupFiles.setText(!found ? "Come with scrcpy" : complete ? "All there"
                : "Missing: " + String.join(", ", r.missingFiles()));
        waitingOr(setupFilesStatus, found, complete, "Missing");
        setupAdb.setText(!found ? "Comes with scrcpy" : r.adbOk() ? MainController.adbVersion(r.adbVersionOutput())
                : "Did not start");
        waitingOr(setupAdbStatus, found, r.adbOk(), "Not working");
        setupHint.setText(r.ok() ? r.warnings().isEmpty() ? "Everything is ready." : String.join("\n", r.warnings())
                : !complete ? "Some files are missing. Extract the whole scrcpy download again, then choose that folder."
                : found ? String.join("\n", r.problems())
                : "Download scrcpy " + ScrcpyVersion.PINNED + ", extract all of it anywhere you like, then drop the "
                        + "folder here or choose it.");
        setupContinue.setDisable(!r.ok());
        setupSkip.setVisible(!r.ok());
    }

    private void waitingOr(StatusText view, boolean found, boolean ok, String bad) {
        view.show(this, !found ? StatusText.Tone.MUTED : ok ? StatusText.Tone.READY : StatusText.Tone.ERROR,
                !found ? "Waiting" : ok ? "Ready" : bad);
    }

    void focus() {
        (setupContinue.isDisabled() ? setupChoose : setupContinue).requestFocus();
    }
}
