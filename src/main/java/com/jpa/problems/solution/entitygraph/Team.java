package com.jpa.problems.solution.entitygraph;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * [해결책 2] @EntityGraph
 *
 * JOIN FETCH와 동일한 방식으로 동작하지만,
 * JPQL을 직접 작성하지 않고 Repository 메서드에 어노테이션으로 선언한다.
 *
 * 실행 쿼리 (LEFT OUTER JOIN):
 *   1번:  SELECT DISTINCT t.*, m.* FROM eg_team t
 *         LEFT OUTER JOIN eg_member m ON t.id = m.team_id
 *
 * JOIN FETCH vs @EntityGraph:
 *   - JOIN FETCH: INNER JOIN (members가 없는 Team은 결과에서 제외됨)
 *   - @EntityGraph: LEFT OUTER JOIN (members가 없는 Team도 결과에 포함됨)
 *
 * 주의:
 *   - JOIN FETCH와 마찬가지로 페이징과 함께 사용 시 메모리 처리 경고 발생
 */
@Entity(name = "EgTeam")
@Table(name = "eg_team")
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