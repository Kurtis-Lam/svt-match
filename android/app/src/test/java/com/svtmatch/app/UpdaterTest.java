package com.svtmatch.app;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class UpdaterTest {
    private static int passed;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("FAILED: " + name);
        passed++;
    }

    private static final class FakeHttp implements Updater.Http {
        final List<String> urls = new ArrayList<String>();
        final int status;
        final String body;

        FakeHttp(int status, String body) {
            this.status = status;
            this.body = body;
        }

        public Updater.Reply send(String method, String url, Map<String, String> headers) throws IOException {
            urls.add(url);
            return new Updater.Reply(status, body);
        }
    }

    public static void main(String[] args) throws Exception {
        check(Updater.normalizeVersion("v1.2.3").equals("1.2.3"), "normalizes v prefix");
        check(Updater.compareVersions("1.0.0", "1.1.0") < 0, "detects newer minor version");
        check(Updater.compareVersions("1.10.0", "1.2.9") > 0, "compares version numbers numerically");
        check(Updater.compareVersions("v1.0.0", "1.0.0") == 0, "equal versions match");
        check(Updater.isUpdateRequired("1.0.0", "v1.0.1"), "forces update when older");
        check(!Updater.isUpdateRequired("1.0.0", "v1.0.0"), "no update when current");
        check(!Updater.isUpdateRequired("1.2.0", "v1.0.0"), "no update when ahead");

        FakeHttp gh = new FakeHttp(200,
                "{\"tag_name\":\"v1.1.0\","
                        + "\"html_url\":\"https://github.com/Kurtis-Lam/svt-match/releases/tag/v1.1.0\","
                        + "\"body\":\"New release\","
                        + "\"assets\":[{\"name\":\"SVTMatch-v1.1.0.apk\","
                        + "\"browser_download_url\":\"https://github.com/Kurtis-Lam/svt-match/releases/download/v1.1.0/SVTMatch-v1.1.0.apk\","
                        + "\"size\":654321}]}");
        Updater.Release rel = Updater.fetchLatest(gh);
        check(gh.urls.get(0).equals(Updater.LATEST_RELEASE_URL), "calls GitHub latest release API");
        check(rel.version.equals("1.1.0") && rel.apkUrl.endsWith("SVTMatch-v1.1.0.apk")
                && rel.sizeBytes == 654321 && rel.notes.equals("New release"), "parses release and APK asset");

        System.out.println(passed + " checks passed");
    }
}
