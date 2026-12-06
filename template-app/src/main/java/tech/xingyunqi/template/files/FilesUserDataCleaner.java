package tech.xingyunqi.template.files;

import java.util.UUID;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.identity.UserDataCleaner;

@Component
class FilesUserDataCleaner implements UserDataCleaner {

    private final FileService files;

    FilesUserDataCleaner(FileService files) {
        this.files = files;
    }

    @Override
    public void deleteUserData(UUID userId) {
        files.deleteOwnedBy(userId);
    }
}
