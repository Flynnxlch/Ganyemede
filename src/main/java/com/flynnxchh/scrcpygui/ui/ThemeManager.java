package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.theme.PrimerDark;
import atlantafx.base.theme.PrimerLight;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.settings.Theme;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.stream.Stream;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.text.Font;

/**
 * Applies the theme saved in {@link AppConfig} and toggles it: AtlantaFX Primer, then this app's tokens
 * ({@code theme-*.css}), then {@code components.css} and {@code layout.css}. Dialogs, popups and menus copy the main
 * scene's stylesheets from JavaFX itself, so only that scene is attached.
 */
public final class ThemeManager {

    private static final System.Logger LOG = System.getLogger(ThemeManager.class.getName());
    private static final String BASE = "/com/flynnxchh/scrcpygui/";
    /**
     * Inter 4.1 with its {@code tnum} feature made the default, because JavaFX can't turn OpenType features on:
     * every digit has the same width. Each weight is its own family, since JavaFX ignores weight 500.
     */
    static final List<String> FONTS = List.of("InterTabular-Regular.ttf", "InterTabular-Medium.ttf");

    private final AppConfig config;
    private Scene scene; // null until attach()

    public ThemeManager(AppConfig config) {
        this.config = config;
    }

    /** Registers the bundled fonts. Call once, before any window is shown. */
    public static void loadFonts() {
        for (String f : FONTS) {
            try (InputStream in = ThemeManager.class.getResourceAsStream(BASE + "fonts/" + f)) {
                if (in == null || Font.loadFont(in, 14) == null) {
                    LOG.log(System.Logger.Level.WARNING, "Could not load " + f + "; using the system font.");
                }
            } catch (IOException e) {
                LOG.log(System.Logger.Level.WARNING, "Could not load " + f + ": " + e);
            }
        }
    }

    /** Styles {@code scene} now and on every later theme change. */
    public void attach(Scene scene) {
        this.scene = scene;
        apply(config.theme());
    }

    public void applySaved() {
        apply(config.theme());
    }

    /** Switches light ↔ dark and saves the choice. Throws UncheckedIOException if saving fails. */
    public void toggle() {
        config.theme(config.theme() == Theme.LIGHT ? Theme.DARK : Theme.LIGHT);
        apply(config.theme());
        config.save();
    }

    /** This app's stylesheets in load order. */
    static List<String> stylesheets(Theme theme) {
        return Stream.of(theme == Theme.DARK ? "theme-dark" : "theme-light", "components", "layout")
                .map(n -> ThemeManager.class.getResource(BASE + "css/" + n + ".css").toExternalForm()).toList();
    }

    private void apply(Theme theme) {
        Application.setUserAgentStylesheet(theme == Theme.DARK
                ? new PrimerDark().getUserAgentStylesheet()
                : new PrimerLight().getUserAgentStylesheet());
        if (scene != null) {
            scene.getStylesheets().setAll(stylesheets(theme));
        }
    }
}
