package linknote.model;

import java.util.*;

/** Validated plain YAML/JSON values. Null explicitly means unknown. */
public final class PaperData {
    public static final List<String> EDITABLE = List.of("authors", "year", "venue", "doi", "url",
            "research_question", "method", "contributions", "limitations", "evidence_scope");
    public static final Set<String> LISTS = Set.of("authors", "contributions", "limitations", "unknown_fields");
    private final Map<String, Object> fields;
    public PaperData(Map<String, Object> input) {
        Map<String, Object> copy = new LinkedHashMap<>();
        for (String field : EDITABLE) copy.put(field, LISTS.contains(field) ? List.of() : null);
        copy.put("evidence_scope", "abstract");
        copy.put("unknown_fields", List.of("authors", "year", "venue", "doi", "url", "research_question", "method", "contributions", "limitations"));
        copy.put("sources", List.of());
        copy.putAll(input);
        for (String field : LISTS) {
            Object value = copy.get(field);
            if (!(value instanceof List<?> list) || list.stream().anyMatch(item -> !(item instanceof String)))
                throw new IllegalArgumentException(field + " 必须为字符串列表");
            copy.put(field, List.copyOf((List<?>) value));
        }
        for (String field : EDITABLE) {
            Object value = copy.get(field);
            if (field.equals("year")) {
                if (value != null && (!(value instanceof Integer year) || year < 1000 || year > 9999))
                    throw new IllegalArgumentException("year 必须为空或四位整数");
            } else if (!LISTS.contains(field) && value != null && !(value instanceof String)) {
                throw new IllegalArgumentException(field + " 必须为空或文本");
            }
        }
        if (!Set.of("abstract", "excerpt", "full_text").contains(copy.get("evidence_scope")))
            throw new IllegalArgumentException("材料范围必须为 abstract / excerpt / full_text");
        if (!(copy.get("sources") instanceof List<?> sources) || sources.stream().anyMatch(item -> !(item instanceof Map)))
            throw new IllegalArgumentException("sources 必须为来源记录列表");
        Map<String, Object> frozen = new LinkedHashMap<>();
        copy.forEach((key, value) -> frozen.put(key, freeze(value)));
        fields = Collections.unmodifiableMap(frozen);
    }
    private static Object freeze(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<Object, Object> copy = new LinkedHashMap<>(); map.forEach((key, item) -> copy.put(key, freeze(item)));
            return Collections.unmodifiableMap(copy);
        }
        if (value instanceof List<?> list) return list.stream().map(PaperData::freeze).toList();
        return value;
    }
    public static PaperData empty() { return new PaperData(Map.of()); }
    public Map<String, Object> fields() { return fields; }
    public Object value(String field) { return fields.get(field); }
    public String display(String field) {
        Object value = value(field);
        return value == null ? "" : value instanceof List<?> list
                ? String.join("; ", list.stream().map(Object::toString).toList()) : value.toString();
    }
    public PaperData withText(Map<String, String> edits) {
        Map<String, Object> changed = new LinkedHashMap<>(fields);
        List<String> unknown = new ArrayList<>();
        List<Map<?, ?>> sources = new ArrayList<>();
        for (String field : EDITABLE) {
            String text = edits.getOrDefault(field, display(field)).strip();
            Object value;
            if (LISTS.contains(field)) value = text.isEmpty() ? List.of() : Arrays.stream(text.split("[;；\n]")).map(String::strip).filter(s -> !s.isEmpty()).toList();
            else if (field.equals("year")) value = text.isEmpty() ? null : Integer.valueOf(text);
            else value = text.isEmpty() ? null : text;
            changed.put(field, value);
            if (value == null || value instanceof List<?> list && list.isEmpty()) unknown.add(field);
        }
        for (Object source : (List<?>) fields.get("sources")) {
            Map<?, ?> record = (Map<?, ?>) source;
            String field = String.valueOf(record.get("field"));
            if (Objects.equals(fields.get(field), changed.get(field))) sources.add(record);
        }
        changed.put("unknown_fields", unknown);
        changed.put("sources", sources);
        return new PaperData(changed);
    }
    /** Application owns source verification; model-supplied flags never become trusted. */
    public PaperData accept(PaperData suggestion, Set<String> selected) {
        Map<String, Object> result = new LinkedHashMap<>(fields);
        List<Object> sources = new ArrayList<>((List<?>) fields.get("sources"));
        for (String field : selected) {
            if (!EDITABLE.contains(field)) throw new IllegalArgumentException("不允许的字段 " + field);
            Object value = suggestion.value(field);
            if (value == null || value instanceof List<?> list && list.isEmpty()) continue;
            result.put(field, value);
            sources.removeIf(item -> Objects.equals(((Map<?, ?>) item).get("field"), field));
            sources.add(Map.of("field", field, "kind", "ai", "locator", "用户提供的材料（需逐项核验）", "verified", false));
        }
        result.put("unknown_fields", EDITABLE.stream().filter(field -> {
            Object value = result.get(field);
            return value == null || value instanceof List<?> list && list.isEmpty();
        }).toList());
        result.put("sources", sources);
        return new PaperData(result);
    }
}
