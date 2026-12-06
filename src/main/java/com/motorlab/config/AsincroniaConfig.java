package com.motorlab.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Activa los métodos @Async (envío del correo de verificación en segundo plano).
 *
 * En Cloud Run con facturación por petición la CPU se frena en cuanto se envía la respuesta,
 * así que el trabajo en segundo plano puede quedarse a medias. Allí se arranca con
 * APP_ASYNC_ENABLED=false y el correo se envía dentro de la propia petición.
 */
@Configuration
@EnableAsync
@ConditionalOnProperty(name = "app.async.enabled", havingValue = "true", matchIfMissing = true)
public class AsincroniaConfig {
}
