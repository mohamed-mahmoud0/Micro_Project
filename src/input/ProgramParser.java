package input;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import model.Instruction;
import model.OpType;

/**
 * Turns a .txt file of MIPS code into a list of Instructions. Owner: Person 1.
 *
 * It works in two passes:
 *   Pass 1: remove comments and empty lines, find every label and remember its position.
 *   Pass 2: turn each remaining line into an Instruction, checking it for mistakes.
 * Two passes are needed because a branch can jump forward to a label defined later in the file.
 */
public class ProgramParser {

    public List<Instruction> parse(Path file) throws IOException, ParseException {
        List<String> lines = Files.readAllLines(file);

        // ---------- Pass 1: clean the lines and find the labels ----------
        List<String> texts = new ArrayList<>();          // each instruction's text
        List<Integer> lineNumbers = new ArrayList<>();   // the file line it came from
        Map<String, Integer> labels = new HashMap<>();   // label name -> instruction position

        for (int i = 0; i < lines.size(); i++) {
            int lineNo = i + 1;                          // lists start at 0, lines at 1
            String line = removeComment(lines.get(i)).trim();
            if (line.isEmpty()) continue;                // blank or comment-only line

            int colon = line.indexOf(':');
            if (colon != -1) {
                String label = line.substring(0, colon).trim().toUpperCase();

                if (label.isEmpty() || label.contains(" ")) {
                    throw new ParseException(lineNo, "invalid label name '" + label + "'");
                }
                if (labels.containsKey(label)) {
                    throw new ParseException(lineNo, "label " + label + " is defined twice");
                }

                labels.put(label, texts.size());         // texts.size() = position of the NEXT instruction
                line = line.substring(colon + 1).trim(); // keep what's after the ':'
                if (line.isEmpty()) continue;            // the label was alone on its line
            }

            texts.add(line);
            lineNumbers.add(lineNo);
        }

        if (texts.isEmpty()) {
            throw new ParseException(1, "the file contains no instructions");
        }

        // ---------- Pass 2: turn each saved line into an Instruction ----------
        List<Instruction> program = new ArrayList<>();
        for (int k = 0; k < texts.size(); k++) {
            program.add(parseLine(k, texts.get(k), lineNumbers.get(k), labels));
        }
        return program;
    }

    /** Turns one line, e.g. "ADD.D F2, F0, F4", into an Instruction. */
    private Instruction parseLine(int index, String text, int lineNo, Map<String, Integer> labels)
            throws ParseException {

        // 1. Split into the op name and the rest
        String clean = text.replace('\t', ' ');   // treat tabs like spaces
        String opName;
        String rest;
        int space = clean.indexOf(' ');
        if (space == -1) {          // no space: only an op name, no operands
            opName = clean;
            rest = "";
        } else {
            opName = clean.substring(0, space);
            rest = clean.substring(space + 1);
        }
        opName = opName.toUpperCase();
        OpType op = findOp(opName, lineNo);

        // 2. Split the operands at the commas: "F2, F0, F4" -> ["F2", "F0", "F4"]
        String[] parts;
        if (rest.trim().isEmpty()) {
            parts = new String[0];
        } else {
            parts = rest.split(",");
        }
        for (int p = 0; p < parts.length; p++) {
            parts[p] = parts[p].trim().toUpperCase();
        }

        // 3. Check the operands depending on the kind of instruction.
        //    Constructor order: index, op, dest, src1, src2, imm, targetLabel, targetIndex, text
        switch (op) {

            // FP math: ADD.D F2, F0, F4  -> three F registers
            case ADD_D, SUB_D, MUL_D, DIV_D, ADD_S, SUB_S, MUL_S, DIV_S -> {
                needCount(parts, 3, opName, lineNo);
                String dest = checkReg(parts[0], 'F', lineNo);
                String src1 = checkReg(parts[1], 'F', lineNo);
                String src2 = checkReg(parts[2], 'F', lineNo);
                return new Instruction(index, op, dest, src1, src2, 0, null, -1, text);
            }

            // Integer math: ADDI R1, R0, #8  -> two R registers and a number
            case ADDI, SUBI -> {
                needCount(parts, 3, opName, lineNo);
                String dest = checkReg(parts[0], 'R', lineNo);
                String src1 = checkReg(parts[1], 'R', lineNo);
                int imm = readNumber(parts[2], lineNo);
                return new Instruction(index, op, dest, src1, null, imm, null, -1, text);
            }

            // Loads: L.D F0, 8(R1)  -> destination, then offset(base)
            // L.D and L.S load into an F register; LW and LD load into an R register.
            case LW, LD, L_S, L_D -> {
                needCount(parts, 2, opName, lineNo);
                char kind;
                if (op == OpType.LW || op == OpType.LD) {
                    kind = 'R';
                } else {
                    kind = 'F';
                }
                String dest = checkReg(parts[0], kind, lineNo);
                String[] offsetAndBase = splitOffsetBase(parts[1], lineNo);
                int offset = readNumber(offsetAndBase[0], lineNo);
                String base = checkReg(offsetAndBase[1], 'R', lineNo);
                return new Instruction(index, op, dest, base, null, offset, null, -1, text);
            }

            // Stores: S.D F2, 8(R1)  -> value to store, then offset(base). No destination.
            // S.D and S.S store an F register; SW and SD store an R register.
            case SW, SD, S_S, S_D -> {
                needCount(parts, 2, opName, lineNo);
                char kind;
                if (op == OpType.SW || op == OpType.SD) {
                    kind = 'R';
                } else {
                    kind = 'F';
                }
                String value = checkReg(parts[0], kind, lineNo);
                String[] offsetAndBase = splitOffsetBase(parts[1], lineNo);
                int offset = readNumber(offsetAndBase[0], lineNo);
                String base = checkReg(offsetAndBase[1], 'R', lineNo);
                return new Instruction(index, op, null, base, value, offset, null, -1, text);
            }

            // Branches: BNE R1, R2, LOOP  -> two R registers and a label that must exist
            case BEQ, BNE -> {
                needCount(parts, 3, opName, lineNo);
                String src1 = checkReg(parts[0], 'R', lineNo);
                String src2 = checkReg(parts[1], 'R', lineNo);
                String label = parts[2];
                Integer target = labels.get(label);      // null if the label was never defined
                if (target == null) {
                    throw new ParseException(lineNo, "label " + label + " not found");
                }
                return new Instruction(index, op, null, src1, src2, 0, label, target, text);
            }
        }
        throw new ParseException(lineNo, opName + " is not supported");
    }

    // ===================== Helpers =====================

    /** "ADD.D" -> OpType.ADD_D. Unknown name -> error. */
    private OpType findOp(String opName, int lineNo) throws ParseException {
        try {
            return OpType.valueOf(opName.replace('.', '_'));
        } catch (IllegalArgumentException e) {
            throw new ParseException(lineNo, "unknown instruction '" + opName + "'");
        }
    }

    /** Checks a register: right letter (F or R) and number 0 to 31. */
    private String checkReg(String reg, char kind, int lineNo) throws ParseException {
        if (reg.length() < 2 || (reg.charAt(0) != 'R' && reg.charAt(0) != 'F')) {
            throw new ParseException(lineNo, "'" + reg + "' is not a register");
        }
        if (reg.charAt(0) != kind) {
            throw new ParseException(lineNo, "expected an " + kind + " register but found " + reg);
        }
        int number;
        try {
            number = Integer.parseInt(reg.substring(1));
        } catch (NumberFormatException e) {
            throw new ParseException(lineNo, "'" + reg + "' is not a register");
        }
        if (number < 0 || number > 31) {
            throw new ParseException(lineNo, "register " + reg + " does not exist (only 0 to 31)");
        }
        return reg;
    }

    /** Reads a number like "8", "#8" or "-8". */
    private int readNumber(String s, int lineNo) throws ParseException {
        s = s.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        }
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            throw new ParseException(lineNo, "'" + s + "' is not a number");
        }
    }

    /** Checks the number of operands. */
    private void needCount(String[] parts, int count, String opName, int lineNo) throws ParseException {
        if (parts.length != count) {
            throw new ParseException(lineNo, opName + " needs " + count + " operands, found " + parts.length);
        }
    }

    /** "8(R1)" -> {"8", "R1"}. Anything without ( and ) in the right order -> error. */
    private String[] splitOffsetBase(String part, int lineNo) throws ParseException {
        int open = part.indexOf('(');
        int close = part.indexOf(')');
        if (open == -1 || close < open) {
            throw new ParseException(lineNo, "expected offset(base) like 8(R1), found '" + part + "'");
        }
        String offset = part.substring(0, open).trim();
        String base = part.substring(open + 1, close).trim();
        if (offset.isEmpty()) {
            offset = "0";                                // "(R1)" means "0(R1)"
        }
        return new String[]{offset, base};
    }

    /** Removes comments: ';' anywhere on the line, or a line starting with '#'. */
    private String removeComment(String line) {
        if (line.trim().startsWith("#")) {
            return "";                                   // the whole line is a comment
        }
        int pos = line.indexOf(';');
        if (pos != -1) {
            return line.substring(0, pos);               // keep only what's before ';'
        }
        return line;
    }
}