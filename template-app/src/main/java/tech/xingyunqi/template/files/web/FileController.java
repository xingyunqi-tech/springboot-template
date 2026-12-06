package tech.xingyunqi.template.files.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tech.xingyunqi.template.files.FileService;
import tech.xingyunqi.template.platform.security.CurrentUser;

/** 约定 §11.5 上传与读取本人文件。 */
@RestController
@RequestMapping("/files")
@Tag(name = "files")
public class FileController {

    static final String UPLOAD_PATH = "/api/v1/files";

    private final FileService files;

    public FileController(FileService files) {
        this.files = files;
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "uploadFile")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public FileResponse uploadFile(@RequestPart("file") MultipartFile file, @RequestParam("purpose") String purpose) {
        try {
            return FileResponse.of(files.upload(
                    CurrentUser.require().id(),
                    purpose,
                    Objects.requireNonNullElse(file.getOriginalFilename(), ""),
                    file.getSize(),
                    file.getInputStream()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "getFile")
    @GetMapping("/{id}")
    public FileResponse getFile(@PathVariable UUID id) {
        return FileResponse.of(files.get(CurrentUser.require().id(), id));
    }
}
