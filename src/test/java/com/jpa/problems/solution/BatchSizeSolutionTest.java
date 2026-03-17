package com.jpa.problems.solution;

import com.jpa.problems.solution.batchsize.BatchSizeMemberRepository;
import com.jpa.problems.solution.batchsize.BatchSizeTeamRepository;
import com.jpa.problems.solution.batchsize.Member;
import com.jpa.problems.solution.batchsize.Team;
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
 *  해결책 3: @BatchSize
 * ============================================================
 *
 * LAZY 로딩을 유지하면서, 컬렉션 첫 접근 시 IN 절로 배치 로딩한다.
 *
 * 실행 쿼리 (팀 3개, BatchSize=10):
 *   1번:  SELECT * FROM bs_team                               (팀 전체 조회)
 *   2번:  SELECT * FROM bs_member WHERE team_id IN (1, 2, 3)  (배치로 한 번에 로딩)
 *
 * 팀이 25개이고 BatchSize=10이면:
 *   1번:  SELECT * FROM bs_team
 *   2번:  SELECT * FROM bs_member WHERE team_id IN (?,?,?,?,?,?,?,?,?,?)  (10개)
 *   3번:  SELECT * FROM bs_member WHERE team_id IN (?,?,?,?,?,?,?,?,?,?)  (10개)
 *   4번:  SELECT * FROM bs_member WHERE team_id IN (?,?,?,?,?)            (5개)
 *   → 총 1 + ceil(25/10) = 4번
 *
 * 장점 (JOIN FETCH / @EntityGraph 대비):
 *   ✅ 페이징(Pageable)과 함께 사용 가능
 *   ✅ Repository 수정 불필요 (엔티티에만 선언)
 *   ✅ 카테시안 곱 문제 없음 (JOIN 하지 않음)
 *
 * 단점:
 *   - 완전한 1번이 아닌 1 + ceil(N/size)번 실행
 * ============================================================
 */
@DataJpaTest
@DisplayName("해결책 3: @BatchSize")
class BatchSizeSolutionTest {

    @Autowired
    private BatchSizeTeamRepository teamRepository;

    @Autowired
    private BatchSizeMemberRepository memberRepository;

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
    @DisplayName("@BatchSize: 팀 3개를 IN 절로 배치 로딩하여 2번의 쿼리만 실행한다")
    void batch_size로_N_plus_one_해결() {
        // [1번 쿼리] 모든 팀 조회 (일반 SELECT, 변화 없음)
        List<Team> teams = teamRepository.findAll();
        assertThat(stats.getPrepareStatementCount()).isEqualTo(1);

        // [2번 쿼리] 첫 번째 팀의 members에 접근하는 순간,
        // BatchSize(10) > 팀 수(3)이므로 한 번에 IN(1,2,3)으로 모든 팀의 members 로딩
        // SQL: SELECT ... FROM bs_member WHERE team_id IN (?, ?, ?)
        List<String> memberNames = teams.stream()
                .flatMap(team -> team.getMembers().stream()) // 첫 접근 시 배치 로딩 발생
                .map(Member::getName)
                .collect(Collectors.toList());

        long totalQueryCount = stats.getPrepareStatementCount();
        System.out.println("\n========================================");
        System.out.println("  [@BatchSize] 총 실행된 SQL 수: " + totalQueryCount + "번");
        System.out.println("  N+1(4번) → 2번으로 감소! (팀 조회 1 + 배치 로딩 1)");
        System.out.println("========================================\n");

        assertThat(totalQueryCount).isEqualTo(2); // 팀 조회 1 + 배치 IN 로딩 1
        assertThat(teams).hasSize(3);
        assertThat(memberNames).hasSize(9);
    }
}