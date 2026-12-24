package com.docuvault.update;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the public latest GitHub release and returns only the configured APK asset. */
public final class GitHubUpdateChecker {
    private static final String TAG = "DocuVaultUpdates";
    private static final int CONNECT_TIMEOUT_MILLIS = 12_000;
    private static final int READ_TIMEOUT_MILLIS = 20_000;
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;
    private static final Pattern VERSION_CODE_PATTERN = Pattern.compile(
            "(?im)^\\s*version[-_ ]?code\\s*[:=]\\s*(\\d+)\\s*$");

    private GitHubUpdateChecker() { }

    public static final class Release {
        public final String tagName;
        public final String versionName;
        public final long versionCode;
        public final String releaseNotes;
        public final String apkUrl;

        Release(String tagName, String versionName, long versionCode, String releaseNotes, String apkUrl) {
            this.tagName = tagName;
            this.versionName = versionName;
            this.versionCode = versionCode;
            this.releaseNotes = releaseNotes;
            this.apkUrl = apkUrl;
        }
    }

    /** Runs on a worker thread. Throws IOException with a user-safe message for expected failures. */
    public static Release checkLatest() throws IOException {
        String response = getHttpsText(UpdateConfig.LATEST_RELEASE_API_URL, true);
        final JSONObject release;
        try {
            release = new JSONObject(response);
        } catch (JSONException error) {
            throw new IOException("GitHub returned release information that DocuVault could not read.");
        }

        String tag = release.optString("tag_name", "").trim();
        if (tag.isEmpty()) throw new IOException("The latest GitHub release is missing its version tag.");
        if (!tag.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")) {
            throw new IOException("The latest GitHub release has an invalid version tag.");
        }
        String assetName = String.format(Locale.ROOT, UpdateConfig.APK_ASSET_NAME_PATTERN, tag);
        String apkUrl = null;
        String metadataUrl = null;
        JSONArray assets = release.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null) continue;
                String name = asset.optString("name", "");
                String url = asset.optString("browser_download_url", "");
                if (assetName.equals(name)) apkUrl = requireHttps(url, "APK download");
                if (UpdateConfig.VERSION_METADATA_ASSET_NAME.equals(name)) {
                    metadataUrl = requireHttps(url, "version metadata");
                }
            }
        }
        if (apkUrl == null) throw new IOException("The latest release does not contain " + assetName + ".");

        String notes = release.optString("body", "");
        Long versionCode = parseVersionCode(notes);
        String versionName = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
        if (versionCode == null && metadataUrl != null) {
            try {
                JSONObject metadata = new JSONObject(getHttpsText(metadataUrl, false));
                long parsed = metadata.optLong("versionCode", -1);
                if (parsed > 0) versionCode = parsed;
                String metadataName = metadata.optString("versionName", "").trim();
                if (!metadataName.isEmpty()) versionName = metadataName;
            } catch (JSONException error) {
                throw new IOException("The release version metadata file is invalid.");
            }
        }
        if (versionCode == null || versionCode <= 0) {
            throw new IOException("The latest release is missing a valid Version-Code. Ask the publisher to add it to the release notes.");
        }
        String releaseName = release.optString("name", "").trim();
        if (!releaseName.isEmpty()) versionName = releaseName;
        return new Release(tag, versionName, versionCode, notes.trim(), apkUrl);
    }

    private static Long parseVersionCode(String notes) {
        Matcher matcher = VERSION_CODE_PATTERN.matcher(notes == null ? "" : notes);
        if (!matcher.find()) return null;
        try { return Long.parseLong(matcher.group(1)); }
        catch (NumberFormatException error) { return null; }
    }

    private static String requireHttps(String value, String description) throws IOException {
        try {
            URL url = new URL(value);
            if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getHost().isEmpty()) {
                throw new IOException("The release has an unsafe " + description + " link.");
            }
            return url.toString();
        } catch (IllegalArgumentException error) {
            throw new IOException("The release has an invalid " + description + " link.");
        }
    }

    private static String getHttpsText(String address, boolean githubApi) throws IOException {
        requireHttps(address, "GitHub API");
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MILLIS);
            connection.setReadTimeout(READ_TIMEOUT_MILLIS);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", "DocuVault-Android-Update-Checker");
            if (githubApi) connection.setRequestProperty("Accept", "application/vnd.github+json");
            int status = connection.getResponseCode();
            if (status == HttpURLConnection.HTTP_NOT_FOUND) throw new IOException("No published GitHub release was found.");
            if (status == HttpURLConnection.HTTP_FORBIDDEN || status == 429) throw new IOException("GitHub is temporarily limiting update checks. Try again later.");
            if (status >= 500) throw new IOException("GitHub is temporarily unavailable. Try again later.");
            if (status < 200 || status >= 300) throw new IOException("Could not read the latest GitHub release.");
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > MAX_RESPONSE_BYTES) throw new IOException("The GitHub release response is too large.");
                    output.write(buffer, 0, count);
                }
                return output.toString(StandardCharsets.UTF_8.name());
            }
        } catch (IOException error) {
            if (error instanceof java.net.UnknownHostException || error instanceof java.net.SocketTimeoutException) {
                throw new IOException("Could not connect to GitHub. Check your internet connection and try again.");
            }
            String message=error.getMessage()==null?"":error.getMessage();
            if(message.startsWith("GitHub ")||message.startsWith("No published ")||message.startsWith("Could not ")||message.startsWith("The "))throw error;
            Log.w(TAG, "Update metadata request failed", error);
            throw new IOException("Could not connect securely to GitHub. Check your connection and try again.");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }
}
