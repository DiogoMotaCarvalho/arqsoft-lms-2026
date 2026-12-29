package pt.psoft.g1.psoftg1.readermanagement.services;

public interface ReaderBlockService {

    void block(String sagaId, ReaderBlockCommand command);
}
