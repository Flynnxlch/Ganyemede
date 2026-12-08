package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import java.util.ArrayList;
import java.util.List;
import javafx.scene.control.Label;

/** The center card: details of the selected device. Phase 3 adds the session status. */
final class SessionPanelController {

    static final String XIAOMI_TIP = "Xiaomi / Redmi / POCO: also turn on \"USB debugging (Security settings)\" "
            + "in Developer options, or the mouse and keyboard won't control the phone.";

    private final Label title;
    private final Label badge;
    private final Label model;
    private final Label serial;
    private final Label android;
    private final Label hint;

    SessionPanelController(Label title, Label badge, Label model, Label serial, Label android, Label hint) {
        this.title = title;
        this.badge = badge;
        this.model = model;
        this.serial = serial;
        this.android = android;
        this.hint = hint;
    }

    /** @param d the selected device, or null for none */
    void show(Device d) {
        badge.getStyleClass().removeIf(c -> c.startsWith("badge-"));
        if (d == null) {
            title.setText("No device selected");
            badge.setText("Idle");
            model.setText("—");
            serial.setText("—");
            android.setText("—");
            setHint(List.of());
            return;
        }
        title.setText(d.displayName());
        badge.setText(d.state().label());
        badge.getStyleClass().add(d.state().badgeClass());
        model.setText(d.manufacturer().map(m -> m + " ").orElse("")
                + d.model().map(m -> m.replace('_', ' ')).orElse("—"));
        serial.setText(d.serial() + (d.wifi() ? " (Wi-Fi)" : " (USB)"));
        android.setText(androidText(d));

        List<String> hints = new ArrayList<>();
        if (d.state() != DeviceState.DEVICE) {
            d.state().hint().ifPresent(hints::add);
        }
        if (d.isXiaomiFamily()) {
            hints.add(XIAOMI_TIP);
        }
        setHint(hints);
    }

    private static String androidText(Device d) {
        if (d.androidRelease().isPresent() && d.sdkInt().isPresent()) {
            return d.androidRelease().get() + " (API " + d.sdkInt().getAsInt() + ")";
        }
        if (d.sdkInt().isPresent()) {
            return "API " + d.sdkInt().getAsInt();
        }
        return d.androidRelease().orElse("—");
    }

    private void setHint(List<String> lines) {
        hint.setText(String.join("\n", lines));
        hint.setVisible(!lines.isEmpty());
        hint.setManaged(!lines.isEmpty());
    }
}
