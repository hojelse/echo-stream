package cern.exercise.core;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import cern.exercise.core.api.DuplicateFinder;

public class EagerDuplicateFinder<T extends Serializable> implements DuplicateFinder<T> {

    /**
     * Returns each duplicated value once, ordered by first appearance in the input.
     * 
     * <ul>
     * <li>Requires that stream elements are non-null.</li>
     * <li>Requires that type {@code T} has stable {@code hashCode()} and
     * {@code equals()} implementations.</li>
     * <li>If a parallel stream is provided, it is handled sequentially.</li>
     * </ul>
     * 
     * @param stream a finite, non-null {@link Stream} of non-null elements
     * @throws NullPointerException if {@code stream} is null or a consumed element
     *                              from {@code stream} is null
     * @return a sequential {@link Stream} emitting each duplicated value once,
     *         in the order they first appear in the input
     */
    @Override
    public Stream<T> findDuplicates(Stream<T> stream) {
        Objects.requireNonNull(stream, "stream must not be null");

        Map<T, SeenState> state = new LinkedHashMap<>();

        stream.sequential()
                .forEachOrdered(item -> state.merge(
                        Objects.requireNonNull(item, "Elements of the source stream should not be null"),
                        SeenState.SEEN_ONCE,
                        (prevState, ignored) -> SeenState.DUPLICATE));

        return state.entrySet().stream()
                .filter(entry -> entry.getValue().equals(SeenState.DUPLICATE))
                .map(Map.Entry::getKey);
    }

}
