package pt.psoft.g1.psoftg1.bookmanagement.services;

public interface CopyLossService {

    void markLost(String sagaId, CopyLossCommand command);

    void restoreLost(String sagaId, CopyLossCommand command);
}
