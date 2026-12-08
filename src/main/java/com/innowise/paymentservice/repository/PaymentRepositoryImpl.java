package com.innowise.paymentservice.repository;

import com.innowise.paymentservice.model.entity.Payment;
import com.innowise.paymentservice.model.entity.PaymentStatus;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class PaymentRepositoryImpl implements PaymentRepositoryCustom {

    private static final String TOTAL_ALIAS = "total";

    private final MongoTemplate mongoTemplate;

    @Override
    public List<Payment> search(String userId, String orderId, PaymentStatus status) {
        Query query = new Query();
        List<Criteria> filters = new ArrayList<>();
        if (userId != null) {
            filters.add(Criteria.where(Payment.FIELD_USER_ID).is(userId));
        }
        if (orderId != null) {
            filters.add(Criteria.where(Payment.FIELD_ORDER_ID).is(orderId));
        }
        if (status != null) {
            filters.add(Criteria.where(Payment.FIELD_STATUS).is(status.name()));
        }
        if (!filters.isEmpty()) {
            query.addCriteria(new Criteria().andOperator(filters));
        }
        query.with(Sort.by(Sort.Direction.DESC, Payment.FIELD_TIMESTAMP));
        return mongoTemplate.find(query, Payment.class);
    }

    /**
     * Only SUCCESS payments contribute to the total: they are the only ones
     * that actually charged the user. FAILED attempts must not inflate the sum.
     */
    @Override
    public BigDecimal sum(String userId, Instant from, Instant to) {
        List<Criteria> filters = new ArrayList<>();
        filters.add(Criteria.where(Payment.FIELD_TIMESTAMP).gte(from).lte(to));
        filters.add(Criteria.where(Payment.FIELD_STATUS).is(PaymentStatus.SUCCESS.name()));
        if (userId != null) {
            filters.add(Criteria.where(Payment.FIELD_USER_ID).is(userId));
        }

        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(new Criteria().andOperator(filters)),
                Aggregation.group().sum(Payment.FIELD_PAYMENT_AMOUNT).as(TOTAL_ALIAS));

        Document result = mongoTemplate
                .aggregate(aggregation, Payment.COLLECTION, Document.class)
                .getUniqueMappedResult();
        if (result == null || result.get(TOTAL_ALIAS) == null) {
            return BigDecimal.ZERO;
        }
        return new BigDecimal(result.get(TOTAL_ALIAS).toString());
    }
}
