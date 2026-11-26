package com.cloudlabcopilot.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("V9 知识卡片技术栈约束迁移")
class KnowledgeTechStackMigrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private void insertCard(String techStack) {
        jdbcTemplate.update(
                "INSERT INTO knowledge_card (tech_stack, title, symptom, safe_next_step, case_origin, source_type, source_ref)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                techStack,
                "V9 迁移测试卡片",
                "症状描述",
                "最小安全下一步",
                "DERIVED",
                "DEMO_DOC",
                "demo/v9/" + UUID.randomUUID());
    }

    @Test
    @DisplayName("V9 迁移已在测试库成功应用")
    void v9MigrationApplied() {
        Integer applied = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '9' AND success = true", Integer.class);
        assertThat(applied).isEqualTo(1);
    }

    @Test
    @DisplayName("JAVA 与 SPRING 技术栈可正常写入")
    void acceptsJavaAndSpring() {
        insertCard("JAVA");
        insertCard("SPRING");

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM knowledge_card WHERE tech_stack IN ('JAVA', 'SPRING')", Integer.class);
        assertThat(count).isGreaterThanOrEqualTo(2);
    }

    @Test
    @DisplayName("未在取值集合内的技术栈被 CHECK 约束拒绝")
    void rejectsUnknownTechStack() {
        assertThatThrownBy(() -> insertCard("RUST")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("约束定义唯一，重复迁移不产生重复约束")
    void keepsSingleConstraintDefinition() {
        Integer constraints = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pg_constraint WHERE conname = 'ck_knowledge_tech_stack'", Integer.class);
        assertThat(constraints).isEqualTo(1);
    }
}
