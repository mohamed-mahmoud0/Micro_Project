
## Memory

Memory is an array of bytes (64 KB by default); every address is one byte. doubles take 8 bytes. Bytes 0-79 start with the 10 doubles (4, 2, 3, 6, 5, 10, 7, 8, 9, 9).

## Cache

One data cache, fully associative, starts empty. no. of slots = cache size / block size (default 256 / 16 = 16 slots).

- The address is split into bits: [ tag | offset ]. The lowest bits are the offset (4 bits for 16-byte blocks) and the rest is the tag (the block number).
- If cache is full, we remove the LRU.
- If an access crosses two blocks , it's a hit only if both are there; otherwise it's a miss.

## Write policy

- Write hit: **write-through**. every change shows in the main memory, which is simpler and easier to trace since this is a small scale project.
- Write miss: **write-allocate**. minimizes number of misses later on.

## Loads and stores

A load or store issues only if a buffer is free, its base register is ready and there is no address clash, otherwise it doesnt issue, like the lecture

 for lw/st execution we have it taking: lw/st latency + hit latency + miss penalty on a miss, but we will set the lw/st latency to 0 so it works like the lecs and pa, i wasnt sure whether they should have a hit latency plus their own latency so i made it that way. Two loads/stores can execute at the same time. A load writes on the CDB; a store writes memory the cycle after it finishes.

