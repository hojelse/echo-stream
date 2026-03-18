package cern.exercise;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Serializable;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import cern.exercise.core.DuplicateFinderImpl;
import cern.exercise.core.DiskBackedDuplicateFinder;
import cern.exercise.core.SeenState;
import cern.exercise.core.api.DuplicateFinder;
import cern.exercise.storage.FileBackedOrderedBuffer;
import cern.exercise.storage.FileBackedSeenStateStore;
import cern.exercise.storage.api.OrderedBuffer;

class DiskBackedDuplicateFinderRefactorTest {

    @Test
    void diskBackedFinderShouldAllowSwappingDiskStorageImplementations() {
        DuplicateFinder<String> finder = new DiskBackedDuplicateFinder<>(
                FileBackedOrderedBuffer::new,
                () -> new FileBackedSeenStateStore<>(SeenState::name, SeenState::valueOf));

        List<String> result;
        try (Stream<String> duplicates = finder.findDuplicates(Stream.of("b", "a", "b", "c", "a", "d", "d"))) {
            result = duplicates.toList();
        }

        assertEquals(List.of("b", "a", "d"), result);
    }

    @Test
    void duplicateFinderImplShouldCloseOpenedBufferIfSeenStateStoreCreationFails() {
        AtomicBoolean bufferClosed = new AtomicBoolean(false);

        DuplicateFinder<String> finder = new DuplicateFinderImpl<>(
                () -> new CloseMockOrderedBuffer<>(bufferClosed),
                () -> {
                    throw new IllegalStateException("state store initialization failed");
                });

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> finder.findDuplicates(Stream.of("a", "a")));

        assertEquals("state store initialization failed", ex.getMessage());
        assertTrue(bufferClosed.get(), "Expected opened buffer to be closed on initialization failure");
    }

    private static final class CloseMockOrderedBuffer<E extends Serializable> implements OrderedBuffer<E> {
        private final AtomicBoolean closed;

        private CloseMockOrderedBuffer(AtomicBoolean closed) {
            this.closed = closed;
        }

        @Override
        public void offer(E item) {
            // no-op for this lifecycle test
        }

        @Override
        public E poll() {
            return null;
        }

        @Override
        public boolean isEmpty() {
            return true;
        }

        @Override
        public void close() {
            closed.set(true);
        }
    }
}
