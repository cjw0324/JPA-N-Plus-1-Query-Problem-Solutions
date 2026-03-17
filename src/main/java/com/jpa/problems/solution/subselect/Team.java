package com.jpa.problems.solution.subselect;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;

import java.util.ArrayList;
import java.util.List;

/**
 * [해결책 4] @Fetch(FetchMode.SUBSELECT)
 *
 * 처음 컬렉션에 접근하는 순간, 원래 조회 쿼리를 서브쿼리로 감싸서
 * 관련된 모든 컬렉션을 한 번에 로딩한다.
 *
 * 실행 쿼리 (팀 3개):
 *   1번:  SELECT * FROM ss_team
 *   2번:  SELECT * FROM ss_member WHERE team_id IN (SELECT id FROM ss_team)
 *         (서브쿼리로 전체 팀의 멤버를 한 번에 로딩)
 *
 * @BatchSize vs @Fetch(SUBSELECT):
 *   - @BatchSize:  IN (?, ?, ?) — ID를 직접 열거 (배치 크기 제한 있음)
 *   - SUBSELECT:   IN (SELECT id FROM ss_team) — 원본 쿼리를 서브쿼리로 재사용
 *
 * 장점:
 *   - 데이터 수에 상관없이 항상 1+1 = 2번 쿼리
 *   - Repository 수정 불필요
 *
 * 단점:
 *   - 서브쿼리 방식이므로 DB 최적화가 어려울 수 있음
 *   - 컬렉션 접근 전까지는 LAZY로 동작하지만, 한 번 접근하면 모두 로딩됨
 */
@Entity(name = "SsTeam")
@Table(name = "ss_team")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Team {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    // 원본 SELECT를 서브쿼리로 사용해 모든 팀의 members를 한 번에 로딩
    @Fetch(FetchMode.SUBSELECT)
    @OneToMany(mappedBy = "team", fetch = FetchType.LAZY)
    private List<Member> members = new ArrayList<>();

    public static Team create(String name) {
        Team team = new Team();
        team.name = name;
        return team;
    }
}