package com.fundcompass.program.repository;

import com.fundcompass.program.domain.ExtractionStatus;
import com.fundcompass.program.domain.ProgramEligibility;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ProgramEligibilityRepository extends JpaRepository<ProgramEligibility, Long> {

    Optional<ProgramEligibility> findByProgramId(Long programId);

    long countByStatus(ExtractionStatus status);

    /** 나이 조건을 뽑기 전에 저장된 성공 행 */
    @Query(value = """
            SELECT * FROM program_eligibility
            WHERE status = 'EXTRACTED' AND method = 'LLM_DOCUMENT' AND extraction -> 'age' IS NULL
            """, nativeQuery = true)
    List<ProgramEligibility> findWithoutAge();
}
