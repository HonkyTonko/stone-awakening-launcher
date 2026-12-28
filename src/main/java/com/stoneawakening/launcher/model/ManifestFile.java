package com.stoneawakening.launcher.model;

/**
 * Один серверный файл из manifest.json.
 */
public class ManifestFile {

    private String path;
    private String url;
    private String sha256;
    private long size;

    public ManifestFile() {
    }

    public ManifestFile(String path, String url, String sha256) {
        this(path, url, sha256, 0L);
    }

    public ManifestFile(String path, String url, String sha256, long size) {
        this.path = path;
        this.url = url;
        this.sha256 = sha256;
        this.size = size;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getSha256() {
        return sha256;
    }

    public void setSha256(String sha256) {
        this.sha256 = sha256;
    }

    public long getSize() {
        return size;
    }

    public void setSize(long size) {
        this.size = size;
    }
}
