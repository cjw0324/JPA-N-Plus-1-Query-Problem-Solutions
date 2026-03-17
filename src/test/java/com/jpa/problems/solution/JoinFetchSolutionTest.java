package com.jpa.problems.solution;

import com.jpa.problems.solution.joinfetch.JoinFetchMemberRepository;
import com.jpa.problems.solution.joinfetch.JoinFetchTeamRepository;
import com.jpa.problems.solution.joinfetch.Member;
import com.jpa.problems.solution.joinfetch.Team;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ============================================================
 *  해결책 1: JOIN FETCH
 * ============================================================
 *
 * JPQL에서 JOIN FETCH를 사용해 Team과 Member를 한 번의 JOIN 쿼리로 가져온다.
 *
 * 실행 쿼리:
 *   1번:  SELECT DISTINCT t1_0.id, t1_0.name, m1_0.team_id, m1_0.id, m1_0.name
 *         FROM jf_team t1_0
 *         JOIN jf_member m1_0 ON t1_0.id = m1_0.team_id
 *
 * 핵심:
 *   - Repository에 @Query("SELECT DISTINCT t FROM JfTeam t JOIN FETCH t.members") 선언
 *   - DISTINCT 없으면 JOIN으로 인해 Team 행이 멤버 수만큼 중복됨
 *   - INNER JOIN이므로 members가 없는 Team은 결과에서 제외됨
 *
 * 주의사항:
 *   - 페이징(Pageable) 사용 시 HHH90003004 경고 발생
 *     → "HQL 'DISTINCT' applied to entity result" 경고 및 메모리에서 페이징 처리
 *     → 페이징이 필요하면 @BatchSize 사용 권장
 * ============================================================
 */
@DataJpaTest
@DisplayName("해결책 1: JOIN FETCH")
class JoinFetchSolutionTest {

    @Autowired
    private JoinFetchTeamRepository teamRepository;

    @Autowired
    private JoinFetchMemberRepository memberRepository;

    @PersistenceContext
    private EntityManager em;

    private Statistics stats;

    @BeforeEach
    void setUp() {
        for (int i = 1; i <= 3; i++) {
            Team team = Team.create("팀" + i);
            teamRepository.save(team);
            for (int j = 1; j <= 3; j++) {
                memberRepository.save(Member.create("멤버" + i + "-" + j, team));
            }
        }
        em.flush();
        em.clear();

        SessionFactory sf = em.getEntityManagerFactory().unwrap(SessionFactory.class);
        stats = sf.getStatistics();
        stats.setStatisticsEnabled(true);
        stats.clear();
    }

    @Test
    @DisplayName("JOIN FETCH: 단 1번의 쿼리로 Team과 Member를 함께 조회한다")
    void join_fetch로_N_plus_one_해결() {
        // [1번 쿼리] JOIN FETCH로 Team + Member 한 번에 조회
        // SQL: SELECT DISTINCT ... FROM jf_team JOIN jf_member ON ...
        List<Team> teams = teamRepository.findAllWithMembers();

        // members 접근 → 이미 로딩되어 있으므로 추가 쿼리 없음
        List<String> memberNames = teams.stream()
                .flatMap(team -> team.getMembers().stream())
                .map(Member::getName)
                .collect(Collectors.toList());

        long totalQueryCount = stats.getPrepareStatementCount();
        System.out.println("\n========================================");
        System.out.println("  [JOIN FETCH] 총 실행된 SQL 수: " + totalQueryCount + "번");
        System.out.println("  N+1(4번) → 1번으로 감소!");
        System.out.println("========================================\n");

        assertThat(totalQueryCount).isEqualTo(1); // JOIN으로 한 번에 조회
        assertThat(teams).hasSize(3);
        assertThat(memberNames).hasSize(9);
    }
}