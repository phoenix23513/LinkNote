package linknote.storage;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;

/** Copies packaged examples to a fresh writable folder; existing user notes are never replaced. */
public final class SampleVault {
    private SampleVault() { }
    public static Path create() throws IOException {
        Path parent = Path.of(System.getProperty("user.home"), "LinkNote Examples"); Files.createDirectories(parent);
        Path directory = Files.createTempDirectory(parent, "demo-");
        Path notes = Files.createDirectory(directory.resolve("notes"));
        for (String name : List.of("matrix_blocking.md", "cache_locality.md")) {
            try (var input = SampleVault.class.getResourceAsStream("/sample_vault/notes/" + name)) {
                if (input == null) throw new IOException("发行包缺少示例资源：" + name);
                Files.copy(input, notes.resolve(name));
            }
        }
        return notes.resolve("matrix_blocking.md");
    }
}
