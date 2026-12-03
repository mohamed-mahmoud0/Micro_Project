package input;

/** A mistake in the code file. The message names the line and the reason. Owner: Person 1. */
public class ParseException extends Exception {
    public ParseException(int line, String reason) {
        super("Line " + line + ": " + reason);
    }
}
