package cern.exercise;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import cern.exercise.core.DiskBackedDuplicateFinder;
import cern.exercise.core.SeenState;
import cern.exercise.core.api.DuplicateFinder;
import cern.exercise.storage.FileBackedOrderedBuffer;
import cern.exercise.storage.FileBackedSeenStateStore;

/**
 * Runs a file-backed duplicate finding workload and samples heap and
 * disk usage.
 *
 * Args:
 * 0. scenario (BOUNDED_CYCLE | IMMEDIATE_PAIRS | UNIQUE_INFINITE)
 * 1. sample period in seconds
 * 2. max profiling duration in seconds
 * 3. number of generated elements
 * 4. throttle per element in microseconds
 */
public final class ProfilingRunner {
    private static final Path DEFAULT_PROFILING_ROOT = Paths.get("build", "profile-cycle");
    private static final int DEFAULT_SAMPLE_SECONDS = 1;
    private static final int DEFAULT_DURATION_SECONDS = 30;
    private static final long DEFAULT_ELEMENT_COUNT = 500_000L;
    private static final int DEFAULT_THROTTLE_MICROS = 50;

    private ProfilingRunner() {
    }

    public static void main(String[] args) throws Exception {
        Scenario scenario = parseScenario(args.length > 0 ? args[0] : Scenario.BOUNDED_CYCLE.name());
        int sampleSeconds = parsePositiveInt(
            args.length > 1 ? args[1] : Integer.toString(DEFAULT_SAMPLE_SECONDS),
            "sampleSeconds");
        int durationSeconds = parsePositiveInt(
            args.length > 2 ? args[2] : Integer.toString(DEFAULT_DURATION_SECONDS),
            "durationSeconds");
        long elementCount = parsePositiveLong(
            args.length > 3 ? args[3] : Long.toString(DEFAULT_ELEMENT_COUNT),
            "elementCount");
        int throttleMicros = parseNonNegativeInt(
            args.length > 4 ? args[4] : Integer.toString(DEFAULT_THROTTLE_MICROS),
            "throttleMicros");

        Path profilingRoot = Files.createDirectories(DEFAULT_PROFILING_ROOT.toAbsolutePath().normalize());
        Path runDirectory = Files.createTempDirectory(profilingRoot, "run-");

        System.out.println("Scenario: " + scenario.name());
        System.out.println("Sampling every " + sampleSeconds + " second(s)");
        System.out.println("Profiling root: " + profilingRoot);
        System.out.println("Run directory: " + runDirectory);

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<Long> worker = executor.submit(() -> runScenario(scenario, runDirectory, elementCount, throttleMicros));

        Instant startedAt = Instant.now();
        Duration samplePeriod = Duration.ofSeconds(sampleSeconds);

        for (long elapsedSeconds = 0; elapsedSeconds <= durationSeconds; elapsedSeconds += sampleSeconds) {
            printSample(elapsedSeconds, runDirectory);

            if (worker.isDone()) {
                break;
            }

            if (elapsedSeconds + sampleSeconds <= durationSeconds) {
                sleepUninterruptibly(samplePeriod);
            }
        }

        if (!worker.isDone()) {
            worker.cancel(true);
        }

        try {
            try {
                Long duplicates = worker.get(2, TimeUnit.SECONDS);
                System.out.println("Completed. Duplicates emitted: " + duplicates);
            } catch (CancellationException ex) {
                System.out.println("Stopped after max profiling duration.");
            } catch (TimeoutException ex) {
                System.out.println("Worker did not stop in time after cancellation.");
            } catch (ExecutionException ex) {
                Throwable cause = ex.getCause();
                if (cause instanceof CancellationException) {
                    System.out.println("Stopped after max profiling duration.");
                } else {
                    throw ex;
                }
            }
        } finally {
            executor.shutdownNow();
        }

        long wallClockSeconds = Duration.between(startedAt, Instant.now()).toSeconds();
        System.out.println("Elapsed wall time: " + wallClockSeconds + "s");
    }

    private static long runScenario(Scenario scenario, Path runDirectory, long elementCount, int throttleMicros) {
        DuplicateFinder<Long> duplicateFinder = new DiskBackedDuplicateFinder<>(
                () -> new FileBackedOrderedBuffer<>(runDirectory),
                () -> new FileBackedSeenStateStore<>(runDirectory, SeenState::name, SeenState::valueOf));

        try (Stream<Long> input = scenario.buildInput(elementCount, throttleMicros);
                Stream<Long> duplicates = duplicateFinder.findDuplicates(input)) {
            return duplicates.count();
        }
    }

    private static void printSample(long elapsedSeconds, Path runDirectory) {
        long heapUsed = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        long heapCommitted = Runtime.getRuntime().totalMemory();
        long diskBytes = directorySize(runDirectory);

        System.out.printf(Locale.ROOT,
                "t=%4ds heapUsed=%12d heapCommitted=%12d disk=%12d%n",
                elapsedSeconds,
                heapUsed,
                heapCommitted,
                diskBytes);
    }

    private static long directorySize(Path directory) {
        if (!Files.exists(directory)) {
            return 0L;
        }
        try (Stream<Path> walk = Files.walk(directory)) {
            return walk.filter(Files::isRegularFile)
                    .mapToLong(file -> {
                        try {
                            return Files.size(file);
                        } catch (IOException ex) {
                            throw new RuntimeException("Could not read file size for " + file, ex);
                        }
                    })
                    .sum();
        } catch (IOException ex) {
            throw new RuntimeException("Could not compute directory size for " + directory, ex);
        }
    }

    private static Scenario parseScenario(String raw) {
        try {
            return Scenario.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Unknown scenario '" + raw + "'. Expected one of: BOUNDED_CYCLE, IMMEDIATE_PAIRS, UNIQUE_INFINITE",
                    ex);
        }
    }

    private static int parsePositiveInt(String raw, String name) {
        int value = Integer.parseInt(raw);
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be > 0");
        }
        return value;
    }

    private static int parseNonNegativeInt(String raw, String name) {
        int value = Integer.parseInt(raw);
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be >= 0");
        }
        return value;
    }

    private static long parsePositiveLong(String raw, String name) {
        long value = Long.parseLong(raw);
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be > 0");
        }
        return value;
    }

    private static void sleepUninterruptibly(Duration duration) {
        long remainingNanos = duration.toNanos();
        long end = System.nanoTime() + remainingNanos;
        while (remainingNanos > 0L) {
            LockSupport.parkNanos(remainingNanos);
            remainingNanos = end - System.nanoTime();
        }
    }

    private enum Scenario {
        BOUNDED_CYCLE {
            @Override
            Stream<Long> buildInput(long elementCount, int throttleMicros) {
                return LongStream.range(0, elementCount)
                        .map(i -> i % 10_000L)
                        .boxed()
                        .map(value -> throttle(value, throttleMicros));
            }
        },
        IMMEDIATE_PAIRS {
            @Override
            Stream<Long> buildInput(long elementCount, int throttleMicros) {
                return LongStream.range(0, elementCount)
                        .map(i -> i / 2L)
                        .boxed()
                        .map(value -> throttle(value, throttleMicros));
            }
        },
        UNIQUE_INFINITE {
            @Override
            Stream<Long> buildInput(long elementCount, int throttleMicros) {
                return LongStream.range(0, elementCount)
                        .boxed()
                        .map(value -> throttle(value, throttleMicros));
            }
        };

        abstract Stream<Long> buildInput(long elementCount, int throttleMicros);

        static Long throttle(Long value, int throttleMicros) {
            if (Thread.currentThread().isInterrupted()) {
                throw new CancellationException("Profiling worker interrupted");
            }

            if (throttleMicros > 0) {
                LockSupport.parkNanos(TimeUnit.MICROSECONDS.toNanos(throttleMicros));
            }

            if (Thread.currentThread().isInterrupted()) {
                throw new CancellationException("Profiling worker interrupted");
            }

            return value;
        }
    }
}