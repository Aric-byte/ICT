-- V9 扩展知识卡片技术栈取值集合：补齐 JAVA / SPRING（幂等，可重复执行）
ALTER TABLE knowledge_card DROP CONSTRAINT IF EXISTS ck_knowledge_tech_stack;
ALTER TABLE knowledge_card ADD CONSTRAINT ck_knowledge_tech_stack
    CHECK (tech_stack IN ('JAVA', 'SPRING', 'OPENGAUSS', 'MYSQL', 'MYBATIS', 'OTHER'));