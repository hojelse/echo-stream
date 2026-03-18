package cern.exercise;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import cern.exercise.core.DiskBackedDuplicateFinder;
import cern.exercise.core.api.DuplicateFinder;

class DiskBackedDuplicateFinderTest {

    private static final Duration LIVENESS_TIMEOUT = Duration.ofSeconds(2);
    private static final String TEMP_PREFIX = "findDuplicates";

    @Test
    void lazyDiskBackedFinderShouldCreateTempDirectoryPerCallAndCleanOnClose() throws Exception {
        DuplicateFinder<String> finder = new DiskBackedDuplicateFinder<>();
        Set<Path> before = listTempDirs();

        Set<Path> createdDuringUse;
        try (Stream<String> duplicates = finder.findDuplicates(Stream.of("a", "a"))) {
            duplicates.findFirst();
            Set<Path> during = listTempDirs();
            createdDuringUse = difference(during, before);

            assertFalse(createdDuringUse.isEmpty(), "Expected at least one temp directory to be created");
        }

        Set<Path> after = listTempDirs();
        Set<Path> leaked = difference(after, before);

        assertTrue(
                leaked.isEmpty(),
                () -> "Expected no leaked temp directories, but found: " + leaked);

        for (Path created : createdDuringUse) {
            assertFalse(Files.exists(created), () -> "Temp directory should have been deleted: " + created);
        }
    }

    @ParameterizedTest
    @MethodSource("cern.exercise.DuplicateFinderTestCases#testCases")
    void lazyFinderShouldReturnDuplicatesInFirstAppearanceOrder(
            List<String> input,
            List<String> expected) {

        DuplicateFinder<String> duplicateFinder = new DiskBackedDuplicateFinder<>();

        try (Stream<String> duplicatesStream = duplicateFinder.findDuplicates(input.stream())) {
            List<String> duplicates = duplicatesStream.toList();
            assertEquals(expected, duplicates);
        }
    }

    @Test
    void lazyFinderShouldConsumeOnlyRequiredInputForFirstResult() {
        AtomicInteger consumed = new AtomicInteger(0);
        DuplicateFinder<String> duplicateFinder = new DiskBackedDuplicateFinder<>();

        try (Stream<String> duplicates = duplicateFinder.findDuplicates(
                Stream.of("a", "a", "b", "b").peek(x -> consumed.incrementAndGet()))) {

            List<String> result = duplicates.limit(1).toList();

            assertEquals(List.of("a"), result);
            assertEquals(2, consumed.get());
        }
    }

    @Test
    void streamOfNullElementsShouldThrowNullPointerException() {
        DuplicateFinder<String> duplicateFinder = new DiskBackedDuplicateFinder<>();

        NullPointerException ex = assertThrows(NullPointerException.class,
                () -> duplicateFinder.findDuplicates(Stream.of("a", null, "a")).toList());
        assertEquals("Elements of the source stream should not be null", ex.getMessage());
    }

    @Test
    void lazyFinderShouldNotConsumeInputUntilResultIsRequested() {
        AtomicInteger consumed = new AtomicInteger(0);
        DuplicateFinder<Integer> duplicateFinder = new DiskBackedDuplicateFinder<>();

        try (Stream<Integer> duplicates = duplicateFinder.findDuplicates(
                Stream.iterate(0, i -> i + 1).peek(value -> consumed.incrementAndGet()))) {
            assertEquals(0, consumed.get());
            duplicates.iterator();
            assertEquals(0, consumed.get());
        }
    }

    @Test
    void lazyFinderShouldProduceFirstDuplicateForProductiveInfiniteInput() {
        DuplicateFinder<String> duplicateFinder = new DiskBackedDuplicateFinder<>();

        assertTimeout(LIVENESS_TIMEOUT, () -> {
            try (Stream<String> duplicates = duplicateFinder.findDuplicates(Stream.iterate("a", value -> value))) {
                assertEquals("a", duplicates.findFirst().orElseThrow());
            }
        });
    }

    private static Set<Path> listTempDirs() throws IOException {
        Path tempRoot = Path.of(System.getProperty("java.io.tmpdir"));
        try (Stream<Path> paths = Files.list(tempRoot)) {
            return paths
                    .filter(Files::isDirectory)
                    .filter(path -> path.getFileName().toString().startsWith(TEMP_PREFIX))
                    .collect(Collectors.toSet());
        }
    }

    private static Set<Path> difference(Set<Path> left, Set<Path> right) {
        return left.stream()
                .filter(path -> !right.contains(path))
                .collect(Collectors.toSet());
    }
}