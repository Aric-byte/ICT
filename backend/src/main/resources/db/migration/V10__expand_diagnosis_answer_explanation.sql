-- V10 扩容诊断解释字段，支持本地规则/MaaS 长回答落库（幂等：仅在当前上限小于目标值时变更）
DO $$
DECLARE
    current_length INTEGER;
BEGIN
    SELECT character_maximum_length
    INTO current_length
    FROM information_schema.columns
    WHERE table_schema = 'public'
      AND table_name = 'diagnosis_answer'
      AND column_name = 'explanation';

    IF current_length IS NOT NULL AND current_length < 200000 THEN
        ALTER TABLE diagnosis_answer ALTER COLUMN explanation TYPE VARCHAR(200000);
    END IF;
END $$;

COMMENT ON COLUMN diagnosis_answer.explanation IS '诊断解释正文；V10 扩容至 200000，落库前由 AnswerTextGuard 裁剪并标记';