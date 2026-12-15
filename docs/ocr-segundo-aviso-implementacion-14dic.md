# Segundo aviso a OCR: detalle de implementación (lado portal)

14 de diciembre de 2026 · Complementa a `docs/ocr-segundo-aviso-dictamen-11dic.md` (lo que se le preguntó a OCR).

**Estado (14-dic, tarde): PROGRAMADO, sin commit.** OCR contestó (respuesta del 14-dic): acepta `PENDIENTE_ESTUDIOS`, acepta el segundo aviso con el **mismo cuerpo** (opción a), el último gana, y no lo rechaza (solo 422 fuera de catálogo y 401 firma). Se implementó así:
- `SolicitudExamenService.actualizarFinalizada`: si la solicitud estaba en `pendiente_estudios` y el dictamen nuevo no, llama a `OcrWebhookService.programarSegundoAviso` (lo mismo que «Reenviar»).
- Fechas: opción a (la solicitud toma la fecha de la última finalización; no hace falta SQL).
- Interruptor `portal.ocr.segundo-aviso.activo`, **encendido por omisión** porque OCR ya lo acepta.
- Los envíos viejos aún en cola se marcan AGOTADO («Reemplazado por el segundo aviso») y un reintento viejo no se reprograma si ya hay un envío más nuevo: así el pendiente nunca llega después del definitivo.
- No hizo falta 2.5 (OCR no rechaza el segundo aviso).

Lo que sigue es el diseño original, como referencia.

**Alcance decidido (11-dic):** solo el cambio de **«Pendiente estudios» a otro dictamen**. Si aparece otro flujo de cambio de dictamen, se revisa aparte.

---

## 1. Cómo funciona hoy

1. OCR crea la solicitud: `SERV_MED_EXAMEN_SOLICITUD` en estado `PENDIENTE`.
2. El médico abre el examen inicial y la solicitud pasa a `EN_CAPTURA`.
3. Al **finalizar** el examen inicial, `ExamenInicialService.finalizar` publica el evento `ExamenInicialFinalizado(nss, dictamen)`.
4. `SolicitudExamenService.alFinalizar` escucha ese evento:
   - busca la solicitud **viva** del NSS (`repo.activaPorNss`: `PENDIENTE` o `EN_CAPTURA`);
   - la cierra (`repo.finalizar`: `ESTATUS = FINALIZADO`, `DICTAMEN`, `FECHA_EXAMEN`, `HISTORICO_ID`);
   - programa el aviso (`OcrWebhookService.programar`), que queda en `SERV_MED_INTEGRACION_ENVIO`;
   - el job de cada minuto lo manda, con reintentos a 1, 5, 15, 60 y 360 minutos.

**Cómo se libera un «Pendiente estudios».** El mensaje de la pantalla dice: «Cuando lleguen los estudios, aplica un nuevo examen inicial con el dictamen definitivo». Es decir, se **vuelve a finalizar** un examen inicial del mismo NSS.

**El hueco.** En ese segundo finalizar, la solicitud ya está `FINALIZADO` y `activaPorNss` no la encuentra. `alFinalizar` termina sin hacer nada, y por eso:
- OCR no recibe el dictamen nuevo;
- la bandeja EMNI sigue mostrando «Pendiente estudios», porque lee `SERV_MED_EXAMEN_SOLICITUD.DICTAMEN`.

## 2. Cambio propuesto

### 2.1 `SolicitudExamenService.alFinalizar`

Cuando **no** hay solicitud viva para el NSS:

1. Buscar la **última solicitud `FINALIZADO` del NSS con `DICTAMEN = 'pendiente_estudios'`**. Es un método nuevo en el repositorio, `ultimaPendienteEstudiosPorNss(nss)`: la más reciente por `FECHA_EXAMEN`.
2. Si existe y el dictamen nuevo **no** es `pendiente_estudios`:
   - actualizar la solicitud (método nuevo, `actualizarDictamen`): `DICTAMEN` nuevo y `HISTORICO_ID` del examen nuevo. El `ESTATUS` sigue `FINALIZADO`. `FECHA_EXAMEN` está por decidir (ver 2.3);
   - registrar en la auditoría: solicitud, dictamen anterior, dictamen nuevo y usuario;
   - si el interruptor está encendido (2.4), programar el segundo aviso.
3. Si el dictamen nuevo **también** es `pendiente_estudios`: no se hace nada, porque para OCR no cambia nada.
4. Si no existe una solicitud así (un examen directo, sin OCR): no se hace nada, igual que hoy.

Como hoy, cualquier error en este paso **no** afecta el guardado del examen: se registra en el log y el aviso se puede reenviar a mano.

### 2.2 `OcrWebhookService`

Un método nuevo, `programarCorreccion(solicitud, dictamenAnterior)`. El cuerpo depende de la respuesta de OCR a la pregunta 3:

| Respuesta de OCR | Qué se manda |
|---|---|
| a) mismo cuerpo | `cuerpo(s)` de siempre, evento `EXAMEN_INICIAL_FINALIZADO` |
| b) `dictamenAnterior` | `cuerpo(s)` + `"dictamenAnterior": "PENDIENTE_ESTUDIOS"` |
| c) otro evento | `"evento": "EXAMEN_INICIAL_DICTAMEN_ACTUALIZADO"` (y en la cabecera `X-Evento`) |

- La URL, la firma (`X-Firma`, `X-Firma-Tiempo`, `X-Firma-V2`), la cola y los reintentos son los mismos.
- El `restricciones` sale como hoy: solo con `APTO_RESTRINGIDO` y con las restricciones activas.
- `documentoUrl` es la misma ruta. El documento que devuelve ya es el del examen nuevo, porque se liga por `HISTORICO_ID`.

### 2.3 Fechas en el cuerpo (decisión pendiente)

Hoy `fechaDictamen` y `fechaExamen` salen de `FECHA_EXAMEN`.
- **Opción a:** actualizar `FECHA_EXAMEN` a la fecha del examen nuevo. Es simple y OCR ve la fecha real del dictamen definitivo, pero se pierde la fecha del primer examen en la solicitud. Queda en la auditoría y en el histórico.
- **Opción b:** columna nueva `FECHA_DICTAMEN` (SQL a la **base del portal, BIOMETRICO**) para `fechaDictamen`, dejando `fechaExamen` con el primer examen. Es más fiel, pero necesita SQL antes del WAR.

### 2.4 Interruptor

Propiedad nueva, `portal.ocr.segundo-aviso.activo`, igual que la de «No acudió»:
- **apagada por omisión** hasta que OCR confirme que su receptor lo acepta (pregunta 1);
- apagada, el portal **sí** actualiza el dictamen en la solicitud (la bandeja se corrige), pero **no** avisa a OCR. Queda en el log `[ocr-segundo-aviso]`;
- se prende en `application-prod.properties`, dentro del WAR.

### 2.5 Respuesta de rechazo (pregunta 4)

Si OCR contesta con un código que significa «no acepto un segundo aviso» (por ejemplo 409), el envío se marca `RECHAZADO` **sin reintentar**, para no repetirlo cinco veces. El código exacto depende de su respuesta. Hoy cualquier respuesta que no sea 2xx se reintenta.

## 3. Casos ya liberados (antes del cambio)

Hay 2 casos conocidos; los NSS están en `C:\miguel\cambios-11dic-2026.xlsx`, no en este documento. El nuevo código no los arregla solo, porque su segundo examen ya se finalizó. Opciones para el Project Manager:

- **a) Re-guardar con el arreglo:** después de instalar el WAR, el médico vuelve a finalizar el examen inicial de cada caso con su dictamen definitivo y sale el segundo aviso. Es más trabajo para SM y crea otra versión del examen.
- **b) SQL + «Reenviar»:** SQL a la **base del portal (BIOMETRICO)** que pone en `SERV_MED_EXAMEN_SOLICITUD.DICTAMEN` el dictamen definitivo (con respaldo y simulacro). Luego, en `/admin/integracion-ocr`, el botón «Reenviar» manda el cuerpo actual. Si OCR elige 3b o 3c, «Reenviar» tendría que mandar el formato de corrección.

## 4. Archivos que se tocarían

| Archivo | Cambio |
|---|---|
| `integration/ocr/SolicitudExamenService.java` | `alFinalizar`: rama sin solicitud viva |
| `integration/ocr/SolicitudExamenRepository.java` | `ultimaPendienteEstudiosPorNss`, `actualizarDictamen` |
| `integration/ocr/OcrWebhookService.java` | `programarCorreccion`, interruptor, rechazo sin reintento |
| `application-prod.properties` | `portal.ocr.segundo-aviso.activo` (cuando OCR confirme) |
| `docs/integracion-ocr-examen-inicial.md` | documentar el segundo aviso en el contrato |
| SQL (solo si 2.3 b) | `ALTER TABLE SERV_MED_EXAMEN_SOLICITUD ADD FECHA_DICTAMEN`, base del portal (BIOMETRICO) |

## 5. Riesgos y casos borde

- **NSS duplicado:** si dos personas comparten NSS (como el caso del 8-dic), «la última pendiente del NSS» podría ser la de la otra persona. Mitigación: exigir que la solicitud no esté marcada como NSS repetido con nombre distinto, o pedir confirmación en pantalla.
- **OCR manda una solicitud nueva** para el mismo candidato en vez de esperar: ahí hay solicitud viva y sale el aviso normal de la nueva; la vieja se queda en «Pendiente estudios» en OCR. Preguntar a OCR si eso pasa.
- **Varios «Pendiente estudios» seguidos:** solo se avisa cuando sale del pendiente.
- **Tomcat local contra producción:** con `portal.tareas-programadas.activas=false` no se manda nada desde la copia local (igual que hoy).

## 6. Cómo se prueba

1. Local con un NSS de prueba: finalizar con «Pendiente estudios» y luego volver a finalizar con «Apto».
   - La bandeja debe mostrar «Apto».
   - Con el interruptor apagado, el log dice que no se avisó.
2. Con el interruptor encendido, revisar en `SERV_MED_INTEGRACION_ENVIO` que el segundo envío quedó programado con el cuerpo acordado. La copia local no lo manda.
3. En producción, con OCR avisado: un caso real, y confirmar en su plataforma que el dictamen cambió.

## 7. Qué falta para arrancar

1. Respuesta de OCR a las preguntas 1 a 4 del documento del 11-dic.
2. Decisión de fechas (2.3 a o b).
3. Decisión del Project Manager sobre los casos ya liberados (sección 3, a o b).
