package com.cloudlabcopilot.session.infrastructure.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 会话环境信息。
 *
 * <p>数据表为复合主键 (session_id, env_key)，此处将 session_id 标注为 MyBatis-Plus 主键以消除启动告警；
 * 禁止调用 selectById/updateById/deleteById，统一走 {@code selectByKey} 与带条件更新。
 */
@Data
@TableName("lab_session_environment_item")
public class EnvironmentItemEntity {

    @TableId(value = "session_id", type = IdType.INPUT)
    private String sessionId;

    private String envKey;
    private String envValue;
    private OffsetDateTime capturedAt;
    private OffsetDateTime updatedAt;
    private Integer rowVersion;
}
