package com.donga.qlhotro.repository;

import com.donga.qlhotro.entity.RequestAssignment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface RequestAssignmentRepository extends JpaRepository<RequestAssignment, Long> {
    @EntityGraph(attributePaths = {"technician", "assignedBy"})
    List<RequestAssignment> findByRequestId(Long requestId);

    @EntityGraph(attributePaths = {"request", "technician"})
    List<RequestAssignment> findByRequestIdIn(Collection<Long> requestIds);

    @EntityGraph(attributePaths = {"request", "request.category", "request.requester", "request.room", "request.device", "technician", "assignedBy"})
    List<RequestAssignment> findByTechnicianId(Long technicianId);

    Optional<RequestAssignment> findTopByRequestIdOrderByIdDesc(Long requestId);
}
