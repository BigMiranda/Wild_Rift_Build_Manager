package com.ornnplanner.live;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * The words exchanged with scrcpy's own program on the phone (its protocol of version 4, docs/ao-vivo-estudio.md) and with
 * the pages that draw it. Pure.
 */
public final class PhoneStream {

    /** The version of the protocol spoken here: another one of the program is refused. */
    public static final String SPEAKS = "4.";

    /** What a packet to the pages is: the picture's size, the decoder's setup, a whole picture, a change of it, sound, or "send me what you see now". */
    public static final byte SIZE = 0;
    public static final byte SETUP = 1;
    public static final byte KEY = 2;
    public static final byte DELTA = 3;
    public static final byte SOUND = 4;
    public static final byte WANTED = 5;

    public static final int DOWN = 0;
    public static final int UP = 1;
    public static final int MOVE = 2;

    private static final int MAX = 32 << 20;

    private PhoneStream() {
    }

    public static final class Packet {
        public final byte kind;
        public final long pts;
        public final byte[] data;

        public Packet(byte kind, long pts, byte[] data) {
            this.kind = kind;
            this.pts = pts;
            this.data = data;
        }

        /** As the pages read it (frontend phoneStream.js): kind (1), time in microseconds (8), length (4), data. */
        public byte[] framed() {
            return ByteBuffer.allocate(13 + data.length).put(kind).putLong(pts).putInt(data.length).put(data).array();
        }
    }

    /** The next packet of the picture's (or the sound's) channel. */
    public static Packet read(DataInputStream in, boolean sound) throws IOException {
        long head = in.readLong();
        int last = in.readInt();
        if (!sound && head < 0) {        // a session: the phone was turned, or it is the first
            return new Packet(SIZE, 0, ByteBuffer.allocate(8).putInt((int) head).putInt(last).array());
        }
        if (last < 0 || last > MAX) {
            throw new IOException("pacote de " + last + " bytes");
        }
        byte[] data = new byte[last];
        in.readFully(data);
        boolean setup = (head >> 62 & 1) == 1;
        boolean key = (head >> 61 & 1) == 1;
        return new Packet(sound ? SOUND : setup ? SETUP : key ? KEY : DELTA, head & (1L << 61) - 1, data);
    }

    /** A finger of the user on the picture, which is w x h: the phone drops one made for another size. */
    public static byte[] touch(int action, int finger, int x, int y, int w, int h) {
        return ByteBuffer.allocate(32).put((byte) 2).put((byte) action).putLong(finger).putInt(x).putInt(y).putShort((short) w).putShort((short) h)
                .putShort((short) (action == UP ? 0 : 0xffff)).putInt(0).putInt(0).array();
    }

    /** "Back" (or the screen on, when it is off), pressed and released. */
    public static byte[] back() {
        return new byte[]{4, 0, 4, 1};
    }

    /** The phone's own display off or on; the mirrored picture goes on either way. */
    public static byte[] display(boolean on) {
        return new byte[]{10, (byte) (on ? 1 : 0)};
    }
}
