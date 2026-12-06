package com.motorlab.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.motorlab.entity.Usuario;
import com.motorlab.exception.TokenRecuperacionInvalidoException;
import com.motorlab.repository.UsuarioRepository;

/**
 * "¿Has olvidado tu contraseña?": envía un enlace de un solo uso y, con él, permite elegir otra contraseña.
 * Sigue el mismo diseño que la verificación del correo: en la base de datos solo se guarda el hash del token.
 */
@Service
public class RecuperacionPasswordService {

    static final Duration VIGENCIA_TOKEN = Duration.ofMinutes(30);
    static final Duration ESPERA_ENTRE_ENVIOS = Duration.ofSeconds(60);

    private static final int BYTES_TOKEN = 32;

    private final SecureRandom aleatorio = new SecureRandom();
    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventos;

    public RecuperacionPasswordService(
            UsuarioRepository usuarioRepository,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventos) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.eventos = eventos;
    }

    // No informa del resultado para no revelar qué correos están registrados
    @Transactional
    public void solicitar(String email) {
        usuarioRepository.findByEmail(AuthService.normalizarEmail(email))
                .filter(Usuario::isActivo)
                .filter(this::puedeRecibirOtroCorreo)
                .ifPresent(this::emitirToken);
    }

    @Transactional
    public void restablecer(String token, String nuevaPassword) {
        Usuario usuario = usuarioRepository.findByTokenRecuperacionHash(VerificacionEmailService.hash(token))
                .filter(Usuario::isActivo)
                .filter(candidato -> candidato.getTokenRecuperacionExpira().isAfter(LocalDateTime.now()))
                .orElseThrow(TokenRecuperacionInvalidoException::new);

        usuario.setPasswordHash(passwordEncoder.encode(nuevaPassword));
        usuario.setTokenRecuperacionHash(null);
        usuario.setTokenRecuperacionExpira(null);

        // Abrir el enlace demuestra que el correo es suyo: si aún no lo había confirmado, queda confirmado
        if (!usuario.isEmailVerificado()) {
            usuario.setEmailVerificado(true);
            usuario.setTokenVerificacionHash(null);
            usuario.setTokenVerificacionExpira(null);
        }
    }

    void emitirToken(Usuario usuario) {
        byte[] bytes = new byte[BYTES_TOKEN];
        aleatorio.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        usuario.setTokenRecuperacionHash(VerificacionEmailService.hash(token));
        usuario.setTokenRecuperacionExpira(LocalDateTime.now().plus(VIGENCIA_TOKEN));
        eventos.publishEvent(new CorreoRecuperacionSolicitado(usuario.getEmail(), usuario.getNombre(), token));
    }

    // Evita que alguien llene el buzón de otra persona pidiendo enlaces sin parar
    private boolean puedeRecibirOtroCorreo(Usuario usuario) {
        LocalDateTime expira = usuario.getTokenRecuperacionExpira();
        return expira == null
                || expira.minus(VIGENCIA_TOKEN).plus(ESPERA_ENTRE_ENVIOS).isBefore(LocalDateTime.now());
    }
}
