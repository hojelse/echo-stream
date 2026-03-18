package cern.exercise;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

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
import org.openjdk.jmh.annotations.Warmup;

import cern.exercise.core.DiskBackedDuplicateFinder;
import cern.exercise.core.EagerDuplicateFinder;
import cern.exercise.core.api.DuplicateFinder;

@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@State(Scope.Thread)
@Fork(2)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
public class DuplicateFinderBenchmark {

    @Param({"1000"})
    int size;

    @Param({"0.05", "0.50", "0.90"})
    double duplicateRatio;

    private List<Integer> data;
    private DuplicateFinder<Integer> eager;
    private DuplicateFinder<Integer> lazy;

    @Setup(Level.Trial)
    public void setupData() {
        int uniqueKeys = (int) Math.max(1, size * (1 - duplicateRatio));
        Random rng = new Random(42);
        data = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            data.add(rng.nextInt(uniqueKeys));
        }
    }

    @Setup(Level.Iteration)
    public void setupFinders() {
        eager = new EagerDuplicateFinder<>();
        lazy = new DiskBackedDuplicateFinder<>();
    }

    @Benchmark
    public long eager() {
        try (Stream<Integer> duplicates = eager.findDuplicates(data.stream())) {
            return duplicates.count();
        }
    }

    @Benchmark
    public long lazy() {
        try (Stream<Integer> duplicates = lazy.findDuplicates(data.stream())) {
            return duplicates.count();
        }
    }
}