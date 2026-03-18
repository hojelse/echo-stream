package cern.exercise.storage;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.function.Function;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import cern.exercise.core.SeenState;
import cern.exercise.storage.api.SeenStateStore;

/**
 * Disk-backed {@link SeenStateStore} with one file per hashed key.
 *
 * <p>Guarantees:</p>
 * <ul>
 * <li>{@code get(key)} returns {@code null} element of that key exists.</li>
 * <li>Updates are written temp-file-and-atomic-move to avoid partial writes.</li>
 * <li>A fresh temporary storage directory is created per instance and removed on {@code close()}.</li>
 * </ul>
 *
 * <p>Limitations:</p>
 * <ul>
 * <li>Intended for a synchronized single-thread use case.</li>
 * <li>No crash recovery guarantees across process failures.</li>
 * <li>Key identity depends on Java serialization bytes, then on the configured hash function.</li>
 * <li>Disk usage can grow without bound with an unbounded number of distinct keys, because each
 * new key hash creates another state file.</li>
 * <li>In-memory state stays small and mostly constant (paths and function references), no
 * in-memory index of all keys is maintained, but would give better performance...</li>
 * </ul>
 */
public final class FileBackedSeenStateStore<K extends Serializable> implements SeenStateStore<K> {
    private static final String STORAGE_ROOT_PREFIX = "findDuplicates-";
    private static final String MAP_SUBDIR = "state";
    private static final String ENTRY_SUFFIX = ".state";
    private static final String TEMP_SUFFIX = ".tmp";
    private static final HexFormat HEX = HexFormat.of();

    private final Path baseDir;
    private final Path dir;
    private final Function<SeenState, String> valueSerializer;
    private final Function<String, SeenState> valueParser;
    private final Function<byte[], String> hashFunction;

    public FileBackedSeenStateStore(Function<SeenState, String> valueSerializer,
            Function<String, SeenState> valueParser) {
        this(null, valueSerializer, valueParser, FileBackedSeenStateStore::hashKey);
    }

    public FileBackedSeenStateStore(Path parentDir,
            Function<SeenState, String> valueSerializer,
            Function<String, SeenState> valueParser) {
        this(parentDir, valueSerializer, valueParser, FileBackedSeenStateStore::hashKey);
    }

    public FileBackedSeenStateStore(
            Function<SeenState, String> valueSerializer,
            Function<String, SeenState> valueParser,
            Function<byte[], String> hashFunction) {
        this(null, valueSerializer, valueParser, hashFunction);
    }

    public FileBackedSeenStateStore(Path parentDir,
            Function<SeenState, String> valueSerializer,
            Function<String, SeenState> valueParser,
            Function<byte[], String> hashFunction) {

        this.valueSerializer = Objects.requireNonNull(valueSerializer, "valueSerializer should not be null");
        this.valueParser = Objects.requireNonNull(valueParser, "valueParser should not be null");
        this.hashFunction = Objects.requireNonNull(hashFunction, "hashFunction should not be null");

        try {
            this.baseDir = parentDir == null
                    ? Files.createTempDirectory(STORAGE_ROOT_PREFIX)
                    : Files.createTempDirectory(parentDir, STORAGE_ROOT_PREFIX);

            this.dir = baseDir.resolve(MAP_SUBDIR);
            Files.createDirectories(dir);
        } catch (IOException ex) {
            throw new RuntimeException("Could not create disk map directory", ex);
        }
    }

    public SeenState get(K key) {
        Path file = filePathForKey(key);
        if (!Files.exists(file)) {
            return null;
        }
        try {
            String rawValue = Files.readString(file, StandardCharsets.UTF_8);
            return valueParser.apply(rawValue);
        } catch (IOException ex) {
            throw new RuntimeException("Could not read map entry " + file, ex);
        }
    }

    public void put(K key, SeenState value) {
        Objects.requireNonNull(value, "value should not be null");

        Path file = filePathForKey(key);
        String content = valueSerializer.apply(value);
        Path tmp = null;

        try {
            tmp = Files.createTempFile(dir, file.getFileName().toString(), TEMP_SUFFIX);
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            Files.move(
                    tmp,
                    file,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            tmp = null;
        } catch (IOException ex) {
            throw new RuntimeException("Could not write map entry " + file, ex);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // best-effort cleanup
                }
            }
        }
    }

    private Path filePathForKey(K key) {
        Objects.requireNonNull(key, "key should not be null");
        return dir.resolve(hashFunction.apply(serialize(key)) + ENTRY_SUFFIX);
    }

    private static String hashKey(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HEX.formatHex(digest.digest(data));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }

    private static byte[] serialize(Serializable value) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
                ObjectOutputStream oos = new ObjectOutputStream(baos)) {
            oos.writeObject(value);
            oos.flush();
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new RuntimeException("Could not serialize map key", ex);
        }
    }

    @Override
    public void close() {
        deleteRecursively(baseDir);
    }

    private static void deleteRecursively(Path path) {
        if (path == null || !Files.exists(path)) {
            return;
        }
        try (var walk = Files.walk(path)) {
            walk.sorted((a, b) -> b.getNameCount() - a.getNameCount())
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ex) {
                            throw new RuntimeException("Could not delete " + p, ex);
                        }
                    });
        } catch (IOException ex) {
            throw new RuntimeException("Could not clean up " + path, ex);
        }
    }
}