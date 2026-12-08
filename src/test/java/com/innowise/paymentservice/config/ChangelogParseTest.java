package com.innowise.paymentservice.config;

import liquibase.changelog.ChangeLogParameters;
import liquibase.changelog.DatabaseChangeLog;
import liquibase.parser.ChangeLogParser;
import liquibase.parser.ChangeLogParserFactory;
import liquibase.resource.ClassLoaderResourceAccessor;
import liquibase.resource.ResourceAccessor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * The MongoDB changelog uses extension changes, so a plain XML parse catches
 * typos and namespace problems without requiring a running MongoDB.
 */
class ChangelogParseTest {

    private static final String MASTER_CHANGELOG = "db/changelog/db.changelog-master.xml";

    @Test
    void masterChangelogParses() throws Exception {
        ResourceAccessor resourceAccessor = new ClassLoaderResourceAccessor();
        ChangeLogParser parser = ChangeLogParserFactory.getInstance()
                .getParser(MASTER_CHANGELOG, resourceAccessor);

        DatabaseChangeLog changeLog = parser.parse(
                MASTER_CHANGELOG, new ChangeLogParameters(), resourceAccessor);

        assertFalse(changeLog.getChangeSets().isEmpty());
    }
}
