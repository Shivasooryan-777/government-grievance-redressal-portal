package com.college.grievanceportal.repository;

import com.college.grievanceportal.model.entity.ResolutionLog;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Repository interface for ResolutionLog entity operations.
 */
@Repository
public interface ResolutionLogRepository extends JpaRepository<ResolutionLog, Long> {
    /** The history of several complaints at once, together with the officers in it. */
    @EntityGraph(attributePaths = "gro")
    List<ResolutionLog> findByGrievanceIdInOrderByLoggedAtAscIdAsc(List<Long> grievanceIds);
}