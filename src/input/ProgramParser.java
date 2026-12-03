package input;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import model.Instruction;

/** Turns a .txt file into a list of instructions. Owner: Person 1.
 *
 *  TODO
 *  - skip blank lines and comments
 *  - labels on their own line or before an instruction
 *  - every instruction format in the plan
 *  - errors: unknown op, wrong register kind, register above 31, undefined or duplicate label
 */
public class ProgramParser {
    public List<Instruction> parse(Path file) throws IOException, ParseException {
        throw new UnsupportedOperationException("TODO Person 1");
    }
}
