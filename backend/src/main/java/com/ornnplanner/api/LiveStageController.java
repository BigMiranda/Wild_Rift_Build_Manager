package com.ornnplanner.api;

import com.ornnplanner.arena.draft.PhoneMirrorService;
import com.ornnplanner.live.ChatService;
import com.ornnplanner.live.ObsLinkService;
import com.ornnplanner.live.PhoneScreenService;
import com.ornnplanner.live.RecordingService;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * The stream's studio (local only, docs/ao-vivo-estudio.md): the phone's screen, what OBS does, the recordings and the chat.
 * Everything that acts takes a JSON body, which another site open in the browser cannot send here.
 */
@RestController
@RequestMapping("/api/aovivo")
@Profile("!" + PublicMode.PROFILE)
public class LiveStageController {

    private final PhoneScreenService screen;
    private final PhoneMirrorService mirror;
    private final ObsLinkService obs;
    private final RecordingService recordings;
    private final ChatService chat;

    public LiveStageController(PhoneScreenService screen, PhoneMirrorService mirror, ObsLinkService obs, RecordingService recordings, ChatService chat) {
        this.screen = screen;
        this.mirror = mirror;
        this.obs = obs;
        this.recordings = recordings;
        this.chat = chat;
    }

    @GetMapping("/tela")
    public PhoneScreenService.State screen() {
        return screen.state();
    }

    /** {ligado} turns it on or off; the rest are its settings (qualidade, som, somNoCelular, comLive). */
    @PostMapping("/tela")
    public PhoneScreenService.State screen(@RequestBody Map<String, Object> body) {
        Object on = body.remove("ligado");
        body.keySet().retainAll(List.of("qualidade", "som", "somNoCelular", "comLive"));
        if (!body.isEmpty()) {
            screen.settings(body);
        }
        if (Boolean.TRUE.equals(on)) {
            mirror.stop();        // one picture of the phone at a time
        }
        return on == null ? screen.state() : Boolean.TRUE.equals(on) ? screen.start() : screen.stop();
    }

    /** The picture and the sound as they come (frontend phoneStream.js), while the page is open. */
    @GetMapping("/tela/imagem")
    public void picture(@RequestParam(defaultValue = "false") boolean som, HttpServletResponse out) throws IOException {
        out.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        out.setHeader("Cache-Control", "no-store");
        try {
            screen.watch(som).writeTo(out.getOutputStream());
        } catch (IOException closed) {
            // the page was closed
        }
    }

    /** The user's touches on the picture, in order. */
    @PostMapping("/tela/toque")
    public void touch(@RequestBody List<PhoneScreenService.Touch> touches) throws IOException {
        try {
            if (!screen.touch(touches)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "O celular não está na tela.");
            }
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @PostMapping("/tela/botao")
    public void press(@RequestBody Map<String, String> body) throws IOException {
        try {
            if (!screen.press(String.valueOf(body.get("qual")))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "O celular não está na tela.");
            }
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** What the phone shows now, for the reader (tools/aovivo): 204 = the app is not showing it. */
    @GetMapping(value = "/tela/quadro", produces = MediaType.IMAGE_JPEG_VALUE)
    public ResponseEntity<byte[]> frame() throws InterruptedException {
        byte[] jpeg = screen.picture();
        return jpeg == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(jpeg);
    }

    @PostMapping(value = "/tela/quadro", consumes = MediaType.IMAGE_JPEG_VALUE)
    public void frame(@RequestBody byte[] jpeg) {
        screen.drawn(jpeg);
    }

    // ------------------------------------------------------------------ OBS and the recordings

    @GetMapping("/obs")
    public ObsLinkService.State obs() {
        return obs.state();
    }

    /** What OBS does, told by its own small page (#/obs/controle). */
    @PostMapping("/obs")
    public void obs(@RequestBody Map<String, Object> now) {
        obs.told(now);
    }

    /** Another of OBS's scenes on air ({nome}), by the user's click. */
    @PostMapping("/obs/cena")
    public void scene(@RequestBody Map<String, String> body) {
        if (!obs.go(String.valueOf(body.get("nome")))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "O OBS não trocou de cena: confira se a página de controle está nele e se a cena ainda existe.");
        }
    }

    /** The orders that page obeys: {ordem: gravar | parar | cena, nome}. */
    @GetMapping("/obs/ordens")
    public SseEmitter orders() {
        return obs.follow();
    }

    @GetMapping("/gravacoes")
    public RecordingService.State recordings() {
        return recordings.state();
    }

    /** {ligado, pasta}. */
    @PostMapping("/gravacoes")
    public RecordingService.State recordings(@RequestBody Map<String, Object> body) {
        try {
            return recordings.change(body);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** A match's video, by parts as the player asks. */
    @GetMapping("/gravacoes/{id}/video")
    public ResponseEntity<Resource> video(@PathVariable long id) {
        java.nio.file.Path file = recordings.video(id);
        if (file == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "O vídeo não está mais na pasta.");
        }
        // most players only try a Matroska file when it is called by a name they know
        boolean mp4 = file.toString().toLowerCase().matches(".*\\.(mp4|m4v|mov)");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(mp4 ? "video/mp4" : "video/webm")).body(new FileSystemResource(file));
    }

    // ------------------------------------------------------------------ the chat

    @GetMapping("/chat")
    public ChatService.State chat() {
        return chat.state();
    }

    /** {ligado, twitch, youtube, limpo}. */
    @PostMapping("/chat")
    public ChatService.State chat(@RequestBody Map<String, Object> body) {
        try {
            return chat.change(body);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @GetMapping("/chat/mensagens")
    public SseEmitter messages() {
        return chat.follow();
    }
}
