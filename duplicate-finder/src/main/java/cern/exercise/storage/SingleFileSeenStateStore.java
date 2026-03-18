package cern.exercise.storage;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.io.RandomAccessFile;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Objects;
import java.util.function.Function;

import cern.exercise.core.SeenState;
import cern.exercise.storage.api.SeenStateStore;

/**
 * Temporary disk-backed {@link SeenStateStore} that appends all entries to one
 * binary file.
 *
 * <p>Guarantees:</p>
 * <ul>
 * <li>{@code get(key)} returns {@code null} there is no entry.</li>
 * <li>Keys are matched by equality of their Java-serialized bytes.</li>
 * <li>A fresh temporary directory is created per instance and removed on
 * {@code close()}.</li>
 * </ul>
 *
 * <p>Limitations:</p>
 * <ul>
 * <li>Intended for a synchronized single thread.</li>
 * <li>Reads are linear in file size because lookups scan the full file.</li>
 * <li>Writes are append-only, so disk can grow without bound as {@code put()} calls accumulate.
 * </li>
 * <li>Not crash-safe/durable and no corruption recovery.</li>
 * <li>In-memory usage is mostly constant (single file handle and transient buffers); the latest
 * matching value tracked during a scan does not accumulate all historical values in RAM.</li>
 * <li>Intended for bounded-lifetime processing, not long-term persistence.</li>
 * </ul>
 */
public final class SingleFileSeenStateStore<K extends Serializable> implements SeenStateStore<K> {
    private static final String STORAGE_ROOT_PREFIX = "findDuplicates-";
    private static final String MAP_SUBDIR = "state";
    private static final String FILE_NAME = "store.bin";

    private final Path baseDir;
    private final Path dir;
    private final Path filePath;
    private final RandomAccessFile file;

    private final Function<SeenState, String> valueSerializer;
    private final Function<String, SeenState> valueParser;

    public SingleFileSeenStateStore(
            Function<SeenState, String> valueSerializer,
            Function<String, SeenState> valueParser) {
        this(null, valueSerializer, valueParser);
    }

    public SingleFileSeenStateStore(
            Path parentDir,
            Function<SeenState, String> valueSerializer,
            Function<String, SeenState> valueParser) {

        this.valueSerializer = Objects.requireNonNull(valueSerializer, "valueSerializer should not be null");
        this.valueParser = Objects.requireNonNull(valueParser, "valueParser should not be null");

        try {
            this.baseDir = parentDir == null
                    ? Files.createTempDirectory(STORAGE_ROOT_PREFIX)
                    : Files.createTempDirectory(parentDir, STORAGE_ROOT_PREFIX);

            this.dir = baseDir.resolve(MAP_SUBDIR);
            Files.createDirectories(dir);

            this.filePath = dir.resolve(FILE_NAME);
            this.file = new RandomAccessFile(filePath.toFile(), "rw");
        } catch (IOException ex) {
            throw new RuntimeException("Could not create disk-backed state store", ex);
        }
    }

    @Override
    public synchronized SeenState get(K key) {
        Objects.requireNonNull(key, "key should not be null");

        byte[] targetKey = serialize(key);
        SeenState lastSeen = null;

        try {
            file.seek(0L);

            while (file.getFilePointer() < file.length()) {
                int keyLength = file.readInt();
                byte[] keyBytes = new byte[keyLength];
                file.readFully(keyBytes);

                int valueLength = file.readInt();
                byte[] valueBytes = new byte[valueLength];
                file.readFully(valueBytes);

                if (matches(keyBytes, targetKey)) {
                    String rawValue = new String(valueBytes, StandardCharsets.UTF_8);
                    lastSeen = valueParser.apply(rawValue);
                }
            }

            return lastSeen;
        } catch (IOException ex) {
            throw new RuntimeException("Could not read state for key", ex);
        }
    }

    @Override
    public synchronized void put(K key, SeenState value) {
        Objects.requireNonNull(key, "key should not be null");
        Objects.requireNonNull(value, "value should not be null");

        byte[] keyBytes = serialize(key);
        byte[] valueBytes = valueSerializer.apply(value).getBytes(StandardCharsets.UTF_8);

        try {
            file.seek(file.length());
            file.writeInt(keyBytes.length);
            file.write(keyBytes);
            file.writeInt(valueBytes.length);
            file.write(valueBytes);
        } catch (IOException ex) {
            throw new RuntimeException("Could not write state for key", ex);
        }
    }

    @Override
    public synchronized void close() {
        try {
            file.close();
        } catch (IOException ex) {
            throw new RuntimeException("Could not close state store", ex);
        } finally {
            deleteRecursively(baseDir);
        }
    }

    private static boolean matches(byte[] left, byte[] right) {
        if (left.length != right.length) {
            return false;
        }
        for (int i = 0; i < left.length; i++) {
            if (left[i] != right[i]) {
                return false;
            }
        }
        return true;
    }

    private static byte[] serialize(Serializable value) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
                ObjectOutputStream oos = new ObjectOutputStream(baos)) {
            oos.writeObject(value);
            oos.flush();
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new RuntimeException("Could not serialize store key", ex);
        }
    }

    private static void deleteRecursively(Path path) {
        if (path == null || !Files.exists(path)) {
            return;
        }
        try (var walk = Files.walk(path)) {
            walk.sorted(Comparator.reverseOrder())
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