package linknote;
import linknote.storage.*;
import linknote.model.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class ReviewRegressionTest {
    @TempDir Path vault;
    @Test void rootAttachmentsNeverEnterCatalogSearchOrIndex() throws Exception {
        var repository = new MarkdownNoteRepository(vault); Note live = repository.create("Live");
        Path assets = Files.createDirectories(vault.resolve("assets/attachments"));
        Files.copy(live.path(), assets.resolve("dupe.md")); Files.writeString(assets.resolve("attachment.md"), "attachment-only-token [[Live]]");
        Path nested = repository.createFolder(vault, "notes"); Path nestedAssets = repository.createFolder(nested, "assets");
        repository.create(nestedAssets, "Nested", false);
        var service = new NoteService(repository);
        assertEquals(2, service.notes().size()); assertTrue(service.problems().isEmpty());
        assertTrue(service.search("attachment-only-token").isEmpty()); assertTrue(service.index().edges().isEmpty());
        assertThrows(java.io.IOException.class, () -> repository.read(assets.resolve("attachment.md")));
    }
    @Test void legacyReservedFieldsArePreservedAndRenameIsBlockedBeforeWrites() throws Exception {
        Path file = vault.resolve("legacy.md");
        String original = "---\ntitle: Legacy\nid: external-citation-23\ntype: research-article\ncustom: preserve-me\n---\n正文";
        Files.writeString(file, original); var repository = new MarkdownNoteRepository(vault);
        Note note = repository.read(file); var service = new NoteService(repository);
        var error = assertThrows(java.io.IOException.class, () -> service.rename(note, vault.resolve("new.md"), "Renamed", note.body(), null));
        assertTrue(error.getMessage().contains("id")); assertTrue(error.getMessage().contains("type"));
        assertEquals(original, Files.readString(file)); assertFalse(Files.exists(vault.resolve("new.md")));
    }
}
