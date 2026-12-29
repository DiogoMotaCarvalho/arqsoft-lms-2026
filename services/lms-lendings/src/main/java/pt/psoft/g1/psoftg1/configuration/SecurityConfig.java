package pt.psoft.g1.psoftg1.configuration;

import java.security.interfaces.RSAPublicKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.SecurityFilterChain;
import pt.psoft.g1.psoftg1.usermanagement.model.Role;

@EnableWebSecurity
@Configuration
@EnableMethodSecurity(securedEnabled = true, jsr250Enabled = true)
public class SecurityConfig {

    @Value("${jwt.public.key}")
    private RSAPublicKey rsaPublicKey;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(
                        exceptions ->
                                exceptions
                                        .authenticationEntryPoint(
                                                new BearerTokenAuthenticationEntryPoint())
                                        .accessDeniedHandler(new BearerTokenAccessDeniedHandler()))
                .authorizeHttpRequests(this::authorizeEndpoints)
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()));
        return http.build();
    }

    private void authorizeEndpoints(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry
                    auth) {
        auth.requestMatchers("/actuator/health/**", "/actuator/info")
                .permitAll()
                .requestMatchers("/api-docs/**", "/swagger-ui/**")
                .permitAll()
                .requestMatchers(HttpMethod.GET, "/api/readers/{year}/{seq}/lendings")
                .hasRole(Role.READER)
                .requestMatchers(HttpMethod.GET, "/api/lendings/overdue")
                .hasRole(Role.LIBRARIAN)
                .requestMatchers(HttpMethod.GET, "/api/lendings/{year}/{seq}")
                .hasAnyRole(Role.READER, Role.LIBRARIAN)
                .requestMatchers(HttpMethod.POST, "/api/lendings")
                .hasRole(Role.LIBRARIAN)
                .requestMatchers(HttpMethod.GET, "/api/lendings/avgDuration")
                .hasRole(Role.LIBRARIAN)
                .requestMatchers(HttpMethod.PATCH, "/api/lendings/{year}/{seq}/renew")
                .hasRole(Role.READER)
                .requestMatchers(HttpMethod.PATCH, "/api/lendings/{year}/{seq}")
                .hasRole(Role.READER)
                .requestMatchers(HttpMethod.POST, "/api/lendings/search")
                .hasRole(Role.LIBRARIAN)
                .requestMatchers(
                        HttpMethod.GET,
                        "/api/books/top5",
                        "/api/genres/lendingsPerMonthLastTwelveMonths",
                        "/api/genres/lendingsAverageDurationPerMonth")
                .hasRole(Role.LIBRARIAN)
                .requestMatchers("/**")
                .hasRole(Role.ADMIN)
                .anyRequest()
                .authenticated();
    }

    @Bean
    public JwtDecoder jwtDecoder() {
        return NimbusJwtDecoder.withPublicKey(this.rsaPublicKey).build();
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authoritiesConverter = new JwtGrantedAuthoritiesConverter();
        authoritiesConverter.setAuthoritiesClaimName("roles");
        authoritiesConverter.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authoritiesConverter);
        return converter;
    }
}
