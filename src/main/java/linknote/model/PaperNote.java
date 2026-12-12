package linknote.model;

import java.nio.file.Path;
import java.util.UUID;

/** Paper specialization uses the same identity and persistence contract as Note. */
public final class PaperNote extends Note {
    private final PaperData paper;
    public PaperNote(UUID id, String title, Path path, String yaml, String body, String fingerprint, PaperData paper) {
        super(id, title, path, yaml, body, fingerprint);
        this.paper = paper;
    }
    public PaperData paper() { return paper; }
    @Override public boolean equals(Object other) {
        return super.equals(other) && paper.fields().equals(((PaperNote) other).paper.fields());
    }
    @Override public int hashCode() { return 31 * super.hashCode() + paper.fields().hashCode(); }
    @Override public boolean isPaper() { return true; }
}
