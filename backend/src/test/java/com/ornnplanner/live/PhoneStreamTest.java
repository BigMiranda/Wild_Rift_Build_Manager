package com.ornnplanner.live;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** The bytes of the phone's program (scrcpy 4), as its own sources write and read them. */
class PhoneStreamTest {

    private static PhoneStream.Packet read(ByteBuffer b, boolean sound) throws Exception {
        return PhoneStream.read(new DataInputStream(new ByteArrayInputStream(b.array())), sound);
    }

    private static ByteBuffer media(long flags, String data) {
        return ByteBuffer.allocate(12 + data.length()).putLong(flags).putInt(data.length()).put(data.getBytes());
    }

    @Test
    void thePacketsAreToldApart() throws Exception {
        PhoneStream.Packet size = read(ByteBuffer.allocate(12).putInt(0x80000000).putInt(1920).putInt(882), false);
        assertEquals(PhoneStream.SIZE, size.kind);
        assertEquals(1920, ByteBuffer.wrap(size.data).getInt());
        assertEquals(PhoneStream.SETUP, read(media(1L << 62, "cfg"), false).kind);
        PhoneStream.Packet key = read(media(1L << 61 | 1234, "abc"), false);
        assertEquals(PhoneStream.KEY, key.kind);
        assertEquals(1234, key.pts);
        assertArrayEquals("abc".getBytes(), key.data);
        assertEquals(PhoneStream.DELTA, read(media(1235, "x"), false).kind);
        assertEquals(PhoneStream.SOUND, read(media(5, "som"), true).kind);
    }

    @Test
    void aTouchIsWhatThePhoneExpects() {
        ByteBuffer b = ByteBuffer.wrap(PhoneStream.touch(PhoneStream.DOWN, 1, 100, 50, 1920, 882));
        assertEquals(32, b.capacity());
        assertEquals(2, b.get(), "o tipo: toque");
        assertEquals(PhoneStream.DOWN, b.get());
        assertEquals(1, b.getLong(), "o dedo");
        assertEquals(100, b.getInt());
        assertEquals(50, b.getInt());
        assertEquals(1920, b.getShort());
        assertEquals(882, b.getShort());
        assertEquals((short) 0xFFFF, b.getShort(), "a pressão");
        assertArrayEquals(new byte[]{10, 0}, PhoneStream.display(false));
        assertEquals(4, PhoneStream.back()[0]);
    }

    @Test
    void whatGoesToThePageCarriesItsKindTimeAndSize() {
        ByteBuffer b = ByteBuffer.wrap(new PhoneStream.Packet(PhoneStream.KEY, 77, new byte[]{1, 2}).framed());
        assertEquals(15, b.capacity());
        assertEquals(PhoneStream.KEY, b.get());
        assertEquals(77, b.getLong());
        assertEquals(2, b.getInt());
    }
}
