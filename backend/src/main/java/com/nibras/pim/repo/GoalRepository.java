package com.nibras.pim.repo;

import com.nibras.pim.domain.Goal;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface GoalRepository extends BaseRepository<Goal> {
    Optional<Goal> findFirstByCodeIgnoreCase(String code);

    /** Every goal with its status, for the My work board (one query instead of one per goal). */
    @Query("select g from Goal g left join fetch g.status")
    List<Goal> findAllWithStatus();
}
