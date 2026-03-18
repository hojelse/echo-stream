package cern.exercise.storage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Base64;
import java.util.Objects;

import cern.exercise.storage.api.OrderedBuffer;

/**
 * Disk-backed FIFO buffer implemented as one file per queued element.
 *
 * <p>Guarantees:</p>
 * <ul>
 * <li>Preserves insertion order: {@code poll()} returns values in the order of {@code offer()}.</li>
 * <li>{@code poll()} returns {@code null} when the buffer is empty.</li>
 * <li>A fresh temporary storage directory is created per instance and removed on {@code close()}.</li>
 * </ul>
 *
 * <p>Limitations:</p>
 * <ul>
 * <li>Intended for a synchronized single-thread use case.</li>
 * <li>No crash recovery and no durability guarantees across process failures.</li>
 * <li>Element encoding relies on Java serialization.</li>
 * <li>Disk usage can grow without bound because each queued
 * element is persisted as a separate file until consumed.</li>
 * <li>In-memory state is intentionally small and mostly constant (path references and read/write
 * counters), but per-operation temporary byte arrays can be large if elements are large.</li>
 * </ul>
 */
public final class FileBackedOrderedBuffer<E extends Serializable> implements OrderedBuffer<E> {
    private static final String STORAGE_ROOT_PREFIX = "findDuplicates-";
    private static final String QUEUE_SUBDIR = "slidingWindow";
    private static final String ENTRY_SUFFIX = ".window";
    private static final String TEMP_SUFFIX = ".tmp";
    private static final String CLAIMED_SUFFIX = ".claimed";

    private final Path baseDir;
    private final Path dir;
    private long writeOrder;
    private long readOrder;

    public FileBackedOrderedBuffer() {
        this(null);
    }

    public FileBackedOrderedBuffer(Path parentDir) {
        try {
            this.baseDir = parentDir == null
                    ? Files.createTempDirectory(STORAGE_ROOT_PREFIX)
                    : Files.createTempDirectory(parentDir, STORAGE_ROOT_PREFIX);
            this.dir = baseDir.resolve(QUEUE_SUBDIR);
            Files.createDirectories(dir);
        } catch (IOException ex) {
            throw new RuntimeException("Could not create disk deque directory", ex);
        }
    }

    public void offer(E item) {
        Objects.requireNonNull(item, "item should not be null");
        String payload = Base64.getEncoder().encodeToString(serialize(item));
        Path file = dir.resolve(writeOrder + ENTRY_SUFFIX);
        writeStringAtomically(file, payload);
        writeOrder++;
    }

    public E poll() {
        if (isEmpty()) {
            return null;
        }

        Path file = dir.resolve(readOrder + ENTRY_SUFFIX);
        Path claimed = claimAtomically(file);

        String payloadBase64 = readString(claimed);

        try {
            Files.deleteIfExists(claimed);
        } catch (IOException ex) {
            throw new RuntimeException("Could not delete sliding window entry " + claimed, ex);
        }

        readOrder++;
        byte[] payload = Base64.getDecoder().decode(payloadBase64);
        return deserialize(payload);
    }

    public boolean isEmpty() {
        return readOrder >= writeOrder;
    }

    private static String readString(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new RuntimeException("Could not read " + file, ex);
        }
    }

    private void writeStringAtomically(Path file, String content) {
        Path tmp = null;
        try {
            tmp = Files.createTempFile(dir, file.getFileName().toString(), TEMP_SUFFIX);
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            Files.move(
                    tmp,
                    file,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            throw new RuntimeException("Atomic move not supported for " + file, ex);
        } catch (IOException ex) {
            throw new RuntimeException("Could not write " + file, ex);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // best effort cleanup
                }
            }
        }
    }

    private Path claimAtomically(Path file) {
        Path claimed = dir.resolve(file.getFileName().toString() + CLAIMED_SUFFIX);
        try {
            Files.move(file, claimed, StandardCopyOption.ATOMIC_MOVE);
            return claimed;
        } catch (AtomicMoveNotSupportedException ex) {
            throw new RuntimeException("Atomic move not supported for " + file, ex);
        } catch (IOException ex) {
            throw new RuntimeException("Could not atomically claim " + file, ex);
        }
    }

    private static byte[] serialize(Serializable value) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
                ObjectOutputStream oos = new ObjectOutputStream(baos)) {
            oos.writeObject(value);
            oos.flush();
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new RuntimeException("Could not serialize deque element", ex);
        }
    }

    @SuppressWarnings("unchecked")
    private E deserialize(byte[] payload) {
        try (ByteArrayInputStream bais = new ByteArrayInputStream(payload);
                ObjectInputStream ois = new ObjectInputStream(bais)) {
            return (E) ois.readObject();
        } catch (IOException | ClassNotFoundException ex) {
            throw new RuntimeException("Could not deserialize deque element", ex);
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