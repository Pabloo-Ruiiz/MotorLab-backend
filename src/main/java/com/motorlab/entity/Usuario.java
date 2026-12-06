package com.motorlab.entity;

import java.time.LocalDateTime;

import com.motorlab.entity.enums.Rol;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "usuarios")
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, length = 100)
    private String nombre;

    @Column(nullable = false, length = 150)
    private String email;

    @Column(nullable = false, length = 20)
    private String telefono;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Rol rol = Rol.cliente;

    @Column(nullable = false)
    private boolean activo = true;

    // Solo el registro público crea cuentas sin verificar
    @Column(name = "email_verificado", nullable = false)
    private boolean emailVerificado = true;

    @Column(name = "token_verificacion_hash", length = 64)
    private String tokenVerificacionHash;

    @Column(name = "token_verificacion_expira")
    private LocalDateTime tokenVerificacionExpira;

    @Column(name = "token_recuperacion_hash", length = 64)
    private String tokenRecuperacionHash;

    @Column(name = "token_recuperacion_expira")
    private LocalDateTime tokenRecuperacionExpira;

    @Column(name = "consentimiento_en", insertable = false, updatable = false)
    private LocalDateTime consentimientoEn;

    @Column(name = "creado_en", insertable = false, updatable = false)
    private LocalDateTime creadoEn;

    public Usuario() {
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getTelefono() {
        return telefono;
    }

    public void setTelefono(String telefono) {
        this.telefono = telefono;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public Rol getRol() {
        return rol;
    }

    public void setRol(Rol rol) {
        this.rol = rol;
    }

    public boolean isActivo() {
        return activo;
    }

    public void setActivo(boolean activo) {
        this.activo = activo;
    }

    public boolean isEmailVerificado() {
        return emailVerificado;
    }

    public void setEmailVerificado(boolean emailVerificado) {
        this.emailVerificado = emailVerificado;
    }

    public String getTokenVerificacionHash() {
        return tokenVerificacionHash;
    }

    public void setTokenVerificacionHash(String tokenVerificacionHash) {
        this.tokenVerificacionHash = tokenVerificacionHash;
    }

    public LocalDateTime getTokenVerificacionExpira() {
        return tokenVerificacionExpira;
    }

    public void setTokenVerificacionExpira(LocalDateTime tokenVerificacionExpira) {
        this.tokenVerificacionExpira = tokenVerificacionExpira;
    }

    public String getTokenRecuperacionHash() {
        return tokenRecuperacionHash;
    }

    public void setTokenRecuperacionHash(String tokenRecuperacionHash) {
        this.tokenRecuperacionHash = tokenRecuperacionHash;
    }

    public LocalDateTime getTokenRecuperacionExpira() {
        return tokenRecuperacionExpira;
    }

    public void setTokenRecuperacionExpira(LocalDateTime tokenRecuperacionExpira) {
        this.tokenRecuperacionExpira = tokenRecuperacionExpira;
    }

    public LocalDateTime getConsentimientoEn() {
        return consentimientoEn;
    }

    public void setConsentimientoEn(LocalDateTime consentimientoEn) {
        this.consentimientoEn = consentimientoEn;
    }

    public LocalDateTime getCreadoEn() {
        return creadoEn;
    }

    public void setCreadoEn(LocalDateTime creadoEn) {
        this.creadoEn = creadoEn;
    }
}
