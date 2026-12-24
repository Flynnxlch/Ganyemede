package com.flynnxchh.scrcpygui.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.settings.Theme;
import com.flynnxchh.scrcpygui.ui.StatusText.Tone;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Paint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The Phase 6B controls on the real JavaFX toolkit; no window is shown. */
class ComponentsTest {

    @BeforeAll
    static void startToolkit() {
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyRunning) {
            // another test class started it
        }
        Platform.setImplicitExit(false);
    }

    @AfterEach
    void motionOn() throws Exception {
        fx(() -> Motion.setReduced(false));
    }

    private interface Body {
        void run() throws Exception;
    }

    /** Runs {@code body} on the FX thread and rethrows its failure here. */
    private static void fx(Body body) throws Exception {
        CompletableFuture<Void> done = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                body.run();
                done.complete(null);
            } catch (Throwable t) {
                done.completeExceptionally(t);
            }
        });
        done.get(10, TimeUnit.SECONDS);
    }

    private static Scene scene(Parent node, Theme theme) {
        Scene s = new Scene(new StackPane(node));
        s.getStylesheets().setAll(ThemeManager.stylesheets(theme));
        s.getRoot().applyCss();
        return s;
    }

    private static Paint fill(StatusText s) {
        s.applyCss();
        return ((Label) s.lookup(".status-label")).getTextFill();
    }

    @Test
    void status_animatesOnlyARealChangeOfTheSameDevice() throws Exception {
        fx(() -> {
            StatusText s = new StatusText();
            scene(s, Theme.DARK);
            s.show("A", Tone.READY, "Ready");
            assertNull(s.animation(), "first status");
            s.show("B", Tone.ERROR, "Unauthorized");
            assertNull(s.animation(), "another device");
            s.show("B", Tone.ERROR, "Unauthorized");
            assertNull(s.animation(), "nothing changed");

            s.show("B", Tone.BUSY, "Starting");
            var running = s.animation();
            assertNotNull(running);
            assertTrue(running.getTotalDuration().toMillis() <= 260);
            s.show("B", Tone.BUSY, "Starting");
            assertEquals(running, s.animation(), "a refresh doesn't restart it");
            s.show("A", Tone.READY, "Ready");
            assertNull(s.animation(), "switching device cuts it");

            Motion.setReduced(true);
            s.show("A", Tone.RUNNING, "Mirroring");
            assertNull(s.animation(), "reduced motion");
        });
    }

    @Test
    void status_restsInTheToneColor_afterAnimating_interrupting_andThemeChange() throws Exception {
        StatusText s = new StatusText();
        StatusText reference = new StatusText(); // never animated
        Scene[] scenes = new Scene[2];
        fx(() -> {
            scenes[0] = scene(s, Theme.DARK);
            scenes[1] = scene(reference, Theme.DARK);
            s.show("A", Tone.READY, "Ready");
            s.show("A", Tone.BUSY, "Starting");
        });
        Thread.sleep(80);
        fx(() -> s.show("A", Tone.ERROR, "Error")); // interrupts the first change halfway
        Thread.sleep(600);
        fx(() -> {
            reference.show("A", Tone.ERROR, "Error");
            assertNull(s.animation());
            assertEquals(fill(reference), fill(s));
            Label label = (Label) s.lookup(".status-label");
            assertEquals(1, label.getOpacity());
            assertEquals(0, label.getTranslateY());
            assertEquals(0, s.lookup(".status-wash").getOpacity(), "no pill at rest");

            Paint dark = fill(s);
            for (Scene sc : scenes) {
                sc.getStylesheets().setAll(ThemeManager.stylesheets(Theme.LIGHT));
            }
            assertEquals(fill(reference), fill(s));
            assertNotEquals(dark, fill(s), "follows the theme after an animation set the color");
        });
    }

    @Test
    void tickMeter_fillsInProportion() throws Exception {
        fx(() -> {
            TickMeter m = new TickMeter();
            double[][] cases = {{0, 0}, {0.01, 1}, {0.25, 5}, {1, TickMeter.TICKS}, {2, TickMeter.TICKS}, {-1, 0}};
            for (double[] c : cases) {
                m.show(c[0], "x");
                assertEquals((int) c[1], m.lookupAll(".tick-on").size(), "level " + c[0]);
            }
            assertEquals(TickMeter.TICKS, m.lookupAll(".tick").size());
        });
    }

    @Test
    void pie_isInProportion_andNeverDrawnWithoutValues() throws Exception {
        fx(() -> {
            SharePie p = new SharePie();
            p.show(25, 25, 50);
            assertEquals(java.util.List.of(90.0, 90.0, 180.0), p.angles());
            p.show(0, 40, 60);
            assertEquals(java.util.List.of(0.0, 144.0, 216.0), p.angles());
            p.showMissing("Not available on this phone");
            assertEquals(java.util.List.of(0.0, 0.0, 0.0), p.angles());
        });
    }

    @Test
    void segmented_worksByKeyboard_andOneIsAlwaysSelected() throws Exception {
        fx(() -> {
            SegmentedControl c = new FXMLLoader().load(new ByteArrayInputStream(
                    "<?import com.flynnxchh.scrcpygui.ui.SegmentedControl?><SegmentedControl labels=\"All, USB, Wi-Fi\"/>"
                            .getBytes(StandardCharsets.UTF_8)));
            Scene scene = scene(new HBox(new Button("before"), c, new Button("after")), Theme.DARK);
            assertTrue(c.isFocusTraversable());
            c.requestFocus();
            press(c, KeyCode.RIGHT);
            assertEquals(1, c.selectedIndexProperty().get());
            press(c, KeyCode.RIGHT);
            assertEquals(2, c.selectedIndexProperty().get());
            assertEquals(c, scene.getFocusOwner(), "arrows don't move the focus away");
            assertEquals("Wi-Fi", c.getAccessibleText());
            c.getToggleGroup().selectToggle(null);
            assertTrue(c.getSegments().get(2).isSelected());
            press(c, KeyCode.TAB);
            assertEquals("after", ((Button) scene.getFocusOwner()).getText(), "Tab leaves the control");
            assertEquals(Motion.SEGMENT, c.getAnimationDuration());
            Motion.setReduced(true);
            assertEquals(0, c.getAnimationDuration().toMillis());
        });
    }

    private static void press(SegmentedControl c, KeyCode code) {
        c.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
    }

    @Test
    void toast_actionRunsOnceAndCloses_thenTextOnlyHidesTheLink() throws Exception {
        fx(() -> {
            Motion.setReduced(true);
            ToastHost host = new ToastHost();
            scene(host, Theme.DARK);
            var toast = host.lookup(".toast");
            assertFalse(toast.isVisible());

            int[] runs = {0};
            host.show("Screenshot saved", "Open folder", () -> runs[0]++);
            assertTrue(toast.isVisible());
            Hyperlink link = (Hyperlink) host.lookup(".hyperlink");
            assertEquals("Open folder", link.getText());
            link.fire();
            assertEquals(1, runs[0]);
            assertFalse(toast.isVisible());

            host.show("Settings saved");
            assertTrue(toast.isVisible());
            assertFalse(link.isVisible());
        });
    }

    @Test
    void toast_disappearsByItself_countedFromTheLatest() throws Exception {
        ToastHost host = new ToastHost();
        fx(() -> {
            scene(host, Theme.DARK);
            host.show("First");
        });
        Thread.sleep(2000);
        fx(() -> host.show("Second"));
        Thread.sleep(1500); // 3.5 s after the first, 1.5 s after the second
        fx(() -> assertTrue(host.lookup(".toast").isVisible()));
        Thread.sleep(2200);
        fx(() -> assertFalse(host.lookup(".toast").isVisible()));
    }
}
