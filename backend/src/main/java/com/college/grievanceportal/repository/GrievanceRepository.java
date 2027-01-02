package com.college.grievanceportal.repository;

import com.college.grievanceportal.model.entity.Grievance;
import com.college.grievanceportal.model.enums.Status;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Repository interface for Grievance entity operations.
 */
@Repository
public interface GrievanceRepository extends JpaRepository<Grievance, Long> {

    /** A citizen's complaints, newest first. */
    @EntityGraph(attributePaths = "department")
    Page<Grievance> findByCitizenIdOrderByCreatedAtDescIdDesc(Long citizenId, Pageable pageable);

    /** An officer's queue: overdue first, then highest priority, then the longest-waiting. */
    @EntityGraph(attributePaths = "department")
    @Query("""
            select g from Grievance g
            where g.department.id = :departmentId and g.status in :statuses
            order by
                case when g.dueAt < :now then 0 else 1 end,
                case when g.priority = com.college.grievanceportal.model.enums.Priority.HIGH then 0
                     when g.priority = com.college.grievanceportal.model.enums.Priority.MEDIUM then 1
                     else 2 end,
                g.createdAt,
                g.id
            """)
    Page<Grievance> findQueue(
            @Param("departmentId") Long departmentId,
            @Param("statuses") List<Status> statuses,
            @Param("now") Instant now,
            Pageable pageable);

    /**
     * Finds a grievance by its unique public tracking ID.
     *
     * @param trackingId unique tracking identifier (e.g. GRV-XXXXXXXX)
     * @return Optional containing the Grievance if found, or empty
     */
    Optional<Grievance> findByTrackingId(String trackingId);

    boolean existsByTrackingId(String trackingId);

    /** Finds an identical complaint by the same citizen filed after the given time. */
    Optional<Grievance> findFirstByCitizenIdAndDepartmentIdAndSubjectAndDescriptionAndCreatedAtAfterOrderByIdDesc(
            Long citizenId, Long departmentId, String subject, String description, Instant createdAfter);
}