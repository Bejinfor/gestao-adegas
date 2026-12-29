package pt.acv.adega.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/css/**", "/js/**", "/webjars/**", "/img/**", "/data/**").permitAll()
                .requestMatchers("/h2-console/**").permitAll()
                .requestMatchers("/utilizadores/**").hasRole("ADMIN")
                .requestMatchers("/admin/**").hasRole("ADMIN")
                .requestMatchers("/auditoria/**").hasRole("ADMIN")
                // Planeamento: ver é para todos; criar/alterar/eliminar só admin.
                .requestMatchers("/planeamento/nova", "/planeamento/*/editar").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/planeamento", "/planeamento/*/eliminar",
                        "/planeamento/linha/*/analise").hasRole("ADMIN")
                // Castas: consultar a lista é para todos (os ecrãs usam-na nas
                // caixas de escolha); criar, alterar e eliminar só o admin.
                .requestMatchers("/fichas/castas/nova", "/fichas/castas/*/editar").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/fichas/castas", "/fichas/castas/*/eliminar").hasRole("ADMIN")
                // Formatos de garrafa: ver e' para todos; criar/alterar/eliminar so' admin.
                .requestMatchers("/fichas/formatos-garrafa/novo", "/fichas/formatos-garrafa/*/editar").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/fichas/formatos-garrafa", "/fichas/formatos-garrafa/*/eliminar").hasRole("ADMIN")
                // Vinhos: escolher e' para todos; criar, alterar e eliminar so' o admin.
                .requestMatchers("/fichas/vinhos/novo", "/fichas/vinhos/*/editar", "/fichas/vinhos/classificar").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/fichas/vinhos", "/fichas/vinhos/*/eliminar").hasRole("ADMIN")
                // Saldo inicial de produtos (adega a meio): ver é para todos; alterar só admin.
                .requestMatchers("/produtos/mostos/saldo-inicial", "/produtos/mostos/*/editar",
                        "/produtos/engarrafados/saldo-inicial", "/produtos/engarrafados/*/editar").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/produtos/mostos/saldo-inicial", "/produtos/mostos/*/eliminar",
                        "/produtos/engarrafados/saldo-inicial", "/produtos/engarrafados/*/eliminar").hasRole("ADMIN")
                // Correção de volume de talhas/depósitos: só admin.
                .requestMatchers("/movimentos/correcao/**").hasRole("ADMIN")
                .anyRequest().authenticated()
            )
            .formLogin(form -> form
                .loginPage("/login")
                .defaultSuccessUrl("/", true)
                .permitAll()
            )
            .logout(logout -> logout
                .logoutRequestMatcher(new AntPathRequestMatcher("/logout"))
                .logoutSuccessUrl("/login?logout")
                .permitAll()
            )
            // Necessario para a consola H2 (usa frames) e para o form da consola
            .headers(h -> h.frameOptions(f -> f.sameOrigin()))
            .csrf(csrf -> csrf.ignoringRequestMatchers(new AntPathRequestMatcher("/h2-console/**")));
        return http.build();
    }
}
