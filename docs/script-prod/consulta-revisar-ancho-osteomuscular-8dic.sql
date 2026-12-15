-- =============================================================================
-- ANCHO DEL CAMPO «OSTEOMUSCULAR» DE LA CONSULTA (solo lectura, 8-dic-2026)
--   El campo «Área anatómica» de la consulta ahora guarda el catalogo LESION_ME de SM. El valor mas
--   largo es «CERVICALGIA / DORSALGIA / LUMBALGIA» (35 caracteres); antes el mas largo era
--   «extremidad_superior_izquierda» (29). Hay que confirmar que la columna aguanta 35 antes de
--   instalar el WAR, para no repetir el error del campo pension (ORA-06502 / ORA-12899).
--
-- BASE: BIOMETRICO de produccion (base del portal; tabla TBL_SERV_CONSULTA_MEDICA, la que escribe
--   el WS de alta de consulta). Correr conectado como BIOMETRICO, con F5. NO cambia nada.
-- SALIDA: C:\miguel\consulta-ancho-osteomuscular-salida.txt
-- =============================================================================
SET LINESIZE 200
SET PAGESIZE 100
SET TRIMSPOOL ON
SPOOL C:\miguel\consulta-ancho-osteomuscular-salida.txt

COLUMN OWNER FORMAT A20
COLUMN TABLE_NAME FORMAT A32
COLUMN COLUMN_NAME FORMAT A32

-- v2 8-dic 22:40: la primera version buscaba en USER_TAB_COLUMNS y salio «no rows selected»
-- (sesion con otro usuario o tabla en otro esquema). Ahora busca en todos los esquemas visibles.
PROMPT === Usuario conectado ===
SELECT USER FROM DUAL;

PROMPT === Tablas de consulta medica visibles (para saber el esquema) ===
SELECT OWNER, TABLE_NAME
  FROM ALL_TABLES
 WHERE TABLE_NAME LIKE '%CONSULTA_MEDICA%'
 ORDER BY OWNER, TABLE_NAME;

PROMPT === Columnas de texto que cambian con las laminas de SM (debe ser >= 35) ===
SELECT OWNER, TABLE_NAME, COLUMN_NAME, DATA_TYPE, CHAR_LENGTH, DATA_LENGTH
  FROM ALL_TAB_COLUMNS
 WHERE TABLE_NAME LIKE '%CONSULTA_MEDICA%'
   AND (COLUMN_NAME LIKE '%TIPO%' OR COLUMN_NAME LIKE '%AREA%' OR COLUMN_NAME LIKE '%CAUSA%')
 ORDER BY OWNER, TABLE_NAME, COLUMN_NAME;

SPOOL OFF
