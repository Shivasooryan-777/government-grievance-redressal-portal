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
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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
    @DisplayName("Complaints filed before V2 keep their times and get due dates, resolution dates and reopen counts")
    void existingComplaints_areCarriedOver() throws SQLException {
        ScriptUtils.executeSqlScript(dataSource.getConnection(),
                new ClassPathResource("db/migration/V1__baseline_schema.sql"));
        insertUser("citizen@example.com", Role.CITIZEN);
        insertUser("officer@example.com", Role.GRO);
        insertOldGrievance(1, "RESOLVED");
        insertOldGrievance(2, "IN_PROGRESS");
        jdbc.update("insert into " + SCHEMA + ".resolution_logs (grievance_id, gro_id, remarks, action_taken, logged_at) "
                + "values (1, 2, 'Pipe repaired', 'RESOLVED', timestamp '2026-12-05 08:30:00')");
        jdbc.update("insert into " + SCHEMA + ".feedbacks (grievance_id, rating, is_appealed, submitted_at) "
                + "values (2, 1, true, timestamp '2026-12-06 08:30:00')");

        flywayForTemporarySchema().migrate();

        assertEquals(Instant.parse("2026-12-01T10:00:00Z"), instant("created_at", 1));
        assertEquals(Instant.parse("2026-12-16T10:00:00Z"), instant("due_at", 1));
        assertEquals(Instant.parse("2026-12-05T08:30:00Z"), instant("resolved_at", 1));
        assertNull(instant("resolved_at", 2));
        assertEquals(0, number("select reopen_count from " + SCHEMA + ".grievances where id = 1"));
        assertEquals(1, number("select reopen_count from " + SCHEMA + ".grievances where id = 2"));
        assertEquals(1, number("select count(*) from " + SCHEMA + ".resolution_logs where to_status = 'RESOLVED'"));
    }

    @Test
    @DisplayName("Existing emails become lower case, except when that would mix up two accounts")
    void existingEmails_becomeLowerCase() throws SQLException {
        ScriptUtils.executeSqlScript(dataSource.getConnection(),
                new ClassPathResource("db/migration/V1__baseline_schema.sql"));
        for (String email : List.of("Asha@Example.com", "ravi@example.com", "Twin@example.com", "twin@example.com")) {
            insertUser(email, Role.CITIZEN);
        }

        flywayForTemporarySchema().migrate();

        assertEquals(List.of("asha@example.com", "ravi@example.com", "Twin@example.com", "twin@example.com"),
                jdbc.queryForList("select email from " + SCHEMA + ".users order by id", String.class));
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

    private void insertOldGrievance(long id, String status) {
        jdbc.update("insert into " + SCHEMA + ".grievances "
                + "(tracking_id, subject, description, status, priority, citizen_id, created_at) "
                + "values (?, 'Subject', 'Description', ?, 'MEDIUM', 1, timestamp '2026-12-01 10:00:00')", "GRV-" + id, status);
    }

    private Instant instant(String column, long id) {
        OffsetDateTime value = jdbc.queryForObject(
                "select " + column + " from " + SCHEMA + ".grievances where id = ?", OffsetDateTime.class, id);
        return value == null ? null : value.toInstant();
    }

    private int count(String table) {
        return number("select count(*) from " + SCHEMA + "." + table);
    }

    private int number(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
