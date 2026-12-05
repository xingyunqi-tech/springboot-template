package tech.xingyunqi.template.platform.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.config.PlatformAutoConfiguration;
import tech.xingyunqi.template.platform.config.PlatformProperties;
import tech.xingyunqi.template.platform.security.password.PasswordHashing;
import tech.xingyunqi.template.platform.web.ErrorWriter;
import tech.xingyunqi.template.platform.web.PlatformWeb;
import tech.xingyunqi.template.platform.web.PlatformWebAutoConfiguration;

/**
 * 约定 §5、§6：运维端点链（{@code /metrics} 令牌）与 API 链（EdDSA access、吊销检查、公开接口忽略令牌、CORS），授权由方法安全 （{@code @PermitAll} /
 * {@code @PreAuthorize}）执行。
 */
@AutoConfiguration(
        after = {PlatformAutoConfiguration.class, PlatformWebAutoConfiguration.class},
        beforeName = {
            "org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.actuate.web.servlet.ManagementWebSecurityAutoConfiguration",
            "org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerAutoConfiguration",
            "org.springframework.boot.security.oauth2.server.resource.autoconfigure.web."
                    + "OAuth2ResourceServerWebSecurityAutoConfiguration"
        })
@EnableConfigurationProperties(AuthProperties.class)
public final class PlatformSecurityAutoConfiguration {

    public static final List<String> OPERATIONS_PATHS = List.of(MetricsTokenFilter.PATH, "/health", "/health/**");

    @Bean
    @ConditionalOnMissingBean
    RevocationStore revocationStore(ObjectProvider<StringRedisTemplate> redis, Clock clock) {
        StringRedisTemplate template = redis.getIfAvailable();
        return template == null ? new MemoryRevocationStore(clock) : new RedisRevocationStore(template);
    }

    @Bean
    @ConditionalOnText("app.auth.signing-key")
    @ConditionalOnMissingBean
    Ed25519Keys.SigningKey signingKey(AuthProperties properties) {
        return Ed25519Keys.signingKey(Objects.requireNonNull(properties.signingKey()));
    }

    @Bean
    @ConditionalOnText("app.auth.signing-key")
    @ConditionalOnMissingBean
    PasswordHashing passwordHashing(AuthProperties properties) {
        return new PasswordHashing(properties.passwordHashConcurrency());
    }

    @Bean
    @ConditionalOnMissingBean
    JWKSource<SecurityContext> jwkSource(AuthProperties properties) {
        if (properties.role() == AuthRole.VERIFIER) {
            return JwkSources.remote(Objects.requireNonNull(properties.jwksUrl()));
        }
        List<byte[]> keys = new ArrayList<>();
        keys.add(Ed25519Keys.signingKey(Objects.requireNonNull(properties.signingKey()))
                .publicKey());
        properties.verifyKeys().forEach(pem -> keys.add(Ed25519Keys.parsePublic(pem)));
        return JwkSources.local(keys);
    }

    @Bean
    @ConditionalOnMissingBean
    JwtDecoder jwtDecoder(
            JWKSource<SecurityContext> jwkSource, AuthProperties properties, RevocationStore revocations, Clock clock) {
        Set<JWSAlgorithm> accepted = EdDsa.algorithms(properties.acceptAlgs());
        return EdDsaJwtDecoders.create(jwkSource, accepted, properties, revocations, clock);
    }

    @Bean
    @ConditionalOnMissingBean
    PermissionRegistry permissionRegistry(ObjectProvider<Permissions.Contributor> contributors) {
        return new PermissionRegistry(contributors.orderedStream().toList());
    }

    /** 过滤器链、公开接口、方法安全与鉴权要求拦截器；只在 Servlet Web 应用中装配。 */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @EnableWebSecurity
    @EnableMethodSecurity(jsr250Enabled = true)
    static class Web {

        @Bean
        @ConditionalOnMissingBean
        PublicEndpoints publicEndpoints(
                @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping requestMappingHandlerMapping) {
            return new PublicEndpoints(requestMappingHandlerMapping);
        }

        @Bean
        SmartInitializingSingleton publicEndpointsCheck(PublicEndpoints publicEndpoints) {
            return publicEndpoints::scan;
        }

        @Bean
        @ConditionalOnMissingBean
        SecurityErrorHandlers securityErrorHandlers(ErrorWriter errors) {
            return new SecurityErrorHandlers(errors);
        }

        @Bean
        @Order(1)
        SecurityFilterChain operationsSecurityFilterChain(
                HttpSecurity http, PlatformProperties properties, ErrorWriter errors) throws Exception {
            List<RequestMatcher> paths = OPERATIONS_PATHS.stream()
                    .<RequestMatcher>map(
                            path -> PathPatternRequestMatcher.withDefaults().matcher(path))
                    .toList();
            return stateless(http)
                    .securityMatcher(new OrRequestMatcher(paths))
                    .authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll())
                    .addFilterBefore(
                            new MetricsTokenFilter(properties.metricsToken(), errors), AuthorizationFilter.class)
                    .build();
        }

        @Bean
        @Order(2)
        SecurityFilterChain apiSecurityFilterChain(
                HttpSecurity http,
                JwtDecoder jwtDecoder,
                PermissionRegistry permissions,
                PublicEndpoints publicEndpoints,
                SecurityErrorHandlers handlers,
                PlatformProperties properties)
                throws Exception {
            return stateless(http)
                    .cors(configurer -> configurer.configurationSource(Cors.source(properties)))
                    .oauth2ResourceServer(resourceServer -> resourceServer
                            .bearerTokenResolver(new PublicAwareBearerTokenResolver(publicEndpoints, jwtDecoder))
                            .authenticationEntryPoint(handlers)
                            .accessDeniedHandler(handlers)
                            .jwt(jwt -> jwt.decoder(jwtDecoder)
                                    .jwtAuthenticationConverter(new AccessTokenConverter(permissions))))
                    .exceptionHandling(exceptions ->
                            exceptions.authenticationEntryPoint(handlers).accessDeniedHandler(handlers))
                    .authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll())
                    .build();
        }

        @Bean
        WebMvcConfigurer platformSecurityWebMvcConfigurer(Clock clock) {
            return new WebMvcConfigurer() {
                @Override
                public void addInterceptors(InterceptorRegistry registry) {
                    registry.addInterceptor(new AuthRequirementsInterceptor(clock))
                            .order(PlatformWeb.AUTH_REQUIREMENTS_INTERCEPTOR_ORDER);
                }
            };
        }

        private static HttpSecurity stateless(HttpSecurity http) throws Exception {
            return http.csrf(AbstractHttpConfigurer::disable)
                    .httpBasic(AbstractHttpConfigurer::disable)
                    .formLogin(AbstractHttpConfigurer::disable)
                    .logout(AbstractHttpConfigurer::disable)
                    .requestCache(AbstractHttpConfigurer::disable)
                    .securityContext(context -> context.requireExplicitSave(true))
                    .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        }
    }
}
