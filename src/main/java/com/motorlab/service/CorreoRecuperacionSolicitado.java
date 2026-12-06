package com.motorlab.service;

// Igual que la verificación: el correo sale solo si la transacción llega a confirmarse
public record CorreoRecuperacionSolicitado(String email, String nombre, String token) {
}
