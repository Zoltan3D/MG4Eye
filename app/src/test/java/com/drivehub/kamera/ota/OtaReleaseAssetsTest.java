package com.drivehub.kamera.ota;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OtaReleaseAssetsTest {
    @Test public void acceptsOnlyThisProjectsReleaseAssets() {
        assertTrue(OtaReleaseAssets.isTrustedAssetUrl(
                "https://github.com/Zoltan3D/MG4Eye/releases/download/v0.3.2/MG4Eye-0.3.2.apk"));
        assertTrue(OtaReleaseAssets.isTrustedAssetUrl(
                "https://github.com/Zoltan3D/MG4Eye/releases/download/v0.3.2/MG4Eye-0.3.2.apk.sha256"));
    }

    @Test public void refusesEveryOtherOrigin() {
        String[] refused = {
                null, "",
                "http://github.com/Zoltan3D/MG4Eye/releases/download/v1/a.apk",
                "https://github.com/someone/MG4Eye/releases/download/v1/a.apk",
                "https://github.com/Zoltan3D/MG4Eye-fork/releases/download/v1/a.apk",
                "https://github.com/Zoltan3D/MG4Eye/raw/main/a.apk",
                "https://github.com.attacker.example/Zoltan3D/MG4Eye/releases/download/v1/a.apk",
                "https://user@github.com/Zoltan3D/MG4Eye/releases/download/v1/a.apk",
                "https://github.com:8443/Zoltan3D/MG4Eye/releases/download/v1/a.apk",
                "https://github.com/Zoltan3D/MG4Eye/releases/download/../../../x/a.apk",
                "https://gitlab.com/someone/mg4-360-camera-app/-/package_files/a.apk",
                "https://github.com/jamakr4/MG4-360-Camera-App/releases/download/v9/a.apk",
                "https://example.com/a.apk",
                "file:///sdcard/Download/a.apk",
        };
        for (String url : refused) assertFalse(String.valueOf(url), OtaReleaseAssets.isTrustedAssetUrl(url));
    }

    @Test public void versionsAreComparedAsNumbers() {
        assertTrue(OtaReleaseFetcher.compareVersions("v0.3.10", "0.3.9") > 0);
        assertTrue(OtaReleaseFetcher.compareVersions("v0.3.2", "0.3.2") == 0);
        assertTrue(OtaReleaseFetcher.compareVersions("0.3.1", "0.3.2") < 0);
    }
    @Test public void aRunNumberIsNotAVersion() {
        assertTrue(OtaReleaseFetcher.isVersionTag("v0.3.2"));
        assertFalse(OtaReleaseFetcher.isVersionTag("test-5"));
        assertFalse(OtaReleaseFetcher.isVersionTag(""));
    }
    @Test public void looksAgainAfterAPauseOrWhenTheClockJumpedBack() {
        assertTrue(OtaWatch.due(1000, 0));
        assertFalse(OtaWatch.due(10_000_000, 10_000_000 - 60_000));
        assertTrue(OtaWatch.due(10_000_000, 10_000_000 - OtaWatch.PAUSE_MS));
        assertTrue(OtaWatch.due(5, 10_000_000));
    }
}
