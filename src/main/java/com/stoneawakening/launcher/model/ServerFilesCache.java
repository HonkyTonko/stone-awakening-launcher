package com.stoneawakening.launcher.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Строгий белый список файлов, которыми управляет лаунчер, и ревизия серверного набора.
 *
 * <p>В файле хранятся ТОЛЬКО относительные пути, скачанные лаунчером из manifest.json.
 * Всё, чего нет в этом списке, является собственностью игрока и не должно изменяться
 * или удаляться лаунчером.</p>
 */
public class ServerFilesCache {

    /** Ревизия набора серверных файлов (filesRevision из manifest.json), с которым синхронизирован кэш. */
    private String revision;
    private List<Entry> files = new ArrayList<>();

    public ServerFilesCache() {
    }

    public ServerFilesCache(List<String> paths) {
        this(null, paths);
    }

    public ServerFilesCache(String revision, List<String> paths) {
        this.revision = revision;
        if (paths != null) {
            paths.stream().sorted().forEach(path -> files.add(new Entry(path)));
        }
    }

    public String getRevision() {
        return revision;
    }

    public void setRevision(String revision) {
        this.revision = revision;
    }

    public List<Entry> getFiles() {
        return files == null ? List.of() : files;
    }

    public void setFiles(List<Entry> files) {
        this.files = files == null ? new ArrayList<>() : new ArrayList<>(files);
    }

    /** Уникальные нормализованные пути из кэша. */
    public Set<String> pathSet() {
        Set<String> result = new LinkedHashSet<>();
        for (Entry entry : getFiles()) {
            if (entry != null && entry.getPath() != null && !entry.getPath().isBlank()) {
                result.add(entry.getPath());
            }
        }
        return result;
    }

    public static class Entry {
        private String path;

        public Entry() {
        }

        public Entry(String path) {
            this.path = path;
        }

        public String getPath() {
            return path;
        }

        public void setPath(String path) {
            this.path = path;
        }
    }
}
