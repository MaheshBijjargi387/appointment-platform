package com.mahesh.appointments.forms;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class FormSubmissionService {

    private final FormController forms;
    private final JdbcClient db;
    private final JsonMapper json;

    public void saveRegistration(UUID businessId, UUID categoryId, Map<String, Object> answers) {
        UUID formCategory = forms.formCategory(categoryId, FormController.Purpose.REGISTRATION);
        boolean hasForm = db.sql("""
                SELECT count(*) FROM form_definitions d
                JOIN form_versions v ON v.definition_id = d.id AND v.status = 'PUBLISHED'
                WHERE d.category_id = ? AND d.purpose = 'REGISTRATION'""")
                .param(formCategory).query(Integer.class).single() > 0;

        if (!hasForm) {
            if (!answers.isEmpty()) {
                bad("This category has no form");
            }
            return;
        }

        FormController.Form form = forms.read(formCategory, FormController.Purpose.REGISTRATION);
        Map<String, Object> clean = new LinkedHashMap<>();
        Set<String> known = new HashSet<>();

        for (FormController.Section section : form.sections()) {
            for (FormController.Field field : section.fields()) {
                known.add(field.key());
                if (!visible(field, clean)) {
                    continue; // hidden answers are never stored
                }
                Object value = answers.get(field.key());
                if (empty(value)) {
                    if (field.required()) {
                        bad(field.label() + " is required");
                    }
                    continue;
                }
                check(field, value);
                clean.put(field.key(), value);
            }
        }
        if (!known.containsAll(answers.keySet())) {
            bad("Unknown field in answers");
        }

        UUID versionId = db.sql("""
                SELECT v.id FROM form_definitions d JOIN form_versions v ON v.definition_id = d.id
                WHERE d.category_id = ? AND d.purpose = 'REGISTRATION' AND v.version = ?""")
                .params(formCategory, form.version()).query(UUID.class).single();

        db.sql("INSERT INTO form_submissions (version_id, business_id, answers) VALUES (?, ?, ?::jsonb)")
                .params(versionId, businessId, json.writeValueAsString(clean))
                .update();
    }

    public void saveAppointment(UUID appointmentId, UUID businessId, UUID categoryId,
                                Map<String, Object> answers) {
        ValidatedAnswers validated = validate(categoryId, FormController.Purpose.APPOINTMENT, answers);
        db.sql("""
                UPDATE appointments SET intake_version_id = ?, intake_answers = ?
                WHERE id = ? AND business_id = ?
                """)
                .params(validated.versionId(), json.writeValueAsString(validated.answers()),
                        appointmentId, businessId)
                .update();
    }

    private record ValidatedAnswers(UUID versionId, Map<String, Object> answers) {
    }

    private ValidatedAnswers validate(UUID categoryId, FormController.Purpose purpose,
                                      Map<String, Object> answers) {
        UUID formCategory = forms.formCategory(categoryId, purpose);
        boolean hasForm = db.sql("""
                SELECT count(*) FROM form_definitions d
                JOIN form_versions v ON v.definition_id = d.id AND v.status = 'PUBLISHED'
                WHERE d.category_id = ? AND d.purpose = ?
                """)
                .params(formCategory, purpose.name()).query(Integer.class).single() > 0;
        if (!hasForm) {
            if (!answers.isEmpty()) {
                bad("This category has no published form");
            }
            return new ValidatedAnswers(null, Map.of());
        }

        FormController.Form form = forms.read(formCategory, purpose);
        Map<String, Object> clean = new LinkedHashMap<>();
        Set<String> known = new HashSet<>();
        for (FormController.Section section : form.sections()) {
            for (FormController.Field field : section.fields()) {
                known.add(field.key());
                if (!visible(field, clean)) {
                    continue;
                }
                Object value = answers.get(field.key());
                if (empty(value)) {
                    if (field.required()) {
                        bad(field.label() + " is required");
                    }
                    continue;
                }
                check(field, value);
                clean.put(field.key(), value);
            }
        }
        if (!known.containsAll(answers.keySet())) {
            bad("Unknown field in answers");
        }

        UUID versionId = db.sql("""
                SELECT v.id FROM form_definitions d JOIN form_versions v ON v.definition_id = d.id
                WHERE d.category_id = ? AND d.purpose = ? AND v.version = ?
                """)
                .params(formCategory, purpose.name(), form.version()).query(UUID.class).single();
        return new ValidatedAnswers(versionId, clean);
    }

    private boolean visible(FormController.Field field, Map<String, Object> clean) {
        FormController.Visibility rule = field.visibility();
        if (rule == null) {
            return true;
        }
        Object current = clean.get(rule.field());
        String expected = String.valueOf(rule.value());
        if (current instanceof List<?> list) {
            return list.contains(expected);
        }
        return current != null && expected.equals(String.valueOf(current));
    }

    private boolean empty(Object value) {
        return value == null || Boolean.FALSE.equals(value)
                || (value instanceof String s && s.isBlank())
                || (value instanceof List<?> l && l.isEmpty());
    }

    private void check(FormController.Field field, Object value) {
        boolean valid = switch (field.type()) {
            case CHECKBOX, MULTI_SELECT -> {
                if (value instanceof List<?> list) {
                    yield field.options() != null && field.options().containsAll(list);
                }
                yield field.type() == FormController.FieldType.CHECKBOX && value instanceof Boolean;
            }
            case DROPDOWN, RADIO -> value instanceof String s && field.options().contains(s);
            case FILE, IMAGE -> false; // uploads are not built yet
            case NUMBER -> number(field, value);
            default -> value instanceof String s && text(field, s);
        };
        if (!valid) {
            bad("Invalid value for " + field.label());
        }
    }

    private boolean number(FormController.Field field, Object value) {
        try {
            BigDecimal number = new BigDecimal(String.valueOf(value));
            Object min = rule(field, "min");
            Object max = rule(field, "max");
            return (min == null || number.compareTo(new BigDecimal(min.toString())) >= 0)
                    && (max == null || number.compareTo(new BigDecimal(max.toString())) <= 0);
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private boolean text(FormController.Field field, String value) {
        Object max = rule(field, "maxLength");
        if (value.length() > (max instanceof Number n ? n.intValue() : 2000)) {
            return false;
        }
        try {
            return switch (field.type()) {
                case EMAIL -> value.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
                case MOBILE -> value.matches("[6-9]\\d{9}");
                case DATE -> LocalDate.parse(value) != null;
                case URL -> value.matches("https?://.+") && URI.create(value).getHost() != null;
                default -> true;
            };
        } catch (RuntimeException e) {
            return false;
        }
    }

    private Object rule(FormController.Field field, String name) {
        return field.validation() == null ? null : field.validation().get(name);
    }

    private void bad(String message) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}