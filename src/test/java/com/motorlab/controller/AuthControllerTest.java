package com.motorlab.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.motorlab.dto.auth.LoginRequest;
import com.motorlab.dto.auth.RegistroRequest;
import com.motorlab.entity.Usuario;
import com.motorlab.repository.UsuarioRepository;
import com.motorlab.support.IntegracionBase;

@AutoConfigureMockMvc
@TestPropertySource(properties = "app.jwt.secret=secreto-de-pruebas-con-mas-de-32-caracteres")
class AuthControllerTest extends IntegracionBase {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Test
    void loginSinVerificarDevuelve403() throws Exception {
        RegistroRequest solicitud = registro();
        mockMvc.perform(post("/api/v1/auth/registro")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(solicitud)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(
                                new LoginRequest(solicitud.email(), solicitud.password()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.codigo").value("EMAIL_NO_VERIFICADO"));
    }

    @Test
    void registroCorrectoDevuelve201() throws Exception {
        RegistroRequest solicitud = registro();

        mockMvc.perform(post("/api/v1/auth/registro")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(solicitud)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value(solicitud.email()));
    }

    @Test
    void registroConEmailRepetidoDevuelve409() throws Exception {
        RegistroRequest solicitud = registro();
        registrar(solicitud);

        mockMvc.perform(post("/api/v1/auth/registro")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(solicitud)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.codigo").value("EMAIL_DUPLICADO"));
    }

    @Test
    void registroSinPrivacidadDevuelve400ConDetalles() throws Exception {
        RegistroRequest solicitud = new RegistroRequest(
                "Usuario Prueba",
                emailUnico(),
                "600123456",
                "ClaveSegura123",
                false);

        mockMvc.perform(post("/api/v1/auth/registro")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(solicitud)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.codigo").value("VALIDACION"))
                .andExpect(jsonPath("$.error.detalles", hasSize(1)))
                .andExpect(jsonPath("$.error.detalles[0].campo").value("aceptaPrivacidad"));
    }

    @Test
    void loginCorrectoDevuelveToken() throws Exception {
        RegistroRequest solicitud = registro();
        registrar(solicitud);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(
                                new LoginRequest(solicitud.email(), solicitud.password()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token", not(emptyOrNullString())))
                .andExpect(jsonPath("$.usuario.email").value(solicitud.email()));
    }

    @Test
    void loginConPasswordErroneaDevuelve401() throws Exception {
        RegistroRequest solicitud = registro();
        registrar(solicitud);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(
                                new LoginRequest(solicitud.email(), "ClaveIncorrecta123"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void sextoIntentoDeLoginDevuelve429() throws Exception {
        LoginRequest solicitud = new LoginRequest(
                "usuario-inexistente-" + UUID.randomUUID() + "@example.com",
                "ClaveIncorrecta123");
        String ip = "198.51.100.10";

        for (int intento = 1; intento <= 5; intento++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .with(peticion -> {
                                peticion.setRemoteAddr(ip);
                                return peticion;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsBytes(solicitud)))
                    .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(peticion -> {
                            peticion.setRemoteAddr(ip);
                            return peticion;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(solicitud)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.codigo").value("DEMASIADOS_INTENTOS"));
    }

    @Test
    void yoSinTokenDevuelve401() throws Exception {
        mockMvc.perform(get("/api/v1/auth/yo"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void yoConTokenDevuelve200() throws Exception {
        RegistroRequest solicitud = registro();
        registrar(solicitud);
        String token = tokenDe(solicitud);

        mockMvc.perform(get("/api/v1/auth/yo")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(solicitud.email()));
    }

    @Test
    void recuperarPasswordRespondeIgualExistaONoLaCuenta() throws Exception {
        mockMvc.perform(post("/api/v1/auth/recuperar-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("email", emailUnico()))))
                .andExpect(status().isNoContent());

        RegistroRequest solicitud = registro();
        registrar(solicitud);
        mockMvc.perform(post("/api/v1/auth/recuperar-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("email", solicitud.email()))))
                .andExpect(status().isNoContent());

        Usuario usuario = usuarioRepository.findByEmail(solicitud.email()).orElseThrow();
        assertThat(usuario.getTokenRecuperacionHash()).hasSize(64);
    }

    @Test
    void restablecerPasswordPermiteEntrarConLaNuevaYSoloUnaVez() throws Exception {
        RegistroRequest solicitud = registro();
        registrar(solicitud);
        Usuario usuario = usuarioRepository.findByEmail(solicitud.email()).orElseThrow();
        usuario.setTokenRecuperacionHash(sha256("token-de-prueba"));
        usuario.setTokenRecuperacionExpira(LocalDateTime.now().plusMinutes(30));
        usuarioRepository.saveAndFlush(usuario);
        byte[] cuerpo = objectMapper.writeValueAsBytes(
                Map.of("token", "token-de-prueba", "password", "ClaveNueva456"));

        mockMvc.perform(post("/api/v1/auth/restablecer-password")
                        .with(desdeIp("203.0.113.25"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpo))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(desdeIp("203.0.113.25"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(
                                new LoginRequest(solicitud.email(), "ClaveNueva456"))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(desdeIp("203.0.113.25"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(
                                new LoginRequest(solicitud.email(), solicitud.password()))))
                .andExpect(status().isUnauthorized());

        // El enlace ya se ha usado
        mockMvc.perform(post("/api/v1/auth/restablecer-password")
                        .with(desdeIp("203.0.113.25"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpo))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.codigo").value("TOKEN_INVALIDO"));
    }

    @Test
    void restablecerPasswordConContrasenaCortaDevuelve400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/restablecer-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(
                                Map.of("token", "lo-que-sea", "password", "corta"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.codigo").value("VALIDACION"))
                .andExpect(jsonPath("$.error.detalles[0].campo").value("password"));
    }

    // Cada prueba que hace login usa su propia IP para no sumar intentos al límite de las demás
    private static RequestPostProcessor desdeIp(String ip) {
        return peticion -> {
            peticion.setRemoteAddr(ip);
            return peticion;
        };
    }

    private static String sha256(String texto) throws Exception {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8)));
    }

    private RegistroRequest registro() {
        return new RegistroRequest(
                "Usuario Prueba",
                emailUnico(),
                "600123456",
                "ClaveSegura123",
                true);
    }

    private String emailUnico() {
        return "pruebas+" + UUID.randomUUID() + "@example.com";
    }

    private void registrar(RegistroRequest solicitud) throws Exception {
        mockMvc.perform(post("/api/v1/auth/registro")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(solicitud)))
                .andExpect(status().isCreated());

        Usuario usuario = usuarioRepository.findByEmail(solicitud.email()).orElseThrow();
        usuario.setEmailVerificado(true);
        usuarioRepository.saveAndFlush(usuario);
    }

    private String tokenDe(RegistroRequest solicitud) throws Exception {
        MvcResult resultado = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(
                                new LoginRequest(solicitud.email(), solicitud.password()))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode respuesta = objectMapper.readTree(resultado.getResponse().getContentAsByteArray());
        return respuesta.get("token").asText();
    }
}
