package com.motorlab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.motorlab.entity.Usuario;
import com.motorlab.exception.TokenRecuperacionInvalidoException;
import com.motorlab.repository.UsuarioRepository;

class RecuperacionPasswordServiceTest {

    private static final String EMAIL = "laura@cliente.example";

    private final UsuarioRepository repositorio = mock(UsuarioRepository.class);
    private final ApplicationEventPublisher eventos = mock(ApplicationEventPublisher.class);
    private final PasswordEncoder codificador = new BCryptPasswordEncoder(4);
    private final RecuperacionPasswordService servicio =
            new RecuperacionPasswordService(repositorio, codificador, eventos);

    private Usuario usuario() {
        Usuario usuario = new Usuario();
        usuario.setEmail(EMAIL);
        usuario.setNombre("Laura");
        usuario.setPasswordHash(codificador.encode("ClaveAntigua123"));
        return usuario;
    }

    private Usuario conToken(String token, LocalDateTime expira) {
        Usuario usuario = usuario();
        usuario.setTokenRecuperacionHash(VerificacionEmailService.hash(token));
        usuario.setTokenRecuperacionExpira(expira);
        when(repositorio.findByTokenRecuperacionHash(VerificacionEmailService.hash(token)))
                .thenReturn(Optional.of(usuario));
        return usuario;
    }

    @Test
    void solicitarGuardaSoloElHashYEnviaElToken() {
        Usuario usuario = usuario();
        when(repositorio.findByEmail(EMAIL)).thenReturn(Optional.of(usuario));

        servicio.solicitar(" Laura@Cliente.example ");

        ArgumentCaptor<CorreoRecuperacionSolicitado> evento =
                ArgumentCaptor.forClass(CorreoRecuperacionSolicitado.class);
        verify(eventos).publishEvent(evento.capture());
        String token = evento.getValue().token();
        assertThat(evento.getValue().email()).isEqualTo(EMAIL);
        assertThat(usuario.getTokenRecuperacionHash())
                .isNotEqualTo(token)
                .isEqualTo(VerificacionEmailService.hash(token));
        assertThat(usuario.getTokenRecuperacionExpira())
                .isAfter(LocalDateTime.now().plusMinutes(29))
                .isBefore(LocalDateTime.now().plusMinutes(31));
    }

    @Test
    void solicitarConUnCorreoDesconocidoNoEnviaNada() {
        when(repositorio.findByEmail(any())).thenReturn(Optional.empty());

        servicio.solicitar("nadie@cliente.example");

        verify(eventos, never()).publishEvent(any());
    }

    @Test
    void solicitarConUnaCuentaDadaDeBajaNoEnviaNada() {
        Usuario usuario = usuario();
        usuario.setActivo(false);
        when(repositorio.findByEmail(EMAIL)).thenReturn(Optional.of(usuario));

        servicio.solicitar(EMAIL);

        verify(eventos, never()).publishEvent(any());
        assertThat(usuario.getTokenRecuperacionHash()).isNull();
    }

    @Test
    void dosSolicitudesSeguidasSoloEnvianUnCorreo() {
        Usuario usuario = usuario();
        when(repositorio.findByEmail(EMAIL)).thenReturn(Optional.of(usuario));

        servicio.solicitar(EMAIL);
        servicio.solicitar(EMAIL);

        verify(eventos, times(1)).publishEvent(any(CorreoRecuperacionSolicitado.class));
    }

    @Test
    void restablecerCambiaLaContrasenaYConsumeElToken() {
        Usuario usuario = conToken("abc", LocalDateTime.now().plusMinutes(10));

        servicio.restablecer("abc", "ClaveNueva456");

        assertThat(codificador.matches("ClaveNueva456", usuario.getPasswordHash())).isTrue();
        assertThat(codificador.matches("ClaveAntigua123", usuario.getPasswordHash())).isFalse();
        assertThat(usuario.getTokenRecuperacionHash()).isNull();
        assertThat(usuario.getTokenRecuperacionExpira()).isNull();
    }

    @Test
    void restablecerConfirmaElCorreoSiAunNoLoEstaba() {
        Usuario usuario = conToken("abc", LocalDateTime.now().plusMinutes(10));
        usuario.setEmailVerificado(false);
        usuario.setTokenVerificacionHash("hash-de-verificacion");

        servicio.restablecer("abc", "ClaveNueva456");

        assertThat(usuario.isEmailVerificado()).isTrue();
        assertThat(usuario.getTokenVerificacionHash()).isNull();
    }

    @Test
    void unTokenCaducadoNoCambiaLaContrasena() {
        Usuario usuario = conToken("abc", LocalDateTime.now().minusMinutes(1));
        String hashAnterior = usuario.getPasswordHash();

        assertThatThrownBy(() -> servicio.restablecer("abc", "ClaveNueva456"))
                .isInstanceOf(TokenRecuperacionInvalidoException.class);
        assertThat(usuario.getPasswordHash()).isEqualTo(hashAnterior);
    }

    @Test
    void unaCuentaDadaDeBajaNoPuedeCambiarLaContrasena() {
        Usuario usuario = conToken("abc", LocalDateTime.now().plusMinutes(10));
        usuario.setActivo(false);

        assertThatThrownBy(() -> servicio.restablecer("abc", "ClaveNueva456"))
                .isInstanceOf(TokenRecuperacionInvalidoException.class);
    }

    @Test
    void unTokenDesconocidoNoCambiaNada() {
        when(repositorio.findByTokenRecuperacionHash(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.restablecer("desconocido", "ClaveNueva456"))
                .isInstanceOf(TokenRecuperacionInvalidoException.class);
    }
}
