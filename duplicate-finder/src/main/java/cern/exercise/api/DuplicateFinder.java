package cern.exercise.api;

import java.io.Serializable;
import java.util.stream.Stream;

public interface DuplicateFinder<T extends Serializable> {

    /**
     * Returns a stream of elements that occur more than once in the input stream.
     * Each element appears only once in the result, preserving the order
     * of their first occurrence in the input stream.
     *
     * @param stream a source stream to search for duplicates
     * @return a sequential stream that emits each duplicated value once, ordered by
     *         first appearance in the input
     */
    Stream<T> findDuplicates(Stream<T> stream);
}
