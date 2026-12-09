package com.donga.qlhotro.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.donga.qlhotro.entity.SupportRequest;
import com.donga.qlhotro.enums.Priority;
import com.donga.qlhotro.enums.RequestStatus;

@Repository
public interface SupportRequestRepository extends JpaRepository<SupportRequest, Long> {

    @Override
    @EntityGraph(attributePaths = {"category", "requester", "room", "device"})
    List<SupportRequest> findAll();

    @Override
    @EntityGraph(attributePaths = {"category", "requester", "room", "device"})
    Optional<SupportRequest> findById(Long id);

    Optional<SupportRequest> findByRequestCode(String requestCode);

    @EntityGraph(attributePaths = {"category", "requester", "room", "device"})
    List<SupportRequest> findByRequesterId(Long requesterId);

    @EntityGraph(attributePaths = {"category", "requester", "room", "device"})
    List<SupportRequest> findByStatus(RequestStatus status);

    @EntityGraph(attributePaths = {"category", "requester", "room", "device"})
    List<SupportRequest> findByPriority(Priority priority);

    @EntityGraph(attributePaths = {"category", "requester", "room", "device"})
    List<SupportRequest> findByStatusNotIn(Collection<RequestStatus> statuses);

    long countByStatus(RequestStatus status);

    @EntityGraph(attributePaths = {"category", "requester", "room", "device"})
    @Query("SELECT s FROM SupportRequest s WHERE LOWER(s.requestCode) LIKE LOWER(CONCAT('%', :keyword, '%')) OR LOWER(s.title) LIKE LOWER(CONCAT('%', :keyword, '%')) OR LOWER(s.description) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    List<SupportRequest> searchByKeyword(@Param("keyword") String keyword);

    @EntityGraph(attributePaths = {"category", "requester", "room", "device"})
    @Query("""
        SELECT s FROM SupportRequest s
        WHERE (:requesterId IS NULL OR s.requester.id = :requesterId)
          AND (:status IS NULL OR s.status = :status)
          AND (:priority IS NULL OR s.priority = :priority)
          AND (:keyword IS NULL OR :keyword = '' OR
               LOWER(s.requestCode) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
               LOWER(s.title) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
               LOWER(s.description) LIKE LOWER(CONCAT('%', :keyword, '%')))
        """)
    Page<SupportRequest> findWithFilters(
            @Param("requesterId") Long requesterId,
            @Param("status") RequestStatus status,
            @Param("priority") Priority priority,
            @Param("keyword") String keyword,
            Pageable pageable);

    @EntityGraph(attributePaths = {"category", "requester", "room", "device"})
    @Query("""
        SELECT s FROM SupportRequest s
        WHERE s.id IN :ids
          AND (:status IS NULL OR s.status = :status)
          AND (:priority IS NULL OR s.priority = :priority)
          AND (:keyword IS NULL OR :keyword = '' OR
               LOWER(s.requestCode) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
               LOWER(s.title) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
               LOWER(s.description) LIKE LOWER(CONCAT('%', :keyword, '%')))
        """)
    Page<SupportRequest> findByIdsWithFilters(
            @Param("ids") Collection<Long> ids,
            @Param("status") RequestStatus status,
            @Param("priority") Priority priority,
            @Param("keyword") String keyword,
            Pageable pageable);
}
