package cern.exercise.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import cern.exercise.core.SeenState;

class FileBackedSeenStateStoreHashFunctionTest {

    @Test
    void storeShouldSupportCustomHashFunction() {
        Function<byte[], String> customHash = payload -> Integer.toHexString(Arrays.hashCode(payload));

        try (FileBackedSeenStateStore<String> store = new FileBackedSeenStateStore<>(
                SeenState::name,
                SeenState::valueOf,
                customHash)) {

            store.put("alpha", SeenState.SEEN_ONCE);
            store.put("alpha", SeenState.DUPLICATE);
            store.put("beta", SeenState.SEEN_ONCE);

            assertEquals(SeenState.DUPLICATE, store.get("alpha"));
            assertEquals(SeenState.SEEN_ONCE, store.get("beta"));
        }
    }
}
