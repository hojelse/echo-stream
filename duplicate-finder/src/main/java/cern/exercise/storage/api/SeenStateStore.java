package cern.exercise.storage.api;

import java.io.Serializable;

import cern.exercise.core.SeenState;

public interface SeenStateStore<T extends Serializable> extends AutoCloseable {
    SeenState get(T item);
    void put(T item, SeenState state);

    @Override
    void close();

}
