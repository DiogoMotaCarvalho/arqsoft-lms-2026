package pt.psoft.g1.psoftg1.reportmanagement.infrastructure.repositories;

import static org.springframework.data.mongodb.core.aggregation.Aggregation.group;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.limit;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.match;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.newAggregation;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.sort;

import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.GroupOperation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Repository;
import pt.psoft.g1.psoftg1.reportmanagement.model.LendingFact;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.ReportQueries;
import pt.psoft.g1.psoftg1.reportmanagement.services.BookLendingCount;
import pt.psoft.g1.psoftg1.reportmanagement.services.GenreMonthValue;

@Repository
@RequiredArgsConstructor
public class MongoReportQueries implements ReportQueries {

    private static final String START_DATE = "startDate";

    private static final String GENRE = "genre";

    private static final String VALUE = "value";

    private final MongoTemplate mongoTemplate;

    @Override
    public List<BookLendingCount> topBooksLent(LocalDate after, int limit) {
        Aggregation aggregation =
                newAggregation(
                        match(Criteria.where(START_DATE).gt(after)),
                        group("isbn")
                                .count()
                                .as(VALUE)
                                .first("title")
                                .as("title")
                                .first(GENRE)
                                .as(GENRE)
                                .first("authors")
                                .as("authors")
                                .first("description")
                                .as("description"),
                        sort(Sort.by(Sort.Order.desc(VALUE), Sort.Order.asc("_id"))),
                        limit(limit));
        return run(aggregation).stream().map(MongoReportQueries::toBookLendingCount).toList();
    }

    private static BookLendingCount toBookLendingCount(Document row) {
        return new BookLendingCount(
                row.getString("_id"),
                row.getString("title"),
                row.getString(GENRE),
                row.getList("authors", String.class, List.of()),
                row.getString("description"),
                ((Number) row.get(VALUE)).longValue());
    }

    @Override
    public List<GenreMonthValue> lendingsPerMonthByGenre(LocalDate from, LocalDate to) {
        return perGenreAndMonth(
                inPeriod(from, to), group(GENRE, "startYear", "startMonth").count().as(VALUE));
    }

    @Override
    public List<GenreMonthValue> averageDurationPerMonthByGenre(LocalDate from, LocalDate to) {
        return perGenreAndMonth(
                inPeriod(from, to).and("durationInDays").ne(null),
                group(GENRE, "startYear", "startMonth").avg("durationInDays").as(VALUE));
    }

    private static Criteria inPeriod(LocalDate from, LocalDate to) {
        return Criteria.where(START_DATE).gte(from).lte(to).and(GENRE).ne(null);
    }

    private List<GenreMonthValue> perGenreAndMonth(Criteria criteria, GroupOperation grouping) {
        Aggregation aggregation =
                newAggregation(
                        match(criteria),
                        grouping,
                        sort(Sort.by("_id.startYear", "_id.startMonth", "_id.genre")));
        return run(aggregation).stream().map(MongoReportQueries::toGenreMonthValue).toList();
    }

    private static GenreMonthValue toGenreMonthValue(Document row) {
        Document key = row.get("_id", Document.class);
        return new GenreMonthValue(
                key.getString(GENRE),
                key.getInteger("startYear"),
                key.getInteger("startMonth"),
                (Number) row.get(VALUE));
    }

    private List<Document> run(Aggregation aggregation) {
        return mongoTemplate
                .aggregate(aggregation, LendingFact.class, Document.class)
                .getMappedResults();
    }
}
