package linknote.storage;
import linknote.model.Note;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.jupiter.api.Assertions.*;
class IndexRecoveryTest {
    @TempDir Path vault;
    @Test void successfulDiskSaveAndFailedRebuildHaveDifferentRecoverableStates() throws Exception {
        var repository = new MarkdownNoteRepository(vault); Note note = repository.create("Original");
        var fail = new AtomicBoolean(false);
        var service = new NoteService(repository, () -> { if (fail.get()) throw new java.io.IOException("injected scan failure"); return repository.scan(); });
        fail.set(true);
        var failure = assertThrows(NoteService.SavedButIndexException.class, () -> service.save(note, note.title(), "已保存的正文", null));
        assertEquals("已保存的正文", failure.saved().body()); assertEquals("已保存的正文", repository.read(note.path()).body());
        assertFalse(service.isHealthy()); assertTrue(service.search("Original").isEmpty());
        assertThrows(java.io.IOException.class, () -> service.save(failure.saved(), "Original", "blocked", null));
        fail.set(false); service.refresh(); assertTrue(service.isHealthy()); assertEquals(1, service.search("已保存").size());
    }
    @Test void renamePlanRejectsAnExternalSourceChangeAfterConfirmation() throws Exception {
        var repository = new MarkdownNoteRepository(vault); var service = new NoteService(repository);
        Note target = service.create(vault, "Target", false), source = service.create(vault, "Source", false);
        source = service.save(source, "Source", "[[Target]]", null);
        var plan = service.prepareRename(target, vault.resolve("new.md"), "New", "", null);
        Files.writeString(source.path(), "外部编辑 [[Target]]");
        assertThrows(java.io.IOException.class, () -> service.commitRename(plan));
        assertEquals("外部编辑 [[Target]]", Files.readString(source.path()));
        assertEquals(target.fingerprint(), repository.read(target.path()).fingerprint()); assertFalse(Files.exists(vault.resolve("new.md")));
    }
}
