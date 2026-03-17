package com.jpa.problems.solution.batchsize;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;

import java.util.ArrayList;
import java.util.List;

/**
 * [해결책 3] @BatchSize
 *
 * LAZY 로딩은 유지하되, 처음 컬렉션에 접근할 때 지정한 size만큼
 * IN 절을 사용하여 한 번에 배치 로딩한다.
 *
 * 실행 쿼리 (팀 3개, BatchSize=10):
 *   1번:  SELECT * FROM bs_team                           (팀 조회)
 *   2번:  SELECT * FROM bs_member WHERE team_id IN (?,?,?) (배치로 한 번에 로딩)
 *
 * N+1 → 1+1 (배치 1회)로 줄어든다.
 * 팀이 25개이고 BatchSize=10이면: 1 + ceil(25/10) = 1 + 3 = 4번 실행.
 *
 * 장점:
 *   - JOIN FETCH와 달리 페이징(Pageable)과 함께 사용 가능
 *   - Repository를 수정하지 않아도 됨 (엔티티에만 선언)
 *
 * 단점:
 *   - 완전한 1번 쿼리가 아닌 1+N/size 번 실행
 */
@Entity(name = "BsTeam")
@Table(name = "bs_team")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Team {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    // 컬렉션 접근 시 IN 절로 batch_size개씩 한 번에 로딩
    @BatchSize(size = 10)
    @OneToMany(mappedBy = "team", fetch = FetchType.LAZY)
    private List<Member> members = new ArrayList<>();

    public static Team create(String name) {
        Team team = new Team();
        team.name = name;
        return team;
    }
}