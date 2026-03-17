package com.jpa.problems.solution.joinfetch;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface JoinFetchTeamRepository extends JpaRepository<Team, Long> {

    /**
     * JOIN FETCH로 Team과 Member를 한 번의 쿼리로 로딩.
     * DISTINCT: 컬렉션 JOIN 시 발생하는 Team 행 중복 제거.
     * JfTeam: @Entity(name = "JfTeam")으로 지정한 JPQL 엔티티명.
     */
    @Query("SELECT DISTINCT t FROM JfTeam t JOIN FETCH t.members")
    List<Team> findAllWithMembers();
}