package com.college.grievanceportal.database;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    private static final String OFFICER_PASSWORD = "test-officer-password";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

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

    private String newEmail() {
        return "citizen-" + UUID.randomUUID() + "@example.com";
    }

    private Reply register(String email) throws Exception {
        return send(HttpMethod.POST, "/api/auth/register", null, Map.of(
                "name", "Test Citizen", "email", email, "password", "citizen-password", "phoneNumber", "9000000000"));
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
        Reply reply = send(HttpMethod.POST, "/api/grievances", token, Map.of(
                "subject", "No water since Monday",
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
