package com.nibras.pim.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.SQLRestriction;

/**
 * A piece of new work as it was written — a line, a paragraph, a pasted message — kept verbatim and
 * triaged later: linked to a task or goal, promoted to a new one, split, parked or dropped.
 * See docs/dev/work-inbox.md.
 */
@Entity
@Table(name = "capture")
@SQLRestriction("deleted_on is null")
@Getter
@Setter
public class Capture extends BaseEntity {

    public static final String RAW = "raw";
    public static final String LINKED = "linked";
    public static final String PROMOTED = "promoted";
    public static final String SPLIT = "split";
    public static final String PARKED = "parked";
    public static final String DROPPED = "dropped";

    @Column(columnDefinition = "longtext", nullable = false)
    private String text;

    private String source;

    /** Which item of the source this came from — for source "note", the note's time stamp. */
    @Column(name = "source_ref")
    private String sourceRef;

    @Column(nullable = false)
    private String state = RAW;

    /** Linked to this goal but not (yet) a task: an unsorted card in the goal's board row. */
    @Column(name = "goal_id")
    private Long goalId;

    @Column(name = "parent_id")
    private Long parentId;

    @Column(name = "created_by")
    private String createdBy;

    @Override
    public String feedTitle() {
        if (text == null) {
            return null;
        }
        String first = text.strip().split("\n", 2)[0];
        return first.length() > 120 ? first.substring(0, 120) + "…" : first;
    }

    @Override
    public String feedDescription() {
        return text;
    }
}
