package kz.qurity.mdm.launcher.json;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Снимок каталога устройства (B3): {@code PUT /rest/plugins/devicefiles/list/{number}}.
 *
 * <p>Ответ на команду {@code LIST_FILES}. Артефакт здесь <b>не создаётся</b> — иначе в
 * списке артефактов навсегда висела бы запись «ожидает устройство».
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class FileListingRequest {

    /** Жёсткий предел числа записей в одном снимке (значение должно совпадать с сервером). */
    public static final int MAX_ENTRIES = 2000;

    private String path;
    private java.util.List<FileEntry> entries;
    private Boolean truncated;

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public java.util.List<FileEntry> getEntries() {
        return entries;
    }

    public void setEntries(java.util.List<FileEntry> entries) {
        this.entries = entries;
    }

    public Boolean getTruncated() {
        return truncated;
    }

    public void setTruncated(Boolean truncated) {
        this.truncated = truncated;
    }

    /** Одна запись каталога. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FileEntry {
        private String name;
        private String path;
        private Boolean directory;
        private Long size;
        private Long lastModified;
        private Boolean readable;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getPath() {
            return path;
        }

        public void setPath(String path) {
            this.path = path;
        }

        public Boolean getDirectory() {
            return directory;
        }

        public void setDirectory(Boolean directory) {
            this.directory = directory;
        }

        public Long getSize() {
            return size;
        }

        public void setSize(Long size) {
            this.size = size;
        }

        public Long getLastModified() {
            return lastModified;
        }

        public void setLastModified(Long lastModified) {
            this.lastModified = lastModified;
        }

        public Boolean getReadable() {
            return readable;
        }

        public void setReadable(Boolean readable) {
            this.readable = readable;
        }
    }
}
