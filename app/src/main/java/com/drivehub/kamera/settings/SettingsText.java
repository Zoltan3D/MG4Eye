package com.drivehub.kamera.settings;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/** Settings as readable text, one per line. Knows which entries are choices of the driver and which only describe the moment. */
public final class SettingsText {
    static final String HEAD = "mg4eye-settings 1";
    /** States, paths of a certain stick, and running jobs: restoring them would do harm. */
    private static final String[] NOT_KEPT = {"recordingActiveCameras", "recordingTotalCameras", "recordingStatus", "recordingLastError", "event", "surveillance", "dashcamUsbVolumeId",
            "dashcamUsbRelativePath", "dashcamActual", "dashcamStorageDiagnostic", "dashcamLastNameMs", "dashcamStatusIcon", "externalCamera", "oemAvmActive", "oemCameraAccessBlocked",
            "oemTakeoverYield", "oemLaunchAttempted", "pending", "ambient", "mosaicAbsence", "mosaicParkedKerb", "settingsBackup", "testRecordEnabled", "fault", "failure", "speedStep", "fineSpeed", "ota"};
    private static final String[] KEPT_ANYWAY = {"ambientBrightnessEnabled", "dashcamStatusIconX", "dashcamStatusIconY"};
    private SettingsText() {}

    static boolean kept(String key) {
        for (String k : KEPT_ANYWAY) if (key.equals(k)) return true;
        for (String k : NOT_KEPT) if (key.startsWith(k)) return false;
        return true;
    }

    /** @param stores settings by the name of their store */
    public static String write(Map<String, Map<String, ?>> stores) {
        StringBuilder s = new StringBuilder(HEAD).append('\n');
        for (Map.Entry<String, Map<String, ?>> store : new TreeMap<>(stores).entrySet()) for (Map.Entry<String, ?> e : new TreeMap<String, Object>(store.getValue()).entrySet()) {
            Object v = e.getValue();
            char type = v instanceof Boolean ? 'b' : v instanceof Integer ? 'i' : v instanceof Long ? 'l' : v instanceof Float ? 'f' : v instanceof String ? 's' : 0;
            if (type == 0 || !kept(e.getKey())) continue;
            s.append(store.getKey()).append('\t').append(type).append('\t').append(e.getKey()).append('\t').append(escape(String.valueOf(v))).append('\n');
        }
        // Tells a complete file from one cut off when the power went.
        return s.append("end\n").toString();
    }

    /** @return the stores, or null when the file is foreign, damaged or incomplete */
    public static Map<String, Map<String, Object>> read(String text) {
        if (text == null || !text.startsWith(HEAD + "\n") || !text.endsWith("\nend\n")) return null;
        Map<String, Map<String, Object>> out = new HashMap<>();
        for (String line : text.split("\n")) {
            String[] p = line.split("\t", -1);
            if (p.length != 4 || p[1].length() != 1 || !kept(p[2])) continue;
            Object v;
            String raw = unescape(p[3]);
            try {
                switch (p[1].charAt(0)) {
                    case 'b': v = Boolean.valueOf(raw); break;
                    case 'i': v = Integer.valueOf(raw); break;
                    case 'l': v = Long.valueOf(raw); break;
                    case 'f': v = Float.valueOf(raw); break;
                    case 's': v = raw; break;
                    default: continue;
                }
            } catch (NumberFormatException damaged) { return null; }
            Map<String, Object> store = out.get(p[0]);
            if (store == null) out.put(p[0], store = new HashMap<>());
            store.put(p[2], v);
        }
        return Collections.unmodifiableMap(out);
    }
    private static String escape(String s) { return s.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t").replace("\r", "\\r"); }
    private static String unescape(String s) {
        StringBuilder o = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 == s.length()) { o.append(c); continue; }
            char n = s.charAt(++i);
            o.append(n == 'n' ? '\n' : n == 't' ? '\t' : n == 'r' ? '\r' : n);
        }
        return o.toString();
    }
}
