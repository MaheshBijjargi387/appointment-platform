package com.mahesh.appointments.forms;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequiredArgsConstructor
public class FormController {

    private final JdbcClient db;
    private final JsonMapper json;

    enum Purpose { REGISTRATION, APPOINTMENT }

    enum FieldType {
        TEXT, TEXTAREA, NUMBER, EMAIL, MOBILE, DATE, DROPDOWN, MULTI_SELECT,
        RADIO, CHECKBOX, IMAGE, FILE, ADDRESS, URL
    }

    record Visibility(@NotBlank String field, @NotNull @Pattern(regexp = "equals") String op,
                      @NotNull Object value) {
    }

    record Field(
            @NotNull @Pattern(regexp = "[a-z][a-z0-9_]{0,59}") String key,
            @NotBlank @Size(max = 150) String label,
            @NotNull FieldType type,
            boolean required,
            List<@NotBlank String> options,
            Map<String, Object> validation,
            @Valid Visibility visibility) {
    }

    record Section(@NotBlank @Size(max = 100) String title,
                   @NotEmpty List<@NotNull @Valid Field> fields) {
    }

    record FormRequest(@NotEmpty List<@NotNull @Valid Section> sections) {
    }

    record Form(int version, List<Section> sections) {
    }

    @PutMapping("/v1/admin/categories/{categoryId}/forms/{purpose}")
    @Transactional
    public Map<String, Object> publish(@PathVariable UUID categoryId, @PathVariable Purpose purpose,
                                       @Valid @RequestBody FormRequest request) {
        check(request);

        boolean found = db.sql("SELECT count(*) FROM categories WHERE id = ?")
                .param(categoryId).query(Integer.class).single() > 0;
        if (!found) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Category not found");
        }

        // The upsert also locks the form, so two admins cannot publish at once
        UUID definitionId = db.sql("""
                INSERT INTO form_definitions (category_id, purpose) VALUES (?, ?)
                ON CONFLICT (category_id, purpose) DO UPDATE SET purpose = EXCLUDED.purpose
                RETURNING id""")
                .params(categoryId, purpose.name()).query(UUID.class).single();

        db.sql("UPDATE form_versions SET status = 'RETIRED' WHERE definition_id = ? AND status = 'PUBLISHED'")
                .param(definitionId).update();

        int version = db.sql("SELECT coalesce(max(version), 0) + 1 FROM form_versions WHERE definition_id = ?")
                .param(definitionId).query(Integer.class).single();

        UUID versionId = db.sql("""
                INSERT INTO form_versions (definition_id, version, status)
                VALUES (?, ?, 'PUBLISHED') RETURNING id""")
                .params(definitionId, version).query(UUID.class).single();

        int sectionPosition = 0;
        for (Section section : request.sections()) {
            UUID sectionId = db.sql(
                            "INSERT INTO form_sections (version_id, title, position) VALUES (?, ?, ?) RETURNING id")
                    .params(versionId, section.title(), sectionPosition++).query(UUID.class).single();

            int fieldPosition = 0;
            for (Field field : section.fields()) {
                db.sql("""
                        INSERT INTO form_fields (version_id, section_id, field_key, label, field_type,
                                                 required, options, validation, visibility, position)
                        VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?)""")
                        .params(versionId, sectionId, field.key(), field.label(), field.type().name(),
                                field.required(), write(field.options()), write(field.validation()),
                                write(field.visibility()), fieldPosition++)
                        .update();
            }
        }
        return Map.of("version", version);
    }

    private record Row(int version, UUID sectionId, String title, Field field) {
    }

    @GetMapping("/v1/public/categories/{categoryId}/forms/{purpose}")
    public Form read(@PathVariable UUID categoryId, @PathVariable Purpose purpose) {
        UUID owner = formCategory(categoryId, purpose);
        List<Row> rows = db.sql("""
                SELECT v.version, s.id AS section_id, s.title, f.field_key, f.label, f.field_type,
                       f.required, f.options, f.validation, f.visibility
                FROM form_definitions d
                JOIN categories c ON c.id = d.category_id AND c.active
                JOIN form_versions v ON v.definition_id = d.id AND v.status = 'PUBLISHED'
                JOIN form_sections s ON s.version_id = v.id
                JOIN form_fields f ON f.section_id = s.id
                WHERE d.category_id = ? AND d.purpose = ?
                ORDER BY s.position, f.position""")
                .params(owner, purpose.name())
                .query((rs, n) -> new Row(
                        rs.getInt("version"),
                        rs.getObject("section_id", UUID.class),
                        rs.getString("title"),
                        new Field(
                                rs.getString("field_key"),
                                rs.getString("label"),
                                FieldType.valueOf(rs.getString("field_type")),
                                rs.getBoolean("required"),
                                strings(rs.getString("options")),
                                map(rs.getString("validation")),
                                visibility(rs.getString("visibility")))))
                .list();

        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No published form");
        }

        Map<UUID, Section> sections = new LinkedHashMap<>();
        for (Row row : rows) {
            sections.computeIfAbsent(row.sectionId(), id -> new Section(row.title(), new ArrayList<>()))
                    .fields().add(row.field());
        }
        return new Form(rows.getFirst().version(), List.copyOf(sections.values()));
    }

    // A subcategory without its own form uses its parent's form
    public UUID formCategory(UUID categoryId, Purpose purpose) {
        return db.sql("""
                SELECT c.id FROM categories child
                JOIN categories c ON c.id = child.id OR c.id = child.parent_id
                JOIN form_definitions d ON d.category_id = c.id AND d.purpose = ?
                JOIN form_versions v ON v.definition_id = d.id AND v.status = 'PUBLISHED'
                WHERE child.id = ?
                ORDER BY (c.id = child.id) DESC LIMIT 1""")
                .params(purpose.name(), categoryId).query(UUID.class).optional()
                .orElse(categoryId);
    }

    private void check(FormRequest request) {
        Set<String> seen = new HashSet<>();
        for (Section section : request.sections()) {
            for (Field field : section.fields()) {
                boolean needsOptions = switch (field.type()) {
                    case DROPDOWN, MULTI_SELECT, RADIO -> true;
                    default -> false;
                };
                if (needsOptions && (field.options() == null || field.options().isEmpty())) {
                    bad(field.key() + " needs options");
                }
                // A rule may only point to an earlier field, so rules cannot form a loop
                if (field.visibility() != null && !seen.contains(field.visibility().field())) {
                    bad(field.key() + " depends on an unknown or later field");
                }
                if (!seen.add(field.key())) {
                    bad("Duplicate key " + field.key());
                }
            }
        }
    }

    private void bad(String message) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private String write(Object value) {
        return value == null ? null : json.writeValueAsString(value);
    }

    @SuppressWarnings("unchecked")
    private List<String> strings(String value) {
        return value == null ? null : json.readValue(value, List.class);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> map(String value) {
        return value == null ? null : json.readValue(value, Map.class);
    }

    private Visibility visibility(String value) {
        return value == null ? null : json.readValue(value, Visibility.class);
    }
}