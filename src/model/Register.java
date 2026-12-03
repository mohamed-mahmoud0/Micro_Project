package model;

/** One register: a value and the tag of its next producer. Owner: shared (Person 2 keeps it). */
public class Register {
    public String name;
    public double value;
    public String qi;                // null = value ready

    public Register copy() {
        throw new UnsupportedOperationException("TODO Person 2");
    }
}
