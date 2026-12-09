package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpySession;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import javafx.scene.control.Label;

/** The center card: details of the selected device and its scrcpy session status. */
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

    /**
     * @param d  the selected device, or null for none
     * @param st its session status; shown unless the device itself is unusable and nothing is running
     */
    void show(Device d, ScrcpySession.Status st) {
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
        boolean deviceUnusable = d.state() != DeviceState.DEVICE && !st.state().active();
        badge.setText(deviceUnusable ? d.state().label() : st.state().label());
        badge.getStyleClass().add(deviceUnusable ? d.state().badgeClass() : badgeClass(st.state()));
        model.setText(d.manufacturer().map(m -> m + " ").orElse("")
                + d.model().map(m -> m.replace('_', ' ')).orElse("—"));
        serial.setText(d.serial() + (d.wifi() ? " (Wi-Fi)" : " (USB)"));
        android.setText(androidText(d));

        List<String> hints = new ArrayList<>();
        if (st.state() == ScrcpySession.State.ERROR) {
            st.exit().ifPresent(e -> hints.add(e.message()));
            if (!st.tail().isEmpty()) {
                hints.add("Last output: " + st.tail().get(st.tail().size() - 1));
            }
        }
        if (d.state() != DeviceState.DEVICE) {
            d.state().hint().ifPresent(hints::add);
        }
        if (d.isXiaomiFamily()) {
            hints.add(XIAOMI_TIP);
        }
        setHint(hints);
    }

    /** {@code 01:05}, or {@code 01:02:03} from one hour on. */
    static String elapsed(Duration d) {
        long t = Math.max(0, d.toSeconds());
        return t >= 3600 ? String.format("%02d:%02d:%02d", t / 3600, t / 60 % 60, t % 60)
                : String.format("%02d:%02d", t / 60, t % 60);
    }

    static String badgeClass(ScrcpySession.State s) {
        return switch (s) {
            case RUNNING -> "badge-success";
            case STARTING -> "badge-warning";
            case ERROR -> "badge-danger";
            case IDLE, STOPPED -> "badge-neutral";
        };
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
