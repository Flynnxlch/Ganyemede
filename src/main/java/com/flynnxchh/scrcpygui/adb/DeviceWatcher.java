package com.flynnxchh.scrcpygui.adb;

import com.flynnxchh.scrcpygui.util.LogSink;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Polls {@code adb devices -l} every {@link #INTERVAL} and publishes the list only when it changed.
 * All polls run one at a time on a single virtual thread, so the fields below need no locking.
 * Logs only what the user cares about: devices appearing/disappearing/changing state, and errors (once).
 */
public final class DeviceWatcher {

    private static final System.Logger LOG = System.getLogger(DeviceWatcher.class.getName());
    static final Duration INTERVAL = Duration.ofMillis(1500);

    private final AdbService adb;
    private final LogSink log;
    private final Executor ui;
    private final Consumer<List<Device>> publish;
    private final Consumer<String> onError;
    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().name("device-watcher").factory());

    private final Map<String, Device> details = new HashMap<>(); // getprop results, only for DEVICE-state serials
    private List<Device> published; // null until the first successful poll
    private String lastError;
    private volatile boolean stopped;

    /**
     * @param ui      runs {@code publish} on the UI thread ({@code Platform::runLater} in the app)
     * @param publish receives each changed device list
     */
    public DeviceWatcher(AdbService adb, LogSink log, Executor ui, Consumer<List<Device>> publish) {
        this(adb, log, ui, publish, error -> { });
    }

    /** @param onError also receives each newly logged adb error, through {@code ui} */
    public DeviceWatcher(AdbService adb, LogSink log, Executor ui, Consumer<List<Device>> publish,
                         Consumer<String> onError) {
        this.onError = onError;
        this.adb = adb;
        this.log = log;
        this.ui = ui;
        this.publish = publish;
    }

    /** Starts polling now and then every {@link #INTERVAL} after each poll finishes (so polls never overlap). */
    public void start() {
        scheduler.scheduleWithFixedDelay(this::safePoll, 0, INTERVAL.toMillis(), TimeUnit.MILLISECONDS);
    }

    /** Polls as soon as the current poll (if any) finishes. */
    public void refreshNow() {
        try {
            scheduler.execute(this::safePoll);
        } catch (RejectedExecutionException e) {
            // stopped: nothing to refresh
        }
    }

    /** Stops polling; a list already queued for the UI is dropped. Safe from any thread, more than once. */
    public void stop() {
        stopped = true;
        scheduler.shutdownNow();
    }

    private void safePoll() {
        try {
            pollOnce();
        } catch (RuntimeException e) {
            // An exception would silently cancel scheduleWithFixedDelay, so never let one escape.
            reportError("Device polling failed: " + e);
        }
    }

    /** One poll cycle. Package-visible so tests can drive it without timers. */
    void pollOnce() {
        if (stopped) {
            return;
        }
        List<Device> listed;
        try {
            listed = adb.listDevices();
        } catch (AdbException e) {
            reportError(e.getMessage());
            return;
        }
        if (lastError != null) {
            log.ok("adb is responding again.");
            lastError = null;
        }

        Set<String> ready = listed.stream().filter(d -> d.state() == DeviceState.DEVICE)
                .map(Device::serial).collect(Collectors.toSet());
        details.keySet().retainAll(ready); // evict disconnected / no longer authorized devices
        List<Device> now = listed.stream().map(this::withDetails).toList();

        if (!now.equals(published)) {
            logChanges(published == null ? List.of() : published, now);
            published = now;
            ui.execute(() -> {
                if (!stopped) {
                    publish.accept(now);
                }
            });
        }
    }

    /** getprop runs once per connection; a failure isn't cached, so the next poll retries. */
    private Device withDetails(Device d) {
        if (d.state() != DeviceState.DEVICE) {
            return d;
        }
        Device cached = details.get(d.serial());
        if (cached != null) {
            return cached;
        }
        try {
            Device rich = adb.fetchDetails(d);
            details.put(d.serial(), rich);
            return rich;
        } catch (AdbException e) {
            LOG.log(System.Logger.Level.DEBUG, "getprop failed for " + d.serial() + ": " + e.getMessage());
            return d;
        }
    }

    private void logChanges(List<Device> before, List<Device> after) {
        Map<String, Device> old = before.stream().collect(Collectors.toMap(Device::serial, d -> d, (a, b) -> a));
        for (Device d : after) {
            Device prev = old.remove(d.serial());
            if (prev == null || prev.state() != d.state()) {
                String what = (prev == null ? "Device found: " : "Device changed: ") + d.displayName()
                        + " (" + d.serial() + ", " + (d.wifi() ? "Wi-Fi" : "USB") + ") is " + d.state().label();
                if (d.state() == DeviceState.DEVICE) {
                    log.ok(what + ".");
                } else {
                    log.warn(what + ". " + d.state().hint().orElse(""));
                }
            }
        }
        old.values().forEach(d -> log.info("Device disconnected: " + d.displayName() + " (" + d.serial() + ")."));
    }

    private void reportError(String message) {
        if (!Objects.equals(message, lastError)) {
            log.error(message);
            lastError = message;
            ui.execute(() -> {
                if (!stopped) {
                    onError.accept(message);
                }
            });
        }
    }
}
