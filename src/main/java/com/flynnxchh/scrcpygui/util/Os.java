package com.flynnxchh.scrcpygui.util;

/** The operating system. The only class that reads {@code os.name}; pass a value in to test another system's rules. */
public enum Os {
    WINDOWS, LINUX, OTHER;

    private static final Os CURRENT = from(System.getProperty("os.name", ""));

    public static Os current() {
        return CURRENT;
    }

    static Os from(String osName) {
        return osName.startsWith("Windows") ? WINDOWS : osName.startsWith("Linux") ? LINUX : OTHER;
    }

    /** File name of a program here: {@code adb} is {@code adb.exe} on Windows. */
    public String exe(String program) {
        return this == WINDOWS ? program + ".exe" : program;
    }
}
