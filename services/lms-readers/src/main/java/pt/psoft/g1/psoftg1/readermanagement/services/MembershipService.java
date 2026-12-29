package pt.psoft.g1.psoftg1.readermanagement.services;

public interface MembershipService {

    void close(String sagaId, MembershipCommand command);

    void reopen(String sagaId, MembershipCommand command);
}
