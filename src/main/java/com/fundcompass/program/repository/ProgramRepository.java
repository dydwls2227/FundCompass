package com.fundcompass.program.repository;

import com.fundcompass.program.domain.Program;
import com.fundcompass.program.domain.ProgramSource;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProgramRepository extends JpaRepository<Program, Long> {
    Optional<Program> findBySourceAndSourceId(ProgramSource source, String sourceId);

    List<Program> findBySourceAndWithdrawnAtIsNull(ProgramSource source);
}
