package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.adb.Device;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.AccessibleRole;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;

/** One device in the device manager. Kept for as long as its serial is listed and only ever updated in place. */
final class DeviceRow extends HBox {

    /** What a row can do; each receives the row's current device. */
    record Actions(Consumer<Device> startOrStop, Consumer<Device> settings, Function<Device, List<MenuItem>> more) {
    }

    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");

    private final Label name = new Label();
    private final Label subtitle = new Label();
    private final Label hint = new Label();
    private final StatusText status = new StatusText();
    private final FontIcon mainIcon = new FontIcon("fth-play");
    private final Button main = iconButton(mainIcon, "Start mirroring");
    private Device device;

    DeviceRow(Device d, Actions actions) {
        getStyleClass().add("device-row");
        setAccessibleRole(AccessibleRole.LIST_ITEM);
        setFocusTraversable(true);

        FontIcon glyph = new FontIcon(connectionIcon(d));
        glyph.getStyleClass().add("device-type-glyph");
        StackPane corner = new StackPane(glyph);
        corner.getStyleClass().add("device-type-corner");
        corner.setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
        StackPane.setAlignment(corner, Pos.BOTTOM_RIGHT);
        StackPane tile = new StackPane(new FontIcon("fth-smartphone"), corner);
        tile.getStyleClass().add("device-type-tile");

        name.getStyleClass().add("row-title");
        subtitle.getStyleClass().add("row-subtitle");
        hint.getStyleClass().add("device-hint");
        VBox text = new VBox(name, subtitle, hint);
        text.setAlignment(Pos.CENTER_LEFT);
        text.setMinWidth(0); // long names end in "…" instead of pushing the buttons out
        HBox.setHgrow(text, Priority.ALWAYS);

        Label connection = new Label(d.wifi() ? "Wi-Fi" : "USB");
        connection.getStyleClass().add("connection-pill");
        connection.setMinWidth(USE_PREF_SIZE);
        HBox statusBox = new HBox(status);
        statusBox.getStyleClass().add("row-status");

        Button settings = iconButton(new FontIcon("fth-settings"), "Settings for this device");
        Button more = iconButton(new FontIcon("fth-more-vertical"), "More actions");
        main.setOnAction(e -> actions.startOrStop().accept(device));
        settings.setOnAction(e -> actions.settings().accept(device));
        more.setOnAction(e -> {
            ContextMenu menu = new ContextMenu(); // built per click, so it always fits the current state
            menu.getItems().setAll(actions.more().apply(device));
            menu.show(more, Side.BOTTOM, 0, 4);
        });
        HBox buttons = new HBox(main, settings, more);
        buttons.getStyleClass().add("row-actions");
        getChildren().setAll(tile, text, connection, statusBox, buttons);
    }

    static String connectionIcon(Device d) {
        return d.wifi() ? "fth-wifi" : "fth-link-2"; // Feather has no USB icon
    }

    private static Button iconButton(FontIcon icon, String text) {
        Button b = new Button(null, icon);
        b.getStyleClass().add("btn-icon");
        b.setTooltip(new Tooltip(text));
        b.setAccessibleText(text);
        return b;
    }

    Device device() {
        return device;
    }

    /** @param canStart false disables Start (Stop always works) */
    void update(Device d, DeviceStatus s, boolean canStart, boolean selected) {
        device = d;
        name.setText(d.displayName());
        List<String> facts = new ArrayList<>();
        d.androidRelease().ifPresent(v -> facts.add("Android " + v));
        d.sdkInt().ifPresent(v -> facts.add("API " + v)); // no serial: Wi-Fi ones are long and mean nothing to people
        subtitle.setText(String.join(" · ", facts));
        subtitle.setVisible(!facts.isEmpty());
        subtitle.setManaged(!facts.isEmpty());
        String h = d.state().hint().orElse("");
        hint.setText(h);
        hint.setVisible(!h.isEmpty());
        hint.setManaged(!h.isEmpty());
        status.show(d.serial(), s.tone(), s.text());
        showStartOrStop(main, mainIcon, s);
        main.setDisable(!s.showStop() && !s.waiting() && !canStart);
        pseudoClassStateChanged(SELECTED, selected);
        setAccessibleText(d.displayName() + ", " + (d.wifi() ? "Wi-Fi" : "USB") + ", " + s.text()
                + (h.isEmpty() ? "" : ". " + h) + (selected ? ", selected" : ""));
    }

    private static void showStartOrStop(Button b, FontIcon icon, DeviceStatus s) {
        icon.setIconLiteral(s.showStop() ? "fth-square" : "fth-play");
        String text = s.showStop() ? "Stop mirroring" : "Start mirroring";
        b.getTooltip().setText(text);
        b.setAccessibleText(text);
        setPending(b, s.waiting());
    }

    /** The "working on it" look. Not disabled: that would throw the keyboard focus to another button. */
    static void setPending(Button b, boolean pending) {
        b.getStyleClass().remove("pending");
        if (pending) {
            b.getStyleClass().add("pending");
        }
    }
}
