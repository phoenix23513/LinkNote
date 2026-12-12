package linknote.model;

import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;

/** Immutable disk snapshot; editor buffers never mutate this object. */
public class Note {
    private final UUID id;
    private final String title, yaml, body, fingerprint;
    private final Path path;
    public Note(UUID id, String title, Path path, String yaml, String body, String fingerprint) {
        this.id = Objects.requireNonNull(id);
        this.title = Objects.requireNonNull(title);
        this.path = Objects.requireNonNull(path);
        this.yaml = yaml;
        this.body = Objects.requireNonNull(body);
        this.fingerprint = Objects.requireNonNull(fingerprint);
    }
    public UUID id() { return id; }
    public String title() { return title; }
    public Path path() { return path; }
    public String yaml() { return yaml; }
    public String body() { return body; }
    public String fingerprint() { return fingerprint; }
    public boolean isPaper() { return false; }
    @Override public boolean equals(Object other) {
        if (other == this) return true;
        if (other == null || getClass() != other.getClass()) return false;
        Note note = (Note) other;
        return id.equals(note.id) && title.equals(note.title) && path.equals(note.path) && Objects.equals(yaml, note.yaml)
                && body.equals(note.body) && fingerprint.equals(note.fingerprint);
    }
    @Override public int hashCode() { return Objects.hash(id, title, path, yaml, body, fingerprint); }
    @Override public String toString() { return title + "（" + path + "）"; }
}
