package com.college.grievanceportal.database;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Starts the whole application against a real database. Emails are never sent.
 *
 * <p>These tests run in GitHub Actions and are skipped everywhere else, because they need
 * TEST_DB_URL. As a safeguard, that URL is only accepted when it points at this machine and
 * the database name contains "test", so the tests can never write to a live or personal database.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@EnabledIfEnvironmentVariable(
        named = "TEST_DB_URL",
        matches = "jdbc:postgresql://(localhost|127\\.0\\.0\\.1)(:\\d+)?/\\w*test\\w*",
        disabledReason = "needs TEST_DB_URL pointing at a local database with 'test' in its name")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dbtest")
@MockBean(JavaMailSender.class)
public @interface DatabaseTest {
}
