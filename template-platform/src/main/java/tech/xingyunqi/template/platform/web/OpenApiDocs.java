package tech.xingyunqi.template.platform.web;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.core.converter.ResolvedSchema;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import jakarta.annotation.security.PermitAll;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;
import tech.xingyunqi.template.platform.security.OptionalAuthentication;

/**
 * 约定 §1 文档内容：成功响应描述 §2.1 信封，错误响应引用 {@code ErrorResponse}，422 引用 {@code ValidationErrorResponse}，非公开接口声明
 * {@code bearerAuth}。
 */
public final class OpenApiDocs implements OpenApiCustomizer, OperationCustomizer {

    public static final String BEARER = "bearerAuth";
    public static final String ERROR = "ErrorResponse";
    public static final String VALIDATION_ERROR = "ValidationErrorResponse";

    private static final String JSON = org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

    @Override
    public void customise(OpenAPI openApi) {
        Components components = openApi.getComponents() == null ? new Components() : openApi.getComponents();
        openApi.setComponents(components);
        components.addSecuritySchemes(
                BEARER,
                new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT"));
        register(components, ApiErrorBody.class);
        register(components, ValidationErrorBody.class);
    }

    @SuppressWarnings("rawtypes")
    private static void register(Components components, Class<?> type) {
        ResolvedSchema resolved = ModelConverters.getInstance(true).resolveAsResolvedSchema(new AnnotatedType(type));
        Map<String, Schema> referenced = resolved.referencedSchemas;
        if (referenced != null) {
            referenced.forEach(components::addSchemas);
        }
    }

    @Override
    public Operation customize(Operation operation, HandlerMethod handler) {
        if (!PlatformWeb.inBasePackage(handler.getBeanType())) {
            return operation;
        }
        boolean raw = AnnotatedElementUtils.hasAnnotation(handler.getMethod(), RawResponse.class)
                || AnnotatedElementUtils.hasAnnotation(handler.getBeanType(), RawResponse.class);
        boolean isPublic = AnnotatedElementUtils.hasAnnotation(handler.getMethod(), PermitAll.class)
                || AnnotatedElementUtils.hasAnnotation(handler.getBeanType(), PermitAll.class);
        ApiResponses responses = operation.getResponses() == null ? new ApiResponses() : operation.getResponses();
        ApiResponses result = new ApiResponses();
        for (Map.Entry<String, ApiResponse> entry : responses.entrySet()) {
            if (entry.getKey().startsWith("2")) {
                result.addApiResponse(entry.getKey(), raw ? entry.getValue() : envelope(entry.getValue()));
            }
        }
        if (result.isEmpty()) {
            result.addApiResponse("200", envelope(new ApiResponse().description("OK")));
        }
        boolean optionalAuth = AnnotatedElementUtils.hasAnnotation(handler.getMethod(), OptionalAuthentication.class)
                || AnnotatedElementUtils.hasAnnotation(handler.getBeanType(), OptionalAuthentication.class);
        if (optionalAuth) {
            operation.addSecurityItem(new SecurityRequirement());
            operation.addSecurityItem(new SecurityRequirement().addList(BEARER));
            result.addApiResponse("401", error("Unauthorized", ERROR));
        } else if (!isPublic) {
            operation.addSecurityItem(new SecurityRequirement().addList(BEARER));
            result.addApiResponse("401", error("Unauthorized", ERROR));
            result.addApiResponse("403", error("Forbidden", ERROR));
        }
        boolean hasInput = operation.getRequestBody() != null
                || (operation.getParameters() != null
                        && !operation.getParameters().isEmpty());
        if (hasInput) {
            result.addApiResponse("422", error("Validation failed", VALIDATION_ERROR));
        }
        result.addApiResponse("default", error("Error", ERROR));
        operation.setResponses(result);
        return operation;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    static ApiResponse envelope(ApiResponse response) {
        Schema data = null;
        Content content = response.getContent();
        if (content != null && !content.isEmpty()) {
            MediaType media = content.values().iterator().next();
            data = media.getSchema();
        }
        Schema dataSchema = data == null ? new Schema<>().types(Set.of("null")) : data;
        ObjectSchema envelope = new ObjectSchema();
        envelope.addProperty("code", new IntegerSchema().example(0));
        envelope.addProperty("message", new StringSchema().example("ok"));
        envelope.addProperty("data", dataSchema);
        envelope.setRequired(new ArrayList<>(List.of("code", "message", "data")));
        return new ApiResponse()
                .description(response.getDescription() == null ? "OK" : response.getDescription())
                .content(new Content().addMediaType(JSON, new MediaType().schema(envelope)));
    }

    @SuppressWarnings("rawtypes")
    static ApiResponse error(String description, String schema) {
        Schema reference = new Schema<>().$ref("#/components/schemas/" + schema);
        return new ApiResponse()
                .description(description)
                .content(new Content().addMediaType(JSON, new MediaType().schema(reference)));
    }
}
