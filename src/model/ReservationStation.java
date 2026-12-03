package model;

/** FP add, FP mul or integer station. Owner: shared (Person 2 keeps it). */
public class ReservationStation {
    public String tag;               // A1, M1, I1, ...
    public StationType type;
    public boolean busy;
    public OpType op;
    public double vj, vk;
    public String qj, qk;            // null = operand ready
    public int vjCycle, vkCycle;     // cycle each operand arrived
    public int a;                    // immediate
    public int remaining;
    public boolean started, done;
    public boolean blocked;          // waiting behind an unresolved branch
    public double result;
    public TimingRow row;
    public int freeFrom;             // first cycle it can take a new instruction

    public ReservationStation copy() {
        throw new UnsupportedOperationException("TODO Person 2");
    }
}
