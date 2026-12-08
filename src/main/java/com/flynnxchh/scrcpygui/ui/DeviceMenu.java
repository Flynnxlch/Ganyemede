package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.theme.Styles;
import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpySession;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;
import org.kordamp.ikonli.javafx.FontIcon;

/**
 * Toolbar dropdown in the style of the macOS Wi-Fi menu: a compact look at up to two devices, "Add device", and
 * "Show all devices", which opens the full device list.
 */
final class DeviceMenu {

    static final int COMPACT_COUNT = 2;

    /**
     * @param addDevice null while the tools aren't ready (the item is then disabled)
     */
    record Actions(Consumer<Device> select, Runnable addDevice, Runnable toggleDeviceList) {
    }

    private final Popup popup = new Popup();
    private final VBox box = new VBox(2);

    DeviceMenu() {
        popup.setAutoHide(true);
        popup.setHideOnEscape(true);
        box.getStyleClass().add("device-menu");
        // A popup has its own scene, so it doesn't inherit the main window's stylesheet.
        box.getStylesheets().add(DeviceMenu.class.getResource("/com/flynnxchh/scrcpygui/styles.css").toExternalForm());
        popup.getContent().add(box);
    }

    /** The devices worth a glance: mirroring ones, then the selected one, then usable ones; list order otherwise. */
    static List<Device> compact(List<Device> devices, Device selected,
                                Function<String, ScrcpySession.State> sessionState) {
        Comparator<Device> order = Comparator
                .comparing((Device d) -> !sessionState.apply(d.serial()).active())
                .thenComparing(d -> selected == null || !d.serial().equals(selected.serial()))
                .thenComparing(d -> d.state() != DeviceState.DEVICE);
        return devices.stream().sorted(order).limit(COMPACT_COUNT).toList(); // sorted() is stable
    }

    /** Rebuilds the content and shows it under {@code anchor}. */
    void show(Button anchor, List<Device> devices, Device selected,
              Function<String, ScrcpySession.State> sessionState, boolean listShown, Actions actions) {
        box.getChildren().clear();

        Label title = new Label("Devices");
        title.getStyleClass().add(Styles.TEXT_BOLD);
        Label count = new Label(devices.isEmpty() ? "" : devices.size() + " connected");
        count.getStyleClass().addAll(Styles.TEXT_MUTED, Styles.TEXT_SMALL);
        HBox header = new HBox(title, spacer(), count);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("device-menu-header");
        box.getChildren().addAll(header, separator());

        if (devices.isEmpty()) {
            Label none = new Label("No devices connected");
            none.getStyleClass().addAll(Styles.TEXT_MUTED, "device-menu-empty");
            box.getChildren().add(none);
        } else {
            box.getChildren().add(sectionLabel(devices.size() > COMPACT_COUNT ? "Recent" : "Connected"));
            for (Device d : compact(devices, selected, sessionState)) {
                boolean isSelected = selected != null && selected.serial().equals(d.serial());
                box.getChildren().add(deviceRow(d, isSelected, sessionState.apply(d.serial()), actions.select()));
            }
        }

        box.getChildren().add(separator());
        Button add = item("mdal-add", "Add device over Wi-Fi…", null, actions.addDevice());
        add.setDisable(actions.addDevice() == null);
        String listText = listShown ? "Hide device list"
                : devices.size() > COMPACT_COUNT ? "Show all devices (" + devices.size() + ")" : "Show device list";
        box.getChildren().addAll(add,
                item("mdal-list", listText, listShown ? "mdal-chevron_left" : "mdal-chevron_right",
                        actions.toggleDeviceList()));

        Bounds b = anchor.localToScreen(anchor.getBoundsInLocal());
        popup.show(anchor, b.getMinX(), b.getMaxY() + 4);
        box.getChildren().stream().filter(n -> n instanceof Button && !n.isDisabled()).findFirst()
                .ifPresent(Node::requestFocus); // keyboard users can arrow/tab through the rows
    }

    private Button deviceRow(Device d, boolean isSelected, ScrcpySession.State session, Consumer<Device> select) {
        FontIcon icon = new FontIcon(d.wifi() ? "mdmz-wifi" : "mdmz-usb");
        StackPane circle = new StackPane(icon);
        circle.getStyleClass().add("device-menu-icon");
        if (isSelected || session == ScrcpySession.State.RUNNING) {
            circle.getStyleClass().add("active"); // like the filled blue circle of the joined network
        }

        Label name = new Label(d.displayName());
        name.getStyleClass().add(Styles.TEXT_BOLD);
        String status = session.active() ? session.label()
                : d.state() == DeviceState.DEVICE ? "Connected" : d.state().label();
        Label sub = new Label((d.wifi() ? "Wi-Fi" : "USB") + " · " + status);
        sub.getStyleClass().addAll(Styles.TEXT_MUTED, Styles.TEXT_SMALL);
        VBox text = new VBox(0, name, sub);
        HBox.setHgrow(text, Priority.ALWAYS);

        HBox row = new HBox(10, circle, text);
        row.setAlignment(Pos.CENTER_LEFT);
        if (isSelected) {
            FontIcon check = new FontIcon("mdal-check");
            check.getStyleClass().add("device-menu-check");
            row.getChildren().add(check);
        }
        Button b = rowButton(row, () -> select.accept(d));
        b.setAccessibleText(d.displayName() + ", " + sub.getText() + (isSelected ? ", selected" : ""));
        return b;
    }

    private Button item(String iconLiteral, String text, String trailingIcon, Runnable action) {
        FontIcon icon = new FontIcon(iconLiteral);
        StackPane slot = new StackPane(icon);
        slot.getStyleClass().add("device-menu-item-icon");
        HBox row = new HBox(10, slot, new Label(text), spacer());
        row.setAlignment(Pos.CENTER_LEFT);
        if (trailingIcon != null) {
            row.getChildren().add(new FontIcon(trailingIcon));
        }
        Button b = rowButton(row, action);
        b.setAccessibleText(text);
        return b;
    }

    private Button rowButton(HBox content, Runnable action) {
        Button b = new Button();
        b.setGraphic(content);
        b.getStyleClass().add("device-menu-item");
        b.setMaxWidth(Double.MAX_VALUE);
        b.setAlignment(Pos.CENTER_LEFT);
        content.prefWidthProperty().bind(b.widthProperty().subtract(16)); // fill the row so trailing icons align
        b.setOnAction(e -> {
            popup.hide();
            if (action != null) {
                action.run();
            }
        });
        return b;
    }

    private static Label sectionLabel(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("device-menu-section");
        return l;
    }

    private static Separator separator() {
        Separator s = new Separator();
        s.getStyleClass().add("device-menu-separator");
        return s;
    }

    private static Pane spacer() {
        Pane p = new Pane();
        HBox.setHgrow(p, Priority.ALWAYS);
        return p;
    }
}
