package com.stoneawakening.launcher.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Единый манифест обновлений (manifest.json из репозитория stone-awakening-updates).
 *
 * <p>Плоские поля {@code launcherVersion}, {@code launcherDownloadUrl} и {@code files}
 * сохранены для совместимости; новые поля ({@code launcherSha256}, {@code launcherSize},
 * {@code filesRevision}, {@code minLauncherVersion}) появились в схеме 2.</p>
 */
public class Manifest {

    private int schema;
    private String generatedAt;
    private String launcherVersion;
    private String launcherDownloadUrl;
    private String launcherSha256;
    private long launcherSize;
    private String launcherNotes;
    private String minLauncherVersion;
    private String filesRevision;
    private List<ManifestFile> files = new ArrayList<>();

    public Manifest() {
    }

    public Manifest(String launcherVersion, String launcherDownloadUrl, List<ManifestFile> files) {
        this.launcherVersion = launcherVersion;
        this.launcherDownloadUrl = launcherDownloadUrl;
        this.files = files == null ? new ArrayList<>() : new ArrayList<>(files);
    }

    public int getSchema() {
        return schema;
    }

    public void setSchema(int schema) {
        this.schema = schema;
    }

    public String getGeneratedAt() {
        return generatedAt;
    }

    public void setGeneratedAt(String generatedAt) {
        this.generatedAt = generatedAt;
    }

    public String getLauncherVersion() {
        return launcherVersion;
    }

    public void setLauncherVersion(String launcherVersion) {
        this.launcherVersion = launcherVersion;
    }

    public String getLauncherDownloadUrl() {
        return launcherDownloadUrl;
    }

    public void setLauncherDownloadUrl(String launcherDownloadUrl) {
        this.launcherDownloadUrl = launcherDownloadUrl;
    }

    public String getLauncherSha256() {
        return launcherSha256;
    }

    public void setLauncherSha256(String launcherSha256) {
        this.launcherSha256 = launcherSha256;
    }

    public long getLauncherSize() {
        return launcherSize;
    }

    public void setLauncherSize(long launcherSize) {
        this.launcherSize = launcherSize;
    }

    public String getLauncherNotes() {
        return launcherNotes;
    }

    public void setLauncherNotes(String launcherNotes) {
        this.launcherNotes = launcherNotes;
    }

    public String getMinLauncherVersion() {
        return minLauncherVersion;
    }

    public void setMinLauncherVersion(String minLauncherVersion) {
        this.minLauncherVersion = minLauncherVersion;
    }

    public String getFilesRevision() {
        return filesRevision;
    }

    public void setFilesRevision(String filesRevision) {
        this.filesRevision = filesRevision;
    }

    public List<ManifestFile> getFiles() {
        return files == null ? List.of() : files;
    }

    public void setFiles(List<ManifestFile> files) {
        this.files = files == null ? new ArrayList<>() : new ArrayList<>(files);
    }
}
