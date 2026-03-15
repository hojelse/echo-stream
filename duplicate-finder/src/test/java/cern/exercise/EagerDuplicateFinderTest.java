package cern.exercise;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import cern.exercise.api.DuplicateFinder;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EagerDuplicateFinderTest {

    static Stream<Arguments> testCases() {
        return Stream.of(
                Arguments.argumentSet("mixed duplicates preserve first-occurrence order",
                        List.of("b", "a", "c", "c", "e", "a", "c", "d", "c", "d"),
                        List.of("a", "c", "d")),
                Arguments.argumentSet("no duplicates returns empty",
                        List.of("x", "y", "z"),
                        List.of()),
                Arguments.argumentSet("single pair returns one duplicate",
                        List.of("a", "a"),
                        List.of("a")),
                Arguments.argumentSet("multiple pairs return all in order",
                        List.of("a", "b", "a", "b", "c", "c"),
                        List.of("a", "b", "c")),
                Arguments.argumentSet("many occurances returns unique elements",
                        List.of("a", "a", "a", "b", "c", "c", "a", "d", "a"),
                        List.of("a", "c")),
                Arguments.argumentSet("empty input returns empty",
                        List.of(),
                        List.of()));
    }

    @ParameterizedTest
    @MethodSource("testCases")
    void findDuplicatesShouldReturnDuplicatesInFirstAppearanceOrder(
            List<String> input,
            List<String> expected) {

        DuplicateFinder<String> duplicateFinder = new EagerDuplicateFinder<>();

        List<String> duplicates = duplicateFinder
                .findDuplicates(input.stream())
                .toList();

        assertEquals(expected, duplicates);
    }

}