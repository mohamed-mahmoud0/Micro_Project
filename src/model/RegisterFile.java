package model;

/** The two register files: F0-F31 and R0-R31. R0 is always 0 and never gets a Qi.
 *  Owner: shared (Person 2 keeps it). */
public class RegisterFile {
    public final Register[] fp = new Register[32];
    public final Register[] integer = new Register[32];

    /** Get a register by name, for example "F4" or "R1". */
    public Register get(String name) {
        throw new UnsupportedOperationException("TODO Person 2");
    }

    /** Copy of every Qi tag AND value. */
    public RegisterFile save() {
        throw new UnsupportedOperationException("TODO Person 2");
    }

    /** Put back every saved Qi tag AND value. */
    public void restore(RegisterFile saved) {
        throw new UnsupportedOperationException("TODO Person 2");
    }
}
