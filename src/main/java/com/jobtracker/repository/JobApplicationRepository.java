package com.jobtracker.repository;

import com.jobtracker.model.ApplicationStatus;
import com.jobtracker.model.JobApplication;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface JobApplicationRepository extends JpaRepository<JobApplication, Long> {

    List<JobApplication> findAllByOrderByAppliedDateDesc();

    @Query("SELECT j FROM JobApplication j WHERE " +
           "(LOWER(j.company) LIKE LOWER(CONCAT('%',:q,'%')) OR LOWER(j.role) LIKE LOWER(CONCAT('%',:q,'%'))) " +
           "ORDER BY j.appliedDate DESC")
    List<JobApplication> searchByQuery(@Param("q") String query);

    @Query("SELECT j FROM JobApplication j WHERE j.status = :status ORDER BY j.appliedDate DESC")
    List<JobApplication> findByStatus(@Param("status") ApplicationStatus status);

    @Query("SELECT j FROM JobApplication j WHERE " +
           "(LOWER(j.company) LIKE LOWER(CONCAT('%',:q,'%')) OR LOWER(j.role) LIKE LOWER(CONCAT('%',:q,'%'))) " +
           "AND j.status = :status ORDER BY j.appliedDate DESC")
    List<JobApplication> searchByQueryAndStatus(@Param("q") String query, @Param("status") ApplicationStatus status);

    boolean existsByGmailMessageId(String gmailMessageId);

    @Query("SELECT j FROM JobApplication j WHERE j.status = 'APPLIED' AND j.appliedDate <= :cutoff ORDER BY j.appliedDate ASC")
    List<JobApplication> findNeedsFollowUp(@Param("cutoff") LocalDate cutoff);
}
