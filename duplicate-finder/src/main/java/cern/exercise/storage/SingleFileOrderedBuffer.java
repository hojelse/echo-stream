package cern.exercise.storage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.RandomAccessFile;
import java.io.Serializable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Objects;

import cern.exercise.storage.api.OrderedBuffer;

/**
 * Temporary disk-backed FIFO buffer backed by a single append-only binary file.
 *
 * <p>Guarantees:</p>
 * <ul>
 * <li>Preserves insertion order: {@code poll()} returns items in the same order as {@code offer()}.</li>
 * <li>{@code poll()} returns {@code null} when empty.</li>
 * <li>When fully drained, the backing file is truncated to reclaim space.</li>
 *  <li>A fresh temporary directory is created per instance and removed on
 * {@code close()}.</li>
 * </ul>
 *
 * <p>Limitations:</p>
 * <ul>
 * <li>Intended for a synchronized single thread.</li>
 * <li>Not crash-safe/durable and no corruption recovery.</li>
 * <li>Element encoding relies on Java serialization.</li>
 * <li>Single-file design is an I/O bottleneck under heavy throughput.</li>
 * <li>Disk usage can grow without bound while outstanding queue depth is unbounded; the file is
 * only truncated after the queue is fully drained.</li>
 * <li>In-memory state remains small (file handle and read/write offsets), but per-operation
 * temporary byte arrays can be large if elements are large.</li>
 *  <li>Intended for bounded-lifetime processing, not long-term persistence.</li>
 * </ul>
 */
public final class SingleFileOrderedBuffer<E extends Serializable> implements OrderedBuffer<E> {
    private static final String STORAGE_ROOT_PREFIX = "findDuplicates-";
    private static final String QUEUE_SUBDIR = "slidingWindow";
    private static final String FILE_NAME = "buffer.bin";

    private final Path baseDir;
    private final Path dir;
    private final Path filePath;
    private final RandomAccessFile file;

    private long readPosition = 0L;
    private long writePosition = 0L;

    public SingleFileOrderedBuffer() {
        this(null);
    }

    public SingleFileOrderedBuffer(Path parentDir) {
        try {
            this.baseDir = parentDir == null
                    ? Files.createTempDirectory(STORAGE_ROOT_PREFIX)
                    : Files.createTempDirectory(parentDir, STORAGE_ROOT_PREFIX);
            this.dir = baseDir.resolve(QUEUE_SUBDIR);
            Files.createDirectories(dir);

            this.filePath = dir.resolve(FILE_NAME);
            this.file = new RandomAccessFile(filePath.toFile(), "rw");
            this.writePosition = file.length();
        } catch (IOException ex) {
            throw new RuntimeException("Could not create disk-backed buffer", ex);
        }
    }

    @Override
    public synchronized void offer(E item) {
        Objects.requireNonNull(item, "item should not be null");

        byte[] payload = serialize(item);

        try {
            file.seek(writePosition);
            file.writeInt(payload.length);
            file.write(payload);
            writePosition = file.getFilePointer();
        } catch (IOException ex) {
            throw new RuntimeException("Could not append item to buffer", ex);
        }
    }

    @Override
    public synchronized E poll() {
        if (isEmpty()) {
            return null;
        }

        try {
            file.seek(readPosition);

            int length;
            try {
                length = file.readInt();
            } catch (EOFException ex) {
                throw new RuntimeException("Unexpected EOF while reading record length", ex);
            }

            byte[] payload = new byte[length];
            file.readFully(payload);

            readPosition = file.getFilePointer();

            if (readPosition == writePosition) {
                resetFile();
            }

            return deserialize(payload);
        } catch (IOException ex) {
            throw new RuntimeException("Could not read item from buffer", ex);
        }
    }

    @Override
    public synchronized boolean isEmpty() {
        return readPosition >= writePosition;
    }

    private void resetFile() {
        try {
            file.setLength(0L);
            readPosition = 0L;
            writePosition = 0L;
            file.seek(0L);
        } catch (IOException ex) {
            throw new RuntimeException("Could not reset buffer file", ex);
        }
    }

    private static byte[] serialize(Serializable value) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
                ObjectOutputStream oos = new ObjectOutputStream(baos)) {
            oos.writeObject(value);
            oos.flush();
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new RuntimeException("Could not serialize buffer element", ex);
        }
    }

    @SuppressWarnings("unchecked")
    private E deserialize(byte[] payload) {
        try (ByteArrayInputStream bais = new ByteArrayInputStream(payload);
                ObjectInputStream ois = new ObjectInputStream(bais)) {
            return (E) ois.readObject();
        } catch (IOException | ClassNotFoundException ex) {
            throw new RuntimeException("Could not deserialize buffer element", ex);
        }
    }

    @Override
    public synchronized void close() {
        try {
            file.close();
        } catch (IOException ex) {
            throw new RuntimeException("Could not close buffer file", ex);
        } finally {
            deleteRecursively(baseDir);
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