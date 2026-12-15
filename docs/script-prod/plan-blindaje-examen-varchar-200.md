# Plan: blindar el examen (EMNI) contra ORA-06502/12899 subiendo texto a 200

**Fecha:** 3-dic-2026 · **Estado:** PREPARADO, no aplicado. Aplicar cuando SM confirme que **nadie está capturando**.

## Por qué
Ayer el campo *pensión* tronó (ORA-06502) porque el portal manda texto libre a una variable
`VARCHAR2(30)` del WS. La auditoría (`auditoria-varchar-examen-emni`) encontró ~45 campos clínicos de
captura libre más los de trabajos previos, todos topados a **100** (variable y/o columna), y 2 de
GIN-obstétricos a **20**. Cualquiera puede repetir el 502. El PHP ya está abajo: el portal es el único
que escribe, así que basta subir el techo a **200** y topar el portal en **200**.

## Decisión tomada con el usuario
- Subir **columnas + variables** a **200** (no solo variables: si solo subiera la variable, el INSERT
  tronaría en la columna con ORA-12899). Ensanchar es metadato, **no pierde datos**.
- **No** usar SUBSTR (truncaría texto clínico en silencio).
- Techo final 200: como el portal topará en 200, nunca llega un valor que desborde.

## Orden de aplicación

### 0. Revisar el inventario (cuando sea, no requiere ventana)
Correr `examen-inventario-columnas-texto.sql` → `C:\miguel\examen-inventario-columnas-texto.txt`.
Mandarme el .txt para confirmar la lista exacta de columnas que subirán a 200.

### 1. BD — ensanche a 200 (REQUIERE que nadie esté capturando)
Correr `examen-ensancha-varchar-200.sql` como `BIOMETRICO` en prod. Hace, en una sola corrida:
1. Respaldo de `PR_SERVICIO_MED_EXAMEN2_V2` → `C:\miguel\respaldosql\..._antes_ensanche200_03dic2026.sql`.
2. `ALTER` de toda columna `VARCHAR2 < 200` (menos NSS) de las tablas del examen → `200 CHAR`.
3. Recompila `PR_SERVICIO_MED_EXAMEN2_V2` subiendo sus variables (CVAR 100→200, ksalida 50→200,
   zvar/zvar1 20→200). `EXAMEN1_V2` no se toca (sus CVAR ya son 500; solo le aplica el ensanche de
   columnas del punto 2).
4. Verificaciones: proc `VALID` y ya sin columnas `< 200`.

Aborta sin tocar nada si no encuentra los patrones esperados. **Base:** BIOMETRICO (portal y WS viven ahí).

### 2. Portal — `maxlength="200"` en los inputs de captura libre (va en el próximo WAR)
Para que el médico tope en pantalla y nunca mande > 200. Archivos y campos:

- `src/main/resources/templates/fragments/examen-seccion.html`
  - Input OK/NO de exploración (hoy sin tope).
  - Input de texto simple (el `ay == null`, hoy sin tope).
  - `textarea` tipo `AREA` (hoy sin tope; **dejar** `dxEspec` en 250 y *pensión* en 100, que ya tienen el suyo).
- `src/main/resources/templates/fragments/examen-inicial-shell.html`
  - Los inputs equivalentes del examen inicial (mismas secciones, mismo WS).
- `src/main/resources/templates/fragments/examen-shell.html`
  - Plantilla de trabajos previos (`trabajoPlantilla`, input generado desde `camposTrabajo`): `maxlength="200"`.

> Nota: `descripcion`/`observaciones` de trabajos y el diagnóstico/plan/estudios/observaciones van a
> columnas de 500/1000; 200 en el input es conservador y está bien. Si SM quiere permitir más en esos,
> se ajusta por campo.

### 3. Verificar en prod
Capturar un EMNI con un hallazgo largo (p.ej. en Abdomen/Tórax, ~150 caracteres) y finalizar: debe guardar
sin 502.

## Reversa
- Proc: correr el respaldo `C:\miguel\respaldosql\PR_SERVICIO_MED_EXAMEN2_V2_antes_ensanche200_03dic2026.sql`.
- Columnas: ensanchar no requiere reversa (no pierde datos). Si se quisiera, `MODIFY` al ancho previo solo
  funciona si los datos caben.
- Portal: revertir el commit del `maxlength` y re-desplegar el WAR anterior.

## Pendientes al aplicar
- Confirmar lista del inventario (paso 0).
- Correr paso 1 en ventana sin capturas.
- Commit del portal (paso 2) + WAR, con permiso del usuario.
- Entrada en el Control de cambios (nuevo E-id, hermano de E-047 pensión).
