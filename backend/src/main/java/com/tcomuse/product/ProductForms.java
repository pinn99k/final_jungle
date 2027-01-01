package com.tcomuse.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.search.ProductTextReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

/** 종류마다 무엇을 더 물을지({@code product/questions.yml}). */
@Component
class ProductForms {

    private static final String LIST = "product/questions.yml";

    private final Map<String, ProductForm> formsByKind = new HashMap<>();
    private final ProductForm other;
    private final List<ProductQuestion> questions;
    private final ProductTextReader reader;

    ProductForms(ProductTextReader reader, ObjectMapper json) {
        this.reader = reader;
        Written written = json.convertValue(read(), Written.class);
        written.forms()
                .forEach(form -> {
                    ProductForm made = written.make(form, json);
                    form.kinds()
                            .forEach(kind -> {
                                if (formsByKind.put(kind, made) != null) {
                                    throw new IllegalStateException(
                                            kind + "가 " + LIST + "에 두 번 있다");
                                }
                            });
                });
        this.other = written.make(written.other(), json);
        this.questions = written.make(List.copyOf(written.questions().keySet()), false, json);
    }

    /** 종류가 없거나 따로 정한 것이 없으면 어느 상품에나 묻는 것을 준다. */
    ProductForm of(Long kindId) {
        return reader.nameOf(kindId)
                .map(kind -> formsByKind.getOrDefault(kind, other))
                .orElse(other);
    }

    /** 기업이 적은 것을 상품 화면에 보일 말로 바꾼다. */
    ProductFacts read(Long kindId, Map<String, JsonNode> answers, List<ProductOption> options) {
        return ProductFacts.of(of(kindId), questions, answers, options);
    }

    /** 이 종류에 묻는 것과, 올린 뒤에 질문표가 바뀌어 지금은 묻지 않는 것까지. 같은 질문은 이 종류의 말을 쓴다. */
    Collection<ProductQuestion> questionsOf(Long kindId) {
        Map<String, ProductQuestion> byKey = new LinkedHashMap<>();
        Stream.concat(of(kindId).questions(), questions.stream())
                .forEach(question -> byKey.putIfAbsent(question.key(), question));
        return byKey.values();
    }

    ProductFacts readWithKind(
            String kind, Map<String, JsonNode> answers, List<ProductOption> options) {
        var form = kind == null ? other : formsByKind.getOrDefault(kind, other);
        return ProductFacts.of(form, questions, answers, options);
    }

    Map<String, ProductForm> byKind() {
        return Map.copyOf(formsByKind);
    }

    private static Object read() {
        try (InputStream file = new ClassPathResource(LIST).getInputStream()) {
            return new Yaml().load(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 파일에 적힌 모양. */
    private record Written(
            Map<String, Map<String, Object>> questions,
            List<WrittenForm> forms,
            WrittenForm other) {

        ProductForm make(WrittenForm form, ObjectMapper json) {
            List<ProductQuestion> features = make(form.features(), false, json);
            List<ProductQuestion> notices = make(form.notices(), true, json);
            return new ProductForm(
                    form.name(),
                    form.basis(),
                    form.automaticApproval(),
                    Stream.concat(notices.stream(), features.stream())
                            .filter(Written::isColor)
                            .findFirst()
                            .orElse(null),
                    form.sizes(),
                    features.stream().filter(question -> !isColor(question)).toList(),
                    notices.stream().filter(question -> !isColor(question)).toList(),
                    form.originIn(),
                    form.notBothNone() == null ? List.of() : form.notBothNone());
        }

        private static boolean isColor(ProductQuestion question) {
            return question.type() == ProductQuestion.Type.COLOR;
        }

        private List<ProductQuestion> make(
                List<Object> asked, boolean required, ObjectMapper json) {
            return asked.stream().map(each -> make(each, required, json)).toList();
        }

        /**
         * @param asked 질문의 이름이거나, 이름({@code key})과 이 묶음에서만 바꿀 것
         */
        private ProductQuestion make(Object asked, boolean required, ObjectMapper json) {
            Map<?, ?> changed = asked instanceof Map<?, ?> map ? map : Map.of("key", asked);
            Map<String, Object> question = questions.get(String.valueOf(changed.get("key")));
            if (question == null) {
                throw new IllegalStateException(asked + "이라는 질문이 " + LIST + "에 없다");
            }
            Map<Object, Object> merged = new HashMap<>(question);
            merged.putAll(changed);
            merged.put("required", required);
            return json.convertValue(merged, ProductQuestion.class);
        }
    }

    private record WrittenForm(
            String name,
            String basis,
            boolean automaticApproval,
            List<String> kinds,
            List<String> sizes,
            List<Object> features,
            List<Object> notices,
            String originIn,
            List<List<String>> notBothNone) {}
}
