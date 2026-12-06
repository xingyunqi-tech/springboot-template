package tech.xingyunqi.template.todos;

import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.security.Permissions;

/** 私有权限码：读写他人的 todos，只授予 admin。 */
@Component
public class TodoPermissions implements Permissions.Contributor {

    public static final String READ = "todo:read";
    public static final String WRITE = "todo:write";

    @Override
    public List<Permissions.Grant> permissions() {
        return List.of(new Permissions.Grant(READ, Set.of()), new Permissions.Grant(WRITE, Set.of()));
    }
}
