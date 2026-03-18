package cern.exercise.storage.api;

public interface OrderedBuffer<T> extends AutoCloseable {
    void offer(T item);
    T poll();
    boolean isEmpty();

    @Override
    void close();
}
