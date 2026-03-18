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

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@State(Scope.Thread)
@Fork(1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
public class SingleFileOrderedBufferBenchmark {

    public static final class Payload implements Serializable {
        private static final long serialVersionUID = 1L;

        private final String id;
        private final byte[] bytes;

        public Payload(String id, byte[] bytes) {
            this.id = id;
            this.bytes = bytes;
        }

        public static Payload create(int size, int index) {
            return new Payload(UUID.randomUUID() + "-" + index, new byte[size]);
        }

        public String getId() {
            return id;
        }

        public byte[] getBytes() {
            return bytes;
        }
    }

    @Param({"256", "1024", "4096"})
    int payloadSize;

    @Param({"100", "1000"})
    int batchSize;

    private SingleFileOrderedBuffer<Payload> buffer;

    @Setup(Level.Iteration)
    public void setup() {
        buffer = new SingleFileOrderedBuffer<>();
    }

    @TearDown(Level.Iteration)
    public void tearDown() {
        buffer.close();
    }

    @Benchmark
    public Payload offerThenPoll() {
        Payload payload = Payload.create(payloadSize, 0);
        buffer.offer(payload);
        return buffer.poll();
    }

    @Benchmark
    public int bulkOfferThenDrain() {
        for (int i = 0; i < batchSize; i++) {
            buffer.offer(Payload.create(payloadSize, i));
        }

        int drained = 0;
        while (!buffer.isEmpty()) {
            Payload payload = buffer.poll();
            if (payload == null) {
                throw new IllegalStateException("Unexpected null from non-empty buffer");
            }
            drained++;
        }
        return drained;
    }
}