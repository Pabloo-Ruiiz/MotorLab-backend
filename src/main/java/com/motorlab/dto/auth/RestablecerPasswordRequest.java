package com.motorlab.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Mismas reglas de contraseña que en el registro
public record RestablecerPasswordRequest(
        @NotBlank(message = "El token es obligatorio")
        @Size(max = 100, message = "El token no es válido")
        String token,
        @NotBlank(message = "La contraseña es obligatoria")
        @Size(min = 8, max = 72, message = "La contraseña debe tener entre 8 y 72 caracteres")
        String password) {
}
