package com.jogakbo.global.config;

import com.jogakbo.domain.auth.controller.AppLinkController;
import com.jogakbo.domain.participation.controller.SandboxPaymentController;
import com.jogakbo.security.RestAccessDeniedHandler;
import com.jogakbo.security.RestAuthenticationEntryPoint;
import com.jogakbo.security.jwt.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import java.util.Map;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private static final String[] SWAGGER_PATHS = {
            "/swagger-ui.html",
            "/swagger-ui/**",
            "/v3/api-docs/**"
    };

    private final Environment environment;
    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(authorize -> {
                    authorize.requestMatchers(
                            "/actuator/health",
                            "/error",
                            "/api/v1/auth/**"
                    ).permitAll();
                    authorize.requestMatchers(HttpMethod.GET, "/actuator/health/readiness").permitAll();
                    authorize.requestMatchers(HttpMethod.GET, "/.well-known/apple-app-site-association",
                            "/.well-known/assetlinks.json", AppLinkController.RESET_PATH).permitAll();
                    authorize.requestMatchers(HttpMethod.POST, "/api/v1/payments/webhook/portone").permitAll();
                    authorize.requestMatchers(HttpMethod.GET, "/api/v1/terms").permitAll();
                    authorize.requestMatchers(HttpMethod.GET, "/api/v1/countries", "/api/v1/support/faqs", "/api/v1/artist-waits").permitAll();
                    authorize.requestMatchers(HttpMethod.GET, "/api/v1/rankings/artists", "/api/v1/rankings/projects").permitAll();
                    authorize.requestMatchers(HttpMethod.GET, "/api/v1/artists/{artistId:[0-9]+}/boats").permitAll();
                    authorize.requestMatchers(HttpMethod.GET, "/api/v1/files/*").permitAll();
                    // 지갑 · 마켓이 로그인 없이 읽는 탑승권 NFT 메타데이터
                    authorize.requestMatchers(HttpMethod.GET, "/api/v1/web3/passes/*").permitAll();
                    authorize.requestMatchers(HttpMethod.GET, "/api/v1/artists",
                            "/api/v1/artists/{artistId:[0-9]+}", "/api/v1/artists/{artistId:[0-9]+}/posts",
                            "/api/v1/posts/{postId:[0-9]+}", "/api/v1/artists/{artistId:[0-9]+}/reviews").permitAll();
                    authorize.requestMatchers(HttpMethod.GET, "/api/v1/projects",
                            "/api/v1/projects/{projectId:[0-9]+}",
                            "/api/v1/projects/{projectId:[0-9]+}/inquiries",
                            "/api/v1/surveys/{surveyId:[0-9]+}").permitAll();

                    if (SwaggerEnabledCondition.enabled(environment)) {
                        authorize.requestMatchers(SWAGGER_PATHS).permitAll();
                    }
                    if (environment.acceptsProfiles(Profiles.of("dev & !prod"))
                            && "127.0.0.1".equals(environment.getProperty("server.address"))) {
                        authorize.requestMatchers(HttpMethod.POST, SandboxPaymentController.PATH).permitAll();
                    }

                    authorize.requestMatchers("/api/v1/admin/**", "/api/v1/web3/admin/**").hasRole("ADMIN");
                    authorize.anyRequest().authenticated();
                })
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        // PBKDF2 supports the full 8~64 character contract without BCrypt's 72-byte limit.
        DelegatingPasswordEncoder encoder = new DelegatingPasswordEncoder("pbkdf2",
                Map.of("pbkdf2", Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8(),
                        "bcrypt", new BCryptPasswordEncoder()));
        encoder.setDefaultPasswordEncoderForMatches(new BCryptPasswordEncoder());
        return encoder;
    }
}
