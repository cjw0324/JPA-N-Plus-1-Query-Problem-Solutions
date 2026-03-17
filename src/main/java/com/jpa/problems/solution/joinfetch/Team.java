package com.jpa.problems.solution.joinfetch;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * [해결책 1] JOIN FETCH
 *
 * 엔티티 자체는 기본 LAZY 로딩 설정과 동일하다.
 * 차이점은 TeamRepository에 JOIN FETCH JPQL을 정의하는 것이다.
 *
 * JPQL: SELECT DISTINCT t FROM Team t JOIN FETCH t.members
 *
 * 실행 쿼리:
 *   1번:  SELECT DISTINCT t.*, m.* FROM jf_team t INNER JOIN jf_member m ON t.id = m.team_id
 *         (단 1번의 JOIN 쿼리로 Team과 Member를 한 번에 로딩)
 *
 * 주의:
 *   - 컬렉션 JOIN FETCH 시 카테시안 곱으로 중복 Team 행이 발생 → DISTINCT 필수
 *   - 페이징(Pageable)과 함께 사용 시 HHH90003004 경고 발생
 *     (DB에서 페이징 불가, 메모리에서 처리) → 페이징이 필요하면 @BatchSize 권장
 */
@Entity(name = "JfTeam")
@Table(name = "jf_team")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Team {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    @OneToMany(mappedBy = "team", fetch = FetchType.LAZY)
    private List<Member> members = new ArrayList<>();

    public static Team create(String name) {
        Team team = new Team();
        team.name = name;
        return team;
    }
}