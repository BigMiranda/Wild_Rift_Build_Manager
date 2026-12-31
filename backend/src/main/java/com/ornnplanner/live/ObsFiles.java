package com.ornnplanner.live;

import com.ornnplanner.publico.PublicMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Where OBS records and in which format, read from its own settings on this computer (docs/ao-vivo-estudio.md): nobody has to
 * type its password for that. Only read, never written, and only these two of its settings.
 */
@Component
@Profile("!" + PublicMode.PROFILE)
public class ObsFiles {

    public static final class Recording {
        public final String folder;
        /** mkv, mp4, hybrid_mp4...; null = not said. */
        public final String format;

        Recording(String folder, String format) {
            this.folder = folder;
            this.format = format;
        }
    }

    private final Path root;

    public ObsFiles(@Value("${planner.obs-settings:}") String dir) {
        String home = System.getenv("APPDATA");
        root = !dir.isBlank() ? Path.of(dir) : home == null ? null : Path.of(home, "obs-studio");
    }

    /** Of the profile in use; null = OBS never ran here, or records in a way of its own. */
    public Recording recording() {
        try {
            String profile = null;
            for (String f : new String[]{"user.ini", "global.ini"}) {     // the profile in use is in the first since OBS 31
                if (profile == null && root != null && Files.isRegularFile(root.resolve(f))) {
                    profile = ini(root.resolve(f)).get("Basic/ProfileDir");
                }
            }
            return profile == null ? null : of(ini(root.resolve("basic").resolve("profiles").resolve(profile).resolve("basic.ini")));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static Recording of(Map<String, String> p) {
        boolean advanced = "Advanced".equals(p.get("Output/Mode"));
        if (advanced && "FFmpeg".equals(p.get("AdvOut/RecType"))) {
            return null;
        }
        String folder = p.get(advanced ? "AdvOut/RecFilePath" : "SimpleOutput/FilePath");
        return folder == null || folder.isBlank() ? null : new Recording(folder, p.get(advanced ? "AdvOut/RecFormat2" : "SimpleOutput/RecFormat2"));
    }

    /** "Section/Key" -> value, a doubled bar as one. */
    private static Map<String, String> ini(Path file) throws IOException {
        Map<String, String> out = new HashMap<>();
        String section = "";
        for (String line : Files.readString(file, StandardCharsets.UTF_8).replace("\uFEFF", "").split("\\R")) {
            int eq = line.indexOf('=');
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length() - 1);
            } else if (eq > 0) {
                out.put(section + "/" + line.substring(0, eq).trim(), line.substring(eq + 1).trim().replace("\\\\", "\\"));
            }
        }
        return out;
    }
}
