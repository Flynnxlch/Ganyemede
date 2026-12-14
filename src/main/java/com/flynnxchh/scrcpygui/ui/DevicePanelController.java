package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.theme.Styles;
import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpySession;
import java.util.function.Function;
import java.util.List;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.collections.ObservableList;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;

/** The device list on the left: custom cells, and keeps the selection by serial when the list is replaced. */
final class DevicePanelController {

    private final ListView<Device> list;

    /** @param sessionState session state per serial, so mirroring devices show "Running" */
    DevicePanelController(ListView<Device> list, Function<String, ScrcpySession.State> sessionState) {
        this.list = list;
        list.setCellFactory(v -> new DeviceCell(sessionState));
    }

    /** Selects {@code d} by serial (from the toolbar menu). */
    void select(Device d) {
        list.getItems().stream().filter(x -> x.serial().equals(d.serial())).findFirst()
                .ifPresent(x -> list.getSelectionModel().select(x));
    }

        /** Redraws the cells after a session state change. */
    void refreshCells() {
        list.refresh();
    }

    ReadOnlyObjectProperty<Device> selected() {
        return list.getSelectionModel().selectedItemProperty();
    }

    List<Device> devices() {
        return List.copyOf(list.getItems());
    }

    /** Live view of the list, for a window that stays open while phones come and go. */
    ObservableList<Device> liveDevices() {
        return list.getItems();
    }

    /** Replaces the list; the same serial stays selected, or the selection clears if it disconnected. */
    void setDevices(List<Device> devices) {
        Device before = list.getSelectionModel().getSelectedItem();
        list.getItems().setAll(devices);
        list.getSelectionModel().clearSelection();
        if (before != null) {
            for (int i = 0; i < devices.size(); i++) {
                if (devices.get(i).serial().equals(before.serial())) {
                    list.getSelectionModel().select(i);
                    break;
                }
            }
        }
    }

    private static final class DeviceCell extends ListCell<Device> {
        private final FontIcon icon = new FontIcon();
        private final Label name = new Label();
        private final Label serial = new Label();
        private final Label hint = new Label();
        private final Label badge = new Label();
        private final HBox root;
        private final Function<String, ScrcpySession.State> sessionState;

        DeviceCell(Function<String, ScrcpySession.State> sessionState) {
            this.sessionState = sessionState;
            serial.getStyleClass().addAll(Styles.TEXT_MUTED, Styles.TEXT_SMALL);
            name.getStyleClass().add(Styles.TEXT_BOLD);
            hint.getStyleClass().add("device-hint");
            hint.setWrapText(true);
            badge.getStyleClass().add("status-badge");
            VBox text = new VBox(2, name, serial, hint);
            HBox.setHgrow(text, Priority.ALWAYS);
            root = new HBox(10, icon, text, badge);
            root.setAlignment(Pos.CENTER_LEFT);
            setPrefWidth(0); // lets the cell follow the list width so the hint wraps instead of scrolling sideways
        }

        @Override
        protected void updateItem(Device d, boolean empty) {
            super.updateItem(d, empty);
            if (empty || d == null) {
                setGraphic(null);
                return;
            }
            icon.setIconLiteral(d.wifi() ? "fth-wifi" : "fth-link-2");
            name.setText(d.displayName());
            serial.setText(d.serial());
            boolean running = sessionState.apply(d.serial()) == ScrcpySession.State.RUNNING;
            badge.setText(running ? "Running" : d.state().label());
            badge.getStyleClass().removeIf(c -> c.startsWith("badge-"));
            badge.getStyleClass().add(running ? "badge-success" : d.state().badgeClass());
            String h = d.state() == DeviceState.DEVICE ? "" : d.state().hint().orElse("");
            hint.setText(h);
            hint.setVisible(!h.isEmpty());
            hint.setManaged(!h.isEmpty());
            setAccessibleText(d.displayName() + ", " + badge.getText() + (h.isEmpty() ? "" : ". " + h));
            setGraphic(root);
        }
    }
}
