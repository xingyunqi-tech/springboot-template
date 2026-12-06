package tech.xingyunqi.template.todos;

import java.util.UUID;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.identity.UserDataCleaner;

@Component
class TodosUserDataCleaner implements UserDataCleaner {

    private final TodoService todos;

    TodosUserDataCleaner(TodoService todos) {
        this.todos = todos;
    }

    @Override
    public void deleteUserData(UUID userId) {
        todos.deleteOwnedBy(userId);
    }
}
