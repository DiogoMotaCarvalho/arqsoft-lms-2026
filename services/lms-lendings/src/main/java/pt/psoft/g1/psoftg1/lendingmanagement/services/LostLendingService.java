package pt.psoft.g1.psoftg1.lendingmanagement.services;

public interface LostLendingService {

    void closeAsLost(String sagaId, LostLendingCommand command);

    void reopen(String sagaId, LostLendingCommand command);
}
