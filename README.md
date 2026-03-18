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

The core issue is that the stream output should be in first-occurance order. You could use a `ConcurrentHashMap<T, State>` to detect the duplicates in parallel, but I don't see a way around needing a single thread doing a linear pass over the input, to get the first-occurance order.

#### Testing

A small suite of unit tests covers correctness, including output ordering and duplicate uniqueness.


## Second stage

Since the stream might be infinite, we run into a weird issue: If the input stream ever outputs a element and then never a duplicate of that element, then we cannot ever decide whether to output this element or not - forcing us to wait forever, never to produce an element again.

Therefore I decided to make a lazy implementation.

### Assumptions and contract

1. Input stream can be finite or infinite.
2. Input elements are non-null and serializable.
3. Equality and hashing contracts of input elements are stable (`equals`/`hashCode`).
4. The finder processes input sequentially (parallel streams are converted to sequential).

Stage one contraints:

1. Return each duplicated element exactly once.
2. Preserve first-occurrence order in the output.

New contraints:

1. The implementation is lazy: it only consumes as much of the source stream as needed by downstream consumption.
2. The implementation is productive on infinite streams only when the stream is productive for duplicates (for example, `a, a, a, ...`).
3. If the oldest pending candidate never appears again, progress may stall indefinitely. This is an unavoidable consequence of duplicate detection with ordered output on unbounded streams.

### Resource and complexity

1. The implementations added does not keep an in-memory set of all distinct elements.
2. Working memory stays small relative to total stream cardinality (aside from per-item serialization buffers).
3. Disk usage can grow without bound for unbounded inputs.

### Lifecycle requirement

Temporary storage is cleaned up on stream close. Consumers should always close the returned stream, for example with try-with-resources:

```java
DuplicateFinder<String> finder = new DiskBackedDuplicateFinder<>();
try (Stream<String> duplicates = finder.findDuplicates(inputStream)) {
   duplicates.forEach(System.out::println);
}
```

### Tests

The second-stage behavior is validated by tests that cover:

1. Correctness and ordering
2. Laziness
3. Minimal consumption for first result
4. Productive infinite-stream liveness
5. Temporary-resource cleanup
6. Pluggable storage implementations

### Reflections

My algorithm depends on two data-structures, a FIFO Queue and a Map. You can think of the FIFO queue as a sliding window, holding a sequence of all unprocessed elements, the last (oldest) element being the current candidate (for being a duplicate), and the first (element) being the most recently consumed element from the input.

The implementation seperates algorithmic concerns from storage implementations by accepting providers to classes very similar to Map and Queue, but more specialized. In particular they only implement the exact contract needs of `DuplicateFinderImpl` and furthermore coupled to SeenState and AutoClosable, making them not reusable elsewhere. This was to save time and effort.

I followed a strategy of incremental improvement, by initially implementing the `SingleFile*` storage classes. That very directly translates the familiar Map and Queue data-structures to disk, as the analogous concepts of elements in a collection, was represented by a file in a subdirectory. The implementation is simple to implement, is quite readable and uses not very much memory, it does suffer heavily in performance due to frequent IO operations. I did also make some attempt at corruption mitigations like preventing partial writes.

The `SingleFile*` implementations attempts to avoid many IO open/close operations by keeping a single file on disk for each instance of a collection, with pointers (offsets) in memory to locate bounds of the OrderedBuffer. This implemention also did not reach any performance goals, suffering primarily from the `get` method of `SingleFileSeenStateStore` that in the worst case seeks linearly through the store file.

Neither many small files nor one large file is a good design for a storage class. What you ideally would want is disk-backed Queue and KV-Store implementations that where IO operations are kept to a minimum and any read/write should perfectly fit in the os page size (normally 4kb). 
- I think an append-only log for the Queue suitable or even ideal, and given that disk is assumed infinite, you would not even have chunk and clean up unused data.
- For the disk embedded KV-Store a balanced search tree, like a B+ tree, with nodes the size of pages, would be ideal. A B+ tree can be configured to be shallower or deeper depending on the balance between the cost of file reads and rebalancing operations.

These two structures I've just described sounds like data-structures essential to Kafka and Postgres, or any other message broker and dbms. So if I was not constrained to writing library-less java and tasked with creating performant, fault-tolarant and production-ready software I would look into such libraries instead.
