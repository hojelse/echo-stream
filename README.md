# CERN Coding Exercise

## First stage

### Assumptions:
1. Input stream fits in memory.
2. The size and structure of the data is unknown, so we cannot exploit this for performance, but should handle variations of this as well as possible.

### Functional requirements:
1. Use Java JDK 17 or newer
2. The library exposes the api `<T extends Serializable> Stream<T> findDuplicates(Stream<T> list)`
3. The output stream is correct
   - An element is in the output if and only if it appears more that once in the input.
   - All elements are pairwise distinct.
   - Element x comes before element y in the output if, in the input, the first occurrence of x precedes the first occurrence of y.
4. No use of third-party libraries for the main code.

### Non-functional requirements:
1. Be performant both in terms of memory for both small and large input sizes.
2. Be ready to be easily packaged, distributed and used.
3. Codebase should be ready to collaborate on.
4. Should be well tested for correctness.

### Result

#### Project and DX

The project targets JDK 17 (LTS) to balance modern language features with broad compatibility for library consumers.

The project is structured as a Gradle build with JUnit-based tests. This provides a solid setup for repeatable builds, automated testing, and future packaging/distribution.

The development environment is defined using Dev Containers for my own developer-convenience, but also improved local reproducibility and lowering the local environment setup time for new contributers.

Future work may include publish configuration (perhaps to an artifact repository) and CI/CD pipelines for some target deployment.

#### Core code

The implementation consumes the input stream sequentially and in full, stores unique duplicate-candidates in a linked hashmap, which preserves the insertion order, and transforms it back into a stream, to be consumed by the caller.

I initially had the hashmap count occurances with `LinkedHashMap<Integer>` but realised that the integer might overflow for inputs larger than 2^31. So instead I am using a boolean, inserting false for the first occurance of any element and flipping it to true if I see a second occurance.

The conciseness and readability of the method is good, but does not leverage the lazy nature of streams, but since the whole contents of the stream fits in memory I think the trade-off is good. The trade-off is memory consumption, the `occurenceCounts` will in the worst case end up storing `N/2` entries in memory, where `N` is the number of elements in the input stream.

It doesn't leverage parallelism either. I have thought long and hard about how to parallelize it but I think it is infeasible.

The core issue is that the stream output should be in first-occurance order. You could use a `ConcurrentHashMap<T, Boolean>` to detect the duplicates in parallel, but this does not return first-occurance order.

```java
public class ParallelDuplicateFinder<T extends Serializable> implements DuplicateFinder<T> {

    public Stream<T> findDuplicates(Stream<T> stream) {
        ConcurrentHashMap<T, Boolean> state = new ConcurrentHashMap<>();

        stream.parallel().forEach(item ->
            state.compute(item, (k, wasDuplicate) -> wasDuplicate == null ? Boolean.FALSE : Boolean.TRUE)
        );

        return state.entrySet().stream()
                .filter(e -> Boolean.TRUE.equals(e.getValue()))
                .map(e -> e.getKey());
    }
}
```

I don't see a way around needing a single thread doing a linear pass over the input, to get the first-occurance order.

#### Testing

A small suite of unit tests covers correctness, including output ordering and duplicate uniqueness.
