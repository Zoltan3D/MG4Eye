package com.drivehub.kamera.share;

import android.content.Context;
import com.drivehub.kamera.dashcam.DashcamStorageManager;
import com.drivehub.kamera.dashcam.ReviewFileAccess;
import com.drivehub.kamera.dashcam.StorageIoGate;
import com.drivehub.kamera.dev.DevRuntimeLog;
import com.drivehub.kamera.mosaic.MosaicState;
import com.drivehub.kamera.settings.UiPrefs;
import java.io.File;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Collections;

/** Opens {@link WebShelf} for the driver's phone when asked, and closes it again after ten quiet minutes or before the stick goes. */
public final class PhoneShare {
    private static final long QUIET_MS = 10 * 60_000L;
    private static WebShelf shelf;
    private static int port;
    private PhoneShare() { }

    /** Worker thread only. */
    public static synchronized MosaicState.Share open(Context context, boolean french) {
        MosaicState.Share s = new MosaicState.Share();
        String address = address();
        File root = DashcamStorageManager.readableRecordsDirectory(context);
        if (root == null || !root.isDirectory()) { s.problem = french ? "Pas de clé USB" : "No USB stick"; return s; }
        if (address == null) { s.problem = french ? "La voiture n’est reliée à aucun réseau" : "The car is not in any network"; return s; }
        if (shelf == null || !shelf.running()) {
            String watched = UiPrefs.getPrefs(context).getString("surveillanceActualPath", "");
            File watch = watched == null || watched.isEmpty() ? null : new File(watched);
            shelf = new WebShelf(root, watch != null && watch.isDirectory() ? watch : null, new File[]{new File(root, "MG4Eye/journal"), new File(root.getParentFile(), "MG4Eye/journal")}, new WebShelf.Gate() {
                @Override public boolean begin() { return StorageIoGate.begin(); }
                @Override public void end() { StorageIoGate.end(); }
                @Override public boolean unfinished(File file) { return ReviewFileAccess.isWriting(ReviewFileAccess.key(file)); }
            }, french, java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()));
            WebShelf mine = shelf;
            Runnable stop = mine::stop;
            if (!StorageIoGate.addCloseListener(stop)) { s.problem = french ? "La clé est en train d’être retirée" : "The stick is being removed"; return s; }
            try { port = mine.start(); }
            catch (IOException refused) { StorageIoGate.removeCloseListener(stop); DevRuntimeLog.add("Partage", String.valueOf(refused)); s.problem = french ? "Le partage n’a pas pu démarrer" : "Sharing could not start"; return s; }
            DevRuntimeLog.add("Partage", "ouvert sur le port " + port);
            Thread t = new Thread(() -> {
                try { while (mine.running() && mine.quietMs() < QUIET_MS) Thread.sleep(15_000); } catch (InterruptedException end) { /* closed below */ }
                mine.stop(); StorageIoGate.removeCloseListener(stop);
                DevRuntimeLog.add("Partage", "fermé");
            }, "WebShelf-watch");
            t.setDaemon(true); t.start();
        }
        s.address = "http://" + address + ":" + port + shelf.path();
        s.code = QrCode.of(s.address);
        return s;
    }

    /** Wi-Fi first; the inner network of the car only when there is nothing else. */
    private static String address() {
        String best = null;
        int rank = 0;
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                String name = n.getName();
                int r = name.startsWith("wlan") || name.startsWith("swlan") || name.startsWith("ap") ? 3 : name.startsWith("p2p") ? 2 : name.startsWith("rmnet") || name.startsWith("tun") || name.startsWith("dummy") || name.startsWith("ccmni") ? 0 : 1;
                for (InetAddress a : Collections.list(n.getInetAddresses())) if (a instanceof Inet4Address && a.isSiteLocalAddress() && r > rank) { best = a.getHostAddress(); rank = r; }
            }
        } catch (SocketException | NullPointerException none) { return best; }
        return best;
    }
}
