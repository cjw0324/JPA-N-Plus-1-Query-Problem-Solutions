package com.jpa.problems.solution;

import com.jpa.problems.solution.entitygraph.EntityGraphMemberRepository;
import com.jpa.problems.solution.entitygraph.EntityGraphTeamRepository;
import com.jpa.problems.solution.entitygraph.Member;
import com.jpa.problems.solution.entitygraph.Team;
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
 *  해결책 2: @EntityGraph
 * ============================================================
 *
 * Repository 메서드에 @EntityGraph를 선언해 특정 연관관계를 EAGER로 로딩한다.
 * 내부적으로 LEFT OUTER JOIN을 사용한다.
 *
 * 실행 쿼리:
 *   1번:  SELECT DISTINCT t1_0.id, t1_0.name, m1_0.team_id, m1_0.id, m1_0.name
 *         FROM eg_team t1_0
 *         LEFT OUTER JOIN eg_member m1_0 ON t1_0.id = m1_0.team_id
 *
 * JOIN FETCH와의 차이:
 *   ┌─────────────────┬────────────────────┬────────────────────┐
 *   │                 │    JOIN FETCH      │   @EntityGraph     │
 *   ├─────────────────┼────────────────────┼────────────────────┤
 *   │ JOIN 방식        │ INNER JOIN         │ LEFT OUTER JOIN    │
 *   │ members 없는 팀  │ 결과에서 제외       │ 결과에 포함         │
 *   │ JPQL 작성       │ 필요               │ 불필요              │
 *   │ 재사용성         │ 쿼리별 작성 필요    │ 메서드 오버라이드    │
 *   └─────────────────┴────────────────────┴────────────────────┘
 *
 * 주의사항:
 *   - JOIN FETCH와 동일하게 페이징과 함께 사용 시 메모리 페이징 경고 발생
 * ============================================================
 */
@DataJpaTest
@DisplayName("해결책 2: @EntityGraph")
class EntityGraphSolutionTest {

    @Autowired
    private EntityGraphTeamRepository teamRepository;

    @Autowired
    private EntityGraphMemberRepository memberRepository;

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
    @DisplayName("@EntityGraph: 단 1번의 쿼리로 Team과 Member를 함께 조회한다")
    void entity_graph로_N_plus_one_해결() {
        // [1번 쿼리] @EntityGraph가 적용된 findAll() → LEFT OUTER JOIN으로 한 번에 조회
        // SQL: SELECT DISTINCT ... FROM eg_team LEFT OUTER JOIN eg_member ON ...
        List<Team> teams = teamRepository.findAll();

        // members 접근 → 이미 로딩되어 있으므로 추가 쿼리 없음
        List<String> memberNames = teams.stream()
                .flatMap(team -> team.getMembers().stream())
                .map(Member::getName)
                .collect(Collectors.toList());

        long totalQueryCount = stats.getPrepareStatementCount();
        System.out.println("\n========================================");
        System.out.println("  [@EntityGraph] 총 실행된 SQL 수: " + totalQueryCount + "번");
        System.out.println("  N+1(4번) → 1번으로 감소!");
        System.out.println("========================================\n");

        assertThat(totalQueryCount).isEqualTo(1); // LEFT OUTER JOIN으로 한 번에 조회
        assertThat(teams).hasSize(3);
        assertThat(memberNames).hasSize(9);
    }
}