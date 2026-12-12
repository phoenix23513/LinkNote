package linknote.storage;

import linknote.links.*;
import linknote.model.*;
import linknote.ui.MarkdownPreview;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/** Single vault coordinator: persistence succeeds before derived state is replaced. */
public final class NoteService {
    private final MarkdownNoteRepository repository;
    private final MarkdownPreview markdown = new MarkdownPreview();
    private final UUID session = UUID.randomUUID();
    private long generation;
    private List<Note> notes = List.of();
    private List<String> problems = List.of();
    private NoteCatalog catalog;
    private LinkIndex index;
    public NoteService(MarkdownNoteRepository repository) throws IOException {
        this.repository = repository;
        refresh();
    }
    public UUID session() { return session; }
    public long generation() { return generation; }
    public MarkdownNoteRepository repository() { return repository; }
    public List<Note> notes() { return notes; }
    public List<String> problems() { return problems; }
    public NoteCatalog catalog() { return catalog; }
    public LinkIndex index() { return index; }
    public void refresh() throws IOException {
        var pending = repository.pendingRenames();
        if (!pending.isEmpty()) throw new IOException("存在未完成重命名，必须先恢复：" + pending);
        var scanned = repository.scan();
        var nextCatalog = new NoteCatalog(repository.root(), scanned.notes());
        var nextIndex = new LinkIndex(nextCatalog, scanned.notes(), markdown::wikiTargets);
        notes = scanned.notes();
        problems = scanned.problems();
        catalog = nextCatalog;
        index = nextIndex;
        generation++;
    }
    public Note save(Note original, String title, String body, PaperData paper) throws IOException {
        if (!original.title().equals(title.strip())) return rename(original, original.path(), title, body, paper);
        Note result = repository.save(original, title, body, paper);
        refresh();
        return result;
    }
    public Note rename(Note original, Path destination, String title, String body, PaperData paper) throws IOException {
        // Refresh first. Keep original fingerprint so an external target edit still conflicts.
        refresh();
        String relative = repository.root().relativize(destination.toAbsolutePath().normalize()).toString().replace('\\', '/');
        if (!relative.endsWith(".md")) throw new IOException("目标必须是 .md 文件");
        String target = relative.substring(0, relative.length() - 3);
        if (!target.contains("/")) target = "./" + target;
        List<MarkdownNoteRepository.Change> changes = new ArrayList<>();
        String rewritten = markdown.rewrite(body, catalog, original.id(), target);
        changes.add(new MarkdownNoteRepository.Change(original, destination, title, rewritten, paper));
        for (Note source : notes) {
            if (source.id().equals(original.id())) continue;
            String updated = markdown.rewrite(source.body(), catalog, original.id(), target);
            if (!updated.equals(source.body())) changes.add(new MarkdownNoteRepository.Change(source, source.path(), source.title(), updated,
                    source instanceof PaperNote p ? p.paper() : null));
        }
        List<Note> saved = repository.commitChanges(changes);
        refresh();
        return saved.getFirst();
    }
    public Note create(Path directory, String title, boolean paper) throws IOException {
        Note created = repository.create(directory, title, paper);
        refresh();
        return created;
    }
    public void delete(Note note) throws IOException { repository.delete(note); refresh(); }
    public Note restore(MarkdownNoteRepository.Recovery recovery) throws IOException {
        Note restored = repository.restore(recovery); refresh(); return restored;
    }
    public record SearchHit(Note note, String path, String snippet) { }
    public List<SearchHit> search(String query) {
        String stripped = query.strip().toLowerCase(Locale.ROOT);
        if (stripped.isEmpty()) return notes.stream().map(note -> hit(note, "")).toList();
        var terms = stripped.split("\\s+");
        return notes.stream().filter(note -> {
            String text = (note.title() + "\n" + note.body()).toLowerCase(Locale.ROOT);
            return Arrays.stream(terms).allMatch(text::contains);
        }).sorted(Comparator.<Note>comparingInt(note -> Arrays.stream(terms).allMatch(note.title().toLowerCase(Locale.ROOT)::contains) ? 0 : 1)
                .thenComparing(note -> repository.root().relativize(note.path()).toString()))
                .map(note -> hit(note, terms[0])).toList();
    }
    private SearchHit hit(Note note, String term) {
        int index = Math.max(0, note.body().toLowerCase(Locale.ROOT).indexOf(term));
        int begin = Math.max(0, index - 24), end = Math.min(note.body().length(), begin + 110);
        return new SearchHit(note, repository.root().relativize(note.path()).toString(), note.body().substring(begin, end).replace('\n', ' '));
    }
}
