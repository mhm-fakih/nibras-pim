package com.nibras.pim.repo;

import com.nibras.pim.domain.Indicator;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface IndicatorRepository extends BaseRepository<Indicator> {

    /** Actively-monitored indicators. */
    List<Indicator> findByBookmarkedTrue();

    /** Indicators flagged for scheduled auto-collection (see IndicatorAutoCollectScheduler). */
    List<Indicator> findByAutoCollectTrue();

    /** App-usage indicators (kind USAGE), in their display order. */
    List<Indicator> findByUsageAppIsNotNullOrderByPriorityAscIdAsc();

    Optional<Indicator> findFirstByCode(String code);
}
