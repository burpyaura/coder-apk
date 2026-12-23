package com.aissistant.app.ui.theme;

/**
 * Compile-time stub only. Not packaged in the APK.
 * Fields are NOT final and have NO initializers so that javac emits real
 * field reads instead of inlining stub constants into our classes.
 */
public final class AppTheme {
    public static final class ThemePalette {
        public boolean dark;
        public int bg;
        public int fg;
        public int fgStrong;
        public int muted;
        public int accent;
        public int onAccent;
        public int divider;
        public int border;
        public int surfaceElevated;
        public int drawer;
        public int accentBg;
        public int danger;
        public int ok;
        public int warn;
    }

    public enum AccentPreset {
        EMERALD, SLATE, INDIGO, AMBER, ROSE, VIOLET;
        public int color() { return 0; }
        public String id() { return ""; }
    }
}
