package input;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import model.Config;

/**
 * Reads starting values into the Config. Owner: Person 1.
 * One value per line:
 *   F4 = 2.5      a floating-point register
 *   R2 = 32       an integer register (whole numbers only, R0 can't be set)
 *   M[0] = 1.5    a double in memory at byte address 0 (address must be a multiple of 8)
 * Empty lines and comments (';' anywhere, or a line starting with '#') are skipped.
 */
public class StartingValuesLoader {

    /** Reads the values from a file. */
    public void load(Path file, Config config) throws IOException, ParseException {
        List<String> lines = Files.readAllLines(file);
        loadLines(lines, config);
    }

    /** Reads the values from a list of lines (the GUI can use this for text the user typed). */
    public void loadLines(List<String> lines, Config config) throws ParseException {
        for (int i = 0; i < lines.size(); i++) {
            int lineNo = i + 1;
            String line = removeComment(lines.get(i)).trim();
            if (line.isEmpty()) continue;

            // Split at '=': left side = where the value goes, right side = the value
            int equals = line.indexOf('=');
            if (equals == -1) {
                throw new ParseException(lineNo, "expected something like F4 = 2.5, found '" + line + "'");
            }
            String name = line.substring(0, equals).trim().toUpperCase();
            String valueText = line.substring(equals + 1).trim();
            double value = readValue(valueText, lineNo);

            if (name.startsWith("M[")) {
                // Memory: M[address] = value
                int address = readAddress(name, lineNo, config);
                config.startMemory.put(address, value);
            } else {
                // Register: F4 = 2.5 or R2 = 32
                checkRegisterName(name, lineNo);
                if (name.charAt(0) == 'R') {
                    if (name.equals("R0")) {
                        throw new ParseException(lineNo, "R0 is always 0 and cannot be set");
                    }
                    if (value != Math.floor(value)) {
                        throw new ParseException(lineNo, name + " is an integer register, so its value must be a whole number");
                    }
                }
                config.startRegisters.put(name, value);
            }
        }
    }

    /** Reads a number like 2.5, 32 or -1. */
    private double readValue(String text, int lineNo) throws ParseException {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            throw new ParseException(lineNo, "'" + text + "' is not a number");
        }
    }

    /** "M[16]" -> 16. Checks the address is a multiple of 8 and inside memory. */
    private int readAddress(String name, int lineNo, Config config) throws ParseException {
        if (!name.endsWith("]")) {
            throw new ParseException(lineNo, "expected a memory address like M[16], found '" + name + "'");
        }
        String inside = name.substring(2, name.length() - 1).trim();   // the text between [ and ]
        int address;
        try {
            address = Integer.parseInt(inside);
        } catch (NumberFormatException e) {
            throw new ParseException(lineNo, "'" + inside + "' is not a valid address");
        }
        if (address < 0) {
            throw new ParseException(lineNo, "address " + address + " cannot be negative");
        }
        if (address % 8 != 0) {
            throw new ParseException(lineNo, "address " + address + " must be a multiple of 8 (a double is 8 bytes)");
        }
        if (address + 8 > config.memorySize) {
            throw new ParseException(lineNo, "address " + address + " is outside the memory (size " + config.memorySize + " bytes)");
        }
        return address;
    }

    /** Checks a register name: starts with F or R, number 0 to 31. */
    private void checkRegisterName(String name, int lineNo) throws ParseException {
        if (name.length() < 2 || (name.charAt(0) != 'R' && name.charAt(0) != 'F')) {
            throw new ParseException(lineNo, "'" + name + "' is not a register or a memory address");
        }
        int number;
        try {
            number = Integer.parseInt(name.substring(1));
        } catch (NumberFormatException e) {
            throw new ParseException(lineNo, "'" + name + "' is not a register");
        }
        if (number < 0 || number > 31) {
            throw new ParseException(lineNo, "register " + name + " does not exist (only 0 to 31)");
        }
    }

    /** Same comment rule as the parser: ';' anywhere, or a line starting with '#'. */
    private String removeComment(String line) {
        if (line.trim().startsWith("#")) {
            return "";
        }
        int pos = line.indexOf(';');
        if (pos != -1) {
            return line.substring(0, pos);
        }
        return line;
    }
}