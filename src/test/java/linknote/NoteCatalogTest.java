package linknote;

import linknote.links.NoteCatalog;
import linknote.model.Note;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NoteCatalogTest {
    @TempDir Path root;

    @Test
    void rejectsAbsoluteAndInvalidPathsButResolvesRelativePaths() throws IOException {
        Path file = root.resolve("nested").resolve("target.md");
        Files.createDirectories(file.getParent());
        Files.createFile(file);
        var target = new Note(UUID.randomUUID(), "目标", file, "", "", "");
        var catalog = new NoteCatalog(root, List.of(target));
        String absoluteWithoutExtension = file.toAbsolutePath().toString().replace('\\', '/');
        absoluteWithoutExtension = absoluteWithoutExtension.substring(0, absoluteWithoutExtension.length() - 3);
        assertEquals(NoteCatalog.Match.MISSING, catalog.resolve(absoluteWithoutExtension).match());
        assertEquals(NoteCatalog.Match.MISSING, catalog.resolve("nested/invalid\0path").match());
        var result = catalog.resolve("nested/target");
        assertEquals(NoteCatalog.Match.FOUND, result.match());
        assertEquals(target.id(), result.note().id());
    }
}
