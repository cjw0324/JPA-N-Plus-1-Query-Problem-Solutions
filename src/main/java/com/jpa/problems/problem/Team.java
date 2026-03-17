package com.jpa.problems.problem;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * [N+1 문제 발생] 기본 LAZY 로딩 설정
 *
 * Team을 먼저 조회한 후, 각 Team의 members에 접근할 때마다
 * 별도의 SELECT 쿼리가 발생하여 N+1 문제가 생긴다.
 *
 * 실행 쿼리:
 *   1번:  SELECT * FROM p_team
 *   N번:  SELECT * FROM p_member WHERE team_id = ? (팀 개수만큼 반복)
 */
@Entity
@Table(name = "p_team")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Team {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    // 기본 FetchType.LAZY → members 접근 시점에 쿼리 실행 (N+1 발생 원인)
    @OneToMany(mappedBy = "team", fetch = FetchType.LAZY)
    private List<Member> members = new ArrayList<>();

    public static Team create(String name) {
        Team team = new Team();
        team.name = name;
        return team;
    }
}