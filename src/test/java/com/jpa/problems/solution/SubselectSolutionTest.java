package com.jpa.problems.solution;

import com.jpa.problems.solution.subselect.Member;
import com.jpa.problems.solution.subselect.SubselectMemberRepository;
import com.jpa.problems.solution.subselect.SubselectTeamRepository;
import com.jpa.problems.solution.subselect.Team;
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
 *  해결책 4: @Fetch(FetchMode.SUBSELECT)
 * ============================================================
 *
 * 처음 컬렉션에 접근하는 순간, 원래의 SELECT를 서브쿼리로 감싸서
 * 모든 팀의 members를 한 번에 로딩한다.
 *
 * 실행 쿼리 (팀 3개):
 *   1번:  SELECT t1_0.id, t1_0.name
 *         FROM ss_team t1_0
 *
 *   2번:  SELECT m1_0.team_id, m1_0.id, m1_0.name
 *         FROM ss_member m1_0
 *         WHERE m1_0.team_id IN (SELECT t1_0.id FROM ss_team t1_0)
 *         ↑ 원본 SELECT를 서브쿼리로 재사용
 *
 * @BatchSize vs @Fetch(SUBSELECT):
 *   ┌────────────────────┬──────────────────────────────┬────────────────────────────┐
 *   │                    │         @BatchSize           │   @Fetch(SUBSELECT)        │
 *   ├────────────────────┼──────────────────────────────┼────────────────────────────┤
 *   │ 로딩 방식           │ IN (?, ?, ?) — ID 열거       │ IN (SELECT id FROM ...)    │
 *   │ 쿼리 횟수           │ 1 + ceil(N/size)             │ 항상 1 + 1 = 2번           │
 *   │ 페이징              │ 가능                         │ 가능                       │
 *   │ 원본 쿼리 조건 반영  │ ❌ (ID만 전달)               │ ✅ (서브쿼리로 조건 포함)   │
 *   └────────────────────┴──────────────────────────────┴────────────────────────────┘
 * ============================================================
 */
@DataJpaTest
@DisplayName("해결책 4: @Fetch(FetchMode.SUBSELECT)")
class SubselectSolutionTest {

    @Autowired
    private SubselectTeamRepository teamRepository;

    @Autowired
    private SubselectMemberRepository memberRepository;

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
    @DisplayName("@Fetch(SUBSELECT): 서브쿼리로 모든 팀의 members를 2번의 쿼리로 로딩한다")
    void subselect로_N_plus_one_해결() {
        // [1번 쿼리] 모든 팀 조회
        List<Team> teams = teamRepository.findAll();
        assertThat(stats.getPrepareStatementCount()).isEqualTo(1);

        // [2번 쿼리] 첫 번째 팀의 members에 접근하는 순간,
        // 원본 SELECT를 서브쿼리로 감싸서 모든 팀의 members를 한 번에 로딩
        // SQL: SELECT ... FROM ss_member WHERE team_id IN (SELECT id FROM ss_team)
        List<String> memberNames = teams.stream()
                .flatMap(team -> team.getMembers().stream())
                .map(Member::getName)
                .collect(Collectors.toList());

        long totalQueryCount = stats.getPrepareStatementCount();
        System.out.println("\n========================================");
        System.out.println("  [@Fetch(SUBSELECT)] 총 실행된 SQL 수: " + totalQueryCount + "번");
        System.out.println("  N+1(4번) → 2번으로 감소! (팀 조회 1 + 서브쿼리 로딩 1)");
        System.out.println("========================================\n");

        assertThat(totalQueryCount).isEqualTo(2);
        assertThat(teams).hasSize(3);
        assertThat(memberNames).hasSize(9);
    }
}