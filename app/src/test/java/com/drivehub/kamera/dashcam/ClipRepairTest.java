package com.drivehub.kamera.dashcam;

import static org.junit.Assert.*;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Random;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ClipRepairTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private static final int START = 40;

    /** As the recorder leaves it when the power goes: pictures, an unknown length in front, no table. */
    private byte[] cut(int pictures, int seed) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(all);
        o.writeInt(24); o.writeBytes("ftypmp42"); o.write(new byte[12]);
        o.writeInt(8); o.writeBytes("free");
        o.writeInt(0x3f3f3f3f); o.writeBytes("mdat");
        Random r = new Random(seed);
        for (int i = 0; i < pictures; i++) {
            byte[] b = new byte[200 + r.nextInt(300)];
            r.nextBytes(b);
            b[0] = (byte) (i % 10 == 0 ? 0x65 : 0x41); b[1] |= (byte) 0x80;
            o.writeInt(b.length); o.write(b);
        }
        return all.toByteArray();
    }
    /** Coded data of another clip: only the parts that are looked at. */
    private File model() throws IOException {
        File kept = folder.newFile();
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(all);
        o.writeInt(1440); o.writeInt(1040); o.writeDouble(0.04);
        o.writeInt(108); o.writeInt(108); o.writeBytes("stsd"); o.writeInt(0); o.writeInt(1); o.writeInt(92); o.writeBytes("avc1"); o.write(new byte[24]); o.writeShort(1440); o.writeShort(1040); o.write(new byte[56]);
        Files.write(kept.toPath(), all.toByteArray());
        return kept;
    }
    private File file(byte[] b, int length) throws IOException {
        File f = folder.newFile();
        Files.write(f.toPath(), java.util.Arrays.copyOf(b, length));
        return f;
    }

    @Test public void aClipCutAnywhereIsPlayableUpToThere() throws IOException {
        byte[] whole = cut(60, 1);
        File kept = model();
        Random r = new Random(2);
        for (int i = 0; i < 40; i++) {
            int length = 4000 + r.nextInt(whole.length - 4000);
            File f = file(whole, length);
            assertTrue(ClipRepair.broken(f));
            assertTrue(ClipRepair.repair(f, new File[0], kept));
            assertFalse(ClipRepair.broken(f));
            ClipRepair.Model m = ClipRepair.read(f);
            assertEquals(1440, m.width); assertEquals(1040, m.height); assertEquals(0.04, m.seconds, 1e-3);
            // The pictures themselves are untouched.
            byte[] now = Files.readAllBytes(f.toPath());
            for (int k = START; k < length - 600; k++) assertEquals(whole[k], now[k]);
            assertFalse("only once", ClipRepair.repair(f, new File[0], kept));
        }
    }
    @Test public void aRepairedClipHelpsTheNextOne() throws IOException {
        File first = file(cut(30, 3), 9000), second = file(cut(30, 4), 9000), none = new File(folder.getRoot(), "none"), learned = new File(folder.getRoot(), "learned");
        assertFalse("nothing to go by", ClipRepair.repair(second, new File[]{none, second}, none));
        assertTrue(ClipRepair.repair(first, new File[0], model()));
        assertTrue(ClipRepair.repair(second, new File[]{none, first}, none));
        ClipRepair.learn(second, learned);
        assertTrue(ClipRepair.repair(file(cut(30, 5), 9000), new File[0], learned));
    }
    @Test public void aHoleCostsOnlyItsNeighbourhood() throws IOException {
        byte[] b = cut(90, 6);
        java.util.Arrays.fill(b, 9000, 11000, (byte) 0);
        File f = file(b, b.length);
        assertTrue(ClipRepair.repair(f, new File[0], model()));
        byte[] now = Files.readAllBytes(f.toPath());
        int at = new String(now, java.nio.charset.StandardCharsets.ISO_8859_1).lastIndexOf("stsz");
        int pictures = java.nio.ByteBuffer.wrap(now).getInt(at + 12);
        assertTrue(pictures + " of 90", pictures > 65 && pictures < 90);
    }
    @Test public void otherFilesStayAsTheyAre() throws IOException {
        byte[] few = cut(3, 7), text = "not a video at all, just some words here".getBytes();
        for (byte[] b : new byte[][]{few, text, new byte[0], new byte[5000]}) {
            File f = file(b, b.length);
            assertFalse(ClipRepair.repair(f, new File[0], model()));
            assertArrayEquals(b, Files.readAllBytes(f.toPath()));
        }
    }
}
