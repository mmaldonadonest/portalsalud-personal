# Su receptor rechaza el dictamen «Pendiente estudios» (422)

14 de diciembre de 2026 · Portal Salud → OCR

## Qué encontramos

Desde el 8 de diciembre, el portal manda el dictamen `PENDIENTE_ESTUDIOS` cuando el médico finaliza un examen inicial pero faltan estudios de laboratorio. **Su receptor rechaza ese dictamen en todos los casos.**

- **6 solicitudes**, **35 intentos** entre el 08/12 19:38 y el 09/12 23:20. Todos respondieron **HTTP 422** y quedaron agotados después de los reintentos.
- Para su plataforma, esas 6 personas **nunca fueron dictaminadas**: no recibieron ningún aviso.
- Los demás dictámenes llegan bien: 74 avisos aceptados con 200 (`APTO`, `APTO_CONDICIONADO`, `APTO_RESTRINGIDO`, `NO_APTO`).

## Petición

`POST https://ai-docs.onestcloud.mx/api/v1/integracion/portal/examen-inicial/dictamen`

Cabeceras:

```
Content-Type: application/json
X-Evento: EXAMEN_INICIAL_FINALIZADO
X-Firma: <hmac-sha256 del cuerpo>
X-Firma-Tiempo: <epoch>
X-Firma-V2: sha256=<hmac-sha256 de tiempo + "." + cuerpo>
```

### Petición rechazada (real)

Envío 112, solicitud 27, intento 6, 09/12/2026 23:20:58. Se omiten el NSS y la CURP; el resto es tal cual:

```json
{"evento":"EXAMEN_INICIAL_FINALIZADO","solicitudId":27,"referenciaOcr":"0d862df414cb43b587d72a4e0698e521","nss":"<omitido>","curp":"<omitida>","estatus":"DICTAMINADO","dictamen":"PENDIENTE_ESTUDIOS","fechaDictamen":"2026-12-09","fechaExamen":"2026-12-09T15:58:46.29799-06:00","restricciones":[],"documentoUrl":"https://health.onestcloud.mx/api/integracion/ocr/examen-inicial/solicitudes/27/documento"}
```

Respuesta de su receptor:

```
HTTP 422
{"detail":"Dictamen 'PENDIENTE_ESTUDIOS' fuera de catálogo (APTO, APTO_CONDICIONADO, APTO_RESTRINGIDO, NO_APTO)."}
```

### Petición aceptada (real, de hoy)

Envío 157, solicitud 124, intento 1, 14/12/2026 11:52:47. Es el mismo formato; solo cambia el dictamen:

```json
{"evento":"EXAMEN_INICIAL_FINALIZADO","solicitudId":124,"referenciaOcr":"9cfbaf4d8e944cb1b358ae22ef1d9bdf","nss":"<omitido>","curp":"<omitida>","estatus":"DICTAMINADO","dictamen":"APTO","fechaDictamen":"2026-12-14","fechaExamen":"2026-12-14T11:52:34.736007-06:00","restricciones":[],"documentoUrl":"https://health.onestcloud.mx/api/integracion/ocr/examen-inicial/solicitudes/124/documento"}
```

```
HTTP 200
{"recibido":true}
```

### Las 6 solicitudes rechazadas

Cada una se intentó 6 veces y todas recibieron la misma respuesta 422.

| solicitudId | referenciaOcr | Último intento | Estado hoy en el portal |
|---|---|---|---|
| 56 | aab4640954aa424ea7bd44a9f5bb87ba | 09/12 03:00 | Sigue pendiente |
| 53 | 86437c030b664be48c9c01eb7ab17594 | 09/12 04:44 | **Liberado: APTO** |
| 60 | ec9fe1932e9c414a9ee384a31fef0244 | 09/12 18:43 | **Liberado: APTO_CONDICIONADO** |
| 35 | f6531b9020d5486c95da28c59044eede | 09/12 22:06 | Sigue pendiente |
| 58 | 52674ce8e0594c6faf9adc452f8c0bb1 | 09/12 23:07 | Sigue pendiente |
| 27 | 0d862df414cb43b587d72a4e0698e521 | 09/12 23:20 | Sigue pendiente |

## Qué significa «Pendiente estudios»

Es el quinto dictamen del examen inicial. El candidato **ya se examinó**, pero el médico no puede dar el dictamen final hasta tener los estudios de laboratorio. Mientras tanto **no se puede contratar**. Cuando llegan los estudios, el médico da el dictamen definitivo: Apto, Apto condicionado, Apto restringido o No apto.

## Lo que necesitamos que nos confirmen

1. ¿Pueden agregar `PENDIENTE_ESTUDIOS` a su catálogo de dictámenes? (Sí o No)
2. Si es No, ¿cuál prefieren?
   - a) no mandarles nada mientras el candidato esté pendiente, y mandarles solo el dictamen definitivo cuando lo haya;
   - b) mandarlo con otro valor o campo que ustedes indiquen (¿cuál?).
3. Con el dictamen definitivo llega un segundo aviso para la misma `referenciaOcr`. Para eso siguen vigentes las preguntas de nuestro documento del 11-dic («Segundo aviso de dictamen a OCR»): si lo aceptan, si reemplaza al anterior y cómo distinguirlo.

## Mientras tanto

- **Candidatos ya liberados:** les reenviaremos el aviso con su dictamen definitivo (`APTO` o `APTO_CONDICIONADO`), que su catálogo sí acepta. Para ustedes sería el primer aviso de esas solicitudes.
- **Candidatos que siguen pendientes:** se les avisará cuando tengan dictamen definitivo, o cuando confirmen la pregunta 1.
- Si necesitan el NSS y la CURP de cada solicitud, se los pasamos aparte; no van en este documento porque son datos personales.
