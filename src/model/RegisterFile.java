package model;

/** The two register files: F0-F31 and R0-R31. R0 is always 0 and never gets a Qi.
 *  Owner: shared (Person 2 keeps it). */
public class RegisterFile {
    public final Register[] fp = new Register[32];
    public final Register[] integer = new Register[32];

    /** Creates F0-F31 and R0-R31, all 0 and ready. */
    public RegisterFile() {
        for (int i = 0; i < 32; i++) {
            fp[i] = new Register();
            fp[i].name = "F" + i;
            integer[i] = new Register();
            integer[i].name = "R" + i;
        }
    }

    /** Get a register by name, for example "F4" or "R1". */
    public Register get(String name) {
        int number = Integer.parseInt(name.substring(1));
        return switch (name.charAt(0)) {
            case 'F' -> fp[number];
            case 'R' -> integer[number];
            default -> throw new IllegalArgumentException("Unknown register: " + name);
        };
    }

    /** Copy of every Qi tag AND value. */
    public RegisterFile save() {
        RegisterFile copy = new RegisterFile();
        for (int i = 0; i < 32; i++) {
            copy.fp[i] = fp[i].copy();
            copy.integer[i] = integer[i].copy();
        }
        return copy;
    }

    /** Put back every saved Qi tag AND value. */
    public void restore(RegisterFile saved) {
        for (int i = 0; i < 32; i++) {
            fp[i].value = saved.fp[i].value;
            fp[i].qi = saved.fp[i].qi;
            integer[i].value = saved.integer[i].value;
            integer[i].qi = saved.integer[i].qi;
        }
    }
}
