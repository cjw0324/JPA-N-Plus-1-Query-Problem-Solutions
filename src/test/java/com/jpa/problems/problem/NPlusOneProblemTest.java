package com.jpa.problems.problem;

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
 *  N+1 문제 발생 예시
 * ============================================================
 *
 * 시나리오: 3개 팀, 각 팀에 3명의 멤버
 *
 * 문제 흐름:
 *   ① teamRepository.findAll()  → SELECT * FROM p_team           (1번)
 *   ② team1.getMembers()        → SELECT * FROM p_member WHERE team_id = 1 (1번)
 *   ③ team2.getMembers()        → SELECT * FROM p_member WHERE team_id = 2 (1번)
 *   ④ team3.getMembers()        → SELECT * FROM p_member WHERE team_id = 3 (1번)
 *                                                              ─────────────
 *                                                              합계: 1 + N = 4번
 *
 * 팀이 1000개라면 1001번의 쿼리가 실행된다.
 * ============================================================
 */
@DataJpaTest
@DisplayName("N+1 문제 발생")
class NPlusOneProblemTest {

    @Autowired
    private TeamRepository teamRepository;

    @Autowired
    private MemberRepository memberRepository;

    @PersistenceContext
    private EntityManager em;

    private Statistics stats;

    @BeforeEach
    void setUp() {
        // 3팀, 각 팀에 3명의 멤버 생성
        for (int i = 1; i <= 3; i++) {
            Team team = Team.create("팀" + i);
            teamRepository.save(team);
            for (int j = 1; j <= 3; j++) {
                memberRepository.save(Member.create("멤버" + i + "-" + j, team));
            }
        }
        // DB에 반영 후 1차 캐시(영속성 컨텍스트) 초기화
        // → 이후 모든 조회는 반드시 DB로 쿼리를 날린다
        em.flush();
        em.clear();

        // Hibernate Statistics 초기화 (이후 실행되는 SQL만 카운트)
        SessionFactory sf = em.getEntityManagerFactory().unwrap(SessionFactory.class);
        stats = sf.getStatistics();
        stats.setStatisticsEnabled(true);
        stats.clear();
    }

    @Test
    @DisplayName("findAll() 후 members에 접근하면 팀 수만큼 추가 쿼리가 발생한다")
    void n_plus_one_문제_발생() {
        // [1번 쿼리] 모든 팀 조회
        // SQL: SELECT t1_0.id, t1_0.name FROM p_team t1_0
        List<Team> teams = teamRepository.findAll();
        assertThat(teams).hasSize(3);
        assertThat(stats.getPrepareStatementCount()).isEqualTo(1);

        // [N번 쿼리] 각 팀의 members에 접근할 때마다 쿼리 추가 실행
        // SQL: SELECT m1_0.team_id, m1_0.id, m1_0.name FROM p_member m1_0 WHERE m1_0.team_id=?
        List<String> memberNames = teams.stream()
                .flatMap(team -> team.getMembers().stream()) // ← 여기서 팀마다 SELECT 발생
                .map(Member::getName)
                .collect(Collectors.toList());

        long totalQueryCount = stats.getPrepareStatementCount();
        System.out.println("\n========================================");
        System.out.println("  총 실행된 SQL 수: " + totalQueryCount + "번");
        System.out.println("  (팀 조회 1번 + 각 팀 멤버 조회 " + teams.size() + "번)");
        System.out.println("========================================\n");

        // 팀 1번 조회 + 각 팀 members 조회 N번 = 1 + 3 = 4번
        assertThat(totalQueryCount).isEqualTo(4); // 1 + N(팀 3개) = 4
        assertThat(memberNames).hasSize(9);        // 3팀 × 3명
    }
}