package com.flynnxchh.scrcpygui.adb;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * One line of {@code adb devices -l}, optionally enriched with getprop details.
 *
 * @param wifi       true for {@code host:port} and mDNS ({@code ._adb-tls-connect._tcp}) serials
 * @param model      from the {@code model:} token, replaced by {@code ro.product.model} once fetched
 * @param deviceName from the {@code device:} token
 */
public record Device(String serial, DeviceState state, boolean wifi, Optional<String> manufacturer,
                     Optional<String> model, Optional<String> product, Optional<String> deviceName,
                     Optional<String> androidRelease, OptionalInt sdkInt) {

    private static final Pattern XIAOMI = Pattern.compile("(?i)xiaomi|redmi|poco");

    /** A device as listed by {@code adb devices -l}, before any getprop details. */
    public static Device listed(String serial, DeviceState state, Optional<String> model, Optional<String> product,
                                Optional<String> deviceName) {
        return new Device(serial, state, isWifiSerial(serial), Optional.empty(), model, product, deviceName,
                Optional.empty(), OptionalInt.empty());
    }

    static boolean isWifiSerial(String serial) {
        return serial.contains("._adb-tls-connect._tcp") || serial.matches(".+:\\d+");
    }

    /** Copy with getprop values; a blank model keeps the one from {@code devices -l}. */
    public Device withDetails(Optional<String> manufacturer, Optional<String> model, Optional<String> release,
                              OptionalInt sdk) {
        return new Device(serial, state, wifi, manufacturer, model.or(() -> this.model), product, deviceName,
                release, sdk);
    }

    /** Model for display (devices -l writes spaces as underscores), or the serial if unknown. */
    public String displayName() {
        return model.map(m -> m.replace('_', ' ')).orElse(serial);
    }

    /** Xiaomi/Redmi/POCO need an extra developer option for input to work (§14). */
    public boolean isXiaomiFamily() {
        return Stream.of(manufacturer, model, product).flatMap(Optional::stream)
                .anyMatch(s -> XIAOMI.matcher(s).find());
    }
}
