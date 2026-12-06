package tech.xingyunqi.template.files.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.security.PermitAll;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tech.xingyunqi.template.files.FileContent;
import tech.xingyunqi.template.files.FileService;
import tech.xingyunqi.template.platform.web.RawResponse;

/** 约定 §11.5 {@code getFileContent}：签名查询参数鉴权，响应不包信封。 */
@RestController
@Tag(name = "files")
public class FileContentController {

    private final FileService files;

    public FileContentController(FileService files) {
        this.files = files;
    }

    @PermitAll
    @RawResponse
    @Operation(operationId = "getFileContent")
    @GetMapping("/files/{id}/content")
    public ResponseEntity<Resource> getFileContent(
            @PathVariable UUID id,
            @RequestParam(required = false) @Nullable String expires,
            @RequestParam(required = false) @Nullable String signature) {
        FileContent content = files.content(id, expires, signature);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(content.contentType()));
        headers.setContentLength(content.size());
        headers.set("X-Content-Type-Options", "nosniff");
        headers.setCacheControl("private, max-age=300");
        if (!content.contentType().startsWith("image/")) {
            headers.setContentDisposition(ContentDisposition.attachment()
                    .filename(content.name(), StandardCharsets.UTF_8)
                    .build());
        }
        InputStream stream = content.content();
        return ResponseEntity.ok().headers(headers).body(new InputStreamResource(stream));
    }
}
