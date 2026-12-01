package com.nibras.pim.repo;

import com.nibras.pim.domain.Capture;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface CaptureRepository extends JpaRepository<Capture, Long> {
    List<Capture> findByStateInOrderByDateCreatedDesc(Collection<String> states);

    List<Capture> findByStateAndGoalIdIsNotNull(String state);

    List<Capture> findBySource(String source);

    java.util.Optional<Capture> findFirstBySourceAndSourceRef(String source, String sourceRef);
}
