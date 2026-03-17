package com.jpa.problems.solution.entitygraph;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EntityGraphTeamRepository extends JpaRepository<Team, Long> {

    /**
     * @EntityGraph: attributePaths에 명시한 연관관계를 EAGER로 로딩.
     * 내부적으로 LEFT OUTER JOIN을 사용하여 Team과 Member를 한 번에 조회한다.
     */
    @EntityGraph(attributePaths = {"members"})
    List<Team> findAll();
}