package tech.xingyunqi.template.infrastructure.scheduler;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CleanupMapper {

    @Delete("delete from session where \"deletedAt\" is not null and \"deletedAt\" < now() - interval '7 days'")
    int deleteOldSessions();
}
