package com.jpa.problems.solution.joinfetch;

import org.springframework.data.jpa.repository.JpaRepository;

public interface JoinFetchMemberRepository extends JpaRepository<Member, Long> {
}