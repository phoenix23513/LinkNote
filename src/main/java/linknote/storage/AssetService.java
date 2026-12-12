package linknote.storage;

import linknote.model.Note;
import linknote.ui.MarkdownPreview;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.imageio.ImageIO;

/** Local PNG/JPEG import, safe preview and transactional single-note ZIP export. */
public final class AssetService {
    public static final int MAX_BYTES = 10 * 1024 * 1024;
    private final Path root;
    public AssetService(Path root) throws IOException { this.root = root.toRealPath(); }
    private Path assets() throws IOException {
        Path directory = root.resolve("assets"); Files.createDirectories(directory);
        if (!directory.toRealPath().startsWith(root) || Files.isSymbolicLink(directory)) throw new IOException("assets 目录越界");
        return directory;
    }
    private record ImageBytes(byte[] bytes, String mime, String extension) { }
    private ImageBytes checkedImage(Path source) throws IOException {
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS) || Files.size(source) > MAX_BYTES) throw new IOException("图片不存在、为符号链接或超过 10 MiB");
        byte[] bytes;
        try (var input = Files.newInputStream(source)) { bytes = input.readNBytes(MAX_BYTES + 1); }
        if (bytes.length > MAX_BYTES) throw new IOException("图片超过 10 MiB");
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input); if (!readers.hasNext()) throw new IOException("图片格式无法识别");
            var reader = readers.next();
            try {
                reader.setInput(input); String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!Set.of("png", "jpeg", "jpg").contains(format)) throw new IOException("仅支持 PNG/JPEG 图片");
                if ((long) reader.getWidth(0) * reader.getHeight(0) > 16_000_000) throw new IOException("图片像素超过 1600 万");
                if (reader.read(0) == null) throw new IOException("图片已损坏");
                return new ImageBytes(bytes, format.equals("png") ? "image/png" : "image/jpeg", format.equals("png") ? ".png" : ".jpg");
            } finally { reader.dispose(); }
        }
    }
    public String importImage(Note note, Path source) throws IOException {
        checkedNote(note); var image = checkedImage(source);
        Path destination = assets().resolve(UUID.randomUUID() + image.extension());
        Path temporary = Files.createTempFile(assets(), ".linknote-asset-", ".tmp");
        try { Files.write(temporary, image.bytes()); Files.move(temporary, destination); }
        finally { Files.deleteIfExists(temporary); }
        return encodePath(note.path().getParent().relativize(destination).toString().replace('\\', '/'));
    }
    private void checkedNote(Note note) throws IOException {
        Path parent = note.path().toAbsolutePath().normalize().getParent();
        if (!parent.startsWith(root) || !parent.toRealPath().startsWith(root)) throw new IOException("笔记目录越界");
    }
    public Path resolve(Note note, String url) throws IOException {
        checkedNote(note);
        try {
            URI uri = URI.create(url);
            if (uri.isAbsolute() || uri.getRawAuthority() != null || uri.getQuery() != null || uri.getFragment() != null || url.contains("\\"))
                throw new IOException("仅允许库内相对图片路径");
            String decoded = uri.getPath();
            if (decoded == null || decoded.isBlank() || Path.of(decoded).isAbsolute()) throw new IOException("图片路径非法");
            Path target = note.path().getParent().resolve(decoded).normalize();
            if (!target.startsWith(root) || !target.toRealPath().startsWith(root)) throw new IOException("图片路径越出笔记库");
            return target;
        } catch (IllegalArgumentException error) { throw new IOException("图片路径格式无效", error); }
    }
    public String dataUri(Note note, String url) throws IOException {
        var image = checkedImage(resolve(note, url));
        return "data:" + image.mime() + ";base64," + Base64.getEncoder().encodeToString(image.bytes());
    }
    public void export(Note note, Path destination) throws IOException {
        checkedNote(note);
        var markdown = new MarkdownPreview();
        var images = markdown.imageSpans(note.body());
        Map<String, byte[]> files = new LinkedHashMap<>(); Map<Path, String> names = new HashMap<>();
        var body = new StringBuilder(note.body());
        for (int i = images.size() - 1; i >= 0; i--) {
            var span = images.get(i); Path source = resolve(note, span.url()); var image = checkedImage(source);
            String name = names.computeIfAbsent(source, ignored -> "assets/" + UUID.randomUUID() + image.extension());
            files.putIfAbsent(name, image.bytes()); body.replace(span.start(), span.end(), name);
        }
        // All validation finishes before replacing an existing export.
        String content = (note.yaml() == null ? "" : "---\n" + note.yaml() + "---\n") + body;
        Path parent = destination.toAbsolutePath().normalize().getParent();
        Path temporary = Files.createTempFile(parent, ".linknote-export-", ".tmp");
        try {
            try (var zip = new ZipOutputStream(Files.newOutputStream(temporary), java.nio.charset.StandardCharsets.UTF_8)) {
                zip.putNextEntry(new ZipEntry("note.md")); zip.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8)); zip.closeEntry();
                for (var entry : files.entrySet()) { zip.putNextEntry(new ZipEntry(entry.getKey())); zip.write(entry.getValue()); zip.closeEntry(); }
            }
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary); }
    }
    private static String encodePath(String relative) throws IOException {
        try { return new URI(null, null, relative, null).toASCIIString(); }
        catch (URISyntaxException error) { throw new IOException("无法编码图片路径", error); }
    }
}
