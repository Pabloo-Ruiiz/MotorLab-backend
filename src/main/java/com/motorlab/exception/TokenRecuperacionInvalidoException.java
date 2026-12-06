package com.motorlab.exception;

import org.springframework.http.HttpStatus;

public class TokenRecuperacionInvalidoException extends ApiException {

    public TokenRecuperacionInvalidoException() {
        super(
                HttpStatus.BAD_REQUEST,
                "TOKEN_INVALIDO",
                "El enlace no es válido o ha caducado. Pide uno nuevo desde «¿Has olvidado tu contraseña?».",
                null);
    }
}
