package tech.xingyunqi.template.infrastructure.accountcleanup;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AccountCleanupMapper {

    @Insert("insert into account_cleanup (\"userId\", \"completedAt\") values (#{userId}, now())"
            + " on conflict (\"userId\") do update set \"completedAt\" = excluded.\"completedAt\"")
    void markCompleted(int userId);
}
