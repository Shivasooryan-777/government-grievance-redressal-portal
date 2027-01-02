package com.college.grievanceportal.dto;

import com.college.grievanceportal.model.enums.Priority;
import com.college.grievanceportal.model.enums.Status;
import lombok.Data;

import java.time.Instant;
import java.util.List;

/**
 * Full response DTO for a Grievance, including tracking ID, status, priority,
 * whether an appeal is active (isAppealed), resolution logs, and feedback.
 */
@Data
public class GrievanceResponseDto {
    private Long id;
    private String trackingId;
    private String subject;
    private String description;
    private Status status;
    private Priority priority;
    private String departmentName;
    private Boolean isAppealed;
    private Instant createdAt;
    private List<ResolutionLogResponseDto> resolutionLogs;
    private FeedbackResponseDto feedback;
    private Instant updatedAt;
    private Instant resolvedAt;
    private Instant dueAt;
    private boolean overdue;
    private int reopenCount;
    private boolean canReopen;
    private Instant reopenUntil;
    private List<HistoryEntryDto> history;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTrackingId() { return trackingId; }
    public void setTrackingId(String trackingId) { this.trackingId = trackingId; }
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public Priority getPriority() { return priority; }
    public void setPriority(Priority priority) { this.priority = priority; }
    public String getDepartmentName() { return departmentName; }
    public void setDepartmentName(String departmentName) { this.departmentName = departmentName; }
    public Boolean getIsAppealed() { return isAppealed; }
    public void setIsAppealed(Boolean isAppealed) { this.isAppealed = isAppealed; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public List<ResolutionLogResponseDto> getResolutionLogs() { return resolutionLogs; }
    public void setResolutionLogs(List<ResolutionLogResponseDto> resolutionLogs) { this.resolutionLogs = resolutionLogs; }
    public FeedbackResponseDto getFeedback() { return feedback; }
    public void setFeedback(FeedbackResponseDto feedback) { this.feedback = feedback; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(Instant resolvedAt) { this.resolvedAt = resolvedAt; }
    public Instant getDueAt() { return dueAt; }
    public void setDueAt(Instant dueAt) { this.dueAt = dueAt; }
    public boolean isOverdue() { return overdue; }
    public void setOverdue(boolean overdue) { this.overdue = overdue; }
    public int getReopenCount() { return reopenCount; }
    public void setReopenCount(int reopenCount) { this.reopenCount = reopenCount; }
    public boolean isCanReopen() { return canReopen; }
    public void setCanReopen(boolean canReopen) { this.canReopen = canReopen; }
    public Instant getReopenUntil() { return reopenUntil; }
    public void setReopenUntil(Instant reopenUntil) { this.reopenUntil = reopenUntil; }
    public List<HistoryEntryDto> getHistory() { return history; }
    public void setHistory(List<HistoryEntryDto> history) { this.history = history; }

    public static Builder builder() { return new Builder(); }
    public static class Builder {
        private final GrievanceResponseDto value = new GrievanceResponseDto();
        public Builder id(Long id) { value.id = id; return this; }
        public Builder trackingId(String trackingId) { value.trackingId = trackingId; return this; }
        public Builder subject(String subject) { value.subject = subject; return this; }
        public Builder description(String description) { value.description = description; return this; }
        public Builder status(Status status) { value.status = status; return this; }
        public Builder priority(Priority priority) { value.priority = priority; return this; }
        public Builder departmentName(String departmentName) { value.departmentName = departmentName; return this; }
        public Builder isAppealed(Boolean isAppealed) { value.isAppealed = isAppealed; return this; }
        public Builder createdAt(Instant createdAt) { value.createdAt = createdAt; return this; }
        public Builder resolutionLogs(List<ResolutionLogResponseDto> logs) { value.resolutionLogs = logs; return this; }
        public Builder feedback(FeedbackResponseDto feedback) { value.feedback = feedback; return this; }
        public Builder updatedAt(Instant updatedAt) { value.updatedAt = updatedAt; return this; }
        public Builder resolvedAt(Instant resolvedAt) { value.resolvedAt = resolvedAt; return this; }
        public Builder dueAt(Instant dueAt) { value.dueAt = dueAt; return this; }
        public Builder overdue(boolean overdue) { value.overdue = overdue; return this; }
        public Builder reopenCount(int reopenCount) { value.reopenCount = reopenCount; return this; }
        public Builder canReopen(boolean canReopen) { value.canReopen = canReopen; return this; }
        public Builder reopenUntil(Instant reopenUntil) { value.reopenUntil = reopenUntil; return this; }
        public Builder history(List<HistoryEntryDto> history) { value.history = history; return this; }
        public GrievanceResponseDto build() { return value; }
    }
}