package com.nibras.pim.service;

import com.nibras.pim.domain.AppModule;
import com.nibras.pim.domain.BaseEntity;
import com.nibras.pim.domain.Book;
import com.nibras.pim.domain.Goal;
import com.nibras.pim.domain.IndexCard;
import com.nibras.pim.domain.Journal;
import com.nibras.pim.domain.Planner;
import com.nibras.pim.domain.Task;
import com.nibras.pim.domain.Writing;
import com.nibras.pim.domain.lookup.Department;
import com.nibras.pim.repo.AppModuleRepository;
import com.nibras.pim.repo.DepartmentRepository;
import com.nibras.pim.web.dto.ImportNoteDto;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/**
 * Imports plain-text "knotes" into PIM records. Filenames encode metadata:
 * {@code YYYY_MM_DD-HHMMSS~<TYPE>~p<PRIORITY>~<DEPT>.md} — e.g.
 * {@code 2026_06_15-214006~N~p3~Z.md} (type N→module, priority 3, department code Z).
 * The type code selects the target module via {@code app_module}; the first suitable line
 * becomes the title, the full text the body, the timestamp the creation date, and the
 * department code resolves to a {@code department} row. Imported files move to {@code .imported/}.
 */
@Service
public class NoteImportService {

    private static final Pattern NAME = Pattern.compile(
            "^(\\d{4})_(\\d{2})_(\\d{2})-(\\d{2})(\\d{2})(\\d{2})~([A-Za-z])~[pP](\\d+)~([^~.]+)\\.md$");
    /**
     * Canonical note-file name — the single rule for *counting* notes, shared with the
     * desktop/terminal/mobile: {@code <timestamp>~<type>~p<priority>~<subject>.md} (type/subject may
     * be empty; an optional {@code -N} de-dup suffix is allowed). Only these {@code .md} files are
     * listed; foreign {@code .md} and legacy files are ignored, and listing is never recursive.
     */
    private static final Pattern NOTE_MD = Pattern.compile(
            "^\\d{4}_\\d{2}_\\d{2}-\\d{6}(-\\d+)?~[^~]*~[pP]\\d+~[^~]*\\.md$");
    private static final String ARCHIVE = ".imported";
    /** Settings key for the import folder; overridable at runtime from the UI. */
    public static final String DIR_KEY = "import.notes-dir";

    private final SettingService settings;
    private final AppModuleRepository modules;
    private final DepartmentRepository departments;
    private final AttachmentService attachments;
    private final LookupDefaultsService lookupDefaults;
    /** For the {@code 'code} language tag — one grammar, shared with batch edit and search. */
    private final CommandParser commands;
    private final EntityCatalog catalog;
    private final JournalDayService journalDays;

    @PersistenceContext
    private EntityManager em;

    public NoteImportService(SettingService settings,
                             AppModuleRepository modules,
                             DepartmentRepository departments,
                             AttachmentService attachments,
                             LookupDefaultsService lookupDefaults,
                             CommandParser commands,
                             EntityCatalog catalog,
                             JournalDayService journalDays) {
        this.catalog = catalog;
        this.journalDays = journalDays;
        this.settings = settings;
        this.modules = modules;
        this.departments = departments;
        this.attachments = attachments;
        this.lookupDefaults = lookupDefaults;
        this.commands = commands;
    }

    /** Compile-time last resort, when neither the setting nor the config names a folder. */
    private static final String FALLBACK_DIR = "/new/knotes";

    /**
     * {@code nibras.import.notes-dir} — the folder to use when the database has no setting for it.
     * Blank (the shipped value) means {@link #defaultDir()}. Exists so a deployment can point a
     * fresh install at the right folder without anyone having to open Settings first.
     */
    @Value("${nibras.import.notes-dir:}")
    private String configuredDir = "";

    /** {@code $HOME/new/knotes} — where the desktop app puts notes on a normal install. */
    private static String defaultDir() {
        return System.getProperty("user.home") + FALLBACK_DIR;
    }

    /**
     * The notes folder, resolved in order: the database setting, then the configured default, then
     * {@code $HOME/new/knotes}.
     *
     * <p>A BLANK stored setting falls through rather than resolving to the current directory, which
     * is what {@code Paths.get("")} would otherwise give — a silent and very confusing "no notes
     * found" against whatever folder the server happened to start in.
     */
    private Path notesDir() {
        String stored = settings.get(DIR_KEY, "");
        String chosen = firstNonBlank(stored, configuredDir, defaultDir());
        return Paths.get(expandHome(chosen)).toAbsolutePath().normalize();
    }

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) {
                return c.trim();
            }
        }
        return defaultDir();
    }

    /** Current import folder as a string (for the UI). */
    public String currentDir() {
        return notesDir().toString();
    }

    /** The folder that would be used if the setting were cleared — shown in Settings as the default. */
    public String defaultDirForDisplay() {
        return Paths.get(expandHome(firstNonBlank(configuredDir, defaultDir())))
                .toAbsolutePath().normalize().toString();
    }

    /**
     * Persist a new import folder. BLANK CLEARS IT, falling back to the default — without that
     * there is no way back to the default from the UI except knowing what it was and retyping it.
     */
    public String setDir(String dir) {
        settings.set(DIR_KEY, dir == null ? "" : dir.trim());
        return currentDir();
    }

    private static String expandHome(String p) {
        if (p != null && (p.equals("~") || p.startsWith("~/"))) {
            return System.getProperty("user.home") + p.substring(1);
        }
        return p;
    }

    /** Parse every *.md directly in the notes folder (not the .imported/ archive). */
    @Transactional(readOnly = true)
    public List<ImportNoteDto> list() {
        Path notesDir = notesDir();
        if (!Files.isDirectory(notesDir)) {
            return List.of();
        }
        try (var stream = Files.list(notesDir)) {
            List<ImportNoteDto> out = new ArrayList<>();
            stream.filter(p -> Files.isRegularFile(p))
                    .filter(p -> NOTE_MD.matcher(p.getFileName().toString()).matches())
                    .forEach(p -> out.add(parse(p)));
            out.sort(Comparator.comparing(ImportNoteDto::filename));
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Create the record described by a knote (from the configured folder), then archive the file. */
    @Transactional
    public CreatedRecord importOne(String filename) {
        return importOne(filename, null, null);
    }

    /**
     * Create the record described by a knote, then archive the file. {@code dir} (optional)
     * imports from that folder for THIS request only — used by the terminal app, whose
     * repositories each push from their own folder; flipping the persisted import folder per
     * push (the old PUT /dir dance) raced and silently targeted the wrong directory.
     * {@code resourceTypeId} (optional) sets the resource type on 'R' notes — it must be known
     * at import time because the record's repo folder is type-bucketed (R/&lt;type&gt;/…).
     */
    @Transactional
    public CreatedRecord importOne(String filename, String dir, Long resourceTypeId) {
        return importOne(filename, dir, resourceTypeId, null);
    }

    /**
     * As {@link #importOne(String, String, Long)}, plus {@code command}: metadata tokens in the
     * batch-edit grammar ({@code * dD p3 ! #type ?status @context (date )date}) applied to the new
     * record after the defaults. The terminal's {@code +} line sends the tokens it peeled off the
     * front of the note here, so "+ * dd Some task" arrives bookmarked in department D. Strict: an
     * unknown token is a 400 and nothing is created (the note file stays where it is).
     */
    @Transactional
    public CreatedRecord importOne(String filename, String dir, Long resourceTypeId, String command) {
        Path base = dirOrDefault(dir);
        Path file = safeFile(filename, base);
        if (!Files.isRegularFile(file)) {
            throw new ResponseStatusException(NOT_FOUND, "Note not found: " + filename);
        }
        ImportNoteDto draft = parse(file);
        if (!draft.parseable() || draft.moduleKey() == null) {
            throw new ResponseStatusException(BAD_REQUEST,
                    "Cannot import: filename type code has no matching module.");
        }

        BaseEntity entity = createEntity(draft, resourceTypeId);
        // A 'code token in the note's first line sets the record's language. Applied here rather
        // than inside createEntity's per-module switch: every module has the column, so one
        // reflective set beats repeating a line in seven branches and forgetting it in the eighth.
        applyLanguage(entity, commands.languageIn(splitSummary(readBody(file)).summary()));
        // Fill the blank parameters — journal type, planner type, work status … — from the
        // admin-configured defaults, the same thing AbstractCrudService.create() does for a record
        // made through the form. This importer persists straight through the EntityManager rather
        // than going via that service, so without this call an imported record arrives untyped: a
        // 'J' knote became a Journal with no type at all, invisible to every type filter.
        lookupDefaults.applyDefaults(entity);
        if (command != null && !command.isBlank()) {
            CommandParser.Parsed parsed = commands.parse(command, service(draft.moduleKey()).lookups(),
                    entity.getClass(), false);
            org.springframework.beans.BeanWrapper bw = new org.springframework.beans.BeanWrapperImpl(entity);
            parsed.assignments().forEach(op -> op.applyTo(bw, em));
        }
        em.persist(entity);
        em.flush();   // assign id + fire the audit listener before we move the file

        // A companion "<stem>.d/" folder next to the note (the desktop/mobile capture apps put a
        // note's attachments there) → copy its files into the new record's repo-1 folder, so a
        // captured note round-trips with its files. Best-effort: never fail the import over files.
        importCompanionFiles(file, draft.moduleKey(), entity.getId());

        archive(file);
        return new CreatedRecord(draft.moduleKey(), entity.getId(), entity.feedTitle());
    }

    // ---- other ways to file a note: into an existing record, the day's diary, a record's folder ----

    /** The modules whose records can take a note into their repository-1 folder. */
    public static final java.util.Set<String> FOLDER_MODULES =
            java.util.Set.of("courses", "departments", "resources", "tasks", "goals", "writings");

    /**
     * Add the note to the end of an existing record's text, stamped with the note's own date and time,
     * then archive it like an import. Its companion files go to the record's folder, as on import.
     */
    @Transactional
    public CreatedRecord appendTo(String filename, String dir, String module, Long recordId) {
        Path file = existingNote(filename, dir);
        AbstractCrudService<?, ?> svc = service(module);
        requireRecord(svc, recordId);
        String title = svc.appendText(recordId, stamped(file, readBody(file), true));
        importCompanionFiles(file, module, recordId);
        archive(file);
        return new CreatedRecord(module, recordId, title);
    }

    /**
     * A journal note into its day's Diary page — the summary ({@code smm}) journal of the note's
     * date, made if the day has none — as a {@code [HH:mm] text} entry, the way the phone adds one.
     */
    @Transactional
    public CreatedRecord appendToDiary(String filename, String dir) {
        Path file = existingNote(filename, dir);
        ImportNoteDto d = parse(file);
        if (d.timestamp() == null) {
            throw new ResponseStatusException(BAD_REQUEST, "The note's name carries no date.");
        }
        var page = journalDays.appendDiaryEntry(d.timestamp().toLocalDate(), stamped(file, readBody(file), false));
        if (page.id() != null) {
            importCompanionFiles(file, "journals", page.id());
        }
        archive(file);
        return new CreatedRecord("journals", page.id(), page.summary());
    }

    /**
     * Move the note — and its companion folder — into a record's repository-1 folder, where it then
     * lives with the record's other files (a course's notes, a resource's reading notes). Nothing is
     * copied and nothing is left in .imported/: the note itself goes, so it is in one place only. A
     * name already taken in the folder gets a numbered one instead of being overwritten.
     */
    public FiledNote fileInto(String filename, String dir, String module, Long recordId) {
        if (!FOLDER_MODULES.contains(module)) {
            throw new ResponseStatusException(BAD_REQUEST, "Notes can be filed into " + FOLDER_MODULES + " only.");
        }
        Path file = existingNote(filename, dir);
        AbstractCrudService<?, ?> svc = service(module);
        String title = requireRecord(svc, recordId);
        Path folder = attachments.recordDir(module, recordId);
        Path companion = companionDir(file);
        try {
            Files.createDirectories(folder);
            Path target = free(folder.resolve(file.getFileName()));
            if (Files.isDirectory(companion)) {
                Files.move(companion, free(folder.resolve(companion.getFileName())));
            }
            Files.move(file, target);
            return new FiledNote(module, recordId, title, target.toString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Where archived notes go, beside .imported/: kept, out of the list, one click from coming back. */
    public static final String ARCHIVED = "archived";

    /**
     * Archive a note: it and its companion folder move into the folder's {@code archived/}, out of
     * the notes being sorted but kept as they are. The Work inbox's Archive, for notes.
     */
    public String archiveNote(String filename, String dir) {
        Path file = existingNote(filename, dir);
        return moveWithCompanion(file, file.getParent().resolve(ARCHIVED)).getFileName().toString();
    }

    /** Bring an archived note (and its companion folder) back into the notes folder. */
    public String restoreNote(String filename, String dir) {
        Path base = dirOrDefault(dir);
        Path file = safeFile(filename, base.resolve(ARCHIVED));
        if (!Files.isRegularFile(file)) {
            throw new ResponseStatusException(NOT_FOUND, "Not in the archive: " + filename);
        }
        return moveWithCompanion(file, base).getFileName().toString();
    }

    /** The archived notes, newest first. */
    @Transactional(readOnly = true)
    public List<ImportNoteDto> archived(String dir) {
        Path folder = dirOrDefault(dir).resolve(ARCHIVED);
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (var stream = Files.list(folder)) {
            List<ImportNoteDto> out = new ArrayList<>();
            stream.filter(Files::isRegularFile)
                    .filter(p -> NOTE_MD.matcher(p.getFileName().toString()).matches())
                    .forEach(p -> out.add(parse(p)));
            out.sort(Comparator.comparing(ImportNoteDto::filename).reversed());
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Move a note and its companion folder into {@code into}, never over a file already there. */
    private static Path moveWithCompanion(Path file, Path into) {
        Path companion = companionDir(file);
        try {
            Files.createDirectories(into);
            Path target = free(into.resolve(file.getFileName()));
            if (Files.isDirectory(companion)) {
                String stem = target.getFileName().toString().replaceFirst("\\.md$", "");
                Files.move(companion, free(into.resolve(stem + ".d")));
            }
            Files.move(file, target);
            return target;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public record FiledNote(String module, Long id, String displayTitle, String path) {
    }

    private Path existingNote(String filename, String dir) {
        Path file = safeFile(filename, dirOrDefault(dir));
        if (!Files.isRegularFile(file)) {
            throw new ResponseStatusException(NOT_FOUND, "Note not found: " + filename);
        }
        return file;
    }

    private AbstractCrudService<?, ?> service(String module) {
        return catalog.find(module == null ? "" : module)
                .orElseThrow(() -> new ResponseStatusException(BAD_REQUEST, "Unknown module: " + module));
    }

    /** The record's title; 404 when it does not exist (or was deleted). */
    private static String requireRecord(AbstractCrudService<?, ?> svc, Long id) {
        if (id == null) {
            throw new ResponseStatusException(BAD_REQUEST, "Pick a record.");
        }
        try {
            return svc.titleOf(id);
        } catch (jakarta.persistence.EntityNotFoundException e) {
            throw new ResponseStatusException(NOT_FOUND, svc.name() + " " + id + " not found");
        }
    }

    /**
     * The note as a block to add: {@code [yyyy-MM-dd HH:mm] text} for a record (a record gathers
     * notes from many days), {@code [HH:mm] text} for the Diary (its page is already the day).
     * The time is the note's own, from its name — when it was written, not when it was filed.
     */
    private String stamped(Path file, String body, boolean withDate) {
        ImportNoteDto d = parse(file);
        String text = commands.stripLanguageTokens(body.strip());
        if (d.timestamp() == null) {
            return text;
        }
        String when = d.timestamp().format(java.time.format.DateTimeFormatter.ofPattern(
                withDate ? "yyyy-MM-dd HH:mm" : "HH:mm"));
        return "[" + when + "] " + text;
    }

    /** {@code path}, or {@code name-2.ext}, {@code name-3.ext}… when it is taken. */
    private static Path free(Path path) {
        if (!Files.exists(path)) {
            return path;
        }
        String name = path.getFileName().toString();
        boolean dir = Files.isDirectory(path);
        int dot = dir ? -1 : name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int n = 2; ; n++) {
            Path p = path.resolveSibling(stem + "-" + n + ext);
            if (!Files.exists(p)) {
                return p;
            }
        }
    }

    /** Set {@code language} when the note declared one. Silently skipped if a module lacks the
     *  property — the import must not fail over a tag. */
    private static void applyLanguage(BaseEntity entity, String language) {
        if (language == null) {
            return;
        }
        org.springframework.beans.BeanWrapper bw = new org.springframework.beans.BeanWrapperImpl(entity);
        if (bw.isWritableProperty("language")) {
            bw.setPropertyValue("language", language);
        }
    }

    /** Copy a note's companion-folder files into the record's repo folder, then archive the folder. */
    private void importCompanionFiles(Path noteFile, String moduleKey, Long id) {
        Path companion = companionDir(noteFile);
        if (!Files.isDirectory(companion)) {
            return;
        }
        try {
            Path recordDir = attachments.recordDir(moduleKey, id);
            Files.createDirectories(recordDir);
            try (var stream = Files.list(companion)) {
                stream.filter(Files::isRegularFile).forEach(f -> {
                    try {
                        Files.copy(f, recordDir.resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                    } catch (IOException ignored) {
                        // skip a single unreadable file; keep importing the rest
                    }
                });
            }
            archiveDir(companion);   // move the source folder into .imported/ as an audit copy
        } catch (RuntimeException | IOException ignored) {
            // any companion problem must not roll back the record that was already created
        }
    }

    /** The "<stem>.d" folder sitting next to a note file (may not exist). */
    private static Path companionDir(Path noteFile) {
        String name = noteFile.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        return noteFile.getParent().resolve(stem + ".d");
    }

    // ---- parsing ---------------------------------------------------------------------

    private ImportNoteDto parse(Path file) {
        String filename = file.getFileName().toString();
        String body = readBody(file);
        SummaryAndDescription sd = splitSummary(body);
        sd = new SummaryAndDescription(commands.stripLanguageTokens(sd.summary()), sd.description());

        Matcher m = NAME.matcher(filename);
        if (!m.matches()) {
            return new ImportNoteDto(filename, false, null, null, null, null, null, null, null, null,
                    sd.summary(), sd.description(), body);
        }
        LocalDateTime ts = LocalDateTime.of(
                Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)),
                Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)), Integer.parseInt(m.group(6)));
        String typeCode = m.group(7).toUpperCase();
        int priority = Integer.parseInt(m.group(8));
        String deptCode = m.group(9).toUpperCase();

        Optional<AppModule> module = modules.findByCodeIgnoreCase(typeCode);
        Department dept = departments.findByCodeIgnoreCase(deptCode).stream().findFirst().orElse(null);

        return new ImportNoteDto(filename, true, ts, typeCode,
                module.map(AppModule::getModuleKey).orElse(null),
                module.map(AppModule::getLabel).orElse(null),
                priority, deptCode,
                dept == null ? null : dept.getId(),
                dept == null ? null : dept.getName(),
                sd.summary(), sd.description(), body);
    }

    private static String readBody(Path file) {
        try {
            return Files.readString(file).strip();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private record SummaryAndDescription(String summary, String description) {
    }

    /**
     * Splits the body into a title line and the rest. The first non-empty line becomes the
     * summary only when it's a sensible title length (3–120 chars); the description is whatever
     * follows it — never the same text as the summary, so a one-line note (title, nothing else)
     * gets a populated summary and a blank description instead of duplicating the line into both.
     */
    private static SummaryAndDescription splitSummary(String body) {
        String[] lines = body.split("\\R", -1);
        int i = 0;
        while (i < lines.length && lines[i].strip().isEmpty()) {
            i++;
        }
        if (i >= lines.length) {
            return new SummaryAndDescription(null, null);   // blank body
        }
        String first = lines[i].strip();
        if (first.length() < 3 || first.length() > 120) {
            // Not a usable title — nothing is "consumed," the whole body is the description.
            return new SummaryAndDescription(null, body.isBlank() ? null : body);
        }
        StringBuilder rest = new StringBuilder();
        for (int j = i + 1; j < lines.length; j++) {
            if (rest.length() > 0) {
                rest.append('\n');
            }
            rest.append(lines[j]);
        }
        String description = rest.toString().strip();
        return new SummaryAndDescription(first, description.isEmpty() ? null : description);
    }

    // ---- record creation -------------------------------------------------------------

    private BaseEntity createEntity(ImportNoteDto d, Long resourceTypeId) {
        String html = toHtml(d.description());
        Department dept = d.deptId() == null ? null : em.getReference(Department.class, d.deptId());

        BaseEntity entity = switch (d.moduleKey()) {
            case "tasks" -> {
                Task t = new Task();
                t.setSummary(d.summary());
                t.setDescription(html);
                t.setPriority(d.priority());
                t.setDepartment(dept);
                yield t;
            }
            case "journals" -> {
                Journal j = new Journal();
                j.setSummary(d.summary());
                j.setDescription(html);
                j.setPriority(d.priority());
                j.setDepartment(dept);
                j.setStartDate(d.timestamp());   // NOT NULL in schema
                yield j;
            }
            case "planners" -> {
                Planner p = new Planner();
                p.setSummary(d.summary());
                p.setDescription(html);
                p.setPriority(d.priority());
                p.setDepartment(dept);
                yield p;
            }
            case "notes" -> {
                IndexCard c = new IndexCard();
                c.setSummary(d.summary());
                c.setDescription(html);
                c.setPriority(d.priority());
                c.setDepartment(dept);
                yield c;
            }
            case "writings" -> {
                Writing w = new Writing();
                w.setSummary(d.summary() != null ? d.summary() : "");   // NOT NULL
                w.setDescription(html);
                w.setPriority(d.priority());
                w.setDepartment(dept);
                yield w;
            }
            case "goals" -> {
                Goal g = new Goal();
                g.setTitle(d.summary());
                g.setDescription(html);
                g.setPriority(d.priority());
                g.setDepartment(dept);
                yield g;
            }
            case "resources" -> {
                Book b = new Book();
                b.setTitle(d.summary());
                b.setDescription(html);
                b.setPriority(d.priority());
                b.setDepartment(dept);
                if (resourceTypeId != null) {
                    // The resource type places the record's repo folder (R/<type>/…), so the
                    // import UI asks for it up front.
                    b.setType(em.getReference(com.nibras.pim.domain.lookup.ResourceType.class, resourceTypeId));
                }
                yield b;
            }
            default -> throw new ResponseStatusException(BAD_REQUEST, "Unsupported module: " + d.moduleKey());
        };
        entity.setDateCreated(d.timestamp());   // preserved (BaseEntity.onCreate only sets if null)
        return entity;
    }

    /** Plain text -> minimal HTML so the richtext view keeps line breaks. */
    private static String toHtml(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return escaped.replace("\n", "<br>\n");
    }

    // ---- file handling ---------------------------------------------------------------

    /** The folder to import from: the caller's override when given, else the configured one. */
    private Path dirOrDefault(String dir) {
        if (dir == null || dir.isBlank()) {
            return notesDir();
        }
        return Paths.get(expandHome(dir.trim())).toAbsolutePath().normalize();
    }

    private Path safeFile(String filename, Path base) {
        if (filename == null || filename.contains("/") || filename.contains("\\")
                || filename.contains("..")) {
            throw new ResponseStatusException(BAD_REQUEST, "Illegal filename.");
        }
        Path file = base.resolve(filename).normalize();
        if (!file.getParent().equals(base)) {
            throw new ResponseStatusException(BAD_REQUEST, "Illegal filename.");
        }
        return file;
    }

    /** Archive next to the source (its folder's {@code .imported/}) — correct for any import dir. */
    private void archive(Path file) {
        try {
            Path dir = file.getParent().resolve(ARCHIVE);
            Files.createDirectories(dir);
            Files.move(file, dir.resolve(file.getFileName()), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Move a folder into its folder's {@code .imported/} archive, de-duplicating on collision. */
    private void archiveDir(Path dir) throws IOException {
        Path archiveRoot = dir.getParent().resolve(ARCHIVE);
        Files.createDirectories(archiveRoot);
        Path target = archiveRoot.resolve(dir.getFileName());
        int n = 2;
        while (Files.exists(target)) {
            target = archiveRoot.resolve(dir.getFileName().toString() + "-" + n++);
        }
        Files.move(dir, target);
    }

    /** The Repo 1 folder an import copies a note's companion files into. */
    public Path recordFolder(String moduleKey, Long id) {
        return attachments.recordDir(moduleKey, id);
    }

    public record CreatedRecord(String module, Long id, String displayTitle) {
    }
}
