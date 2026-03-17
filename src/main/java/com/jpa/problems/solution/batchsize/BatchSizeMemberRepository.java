package com.jpa.problems.solution.batchsize;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BatchSizeMemberRepository extends JpaRepository<Member, Long> {
}