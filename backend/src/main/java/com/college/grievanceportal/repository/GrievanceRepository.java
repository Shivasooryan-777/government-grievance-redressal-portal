package com.college.grievanceportal.repository;

import com.college.grievanceportal.model.entity.Grievance;
import com.college.grievanceportal.model.enums.Status;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Repository interface for Grievance entity operations.
 */
@Repository
public interface GrievanceRepository extends JpaRepository<Grievance, Long> {
    List<Grievance> findByCitizenId(Long citizenId);
    List<Grievance> findByDepartmentIdAndStatusIn(Long departmentId, List<Status> statuses);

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