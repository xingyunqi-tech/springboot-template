package tech.xingyunqi.template.users.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.ListCrudRepository;

public interface UserIdentityRepository extends ListCrudRepository<UserIdentityEntity, UUID> {

    Optional<UserIdentityEntity> findByProviderAndSubject(String provider, String subject);

    /** 微信 {@code wechat_miniapp} 与 {@code wechat_app} 经 unionid 共用同一账号。 */
    @Query("SELECT * FROM user_identities WHERE union_id = :unionId"
            + " AND provider IN ('wechat_miniapp', 'wechat_app') ORDER BY created_at LIMIT 1")
    Optional<UserIdentityEntity> findWechatByUnionId(String unionId);

    List<UserIdentityEntity> findByUserId(UUID userId);

    @Modifying
    @Query("DELETE FROM user_identities WHERE user_id = :userId")
    int deleteByUserId(UUID userId);
}
