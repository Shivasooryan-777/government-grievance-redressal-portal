package com.college.grievanceportal.database;

import com.college.grievanceportal.model.enums.Priority;
import com.college.grievanceportal.model.enums.Role;
import com.college.grievanceportal.model.enums.Status;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Proves the migration scripts are safe for both an empty database and one that was created
 * before Flyway was introduced. Each test works in its own temporary schema.
 */
@DatabaseTest
class SchemaMigrationTest {

    private static final String SCHEMA = "migration_check";

    @Autowired
    private Flyway appFlyway;

    @Value("${spring.datasource.url}")
    private String url;

    @Value("${spring.datasource.username}")
    private String username;

    @Value("${spring.datasource.password}")
    private String password;

    private SingleConnectionDataSource dataSource;
    private JdbcTemplate jdbc;

    @BeforeEach
    void createTemporarySchema() throws SQLException {
        dataSource = new SingleConnectionDataSource(url, username, password, true);
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
        jdbc.execute("create schema " + SCHEMA);
        dataSource.getConnection().setSchema(SCHEMA);
    }

    @AfterEach
    void dropTemporarySchema() {
        jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
        dataSource.destroy();
    }

    @Test
    @DisplayName("An empty database is built by running every script from V1")
    void emptyDatabase_runsAllScripts() {
        Flyway flyway = flywayForTemporarySchema();

        flyway.migrate();

        assertEquals(MigrationState.SUCCESS, flyway.info().applied()[0].getState());
        assertEquals(0, flyway.info().pending().length);
        assertEquals(0, count("grievances"));
    }

    @Test
    @DisplayName("A database that existed before Flyway keeps its data and skips V1")
    void existingDatabase_keepsDataAndSkipsBaseline() throws SQLException {
        ScriptUtils.executeSqlScript(dataSource.getConnection(),
                new ClassPathResource("db/migration/V1__baseline_schema.sql"));
        insertUser("existing@example.com", Role.CITIZEN);
        Flyway flyway = flywayForTemporarySchema();

        flyway.migrate();

        assertEquals(MigrationState.BASELINE, flyway.info().applied()[0].getState());
        assertEquals(0, flyway.info().pending().length);
        assertEquals(1, count("users"));
    }

    @Test
    @DisplayName("The database accepts every role, status and priority the code can save")
    void everyEnumValue_isAcceptedByTheDatabase() {
        flywayForTemporarySchema().migrate();

        for (Role role : Role.values()) {
            insertUser(role + "@example.com", role);
        }
        Long citizenId = jdbc.queryForObject("select min(id) from " + SCHEMA + ".users", Long.class);
        for (Status status : Status.values()) {
            for (Priority priority : Priority.values()) {
                jdbc.update("insert into " + SCHEMA + ".grievances "
                                + "(tracking_id, subject, description, status, priority, citizen_id, created_at) "
                                + "values (?, 'Subject', 'Description', ?, ?, ?, current_timestamp)",
                        status + "-" + priority, status.name(), priority.name(), citizenId);
            }
        }

        assertEquals(Status.values().length * Priority.values().length, count("grievances"));
    }

    /** Uses the application's own Flyway settings, pointed at the temporary schema. */
    private Flyway flywayForTemporarySchema() {
        return Flyway.configure()
                .configuration(appFlyway.getConfiguration())
                .dataSource(dataSource)
                .schemas(SCHEMA)
                .defaultSchema(SCHEMA)
                .load();
    }

    private void insertUser(String email, Role role) {
        jdbc.update("insert into " + SCHEMA + ".users (name, email, password, role) values ('Name', ?, 'hash', ?)",
                email, role.name());
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + SCHEMA + "." + table, Integer.class);
    }
}
