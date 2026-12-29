package pt.psoft.g1.psoftg1.lendingmanagement.services;

public interface LendingSuspensionService {

    void suspend(String sagaId, LendingSuspensionCommand command);

    void resume(String sagaId, LendingSuspensionCommand command);
}
