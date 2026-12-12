package linknote.storage;

import linknote.links.*;
import linknote.model.*;
import linknote.ui.MarkdownPreview;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/** Single vault coordinator: persistence succeeds before derived state is replaced. */
public final class NoteService {
    @FunctionalInterface interface ScanSource { MarkdownNoteRepository.ScanResult scan() throws IOException; }
    private final MarkdownNoteRepository repository;
    private final ScanSource scanner;
    private boolean healthy;
    public boolean isHealthy() { return healthy; }
    public static final class SavedButIndexException extends IOException {
        private final Note saved;
        SavedButIndexException(Note saved, IOException failure) { super("文件已保存，但索引待重建：" + failure.getMessage(), failure); this.saved = saved; }
        public Note saved() { return saved; }
    }
    private final MarkdownPreview markdown = new MarkdownPreview();
    private final UUID session = UUID.randomUUID();
    private long generation;
    private List<Note> notes = List.of();
    private List<String> problems = List.of();
    private NoteCatalog catalog;
    private LinkIndex index;
    public NoteService(MarkdownNoteRepository repository) throws IOException {
        this(repository, repository::scan);
    }
    NoteService(MarkdownNoteRepository repository, ScanSource scanner) throws IOException {
        this.repository = repository; this.scanner = scanner;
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
        healthy = false;
        var pending = repository.pendingRenames();
        if (!pending.isEmpty()) throw new IOException("存在未完成重命名，必须先恢复：" + pending);
        var scanned = scanner.scan();
        var nextCatalog = new NoteCatalog(repository.root(), scanned.notes());
        var nextIndex = new LinkIndex(nextCatalog, scanned.notes(), markdown::wikiTargets);
        notes = scanned.notes();
        problems = scanned.problems();
        catalog = nextCatalog;
        index = nextIndex;
        generation++; healthy = true;
    }
    public Note save(Note original, String title, String body, PaperData paper) throws IOException {
        ensureHealthy();
        if (!original.title().equals(title.strip())) return rename(original, original.path(), title, body, paper);
        Note result = repository.save(original, title, body, paper);
        afterSave(result);
        return result;
    }
    public record RenamePlan(List<MarkdownNoteRepository.Change> changes, UUID session, long generation) {
        public RenamePlan { changes = List.copyOf(changes); }
    }
    public Note rename(Note original, Path destination, String title, String body, PaperData paper) throws IOException {
        return commitRename(prepareRename(original, destination, title, body, paper));
    }
    public RenamePlan prepareRename(Note original, Path destination, String title, String body, PaperData paper) throws IOException {
        ensureHealthy();
        // Refresh first. Keep original fingerprint so an external target edit still conflicts.
        refresh();
        if (!title.strip().equals(original.title()) && notes.stream().anyMatch(note -> !note.id().equals(original.id()) && note.title().equals(title.strip())))
            throw new IOException("新标题与已有笔记重名，会使短标题引用歧义；请选择唯一新标题");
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
        return new RenamePlan(changes, session, generation);
    }
    public Note commitRename(RenamePlan plan) throws IOException {
        ensureHealthy();
        if (!session.equals(plan.session()) || generation != plan.generation()) throw new IOException("重命名清单已过期，请重新确认");
        List<Note> saved = repository.commitChanges(plan.changes());
        afterSave(saved.getFirst());
        return saved.getFirst();
    }
    private void ensureHealthy() throws IOException { if (!healthy) throw new IOException("索引待重建，请先刷新笔记库"); }
    private void afterSave(Note saved) throws IOException {
        try { refresh(); } catch (IOException failure) { throw new SavedButIndexException(saved, failure); }
    }
    public Note create(Path directory, String title, boolean paper) throws IOException {
        ensureHealthy();
        Note created = repository.create(directory, title, paper);
        refresh();
        return created;
    }
    public void delete(Note note) throws IOException { ensureHealthy(); repository.delete(note); refresh(); }
    public Note restore(MarkdownNoteRepository.Recovery recovery) throws IOException {
        ensureHealthy(); Note restored = repository.restore(recovery); refresh(); return restored;
    }
    public record SearchHit(Note note, String path, String snippet) { }
    public List<SearchHit> search(String query) {
        if (!healthy) return List.of();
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
