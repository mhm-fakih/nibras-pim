package com.nibras.pim.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** What a capture became ({@code created}) or was added to ({@code linked}). */
@Entity
@Table(name = "capture_link")
@Getter
@Setter
public class CaptureLink {

    public static final String LINKED = "linked";
    public static final String CREATED = "created";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "capture_id", nullable = false)
    private Long captureId;

    @Column(nullable = false)
    private String module;

    @Column(name = "record_id", nullable = false)
    private Long recordId;

    @Column(nullable = false)
    private String kind;

    @Column(name = "date_created", nullable = false)
    private LocalDateTime dateCreated;

    @PrePersist
    void onCreate() {
        if (dateCreated == null) {
            dateCreated = LocalDateTime.now();
        }
    }
}
