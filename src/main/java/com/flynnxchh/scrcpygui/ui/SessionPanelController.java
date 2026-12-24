package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpySession;
import com.flynnxchh.scrcpygui.settings.Preset;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** The selected device card: facts, hints, a summary of the settings, and Start/Stop. */
public class SessionPanelController {

    static final String XIAOMI_TIP = "Xiaomi / Redmi / POCO: also turn on \"USB debugging (Security settings)\" "
            + "in Developer options, or the mouse and keyboard won't control the phone.";

    @FXML private VBox card;
    @FXML private StackPane none;
    @FXML private Label title;
    @FXML private StatusText status;
    @FXML private Label recording;
    @FXML private Label model;
    @FXML private Label android;
    @FXML private Label app;
    @FXML private Label connection;
    @FXML private Label hint;
    @FXML private Label summary;
    @FXML private Label summaryCaption;
    @FXML private Button main;

    void init(Runnable onStartOrStop) {
        main.setOnAction(e -> onStartOrStop.run());
    }

    void showNone() {
        card.setVisible(false);
        none.setVisible(true);
    }

    /** @param unapplied the settings shown aren't applied yet */
    void show(Device d, DeviceStatus s, ScrcpySession.Status session, boolean canStart, ScrcpyOptions o, Preset preset,
              boolean unapplied) {
        none.setVisible(false);
        card.setVisible(true);
        title.setText(d.displayName());
        status.show(d.serial(), s.tone(), s.text());
        model.setText(d.manufacturer().map(m -> m + " ").orElse("")
                + d.model().map(m -> m.replace('_', ' ')).orElse("—"));
        android.setText(androidText(d));
        connection.setText(d.wifi() ? "Wi-Fi" : "USB");
        setHint(hints(d, session));
        summary.setText(summary(o));
        summaryCaption.setText((preset == Preset.CUSTOM ? "Custom" : preset.label() + " preset")
                + (unapplied ? " · not applied yet" : ""));

        main.setText(s.showStop() ? "Stop" : "Start mirroring");
        main.getStyleClass().removeAll("btn-primary", "btn-danger-outline");
        main.getStyleClass().add(s.showStop() ? "btn-danger-outline" : "btn-primary");
        DeviceRow.setPending(main, s.waiting());
        main.setDisable(!s.showStop() && !s.waiting() && !canStart);
    }

    /** The app on the phone's screen, known only while the performance monitor runs. */
    void showApp(String name) {
        app.setText(name);
    }

    /** @param elapsed e.g. {@code 01:05}; null when the device isn't recording */
    void showRecording(String elapsed) {
        recording.setVisible(elapsed != null);
        recording.setManaged(elapsed != null);
        recording.setText(elapsed == null ? "" : "Recording " + elapsed);
    }

    /** {@code 1920 · 60 fps · 8 Mbps}. */
    static String summary(ScrcpyOptions o) {
        boolean cameraSize = o.videoSource() == ScrcpyOptions.VideoSource.CAMERA && o.cameraSize().isPresent();
        String size = cameraSize ? o.cameraSize().get() : o.maxSize() == 0 ? "Native" : String.valueOf(o.maxSize());
        return size + " · " + (o.maxFps() == 0 ? "Any fps" : o.maxFps() + " fps") + " · " + o.videoBitRateM()
                + " Mbps";
    }

    private static List<String> hints(Device d, ScrcpySession.Status session) {
        List<String> hints = new ArrayList<>();
        if (session.state() == ScrcpySession.State.ERROR) {
            session.exit().ifPresent(e -> hints.add(e.message()));
            if (!session.tail().isEmpty()) {
                hints.add("Last output: " + session.tail().getLast());
            }
        }
        d.state().hint().ifPresent(hints::add);
        if (d.isXiaomiFamily()) {
            hints.add(XIAOMI_TIP);
        }
        return hints;
    }

    /** {@code 01:05}, or {@code 01:02:03} from one hour on. */
    static String elapsed(Duration d) {
        long t = Math.max(0, d.toSeconds());
        return t >= 3600 ? String.format("%02d:%02d:%02d", t / 3600, t / 60 % 60, t % 60)
                : String.format("%02d:%02d", t / 60, t % 60);
    }

    static String androidText(Device d) {
        OptionalInt sdk = d.sdkInt();
        if (d.androidRelease().isPresent()) {
            return d.androidRelease().get() + (sdk.isPresent() ? " · API " + sdk.getAsInt() : "");
        }
        return sdk.isPresent() ? "API " + sdk.getAsInt() : "—";
    }

    private void setHint(List<String> lines) {
        hint.setText(String.join("\n", lines));
        hint.setVisible(!lines.isEmpty());
        hint.setManaged(!lines.isEmpty());
    }
}
