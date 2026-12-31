package com.ornnplanner.live;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What is known of OBS with no password: its own settings on this computer, and what its small page says. */
class ObsLinkTest {

    @TempDir
    Path dir;

    private ObsFiles.Recording read(String basic) throws Exception {
        Files.writeString(dir.resolve("user.ini"), "[General]\nPre=1\n[Basic]\nProfile=Sem nome\nProfileDir=Sem nome\n");
        Path p = Files.createDirectories(dir.resolve("basic").resolve("profiles").resolve("Sem nome"));
        Files.writeString(p.resolve("basic.ini"), "\uFEFF" + basic);
        return new ObsFiles(dir.toString()).recording();
    }

    @Test
    void theFolderAndTheFormatComeFromTheProfileInUse() throws Exception {
        assertNull(new ObsFiles(dir.toString()).recording(), "o OBS nunca rodou aqui");
        String both = "[Output]\nMode=%s\n[SimpleOutput]\nFilePath=C:\\\\Videos\\\\OBS\nRecFormat2=mkv\n[AdvOut]\nRecType=%s\nRecFilePath=D:\\\\Live\nRecFormat2=hybrid_mp4\n";
        ObsFiles.Recording simple = read(String.format(both, "Simple", "Standard"));
        assertEquals("C:\\Videos\\OBS mkv", simple.folder + " " + simple.format);
        ObsFiles.Recording advanced = read(String.format(both, "Advanced", "Standard"));
        assertEquals("D:\\Live hybrid_mp4", advanced.folder + " " + advanced.format);
        assertNull(read(String.format(both, "Advanced", "FFmpeg")));
    }

    @Test
    void anotherSceneOnlyByThePageWithPermissionAndOnlyOneThatExists() {
        ObsLinkService link = new ObsLinkService(null) {
            @Override
            public State state() {
                State s = new State();
                s.ligado = true;
                s.controla = allowed;
                s.cenas = List.of("Forja", "Forja mudo");
                return s;
            }
        };
        assertFalse(link.go("Forja mudo"), "ninguém ouvindo no OBS");
        link.follow();
        assertFalse(link.go("Forja mudo"), "sem permissão");
        allowed = true;
        assertTrue(link.go("Forja mudo"));
        assertFalse(link.go("Outra"));
    }

    private boolean allowed;

    @Test
    void thePageTellsTheScenes() {
        ObsLinkService link = new ObsLinkService(new PhoneScreenService(null, null, 1000) {
            @Override
            public synchronized void live(boolean on) {
                // no phone here
            }
        });
        link.told(Map.of("controla", true, "cena", "Forja", "cenas", List.of("Forja", 3, "Pausa")));
        assertEquals("Forja", link.state().cena);
        assertEquals(List.of("Forja", "Pausa"), link.state().cenas);
        link.told(Map.of("aoVivo", true));
        assertNull(link.state().cena);
    }
}
