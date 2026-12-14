package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpySession;
import com.flynnxchh.scrcpygui.ui.StatusText.Tone;

/**
 * What the dashboard says about one device (DESIGN-GUI.md §5.2, §3.6). A click shows its target state at once,
 * before adb or scrcpy answers.
 *
 * @param showStop the main button is Stop rather than Start
 * @param waiting  an action is under way: the button looks pending and ignores clicks
 */
record DeviceStatus(Tone tone, String text, boolean showStop, boolean waiting) {

    /** An action the user started that hasn't finished yet. */
    enum Pending {
        STARTING("Starting"), STOPPING("Stopping"), DISCONNECTING("Disconnecting");

        private final String text;

        Pending(String text) {
            this.text = text;
        }
    }

    /**
     * @param pending null when no action is under way
     * @param failed  an action failed a moment ago
     */
    static DeviceStatus of(Device d, ScrcpySession.State session, Pending pending, boolean failed) {
        if (pending != null) {
            return new DeviceStatus(Tone.BUSY, pending.text, pending == Pending.STARTING, true);
        }
        if (session == ScrcpySession.State.STARTING) {
            return new DeviceStatus(Tone.BUSY, Pending.STARTING.text, true, true);
        }
        if (session == ScrcpySession.State.RUNNING) {
            return new DeviceStatus(Tone.RUNNING, "Mirroring", true, false);
        }
        if (failed) {
            return new DeviceStatus(Tone.ERROR, "Error", false, false);
        }
        return switch (d.state()) {
            case DEVICE -> new DeviceStatus(Tone.READY, "Ready", false, false);
            case UNAUTHORIZED, NO_PERMISSIONS -> new DeviceStatus(Tone.ERROR, d.state().label(), false, false);
            case OFFLINE, UNKNOWN -> new DeviceStatus(Tone.BUSY, d.state().label(), false, false);
        };
    }

    /** The device list's search text, connection choice and state choice. */
    record Filter(String query, Connection connection, State state) {

        /** Same order as the segments. */
        enum Connection { ALL, USB, WIFI }

        enum State {
            ALL("All devices"), READY("Ready"), RUNNING("Mirroring"), ATTENTION("Needs attention");

            final String label;

            State(String label) {
                this.label = label;
            }
        }

        boolean matches(Device d, DeviceStatus s) {
            boolean connected = switch (connection) {
                case ALL -> true;
                case USB -> !d.wifi();
                case WIFI -> d.wifi();
            };
            boolean inState = switch (state) {
                case ALL -> true;
                case READY -> d.state() == DeviceState.DEVICE && !s.showStop();
                case RUNNING -> s.showStop();
                case ATTENTION -> d.state() != DeviceState.DEVICE || s.tone() == Tone.ERROR;
            };
            String q = query.strip().toLowerCase();
            return connected && inState
                    && (d.displayName() + " " + d.serial()).toLowerCase().contains(q);
        }
    }
}
