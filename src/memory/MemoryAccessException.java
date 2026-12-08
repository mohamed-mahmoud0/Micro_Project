package memory;

/**
 * Thrown for an unaligned or out-of-range memory access. Owner: Person 3.
 * The simulation cannot continue sensibly after one, so the core / GUI should catch it
 * and show the message instead of crashing.
 */
public class MemoryAccessException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public MemoryAccessException(String message) {
        super(message);
    }
}
