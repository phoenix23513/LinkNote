package linknote.storage;

import linknote.model.Note;
import linknote.model.PaperNote;
import linknote.model.PaperData;
import org.snakeyaml.engine.v2.api.Dump;
import org.snakeyaml.engine.v2.api.DumpSettings;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

public final class MarkdownNoteRepository {
    private static final int MAX_NOTE_BYTES = 2 * 1024 * 1024;
    private static final Pattern FRONT_MATTER =
            Pattern.compile("\\A---[ \\t]*\\n(.*?)^---[ \\t]*(?:\\n|\\z)",
                    Pattern.MULTILINE | Pattern.DOTALL);
    private static final Pattern SCHEMA_MARKER = Pattern.compile("(?m)^schema_version\\s*:");
    private static final Pattern UNSAFE_FILENAME = Pattern.compile("[\\\\/:*?\"<>|]");
    private static final Pattern WINDOWS_DEVICE =
            Pattern.compile("(?i)^(CON|PRN|AUX|NUL|COM[0-9¹²³]|LPT[0-9¹²³])(?:\\..*)?$");
    private static final LoadSettings YAML_SETTINGS = LoadSettings.builder()
            .setAllowDuplicateKeys(false)
            .setMaxAliasesForCollections(0)
            .setCodePointLimit(65_536)
            .build();
    public static final Comparator<Note> NOTE_ORDER =
            Comparator.comparing(Note::title).thenComparing(note -> note.path().toString());
    private final Path root;
    @FunctionalInterface interface WriteObserver { void beforeWrite(int index) throws IOException; }
    private final WriteObserver observer;

    public MarkdownNoteRepository(Path directory) throws IOException { this(directory, index -> { }); }

    MarkdownNoteRepository(Path directory, WriteObserver observer) throws IOException {
        this.observer = observer;
        root = directory.toRealPath();
        if (!Files.isDirectory(root) || internalPath(root)) {
            throw new IOException("请选择一个笔记目录。");
        }
    }

    public Path root() {
        return root;
    }

    public record ScanResult(List<Note> notes, List<String> problems) {
    }

    public ScanResult scanFolder() throws IOException {
        return scan(1);
    }

    public ScanResult scan() throws IOException {
        return scan(Integer.MAX_VALUE);
    }

    private ScanResult scan(int depth) throws IOException {
        List<Note> notes = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        Files.walkFileTree(root, Set.of(), depth, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                return directory.equals(root) || !excludedPath(directory)
                        ? FileVisitResult.CONTINUE : FileVisitResult.SKIP_SUBTREE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                if (attributes.isRegularFile() && isNotePath(file)) {
                    try {
                        notes.add(read(file));
                    } catch (IOException exception) {
                        problems.add(root.relativize(file) + " · " + exception.getMessage());
                    }
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exception) {
                problems.add(root.relativize(file) + " · 无法读取");
                return FileVisitResult.CONTINUE;
            }
        });

        Map<UUID, Integer> counts = new HashMap<>();
        notes.forEach(note -> counts.merge(note.id(), 1, Integer::sum));
        List<Note> validNotes = new ArrayList<>();
        for (Note note : notes) {
            if (counts.get(note.id()) == 1) {
                validNotes.add(note);
            } else {
                problems.add(root.relativize(note.path()) + " · UUID 重复");
            }
        }
        validNotes.sort(NOTE_ORDER);
        return new ScanResult(List.copyOf(validNotes), List.copyOf(problems));
    }

    public Note read(Path file) throws IOException {
        Path path = checkedNotePath(file);
        return decode(path, readBytes(path));
    }

    public Note importMarkdown(Note original) throws IOException {
        if (original.yaml() != null) return original;
        return replace(original, encode(newNoteFields(original.id(), original.title()), original.body()));
    }

    public List<Path> directories() throws IOException {
        List<Path> result = new ArrayList<>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                if (!directory.equals(root) && excludedPath(directory)) return FileVisitResult.SKIP_SUBTREE;
                result.add(directory); return FileVisitResult.CONTINUE;
            }
        });
        return List.copyOf(result);
    }

    public Note create(String rawTitle) throws IOException {
        String title = validTitle(rawTitle);
        String stem = UNSAFE_FILENAME.matcher(title).replaceAll("_").replace('#', '_').replace('[', '_').replace(']', '_');
        // Leave room for both a numeric suffix and the extension.
        stem = stem.substring(0, stem.offsetByCodePoints(0, Math.min(65, stem.codePointCount(0, stem.length()))))
                .replaceFirst("[. ]+$", "");
        if (stem.isEmpty() || WINDOWS_DEVICE.matcher(stem).matches()) {
            stem = "note_" + stem;
        }
        byte[] bytes = encode(newNoteFields(UUID.randomUUID(), title), "");
        Path temporaryFile = Files.createTempFile(root, ".linknote-save-", ".tmp");
        try {
            Files.write(temporaryFile, bytes);
            for (int suffix = 1; suffix <= 1000; suffix++) {
                Path path = root.resolve(stem + (suffix == 1 ? "" : "-" + suffix) + ".md");
                try {
                    Files.move(temporaryFile, path);
                    return decode(path, bytes);
                } catch (FileAlreadyExistsException ignored) {
                    // Leave existing files intact, including those created by another process.
                }
            }
            throw new IOException("找不到可用的文件名，请换一个标题。");
        } finally {
            Files.deleteIfExists(temporaryFile);
        }
    }

    public Note save(Note original, String rawTitle, String newBody) throws IOException {
        return save(original, rawTitle, newBody, original instanceof PaperNote paper ? paper.paper() : null);
    }

    public Note save(Note original, String rawTitle, String body, PaperData paper) throws IOException {
        byte[] bytes = savedBytes(original, rawTitle, body, paper);
        return replace(original, bytes);
    }

    private byte[] savedBytes(Note original, String rawTitle, String body, PaperData paper) throws IOException {
        String title = validTitle(rawTitle);
        if (original.yaml() == null && original.title().equals(title) && paper == null) return encode(null, body);
        Map<String, Object> fields = original.yaml() == null ? newNoteFields(original.id(), title) : metadata(original.yaml());
        if (!fields.containsKey("schema_version")) {
            List<String> conflicts = new ArrayList<>();
            if (fields.containsKey("id") && !original.id().toString().equalsIgnoreCase(String.valueOf(fields.get("id")))) conflicts.add("id");
            if (fields.containsKey("type") && !"note".equals(fields.get("type")) && !"paper".equals(fields.get("type"))) conflicts.add("type");
            if (!conflicts.isEmpty()) throw new IOException("外部 YAML 与 LinkNote 保留字段冲突：" + conflicts + "；原文件保留，请先处理导入字段映射");
            newNoteFields(original.id(), title).forEach(fields::putIfAbsent);
        }
        fields.put("title", title);
        if (fields.containsKey("schema_version")) fields.put("updated_at", OffsetDateTime.now().toString());
        if (paper != null) {
            fields.put("type", "paper");
            fields.put("paper", paper.fields());
        }
        return encode(fields, body);
    }

    private Note replace(Note original, byte[] bytes) throws IOException {
        Path path = checkedNotePath(original.path());
        Note saved = decode(path, bytes); // Validate before touching the original.
        assertUnchanged(path, original.fingerprint());
        Path temporaryFile = Files.createTempFile(path.getParent(), ".linknote-save-", ".tmp");
        try {
            Files.write(temporaryFile, bytes);
            assertUnchanged(checkedNotePath(path), original.fingerprint());
            Files.move(temporaryFile, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            throw new IOException("该目录不支持安全替换。草稿仍在编辑区。", exception);
        } finally {
            Files.deleteIfExists(temporaryFile);
        }
        return saved;
    }

    public Path createFolder(Path parent, String name) throws IOException {
        Path directory = checkedDirectory(parent);
        String clean = validFilename(name);
        Path result = directory.resolve(clean);
        Files.createDirectory(result);
        return result;
    }

    public Note create(Path directory, String title, boolean paper) throws IOException {
        Path parent = checkedDirectory(directory);
        Note note = new MarkdownNoteRepository(parent).create(title);
        if (!paper) return note;
        return save(note, title, "# " + title + "\n\n## 阅读材料\n\n## 阅读笔记\n\n## 关联笔记\n", PaperData.empty());
    }

    private Path checkedDirectory(Path directory) throws IOException {
        Path absolute = directory.toAbsolutePath().normalize();
        Path real = absolute.toRealPath();
        if (!absolute.startsWith(root) || !real.startsWith(root) || excludedPath(real) || !Files.isDirectory(real))
            throw new IOException("目录不属于当前笔记库");
        return real;
    }

    private static String validFilename(String raw) throws IOException {
        String name = validTitle(raw);
        if (name.indexOf('#') >= 0 || name.indexOf('[') >= 0 || name.indexOf(']') >= 0 || UNSAFE_FILENAME.matcher(name).find() || WINDOWS_DEVICE.matcher(name).matches()
                || name.endsWith(".") || name.endsWith(" ") || name.equals("..") || name.equals(".")
                || name.equalsIgnoreCase(".linknote") || name.toLowerCase(Locale.ROOT).startsWith(".linknote-"))
            throw new IOException("文件名非法或为保留名称");
        return name;
    }

    public record Recovery(Path directory, Path originalPath, String fingerprint) { }

    public Recovery delete(Note note) throws IOException {
        Path live = checkedNotePath(note.path());
        Path operation = Files.createDirectories(root.resolve(".linknote/recovery/" + UUID.randomUUID()));
        byte[] bytes = readBytes(live);
        if (!fingerprint(bytes).equals(note.fingerprint())) throw new IOException("磁盘文件已被其他程序修改，停止删除");
        var info = new java.util.Properties();
        info.setProperty("path", root.relativize(live).toString());
        info.setProperty("fingerprint", note.fingerprint());
        writeProperties(operation.resolve("record.properties"), info);
        assertUnchanged(checkedNotePath(live), note.fingerprint());
        Files.move(live, operation.resolve("note.bak"));
        return new Recovery(operation, live, note.fingerprint());
    }

    public List<Recovery> recoveries() throws IOException {
        Path directory = root.resolve(".linknote/recovery");
        if (!Files.exists(directory)) return List.of();
        List<Recovery> result = new ArrayList<>();
        try (var entries = Files.list(directory)) {
            for (Path operation : entries.sorted().toList()) {
                if (!Files.isRegularFile(operation.resolve("note.bak"), LinkOption.NOFOLLOW_LINKS)) continue;
                var info = readProperties(operation.resolve("record.properties"));
                Path target = root.resolve(info.getProperty("path")).normalize();
                if (!target.startsWith(root) || !isNotePath(target)) throw new IOException("恢复记录路径非法：" + operation);
                result.add(new Recovery(operation, target, info.getProperty("fingerprint")));
            }
        }
        return List.copyOf(result);
    }

    public Note restore(Recovery requested) throws IOException {
        Recovery recovery = recoveries().stream().filter(item -> item.equals(requested)).findFirst()
                .orElseThrow(() -> new IOException("恢复记录不存在"));
        checkedDirectory(recovery.originalPath().getParent());
        Path backup = recovery.directory().resolve("note.bak");
        byte[] bytes = readBytes(backup);
        if (!fingerprint(bytes).equals(recovery.fingerprint())) throw new IOException("恢复副本已改变，停止恢复");
        Note restored = decode(recovery.originalPath(), bytes);
        if (scan().notes().stream().anyMatch(note -> note.id().equals(restored.id())))
            throw new IOException("相同 UUID 已存在，停止恢复");
        Files.move(backup, recovery.originalPath()); // Never replace a newly created file.
        return restored;
    }

    /** Immutable plan prepared from the same saved snapshots as LinkIndex. */
    public record Change(Note original, Path destination, String title, String body, PaperData paper) { }

    public List<Note> commitChanges(List<Change> changes) throws IOException {
        if (!pendingRenames().isEmpty()) throw new IOException("存在未完成重命名，请先恢复");
        Path operation = Files.createDirectories(root.resolve(".linknote/rename_operations/" + UUID.randomUUID()));
        var journal = new java.util.Properties();
        journal.setProperty("state", "preparing");
        journal.setProperty("count", String.valueOf(changes.size()));
        List<byte[]> replacements = new ArrayList<>();
        Set<Path> touched = new java.util.HashSet<>();
        for (int i = 0; i < changes.size(); i++) {
            Change change = changes.get(i);
            Path original = checkedNotePath(change.original().path());
            Path destination = change.destination().toAbsolutePath().normalize();
            checkedDirectory(destination.getParent());
            validFilename(destination.getFileName().toString());
            if (!isNotePath(destination) || !touched.add(original)) throw new IOException("重命名计划含无效或重复路径");
            if (!original.equals(destination) && Files.exists(destination)) throw new IOException("新路径已存在：" + destination);
            if (!original.equals(destination) && original.toString().equalsIgnoreCase(destination.toString()))
                throw new IOException("P0 不支持仅大小写重命名");
            byte[] before = readBytes(original);
            if (!fingerprint(before).equals(change.original().fingerprint())) throw new IOException("磁盘文件已被其他程序修改");
            byte[] after = savedBytes(change.original(), change.title(), change.body(), change.paper());
            decode(destination, after);
            replacements.add(after);
            Files.write(operation.resolve(i + ".bak"), before);
            journal.setProperty(i + ".from", root.relativize(original).toString());
            journal.setProperty(i + ".to", root.relativize(destination).toString());
            journal.setProperty(i + ".before", fingerprint(before));
            journal.setProperty(i + ".after", fingerprint(after));
            journal.setProperty(i + ".phase", "ready");
        }
        journal.setProperty("state", "pending");
        writeProperties(operation.resolve("journal.properties"), journal);
        try {
            List<Note> saved = new ArrayList<>();
            for (int i = 0; i < changes.size(); i++) {
                Change change = changes.get(i);
                observer.beforeWrite(i);
                Path original = checkedNotePath(change.original().path());
                assertUnchanged(original, change.original().fingerprint());
                journal.setProperty(i + ".phase", "writing");
                writeProperties(operation.resolve("journal.properties"), journal);
                Note replaced = replace(change.original(), replacements.get(i));
                Path destination = change.destination().toAbsolutePath().normalize();
                if (!original.equals(destination)) {
                    assertUnchanged(original, replaced.fingerprint());
                    Files.move(original, destination);
                    replaced = decode(destination, replacements.get(i));
                }
                saved.add(replaced);
                journal.setProperty(i + ".phase", "done");
                writeProperties(operation.resolve("journal.properties"), journal);
            }
            journal.setProperty("state", "complete");
            writeProperties(operation.resolve("journal.properties"), journal);
            return List.copyOf(saved);
        } catch (IOException failure) {
            try { recoverRename(operation); } catch (IOException recovery) { failure.addSuppressed(recovery); }
            throw new IOException("重命名失败；已尝试安全恢复。请刷新并检查恢复记录。" + failure.getMessage(), failure);
        }
    }

    public List<Path> pendingRenames() throws IOException {
        Path directory = root.resolve(".linknote/rename_operations");
        if (!Files.exists(directory)) return List.of();
        List<Path> pending = new ArrayList<>();
        try (var entries = Files.list(directory)) {
            for (Path operation : entries.toList()) {
                Path journal = operation.resolve("journal.properties");
                if (Files.isRegularFile(journal) && "pending".equals(readProperties(journal).getProperty("state"))) pending.add(operation);
            }
        }
        return List.copyOf(pending);
    }

    public void recoverRename(Path operation) throws IOException {
        Path base = root.resolve(".linknote/rename_operations");
        if (!operation.toAbsolutePath().normalize().getParent().equals(base) || !operation.toRealPath().startsWith(base.toRealPath()))
            throw new IOException("非法恢复操作目录");
        Path journalPath = operation.resolve("journal.properties");
        var journal = readProperties(journalPath);
        if (!"pending".equals(journal.getProperty("state"))) return;
        List<String> conflicts = new ArrayList<>();
        for (int i = Integer.parseInt(journal.getProperty("count")) - 1; i >= 0; i--) {
            String phase = journal.getProperty(i + ".phase");
            if ("ready".equals(phase) || "restored".equals(phase)) continue;
            Path from = root.resolve(journal.getProperty(i + ".from")).normalize();
            Path to = root.resolve(journal.getProperty(i + ".to")).normalize();
            if (!from.startsWith(root) || !to.startsWith(root) || !isNotePath(from) || !isNotePath(to))
                throw new IOException("恢复清单越界");
            Path current = Files.exists(to) ? to : from;
            if (Files.exists(current)) {
                checkedNotePath(current);
                String hash = fingerprint(readBytes(current));
                if (current.equals(from) && hash.equals(journal.getProperty(i + ".before"))) {
                    journal.setProperty(i + ".phase", "restored");
                    writeProperties(journalPath, journal);
                    continue;
                }
                if (!hash.equals(journal.getProperty(i + ".after")) || (!current.equals(from) && Files.exists(from))) {
                    conflicts.add(root.relativize(current).toString());
                    continue;
                }
                byte[] before = readBytes(operation.resolve(i + ".bak"));
                if (!fingerprint(before).equals(journal.getProperty(i + ".before"))) throw new IOException("恢复备份指纹不匹配");
                Note live = decode(current, readBytes(current));
                replace(live, before);
                if (!current.equals(from)) Files.move(current, from);
            } else {
                conflicts.add(root.relativize(from).toString());
                continue;
            }
            journal.setProperty(i + ".phase", "restored");
            writeProperties(journalPath, journal);
        }
        if (!conflicts.isEmpty()) throw new IOException("外部修改或路径占用，保留当前文件及备份，需人工处理：" + String.join(", ", conflicts));
        journal.setProperty("state", "recovered");
        writeProperties(journalPath, journal);
    }

    private static java.util.Properties readProperties(Path path) throws IOException {
        var properties = new java.util.Properties();
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { properties.load(reader); }
        return properties;
    }

    private static void writeProperties(Path path, java.util.Properties properties) throws IOException {
        Path temporary = Files.createTempFile(path.getParent(), ".linknote-journal-", ".tmp");
        try {
            try (var writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) { properties.store(writer, "LinkNote recovery"); }
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary); }
    }

    private Path checkedNotePath(Path file) throws IOException {
        Path normalized = file.toAbsolutePath().normalize();
        if (!normalized.startsWith(root) || !isNotePath(normalized)
                || !Files.isRegularFile(normalized, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("该文件已失效或不属于当前笔记目录。");
        }
        Path real = normalized.toRealPath();
        if (!real.startsWith(root) || !isNotePath(real)) {
            throw new IOException("该文件已失效或不属于当前笔记目录。");
        }
        return real;
    }

    private boolean excludedPath(Path file) {
        Path relative = root.relativize(file);
        return internalPath(file) || relative.getNameCount() > 0 && "assets".equalsIgnoreCase(relative.getName(0).toString());
    }

    private boolean internalPath(Path file) {
        for (Path part : file) {
            if (part.toString().equalsIgnoreCase(".linknote")) {
                return true;
            }
        }
        return false;
    }

    private boolean isNotePath(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".md") && !name.startsWith(".linknote-save-") && !excludedPath(file);
    }

    private static String validTitle(String rawTitle) throws IOException {
        String title = rawTitle.strip();
        if (title.isEmpty() || title.codePoints().anyMatch(Character::isISOControl)) {
            throw new IOException("请输入有效的笔记标题。");
        }
        if (title.codePointCount(0, title.length()) > 120) {
            throw new IOException("标题最多支持 120 个字符。");
        }
        return title;
    }

    private static Map<String, Object> newNoteFields(UUID id, String title) {
        var fields = new LinkedHashMap<String, Object>();
        String now = OffsetDateTime.now().toString();
        fields.put("schema_version", 1);
        fields.put("id", id.toString());
        fields.put("type", "note");
        fields.put("tags", List.of());
        fields.put("title", title);
        fields.put("created_at", now);
        fields.put("updated_at", now);
        return fields;
    }

    private static Object plainCopy(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<Object, Object> copy = new LinkedHashMap<>();
            map.forEach((key, item) -> copy.put(key, plainCopy(item)));
            return copy;
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>();
            list.forEach(item -> copy.add(plainCopy(item)));
            return copy;
        }
        return value;
    }

    private static byte[] encode(Map<String, Object> fields, String body) throws IOException {
        String content = body.replace("\r\n", "\n").replace('\r', '\n');
        if (fields != null) {
            String yaml = new Dump(DumpSettings.builder().build()).dumpToString(plainCopy(fields));
            content = "---\n" + yaml + "---\n" + content;
        }
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_NOTE_BYTES) {
            throw new IOException("笔记超过 2 MiB，未保存。");
        }
        return bytes;
    }

    private static byte[] readBytes(Path path) throws IOException {
        try (var input = Files.newInputStream(path)) {
            byte[] bytes = input.readNBytes(MAX_NOTE_BYTES + 1);
            if (bytes.length > MAX_NOTE_BYTES) {
                throw new IOException("笔记超过 2 MiB。");
            }
            return bytes;
        }
    }

    private static void assertUnchanged(Path file, String expected) throws IOException {
        if (!fingerprint(readBytes(file)).equals(expected)) {
            throw new IOException("磁盘文件已被其他程序修改。请先复制草稿，再重新打开笔记。");
        }
    }

    private static Note decode(Path path, byte[] bytes) throws IOException {
        String contents = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
                .replace("\r\n", "\n").replace('\r', '\n');
        if (contents.startsWith("\uFEFF")) {
            contents = contents.substring(1);
        }
        String filename = path.getFileName().toString();
        String title = filename.substring(0, filename.length() - 3);
        UUID id = UUID.nameUUIDFromBytes(path.toString().getBytes(StandardCharsets.UTF_8));
        String fingerprint = fingerprint(bytes);
        var header = FRONT_MATTER.matcher(contents);
        if (!header.find()) {
            if (contents.startsWith("---\nschema_version:")) {
                throw new IOException("LinkNote 元数据缺少结束分隔线。");
            }
            return new Note(id, title, path, null, contents, fingerprint);
        }

        String yaml = header.group(1);
        Map<String, Object> fields;
        try {
            fields = metadata(yaml);
        } catch (IOException exception) {
            if (SCHEMA_MARKER.matcher(yaml).find()) {
                throw exception;
            }
            return new Note(id, title, path, null, contents, fingerprint);
        }
        Object fieldTitle = fields.get("title");
        if (fieldTitle instanceof String named && !named.isBlank()) {
            title = named.strip();
        }
        if (fields.containsKey("schema_version")) {
            if (!Integer.valueOf(1).equals(fields.get("schema_version"))) {
                throw new IOException("只支持 schema_version 为 1 的笔记。");
            }
            Object type = fields.get("type");
            if (!"note".equals(type) && !"paper".equals(type)) {
                throw new IOException("笔记 type 必须是 note 或 paper。");
            }
            if (!(fieldTitle instanceof String named) || named.isBlank()) {
                throw new IOException("缺少有效标题。");
            }
            try {
                String rawId = String.valueOf(fields.get("id"));
                id = UUID.fromString(rawId);
                if (!id.toString().equalsIgnoreCase(rawId)) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException exception) {
                throw new IOException("缺少有效 UUID。", exception);
            }
        }
        if ("paper".equals(fields.get("type"))) {
            try {
                if (!(fields.get("paper") instanceof Map<?, ?> raw)) throw new IllegalArgumentException("paper 必须是字段映射");
                Map<String, Object> paper = new LinkedHashMap<>();
                for (var entry : raw.entrySet()) {
                    if (!(entry.getKey() instanceof String key)) throw new IllegalArgumentException("Paper 字段名必须是字符串");
                    paper.put(key, entry.getValue());
                }
                return new PaperNote(id, title, path, yaml, contents.substring(header.end()), fingerprint, new PaperData(paper));
            } catch (IllegalArgumentException | NullPointerException error) {
                throw new IOException("Paper 字段错误：" + error.getMessage(), error);
            }
        }
        return new Note(id, title, path, yaml, contents.substring(header.end()), fingerprint);
    }

    public static Map<String, Object> metadata(String yaml) throws IOException {
        try {
            if (new Load(YAML_SETTINGS).loadFromString(yaml) instanceof Map<?, ?> fields) {
                Map<String, Object> result = new LinkedHashMap<>();
                for (var field : fields.entrySet()) {
                    if (!(field.getKey() instanceof String name)) {
                        throw new IOException("YAML 字段名必须是字符串。");
                    }
                    result.put(name, field.getValue());
                }
                return result;
            }
            throw new IOException("YAML front matter 必须是字段映射。");
        } catch (YamlEngineException exception) {
            throw new IOException("YAML front matter 格式错误。", exception);
        }
    }

    private static String fingerprint(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("JDK 缺少 SHA-256。", exception);
        }
    }
}
