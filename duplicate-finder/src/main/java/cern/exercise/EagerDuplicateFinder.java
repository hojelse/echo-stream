package cern.exercise;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

import cern.exercise.api.DuplicateFinder;

public class EagerDuplicateFinder<T extends Serializable> implements DuplicateFinder<T> {

    /**
     * Returns each duplicated value once, ordered by first appearance in the input.
     * 
     * Not suitable for infinite or parallel streams. Returns duplicated values by consuming the
     * entire input stream first and consumption of input stream is sequential.
     *
     * @param stream a source stream to search for duplicates
     * @return a sequential stream that emits each duplicated value once, ordered by
     *         first appearance in the input
     */
    @Override
    public Stream<T> findDuplicates(Stream<T> stream) {
        // null = not seen, false = seen once, true = duplicate
        Map<T, Boolean> state = new LinkedHashMap<>();

        stream.forEachOrdered(item -> state.merge(item, Boolean.FALSE, (a, b) -> Boolean.TRUE));

        return state.entrySet().stream()
                .filter(Map.Entry::getValue)
                .map(Map.Entry::getKey);
    }
}