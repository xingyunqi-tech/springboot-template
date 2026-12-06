package tech.xingyunqi.template.${plural};

import java.util.UUID;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.identity.UserDataCleaner;

@Component
class ${Plural}UserDataCleaner implements UserDataCleaner {

    private final ${Entity}Service ${plural};

    ${Plural}UserDataCleaner(${Entity}Service ${plural}) {
        this.${plural} = ${plural};
    }

    @Override
    public void deleteUserData(UUID userId) {
        ${plural}.deleteOwnedBy(userId);
    }
}
