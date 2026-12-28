package com.svtmatch.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

final class Updater {
    static final String REPO = "Kurtis-Lam/svt-match";
    static final String LATEST_RELEASE_URL = "https://api.github.com/repos/" + REPO + "/releases/latest";
    static final String RELEASES_PAGE_URL = "https://github.com/" + REPO + "/releases/latest";
    private static final int MAX_REDIRECTS = 5;

    interface Http {
        Reply send(String method, String url, Map<String, String> headers) throws IOException;
    }

    static final class Reply {
        final int status;
        final String body;

        Reply(int status, String body) {
            this.status = status;
            this.body = body;
        }
    }

    static final class Release {
        final String version;
        final String tag;
        final String apkUrl;
        final String pageUrl;
        final String notes;
        final long sizeBytes;

        Release(String version, String tag, String apkUrl, String pageUrl, String notes, long sizeBytes) {
            this.version = version;
            this.tag = tag;
            this.apkUrl = apkUrl;
            this.pageUrl = pageUrl;
            this.notes = notes;
            this.sizeBytes = sizeBytes;
        }
    }

    interface ProgressListener {
        void onProgress(int percent, long downloadedBytes, long totalBytes);
    }

    static final Http NETWORK = new Http() {
        public Reply send(String method, String url, Map<String, String> headers) throws IOException {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            try {
                c.setRequestMethod(method);
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                c.setInstanceFollowRedirects(true);
                for (Map.Entry<String, String> h : headers.entrySet()) {
                    c.setRequestProperty(h.getKey(), h.getValue());
                }
                int status = c.getResponseCode();
                InputStream in = status < 400 ? c.getInputStream() : c.getErrorStream();
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                if (in != null) {
                    byte[] chunk = new byte[8192];
                    int n;
                    while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
                    in.close();
                }
                return new Reply(status, buf.toString("UTF-8"));
            } finally {
                c.disconnect();
            }
        }
    };

    static String normalizeVersion(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1).trim();
        return s;
    }

    static int compareVersions(String a, String b) {
        int[] pa = parseVersionParts(a);
        int[] pb = parseVersionParts(b);
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int va = i < pa.length ? pa[i] : 0;
            int vb = i < pb.length ? pb[i] : 0;
            if (va != vb) return va < vb ? -1 : 1;
        }
        return 0;
    }

    private static int[] parseVersionParts(String raw) {
        String s = normalizeVersion(raw);
        int dash = s.indexOf('-');
        if (dash >= 0) s = s.substring(0, dash);
        if (s.length() == 0) return new int[]{0};
        String[] tokens = s.split("\\.");
        int[] parts = new int[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            try {
                parts[i] = Integer.parseInt(tokens[i].trim());
            } catch (NumberFormatException e) {
                parts[i] = 0;
            }
        }
        return parts;
    }

    static boolean isUpdateRequired(String currentVersion, String latestVersion) {
        String cur = normalizeVersion(currentVersion);
        String latest = normalizeVersion(latestVersion);
        if (cur.length() == 0 || latest.length() == 0) return false;
        return compareVersions(cur, latest) < 0;
    }

    static Release parseRelease(String json) throws IOException {
        try {
            JSONObject obj = new JSONObject(json);
            String tag = obj.optString("tag_name", "").trim();
            String version = normalizeVersion(tag);
            if (version.length() == 0) throw new IOException("Release has no tag_name.");
            String pageUrl = obj.optString("html_url", RELEASES_PAGE_URL).trim();
            if (pageUrl.length() == 0) pageUrl = RELEASES_PAGE_URL;
            String notes = obj.optString("body", "").trim();

            String apkUrl = "";
            long sizeBytes = -1;
            JSONArray assets = obj.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.optJSONObject(i);
                    if (asset == null) continue;
                    String name = asset.optString("name", "");
                    String url = asset.optString("browser_download_url", "");
                    if (name.toLowerCase(Locale.ROOT).endsWith(".apk") && url.startsWith("https://")) {
                        apkUrl = url;
                        sizeBytes = asset.optLong("size", -1);
                        break;
                    }
                }
            }
            return new Release(version, tag, apkUrl, pageUrl, notes, sizeBytes);
        } catch (JSONException e) {
            throw new IOException("Could not parse GitHub release response: " + e.getMessage(), e);
        }
    }

    static Release fetchLatest(Http http) throws IOException {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("Accept", "application/vnd.github+json");
        headers.put("User-Agent", "SVTMatch-Android");
        Reply reply = http.send("GET", LATEST_RELEASE_URL, headers);
        if (reply.status < 200 || reply.status >= 300) {
            throw new IOException("GitHub returned HTTP " + reply.status);
        }
        return parseRelease(reply.body);
    }

    static void downloadApk(String url, File dest, ProgressListener listener) throws IOException {
        if (url == null || !url.startsWith("https://")) {
            throw new IOException("Invalid APK download URL.");
        }
        File parent = dest.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create update folder.");
        }
        File tmp = new File(parent, dest.getName() + ".part");
        String currentUrl = url;
        HttpURLConnection conn = null;
        try {
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                if (!currentUrl.startsWith("https://")) {
                    throw new IOException("Refusing non-HTTPS redirect.");
                }
                conn = (HttpURLConnection) new URL(currentUrl).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(60000);
                conn.setInstanceFollowRedirects(false);
                conn.setRequestProperty("User-Agent", "SVTMatch-Android");
                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String next = conn.getHeaderField("Location");
                    conn.disconnect();
                    conn = null;
                    if (next == null || next.length() == 0) {
                        throw new IOException("Redirect missing Location header.");
                    }
                    currentUrl = new URL(new URL(currentUrl), next).toString();
                    continue;
                }
                if (code < 200 || code >= 300) {
                    throw new IOException("Download failed (HTTP " + code + ").");
                }
                long total = conn.getContentLengthLong();
                InputStream in = conn.getInputStream();
                FileOutputStream out = new FileOutputStream(tmp);
                try {
                    byte[] buf = new byte[16384];
                    long done = 0;
                    int lastPct = -1;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        done += n;
                        if (listener != null) {
                            int pct = total > 0 ? (int) Math.min(100, (done * 100) / total) : -1;
                            if (pct != lastPct || total <= 0) {
                                lastPct = pct;
                                listener.onProgress(pct, done, total);
                            }
                        }
                    }
                    out.flush();
                } finally {
                    out.close();
                    in.close();
                }
                if (dest.exists() && !dest.delete()) {
                    throw new IOException("Could not replace previous update file.");
                }
                if (!tmp.renameTo(dest)) {
                    throw new IOException("Could not finalize downloaded APK.");
                }
                return;
            }
            throw new IOException("Too many redirects while downloading APK.");
        } catch (IOException e) {
            if (tmp.exists()) tmp.delete();
            throw e;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    static String formatBytes(long bytes) {
        if (bytes < 0) return "";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.0f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
