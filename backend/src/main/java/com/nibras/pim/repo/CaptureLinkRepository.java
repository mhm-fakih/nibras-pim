package com.nibras.pim.repo;

import com.nibras.pim.domain.CaptureLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Repository
public interface CaptureLinkRepository extends JpaRepository<CaptureLink, Long> {
    List<CaptureLink> findByCaptureIdIn(Collection<Long> captureIds);

    boolean existsByCaptureIdAndKind(Long captureId, String kind);

    boolean existsByCaptureIdAndModuleAndRecordIdAndKind(Long captureId, String module, Long recordId, String kind);

    List<CaptureLink> findByModuleAndKindAndDateCreatedAfter(String module, String kind, LocalDateTime after);
}
