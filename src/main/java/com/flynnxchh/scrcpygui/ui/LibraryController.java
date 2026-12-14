package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.util.MediaLibrary;
import com.flynnxchh.scrcpygui.util.MediaLibrary.MediaFile;
import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;

/** The Library page: the files in the recordings and screenshots folders. */
public class LibraryController {

    /** shortcut: only the newest files get a tile (each holds a preview image); use a GridView-like control for more. */
    static final int MAX_TILES = 100;
    private static final double PREVIEW_WIDTH = 188;
    private static final double PREVIEW_HEIGHT = 110;
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("d MMM yyyy HH:mm").withZone(ZoneId.systemDefault());

    @FXML private SegmentedControl kind;
    @FXML private Label count;
    @FXML private Button openFolder;
    @FXML private FlowPane grid;
    @FXML private VBox empty;
    @FXML private Label emptyTitle;
    @FXML private Label emptyText;

    private final Map<MediaFile, Node> tiles = new HashMap<>(); // reused, so previews aren't loaded again
    private AppConfig config;
    private LogPanel log;
    private int scan; // the latest scan; results of older ones are dropped

    void init(AppConfig appConfig, LogPanel logPanel) {
        config = appConfig;
        log = logPanel;
        kind.selectedIndexProperty().addListener((o, a, b) -> reload());
        openFolder.setOnAction(e -> Dialogs.openFolder(folder(), log));
    }

    private boolean recordings() {
        return kind.selectedIndexProperty().get() == 0;
    }

    private Path folder() {
        return recordings() ? config.effectiveRecordDir() : config.effectiveScreenshotDir();
    }

    /** Scans the folder again on a virtual thread. Call when the page opens or a file was saved. */
    void reload() {
        int id = ++scan;
        boolean video = recordings();
        Path dir = folder();
        Thread.ofVirtual().start(() -> {
            List<MediaFile> files;
            try {
                files = MediaLibrary.scan(dir, video ? MediaLibrary.RECORDINGS : MediaLibrary.SCREENSHOTS);
            } catch (IOException | RuntimeException e) {
                log.warn("Could not read " + dir + ": " + e);
                files = List.of();
            }
            List<MediaFile> found = files;
            Platform.runLater(() -> {
                if (id == scan) {
                    show(found, video, dir);
                }
            });
        });
    }

    private void show(List<MediaFile> files, boolean video, Path dir) {
        List<MediaFile> newest = files.subList(0, Math.min(files.size(), MAX_TILES));
        tiles.keySet().retainAll(newest);
        grid.getChildren().setAll(newest.stream().map(f -> tiles.computeIfAbsent(f, k -> tile(f, video))).toList());
        count.setText(files.size() > MAX_TILES ? "Newest " + MAX_TILES + " of " + files.size()
                : files.size() == 1 ? "1 file" : files.size() + " files");
        empty.setVisible(files.isEmpty());
        emptyTitle.setText(video ? "No recordings yet" : "No screenshots yet");
        emptyText.setText((video ? "Turn on Record under Quick actions, then start mirroring."
                : "Press the camera button under Quick actions.") + "\nFolder: " + dir);
    }

    private Node tile(MediaFile f, boolean video) {
        StackPane preview = new StackPane(new FontIcon(video ? "fth-film" : "fth-image"));
        preview.getStyleClass().add("media-preview");
        preview.setMinSize(PREVIEW_WIDTH, PREVIEW_HEIGHT);
        preview.setMaxSize(PREVIEW_WIDTH, PREVIEW_HEIGHT);
        if (!video) {
            // Loaded in the background, scaled down while decoding so a full-size photo never stays in memory.
            ImageView view = new ImageView(new Image(f.path().toUri().toString(), PREVIEW_WIDTH * 2,
                    PREVIEW_HEIGHT * 2, true, true, true));
            view.setFitWidth(PREVIEW_WIDTH);
            view.setFitHeight(PREVIEW_HEIGHT);
            view.setPreserveRatio(true);
            preview.getChildren().add(view);
        }
        String name = f.path().getFileName().toString();
        Label title = new Label(name);
        title.getStyleClass().add("media-name");
        title.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS); // the end has the time, which tells files apart
        title.setTooltip(new Tooltip(name));
        Label size = new Label(MediaLibrary.size(f.size()));
        Label date = new Label(DATE.format(f.modified()));
        size.getStyleClass().add("row-subtitle");
        date.getStyleClass().add("row-subtitle");
        VBox facts = new VBox(size, date);
        HBox.setHgrow(facts, Priority.ALWAYS);
        String action = video ? "Play" : "Open";
        Button open = new Button(null, new FontIcon(video ? "fth-play" : "fth-external-link"));
        open.getStyleClass().add("btn-icon");
        open.setTooltip(new Tooltip(action));
        open.setAccessibleText(action + " " + name);
        open.setOnAction(e -> Dialogs.open(f.path(), log));
        HBox footer = new HBox(8, facts, open);
        footer.setAlignment(Pos.CENTER_LEFT);
        VBox tile = new VBox(8, preview, title, footer);
        tile.getStyleClass().addAll("tile", "media-tile");
        tile.setMaxWidth(PREVIEW_WIDTH + 24);
        return tile;
    }
}
