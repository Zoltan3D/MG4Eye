package com.drivehub.kamera.share;

import static org.junit.Assert.*;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class WebShelfTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private WebShelf shelf;
    private int port, open;
    private volatile boolean stick = true;
    private final byte[] film = new byte[200_000];

    @Before public void start() throws IOException {
        File root = folder.newFolder("dashcam"), event = new File(root, "events/event_261229202830111"), notes = folder.newFolder("notes");
        assertTrue(event.mkdirs() && new File(root, "album").mkdirs());
        new Random(1).nextBytes(film);
        Files.write(new File(root, "261229202837357.mp4").toPath(), film);
        Files.write(new File(root, "261229202907357.mp4").toPath(), new byte[50]);
        Files.write(new File(event, "261229202837357.mp4").toPath(), new byte[70]);
        Files.write(new File(event, "dossier.html").toPath(), "<p>Dossier".getBytes());
        Files.write(new File(root, "album/film_261230_101500.mp4").toPath(), new byte[80]);
        Files.write(new File(root, "secret.key").toPath(), "secret".getBytes());
        Files.write(new File(notes, "journal_2026-12-29_20-28-37.txt").toPath(), "tout va bien".getBytes());
        shelf = new WebShelf(root, null, new File[]{notes, new File(root, "nowhere")}, new WebShelf.Gate() {
            @Override public synchronized boolean begin() { if (stick) open++; return stick; }
            @Override public synchronized void end() { open--; }
            @Override public boolean unfinished(File file) { return file.getName().startsWith("261229202907"); }
        }, true, 3600_000);
        port = shelf.start();
    }
    @After public void stop() { shelf.stop(); }

    private byte[] raw(String request) throws IOException {
        try (Socket s = new Socket("127.0.0.1", port)) {
            s.setSoTimeout(5000);
            s.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII)); s.getOutputStream().flush();
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            InputStream in = s.getInputStream();
            for (int n; (n = in.read(b)) >= 0; ) all.write(b, 0, n);
            return all.toByteArray();
        }
    }
    private static String text(byte[] b) { return new String(b, StandardCharsets.UTF_8); }
    private static byte[] body(byte[] b) { String s = new String(b, StandardCharsets.ISO_8859_1); return Arrays.copyOfRange(b, s.indexOf("\r\n\r\n") + 4, b.length); }
    private String get(String path) throws IOException { return text(raw("GET " + path + " HTTP/1.1\r\nHost: car\r\n\r\n")); }

    @Test public void thePageShowsWhatIsThereAndNothingElse() throws IOException {
        String page = get(shelf.path());
        assertTrue(page, page.startsWith("HTTP/1.1 200"));
        for (String there : new String[]{"v/261229202837357.mp4", "e/event_261229202830111/261229202837357.mp4", "dossier", "a/film_261230_101500.mp4", "j0/journal_2026-12-29_20-28-37.txt", "29/12/2026", "20:28:37", "10:15:00"}) assertTrue(there, page.contains(there));
        for (String not : new String[]{"secret", "261229202907357", folder.getRoot().getPath()}) assertFalse(not, page.contains(not));
        assertEquals("the stick is free again", 0, open);
    }
    @Test public void aFilmComesWholeOrInParts() throws IOException {
        String at = shelf.path() + "v/261229202837357.mp4";
        byte[] all = raw("GET " + at + " HTTP/1.1\r\n\r\n");
        assertArrayEquals(film, body(all));
        assertTrue(text(all).contains("Content-Type: video/mp4"));
        for (String[] r : new String[][]{{"0-1", "0", "2"}, {"1000-1999", "1000", "2000"}, {"199000-", "199000", "200000"}, {"-500", "199500", "200000"}, {"150000-999999", "150000", "200000"}}) {
            byte[] part = raw("GET " + at + " HTTP/1.1\r\nRange: bytes=" + r[0] + "\r\n\r\n");
            assertTrue(text(part).startsWith("HTTP/1.1 206"));
            assertArrayEquals(r[0], Arrays.copyOfRange(film, Integer.parseInt(r[1]), Integer.parseInt(r[2])), body(part));
        }
        assertTrue(text(raw("GET " + at + " HTTP/1.1\r\nRange: bytes=300000-\r\n\r\n")).startsWith("HTTP/1.1 416"));
        assertTrue(get(at + "?k").contains("attachment; filename=\"261229202837357.mp4\""));
        byte[] head = raw("HEAD " + at + " HTTP/1.1\r\n\r\n");
        assertTrue(text(head).contains("Content-Length: 200000")); assertEquals(0, body(head).length);
        assertEquals("tout va bien", new String(body(raw("GET " + shelf.path() + "j0/journal_2026-12-29_20-28-37.txt HTTP/1.1\r\n\r\n")), StandardCharsets.UTF_8));
    }
    @Test public void nobodyGetsAnythingWithoutTheWord() throws IOException {
        for (String path : new String[]{"/", "/v/261229202837357.mp4", "/aaaaaaaa/", "/favicon.ico"}) assertTrue(path, get(path).startsWith("HTTP/1.1 404"));
        for (String path : new String[]{"secret.key", "v/secret.key", "v/../secret.key", "v/%2e%2e/secret.key", "../../etc/passwd", "v//etc/passwd", "%", "v/261229202907357.mp4"}) assertTrue(path, get(shelf.path() + path).startsWith("HTTP/1.1 404"));
        assertTrue(text(raw("POST " + shelf.path() + " HTTP/1.1\r\n\r\n")).startsWith("HTTP/1.1 405"));
        assertTrue(get(shelf.path()).startsWith("HTTP/1.1 200"));
        for (int i = 0; i < 60 && shelf.running(); i++) try { get("/guess" + i + "/"); } catch (IOException closed) { break; }
        assertFalse("whoever keeps guessing closes the door", shelf.running());
    }
    @Test public void withoutTheStickItSaysSo() throws IOException {
        stick = false;
        assertTrue(get(shelf.path()).startsWith("HTTP/1.1 503"));
        assertEquals(0, open);
    }
    @Test public void twoRunsNeverShareTheWord() { assertNotEquals(shelf.path(), new WebShelf(folder.getRoot(), null, new File[0], null, false, 0).path()); }
}
