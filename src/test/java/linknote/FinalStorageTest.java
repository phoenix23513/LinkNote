package linknote;

import linknote.storage.*;
import linknote.model.*;
import linknote.links.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FinalStorageTest {
    @TempDir Path vault;
    @Test void folderTreeSearchAndRecoveryShareTheSavedCatalog() throws Exception {
        var repository = new MarkdownNoteRepository(vault);
        Path folder = repository.createFolder(vault, "中文 空格");
        var service = new NoteService(repository);
        Note note = service.create(folder, "Cache", false);
        note = service.save(note, note.title(), "Java 中文缓存\n数据 local", null);
        assertEquals(1, service.search("JAVA 缓存").size());
        assertEquals("中文 空格" + java.io.File.separator + "Cache.md", service.search("Java").getFirst().path());
        assertTrue(service.search("absent").isEmpty());
        service.delete(note);
        assertTrue(service.notes().isEmpty());
        assertEquals(0, service.search("Java").size());
        Note restored = service.restore(repository.recoveries().getFirst());
        assertEquals(note.id(), restored.id());
        assertEquals(note.body(), restored.body());
        assertEquals(1, repository.scan().notes().size());
    }
    @Test void restoreDoesNotReplaceAnOccupiedPathAndDeleteRejectsExternalChanges() throws Exception {
        var repository = new MarkdownNoteRepository(vault);
        Note note = repository.create("安全");
        var recovery = repository.delete(note);
        Files.writeString(note.path(), "外部新文件");
        assertThrows(IOException.class, () -> repository.restore(recovery));
        assertEquals("外部新文件", Files.readString(note.path()));
        assertTrue(Files.exists(recovery.directory().resolve("note.bak")));
        Note other = repository.create("冲突");
        Files.writeString(other.path(), "外部修改");
        assertThrows(IOException.class, () -> repository.delete(other));
        assertEquals("外部修改", Files.readString(other.path()));
    }
    @Test void renameRewritesOnlyResolvedAstLinksAndKeepsIdentityAndCode() throws Exception {
        var repository = new MarkdownNoteRepository(vault);
        var service = new NoteService(repository);
        Note target = service.create(vault, "Target", false);
        Note source = service.create(vault, "Source", false);
        source = service.save(source, "Source", """
                [[Target]] [[./Target]]

                `[[Target]]`

                ```java
                [[Target]]
                ```
                """, null);
        Path moved = vault.resolve("renamed.md");
        Note renamed = service.rename(target, moved, "New title", target.body(), null);
        assertEquals(target.id(), renamed.id());
        assertFalse(Files.exists(target.path()));
        assertTrue(Files.exists(moved));
        String updated = repository.read(source.path()).body();
        assertTrue(updated.startsWith("[[./renamed]] [[./renamed]]"));
        assertTrue(updated.contains("`[[Target]]`"));
        assertTrue(updated.contains("```java\n[[Target]]"));
        assertEquals(1, service.index().backlinks(renamed).size());
        assertEquals(1, service.index().edges().size());
        assertTrue(repository.pendingRenames().isEmpty());
        assertEquals(target.id(), service.catalog().resolve("./renamed").note().id());
    }
    @Test void ambiguousTitleIsNotRewrittenToAnArbitraryNote() throws Exception {
        var repository = new MarkdownNoteRepository(vault);
        var service = new NoteService(repository);
        Note first = service.create(vault, "Same", false);
        Note second = service.create(vault, "Same", false);
        Note source = service.create(vault, "Source", false);
        source = service.save(source, "Source", "[[Same]] [[./Same]] [[missing]]", null);
        assertEquals(NoteCatalog.Match.AMBIGUOUS, service.catalog().resolve("Same").match());
        service.rename(first, vault.resolve("changed.md"), "Changed", "", null);
        assertEquals("[[Same]] [[./changed]] [[missing]]", repository.read(source.path()).body());
        assertEquals(second.id(), service.catalog().resolve("Same").note().id());
    }
    @Test void paperRoundTripPreservesUnknownMetadataAndRejectsInvalidFields() throws Exception {
        var repository = new MarkdownNoteRepository(vault);
        var service = new NoteService(repository);
        PaperNote paper = (PaperNote) service.create(vault, "论文", true);
        PaperData data = paper.paper().withText(Map.of("authors", "张三; 李四", "year", "2026", "method", "实验", "evidence_scope", "excerpt"));
        Note saved = service.save(paper, paper.title(), "个人笔记 [[论文]]", data);
        PaperNote reopened = (PaperNote) repository.read(saved.path());
        assertEquals(paper.id(), reopened.id());
        assertEquals(List.of("张三", "李四"), reopened.paper().value("authors"));
        assertEquals(2026, reopened.paper().value("year"));
        assertEquals("实验", reopened.paper().value("method"));
        assertNull(reopened.paper().value("doi"));
        assertTrue(reopened.body().contains("个人笔记"));
        assertThrows(IllegalArgumentException.class, () -> new PaperData(Map.of("year", "unknown")));
        assertThrows(IOException.class, () -> repository.createFolder(vault, "../outside"));
    }
    @Test void renamePreflightConflictLeavesAllFilesIntact() throws Exception {
        var repository = new MarkdownNoteRepository(vault);
        Note a = repository.create("A"), b = repository.create("B");
        Files.writeString(b.path(), "外部内容");
        var changes = List.of(new MarkdownNoteRepository.Change(a, a.path(), "NewA", "draft", null),
                new MarkdownNoteRepository.Change(b, b.path(), "NewB", "draft", null));
        assertThrows(IOException.class, () -> repository.commitChanges(changes));
        assertEquals(a.fingerprint(), repository.read(a.path()).fingerprint());
        assertEquals("外部内容", Files.readString(b.path()));
    }    @Test void missingAmbiguousDeletedAndRestoredTargetsRebuildTheSameRelations() throws Exception {
        var repository = new MarkdownNoteRepository(vault); var service = new NoteService(repository);
        Note source = service.create(vault, "Source", false); service.save(source, "Source", "[[Target]]", null);
        assertTrue(service.index().edges().isEmpty());
        Note target = service.create(vault, "Target", false); assertEquals(1, service.index().edges().size());
        Note duplicate = service.create(vault, "Target", false); assertTrue(service.index().edges().isEmpty());
        service.delete(duplicate); assertEquals(1, service.index().edges().size());
        service.delete(target); assertTrue(service.index().edges().isEmpty());
        var recovery = repository.recoveries().stream().filter(item -> item.originalPath().equals(target.path())).findFirst().orElseThrow();
        service.restore(recovery); assertEquals(1, service.index().edges().size());
    }

}
