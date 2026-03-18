package cern.exercise;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import cern.exercise.core.EagerDuplicateFinder;
import cern.exercise.core.api.DuplicateFinder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EagerDuplicateFinderTest {

    @ParameterizedTest
    @MethodSource("cern.exercise.DuplicateFinderTestCases#testCases")
    void findDuplicatesShouldReturnDuplicatesInFirstAppearanceOrder(
            List<String> input,
            List<String> expected) {

        DuplicateFinder<String> duplicateFinder = new EagerDuplicateFinder<>();

        List<String> duplicates = duplicateFinder
                .findDuplicates(input.stream())
                .toList();

        assertEquals(expected, duplicates);
    }

    @Test
    void nullStreamShouldThrowNullPointerException() {
        DuplicateFinder<String> duplicateFinder = new EagerDuplicateFinder<>();

        NullPointerException ex = assertThrows(NullPointerException.class,
                () -> duplicateFinder.findDuplicates(null));
        assertEquals("stream must not be null", ex.getMessage());
    }

    @Test
    void streamOfNullElementsShouldThrowNullPointerException() {
        DuplicateFinder<String> duplicateFinder = new EagerDuplicateFinder<>();

        NullPointerException ex = assertThrows(NullPointerException.class,
                () -> duplicateFinder.findDuplicates(Stream.of("a", "b", null, null, "a")).toList());
        assertEquals("Elements of the source stream should not be null", ex.getMessage());
    }

    @Test
    void eagerFinderShouldEagerlyConsumeEntireInputOnCall() {
        AtomicInteger consumed = new AtomicInteger(0);
        DuplicateFinder<String> duplicateFinder = new EagerDuplicateFinder<>();

        Stream<String> result = duplicateFinder.findDuplicates(
                Stream.of("a", "a", "b").peek(x -> consumed.incrementAndGet())
        );

        assertEquals(3, consumed.get());
        result.close();
    }
    
}