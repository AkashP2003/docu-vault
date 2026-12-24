package com.docuvault.update;

/** Public GitHub release configuration for DocuVault updates. */
public final class UpdateConfig {
    public static final String GITHUB_USERNAME = "AkashP2003";
    public static final String GITHUB_REPOSITORY = "docu-vault";
    public static final String LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/" + GITHUB_USERNAME + "/" + GITHUB_REPOSITORY + "/releases/latest";
    /** Release tags are used as the version portion, for example v1.5 -> DocuVault-v1.5.apk. */
    public static final String APK_ASSET_NAME_PATTERN = "DocuVault-%s.apk";
    public static final String VERSION_METADATA_ASSET_NAME = "docuvault-release.json";
    public static final String PREFERENCES_NAME = "update_checker";
    public static final String KEY_LAST_CHECK_MILLIS = "last_check_millis";
    public static final String KEY_LAST_NOTIFIED_VERSION_CODE = "last_notified_version_code";
    public static final long AUTOMATIC_CHECK_INTERVAL_MILLIS = 24L * 60L * 60L * 1000L;

    private UpdateConfig() { }
}
