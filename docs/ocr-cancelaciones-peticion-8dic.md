# OCR → Portal Salud: avisar cuando un candidato se descarta (cancelación)

**Para:** equipo de desarrollo de OCR · **De:** Portal Salud (Servicio Médico) · 8-dic-2026

## Qué pasa hoy

Cuando reclutamiento descarta a un candidato, la solicitud de examen médico inicial **se queda viva en el portal**:
Servicio Médico la sigue viendo como *Pendiente* (o *En captura* si ya la abrieron) hasta que caduca sola a los 30 días.
Hoy hay casos así en la bandeja.

La llamada para avisarlo **ya existe en producción desde octubre**; solo falta que OCR la haga.

## Qué necesitamos

Cada vez que reclutamiento descarte a un candidato que ya tiene solicitud de examen, OCR llama:

```
POST https://health.onestcloud.mx/api/integracion/ocr/examen-inicial/solicitudes/{solicitudId}/cancelar
Content-Type: application/json
X-Api-Key: <la misma llave de producción con la que ya crean las solicitudes>

{ "motivo": "No apto por reclutamiento" }
```

- `{solicitudId}` es el número que el portal les devolvió al crear la solicitud (`"solicitudId": 418` en la respuesta `201`).
- Si no lo guardaron, lo obtienen con su propia referencia:
  `GET https://health.onestcloud.mx/api/integracion/ocr/examen-inicial/solicitudes?referenciaOcr=<su referencia>`
  (mismo encabezado `X-Api-Key`); la respuesta trae `solicitudId`.
- `motivo` es texto libre y es lo que ve Servicio Médico. Para que se pueda agrupar, sugerimos usar siempre uno de estos:
  - `No apto por reclutamiento`
  - `No se presentó`
  - `Declinó la oferta`
  - `Otro: <detalle>`

## Respuestas

| HTTP | Cuándo | Qué hace OCR |
|---|---|---|
| **200** | Cancelada. Funciona estando *Pendiente* o *En captura* | Nada más |
| **409** `{"error":"YA_FINALIZADO"}` | El examen ya se hizo y el dictamen ya se les mandó por webhook | No reintentar; el examen ya ocurrió |
| **404** `{"error":"NO_EXISTE"}` | Ese `solicitudId` no existe | Revisar el id (o buscarlo por `referenciaOcr`) |
| **401** `{"error":"NO_AUTORIZADO"}` | Falta la llave o es incorrecta | Revisar la llave del ambiente |

Respuesta `200`:

```json
{ "solicitudId": 418, "estatus": "CANCELADO", "motivo": "No apto por reclutamiento", "cancelado": "2026-12-08T13:40:00-06:00" }
```

Repetir la cancelación no hace daño: vuelve a responder `200` y se queda el último motivo enviado.

## Qué ve Servicio Médico

La solicitud sale de *Pendientes*, queda como **Cancelado** con el motivo y la fecha (también en el Excel de la bandeja),
y se quita el aviso de la campanita. Todo queda registrado en la bitácora del portal.

## De su lado

1. Hacer la llamada al descartar un candidato (de aquí en adelante).
2. **Una sola vez:** cancelar con la misma llamada las solicitudes de candidatos ya descartados que sigan abiertas.
3. Avisarnos cuando esté en producción para confirmar desde la bandeja.
