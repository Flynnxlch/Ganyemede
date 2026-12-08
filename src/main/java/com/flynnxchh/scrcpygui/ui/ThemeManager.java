package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.theme.PrimerDark;
import atlantafx.base.theme.PrimerLight;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.settings.Theme;
import javafx.application.Application;

/** Applies the AtlantaFX Primer theme saved in {@link AppConfig} and toggles it. */
public final class ThemeManager {

    private final AppConfig config;

    public ThemeManager(AppConfig config) {
        this.config = config;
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

    private static void apply(Theme theme) {
        Application.setUserAgentStylesheet(theme == Theme.DARK
                ? new PrimerDark().getUserAgentStylesheet()
                : new PrimerLight().getUserAgentStylesheet());
    }
}
