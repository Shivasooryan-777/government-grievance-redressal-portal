package com.college.grievanceportal.database;

import com.college.grievanceportal.model.entity.Grievance;
import com.college.grievanceportal.model.enums.Status;
import com.college.grievanceportal.repository.GrievanceRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Sends real HTTP requests through security, validation, services and the database.
 * Every test registers its own citizens, so tests do not depend on each other.
 */
@DatabaseTest
class GrievanceApiTest {

    private static final String WATER_OFFICER = "water.gro@grievanceportal.local";
    private static final String ROADS_OFFICER = "roads.gro@grievanceportal.local";
    private static final String GENERAL_OFFICER = "admin.gro@grievanceportal.local";
    private static final String OFFICER_PASSWORD = "test-officer-password";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private GrievanceRepository grievanceRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private record Reply(int status, JsonNode body) {
        JsonNode data() {
            return body.path("data");
        }
    }

    @Test
    @DisplayName("A complaint can be filed, resolved, rated and reopened")
    void complaintLifecycle() throws Exception {
        String citizen = registerCitizen();
        String officer = signIn(WATER_OFFICER);

        JsonNode filed = fileComplaint(citizen, "water");
        String trackingId = filed.path("trackingId").asText();
        long id = filed.path("id").asLong();
        assertEquals("PENDING", filed.path("status").asText());
        assertEquals("Water Supply & Sanitation", filed.path("departmentName").asText());
        assertTrue(contains(get("/api/grievances/mine", citizen).data(), trackingId));
        assertTrue(contains(get("/api/gro/queue", officer).data(), trackingId));

        assertEquals("IN_PROGRESS", updateStatus(id, "IN_PROGRESS", officer).data().path("status").asText());
        Reply resolved = updateStatus(id, "RESOLVED", officer);
        assertEquals("RESOLVED", resolved.data().path("status").asText());
        assertEquals(2, resolved.data().path("resolutionLogs").size());
        assertFalse(contains(get("/api/gro/queue", officer).data(), trackingId));

        Reply rated = rate(id, 2, citizen);
        assertEquals(200, rated.status());
        long feedbackId = rated.data().path("feedback").path("id").asLong();

        Reply reopened = send(HttpMethod.PATCH, "/api/feedback/" + feedbackId + "/appeal", citizen,
                Map.of("reason", "The supply stopped again the next morning"));
        assertEquals(200, reopened.status());
        assertEquals("IN_PROGRESS", reopened.data().path("status").asText());
        assertEquals("HIGH", reopened.data().path("priority").asText());
        assertTrue(contains(get("/api/gro/queue", officer).data(), trackingId));
    }

    @Test
    @DisplayName("Private pages need a valid sign-in")
    void privateEndpoints_requireValidToken() throws Exception {
        String citizen = registerCitizen();

        assertEquals(401, get("/api/grievances/mine", null).status());
        assertEquals(401, get("/api/gro/queue", null).status());
        assertEquals(401, get("/api/grievances/mine", citizen + "tampered").status());
        assertEquals(200, get("/api/grievances/mine", citizen).status());
    }

    @Test
    @DisplayName("Citizens and officers cannot use each other's actions")
    void roles_areKeptApart() throws Exception {
        String citizen = registerCitizen();
        String officer = signIn(WATER_OFFICER);
        long id = fileComplaint(citizen, "water").path("id").asLong();

        assertEquals(403, get("/api/gro/queue", citizen).status());
        assertEquals(403, updateStatus(id, "RESOLVED", citizen).status());
        assertEquals(403, get("/api/grievances/mine", officer).status());
    }

    @Test
    @DisplayName("An officer cannot update another department's complaint")
    void officer_cannotUpdateAnotherDepartment() throws Exception {
        String citizen = registerCitizen();
        JsonNode filed = fileComplaint(citizen, "water");

        assertEquals(403, updateStatus(filed.path("id").asLong(), "RESOLVED", signIn(ROADS_OFFICER)).status());
        assertEquals("PENDING",
                get("/api/grievances/track/" + filed.path("trackingId").asText(), null).data().path("status").asText());
    }

    @Test
    @DisplayName("A citizen cannot see or rate someone else's complaint")
    void citizen_cannotTouchSomeoneElsesComplaint() throws Exception {
        String owner = registerCitizen();
        String stranger = registerCitizen();
        JsonNode filed = fileComplaint(owner, "water");
        long id = filed.path("id").asLong();
        updateStatus(id, "RESOLVED", signIn(WATER_OFFICER));

        assertFalse(contains(get("/api/grievances/mine", stranger).data(), filed.path("trackingId").asText()));
        assertEquals(403, rate(id, 1, stranger).status());
    }

    @Test
    @DisplayName("A complaint is rated only after it is resolved, and only once")
    void rating_needsResolvedComplaintAndHappensOnce() throws Exception {
        String citizen = registerCitizen();
        long id = fileComplaint(citizen, "water").path("id").asLong();

        assertEquals(400, rate(id, 5, citizen).status());
        updateStatus(id, "RESOLVED", signIn(WATER_OFFICER));
        assertEquals(200, rate(id, 5, citizen).status());
        assertEquals(400, rate(id, 1, citizen).status());
    }

    @Test
    @DisplayName("Public tracking shows progress but nothing private")
    void publicTracking_hidesPrivateDetails() throws Exception {
        JsonNode filed = fileComplaint(registerCitizen(), "water");

        Reply tracked = get("/api/grievances/track/" + filed.path("trackingId").asText(), null);

        assertEquals(200, tracked.status());
        assertEquals("PENDING", tracked.data().path("status").asText());
        for (String field : new String[]{"id", "subject", "description", "resolutionLogs", "feedback"}) {
            assertFalse(tracked.data().has(field), field + " must not be public");
        }
        assertEquals(404, get("/api/grievances/track/GRV-DOESNOTEXIST", null).status());
    }

    @Test
    @DisplayName("Invalid input is refused with a clear 400")
    void invalidInput_isRefused() throws Exception {
        String citizen = registerCitizen();
        long id = fileComplaint(citizen, "water").path("id").asLong();

        assertEquals(400, send(HttpMethod.POST, "/api/grievances", citizen,
                Map.of("subject", "Too short", "description", "Short", "category", "water")).status());
        assertEquals(400, updateStatus(id, "NOT_A_STATUS", signIn(WATER_OFFICER)).status());
        assertEquals(400, rate(id, 6, citizen).status());
    }

    @Test
    @DisplayName("An email address can be registered once, and a wrong password is refused")
    void accounts_areProtected() throws Exception {
        String email = newEmail();
        assertEquals(201, register(email).status());
        assertEquals(400, register(email).status());
        assertEquals(401, send(HttpMethod.POST, "/api/auth/login", null,
                Map.of("email", email, "password", "wrong-password")).status());
    }

    @Test
    @DisplayName("Capitals and spaces in an email do not make a different account")
    void emails_ignoreCapitals() throws Exception {
        String email = newEmail();
        assertEquals(email, register(" " + email.toUpperCase(Locale.ROOT) + " ").data().path("email").asText());
        assertEquals(400, register(email).status());
        assertEquals(200, login(email.toUpperCase(Locale.ROOT), "citizen-password").status());
    }

    @Test
    @DisplayName("After 5 wrong passwords an account cannot be tried again for a while, but others can")
    void passwordGuessing_isStopped() throws Exception {
        String email = newEmail();
        register(email);

        List<Reply> guesses = atTheSameTime(8, guess -> login(email, "guess-" + guess));
        assertEquals(5, guesses.stream().filter(reply -> reply.status() == 401).count());
        assertEquals(3, guesses.stream().filter(reply -> reply.status() == 429).count());

        Reply refused = login(email, "citizen-password");
        assertEquals(429, refused.status());
        assertEquals("Too many wrong passwords. Try again in 15 minutes", refused.body().path("message").asText());
        signIn(WATER_OFFICER);
    }

    @Test
    @DisplayName("Mistaken requests get a clear answer instead of a server error")
    void mistakenRequests_getClearErrors() throws Exception {
        String citizen = registerCitizen();

        Reply notSignedIn = get("/api/grievances/mine", null);
        assertEquals(401, notSignedIn.status());
        assertEquals("Please sign in to continue", notSignedIn.body().path("message").asText());
        assertEquals(404, get("/api/no-such-address", citizen).status());
        assertEquals(405, send(HttpMethod.DELETE, "/api/grievances/mine", citizen, null).status());
        assertEquals(415, mockMvc.perform(request(HttpMethod.POST, "/api/auth/login")
                .contentType(MediaType.TEXT_PLAIN).content("hello")).andReturn().getResponse().getStatus());
    }

    @Test
    @DisplayName("Rejecting needs a reason, and closed complaints cannot be changed by officers")
    void rejection_needsReasonAndIsFinal() throws Exception {
        String citizen = registerCitizen();
        String officer = signIn(WATER_OFFICER);
        long id = fileComplaint(citizen, "water").path("id").asLong();

        assertEquals(400, send(HttpMethod.PATCH, "/api/gro/grievances/" + id + "/status", officer,
                Map.of("status", "REJECTED", "remarks", "   ")).status());
        assertEquals(200, updateStatus(id, "REJECTED", officer).status());
        for (String status : new String[]{"PENDING", "IN_PROGRESS", "RESOLVED", "REJECTED"}) {
            assertEquals(400, updateStatus(id, status, officer).status(), "REJECTED to " + status);
        }
        assertEquals(400, reopen(id, 1, citizen).status());
        assertEquals(400, transfer(id, "ROADS", officer).status());
    }

    @Test
    @DisplayName("Each resolution can be rated and reopened, twice at most, with everything in the history")
    void reopening_isLimitedToTwoTimes() throws Exception {
        String citizen = registerCitizen();
        String officer = signIn(WATER_OFFICER);
        long id = fileComplaint(citizen, "water").path("id").asLong();

        updateStatus(id, "RESOLVED", officer);
        assertEquals(400, send(HttpMethod.POST, "/api/grievances/" + id + "/reopen", citizen,
                Map.of("reason", "Not fixed")).status(), "a rating is needed first");
        Reply first = reopen(id, 1, citizen);
        assertEquals(200, first.status());
        assertTrue(first.data().path("isAppealed").asBoolean());
        assertEquals("HIGH", first.data().path("priority").asText());

        JsonNode resolvedAgain = updateStatus(id, "RESOLVED", officer).data();
        assertTrue(resolvedAgain.path("feedback").isNull(), "the second resolution can be rated");
        assertTrue(resolvedAgain.path("canReopen").asBoolean());
        assertEquals(200, rate(id, 2, citizen).status());
        assertEquals(200, send(HttpMethod.POST, "/api/grievances/" + id + "/reopen", citizen,
                Map.of("reason", "Still not fixed")).status(), "already rated, so no rating is needed");

        JsonNode resolvedThird = updateStatus(id, "RESOLVED", officer).data();
        assertFalse(resolvedThird.path("canReopen").asBoolean());
        assertEquals(400, reopen(id, 1, citizen).status());
        assertEquals(200, rate(id, 3, citizen).status());

        List<String> events = new ArrayList<>();
        resolvedThird.path("history").forEach(step -> events.add(step.path("event").asText() + " " + step.path("by").asText()));
        assertEquals(List.of("FILED CITIZEN", "STATUS_CHANGED OFFICER", "REOPENED CITIZEN", "STATUS_CHANGED OFFICER",
                "REOPENED CITIZEN", "STATUS_CHANGED OFFICER"), events);
        assertEquals(3, resolvedThird.path("resolutionLogs").size(), "officer entries only");
    }

    @Test
    @DisplayName("A complaint cannot be reopened after 15 days, or by someone else")
    void reopening_hasTimeLimitAndOwner() throws Exception {
        String citizen = registerCitizen();
        long id = fileComplaint(citizen, "water").path("id").asLong();
        updateStatus(id, "RESOLVED", signIn(WATER_OFFICER));

        assertEquals(403, reopen(id, 1, registerCitizen()).status());
        jdbc.update("update grievances set resolved_at = ? where id = ?", daysAgo(16), id);
        assertEquals(400, reopen(id, 1, citizen).status());
        jdbc.update("update grievances set resolved_at = ? where id = ?", daysAgo(14), id);
        assertEquals(200, reopen(id, 1, citizen).status());
    }

    @Test
    @DisplayName("General Administration complaints are seen only by its officer, who can forward them")
    void generalAdministration_forwardsComplaints() throws Exception {
        String generalOfficer = signIn(GENERAL_OFFICER);
        String waterOfficer = signIn(WATER_OFFICER);
        JsonNode filed = fileComplaint(registerCitizen(), "general");
        long id = filed.path("id").asLong();
        String trackingId = filed.path("trackingId").asText();

        assertTrue(contains(get("/api/gro/queue", generalOfficer).data(), trackingId));
        assertFalse(contains(get("/api/gro/queue", waterOfficer).data(), trackingId));
        assertEquals(403, updateStatus(id, "IN_PROGRESS", waterOfficer).status());
        assertEquals(403, transfer(id, "WATER", waterOfficer).status());

        Reply moved = transfer(id, "WATER", generalOfficer);
        assertEquals(200, moved.status());
        assertEquals("Water Supply & Sanitation", moved.data().path("departmentName").asText());
        assertEquals(filed.path("dueAt").asText(), moved.data().path("dueAt").asText(), "a transfer keeps the due date");
        assertFalse(contains(get("/api/gro/queue", generalOfficer).data(), trackingId));
        assertTrue(contains(get("/api/gro/queue", waterOfficer).data(), trackingId));
        assertEquals(400, transfer(id, "WATER", waterOfficer).status(), "already in that department");
        assertEquals(200, updateStatus(id, "IN_PROGRESS", waterOfficer).status());
    }

    @Test
    @DisplayName("Overdue complaints come first, and officers can raise but not lower priority")
    void queue_showsUrgentComplaintsFirst() throws Exception {
        String citizen = registerCitizen();
        String officer = signIn(ROADS_OFFICER);
        JsonNode low = fileComplaint(citizen, "roads", "Low");
        JsonNode waiting = fileComplaint(citizen, "roads", "Waiting");
        JsonNode recent = fileComplaint(citizen, "roads", "Recent");
        JsonNode raised = fileComplaint(citizen, "roads", "Raised");
        JsonNode overdue = fileComplaint(citizen, "roads", "Overdue");
        jdbc.update("update grievances set priority = 'LOW' where id = ?", low.path("id").asLong());
        jdbc.update("update grievances set due_at = ? where id = ?", daysAgo(1), overdue.path("id").asLong());

        String priorityPath = "/api/gro/grievances/" + raised.path("id").asLong() + "/priority";
        assertEquals(200, send(HttpMethod.PATCH, priorityPath, officer, Map.of("priority", "HIGH")).status());
        assertEquals(400, send(HttpMethod.PATCH, priorityPath, officer, Map.of("priority", "LOW")).status());
        assertEquals(403, send(HttpMethod.PATCH, priorityPath, citizen, Map.of("priority", "HIGH")).status());

        List<String> mine = new ArrayList<>();
        for (JsonNode complaint : get("/api/gro/queue", officer).data()) {
            for (JsonNode filed : List.of(low, waiting, recent, raised, overdue)) {
                if (filed.path("id").asLong() == complaint.path("id").asLong()) {
                    mine.add(complaint.path("subject").asText());
                }
            }
        }
        assertEquals(List.of("Overdue", "Raised", "Waiting", "Recent", "Low"), mine);
    }

    @Test
    @DisplayName("One complaint can be opened by its citizen and by its department's officer, and by nobody else")
    void singleComplaint_isPrivate() throws Exception {
        String citizen = registerCitizen();
        String officer = signIn(WATER_OFFICER);
        JsonNode filed = fileComplaint(citizen, "water");
        long id = filed.path("id").asLong();
        String citizenPath = "/api/grievances/" + id;
        String officerPath = "/api/gro/grievances/" + id;
        updateStatus(id, "RESOLVED", officer);

        for (Reply reply : List.of(get(citizenPath, citizen), get(officerPath, officer))) {
            assertEquals(200, reply.status());
            assertEquals(filed.path("trackingId").asText(), reply.data().path("trackingId").asText());
            assertEquals(2, reply.data().path("history").size());
        }
        assertEquals(401, get(citizenPath, null).status());
        assertEquals(403, get(citizenPath, registerCitizen()).status());
        assertEquals(403, get(citizenPath, officer).status());
        assertEquals(401, get(officerPath, null).status());
        assertEquals(403, get(officerPath, signIn(ROADS_OFFICER)).status());
        assertEquals(403, get(officerPath, citizen).status());
        assertEquals(404, get("/api/grievances/999999999", citizen).status());
        assertEquals(400, get("/api/grievances/not-a-number", citizen).status());
    }

    @Test
    @DisplayName("Lists can be read page by page without missing or repeating anything")
    void lists_canBePaged() throws Exception {
        String citizen = registerCitizen();
        String officer = signIn(ROADS_OFFICER);
        for (String subject : List.of("First", "Second", "Third")) {
            fileComplaint(citizen, "roads", subject);
        }

        Reply firstPage = get("/api/grievances/mine?page=0&size=2", citizen);
        assertEquals(List.of("Third", "Second"), texts(firstPage.data(), "subject"));
        assertEquals(objectMapper.readTree("{\"page\":0,\"size\":2,\"totalItems\":3,\"totalPages\":2}"),
                firstPage.body().path("paging"));
        assertEquals(List.of("First"), texts(get("/api/grievances/mine?page=1&size=2", citizen).data(), "subject"));

        Reply pastTheEnd = get("/api/grievances/mine?page=9&size=2", citizen);
        assertEquals(0, pastTheEnd.data().size());
        assertEquals(3, pastTheEnd.body().path("paging").path("totalItems").asInt());

        Reply wholeQueue = get("/api/gro/queue", officer);
        assertFalse(wholeQueue.body().has("paging"));
        List<String> pageByPage = new ArrayList<>();
        int pages = get("/api/gro/queue?size=2", officer).body().path("paging").path("totalPages").asInt();
        for (int page = 0; page < pages; page++) {
            pageByPage.addAll(texts(get("/api/gro/queue?size=2&page=" + page, officer).data(), "trackingId"));
        }
        assertEquals(texts(wholeQueue.data(), "trackingId"), pageByPage);

        for (String query : List.of("page=-1", "page=1000001", "size=0", "size=101", "size=lots")) {
            assertEquals(400, get("/api/grievances/mine?" + query, citizen).status(), query);
        }
    }

    @Test
    @DisplayName("Longer lists do not need more database queries")
    void longerLists_needNoExtraQueries() throws Exception {
        String citizen = registerCitizen();
        String waterOfficer = signIn(WATER_OFFICER);
        String roadsOfficer = signIn(ROADS_OFFICER);
        long first = fileComplaint(citizen, "water", "First").path("id").asLong();
        updateStatus(first, "RESOLVED", waterOfficer);
        reopen(first, 1, citizen);
        long citizenQueries = queriesFor("/api/grievances/mine", citizen);
        long queueQueries = queriesFor("/api/gro/queue", waterOfficer);

        // Different officers, departments, ratings and histories: each could cause queries of its own
        long roads = fileComplaint(citizen, "roads", "Second").path("id").asLong();
        updateStatus(roads, "RESOLVED", roadsOfficer);
        rate(roads, 4, citizen);
        long forwarded = fileComplaint(citizen, "roads", "Third").path("id").asLong();
        transfer(forwarded, "WATER", roadsOfficer);
        long fourth = fileComplaint(citizen, "water", "Fourth").path("id").asLong();
        updateStatus(fourth, "IN_PROGRESS", waterOfficer);

        assertEquals(citizenQueries, queriesFor("/api/grievances/mine", citizen));
        assertEquals(queueQueries, queriesFor("/api/gro/queue", waterOfficer));
    }

    @Test
    @DisplayName("Sending the same complaint several times at once files it only once")
    void doubleSubmit_filesOneComplaint() throws Exception {
        String citizen = registerCitizen();

        List<Reply> replies = atTheSameTime(4, attempt -> send(HttpMethod.POST, "/api/grievances", citizen, Map.of(
                "subject", "Clicked twice", "description", "The button was clicked more than once.", "category", "water")));

        assertEquals(1, replies.stream().map(reply -> reply.data().path("trackingId").asText()).distinct().count());
        assertEquals(1, get("/api/grievances/mine", citizen).data().size());
        fileComplaint(citizen, "water", "A different complaint");
        assertEquals(2, get("/api/grievances/mine", citizen).data().size());
    }

    @Test
    @DisplayName("When two decisions arrive together, only one is saved")
    void simultaneousDecisions_keepOnlyOne() throws Exception {
        String citizen = registerCitizen();
        String officer = signIn(WATER_OFFICER);
        long id = fileComplaint(citizen, "water").path("id").asLong();

        List<Reply> replies = atTheSameTime(2,
                attempt -> updateStatus(id, attempt == 0 ? "RESOLVED" : "REJECTED", officer));

        assertEquals(1, replies.stream().filter(reply -> reply.status() == 200).count());
        assertTrue(replies.stream().allMatch(reply -> List.of(200, 400, 409).contains(reply.status())));
        assertEquals(1, get("/api/grievances/mine", citizen).data().get(0).path("resolutionLogs").size());
    }

    @Test
    @DisplayName("A change based on outdated information is refused instead of overwriting the newer one")
    void outdatedChange_isRefused() throws Exception {
        String citizen = registerCitizen();
        String officer = signIn(WATER_OFFICER);
        long id = fileComplaint(citizen, "water").path("id").asLong();

        assertThrows(OptimisticLockingFailureException.class, () -> transactions.executeWithoutResult(transaction -> {
            Grievance outdated = grievanceRepository.findById(id).orElseThrow();
            resolveFromAnotherThread(id, officer);
            outdated.setStatus(Status.REJECTED);
            grievanceRepository.saveAndFlush(outdated);
        }));

        assertEquals("RESOLVED", get("/api/grievances/mine", citizen).data().get(0).path("status").asText());
    }

    @Test
    @DisplayName("A tracking ID works in lower case, and an unknown category is refused")
    void forgivingTrackingIdAndStrictCategory() throws Exception {
        String citizen = registerCitizen();
        String trackingId = fileComplaint(citizen, "water").path("trackingId").asText();

        assertEquals(200, get("/api/grievances/track/" + trackingId.toLowerCase(Locale.ROOT), null).status());
        assertEquals(400, send(HttpMethod.POST, "/api/grievances", citizen, Map.of("subject", "Unknown",
                "description", "This category does not exist.", "category", "spaceships")).status());
        assertEquals(400, send(HttpMethod.POST, "/api/grievances", citizen, Map.of("subject", "Spaces",
                "description", "short" + " ".repeat(30), "category", "water")).status());
    }

    @Test
    @DisplayName("The running version can be checked without signing in")
    void runningVersion_isPublic() throws Exception {
        assertTrue(get("/actuator/info", null).body().path("app").has("commit"));
    }

    private interface Attempt {
        Reply run(int number) throws Exception;
    }

    /** Runs the same step from several threads that all start together. */
    private List<Reply> atTheSameTime(int count, Attempt attempt) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(count);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Reply>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int number = i;
                futures.add(pool.submit(() -> {
                    start.await();
                    return attempt.run(number);
                }));
            }
            start.countDown();
            List<Reply> replies = new ArrayList<>();
            for (Future<Reply> future : futures) {
                replies.add(future.get(30, TimeUnit.SECONDS));
            }
            return replies;
        } finally {
            pool.shutdownNow();
        }
    }

    private void resolveFromAnotherThread(long id, String officer) {
        try {
            assertEquals(200, atTheSameTime(1, attempt -> updateStatus(id, "RESOLVED", officer)).get(0).status());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Counts the database queries behind one successful request. */
    private long queriesFor(String path, String token) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        assertEquals(200, get(path, token).status());
        long queries = statistics.getPrepareStatementCount();
        statistics.setStatisticsEnabled(false);
        assertTrue(queries > 0, "the queries were counted");
        return queries;
    }

    private List<String> texts(JsonNode complaints, String field) {
        return StreamSupport.stream(complaints.spliterator(), false)
                .map(complaint -> complaint.path(field).asText())
                .toList();
    }

    private Timestamp daysAgo(int days) {
        return Timestamp.from(Instant.now().minus(Duration.ofDays(days)));
    }

    private Reply reopen(long id, int rating, String token) throws Exception {
        return send(HttpMethod.POST, "/api/grievances/" + id + "/reopen", token,
                Map.of("reason", "The problem came back", "rating", rating));
    }

    private Reply transfer(long id, String departmentCode, String token) throws Exception {
        long departmentId = 0;
        for (JsonNode department : get("/api/departments", token).data()) {
            if (departmentCode.equals(department.path("code").asText())) {
                departmentId = department.path("id").asLong();
            }
        }
        return send(HttpMethod.POST, "/api/gro/grievances/" + id + "/transfer", token,
                Map.of("departmentId", departmentId, "reason", "This belongs to another department"));
    }

    private String newEmail() {
        return "citizen-" + UUID.randomUUID() + "@example.com";
    }

    private Reply register(String email) throws Exception {
        return send(HttpMethod.POST, "/api/auth/register", null, Map.of(
                "name", "Test Citizen", "email", email, "password", "citizen-password", "phoneNumber", "9000000000"));
    }

    private Reply login(String email, String password) throws Exception {
        return send(HttpMethod.POST, "/api/auth/login", null, Map.of("email", email, "password", password));
    }

    private String registerCitizen() throws Exception {
        Reply reply = register(newEmail());
        assertEquals(201, reply.status());
        return reply.data().path("token").asText();
    }

    private String signIn(String officerEmail) throws Exception {
        Reply reply = send(HttpMethod.POST, "/api/auth/login", null,
                Map.of("email", officerEmail, "password", OFFICER_PASSWORD));
        assertEquals(200, reply.status());
        return reply.data().path("token").asText();
    }

    private JsonNode fileComplaint(String token, String category) throws Exception {
        return fileComplaint(token, category, "No water since Monday");
    }

    private JsonNode fileComplaint(String token, String category, String subject) throws Exception {
        Reply reply = send(HttpMethod.POST, "/api/grievances", token, Map.of(
                "subject", subject,
                "description", "There has been no water supply on our street since Monday morning.",
                "category", category));
        assertEquals(201, reply.status());
        return reply.data();
    }

    private Reply updateStatus(long id, String status, String token) throws Exception {
        return send(HttpMethod.PATCH, "/api/gro/grievances/" + id + "/status", token,
                Map.of("status", status, "remarks", "Checked on site", "actionTaken", "Inspection"));
    }

    private Reply rate(long id, int rating, String token) throws Exception {
        return send(HttpMethod.POST, "/api/grievances/" + id + "/feedback", token, Map.of("rating", rating));
    }

    private Reply get(String path, String token) throws Exception {
        return send(HttpMethod.GET, path, token, null);
    }

    private Reply send(HttpMethod method, String path, String token, Object body) throws Exception {
        MockHttpServletRequestBuilder request = request(method, path);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        var response = mockMvc.perform(request).andReturn().getResponse();
        String json = response.getContentAsString();
        return new Reply(response.getStatus(),
                json.isBlank() ? objectMapper.createObjectNode() : objectMapper.readTree(json));
    }

    private boolean contains(JsonNode complaints, String trackingId) {
        return StreamSupport.stream(complaints.spliterator(), false)
                .anyMatch(complaint -> trackingId.equals(complaint.path("trackingId").asText()));
    }
}
