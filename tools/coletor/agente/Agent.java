package wrbm;

import android.graphics.PixelFormat;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;
import android.view.Surface;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.DataOutputStream;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.zip.Deflater;

/**
 * The collector's hand on the phone: started by adb (app_process, the shell's own permissions, as `screencap` and
 * `input` have), it keeps the screen as a stream of frames and answers one collector on the PC through a socket.
 *
 * <p>It does what the adb commands did (a screenshot, a tap, a swipe) without starting a process for each, and it waits
 * by looking: a screen is taken when it stopped changing, not after a guessed time. It reads nothing of the game but
 * its pixels. It never taps while another window has the focus, and it exits when the collector disconnects.
 *
 * <p>One request per line, words separated by spaces; every answer is a line of `key=value` words, then `bytes=N,N...`:
 * the sizes of the image's bands of rows (RGB, each row the difference to the row above, deflated). See motor.py for the other side.
 */
public final class Agent {
    private static final int THRESHOLD = 28;   // a pixel changed: the same measure the collector always used

    private static final int HOLD = 24;        // ms of a tap: a frame and a half, so the game always sees it

    private final String game;
    private int width, height;
    private ImageReader reader;
    private VirtualDisplay display;
    private final Handler frames;
    private final Object lock = new Object();
    private Image latest;
    private long latestAt;      // when the latest frame arrived (uptime ms)
    private long count;
    private volatile String focus = "";
    private volatile long focusAt;
    private byte[] base;        // the luma of the reference frame
    private int[] skip = {0, 0, 0, 0};   // a box that is always moving (the glow under the open tab): never a change
    private boolean halted;     // a touch was refused: the ones already asked for are refused too, until "seguir"
    private int[] tip;          // where the last tooltip was: the next one waits for it to be gone
    private final ExecutorService packer = Executors.newFixedThreadPool(4);
    private final LinkedBlockingQueue<Answer> answers = new LinkedBlockingQueue<>();

    private Agent(String game) {
        this.game = game;
        HandlerThread t = new HandlerThread("frames");
        t.start();
        frames = new Handler(t.getLooper());
    }

    public static void main(String[] args) throws Exception {
        Looper.prepareMainLooper();
        String name = args[0];
        Agent a = new Agent(args[1]);
        LocalServerSocket server = new LocalServerSocket(name);
        System.out.println("pronto");
        // nobody came: leave (a collector that died before connecting)
        Thread alone = new Thread(() -> {
            try {
                Thread.sleep(20000);   // not SystemClock.sleep, which goes on after an interrupt
                System.exit(3);
            } catch (InterruptedException connected) {
                // the collector is here
            }
        });
        alone.setDaemon(true);
        alone.start();
        LocalSocket s = server.accept();
        alone.interrupt();
        server.close();
        int code = 0;
        try {
            a.serve(s);
        } catch (Throwable e) {
            e.printStackTrace();
            code = 1;
        }
        System.exit(code);
    }

    // ---------- the screen ----------

    private static int[] screenSize() throws Exception {
        Class<?> g = Class.forName("android.hardware.display.DisplayManagerGlobal");
        Object dm = g.getMethod("getInstance").invoke(null);
        Object info = g.getMethod("getDisplayInfo", int.class).invoke(dm, 0);
        return new int[]{info.getClass().getField("logicalWidth").getInt(info), info.getClass().getField("logicalHeight").getInt(info)};
    }

    /** The mirror of the main display, at its size; made again when the phone turns. */
    private void open() throws Exception {
        int[] s = screenSize();
        if (display != null && s[0] == width && s[1] == height) {
            return;
        }
        synchronized (lock) {
            if (latest != null) {
                latest.close();
                latest = null;
            }
            if (display != null) {
                display.release();
                reader.close();
            }
            width = s[0];
            height = s[1];
            base = null;
        }
        reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3);
        reader.setOnImageAvailableListener(r -> {
            synchronized (lock) {
                Image i;
                try {
                    i = r.acquireLatestImage();
                } catch (IllegalStateException e) {
                    return;
                }
                if (i == null) {
                    return;
                }
                if (r != reader) {
                    i.close();
                    return;
                }
                if (latest != null) {
                    latest.close();
                }
                latest = i;
                latestAt = SystemClock.uptimeMillis();
                count++;
                lock.notifyAll();
            }
        }, frames);
        Method m = Class.forName("android.hardware.display.DisplayManager")
                .getMethod("createVirtualDisplay", String.class, int.class, int.class, int.class, Surface.class);
        display = (VirtualDisplay) m.invoke(null, "wrbm-coletor", width, height, 0, reader.getSurface());
        synchronized (lock) {
            long until = SystemClock.uptimeMillis() + 3000;
            while (latest == null && SystemClock.uptimeMillis() < until) {
                lock.wait(100);
            }
            if (latest == null) {
                throw new IllegalStateException("nenhum quadro da tela chegou");
            }
        }
    }

    /** Waits (holding the lock) for a frame that arrived after `n` frames; false when none came by `until`. */
    private boolean next(long n, long until) throws InterruptedException {
        while (count <= n) {
            long left = until - SystemClock.uptimeMillis();
            if (left <= 0) {
                return false;
            }
            lock.wait(left);
        }
        return true;
    }

    /** The luma of a box, one pixel in `step` each way, from the latest frame (the lock is held). */
    private byte[] luma(int x0, int y0, int x1, int y1, int step) {
        Image.Plane p = latest.getPlanes()[0];
        ByteBuffer b = p.getBuffer();
        int stride = p.getRowStride();
        int w = (x1 - x0 + step - 1) / step, h = (y1 - y0 + step - 1) / step;
        byte[] out = new byte[w * h];
        byte[] row = new byte[(x1 - x0) * 4];
        int k = 0;
        for (int y = y0; y < y1; y += step) {
            b.position(y * stride + x0 * 4);
            b.get(row, 0, row.length);
            for (int x = 0; x < row.length; x += 4 * step) {
                out[k++] = (byte) (((row[x] & 255) * 77 + (row[x + 1] & 255) * 150 + (row[x + 2] & 255) * 29) >> 8);
            }
            if (y >= skip[1] && y < skip[3]) {
                for (int x = Math.max(0, (skip[0] - x0) / step); x < w && x0 + x * step < skip[2]; x++) {
                    out[k - w + x] = 0;
                }
            }
        }
        return out;
    }

    private static int changed(byte[] a, byte[] b) {
        int n = 0;
        for (int i = 0; i < a.length; i++) {
            int d = (a[i] & 255) - (b[i] & 255);
            if (d > THRESHOLD || d < -THRESHOLD) {
                n++;
            }
        }
        return n;
    }

    private byte[] pixels(int x0, int y0, int x1, int y1) {
        Image.Plane p = latest.getPlanes()[0];
        ByteBuffer b = p.getBuffer();
        int stride = p.getRowStride();
        int w = x1 - x0;
        byte[] out = new byte[w * (y1 - y0) * 3];
        byte[] row = new byte[w * 4];
        int k = 0;
        for (int y = y0; y < y1; y++) {
            b.position(y * stride + x0 * 4);
            b.get(row, 0, row.length);
            for (int x = 0; x < row.length; x += 4) {
                out[k++] = row[x];
                out[k++] = row[x + 1];
                out[k++] = row[x + 2];
            }
        }
        return out;
    }

    /** A band of rows, each as the difference to the row above, deflated. */
    private static byte[] pack(byte[] rgb, int line, int from, int to) {
        byte[] d = java.util.Arrays.copyOfRange(rgb, from, to);
        for (int i = d.length - 1; i >= line; i--) {
            d[i] -= d[i - line];
        }
        Deflater z = new Deflater(1);
        z.setInput(d);
        z.finish();
        byte[] out = new byte[d.length / 4 + 1024];
        int n = 0;
        while (!z.finished()) {
            if (n == out.length) {
                out = java.util.Arrays.copyOf(out, out.length * 2);
            }
            n += z.deflate(out, n, out.length - n);
        }
        z.end();
        return java.util.Arrays.copyOf(out, n);
    }

    // ---------- the hand ----------

    private static Object input;
    private static Method inject;

    private static void send(InputEvent e) throws Exception {
        if (inject == null) {
            Class<?> c;
            try {
                c = Class.forName("android.hardware.input.InputManagerGlobal");
            } catch (ClassNotFoundException old) {
                c = Class.forName("android.hardware.input.InputManager");
            }
            input = c.getMethod("getInstance").invoke(null);
            inject = c.getMethod("injectInputEvent", InputEvent.class, int.class);
        }
        inject.invoke(input, e, 0);
    }

    private static void touch(int action, long down, float x, float y) throws Exception {
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, action == MotionEvent.ACTION_UP ? 0f : 1f, 1f, 0, 1f, 1f, 0, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        send(e);
        e.recycle();
    }

    private void tap(int x, int y, int hold) throws Exception {
        guard();
        long down = SystemClock.uptimeMillis();
        touch(MotionEvent.ACTION_DOWN, down, x, y);
        SystemClock.sleep(hold);
        touch(MotionEvent.ACTION_UP, down, x, y);
    }

    private void swipe(int x1, int y1, int x2, int y2, int ms, int still) throws Exception {
        guard();
        long down = SystemClock.uptimeMillis();
        touch(MotionEvent.ACTION_DOWN, down, x1, y1);
        long t;
        while ((t = SystemClock.uptimeMillis() - down) < ms) {
            float f = (float) t / ms;
            touch(MotionEvent.ACTION_MOVE, down, x1 + (x2 - x1) * f, y1 + (y2 - y1) * f);
            SystemClock.sleep(8);
        }
        // held still at the end: the list stops where the finger does, no fling
        long until = SystemClock.uptimeMillis() + still;
        do {
            touch(MotionEvent.ACTION_MOVE, down, x2, y2);
            SystemClock.sleep(8);
        } while (SystemClock.uptimeMillis() < until);
        touch(MotionEvent.ACTION_UP, down, x2, y2);
    }

    static final class OutOfGame extends RuntimeException {
        OutOfGame(String focus) {
            super(focus);
        }
    }

    /** No touch goes to anything but the game: the window with the focus, asked again every 250 ms by its own thread. */
    private void guard() {
        if (halted || !focus.contains(game) || SystemClock.uptimeMillis() - focusAt > 3000) {
            halted = true;
            throw new OutOfGame(focus.isEmpty() ? "?" : focus);
        }
    }

    private static String askFocus() throws Exception {
        Object wm = Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "window");
        ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
        ((android.os.IBinder) wm).dumpAsync(pipe[1].getFileDescriptor(), new String[]{"displays"});
        pipe[1].close();
        String last = "";
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(pipe[0].getFileDescriptor())))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.contains("mCurrentFocus") && !line.contains("null")) {
                    last = line.trim();
                }
            }
        }
        pipe[0].close();
        return last;
    }

    private void watchFocus() {
        Thread t = new Thread(() -> {
            while (true) {
                try {
                    focus = askFocus();
                    focusAt = SystemClock.uptimeMillis();
                } catch (Exception e) {
                    focus = "";
                }
                SystemClock.sleep(250);
            }
        });
        t.setDaemon(true);
        t.start();
    }

    // ---------- waiting by looking ----------

    /**
     * Taps (x < 0: touches nothing) and waits for the box to change (at least `few` of the pixels looked at, one in
     * four) within `first` ms and then to be still for `quiet` ms, `most` ms in all. The answer: mudou (it changed) and
     * parou (it was still at the end).
     */
    private String change(int x, int y, int x0, int y0, int x1, int y1, int first, int quiet, int most, int few) throws Exception {
        byte[] before;
        synchronized (lock) {
            before = luma(x0, y0, x1, y1, 2);
        }
        if (x >= 0) {
            tap(x, y, HOLD);
        }
        long start = SystemClock.uptimeMillis(), since = start;
        boolean moved = false;
        synchronized (lock) {
            while (true) {
                long now = SystemClock.uptimeMillis();
                byte[] a = luma(x0, y0, x1, y1, 2);
                if (changed(a, before) >= few) {
                    moved = true;
                    since = now;
                    before = a;
                } else if (moved && now - since >= quiet || !moved && now - start >= first) {
                    return "mudou=" + (moved ? 1 : 0) + " parou=1 ms=" + (now - start);
                }
                if (now - start >= most) {
                    return "mudou=" + (moved ? 1 : 0) + " parou=0 ms=" + (now - start);
                }
                next(count, now + 20);
            }
        }
    }

    /** What differs from the reference frame inside a box: {pixels, x0, y0, x1, y1} (the lock is held). */
    private int[] against(int bx0, int by0, int bx1, int by1) {
        byte[] a = luma(bx0, by0, bx1, by1, 1);
        int w = bx1 - bx0, n = 0, x0 = w, y0 = by1 - by0, x1 = -1, y1 = -1;
        for (int y = 0, i = 0; y < by1 - by0; y++) {
            int o = (by0 + y) * width + bx0;
            for (int x = 0; x < w; x++, i++) {
                int d = (a[i] & 255) - (base[o + x] & 255);
                if (d > THRESHOLD || d < -THRESHOLD) {
                    n++;
                    if (x < x0) x0 = x;
                    if (x > x1) x1 = x;
                    if (y < y0) y0 = y;
                    if (y > y1) y1 = y;
                }
            }
        }
        return new int[]{n, bx0 + x0, by0 + y0, bx0 + x1, by0 + y1};
    }

    /**
     * One bar's tooltip: closes the last one, taps the bar, and answers with what differs from the reference frame around
     * the bar once it is still (fewer than `few` pixels from a frame to the next) for `quiet` ms (the box, 12 pixels of margin, and its pixels). `velha=1`: the last
     * tooltip never left. n=0: nothing opened within `most` ms.
     */
    private void tooltip(int cx, int cy, int x, int y, int gap, int quiet, int most, int few) throws Exception {
        long start = SystemClock.uptimeMillis();
        if (cx >= 0) {
            tap(cx, cy, HOLD);
            SystemClock.sleep(gap);
        }
        tap(x, y, HOLD);
        int bx0 = Math.max(0, x - 700 * width / 2756), bx1 = Math.min(width, x + 700 * width / 2756);
        int by0 = Math.max(200 * height / 1268, y - 320 * height / 1268), by1 = Math.min(height, y + 320 * height / 1268);
        byte[] rgb = null;
        int[] box = null;
        String head;
        synchronized (lock) {
            long gone = SystemClock.uptimeMillis() + 500;
            boolean old = false;
            if (tip != null && cx >= 0) {
                while (against(tip[1], tip[2], tip[3] + 1, tip[4] + 1)[0] >= 200) {
                    if (!next(count, gone)) {
                        old = true;
                        break;
                    }
                }
            }
            long seen = SystemClock.uptimeMillis() - start;
            long until = SystemClock.uptimeMillis() + most;
            byte[] before = null;
            long since = 0;
            while (!old) {
                long now = SystemClock.uptimeMillis();
                byte[] a = luma(bx0, by0, bx1, by1, 2);
                if (before == null || changed(a, before) >= few) {
                    since = now;
                    before = a;
                    box = null;
                } else if (now - since >= quiet) {
                    if (box == null) {
                        box = against(bx0, by0, bx1, by1);
                    }
                    if (box[0] >= 200) {
                        break;
                    }
                }
                if (now >= until) {
                    box = null;
                    break;
                }
                next(count, Math.min(until, now + 20));
            }
            head = "ok=1 velha=" + (old ? 1 : 0) + " sumiu=" + seen;
            tip = box;
            if (box != null) {
                int x0 = Math.max(0, box[1] - 12), y0 = Math.max(0, box[2] - 12);
                int x1 = Math.min(width, box[3] + 12), y1 = Math.min(height, box[4] + 12);
                rgb = pixels(x0, y0, x1, y1);
                box = new int[]{box[0], x0, y0, x1, y1};
                head += " n=" + box[0] + " x0=" + x0 + " y0=" + y0 + " x1=" + x1 + " y1=" + y1;
            } else {
                head += " n=0";
            }
        }
        say(head + " ms=" + (SystemClock.uptimeMillis() - start), rgb, box == null ? 0 : box[3] - box[1]);
    }

    // ---------- the requests ----------

    private void serve(LocalSocket s) throws Exception {
        watchFocus();
        open();
        long until = SystemClock.uptimeMillis() + 3000;
        while (focusAt == 0 && SystemClock.uptimeMillis() < until) {
            SystemClock.sleep(20);
        }
        BufferedReader in = new BufferedReader(new InputStreamReader(new BufferedInputStream(s.getInputStream())));
        sender(new DataOutputStream(s.getOutputStream()));
        String line;
        while ((line = in.readLine()) != null) {
            String[] w = line.trim().split(" ");
            try {
                answer(w);
            } catch (OutOfGame e) {
                say("erro=fora foco=" + e.getMessage().replace(' ', '_'));
            } catch (Exception e) {
                e.printStackTrace();
                say("erro=falha motivo=" + String.valueOf(e).replace(' ', '_').replace('\n', '_'));
            }
        }
    }

    /** Queues an answer: its bytes are packed beside the next requests (a big image in bands, one per thread), and the
     *  answers leave in the order they were asked for. */
    private void say(String head, byte[] rgb, int w) {
        List<Future<byte[]>> bands = new ArrayList<>();
        if (rgb != null) {
            int line = w * 3, rows = rgb.length / line, n = rgb.length > 1500000 ? 4 : 1;
            for (int i = 0; i < n; i++) {
                int from = rows * i / n * line, to = rows * (i + 1) / n * line;
                bands.add(packer.submit(() -> pack(rgb, line, from, to)));
            }
        }
        answers.add(new Answer(head, bands));
    }

    private void say(String head) {
        say(head, null, 0);
    }

    private static final class Answer {
        final String head;
        final List<Future<byte[]>> bands;

        Answer(String head, List<Future<byte[]>> bands) {
            this.head = head;
            this.bands = bands;
        }
    }

    private void sender(DataOutputStream out) {
        Thread t = new Thread(() -> {
            try {
                while (true) {
                    Answer a = answers.take();
                    StringBuilder sizes = new StringBuilder();
                    for (Future<byte[]> f : a.bands) {
                        sizes.append(sizes.length() == 0 ? "" : ",").append(f.get().length);
                    }
                    out.write((a.head + " bytes=" + (sizes.length() == 0 ? "0" : sizes) + "\n").getBytes("UTF-8"));
                    for (Future<byte[]> f : a.bands) {
                        out.write(f.get());
                    }
                    out.flush();
                }
            } catch (Exception e) {
                e.printStackTrace();
                System.exit(1);
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private static int n(String[] w, int i) {
        return Integer.parseInt(w[i]);
    }

    private void answer(String[] w) throws Exception {
        switch (w[0]) {
            case "info":
                open();
                say("w=" + width + " h=" + height + " foco=" + focus.replace(' ', '_'));
                break;
            case "print": {   // print x0 y0 x1 y1: the box of the latest frame
                open();
                byte[] rgb;
                synchronized (lock) {
                    rgb = pixels(n(w, 1), n(w, 2), n(w, 3), n(w, 4));
                }
                say("ok=1", rgb, n(w, 3) - n(w, 1));
                break;
            }
            case "toque":     // toque x y hold
                tap(n(w, 1), n(w, 2), n(w, 3));
                say("ok=1");
                break;
            case "arrasto":   // arrasto x1 y1 x2 y2 ms still
                swipe(n(w, 1), n(w, 2), n(w, 3), n(w, 4), n(w, 5), n(w, 6));
                say("ok=1");
                break;
            case "mudar":     // mudar x y x0 y0 x1 y1 first quiet most few
                say(change(n(w, 1), n(w, 2), n(w, 3), n(w, 4), n(w, 5), n(w, 6), n(w, 7), n(w, 8), n(w, 9), n(w, 10)));
                break;
            case "ignorar":   // ignorar x0 y0 x1 y1
                skip = new int[]{n(w, 1), n(w, 2), n(w, 3), n(w, 4)};
                say("ok=1");
                break;
            case "seguir":    // the collector saw the game back in front
                halted = false;
                say("ok=1");
                break;
            case "base": {    // this frame is what the next tooltips are measured against; answers with it
                byte[] rgb;
                synchronized (lock) {
                    base = luma(0, 0, width, height, 1);
                    tip = null;
                    rgb = pixels(0, 0, width, height);
                }
                say("ok=1", rgb, width);
                break;
            }
            case "confere":   // confere x0 y0 x1 y1: how many pixels are not as in the reference frame
                synchronized (lock) {
                    say("n=" + against(n(w, 1), n(w, 2), n(w, 3), n(w, 4))[0]);
                }
                break;
            case "dica":      // dica closeX closeY x y gap quiet most few (closeX < 0: nothing to close)
                if (base == null) {
                    throw new IllegalStateException("falta a base");
                }
                tooltip(n(w, 1), n(w, 2), n(w, 3), n(w, 4), n(w, 5), n(w, 6), n(w, 7), n(w, 8));
                break;
            case "passos": {   // passos x0 y0 x1 y1 ms: diagnosis: pixels that changed from each frame to the next
                StringBuilder sb = new StringBuilder();
                long start = SystemClock.uptimeMillis();
                synchronized (lock) {
                    long k = count;
                    byte[] a = luma(n(w, 1), n(w, 2), n(w, 3), n(w, 4), 2);
                    while (next(k, start + n(w, 5))) {
                        k = count;
                        byte[] b = luma(n(w, 1), n(w, 2), n(w, 3), n(w, 4), 2);
                        sb.append(latestAt - start).append(':').append(changed(a, b)).append(',');
                        a = b;
                    }
                }
                say("passos=" + sb);
                break;
            }
            default:
                say("erro=falha motivo=pedido_desconhecido");
        }
    }
}
