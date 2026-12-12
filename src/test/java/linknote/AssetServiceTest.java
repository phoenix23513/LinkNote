package linknote;

import linknote.storage.*;
import linknote.model.Note;
import linknote.ui.MarkdownPreview;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;
class AssetServiceTest {
    @TempDir Path directory;
    private Path image(Path file, int color) throws Exception {
        Files.createDirectories(file.getParent()); var bitmap = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        bitmap.setRGB(0, 0, color); ImageIO.write(bitmap, "png", file.toFile()); return file;
    }
    @Test void sameNamedPicturesSurviveExportAndOpenWithoutTheOriginalVault() throws Exception {
        Path vault = Files.createDirectory(directory.resolve("发送端 中文")); var repository = new MarkdownNoteRepository(vault);
        Note note = repository.create(repository.createFolder(vault, "notes"), "图文", false); var assets = new AssetService(vault);
        Path red = image(directory.resolve("first/image.png"), 0xff0000), blue = image(directory.resolve("second/image.png"), 0x0000ff);
        String first = assets.importImage(note, red), second = assets.importImage(note, blue); assertNotEquals(first, second);
        note = repository.save(note, note.title(), "![红](" + first + ")\n![蓝](" + second + ")");
        Path zip = directory.resolve("share.zip"); assets.export(note, zip);
        Path receiver = Files.createDirectory(directory.resolve("接收端 空格"));
        try (var archive = new ZipInputStream(Files.newInputStream(zip), java.nio.charset.StandardCharsets.UTF_8)) {
            ZipEntry entry; while ((entry = archive.getNextEntry()) != null) { Path file = receiver.resolve(entry.getName()).normalize(); assertTrue(file.startsWith(receiver)); Files.createDirectories(file.getParent()); Files.copy(archive, file); }
        }
        var receiving = new MarkdownNoteRepository(receiver); Note reopened = receiving.read(receiver.resolve("note.md"));
        var incoming = new AssetService(receiver); var spans = new MarkdownPreview().imageSpans(reopened.body()); assertEquals(2, spans.size());
        assertEquals(0xff0000, ImageIO.read(incoming.resolve(reopened, spans.get(0).url()).toFile()).getRGB(0, 0) & 0xffffff);
        assertEquals(0x0000ff, ImageIO.read(incoming.resolve(reopened, spans.get(1).url()).toFile()).getRGB(0, 0) & 0xffffff);
        assertEquals(1, receiving.scan().notes().size()); assertEquals(note.id(), reopened.id());
        String html = new MarkdownPreview().render(reopened.body(), url -> { try { return incoming.dataUri(reopened, url); } catch (Exception error) { throw new RuntimeException(error); } });
        assertTrue(html.contains("data:image/png;base64,")); assertFalse(html.contains("file:"));
        try (var archive = new ZipFile(zip.toFile())) { assertEquals(3, archive.size()); }
    }
    @Test void invalidImagesAndMissingOrEscapingPathsPreservePreviousZip() throws Exception {
        Path vault = Files.createDirectory(directory.resolve("vault")); var repository = new MarkdownNoteRepository(vault);
        Note note = repository.create("Note"); var assets = new AssetService(vault);
        Path zip = directory.resolve("keep.zip"); Files.writeString(zip, "previous package");
        for (String invalid : List.of("missing.png", "../outside.png", "https://example.com/image.png", "C:/absolute.png")) {
            Note draft = new Note(note.id(), note.title(), note.path(), note.yaml(), "![坏图](" + invalid + ")", note.fingerprint());
            assertThrows(java.io.IOException.class, () -> assets.export(draft, zip)); assertEquals("previous package", Files.readString(zip));
        }
        Path fake = directory.resolve("fake.png"); Files.writeString(fake, "not an image");
        assertThrows(java.io.IOException.class, () -> assets.importImage(note, fake));
    }
}
