package branch;

import java.util.HashSet;
import java.util.Set;
import model.Instruction;
import model.OpType;
import model.Register;
import model.RegisterFile;
import model.ReservationStation;

    public class BranchUnit {
    private final BranchPredictor predictor = new BranchPredictor();

    private boolean unresolved = false;

    private Instruction currentBranch = null;
    private ReservationStation branchStation = null;

    private boolean predictedTaken = false;

    private RegisterFile savedRegisters = null;
    
    public boolean hasUnresolved() {
        return unresolved;
    }

   
    public int onIssue(Instruction branch, ReservationStation station, RegisterFile registers) {
        if (unresolved) {
        throw new IllegalStateException("Another branch is already unresolved");
         }

        currentBranch = branch;
        branchStation = station;
        predictedTaken = predictor.predict(branch.address);
        savedRegisters = registers.save();
        unresolved = true;
        
        if (predictedTaken) {
        return branch.targetIndex;
        } else {
        return branch.index + 1;
        }
    }

    public boolean issueIsBlocked() {
         return unresolved;
    }

    public void onCdb(String tag, double value) {
        if (!unresolved) {
          return;
        }
     for (int i = 0; i < savedRegisters.integer.length; i++) {
        Register register = savedRegisters.integer[i];

        if (tag.equals(register.qi)) {
            register.value = value;
            register.qi = null;
        }
    }

    for (int i = 0; i < savedRegisters.fp.length; i++) {
    Register register = savedRegisters.fp[i];

        if (tag.equals(register.qi)) {
            register.value = value;
            register.qi = null;
        }
     }
    }
    
    public Set<String> neededTags() {
        Set<String> tags = new HashSet<>();
        if (!unresolved) {
          return tags;
         }
        
        if (branchStation.qj != null) {
            tags.add(branchStation.qj);
        }
        
        if (branchStation.qk != null) {
            tags.add(branchStation.qk);
        }

        return tags;


    }

    public int resolve(ReservationStation station, RegisterFile registers) {
        if (!unresolved) {
          throw new IllegalStateException("No unresolved branch");
        }

        if (station != branchStation) {
          throw new IllegalStateException("Incorrect branch station");
        }

        if (station.qj != null || station.qk != null) {
          throw new IllegalStateException("Branch operands are not ready");
        }

        boolean actualTaken;
        if (currentBranch.op == OpType.BEQ) {
            actualTaken = station.vj == station.vk;
        } else if (currentBranch.op == OpType.BNE) {
            actualTaken = station.vj != station.vk;
        } else {
            throw new IllegalStateException("Invalid branch operation");
        }

        predictor.update(currentBranch.address, actualTaken);
        int nextIndex = -1;
        if (predictedTaken != actualTaken) {
           registers.restore(savedRegisters);
           if (actualTaken) {
             nextIndex = currentBranch.targetIndex;
           } else {
             nextIndex = currentBranch.index + 1;
           }
        }

        unresolved = false;
        currentBranch = null;
        branchStation = null;
        predictedTaken = false;
        savedRegisters = null;

        return nextIndex;
    }

    public int[] table() {
         return predictor.table();
    }
}
