package dev.cadera.cdrknockout.gameplay;

/** Shared by the live inventory adapter and deterministic fault-injection tests. */
final class LootTransaction {
    enum Phase { PREPARE, DEBIT, CREDIT, SAVE_SOURCE, SAVE_DESTINATION, COMPLETE }
    interface Steps {
        void prepare() throws Exception;
        void debit() throws Exception;
        void credit() throws Exception;
        void rollbackCredit() throws Exception;
        void rollbackDebit() throws Exception;
        void saveSource() throws Exception;
        void saveDestination() throws Exception;
        void complete() throws Exception;
    }
    record Result(Phase phase, Exception failure) {
        boolean success() { return failure == null; }
    }
    private LootTransaction() {}
    static Result run(Steps steps) {
        Phase phase = Phase.PREPARE;
        try {
            steps.prepare();
            phase = Phase.DEBIT;
            steps.debit();
            phase = Phase.CREDIT;
            steps.credit();
            phase = Phase.SAVE_SOURCE;
            steps.saveSource();
            phase = Phase.SAVE_DESTINATION;
            steps.saveDestination();
            phase = Phase.COMPLETE;
            steps.complete();
            return new Result(phase, null);
        } catch (Exception failure) {
            // Before persistence begins, attempt reverse-order rollback. Never
            // restore the source if destination restoration could not be verified.
            if (phase == Phase.DEBIT || phase == Phase.CREDIT) {
                try {
                    steps.rollbackCredit();
                    steps.rollbackDebit();
                } catch (Exception rollback) {
                    if (rollback != failure) failure.addSuppressed(rollback);
                }
            }
            // Once a save was attempted, disk state is uncertain. Leave the
            // intent journal untouched and require operator reconciliation.
            return new Result(phase, failure);
        }
    }
}
