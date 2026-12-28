package com.drivehub.kamera.settings;

import static org.junit.Assert.*;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class SettingsTextTest {
    private static Map<String, Map<String, ?>> some() {
        Map<String, Object> a = new HashMap<>();
        a.put("mosaicLayout_reverse", "DUO:TOP,REAR"); a.put("mosaicWay_0", "mg4eye-way 1\nab\\c\n12 3\t4 1"); a.put("parkingAutoCloseSpeedKmh", 15);
        a.put("accentColor", "#8AB8FF"); a.put("enabled", true); a.put("parkingSurroundWideZoom", 1.25f); a.put("some", 1234567890123L);
        a.put("recordingStatus", "recording"); a.put("surveillanceSession", "x"); a.put("dashcamUsbVolumeId", "1234"); a.put("mosaicAbsencePath", "/a"); a.put("settingsBackupAnswered", true);
        Map<String, Object> b = new HashMap<>(); b.put("overlay_w", 640);
        Map<String, Map<String, ?>> s = new HashMap<>(); s.put("rec_prefs", a); s.put("overlay_prefs", b);
        return s;
    }
    @Test public void choicesComeBackExactlyAndMomentsStayOut() {
        Map<String, Map<String, Object>> r = SettingsText.read(SettingsText.write(some()));
        Map<String, Object> a = r.get("rec_prefs");
        assertEquals("mg4eye-way 1\nab\\c\n12 3\t4 1", a.get("mosaicWay_0"));
        assertEquals(15, a.get("parkingAutoCloseSpeedKmh")); assertEquals(true, a.get("enabled")); assertEquals(1.25f, a.get("parkingSurroundWideZoom")); assertEquals(1234567890123L, a.get("some"));
        assertEquals(640, r.get("overlay_prefs").get("overlay_w"));
        for (String gone : new String[]{"recordingStatus", "surveillanceSession", "dashcamUsbVolumeId", "mosaicAbsencePath", "settingsBackupAnswered"}) assertFalse(gone, a.containsKey(gone));
        assertEquals(7, a.size());
    }
    @Test public void cutOffOrForeignFilesAreRefused() {
        String t = SettingsText.write(some());
        assertNull(SettingsText.read(t.substring(0, t.length() - 20))); assertNull(SettingsText.read("hello")); assertNull(SettingsText.read(null));
        assertNull(SettingsText.read(t.replace("\t15\n", "\tx5\n")));
    }
}
