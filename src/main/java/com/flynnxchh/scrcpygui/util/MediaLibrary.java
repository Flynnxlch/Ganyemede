package com.flynnxchh.scrcpygui.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/** Lists the recordings or screenshots in a folder. Reads the disk: never call on the FX thread. */
public final class MediaLibrary {

    public static final Set<String> RECORDINGS = Set.of("mp4", "mkv");
    public static final Set<String> SCREENSHOTS = Set.of("png");

    public record MediaFile(Path path, long size, Instant modified) {
    }

    private MediaLibrary() {
    }

    /** Files directly in {@code dir} with one of {@code extensions}, newest first. A missing folder has none. */
    public static List<MediaFile> scan(Path dir, Set<String> extensions) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<MediaFile> found = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path p : (Iterable<Path>) files::iterator) {
                String name = p.getFileName().toString();
                if (!extensions.contains(name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT))) {
                    continue;
                }
                try {
                    BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
                    if (a.isRegularFile()) {
                        found.add(new MediaFile(p, a.size(), a.lastModifiedTime().toInstant()));
                    }
                } catch (IOException e) {
                    // deleted while listing: leave it out
                }
            }
        }
        found.sort(Comparator.comparing(MediaFile::modified).reversed());
        return found;
    }

    /** {@code 12.4 MB}. */
    public static String size(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        double v = bytes / 1024.0;
        for (String unit : List.of("KB", "MB")) {
            if (v < 1024) {
                return String.format(Locale.ROOT, "%.1f %s", v, unit);
            }
            v /= 1024;
        }
        return String.format(Locale.ROOT, "%.1f GB", v);
    }
}
