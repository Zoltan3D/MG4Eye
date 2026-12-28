package com.drivehub.kamera.log;
import static org.junit.Assert.*;
import org.junit.Test;
public class DriveLogTest {
    @Test public void reportTellsTheFactsAndEscapes() {
        DriveLog log = new DriveLog();
        for (int i = 0; i < 3000; i++) log.add(new DriveLog.Sample(1_000_000 + i * 100L, i < 2900 ? 50 : Float.NaN, -12, 4, true, false, 43.2, 2.35));
        DriveLog.Sample[] s = log.since(1_000_000 + 3000 * 100L - 60_000);
        assertTrue(s.length >= 295 && s.length <= 301);
        String h = DriveLog.report(s, s[100].at, "28/12 <b>", 0, new String[]{"a.jpg"}, new String[]{"v.mp4"}, true);
        assertTrue(h.contains("50 km/h") && h.contains("gauche") && h.contains("à droite") && h.contains("28/12 &lt;b>") && h.contains("a.jpg"));
        assertFalse(h.contains("NaN"));
    }
}
