package com.fundcompass.program.embedding;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * {@code program_embedding} 접근. <b>JPA 엔티티로 매핑하지 않는다.</b>
 * Hibernate는 {@code vector} 타입을 모르고, 여기서 필요한 것은 저장과 거리 계산뿐이라
 * JdbcTemplate으로 SQL을 그대로 쓰는 편이 단순하다. ({@code ddl-auto: validate}는
 * 매핑되지 않은 테이블을 검사하지 않는다)
 */
@Repository
@RequiredArgsConstructor
public class ProgramEmbeddingRepository {

    private final JdbcTemplate jdbcTemplate;

    /** 공고별로 이미 임베딩한 내용의 해시. 바뀐 공고만 다시 계산하는 데 쓴다 */
    public Map<Long, String> findContentHashes() {
        Map<Long, String> hashes = new HashMap<>();
        jdbcTemplate.query("SELECT program_id, content_hash FROM program_embedding",
                rs -> {
                    hashes.put(rs.getLong(1), rs.getString(2));
                });
        return hashes;
    }

    public void upsert(long programId, float[] embedding, String modelId, String contentHash) {
        jdbcTemplate.update("""
                INSERT INTO program_embedding (program_id, embedding, model_id, content_hash, embedded_at)
                VALUES (?, ?::vector, ?, ?, ?)
                ON CONFLICT (program_id) DO UPDATE
                   SET embedding = EXCLUDED.embedding,
                       model_id = EXCLUDED.model_id,
                       content_hash = EXCLUDED.content_hash,
                       embedded_at = EXCLUDED.embedded_at
                """,
                programId, toVectorLiteral(embedding), modelId, contentHash,
                Timestamp.valueOf(LocalDateTime.now()));
    }

    /**
     * 주어진 공고들과 질의 벡터의 코사인 유사도(1 - 코사인 거리).
     *
     * <p>후보를 판정 결과로 이미 좁혔으므로 {@code WHERE program_id = ANY(?)}로 그 안에서만 비교한다.
     * 판정과 유사도를 SQL 한 번으로 결합하는 것이 pgvector를 같은 DB에 둔 이유다.
     *
     * @return 임베딩이 있는 공고만 담긴다. 없는 공고는 호출자가 뒤로 보낸다
     */
    public Map<Long, Double> similarities(float[] query, Collection<Long> programIds) {
        Map<Long, Double> result = new HashMap<>();
        if (programIds.isEmpty()) {
            return result;
        }
        jdbcTemplate.query(
                "SELECT program_id, 1 - (embedding <=> ?::vector) FROM program_embedding"
                        + " WHERE program_id = ANY(?)",
                ps -> {
                    ps.setString(1, toVectorLiteral(query));
                    Array ids = ps.getConnection().createArrayOf("bigint", programIds.toArray());
                    ps.setArray(2, ids);
                },
                rs -> {
                    result.put(rs.getLong(1), rs.getDouble(2));
                });
        return result;
    }

    public long count() {
        Long count = jdbcTemplate.queryForObject("SELECT count(*) FROM program_embedding", Long.class);
        return count == null ? 0 : count;
    }

    /** pgvector 텍스트 표현 {@code [0.1,0.2,...]} */
    static String toVectorLiteral(float[] vector) {
        StringBuilder sb = new StringBuilder(vector.length * 10).append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        return sb.append(']').toString();
    }
}
