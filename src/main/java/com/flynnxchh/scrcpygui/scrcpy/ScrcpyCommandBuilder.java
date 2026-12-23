package com.flynnxchh.scrcpygui.scrcpy;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.AudioCodec;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.AudioSource;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.CaptureOrientation;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.GamepadMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.KeyboardMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.MouseMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.TextInputMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoCodec;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoSource;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The only place settings become scrcpy flags (CLAUDE.md §8, §10). Pure: no I/O. A flag is left out whenever the
 * setting equals scrcpy 5.0.1's default, so the command shows only what the user changed.
 */
public final class ScrcpyCommandBuilder {

    private ScrcpyCommandBuilder() {
    }

    /** The full command, {@code scrcpyExe} first. Pass it as-is to ProcessBuilder: nothing is quoted. */
    public static List<String> build(Path scrcpyExe, Device device, ScrcpyOptions o) {
        List<String> a = new ArrayList<>();
        a.add(scrcpyExe.toString());
        a.add("--serial=" + device.serial());
        a.add("--window-title=" + windowTitle(device));

        boolean camera = o.videoSource() == VideoSource.CAMERA;
        // §10: in camera mode, --max-size and --camera-size both pick the camera size, so the explicit one wins.
        if (o.maxSize() > 0 && !(camera && o.cameraSize().isPresent())) {
            a.add("--max-size=" + o.maxSize());
        }
        if (o.maxFps() > 0) {
            a.add("--max-fps=" + o.maxFps());
        }
        if (o.videoBitRateM() > 0 && o.videoBitRateM() != ScrcpyOptions.DEFAULT_VIDEO_BIT_RATE_M) {
            a.add("--video-bit-rate=" + o.videoBitRateM() + "M");
        }
        if (o.videoCodec() != VideoCodec.H264) {
            a.add("--video-codec=" + o.videoCodec().flag());
        }
        o.videoEncoder().ifPresent(e -> a.add("--video-encoder=" + e));
        if (camera) {
            a.add("--video-source=camera");
            o.cameraFacing().ifPresent(f -> a.add("--camera-facing=" + f.flag()));
            o.cameraSize().ifPresent(s -> a.add("--camera-size=" + s));
            if (o.cameraFps() > 0) {
                a.add("--camera-fps=" + o.cameraFps());
            }
        } else if (o.displayId() > 0) {
            a.add("--display-id=" + o.displayId());
        }
        if (o.orientationLock() || o.orientation() != CaptureOrientation.DEG_0) {
            a.add("--capture-orientation=" + (o.orientationLock() ? "@" : "") + o.orientation().flag());
        }

        if (!o.audioEnabled()) {
            a.add("--no-audio");
        } else {
            if (o.audioSource() != AudioSource.OUTPUT) {
                a.add("--audio-source=" + o.audioSource().flag());
            }
            if (o.audioCodec() != AudioCodec.OPUS) {
                a.add("--audio-codec=" + o.audioCodec().flag());
            }
            if (o.audioBitRateK() > 0 && o.audioBitRateK() != ScrcpyOptions.DEFAULT_AUDIO_BIT_RATE_K) {
                a.add("--audio-bit-rate=" + o.audioBitRateK() + "K");
            }
        }

        if (!o.control()) {
            a.add("--no-control"); // already blocks all input, so the input flags would mean nothing
        } else {
            if (o.keyboard() != KeyboardMode.AUTOMATIC) {
                a.add("--keyboard=" + o.keyboard().flag());
            }
            if (o.mouse() != MouseMode.AUTOMATIC) {
                a.add("--mouse=" + o.mouse().flag());
            }
            if (o.gamepad() != GamepadMode.AUTOMATIC) {
                a.add("--gamepad=" + o.gamepad().flag());
            }
            flag(a, o.textInput() == TextInputMode.PREFER_TEXT, "--prefer-text");
            flag(a, o.textInput() == TextInputMode.RAW_KEY_EVENTS, "--raw-key-events");
            flag(a, !o.clipboardAutosync(), "--no-clipboard-autosync");
            flag(a, o.legacyPaste(), "--legacy-paste");
        }
        flag(a, o.stayAwake(), "--stay-awake");
        flag(a, o.showTouches(), "--show-touches");
        flag(a, o.turnScreenOff(), "--turn-screen-off");
        flag(a, o.powerOffOnClose(), "--power-off-on-close");
        flag(a, o.alwaysOnTop(), "--always-on-top");
        flag(a, o.fullscreen(), "--fullscreen");
        flag(a, o.borderless(), "--window-borderless");
        o.windowX().ifPresent(x -> a.add("--window-x=" + x));
        o.windowY().ifPresent(y -> a.add("--window-y=" + y));
        if (o.windowWidth() > 0) {
            a.add("--window-width=" + o.windowWidth());
        }
        if (o.windowHeight() > 0) {
            a.add("--window-height=" + o.windowHeight());
        }

        boolean noWindow = o.recordFile().isPresent() && o.recordWithoutWindow();
        flag(a, o.printFps() && !noWindow, "--print-fps"); // scrcpy warns that it has no effect without a window

        o.recordFile().ifPresent(file -> {
            a.add("--record=" + file);
            String ext = "." + o.recordFormat().flag();
            if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(ext)) {
                a.add("--record-format=" + o.recordFormat().flag());
            }
            if (noWindow) {
                // --no-window alone still plays the audio on the PC (§10).
                a.add("--no-window");
                a.add("--no-playback");
            }
        });
        return a;
    }

    /** {@code Model (serial)}, or just the serial when the model is unknown (no "serial (serial)"). */
    static String windowTitle(Device d) {
        return d.model().isPresent() ? d.displayName() + " (" + d.serial() + ")" : d.serial();
    }

    /** One line for the command preview. Arguments with spaces are quoted for reading only, never for running. */
    public static String preview(List<String> command) {
        return command.stream()
                .map(s -> s.isEmpty() || s.contains(" ") ? "\"" + s + "\"" : s)
                .collect(Collectors.joining(" "));
    }

    private static void flag(List<String> a, boolean on, String flag) {
        if (on) {
            a.add(flag);
        }
    }
}
