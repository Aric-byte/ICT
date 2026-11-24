package com.cloudlabcopilot;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/**
 * 分层架构守门测试。
 *
 * <p>约束来源：AGENTS.md 第一章第 7 条"分层与依赖铁律"。
 *
 * <p>已知分层豁免：diagnosis/application 与 retrieval/application 目前直接引用了
 * knowledge/infrastructure 的 Entity/Mapper，属于历史遗留违规，待 CL-05 统一改为经由
 * knowledge/domain/port 访问后，必须从 {@link #KNOWN_INFRA_EXCEPTIONS} 中移除。
 */
class ArchitectureTest {

    private static final List<String> BUSINESS_MODULES =
            List.of("diagnosis", "knowledge", "lab", "session", "safety", "retrieval");

    /** key = "源模块->目标模块"，value = 豁免的具体类全限定名。 */
    private static final java.util.Map<String, Set<String>> KNOWN_INFRA_EXCEPTIONS =
            java.util.Map.of(
                    "diagnosis->knowledge",
                    Set.of("com.cloudlabcopilot.diagnosis.application.DiagnosisService"),
                    "retrieval->knowledge",
                    Set.of("com.cloudlabcopilot.retrieval.application.RetrievalService"));

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.cloudlabcopilot");
    }

    @Test
    @DisplayName("规则一：domain 不得依赖本模块 infrastructure")
    void domainShouldNotDependOnOwnInfrastructure() {
        for (String module : BUSINESS_MODULES) {
            ArchRule rule = noClasses()
                    .that()
                    .resideInAPackage(".." + module + ".domain..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage(".." + module + ".infrastructure..")
                    .because("domain 只允许定义模型/规则/Port，具体技术实现必须落在 infrastructure")
                    .allowEmptyShould(true);
            assertDoesNotThrow(() -> rule.check(classes), "模块 " + module + " 违反 domain→infrastructure 约束");
        }
    }

    @Test
    @DisplayName("规则二：domain 不得依赖 Spring Web / HTTP / MyBatis / Jackson")
    void domainShouldNotDependOnFrameworkTypes() {
        for (String module : BUSINESS_MODULES) {
            ArchRule rule = noClasses()
                    .that()
                    .resideInAPackage(".." + module + ".domain..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework.web..",
                            "org.springframework.http..",
                            "com.baomidou..",
                            "com.fasterxml.jackson..")
                    .because("domain 必须保持框架无关，便于离线单测与领域复用")
                    .allowEmptyShould(true);
            assertDoesNotThrow(() -> rule.check(classes), "模块 " + module + " 的 domain 依赖了框架类型");
        }
    }

    @Test
    @DisplayName("规则三：跨模块不得直接引用他模块 infrastructure（既有豁免除外）")
    void modulesShouldNotDependOnOtherModuleInfrastructure() {
        for (String source : BUSINESS_MODULES) {
            for (String target : BUSINESS_MODULES) {
                if (source.equals(target)) {
                    continue;
                }
                Set<String> exceptions =
                        KNOWN_INFRA_EXCEPTIONS.getOrDefault(source + "->" + target, Set.of());
                DescribedPredicate<JavaClass> notExempt = new DescribedPredicate<>(
                        "不在既有分层豁免清单内的 " + source + " 类") {
                    @Override
                    public boolean test(JavaClass javaClass) {
                        return !exceptions.contains(javaClass.getFullName());
                    }
                };
                ArchRule rule = noClasses()
                        .that()
                        .resideInAPackage(".." + source + "..")
                        .and(notExempt)
                        .should()
                        .dependOnClassesThat()
                        .resideInAPackage(".." + target + ".infrastructure..")
                        .because("跨模块只能依赖对方的 api 或 domain/port，禁止穿透到 infrastructure")
                        .allowEmptyShould(true);
                assertDoesNotThrow(
                        () -> rule.check(classes),
                        "模块 " + source + " 违规引用了 " + target + ".infrastructure");
            }
        }
    }
}