package com.jpa.problems.solution.subselect;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SubselectTeamRepository extends JpaRepository<Team, Long> {
    // 특별한 쿼리 없이 기본 findAll() 사용
    // @Fetch(FetchMode.SUBSELECT) 어노테이션이 엔티티에 선언되어 있으므로 자동으로 서브쿼리 로딩된다.
}