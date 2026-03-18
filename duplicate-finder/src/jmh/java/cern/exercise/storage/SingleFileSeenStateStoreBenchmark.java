package cern.exercise.storage;

import java.io.Serializable;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

import cern.exercise.core.SeenState;

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@State(Scope.Thread)
@Fork(1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
public class SingleFileSeenStateStoreBenchmark {

    public static final class Key implements Serializable {
        private static final long serialVersionUID = 1L;

        private final String id;
        private final byte[] bytes;

        public Key(String id, byte[] bytes) {
            this.id = id;
            this.bytes = bytes;
        }

        public static Key create(int size, int index) {
            return new Key(UUID.randomUUID() + "-" + index, new byte[size]);
        }

        public String getId() {
            return id;
        }

        public byte[] getBytes() {
            return bytes;
        }
    }

    @Param({"256", "1024", "4096"})
    int keySize;

    @Param({"100", "1000"})
    int entryCount;

    private SingleFileSeenStateStore<Key> store;
    private Key existingKey;
    private Key missingKey;

    @Setup(Level.Iteration)
    public void setup() {
        store = new SingleFileSeenStateStore<>(
                state -> state.name(),
                SeenState::valueOf);

        existingKey = Key.create(keySize, -1);
        missingKey = Key.create(keySize, -2);

        store.put(existingKey, SeenState.SEEN_ONCE);

        for (int i = 0; i < entryCount; i++) {
            store.put(Key.create(keySize, i), (i & 1) == 0 ? SeenState.SEEN_ONCE : SeenState.DUPLICATE);
        }
    }

    @TearDown(Level.Iteration)
    public void tearDown() {
        store.close();
    }

    @Benchmark
    public void putOnly() {
        store.put(Key.create(keySize, entryCount + 1), SeenState.SEEN_ONCE);
    }

    @Benchmark
    public SeenState getExisting() {
        return store.get(existingKey);
    }

    @Benchmark
    public SeenState getMissing() {
        return store.get(missingKey);
    }

    @Benchmark
    public SeenState putThenGet() {
        Key key = Key.create(keySize, entryCount + 2);
        store.put(key, SeenState.SEEN_ONCE);
        return store.get(key);
    }
}