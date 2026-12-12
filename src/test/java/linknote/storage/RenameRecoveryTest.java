package linknote.storage;

import linknote.model.Note;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class RenameRecoveryTest {
    @TempDir Path vault;
    @Test void failureAfterFirstWriteRestoresOnlyCommittedFiles() throws Exception {
        var repository = new MarkdownNoteRepository(vault, index -> { if (index == 1) throw new IOException("injected I/O failure"); });
        Note a = repository.create("A"), b = repository.create("B");
        var plans = List.of(new MarkdownNoteRepository.Change(a, vault.resolve("moved.md"), "NewA", "after A", null),
                new MarkdownNoteRepository.Change(b, b.path(), "NewB", "after B", null));
        assertThrows(IOException.class, () -> repository.commitChanges(plans));
        assertEquals(a.fingerprint(), repository.read(a.path()).fingerprint());
        assertEquals(b.fingerprint(), repository.read(b.path()).fingerprint());
        assertFalse(Files.exists(vault.resolve("moved.md"))); assertTrue(repository.pendingRenames().isEmpty());
        assertEquals(2, repository.scan().notes().size());
    }
    @Test void laterExternalEditAndSecondFileConflictRemainRecoverableWithoutOverwrite() throws Exception {
        var firstPath = new AtomicReference<Path>(); var secondPath = new AtomicReference<Path>();
        var repository = new MarkdownNoteRepository(vault, index -> {
            if (index == 1) {
                Files.writeString(firstPath.get(), "外部编辑发生在第一次写入之后");
                Files.writeString(secondPath.get(), "第二个文件的外部编辑");
            }
        });
        Note a = repository.create("A"), b = repository.create("B"); firstPath.set(a.path()); secondPath.set(b.path());
        var plans = List.of(new MarkdownNoteRepository.Change(a, a.path(), "NewA", "after A", null),
                new MarkdownNoteRepository.Change(b, b.path(), "NewB", "after B", null));
        assertThrows(IOException.class, () -> repository.commitChanges(plans));
        assertEquals("外部编辑发生在第一次写入之后", Files.readString(a.path()));
        assertEquals("第二个文件的外部编辑", Files.readString(b.path()));
        assertEquals(1, repository.pendingRenames().size());
        Path operation = repository.pendingRenames().getFirst();
        assertTrue(Files.exists(operation.resolve("0.bak"))); assertTrue(Files.exists(operation.resolve("1.bak")));
        assertThrows(IOException.class, () -> repository.recoverRename(operation));
        assertThrows(IOException.class, () -> new NoteService(repository));
        assertEquals("外部编辑发生在第一次写入之后", Files.readString(a.path()));
    }
    @Test void crashBetweenWriteAndJournalCompletionCanBeRecoveredOnReopen() throws Exception {
        var repository = new MarkdownNoteRepository(vault);
        Note original = repository.create("Crash"); byte[] before = Files.readAllBytes(original.path());
        Note changed = repository.save(original, "Changed", "提交后内容");
        Path operation = Files.createDirectories(vault.resolve(".linknote/rename_operations/crash-fixture"));
        Files.write(operation.resolve("0.bak"), before);
        var journal = new Properties(); journal.setProperty("state", "pending"); journal.setProperty("count", "1");
        journal.setProperty("0.from", "Crash.md"); journal.setProperty("0.to", "Crash.md");
        journal.setProperty("0.before", original.fingerprint()); journal.setProperty("0.after", changed.fingerprint()); journal.setProperty("0.phase", "writing");
        try (var writer = Files.newBufferedWriter(operation.resolve("journal.properties"))) { journal.store(writer, "simulated process termination"); }
        var reopened = new MarkdownNoteRepository(vault); assertEquals(1, reopened.pendingRenames().size());
        reopened.recoverRename(operation); assertEquals(original.fingerprint(), reopened.read(original.path()).fingerprint());
        assertTrue(reopened.pendingRenames().isEmpty());
    }
}
