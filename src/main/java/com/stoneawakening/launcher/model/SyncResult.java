package com.stoneawakening.launcher.model;

import java.util.ArrayList;
import java.util.List;

/** Итог синхронизации серверных файлов. */
public class SyncResult {

    private int downloaded;
    private int updated;
    private int removed;
    private int skipped;
    private final List<String> errors = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private final List<String> removedPaths = new ArrayList<>();
    private final List<String> downloadedPaths = new ArrayList<>();
    private final List<String> updatedPaths = new ArrayList<>();
    private final List<String> skippedPaths = new ArrayList<>();

    public int getDownloaded() {
        return downloaded;
    }

    public void incDownloaded(String path) {
        downloaded++;
        downloadedPaths.add(path);
    }

    public int getUpdated() {
        return updated;
    }

    public void incUpdated(String path) {
        updated++;
        updatedPaths.add(path);
    }

    public int getRemoved() {
        return removed;
    }

    public void incRemoved(String path) {
        removed++;
        removedPaths.add(path);
    }

    public int getSkipped() {
        return skipped;
    }

    public void incSkipped(String path) {
        skipped++;
        skippedPaths.add(path);
    }

    public List<String> getErrors() {
        return errors;
    }

    public void addError(String error) {
        errors.add(error);
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public void addWarning(String warning) {
        warnings.add(warning);
    }

    public List<String> getRemovedPaths() {
        return removedPaths;
    }

    public List<String> getDownloadedPaths() {
        return downloadedPaths;
    }

    public List<String> getUpdatedPaths() {
        return updatedPaths;
    }

    public List<String> getSkippedPaths() {
        return skippedPaths;
    }

    public boolean hasFailures() {
        return !errors.isEmpty();
    }

    public String summary() {
        return "скачано: " + downloaded + ", обновлено: " + updated + ", удалено: " + removed
                + ", без изменений/пропущено: " + skipped + ", ошибок: " + errors.size();
    }
}
