package com.nibras.pim.web.dto;

import java.time.LocalDateTime;
import java.util.List;

public record JournalDto(
        Long id,
        Long version,
        String displayTitle,
        String summary,
        String description,
        String mainHighlights,
        String notes,
        LocalDateTime startDate,
        LocalDateTime endDate,
        Integer energyLevel,
        Integer priority,
        Boolean bookmarked,
        Boolean isPrivate,
        Long typeId,
        Long departmentId,
        Long courseId,
        List<Long> tagIds,
        LookupDto type,
        LookupDto department,
        LookupDto course,
        List<TagDto> tags,
        /** The task / goal this entry is about (legacy task_id / goal_id). Null-guarded on save. */
        Long taskId,
        Long goalId,
        LookupDto task,
        LookupDto goal,
        /** The resource ("resources" = book table) this entry is about (legacy book_id). Null-guarded on save. */
        Long bookId,
        LookupDto book,
        Boolean hasCover,
        LocalDateTime dateCreated,
        LocalDateTime lastUpdated) implements Versioned {
}
