package com.everythingmoe.app;

import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Plain-Java tests for the logic that does not need an Android device: file name
 * cleanup, pack manifest and marker checks, update digest decisions, userscript
 * @require rules, host blocking and the X gate host check. Run with run-tests.ps1.
 */
public final class Tests {

    private static int passed = 0;
    private static int failed = 0;

    private Tests() {
    }

    public static void main(String[] args) throws Exception {
        toolboxNames();
        packValidation();
        digestDecisions();
        userscriptRequires();
        blocking();
        xGate();
        System.out.println("plain-Java tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            throw new IllegalStateException(failed + " plain-Java test(s) failed");
        }
    }

    // ------------------------------------------------------------ assertions

    private static void ok(String name, boolean condition) {
        if (condition) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL  " + name);
        }
    }

    private static void eq(String name, Object expected, Object actual) {
        boolean same = expected == null ? actual == null : expected.equals(actual);
        if (same) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL  " + name + ": expected <" + expected + "> got <" + actual + ">");
        }
    }

    // ------------------------------------------------------ ToolboxBridge

    private static void toolboxNames() {
        eq("safeName keeps a plain name", "report.pdf",
                ToolboxBridge.safeName("report.pdf", "application/pdf"));
        eq("safeName drops folders", "photo.png",
                ToolboxBridge.safeName("../../DCIM/photo.png", "image/png"));
        eq("safeName drops Windows folders", "song.mp3",
                ToolboxBridge.safeName("C:\\Music\\song.mp3", "audio/mpeg"));
        eq("safeName replaces bad characters", "a_b_c.png",
                ToolboxBridge.safeName("a:b?c", "image/png"));
        eq("safeName adds .png", "scan.png", ToolboxBridge.safeName("scan", "image/png"));
        eq("safeName adds .jpg", "pic.jpg", ToolboxBridge.safeName("pic", "image/jpeg"));
        eq("safeName ignores MIME parameters", "pic.jpg",
                ToolboxBridge.safeName("pic", "image/jpeg; charset=binary"));
        eq("safeName falls back to download", "download",
                ToolboxBridge.safeName("...", "application/octet-stream"));
        eq("safeName handles null", "download", ToolboxBridge.safeName(null, null));
        eq("safeName replaces control characters", "a_b", ToolboxBridge.safeName("a\u0007b", ""));
        eq("safeName trims spaces", "note.txt", ToolboxBridge.safeName(" note.txt ", "text/plain"));
        String longName = ToolboxBridge.safeName(repeat('x', 200), "text/plain");
        ok("safeName caps the length", longName.length() <= 124);
        eq("extensionFor text/plain", ".txt", ToolboxBridge.extensionFor("TEXT/PLAIN"));
        eq("extensionFor unknown", "", ToolboxBridge.extensionFor("application/octet-stream"));
        eq("extensionFor null", "", ToolboxBridge.extensionFor(null));
        eq("extensionFor wav alias", ".wav", ToolboxBridge.extensionFor("audio/x-wav"));
    }

    // ------------------------------------------- OfflineToolbox / PackInstaller

    private static void packValidation() {
        ok("OfflineToolbox fallback sha is hex", PackInstaller.isHex(OfflineToolbox.ZIP_SHA256));
        eq("OfflineToolbox fallback sha length", 64, OfflineToolbox.ZIP_SHA256.length());
        ok("OfflineToolbox fallback url is under the allowed prefix",
                OfflineToolbox.DOWNLOAD_URL.startsWith(OfflineToolbox.PACK.allowedUrl));
        ok("OfflineToolbox pack requires index.html",
                Arrays.asList(OfflineToolbox.PACK.requiredFiles).contains("index.html"));
        eq("OfflineToolbox fallback version", 1, OfflineToolbox.PACK.fallback.version);

        ok("isHex accepts lower and upper hex", PackInstaller.isHex("0123456789abcdefABCDEF"));
        ok("isHex rejects a non hex letter", !PackInstaller.isHex("0123456789abcdefg"));
        ok("isHex rejects an empty string", !PackInstaller.isHex(""));
        ok("isHex rejects null", !PackInstaller.isHex(null));

        String hex = OfflineToolbox.ZIP_SHA256;
        String[] three = PackInstaller.markerValue("1", " 2 ", hex + "\n");
        ok("markerValue reads a three line marker", three != null);
        eq("markerValue version", "2", three == null ? null : three[0]);
        eq("markerValue sha", hex, three == null ? null : three[1]);
        String[] legacy = PackInstaller.markerValue("1", hex, null);
        ok("markerValue reads the two line 1.152 marker", legacy != null);
        eq("legacy marker version", "1", legacy == null ? null : legacy[0]);
        ok("markerValue rejects a new schema", PackInstaller.markerValue("2", "1", hex) == null);
        ok("markerValue rejects a missing schema", PackInstaller.markerValue(null, "1", hex) == null);
        ok("markerValue rejects an empty version", PackInstaller.markerValue("1", " ", hex) == null);
        ok("markerValue rejects a short sha", PackInstaller.markerValue("1", "1", "abcd") == null);
        ok("markerValue rejects a non hex sha",
                PackInstaller.markerValue("1", "1", repeat('z', 64)) == null);
        ok("markerValue rejects a marker with only a schema",
                PackInstaller.markerValue("1", null, null) == null);

        PackInstaller.Pack pack = OfflineToolbox.PACK;
        String good = "{\"schema\":1,\"version\":2,\"bytes\":" + OfflineToolbox.ZIP_BYTES
                + ",\"sha256\":\"" + hex + "\",\"url\":\"" + OfflineToolbox.DOWNLOAD_URL
                + "\",\"files\":12,\"unpacked\":345}";
        try {
            PackInstaller.Manifest manifest = PackInstaller.parseManifest(good, pack);
            eq("parseManifest version", 2, manifest.version);
            eq("parseManifest bytes", OfflineToolbox.ZIP_BYTES, manifest.bytes);
            eq("parseManifest files", 12, manifest.files);
            eq("parseManifest unpacked", 345L, manifest.unpacked);
        } catch (Exception e) {
            ok("parseManifest accepts a valid manifest (" + e + ")", false);
        }
        String noCounts = "{\"schema\":1,\"version\":1,\"bytes\":" + OfflineToolbox.ZIP_BYTES
                + ",\"sha256\":\"" + hex + "\",\"url\":\"" + OfflineToolbox.DOWNLOAD_URL + "\"}";
        try {
            PackInstaller.Manifest manifest = PackInstaller.parseManifest(noCounts, pack);
            eq("parseManifest leaves missing files as -1", -1, manifest.files);
            eq("parseManifest leaves missing unpacked as -1", -1L, manifest.unpacked);
        } catch (Exception e) {
            ok("parseManifest accepts a manifest without counts (" + e + ")", false);
        }
        String[] bad = {
                "{\"schema\":2,\"version\":1,\"bytes\":" + OfflineToolbox.ZIP_BYTES
                        + ",\"sha256\":\"" + hex + "\",\"url\":\"" + OfflineToolbox.DOWNLOAD_URL + "\"}",
                "{\"schema\":1,\"version\":0,\"bytes\":" + OfflineToolbox.ZIP_BYTES
                        + ",\"sha256\":\"" + hex + "\",\"url\":\"" + OfflineToolbox.DOWNLOAD_URL + "\"}",
                "{\"schema\":1,\"version\":1,\"bytes\":100,\"sha256\":\"" + hex
                        + "\",\"url\":\"" + OfflineToolbox.DOWNLOAD_URL + "\"}",
                "{\"schema\":1,\"version\":1,\"bytes\":" + OfflineToolbox.ZIP_BYTES
                        + ",\"sha256\":\"abc\",\"url\":\"" + OfflineToolbox.DOWNLOAD_URL + "\"}",
                "{\"schema\":1,\"version\":1,\"bytes\":" + OfflineToolbox.ZIP_BYTES
                        + ",\"sha256\":\"" + hex + "\",\"url\":\"https://evil.example/x.zip\"}",
                "{\"schema\":1,\"version\":1,\"bytes\":" + OfflineToolbox.ZIP_BYTES
                        + ",\"sha256\":\"" + hex + "\",\"url\":\"" + OfflineToolbox.DOWNLOAD_URL
                        + "\",\"files\":0}",
                "{\"schema\":1,\"version\":1,\"bytes\":" + OfflineToolbox.ZIP_BYTES
                        + ",\"sha256\":\"" + hex + "\",\"url\":\"" + OfflineToolbox.DOWNLOAD_URL
                        + "\",\"unpacked\":0}"
        };
        for (int i = 0; i < bad.length; i++) {
            boolean refused = false;
            try {
                PackInstaller.parseManifest(bad[i], pack);
            } catch (Exception e) {
                refused = true;
            }
            ok("parseManifest refuses invalid manifest #" + i, refused);
        }
    }

    // ---------------------------------------------------- AppUpdater

    private static void digestDecisions() {
        String hex = OfflineToolbox.ZIP_SHA256;
        eq("digestVerdict refuses a missing digest", AppUpdater.VERIFY_DIGEST_MISSING,
                AppUpdater.digestVerdict("", hex));
        eq("digestVerdict refuses a digest without the prefix", AppUpdater.VERIFY_DIGEST_MISSING,
                AppUpdater.digestVerdict(hex, hex));
        eq("digestVerdict refuses a short digest", AppUpdater.VERIFY_DIGEST_MISSING,
                AppUpdater.digestVerdict("sha256:abcdef", hex));
        eq("digestVerdict refuses a non hex digest", AppUpdater.VERIFY_DIGEST_MISSING,
                AppUpdater.digestVerdict("sha256:" + repeat('g', 64), hex));
        eq("digestVerdict accepts the matching digest", AppUpdater.VERIFY_OK,
                AppUpdater.digestVerdict("sha256:" + hex, hex.toUpperCase()));
        eq("digestVerdict accepts a digest with spaces", AppUpdater.VERIFY_OK,
                AppUpdater.digestVerdict("  sha256:" + hex + " ", hex));
        eq("digestVerdict blocks a wrong APK", AppUpdater.VERIFY_DIGEST_WRONG,
                AppUpdater.digestVerdict("sha256:" + hex, repeat('0', 64)));
        eq("digestVerdict blocks when no APK hash exists", AppUpdater.VERIFY_DIGEST_WRONG,
                AppUpdater.digestVerdict("sha256:" + hex, null));
        eq("digestVerdict reports only the format when no hash is given", AppUpdater.VERIFY_DIGEST_MISSING,
                AppUpdater.digestVerdict(null, null));
        ok("isHex accepts mixed case", AppUpdater.isHex("aB09"));
        ok("isHex refuses an empty string", !AppUpdater.isHex(""));
        ok("isHex refuses null", !AppUpdater.isHex(null));
        ok("verifyMessage names the digest failure",
                AppUpdater.verifyMessage(AppUpdater.VERIFY_DIGEST_MISSING).contains("SHA-256"));
        ok("verifyMessage names the signer change",
                AppUpdater.verifyMessage(AppUpdater.VERIFY_SIGNER).contains("signing key"));
        ok("verifyMessage has a generic message",
                AppUpdater.verifyMessage(99).length() > 0);
    }

    // ---------------------------------------------------- Userscripts

    private static void userscriptRequires() throws Exception {
        eq("allowedRequireUrl allows unpkg", "https://unpkg.com/lib.js",
                Userscripts.allowedRequireUrl("https://unpkg.com/lib.js"));
        eq("allowedRequireUrl strips the fragment", "https://unpkg.com/lib.js",
                Userscripts.allowedRequireUrl(" https://unpkg.com/lib.js#sha256-abc "));
        eq("allowedRequireUrl allows greasemonkey.github.io", "https://greasemonkey.github.io/x.js",
                Userscripts.allowedRequireUrl("https://greasemonkey.github.io/x.js"));
        eq("allowedRequireUrl refuses http", null,
                Userscripts.allowedRequireUrl("http://unpkg.com/lib.js"));
        eq("allowedRequireUrl refuses another host", null,
                Userscripts.allowedRequireUrl("https://evil.example/lib.js"));
        eq("allowedRequireUrl refuses user info", null,
                Userscripts.allowedRequireUrl("https://user@unpkg.com/lib.js"));
        eq("allowedRequireUrl refuses raw.githubusercontent.com", null,
                Userscripts.allowedRequireUrl("https://raw.githubusercontent.com/a/b.js"));
        eq("allowedRequireUrl refuses null", null, Userscripts.allowedRequireUrl(null));

        String code = "var EM = 1;\n";
        String sha256 = base64(hash("SHA-256", code));
        String sha512 = base64(hash("SHA-512", code));
        String url = "https://unpkg.com/lib.js";
        ok("verifyRequireDigest accepts a sha256 pin",
                Userscripts.verifyRequireDigest(url + "#sha256-" + sha256, code));
        ok("verifyRequireDigest accepts a sha512 pin",
                Userscripts.verifyRequireDigest(url + "#sha512-" + sha512, code));
        ok("verifyRequireDigest accepts a sha384 pin",
                Userscripts.verifyRequireDigest(url + "#sha384-" + base64(hash("SHA-384", code)), code));
        ok("verifyRequireDigest refuses a wrong hash",
                !Userscripts.verifyRequireDigest(url + "#sha256-" + base64(hash("SHA-256", "other")), code));
        ok("verifyRequireDigest refuses changed code",
                !Userscripts.verifyRequireDigest(url + "#sha256-" + sha256, code + "x"));
        ok("verifyRequireDigest refuses an unpinned require",
                !Userscripts.verifyRequireDigest(url, code));
        ok("verifyRequireDigest refuses an empty pin",
                !Userscripts.verifyRequireDigest(url + "#", code));
        ok("verifyRequireDigest refuses an unknown algorithm",
                !Userscripts.verifyRequireDigest(url + "#md5-" + sha256, code));
        ok("verifyRequireDigest refuses a hex digest where base64 is required",
                !Userscripts.verifyRequireDigest(url + "#sha256-" + OfflineToolbox.ZIP_SHA256, code));
        String encoded = sha256.replace("+", "%2B").replace("/", "%2F").replace("=", "%3D");
        ok("verifyRequireDigest accepts an URL encoded pin",
                Userscripts.verifyRequireDigest(url + "#sha256-" + encoded, code));
        ok("verifyRequireDigest handles null", !Userscripts.verifyRequireDigest(null, code));
    }

    // ---------------------------------------------------- Blocker / XGate

    private static void blocking() {
        Set<String> ads = new HashSet<String>(Arrays.asList("ads.example.com", "doubleclick.net"));
        Set<String> trackers = new HashSet<String>(Arrays.asList("tracker.test"));
        Set<String> extra = new HashSet<String>(Arrays.asList("my-ads.local"));
        ok("blocksHost blocks an exact ad host", Blocker.blocksHost("ads.example.com", ads, trackers, extra));
        ok("blocksHost blocks a subdomain of an ad host",
                Blocker.blocksHost("cdn.ads.example.com", ads, trackers, extra));
        ok("blocksHost blocks a parent domain rule",
                Blocker.blocksHost("img.doubleclick.net", ads, trackers, extra));
        ok("blocksHost blocks a tracker host", Blocker.blocksHost("tracker.test", ads, trackers, extra));
        ok("blocksHost blocks a custom host", Blocker.blocksHost("my-ads.local", ads, trackers, extra));
        ok("blocksHost ignores case", Blocker.blocksHost("ADS.Example.COM", ads, trackers, extra));
        ok("blocksHost lets a normal host through",
                !Blocker.blocksHost("example.org", ads, trackers, extra));
        ok("blocksHost lets a lookalike suffix through",
                !Blocker.blocksHost("notads.example.com", ads, trackers, extra));
        ok("blocksHost refuses an empty host", !Blocker.blocksHost("", ads, trackers, extra));
        ok("blocksHost refuses null", !Blocker.blocksHost(null, ads, trackers, extra));
        ok("blocksHost refuses when no lists are loaded",
                !Blocker.blocksHost("ads.example.com", null, trackers, extra));
        ok("blocksHost works without trackers or custom hosts",
                Blocker.blocksHost("ads.example.com", ads, null, null));
        ok("blocksHost blocks a custom parent domain",
                Blocker.blocksHost("x.my-ads.local", ads, null, extra));
        ok("blocksHost does not block the suffix that is only part of a label",
                !Blocker.blocksHost("badads.example.com", ads, trackers, extra));
    }

    private static void xGate() {
        ok("XGate matches x.com", XGate.matches("https://x.com/someone"));
        ok("XGate matches www.x.com", XGate.matches("https://www.x.com/someone"));
        ok("XGate matches twitter.com", XGate.matches("https://twitter.com/someone"));
        ok("XGate matches mobile.twitter.com", XGate.matches("https://mobile.twitter.com/someone"));
        ok("XGate matches with upper case", XGate.matches("HTTPS://X.COM/someone"));
        ok("XGate ignores http", !XGate.matches("http://x.com/someone"));
        ok("XGate ignores another host", !XGate.matches("https://example.com/x.com"));
        ok("XGate ignores a lookalike host", !XGate.matches("https://x.com.evil.example/someone"));
        ok("XGate ignores a subdomain", !XGate.matches("https://api.x.com/someone"));
        ok("XGate ignores null", !XGate.matches(null));
    }

    // ---------------------------------------------------- helpers

    private static String repeat(char c, int count) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < count; i++) {
            out.append(c);
        }
        return out.toString();
    }

    private static byte[] hash(String algorithm, String text) throws Exception {
        MessageDigest digest = MessageDigest.getInstance(algorithm);
        return digest.digest(text.getBytes("UTF-8"));
    }

    private static String base64(byte[] data) {
        return java.util.Base64.getEncoder().encodeToString(data);
    }
}
