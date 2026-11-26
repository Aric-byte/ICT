package com.cloudlabcopilot.session.infrastructure.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

import com.cloudlabcopilot.session.infrastructure.entity.EnvironmentItemEntity;

public interface EnvironmentItemMapper extends BaseMapper<EnvironmentItemEntity> {

    @Select("SELECT * FROM lab_session_environment_item WHERE session_id = #{sessionId} AND env_key = #{envKey}")
    EnvironmentItemEntity selectByKey(@Param("sessionId") String sessionId, @Param("envKey") String envKey);
}
