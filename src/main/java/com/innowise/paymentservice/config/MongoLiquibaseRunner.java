package com.innowise.paymentservice.config;

import com.mongodb.client.MongoClient;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.ext.mongodb.database.MongoConnection;
import liquibase.ext.mongodb.database.MongoLiquibaseDatabase;
import liquibase.resource.ClassLoaderResourceAccessor;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.stereotype.Component;

/**
 * Spring Boot's Liquibase auto-configuration is JDBC-only, so MongoDB
 * migrations are executed explicitly with the Liquibase MongoDB extension.
 * <p>
 * Migrations run in {@link InitializingBean#afterPropertiesSet()}, i.e. while
 * the context is still being refreshed and before the web server starts
 * accepting requests. An {@code ApplicationRunner} would run too late: the port
 * would already be open and a request could hit a collection that does not have
 * its indexes yet. The application does not start if a migration fails.
 */
@Component
@RequiredArgsConstructor
public class MongoLiquibaseRunner implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(MongoLiquibaseRunner.class);
    private static final String CLASSPATH_PREFIX = "classpath:";

    private final MongoClient mongoClient;
    private final MongoDatabaseFactory mongoDatabaseFactory;

    @Value("${spring.liquibase.change-log:classpath:db/changelog/db.changelog-master.xml}")
    private String changeLog;

    @Override
    public void afterPropertiesSet() throws Exception {
        MongoConnection connection = new MongoConnection();
        connection.setMongoClient(mongoClient);
        connection.setMongoDatabase(mongoDatabaseFactory.getMongoDatabase());

        MongoLiquibaseDatabase database = new MongoLiquibaseDatabase();
        database.setConnection(connection);

        String resource = changeLog.startsWith(CLASSPATH_PREFIX)
                ? changeLog.substring(CLASSPATH_PREFIX.length())
                : changeLog;

        Liquibase liquibase = new Liquibase(resource, new ClassLoaderResourceAccessor(), database);
        liquibase.update(new Contexts(), new LabelExpression());
        log.info("MongoDB Liquibase migrations applied from {}", changeLog);
    }
}
