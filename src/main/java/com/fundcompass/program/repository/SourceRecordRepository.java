package com.fundcompass.program.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.LocalDateTime;

/** 출처 응답 원본 보관. 저장과 조회뿐이라 엔티티로 만들지 않는다 */
@Repository
@RequiredArgsConstructor
public class SourceRecordRepository {

    private final JdbcTemplate jdbcTemplate;

    public void save(long programId, String payload, LocalDateTime fetchedAt) {
        jdbcTemplate.update("""
                INSERT INTO source_record (program_id, payload, fetched_at)
                VALUES (?, ?::jsonb, ?)
                ON CONFLICT (program_id) DO UPDATE
                   SET payload = EXCLUDED.payload, fetched_at = EXCLUDED.fetched_at
                """, programId, payload, Timestamp.valueOf(fetchedAt));
    }
}
