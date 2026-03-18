package cern.exercise.core;

import java.io.Serializable;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import cern.exercise.core.api.DuplicateFinder;
import cern.exercise.storage.api.OrderedBuffer;
import cern.exercise.storage.api.SeenStateStore;

/**
 * Duplicate finder that preserves encounter order.
 *
 * Duplicate computation is lazy (driven by stream consumption), but storage allocation happens
 * when {@link #findDuplicates(Stream)} is called. Each invocation uses an {@link OrderedBuffer}
 * and a {@link SeenStateStore}; both are closed from the returned stream's {@code onClose}.
 * Opening failures close already-opened resources via
 * {@link #closeSuppressing(AutoCloseable, Throwable)}.
 *
 * Processing is forced to sequential mode and is not safe for concurrent consumption.
 * Memory/disk limits depend on the chosen storage implementations and may be unbounded for
 * unbounded input.
 */
public class DuplicateFinderImpl<T extends Serializable> implements DuplicateFinder<T> {

    private final Supplier<? extends OrderedBuffer<T>> bufferSupplier;
    private final Supplier<? extends SeenStateStore<T>> seenStateStoreSupplier;

    public DuplicateFinderImpl(
            Supplier<? extends OrderedBuffer<T>> bufferSupplier,
            Supplier<? extends SeenStateStore<T>> seenStateStoreSupplier) {
        this.bufferSupplier = Objects.requireNonNull(bufferSupplier, "bufferSupplier should not be null");
        this.seenStateStoreSupplier = Objects.requireNonNull(seenStateStoreSupplier, "seenStateStoreSupplier should not be null");
    }

    /**
     * Returns each duplicated value once, ordered by first appearance in the input.
     * 
     * <ul>
     * <li>Requires that stream elements are non-null.</li>
     * <li>If a parallel stream is provided, it is handled sequentially.</li>
     * </ul>
     * 
     * @param stream a finite, non-null {@link Stream} of non-null elements
     * @throws NullPointerException if {@code stream} is null or a consumed element
     *                              from {@code stream} is null
     * @return a sequential {@link Stream} emitting each duplicated value once,
     *         in the order they first appear in the input
     */
    @Override
    public Stream<T> findDuplicates(Stream<T> stream) {
        Objects.requireNonNull(stream, "stream should not be null");

        Iterator<T> source = stream.sequential().iterator();
        OrderedBuffer<T> firstSeenBuffer = null;
        SeenStateStore<T> seenStateStore = null;

        try {
            firstSeenBuffer = bufferSupplier.get();
            seenStateStore = seenStateStoreSupplier.get();
        } catch (RuntimeException | Error ex) {
            closeSuppressing(firstSeenBuffer, ex);
            closeSuppressing(seenStateStore, ex);
            throw ex;
        }

        OrderedBuffer<T> openedFirstSeenBuffer = firstSeenBuffer;
        SeenStateStore<T> openedSeenStateStore = seenStateStore;

        Iterator<T> duplicateStreamIterator = new Iterator<>() {
            private T nextResult;

            @Override
            public boolean hasNext() {
                prepareNext();
                return nextResult != null;
            }

            @Override
            public T next() {
                prepareNext();
                if (nextResult == null) {
                    throw new NoSuchElementException();
                }
                T result = nextResult;
                nextResult = null;
                return result;
            }

            private void prepareNext() {
                while (nextResult == null) {
                    if (openedFirstSeenBuffer.isEmpty()) {
                        if (!source.hasNext()) {
                            return;
                        }
                        computeNextDuplicate();
                        continue;
                    }

                    T candidate = openedFirstSeenBuffer.poll();
                    SeenState candidateState = openedSeenStateStore.get(candidate);
                    while (SeenState.SEEN_ONCE.equals(candidateState) && source.hasNext()) {
                        computeNextDuplicate();
                        candidateState = openedSeenStateStore.get(candidate);
                    }

                    if (SeenState.DUPLICATE.equals(candidateState)) {
                        nextResult = candidate;
                    }
                }
            }

            private void computeNextDuplicate() {
                if (!source.hasNext()) {
                    return;
                }

                T item = Objects.requireNonNull(
                        source.next(),
                        "Elements of the source stream should not be null");

                SeenState currentState = openedSeenStateStore.get(item);
                if (currentState == null) {
                    openedSeenStateStore.put(item, SeenState.SEEN_ONCE);
                    openedFirstSeenBuffer.offer(item);
                } else if (SeenState.SEEN_ONCE.equals(currentState)) {
                    openedSeenStateStore.put(item, SeenState.DUPLICATE);
                }
            }
        };

        return StreamSupport.stream(
                Spliterators.spliteratorUnknownSize(
                        duplicateStreamIterator,
                        Spliterator.ORDERED | Spliterator.NONNULL),
                false)
                .onClose(() -> {
                    try {
                        openedFirstSeenBuffer.close();
                    } finally {
                        try {
                            openedSeenStateStore.close();
                        } finally {
                            stream.close();
                        }
                    }
                });
    }

    /**
     * Best-effort close that preserves the original failure.
     *
     * <p>If close fails, the close error is added to {@code primaryException} as suppressed.</p>
     */
    private static void closeSuppressing(AutoCloseable resource, Throwable primaryException) {
        if (resource == null) {
            return;
        }
        try {
            resource.close();
        } catch (Throwable closeException) {
            primaryException.addSuppressed(closeException);
        }
    }
}
