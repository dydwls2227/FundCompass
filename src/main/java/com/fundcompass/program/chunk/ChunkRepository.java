package com.fundcompass.program.chunk;

import com.fundcompass.program.embedding.VectorLiteral;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** {@code program_chunk} 접근. 벡터 연산이 필요해 JPA로 매핑하지 않는다 */
@Repository
@RequiredArgsConstructor
public class ChunkRepository {

    private final JdbcTemplate jdbcTemplate;

    /** 저장할 문단. {@code hash}가 같으면 이미 있는 것이다 */
    public record NewChunk(Long documentId, int seq, String heading, String content,
                           int start, int end, String hash) {}

    public record Pending(long id, String programName, String heading, String content) {}

    /** @param similarity 질문과의 코사인 유사도 */
    public record Hit(long id, long programId, String heading, String content, double similarity) {}

    public Set<String> findHashes(long programId) {
        return new HashSet<>(jdbcTemplate.queryForList(
                "SELECT content_hash FROM program_chunk WHERE program_id = ?", String.class, programId));
    }

    public void insert(long programId, List<NewChunk> chunks) {
        jdbcTemplate.batchUpdate("""
                INSERT INTO program_chunk
                    (program_id, document_id, seq, heading, content, char_start, char_end, content_hash)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (program_id, content_hash) DO NOTHING
                """, chunks, 200, (ps, c) -> {
            ps.setLong(1, programId);
            ps.setObject(2, c.documentId());
            ps.setInt(3, c.seq());
            ps.setString(4, c.heading());
            ps.setString(5, c.content());
            ps.setInt(6, c.start());
            ps.setInt(7, c.end());
            ps.setString(8, c.hash());
        });
    }

    public int deleteMissing(long programId, Collection<String> keepHashes) {
        return jdbcTemplate.update(
                "DELETE FROM program_chunk WHERE program_id = ? AND NOT (content_hash = ANY (?))",
                ps -> {
                    ps.setLong(1, programId);
                    ps.setArray(2, ps.getConnection().createArrayOf("text", keepHashes.toArray()));
                });
    }

    /**
     * 모든 공고의 첫 문단(개요)부터 채운다. 하루 호출 한도에 걸려 중간에 멈춰도
     * 특정 공고만 검색되는 일이 없게 하기 위해서다.
     */
    public List<Pending> findPending(int limit) {
        return jdbcTemplate.query("""
                SELECT c.id, p.name, c.heading, c.content
                  FROM program_chunk c JOIN program p ON p.id = c.program_id
                 WHERE c.embedding IS NULL ORDER BY c.seq, c.program_id LIMIT ?
                """, (rs, i) -> new Pending(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)), limit);
    }

    public List<Pending> findPendingOf(Collection<Long> programIds, int limit) {
        return jdbcTemplate.query("""
                SELECT c.id, p.name, c.heading, c.content
                  FROM program_chunk c JOIN program p ON p.id = c.program_id
                 WHERE c.embedding IS NULL AND c.program_id = ANY (?) ORDER BY c.seq, c.program_id LIMIT ?
                """, ps -> {
            ps.setArray(1, ps.getConnection().createArrayOf("bigint", programIds.toArray()));
            ps.setInt(2, limit);
        }, (rs, i) -> new Pending(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)));
    }

    /** 공고 하나의 문단 전부. 유사도는 0이다 */
    public List<Hit> findAll(long programId) {
        return jdbcTemplate.query("""
                SELECT id, program_id, heading, content FROM program_chunk WHERE program_id = ? ORDER BY seq
                """, (rs, i) -> new Hit(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), 0), programId);
    }

    public int countPending(long programId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM program_chunk WHERE program_id = ? AND embedding IS NULL",
                Integer.class, programId);
        return count == null ? 0 : count;
    }

    public void saveEmbeddings(List<Pending> chunks, List<float[]> vectors, String modelId) {
        for (int i = 0; i < chunks.size(); i++) {
            jdbcTemplate.update("UPDATE program_chunk SET embedding = ?::vector, model_id = ? WHERE id = ?",
                    VectorLiteral.of(vectors.get(i)), modelId, chunks.get(i).id());
        }
    }

    /** 주어진 공고 안에서만 가까운 문단을 찾는다. 후보는 호출자가 판정으로 이미 좁혔다 */
    public List<Hit> search(float[] query, Collection<Long> programIds, int limit) {
        if (programIds.isEmpty()) {
            return List.of();
        }
        String vector = VectorLiteral.of(query);
        return jdbcTemplate.query("""
                SELECT id, program_id, heading, content, 1 - (embedding <=> ?::vector) AS similarity
                  FROM program_chunk
                 WHERE program_id = ANY (?) AND embedding IS NOT NULL
                 ORDER BY embedding <=> ?::vector LIMIT ?
                """, ps -> {
            Array ids = ps.getConnection().createArrayOf("bigint", programIds.toArray());
            ps.setString(1, vector);
            ps.setArray(2, ids);
            ps.setString(3, vector);
            ps.setInt(4, limit);
        }, (rs, i) -> new Hit(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getDouble(5)));
    }
}
