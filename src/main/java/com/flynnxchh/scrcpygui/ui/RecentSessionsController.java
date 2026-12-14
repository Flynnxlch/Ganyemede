package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.scrcpy.ScrcpyLauncher.HistoryEntry;
import java.util.List;
import javafx.fxml.FXML;
import javafx.scene.control.Hyperlink;
import javafx.scene.layout.VBox;

/** The recent sessions card, newest first. */
public class RecentSessionsController {

    @FXML private SessionList list;
    @FXML private VBox empty;
    @FXML private Hyperlink logs;

    void init(Runnable onLogs) {
        logs.setOnAction(e -> onLogs.run());
    }

    void show(List<HistoryEntry> history) {
        list.show(history);
        empty.setVisible(history.isEmpty());
    }
}
