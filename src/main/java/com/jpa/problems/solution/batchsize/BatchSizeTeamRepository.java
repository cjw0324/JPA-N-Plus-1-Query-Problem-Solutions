package com.jpa.problems.solution.batchsize;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BatchSizeTeamRepository extends JpaRepository<Team, Long> {
    // 특별한 쿼리 없이 기본 findAll() 사용
    // @BatchSize 어노테이션이 엔티티에 선언되어 있으므로 자동으로 배치 로딩된다.
}