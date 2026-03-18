package cern.exercise;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import cern.exercise.core.DiskBackedDuplicateFinder;
import cern.exercise.core.EagerDuplicateFinder;
import cern.exercise.core.api.DuplicateFinder;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

class DuplicateFinderPropertyTest {

    @Property
    void integerInputShouldEmitEachDuplicateExactlyOnce(@ForAll("integerValues") List<Integer> input) {
        assertDuplicatesAppearExactlyOnceForAllFinders(input);
    }

    @Property
    void stringInputShouldEmitEachDuplicateExactlyOnce(@ForAll("stringValues") List<String> input) {
        assertDuplicatesAppearExactlyOnceForAllFinders(input);
    }

    @Property
    void longInputShouldEmitEachDuplicateExactlyOnce(@ForAll("longValues") List<Long> input) {
        assertDuplicatesAppearExactlyOnceForAllFinders(input);
    }

    @Provide
    Arbitrary<List<Integer>> integerValues() {
        return Arbitraries.integers().between(-50, 50).list().ofMaxSize(250);
    }

    @Provide
    Arbitrary<List<String>> stringValues() {
        return Arbitraries.strings().alpha().ofMinLength(0).ofMaxLength(8).list().ofMaxSize(250);
    }

    @Provide
    Arbitrary<List<Long>> longValues() {
        return Arbitraries.longs().between(-500L, 500L).list().ofMaxSize(250);
    }

    @Provide
    Arbitrary<List<TestValue>> customSerializableValues() {
        Arbitrary<TestValue> value = Combinators.combine(
                Arbitraries.strings().alpha().ofMinLength(0).ofMaxLength(5),
                Arbitraries.integers().between(-5, 5))
                .as(TestValue::new);

        return value.list().ofMaxSize(250);
    }

    @Property
    void customSerializableInputShouldEmitEachDuplicateExactlyOnce(
            @ForAll("customSerializableValues") List<TestValue> input) {
        assertDuplicatesAppearExactlyOnceForAllFinders(input);
    }

    private static <T extends Serializable> void assertDuplicatesAppearExactlyOnceForAllFinders(List<T> input) {
        assertDuplicatesAppearExactlyOnce(new EagerDuplicateFinder<>(), input);
        assertDuplicatesAppearExactlyOnce(new DiskBackedDuplicateFinder<>(), input);
    }

    private static <T extends Serializable> void assertDuplicatesAppearExactlyOnce(DuplicateFinder<T> finder, List<T> input) {
        List<T> result;
        try (Stream<T> duplicates = finder.findDuplicates(input.stream())) {
            result = duplicates.toList();
        }

        Map<T, Long> frequencies = new LinkedHashMap<>();
        for (T value : input) {
            frequencies.merge(value, 1L, Long::sum);
        }

        List<T> expectedDuplicatesInOrder = frequencies.entrySet().stream()
                .filter(entry -> entry.getValue() >= 2L)
                .map(Map.Entry::getKey)
                .toList();

        assertEquals(result.size(), new LinkedHashSet<>(result).size(),
                "Result must contain each duplicate at most once");
        assertEquals(expectedDuplicatesInOrder, result,
                "Result must contain all duplicates in first-occurrence order");
    }

    private static final class TestValue implements Serializable {
        private static final long serialVersionUID = 1L;

        private final String label;
        private final int code;

        private TestValue(String label, int code) {
            this.label = label;
            this.code = code;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof TestValue that)) {
                return false;
            }
            return code == that.code && Objects.equals(label, that.label);
        }

        @Override
        public int hashCode() {
            return Objects.hash(label, code);
        }
    }
}
