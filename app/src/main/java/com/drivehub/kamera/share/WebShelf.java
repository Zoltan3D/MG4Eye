package com.drivehub.kamera.share;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * A small web page with the recordings, for a phone in the same network. Read only, only files of the lists below, and
 * only for somebody who knows the word in the address, which changes every time.
 */
public final class WebShelf {
    /** Is the stick there and may it be read? {@link #end} follows every true answer. */
    public interface Gate { boolean begin(); void end(); /** This one is still being recorded. */ boolean unfinished(File file); }
    private static final int PORT = 8360, MOST = 300, TRIES = 40;
    private static final String LETTERS = "abcdefghjkmnpqrstuvwxyz23456789";

    private final File records, watch;
    private final File[] journals;
    private final Gate gate;
    private final boolean french;
    private final String word;
    private final long zoneMs;
    private final ExecutorService workers = new ThreadPoolExecutor(0, 6, 20, TimeUnit.SECONDS, new SynchronousQueue<>(), r -> { Thread t = new Thread(r, "WebShelf"); t.setDaemon(true); return t; }, new ThreadPoolExecutor.DiscardPolicy());
    private volatile ServerSocket server;
    private volatile long usedMs = System.nanoTime() / 1_000_000;
    private volatile int wrong;

    /** @param records folder of the dashcam @param watch the one of the surveillance, or null @param journals more folders with texts @param zoneMs wall time minus UTC */
    public WebShelf(File records, File watch, File[] journals, Gate gate, boolean french, long zoneMs) {
        this.records = records; this.watch = watch; this.journals = journals; this.gate = gate; this.french = french; this.zoneMs = zoneMs;
        SecureRandom random = new SecureRandom();
        StringBuilder w = new StringBuilder();
        for (int i = 0; i < 8; i++) w.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
        word = w.toString();
    }
    /** @return the port */
    public int start() throws IOException {
        ServerSocket s = new ServerSocket();
        s.setReuseAddress(true);
        try { s.bind(new InetSocketAddress(PORT)); }
        catch (IOException taken) { s.close(); s = new ServerSocket(0); }
        server = s;
        ServerSocket mine = s;
        Thread t = new Thread(() -> {
            while (!mine.isClosed()) {
                try {
                    Socket c = mine.accept();
                    c.setSoTimeout(15_000);
                    workers.execute(() -> { try (Socket open = c) { answer(open); } catch (IOException | RuntimeException gone) { /* the phone left */ } });
                } catch (IOException closed) { if (!mine.isClosed()) try { Thread.sleep(200); } catch (InterruptedException stop) { return; } }
            }
        }, "WebShelf-door");
        t.setDaemon(true);
        t.start();
        return s.getLocalPort();
    }
    public String path() { return "/" + word + "/"; }
    public void stop() {
        ServerSocket s = server;
        server = null;
        if (s != null) try { s.close(); } catch (IOException closed) { /* fine */ }
        workers.shutdownNow();
    }
    public boolean running() { return server != null; }
    /** Milliseconds since somebody last asked for something. */
    public long quietMs() { return System.nanoTime() / 1_000_000 - usedMs; }

    // ---- one request ----
    private void answer(Socket socket) throws IOException {
        InputStream in = new BufferedInputStream(socket.getInputStream());
        String first = line(in);
        if (first == null) return;
        long from = -1, to = -1;
        boolean part = false;
        for (String h; (h = line(in)) != null && !h.isEmpty(); ) {
            String l = h.toLowerCase(Locale.ROOT);
            if (!l.startsWith("range:")) continue;
            String[] r = l.substring(6).trim().split("[=\\-]", -1);
            // Several ranges at once are answered with the whole file.
            if (r.length != 3 || !r[0].equals("bytes") || !r[1].matches("[0-9]{0,15}") || !r[2].matches("[0-9]{0,15}") || r[1].isEmpty() && r[2].isEmpty()) continue;
            part = true; from = r[1].isEmpty() ? -1 : Long.parseLong(r[1]); to = r[2].isEmpty() ? -1 : Long.parseLong(r[2]);
        }
        OutputStream out = socket.getOutputStream();
        String[] ask = first.split(" ");
        if (ask.length < 2 || !ask[0].equals("GET") && !ask[0].equals("HEAD")) { say(out, "405 Method Not Allowed", "text/plain", new byte[0], true); return; }
        boolean body = ask[0].equals("GET");
        if (!same(ask[1], path())) {
            // Somebody is guessing: after a while nobody gets in any more.
            boolean icon = ask[1].equals("/favicon.ico") || ask[1].startsWith("/apple-touch-icon"); // Browsers look for one by themselves.
            if (!icon && ++wrong > TRIES) { stop(); return; }
            say(out, "404 Not Found", "text/plain", new byte[0], body);
            return;
        }
        usedMs = System.nanoTime() / 1_000_000;
        String wanted = ask[1].substring(path().length());
        if (!gate.begin()) { say(out, "503 Service Unavailable", "text/plain; charset=utf-8", (french ? "La clé USB n’est pas disponible." : "The USB stick is not available.").getBytes(StandardCharsets.UTF_8), body); return; }
        try {
            if (wanted.isEmpty() || wanted.startsWith("?")) { say(out, "200 OK", "text/html; charset=utf-8", page().getBytes(StandardCharsets.UTF_8), body); return; }
            boolean keep = wanted.endsWith("?k");
            String name;
            try { name = URLDecoder.decode(keep ? wanted.substring(0, wanted.length() - 2) : wanted, "UTF-8"); } catch (IllegalArgumentException odd) { name = ""; }
            File file = null;
            for (Item i : items()) if (i.id.equals(name)) file = i.file;
            if (file == null || !file.isFile()) { say(out, "404 Not Found", "text/plain", new byte[0], body); return; }
            send(out, file, part, from, to, keep, body);
        } finally { gate.end(); }
    }
    /** The word in the address, compared in the same time whether right or wrong. */
    private static boolean same(String path, String wanted) {
        if (path.length() < wanted.length()) return false;
        int diff = 0;
        for (int i = 0; i < wanted.length(); i++) diff |= path.charAt(i) ^ wanted.charAt(i);
        return diff == 0;
    }
    private static String line(InputStream in) throws IOException {
        StringBuilder s = new StringBuilder();
        for (int c; (c = in.read()) >= 0; ) { if (c == '\n') return s.length() > 0 && s.charAt(s.length() - 1) == '\r' ? s.substring(0, s.length() - 1) : s.toString(); if (s.length() > 4000) throw new IOException("Too long"); s.append((char) c); }
        return null;
    }
    private static void say(OutputStream out, String status, String type, byte[] text, boolean body) throws IOException {
        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "\r\nContent-Length: " + text.length + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        if (body) out.write(text);
        out.flush();
    }
    private void send(OutputStream out, File file, boolean part, long from, long to, boolean keep, boolean body) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long size = in.length();
            if (part) {
                if (from < 0) { from = Math.max(0, size - to); to = size - 1; }
                else if (to < 0 || to >= size) to = size - 1;
                if (from > to || from >= size) { say(out, "416 Range Not Satisfiable\r\nContent-Range: bytes */" + size, "text/plain", new byte[0], body); return; }
            } else { from = 0; to = size - 1; }
            out.write(("HTTP/1.1 " + (part ? "206 Partial Content\r\nContent-Range: bytes " + from + "-" + to + "/" + size : "200 OK") + "\r\nContent-Type: " + type(file.getName())
                    + "\r\nContent-Length: " + (to - from + 1) + "\r\nAccept-Ranges: bytes\r\n" + (keep ? "Content-Disposition: attachment; filename=\"" + file.getName().replaceAll("[^A-Za-z0-9._-]", "_") + "\"\r\n" : "")
                    + "Cache-Control: private, max-age=600\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            if (!body) return;
            in.seek(from);
            byte[] b = new byte[1 << 16];
            for (long left = to - from + 1; left > 0; ) {
                int n = in.read(b, 0, (int) Math.min(b.length, left));
                if (n < 0) return;
                out.write(b, 0, n); left -= n;
                usedMs = System.nanoTime() / 1_000_000;
                if (server == null) return;
            }
            out.flush();
        }
    }
    static String type(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".mp4") ? "video/mp4" : n.endsWith(".jpg") ? "image/jpeg" : n.endsWith(".html") ? "text/html; charset=utf-8" : "text/plain; charset=utf-8";
    }

    // ---- what there is ----
    static final class Item { String id; File file; int group; String day = "", time = ""; long bytes; }
    private static final int SAVED = 0, DRIVES = 1, ALBUM = 2, WATCH = 3, TEXTS = 4;
    private static final String[] FR = {"Séquences protégées", "Trajets", "Album", "Surveillance", "Journaux"}, EN = {"Saved clips", "Drives", "Album", "Surveillance", "Journals"};

    List<Item> items() {
        List<Item> all = new ArrayList<>();
        File[] saved = new File(records, "events").listFiles(File::isDirectory);
        if (saved != null) { Arrays.sort(saved, Comparator.comparing(File::getName).reversed()); for (File dir : saved) add(all, SAVED, dir, "e/" + dir.getName() + "/", ".mp4", ".html", ".jpg"); }
        add(all, DRIVES, records, "v/", ".mp4");
        add(all, ALBUM, new File(records, "album"), "a/", ".mp4", ".jpg");
        if (watch != null) add(all, WATCH, watch, "s/", ".mp4", ".jpg");
        for (int i = 0; i < journals.length; i++) add(all, TEXTS, journals[i], "j" + i + "/", ".txt");
        return all;
    }
    private void add(List<Item> all, int group, File dir, String before, String... ends) {
        File[] files = dir.listFiles((d, n) -> { for (String e : ends) if (n.endsWith(e)) return true; return false; });
        if (files == null) return;
        Arrays.sort(files, Comparator.comparing(File::getName).reversed());
        for (int i = 0; i < Math.min(MOST, files.length); i++) {
            if (gate.unfinished(files[i])) continue;
            Item it = new Item();
            it.id = before + files[i].getName(); it.file = files[i]; it.group = group; it.bytes = files[i].length();
            when(it, dir.getName().startsWith("event_") ? dir.getName() : files[i].getName());
            all.add(it);
        }
    }
    /** 261229202837357, event_261229202837, surv_20261229202837..., journal_2026-12-29_20-28-37, film_261229_202837. */
    private void when(Item it, String name) {
        String d = name.replaceAll("[^0-9]", "");
        if (d.matches("20[2-9][0-9][01][0-9][0-3][0-9][0-2][0-9][0-5][0-9][0-5][0-9].*")) d = d.substring(2);
        if (!d.matches("[2-9][0-9][01][0-9][0-3][0-9][0-2][0-9][0-5][0-9][0-5][0-9].*")) {
            d = new java.text.SimpleDateFormat("yyMMddHHmmss", Locale.ROOT) {{ setTimeZone(new java.util.SimpleTimeZone((int) zoneMs, "car")); }}.format(new java.util.Date(it.file.lastModified()));
        }
        it.day = (french ? d.substring(4, 6) + "/" + d.substring(2, 4) : d.substring(2, 4) + "/" + d.substring(4, 6)) + "/20" + d.substring(0, 2);
        it.time = d.substring(6, 8) + ":" + d.substring(8, 10) + ":" + d.substring(10, 12);
    }

    private String page() {
        StringBuilder s = new StringBuilder(20_000);
        s.append("<!DOCTYPE html><html lang=").append(french ? "fr" : "en").append("><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>MG4Eye</title><link rel=icon href='data:,'><style>")
                .append(":root{color-scheme:dark}*{box-sizing:border-box}body{margin:0;background:#0b0e12;color:#e9eef3;font:16px/1.4 system-ui,sans-serif}main{max-width:760px;margin:auto;padding:16px 14px 60px}h1{font-size:22px;margin:6px 4px 14px}")
                .append("details{background:#141a21;border-radius:16px;margin:0 0 12px;overflow:hidden}summary{padding:16px;font-weight:600;cursor:pointer}summary span{color:#8b98a7;font-weight:400}h2{font-size:14px;color:#8b98a7;margin:0;padding:12px 16px 4px;font-weight:600}")
                .append(".r{display:flex;align-items:center;gap:10px;padding:10px 16px;border-top:1px solid #202833}.r div{flex:1;min-width:0}.r small{color:#8b98a7}a{color:#e9eef3;text-decoration:none;background:#26313d;border-radius:12px;padding:11px 14px;font-weight:600}a.k{background:#3b82f6;color:#fff}img{width:96px;height:60px;object-fit:cover;border-radius:8px}</style><main><h1>MG4Eye</h1>");
        String[] names = french ? FR : EN;
        List<Item> all = items();
        for (int g = 0; g < names.length; g++) {
            int n = 0;
            for (Item i : all) if (i.group == g) n++;
            if (n == 0) continue;
            s.append(g == firstShown(all) ? "<details open>" : "<details>").append("<summary>").append(names[g]).append(" <span>").append(n).append("</span></summary>");
            String day = "";
            for (Item i : all) if (i.group == g) {
                if (!i.day.equals(day)) { day = i.day; s.append("<h2>").append(day).append("</h2>"); }
                String url = link(i.id), low = i.file.getName().toLowerCase(Locale.ROOT);
                s.append("<div class=r>");
                if (low.endsWith(".jpg")) s.append("<img loading=lazy src='").append(url).append("'>");
                s.append("<div>").append(i.time).append(low.endsWith(".html") ? french ? " · dossier" : " · report" : "").append("<br><small>").append(size(i.bytes)).append("</small></div><a href='").append(url).append("'>")
                        .append(french ? "Voir" : "Open").append("</a><a class=k href='").append(url).append("?k'>").append(french ? "Garder" : "Save").append("</a></div>");
            }
            s.append("</details>");
        }
        if (all.isEmpty()) s.append("<p>").append(french ? "Rien sur la clé pour l’instant." : "Nothing on the stick yet.").append("</p>");
        return s.append("</main></html>").toString();
    }
    private static int firstShown(List<Item> all) { int g = 99; for (Item i : all) g = Math.min(g, i.group); return g; }
    private static String link(String id) {
        try { return URLEncoder.encode(id, "UTF-8").replace("%2F", "/").replace("+", "%20"); } catch (java.io.UnsupportedEncodingException never) { throw new IllegalStateException(never); }
    }
    private String size(long bytes) { return bytes >= 1_000_000 ? bytes / 1_000_000 + (french ? " Mo" : " MB") : Math.max(1, bytes / 1000) + (french ? " Ko" : " KB"); }
}
