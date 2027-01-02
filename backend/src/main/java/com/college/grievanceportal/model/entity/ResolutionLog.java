package com.college.grievanceportal.model.entity;

import java.time.Instant;

import com.college.grievanceportal.model.enums.HistoryEvent;
import com.college.grievanceportal.model.enums.Status;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Represents one step in the history of a specific Grievance.
 * Maintains an audit trail of the steps taken to resolve the issue.
 */
@Entity
@Table(name = "resolution_logs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ResolutionLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "grievance_id", nullable = false)
    private Grievance grievance;

    /** The officer who did this, or null when the citizen did. */
    @ManyToOne
    @JoinColumn(name = "gro_id")
    private User gro;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private HistoryEvent event;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 20)
    private Status fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", length = 20)
    private Status toStatus;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String remarks;

    @Column(name = "action_taken", nullable = false)
    private String actionTaken;

    @Column(name = "logged_at", nullable = false, updatable = false)
    private Instant loggedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Grievance getGrievance() { return grievance; }
    public void setGrievance(Grievance grievance) { this.grievance = grievance; }
    public User getGro() { return gro; }
    public void setGro(User gro) { this.gro = gro; }
    public HistoryEvent getEvent() { return event; }
    public void setEvent(HistoryEvent event) { this.event = event; }
    public Status getFromStatus() { return fromStatus; }
    public void setFromStatus(Status fromStatus) { this.fromStatus = fromStatus; }
    public Status getToStatus() { return toStatus; }
    public void setToStatus(Status toStatus) { this.toStatus = toStatus; }
    public String getRemarks() { return remarks; }
    public void setRemarks(String remarks) { this.remarks = remarks; }
    public String getActionTaken() { return actionTaken; }
    public void setActionTaken(String actionTaken) { this.actionTaken = actionTaken; }
    public Instant getLoggedAt() { return loggedAt; }
    public void setLoggedAt(Instant loggedAt) { this.loggedAt = loggedAt; }

    @PrePersist
    protected void onCreate() {
        loggedAt = Instant.now();
    }
}