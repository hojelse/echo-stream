package cern.exercise.core;

import java.io.Serializable;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Stream;

import cern.exercise.core.api.DuplicateFinder;
import cern.exercise.storage.SingleFileOrderedBuffer;
import cern.exercise.storage.SingleFileSeenStateStore;
import cern.exercise.storage.api.OrderedBuffer;
import cern.exercise.storage.api.SeenStateStore;

/**
 * Returns each duplicated value once, ordered by first appearance in the
 * source.
 * 
 * <ul>
 * <li>Always call with try-with-resources.</li>
 * <li>Is productive on infinite streams until a non-duplicate is
 * considered.</li>
 * <li>Disk usage may grow without bound for infinite streams, or longs streams
 * <li>Large single items could give Memory-out-of-bounds.</li>
 * <li>Requires that type {@code T} is non-null.</li>
 * <li>Requires that type {@code T} has stable {@code hashCode()} and
 * {@code equals()} implementations.</li>
 * <li>If a parallel stream is provided, it is handled sequentially.</li>
 * </ul>
 * 
 * @param stream a possible infinite, non-null {@link Stream} of non-null
 *               elements
 * @throws NullPointerException if {@code stream} is null or a consumed element
 *                              of the source stream is null
 * @return a sequential {@link Stream} emitting each duplicated value once,
 *         in the order they first appear in the source
 */
public class DiskBackedDuplicateFinder<T extends Serializable> implements DuplicateFinder<T> {
    private final DuplicateFinder<T> delegate;

    public DiskBackedDuplicateFinder() {
        this(null);
    }

    public DiskBackedDuplicateFinder(Path parentDir) {
        this(
                () -> new SingleFileOrderedBuffer<>(parentDir),
                () -> new SingleFileSeenStateStore<>(parentDir, SeenState::name, SeenState::valueOf));
    }

    public DiskBackedDuplicateFinder(
            Supplier<? extends OrderedBuffer<T>> bufferSupplier,
            Supplier<? extends SeenStateStore<T>> seenStateStoreSupplier) {
        this.delegate = new DuplicateFinderImpl<>(
                Objects.requireNonNull(bufferSupplier, "bufferSupplier should not be null"),
                Objects.requireNonNull(seenStateStoreSupplier, "seenStateStoreSupplier should not be null"));
    }

    @Override
    public Stream<T> findDuplicates(Stream<T> stream) {
        return delegate.findDuplicates(stream);
    }
}
