package com.flynnxchh.scrcpygui.scrcpy;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.CameraFacing;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.GamepadMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.KeyboardMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.MouseMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoCodec;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoSource;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * What one device offers, from scrcpy's {@code --list-*} commands. Empty lists mean "unknown" (the query failed or
 * wasn't run), so the UI falls back to Automatic encoder and display 0.
 *
 * @param cameraSizes valid {@code WxH} sizes per camera id
 */
public record DeviceCapabilities(List<Encoder> encoders, List<Display> displays, List<Camera> cameras,
                                 Map<String, List<String>> cameraSizes) {

    public static final DeviceCapabilities EMPTY = new DeviceCapabilities(List.of(), List.of(), List.of(), Map.of());

    /** Audio forwarding needs Android 11 (scrcpy online docs, not --help). */
    public static final int MIN_AUDIO_SDK = 30;
    /** Camera mirroring needs Android 12 (--help: "Camera mirroring requires Android 12+"). */
    public static final int MIN_CAMERA_SDK = 31;

    public record Encoder(VideoCodec codec, String name) {
    }

    public record Display(int id, Optional<String> size) {
        @Override
        public String toString() {
            return id + size.map(s -> " (" + s + ")").orElse("");
        }
    }

    public record Camera(String id, String facing, String size) {
    }

    /** Video encoder names for {@code codec}, in the device's order. */
    public List<String> encoderNames(VideoCodec codec) {
        return encoders.stream().filter(e -> e.codec() == codec).map(Encoder::name).toList();
    }

    /**
     * Sizes of the cameras with that facing (all cameras when empty), device order, no duplicates. scrcpy picks the
     * first camera with the facing, but a size valid on any of them is the best a dropdown can offer.
     */
    public List<String> cameraSizes(Optional<CameraFacing> facing) {
        return cameras.stream()
                .filter(c -> facing.isEmpty() || c.facing().equalsIgnoreCase(facing.get().flag()))
                .flatMap(c -> cameraSizes.getOrDefault(c.id(), List.of()).stream())
                .distinct()
                .toList();
    }

    /** Unknown SDK = allowed: we'd rather let scrcpy try than block a phone we couldn't query. */
    public static boolean audioAllowed(OptionalInt sdk) {
        return sdk.isEmpty() || sdk.getAsInt() >= MIN_AUDIO_SDK;
    }

    public static boolean cameraAllowed(OptionalInt sdk) {
        return sdk.isEmpty() || sdk.getAsInt() >= MIN_CAMERA_SDK;
    }

    /** {@link #gate(ScrcpyOptions, OptionalInt)}, plus AOA input back to Automatic over Wi-Fi: it only works on USB. */
    public static ScrcpyOptions gate(ScrcpyOptions o, Device d) {
        ScrcpyOptions g = gate(o, d.sdkInt());
        if (!d.wifi()) {
            return g;
        }
        ScrcpyOptions.Builder b = g.toBuilder();
        if (g.keyboard() == KeyboardMode.AOA) {
            b.keyboard(KeyboardMode.AUTOMATIC);
        }
        if (g.mouse() == MouseMode.AOA) {
            b.mouse(MouseMode.AUTOMATIC);
        }
        if (g.gamepad() == GamepadMode.AOA) {
            b.gamepad(GamepadMode.AUTOMATIC);
        }
        return b.build();
    }

    /** {@code o} with what the device can't do turned off, so the preview and the launch use the same command. */
    public static ScrcpyOptions gate(ScrcpyOptions o, OptionalInt sdk) {
        ScrcpyOptions.Builder b = o.toBuilder();
        if (!audioAllowed(sdk)) {
            b.audioEnabled(false);
        }
        if (!cameraAllowed(sdk)) {
            b.videoSource(VideoSource.DISPLAY);
        }
        return b.build();
    }
}
