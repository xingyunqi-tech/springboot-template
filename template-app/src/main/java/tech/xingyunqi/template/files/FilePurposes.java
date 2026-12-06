package tech.xingyunqi.template.files;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** 约定 §11.5：内置 {@code avatar}，另加 {@link FilePurpose} bean。 */
@Component
public class FilePurposes {

    private final Map<String, FilePurpose> purposes;

    public FilePurposes(ObjectProvider<FilePurpose> declared) {
        Map<String, FilePurpose> all = new LinkedHashMap<>();
        all.put(FilePurpose.AVATAR.code(), FilePurpose.AVATAR);
        declared.orderedStream().forEach(purpose -> {
            if (all.putIfAbsent(purpose.code(), purpose) != null) {
                throw new IllegalStateException("Duplicate file purpose " + purpose.code());
            }
        });
        this.purposes = Map.copyOf(all);
    }

    public Optional<FilePurpose> find(String code) {
        return Optional.ofNullable(purposes.get(code));
    }

    public List<String> codes() {
        return purposes.keySet().stream().sorted().toList();
    }

    public long maxBytes() {
        return purposes.values().stream().mapToLong(FilePurpose::maxBytes).max().orElse(0);
    }
}
