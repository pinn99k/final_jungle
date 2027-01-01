package com.tcomuse.product;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.product.ProductEvidence.Answer;
import com.tcomuse.search.ProductTextReader;
import java.io.UncheckedIOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 말이 맞는지 견줄 상품 정보를 읽는다. 가격과 재고는 부른 순간의 값이다. */
@Repository
public class ProductEvidenceQuery {

    private static final TypeReference<Map<String, JsonNode>> ANSWERS = new TypeReference<>() {};

    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final ProductForms forms;
    private final ProductTextReader reader;

    ProductEvidenceQuery(
            JdbcClient jdbc, ObjectMapper json, ProductForms forms, ProductTextReader reader) {
        this.jdbc = jdbc;
        this.json = json;
        this.forms = forms;
        this.reader = reader;
    }

    /** 이 방송에 담은 상품이 아니면 비어 있다. */
    public Optional<ProductEvidence> find(long broadcastId, long productId) {
        return jdbc.sql(
                        """
                        SELECT p.id, p.name, p.kind_id, p.price, p.description, p.material, p.care,
                               p.size_guide, p.details
                        FROM products p
                        JOIN broadcast_products bp ON bp.product_id = p.id
                        WHERE p.id = :product AND bp.broadcast_id = :broadcast
                        """)
                .param("product", productId)
                .param("broadcast", broadcastId)
                .query(this::read)
                .optional();
    }

    private ProductEvidence read(ResultSet row, int number) throws SQLException {
        long id = row.getLong("id");
        Long kindId = row.getObject("kind_id", Long.class);
        ProductDetails details =
                new ProductDetails(
                        row.getString("material"),
                        row.getString("care"),
                        row.getString("size_guide"),
                        readAnswers(row.getString("details")));
        return new ProductEvidence(
                id,
                row.getString("name"),
                reader.nameOf(kindId).orElse(null),
                row.getInt("price"),
                row.getString("description"),
                findOptions(id),
                answersOf(kindId, details.answers()));
    }

    private List<Answer> answersOf(Long kindId, Map<String, JsonNode> answers) {
        return forms.questionsOf(kindId).stream()
                .filter(question -> answers.containsKey(question.key()))
                .map(question -> {
                    JsonNode answer = answers.get(question.key());
                    return new Answer(
                            question.key(),
                            question.label(),
                            question.show(answer),
                            question.type() == ProductQuestion.Type.CHOICE
                                    ? answer.asText()
                                    : null);
                })
                .toList();
    }

    private List<ProductOption> findOptions(long productId) {
        return jdbc.sql(
                        """
                        SELECT color, size, stock FROM product_options
                        WHERE product_id = :product ORDER BY id
                        """)
                .param("product", productId)
                .query(ProductOption.class)
                .list();
    }

    private Map<String, JsonNode> readAnswers(String details) {
        try {
            return json.readValue(details, ANSWERS);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }
}
