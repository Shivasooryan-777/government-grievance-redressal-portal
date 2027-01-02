package com.college.grievanceportal.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.college.grievanceportal.dto.FeedbackRequestDto;
import com.college.grievanceportal.dto.FeedbackResponseDto;
import com.college.grievanceportal.dto.GrievanceRequestDto;
import com.college.grievanceportal.dto.GrievanceResponseDto;
import com.college.grievanceportal.dto.GrievanceTrackingResponseDto;
import com.college.grievanceportal.dto.HistoryEntryDto;
import com.college.grievanceportal.dto.ResolutionLogResponseDto;
import com.college.grievanceportal.exception.ResourceNotFoundException;
import com.college.grievanceportal.model.entity.Department;
import com.college.grievanceportal.model.entity.Feedback;
import com.college.grievanceportal.model.entity.Grievance;
import com.college.grievanceportal.model.entity.ResolutionLog;
import com.college.grievanceportal.model.entity.User;
import com.college.grievanceportal.model.enums.HistoryEvent;
import com.college.grievanceportal.model.enums.Priority;
import com.college.grievanceportal.model.enums.Status;
import com.college.grievanceportal.repository.DepartmentRepository;
import com.college.grievanceportal.repository.FeedbackRepository;
import com.college.grievanceportal.repository.GrievanceRepository;
import com.college.grievanceportal.repository.ResolutionLogRepository;
import com.college.grievanceportal.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * Service managing core grievance workflows including submission, department queuing,
 * status transitions by GROs, feedback recording, resolution appeals, and email notifications.
 */
@Service
@RequiredArgsConstructor
public class GrievanceService {

    private static final String PLACEHOLDER_DEPARTMENT = "General Administration";

    private final GrievanceRepository grievanceRepository;
    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final ResolutionLogRepository resolutionLogRepository;
    private final FeedbackRepository feedbackRepository;
    private final NotificationService notificationService;

    /**
     * Files a complaint. Sending the same complaint twice in quick succession (for example by
     * double-clicking) returns the one already filed instead of creating a second.
     */
    @Transactional
    public GrievanceResponseDto createGrievance(GrievanceRequestDto dto, Long citizenId) {
        // Locking the citizen makes simultaneous submissions wait, so the duplicate check is reliable
        User citizen = userRepository.findByIdForUpdate(citizenId)
                .orElseThrow(() -> new IllegalArgumentException("Citizen not found"));
        Department department = resolveDepartment(dto.getCategory());
        Instant now = now();

        Optional<Grievance> justFiled = grievanceRepository
                .findFirstByCitizenIdAndDepartmentIdAndSubjectAndDescriptionAndCreatedAtAfterOrderByIdDesc(
                        citizenId, department.getId(), dto.getSubject(), dto.getDescription(),
                        now.minus(GrievanceRules.DUPLICATE_WINDOW));
        if (justFiled.isPresent()) {
            return mapToResponse(justFiled.get());
        }

        Grievance grievance = new Grievance();
        grievance.setTrackingId(generateTrackingId());
        grievance.setSubject(dto.getSubject());
        grievance.setDescription(dto.getDescription());
        grievance.setStatus(Status.PENDING);
        grievance.setPriority(Priority.MEDIUM);  // Officers can raise it; citizens do not choose it
        grievance.setCitizen(citizen);
        grievance.setDepartment(department);
        grievance.setCreatedAt(now);
        grievance.setDueAt(now.plus(GrievanceRules.RESOLUTION_TARGET));

        return mapToResponse(grievanceRepository.save(grievance));
    }

    /** The citizen's own complaints, newest first. */
    @Transactional(readOnly = true)
    public Page<GrievanceResponseDto> getGrievancesForCitizen(Long citizenId, Pageable pageable) {
        return mapToResponses(grievanceRepository.findByCitizenIdOrderByCreatedAtDescIdDesc(citizenId, pageable));
    }

    @Transactional(readOnly = true)
    public GrievanceResponseDto getGrievanceForCitizen(Long grievanceId, Long citizenId) {
        Grievance grievance = findGrievance(grievanceId);
        if (!grievance.getCitizen().getId().equals(citizenId)) {
            throw new AccessDeniedException("You can only view your own grievances");
        }
        return mapToResponse(grievance);
    }

    /**
     * Fetches the open complaints of the authenticated GRO's own department:
     * overdue first, then highest priority, then the longest-waiting.
     */
    @Transactional(readOnly = true)
    public Page<GrievanceResponseDto> getQueueForGro(String groIdentifier, Pageable pageable) {
        User gro = findGro(groIdentifier);
        if (gro.getDepartment() == null) {
            throw new IllegalArgumentException("GRO has no department assigned");
        }
        return mapToResponses(grievanceRepository.findQueue(
                gro.getDepartment().getId(), List.of(Status.PENDING, Status.IN_PROGRESS), now(), pageable));
    }

    /** One complaint of the officer's own department, open or closed. */
    @Transactional(readOnly = true)
    public GrievanceResponseDto getGrievanceForGro(Long grievanceId, String groIdentifier) {
        Grievance grievance = findGrievance(grievanceId);
        requireSameDepartment(grievance, findGro(groIdentifier));
        return mapToResponse(grievance);
    }

    /**
     * Updates the status of a grievance, or adds a note to one that is already in progress.
     * The GRO identity comes from the security context, never from the client.
     */
    @Transactional
    public GrievanceResponseDto updateStatus(
            Long grievanceId, String newStatus, String remarks, String actionTaken, String groIdentifier) {
        Grievance grievance = findGrievance(grievanceId);
        User gro = findGro(groIdentifier);
        requireSameDepartment(grievance, gro);

        Status oldStatus = grievance.getStatus();
        Status status = parseStatus(newStatus);
        boolean hasRemarks = remarks != null && !remarks.isBlank();
        boolean hasAction = actionTaken != null && !actionTaken.isBlank();
        boolean isNote = status == oldStatus && status == Status.IN_PROGRESS;

        if (isNote) {
            if (!hasRemarks && !hasAction) {
                throw new IllegalArgumentException("This complaint is already in progress. Write a note to add an update");
            }
        } else if (!oldStatus.canOfficerChangeTo(status)) {
            throw new IllegalArgumentException(
                    "A complaint that is " + label(oldStatus) + " cannot be changed to " + label(status));
        }
        if (status == Status.REJECTED && !hasRemarks) {
            throw new IllegalArgumentException("Give a reason for rejecting this complaint");
        }

        Instant now = now();
        grievance.setStatus(status);
        grievance.setResolvedAt(status == Status.RESOLVED ? now : null);
        grievance.setUpdatedAt(now);
        addHistory(grievance, gro, isNote ? HistoryEvent.NOTE_ADDED : HistoryEvent.STATUS_CHANGED, oldStatus,
                hasRemarks ? remarks.trim() : "Status changed to " + status,
                hasAction ? actionTaken.trim() : status.name());

        // Flushing here means a clash with another officer stops us before any email is sent
        Grievance savedGrievance = grievanceRepository.saveAndFlush(grievance);

        if (oldStatus != status) {
            notificationService.sendStatusChangeEmail(
                    loadForEmail(savedGrievance), savedGrievance, oldStatus.name(), status.name());
        }

        return mapToResponse(savedGrievance);
    }

    /**
     * Sends an open complaint to another department. The due date does not change,
     * so a transfer never hides how long the citizen has been waiting.
     */
    @Transactional
    public GrievanceResponseDto transfer(Long grievanceId, Long departmentId, String reason, String groIdentifier) {
        Grievance grievance = findGrievance(grievanceId);
        User gro = findGro(groIdentifier);
        requireSameDepartment(grievance, gro);
        requireOpen(grievance, "transferred");

        Department from = grievance.getDepartment();
        if (from.getId().equals(departmentId)) {
            throw new IllegalArgumentException("This complaint is already with " + from.getName());
        }
        Department to = departmentRepository.findById(departmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found with id: " + departmentId));

        grievance.setDepartment(to);
        grievance.setUpdatedAt(now());
        addHistory(grievance, gro, HistoryEvent.TRANSFERRED, grievance.getStatus(), reason.trim(),
                "Transferred from " + from.getName() + " to " + to.getName());

        return mapToResponse(grievanceRepository.saveAndFlush(grievance));
    }

    /**
     * Raises the priority of an open complaint. Priority is never lowered,
     * which also keeps reopened complaints at HIGH.
     */
    @Transactional
    public GrievanceResponseDto raisePriority(Long grievanceId, Priority priority, String groIdentifier) {
        Grievance grievance = findGrievance(grievanceId);
        User gro = findGro(groIdentifier);
        requireSameDepartment(grievance, gro);
        requireOpen(grievance, "given a new priority");

        Priority oldPriority = grievance.getPriority();
        if (priority.compareTo(oldPriority) <= 0) {
            throw new IllegalArgumentException("Priority is already " + oldPriority + " and can only be raised");
        }

        grievance.setPriority(priority);
        grievance.setUpdatedAt(now());
        String change = "Priority raised from " + oldPriority + " to " + priority;
        addHistory(grievance, gro, HistoryEvent.PRIORITY_RAISED, grievance.getStatus(), change, change);

        return mapToResponse(grievanceRepository.saveAndFlush(grievance));
    }

    /**
     * Rates the current resolution. Each resolution can be rated once, so a complaint that was
     * reopened and resolved again can be rated again.
     */
    @Transactional
    public GrievanceResponseDto submitFeedback(Long grievanceId, FeedbackRequestDto dto, Long citizenId) {
        Grievance grievance = findGrievance(grievanceId);

        if (!grievance.getCitizen().getId().equals(citizenId)) {
            throw new AccessDeniedException("You can only review your own grievances");
        }
        if (grievance.getStatus() != Status.RESOLVED) {
            throw new IllegalArgumentException("Feedback can only be submitted for resolved grievances");
        }
        if (currentFeedback(grievance).isPresent()) {
            throw new IllegalArgumentException("Feedback has already been submitted for this grievance");
        }

        feedbackRepository.saveAndFlush(newFeedback(grievance, dto.getRating(), dto.getComment()));
        return mapToResponse(grievance);
    }

    /**
     * Reopens a resolved complaint in one step, rating it first if the citizen has not done so.
     */
    @Transactional
    public GrievanceResponseDto reopen(Long grievanceId, String reason, Integer rating, Long citizenId) {
        Grievance grievance = findGrievance(grievanceId);
        if (!grievance.getCitizen().getId().equals(citizenId)) {
            throw new AccessDeniedException("You can only reopen your own grievances");
        }
        requireReopenable(grievance);

        Feedback feedback = currentFeedback(grievance).orElseGet(() -> {
            if (rating == null) {
                throw new IllegalArgumentException("Rate how this complaint was handled before reopening it");
            }
            return newFeedback(grievance, rating, null);
        });
        return applyReopen(grievance, feedback, reason);
    }

    /**
     * Resolves the authenticated GRO from the JWT identity and verifies
     * the user actually holds the GRO role in the database.
     */
    private User findGro(String identifier) {
        Optional<User> byEmail = userRepository.findByEmail(identifier);
        User user;
        if (byEmail.isPresent()) {
            user = byEmail.get();
        } else {
            try {
                user = userRepository.findById(Long.valueOf(identifier))
                        .orElseThrow(() -> new IllegalArgumentException("GRO user not found"));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("GRO user not found");
            }
        }

        // SECURITY: enforce GRO role against the database, not the token claims
        if (!"GRO".equals(user.getRole().name())) {
            throw new AccessDeniedException("GRO role required");
        }
        return user;
    }

    /**
     * Resolves the target Department from the citizen's selected category.
     * Maps frontend categories (water, electricity, roads, sanitation) to their respective seeded departments.
     * Uses "General Administration" if no category is given.
     */
    private Department resolveDepartment(String category) {
        if (category == null || category.trim().isBlank()) {
            return getPlaceholderDepartment();
        }
        String cat = category.trim().toLowerCase(Locale.ROOT);
        String deptName;
        switch (cat) {
            case "water":
            case "water supply & sanitation":
                deptName = "Water Supply & Sanitation";
                break;
            case "electricity":
                deptName = "Electricity";
                break;
            case "roads":
            case "roads & infrastructure":
                deptName = "Roads & Infrastructure";
                break;
            case "sanitation":
            case "health":
            case "public health & sanitation":
                deptName = "Public Health & Sanitation";
                break;
            case "general":
            case "general administration":
                deptName = PLACEHOLDER_DEPARTMENT;
                break;
            default:
                throw new IllegalArgumentException("Unknown category: " + category.trim());
        }
        return departmentRepository.findByName(deptName)
                .orElseGet(this::getPlaceholderDepartment);
    }

    /**
     * Returns the "General Administration" fallback department,
     * creating it on first use if not yet seeded. Satisfies the NOT NULL constraint
     * until real AI classification arrives in Phase 3.
     */
    private Department getPlaceholderDepartment() {
        return departmentRepository.findByName(PLACEHOLDER_DEPARTMENT)
                .orElseGet(() -> {
                    Department placeholder = new Department();
                    placeholder.setName(PLACEHOLDER_DEPARTMENT);
                    placeholder.setCode("GEN_ADMIN");
                    placeholder.setDescription("General municipal administration and unassigned grievances");
                    return departmentRepository.save(placeholder);
                });
    }

    /**
     * Looks up a grievance by its unique tracking ID and converts it into a non-sensitive
     * tracking DTO suitable for unauthenticated public status checks.
     *
     * @param trackingId the grievance tracking identifier (e.g. GRV-XXXXXXXX)
     * @return non-sensitive tracking DTO with status, department, and timestamp fields
     */
    @Transactional(readOnly = true)
    public GrievanceTrackingResponseDto trackGrievance(String trackingId) {
        if (trackingId == null || trackingId.trim().isBlank()) {
            throw new IllegalArgumentException("Tracking ID cannot be empty");
        }

        String normalizedId = trackingId.trim().toUpperCase(Locale.ROOT);
        Grievance grievance = grievanceRepository.findByTrackingId(normalizedId)
                .orElseThrow(() -> new ResourceNotFoundException("Grievance not found with tracking ID: " + normalizedId));

        return GrievanceTrackingResponseDto.builder()
                .trackingId(grievance.getTrackingId())
                .status(grievance.getStatus())
                .priority(grievance.getPriority())
                .departmentName(grievance.getDepartment() != null ? grievance.getDepartment().getName() : "Unassigned")
                .createdAt(grievance.getCreatedAt())
                .updatedAt(grievance.getUpdatedAt())
                .build();
    }

    /**
     * Reopens a complaint through its existing feedback record. Follows the same rules as
     * {@link #reopen}; kept for clients that rate and reopen in two separate steps.
     *
     * @param feedbackId ID of the Feedback record being appealed
     * @param reason     reason explanation provided by the citizen
     * @param citizenId  ID of the authenticated citizen
     * @return updated GrievanceResponseDto reflecting the reopened status and HIGH priority
     */
    @Transactional
    public GrievanceResponseDto raiseAppeal(Long feedbackId, String reason, Long citizenId) {
        Feedback feedback = feedbackRepository.findById(feedbackId)
                .orElseThrow(() -> new ResourceNotFoundException("Feedback not found with id: " + feedbackId));

        Grievance grievance = feedback.getGrievance();

        // Security check: Only the citizen who submitted the grievance can appeal
        if (!grievance.getCitizen().getId().equals(citizenId)) {
            throw new AccessDeniedException("You can only appeal grievances you submitted");
        }
        if (Boolean.TRUE.equals(feedback.getIsAppealed())) {
            throw new IllegalArgumentException("This feedback has already been appealed");
        }
        requireReopenable(grievance);
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Appeal reason cannot be empty");
        }

        return applyReopen(grievance, feedback, reason);
    }

    private void requireReopenable(Grievance grievance) {
        if (grievance.getStatus() != Status.RESOLVED) {
            throw new IllegalArgumentException("Only resolved grievances can be reopened");
        }
        if (grievance.getReopenCount() >= GrievanceRules.MAX_REOPENS) {
            throw new IllegalArgumentException("This complaint has already been reopened "
                    + GrievanceRules.MAX_REOPENS + " times. Please file a new complaint");
        }
        if (!GrievanceRules.canReopen(grievance, now())) {
            throw new IllegalArgumentException("A complaint can only be reopened within "
                    + GrievanceRules.REOPEN_WINDOW.toDays() + " days of being resolved. Please file a new complaint");
        }
    }

    private GrievanceResponseDto applyReopen(Grievance grievance, Feedback feedback, String reason) {
        Instant now = now();
        feedback.setIsAppealed(true);
        feedback.setAppealReason(reason.trim());
        feedbackRepository.save(feedback);

        addHistory(grievance, null, HistoryEvent.REOPENED, Status.RESOLVED, Status.IN_PROGRESS,
                reason.trim(), "Reopened by citizen");
        grievance.setStatus(Status.IN_PROGRESS);
        grievance.setPriority(Priority.HIGH);
        grievance.setReopenCount(grievance.getReopenCount() + 1);
        grievance.setResolvedAt(null);
        grievance.setDueAt(now.plus(GrievanceRules.RESOLUTION_TARGET));
        grievance.setUpdatedAt(now);
        Grievance updatedGrievance = grievanceRepository.saveAndFlush(grievance);

        User citizen = loadForEmail(updatedGrievance);
        notificationService.sendStatusChangeEmail(
                citizen, updatedGrievance, Status.RESOLVED.name(), Status.IN_PROGRESS.name());
        notificationService.sendAppealConfirmationEmail(citizen, updatedGrievance);

        return mapToResponse(updatedGrievance);
    }

    /** The current time in the precision PostgreSQL stores, so a saved time never differs from the one returned. */
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    private Grievance findGrievance(Long grievanceId) {
        return grievanceRepository.findById(grievanceId)
                .orElseThrow(() -> new ResourceNotFoundException("Grievance not found with id: " + grievanceId));
    }

    private void requireSameDepartment(Grievance grievance, User gro) {
        if (grievance.getDepartment() == null || gro.getDepartment() == null
                || !grievance.getDepartment().getId().equals(gro.getDepartment().getId())) {
            throw new AccessDeniedException("GRO does not belong to the grievance's department");
        }
    }

    private void requireOpen(Grievance grievance, String action) {
        if (!grievance.getStatus().isOpen()) {
            throw new IllegalArgumentException(
                    "A complaint that is " + label(grievance.getStatus()) + " cannot be " + action);
        }
    }

    private Status parseStatus(String value) {
        try {
            return Status.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Invalid status value: " + value);
        }
    }

    private String label(Status status) {
        return status.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    /** The rating for the latest resolution, if the citizen has given one. */
    private Optional<Feedback> currentFeedback(Grievance grievance) {
        return feedbackRepository.findByGrievanceIdAndRoundNumber(grievance.getId(), grievance.getReopenCount());
    }

    private Feedback newFeedback(Grievance grievance, Integer rating, String comment) {
        Feedback feedback = new Feedback();
        feedback.setGrievance(grievance);
        feedback.setRoundNumber(grievance.getReopenCount());
        feedback.setRating(rating);
        feedback.setComment(comment);
        feedback.setIsAppealed(false);
        return feedback;
    }

    /** Records an officer's step that left the complaint in its current status. */
    private void addHistory(Grievance grievance, User gro, HistoryEvent event, Status fromStatus,
            String remarks, String actionTaken) {
        addHistory(grievance, gro, event, fromStatus, grievance.getStatus(), remarks, actionTaken);
    }

    private void addHistory(Grievance grievance, User gro, HistoryEvent event, Status fromStatus, Status toStatus,
            String remarks, String actionTaken) {
        ResolutionLog log = new ResolutionLog();
        log.setGrievance(grievance);
        log.setGro(gro);
        log.setEvent(event);
        log.setFromStatus(fromStatus);
        log.setToStatus(toStatus);
        log.setRemarks(remarks);
        log.setActionTaken(actionTaken);
        resolutionLogRepository.save(log);
    }

    /** Loads the details the email needs while the database session is still open. */
    private User loadForEmail(Grievance grievance) {
        User citizen = grievance.getCitizen();
        if (citizen != null) {
            citizen.getName();
            citizen.getEmail();
        }
        if (grievance.getDepartment() != null) {
            grievance.getDepartment().getName();
        }
        return citizen;
    }

    private String generateTrackingId() {
        String trackingId;
        do {
            trackingId = "GRV-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        } while (grievanceRepository.existsByTrackingId(trackingId));
        return trackingId;
    }

    private GrievanceResponseDto mapToResponse(Grievance grievance) {
        return mapToResponses(new PageImpl<>(List.of(grievance))).getContent().get(0);
    }

    /** Loads the history and ratings of all the given complaints together, not one complaint at a time. */
    private Page<GrievanceResponseDto> mapToResponses(Page<Grievance> grievances) {
        if (!grievances.hasContent()) {
            return grievances.map(g -> mapToResponse(g, List.of(), List.of()));
        }
        List<Long> ids = grievances.stream().map(Grievance::getId).toList();
        Map<Long, List<ResolutionLog>> logs = resolutionLogRepository
                .findByGrievanceIdInOrderByLoggedAtAscIdAsc(ids).stream()
                .collect(Collectors.groupingBy(log -> log.getGrievance().getId()));
        Map<Long, List<Feedback>> feedbacks = feedbackRepository
                .findByGrievanceIdInOrderByRoundNumberAsc(ids).stream()
                .collect(Collectors.groupingBy(feedback -> feedback.getGrievance().getId()));
        return grievances.map(g -> mapToResponse(g,
                logs.getOrDefault(g.getId(), List.of()), feedbacks.getOrDefault(g.getId(), List.of())));
    }

    private GrievanceResponseDto mapToResponse(Grievance g, List<ResolutionLog> logs, List<Feedback> feedbacks) {
        Instant now = now();
        Feedback feedback = feedbackToShow(g, feedbacks);

        return GrievanceResponseDto.builder()
                .id(g.getId())
                .trackingId(g.getTrackingId())
                .subject(g.getSubject())
                .description(g.getDescription())
                .status(g.getStatus())
                .priority(g.getPriority())
                .departmentName(g.getDepartment() != null ? g.getDepartment().getName() : "Unassigned")
                .isAppealed(g.getReopenCount() > 0 && g.getStatus().isOpen())
                .createdAt(g.getCreatedAt())
                .updatedAt(g.getUpdatedAt())
                .resolvedAt(g.getResolvedAt())
                .dueAt(g.getDueAt())
                .overdue(GrievanceRules.isOverdue(g, now))
                .reopenCount(g.getReopenCount())
                .canReopen(GrievanceRules.canReopen(g, now))
                .reopenUntil(GrievanceRules.reopenUntil(g))
                .resolutionLogs(logs.stream()
                    .filter(log -> log.getGro() != null)
                    .map(log -> ResolutionLogResponseDto.builder()
                        .id(log.getId())
                        .remarks(log.getRemarks())
                        .actionTaken(log.getActionTaken())
                        .groEmail(log.getGro().getEmail())
                        .loggedAt(log.getLoggedAt())
                        .build())
                    .toList())
                .history(history(g, logs))
                .feedback(feedback == null ? null : FeedbackResponseDto.builder()
                        .id(feedback.getId())
                        .rating(feedback.getRating())
                        .comment(feedback.getComment())
                        .appealed(feedback.getIsAppealed())
                        .appealReason(feedback.getAppealReason())
                        .submittedAt(feedback.getSubmittedAt())
                        .build())
                .build();
    }

    /**
     * While a complaint is resolved, only the rating for that resolution counts, so the citizen can
     * rate a second resolution. At any other time the latest rating explains why it was reopened.
     */
    private Feedback feedbackToShow(Grievance grievance, List<Feedback> feedbacks) {
        if (feedbacks.isEmpty()) {
            return null;
        }
        Feedback latest = feedbacks.get(feedbacks.size() - 1);
        boolean isForThisResolution = latest.getRoundNumber() == grievance.getReopenCount();
        return grievance.getStatus() == Status.RESOLVED && !isForThisResolution ? null : latest;
    }

    private List<HistoryEntryDto> history(Grievance grievance, List<ResolutionLog> logs) {
        HistoryEntryDto filed = new HistoryEntryDto(
                HistoryEvent.FILED, null, Status.PENDING, null, null, "CITIZEN", grievance.getCreatedAt());
        return Stream.concat(Stream.of(filed), logs.stream().map(log -> new HistoryEntryDto(
                log.getEvent(), log.getFromStatus(), log.getToStatus(), log.getRemarks(), log.getActionTaken(),
                log.getGro() == null ? "CITIZEN" : "OFFICER", log.getLoggedAt()))).toList();
    }
}
