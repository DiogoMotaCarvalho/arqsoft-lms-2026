package pt.psoft.g1.psoftg1.readermanagement.infrastructure.repositories.impl;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.springframework.util.StringUtils;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.services.SearchReadersQuery;
import pt.psoft.g1.psoftg1.shared.services.Page;

@RequiredArgsConstructor
class ReaderDetailsRepoCustomImpl implements ReaderDetailsRepoCustom {

    static final String READER_NUMBER_SEQUENCE = "reader_number_seq";

    private final EntityManager em;

    @Override
    public List<ReaderDetails> searchReaderDetails(
            final Page page, final SearchReadersQuery query) {
        final CriteriaBuilder cb = em.getCriteriaBuilder();
        final CriteriaQuery<ReaderDetails> cq = cb.createQuery(ReaderDetails.class);
        final Root<ReaderDetails> reader = cq.from(ReaderDetails.class);
        cq.select(reader);

        final List<Predicate> where = new ArrayList<>();
        if (StringUtils.hasText(query.getName())) {
            where.add(cb.like(reader.get("fullName").get("name"), "%" + query.getName() + "%"));
            cq.orderBy(cb.asc(reader.get("fullName").get("name")));
        }
        if (StringUtils.hasText(query.getEmail())) {
            where.add(cb.equal(reader.get("userId"), query.getEmail()));
            cq.orderBy(cb.asc(reader.get("userId")));
        }
        if (StringUtils.hasText(query.getPhoneNumber())) {
            where.add(
                    cb.equal(reader.get("phoneNumber").get("phoneNumber"), query.getPhoneNumber()));
            cq.orderBy(cb.asc(reader.get("phoneNumber").get("phoneNumber")));
        }
        if (!where.isEmpty()) {
            cq.where(cb.or(where.toArray(new Predicate[0])));
        }

        final TypedQuery<ReaderDetails> q = em.createQuery(cq);
        q.setFirstResult((page.getNumber() - 1) * page.getLimit());
        q.setMaxResults(page.getLimit());
        return q.getResultList();
    }

    @Override
    public int nextReaderSequence() {
        String nextValue =
                em.getEntityManagerFactory()
                        .unwrap(SessionFactoryImplementor.class)
                        .getJdbcServices()
                        .getDialect()
                        .getSequenceSupport()
                        .getSequenceNextValString(READER_NUMBER_SEQUENCE);
        return ((Number) em.createNativeQuery(nextValue).getSingleResult()).intValue();
    }
}
