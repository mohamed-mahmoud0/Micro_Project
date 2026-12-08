package branch;

import java.util.HashSet;
import java.util.Set;
import model.Instruction;
import model.OpType;
import model.Register;
import model.RegisterFile;
import model.ReservationStation;
import java.util.ArrayList;
import java.util.List;

    public class BranchUnit {
    private final BranchPredictor predictor = new BranchPredictor();

    private boolean unresolved = false;

    private Instruction currentBranch = null;
    private ReservationStation branchStation = null;

    private boolean predictedTaken = false;

    private RegisterFile savedRegisters = null;

    private final List<String> events = new ArrayList<>();
    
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
        // TODO Integration (Person 2):
    // Verify that save() creates a deep copy of both register files,
    // including every register's value and Qi tag.
    // The saved registers must not share Register objects with the live file.
        savedRegisters = registers.save();
        savedRegisters = registers.save();
        unresolved = true;
        
        if (predictedTaken) {
        return branch.targetIndex;
        } else {
        return branch.index + 1;
        }
    }

    public boolean issueIsBlocked() {
        // TODO Integration (Persons 2 and 3):
        // Block only instructions issued AFTER the unresolved branch.
        // Never block the branch itself or older instructions.
        // Blocked instructions must not execute or access the cache.
         return unresolved;
    }

    public void onCdb(String tag, double value) {
        if (!unresolved) {
          return;
        }
        // TODO Integration (Person 2):
        // Call onCdb() for every successful CDB broadcast,
        // even if no live register has a matching Qi.
        // All registers in the saved checkpoint must be initialized.
        for (int i = 0; i < savedRegisters.integer.length; i++) {
        Register register = savedRegisters.integer[i];

        if (tag.equals(register.qi)) {
            register.value = value;
            register.qi = null;
        }
    }
    // TODO Integration (Person 2):
    // Call onCdb() for every successful CDB broadcast,
    // even if no live register has a matching Qi.
    // All registers in the saved checkpoint must be initialized.
    for (int i = 0; i < savedRegisters.fp.length; i++) {
    Register register = savedRegisters.fp[i];

        if (tag.equals(register.qi)) {
            register.value = value;
            register.qi = null;
        }
     }
    }
    
    public Set<String> neededTags() {
        // TODO Integration (Person 2):
        // Use these tags when selecting the CDB winner.
        // branchStation must reference the live station,
        // so its Qj and Qk reflect the latest CDB updates.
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
            // TODO Integration (Person 2):
            // Verify that restore() restores both register values and Qi tags.
            // BranchUnit handles register restoration.
            // The core must not restore the registers a second time.
            // The core must flush all blocked stations and buffers.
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
        
        // TODO Integration (Persons 2 and 3):
        // If nextIndex == -1, unblock the predicted-path instructions.
        // Otherwise, flush blocked stations and buffers,
        // mark their timing rows as flushed and redirect the PC.
        // Unblocked execution and corrected-path issue start next cycle.


        return nextIndex;
    }

    public int[] table() {
         return predictor.table();
    }
}
