-- Work inbox fed from the local notes folder: a capture made from a note remembers which note
-- (its time stamp, the part of the file name that survives retagging), so the note goes in once
-- and its later edits update that capture instead of adding another (docs/dev/work-inbox.md).
ALTER TABLE capture ADD COLUMN source_ref VARCHAR(64) NULL AFTER source;
CREATE UNIQUE INDEX ux_capture_source_ref ON capture (source, source_ref);
