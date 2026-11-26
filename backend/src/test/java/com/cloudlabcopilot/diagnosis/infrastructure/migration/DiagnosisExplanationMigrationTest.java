package com.cloudlabcopilot.diagnosis.infrastructure.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.StreamUtils;

@SpringBootTest
@ActiveProfiles("test")
@DisplayName("V10 诊断解释字段扩容迁移")
class DiagnosisExplanationMigrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("V10 迁移已在测试库成功应用")
    void v10MigrationApplied() {
        Integer applied = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '10' AND success = true", Integer.class);
        assertThat(applied).isEqualTo(1);
    }

    @Test
    @DisplayName("explanation 列类型为 VARCHAR(200000)")
    void explanationExpanded() {
        Integer length = jdbcTemplate.queryForObject(
                "SELECT character_maximum_length FROM information_schema.columns "
                        + "WHERE table_schema = 'public' AND table_name = 'diagnosis_answer' AND column_name = 'explanation'",
                Integer.class);
        assertThat(length).isEqualTo(200000);
    }

    @Test
    @DisplayName("explanation 列注释已写入")
    void explanationCommentPresent() {
        String comment = jdbcTemplate.queryForObject(
                "SELECT col_description('diagnosis_answer'::regclass, ordinal_position) "
                        + "FROM information_schema.columns "
                        + "WHERE table_schema = 'public' AND table_name = 'diagnosis_answer' AND column_name = 'explanation'",
                String.class);
        assertThat(comment).contains("V10");
    }

    @Test
    @DisplayName("V10 幂等块重复执行不产生对象变更")
    void rerunIsIdempotent() throws Exception {
        String sql = StreamUtils.copyToString(
                new ClassPathResource("db/migration/V10__expand_diagnosis_answer_explanation.sql").getInputStream(),
                StandardCharsets.UTF_8);
        String doBlock = sql.substring(0, sql.indexOf("COMMENT ON"));

        jdbcTemplate.execute(doBlock);
        jdbcTemplate.execute(doBlock);

        Integer length = jdbcTemplate.queryForObject(
                "SELECT character_maximum_length FROM information_schema.columns "
                        + "WHERE table_schema = 'public' AND table_name = 'diagnosis_answer' AND column_name = 'explanation'",
                Integer.class);
        assertThat(length).isEqualTo(200000);
    }
}
