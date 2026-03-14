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
