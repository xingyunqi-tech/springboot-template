package tech.xingyunqi.template.${plural};

import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.security.Permissions;

/** 私有权限码：读写他人的 ${plural}，只授予 admin。 */
@Component
public class ${Entity}Permissions implements Permissions.Contributor {

    public static final String READ = "${name}:read";
    public static final String WRITE = "${name}:write";

    @Override
    public List<Permissions.Grant> permissions() {
        return List.of(new Permissions.Grant(READ, Set.of()), new Permissions.Grant(WRITE, Set.of()));
    }
}
