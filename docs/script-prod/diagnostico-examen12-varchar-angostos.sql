-- =============================================================================
-- DIAGNOSTICO (3-dic-2026): buscar variables VARCHAR2 angostas en los procs del examen
--   que podrian desbordar con texto libre del EMNI (el patron del ORA-06502 de pension).
-- =============================================================================
-- BASE  : BIOMETRICO de PRODUCCION. Correr CONECTADO COMO BIOMETRICO. Lo corre el usuario.
-- SOLO LECTURA: consulta USER_SOURCE / USER_TAB_COLUMNS. No cambia NADA.
--
-- SALIDA A ARCHIVO (no a pantalla, es mucho texto):
--   C:\miguel\diagnostico-examen12-varchar-angostos.txt
--   Al terminar, mandame ese .txt (o pegame su contenido) para el analisis de riesgo.
--
-- PARA QUE: ayer pension trono porque el portal manda texto libre (detalle "ST7 CERRADO 2019...")
--   a una variable declarada VARCHAR2(30) adentro de PR_SERVICIO_MED_EXAMEN2_V2. Este script
--   lista las variables VARCHAR2 chicas (< 200) de EXAMEN1_V2 y EXAMEN2_V2 y las lecturas
--   get_varchar2, para cazar la siguiente pension antes de que truene.
--
-- Correr con F5 (como script) o:
--   @C:\miguel\portalsalud-personal\docs\script-prod\diagnostico-examen12-varchar-angostos.sql
-- =============================================================================
SET LINESIZE 200
SET PAGESIZE 2000
SET FEEDBACK OFF
SET TRIMSPOOL ON
SET ECHO OFF
SET VERIFY OFF
COLUMN proc       FORMAT A28
COLUMN linea      FORMAT 9999
COLUMN ancho      FORMAT 99999
COLUMN texto      FORMAT A120
COLUMN table_name FORMAT A32
COLUMN column_name FORMAT A32
COLUMN data_type  FORMAT A12

SPOOL C:\miguel\diagnostico-examen12-varchar-angostos.txt

PROMPT ================================================================
PROMPT 1) VARIABLES VARCHAR2 ANGOSTAS (< 200) EN EXAMEN1_V2 Y EXAMEN2_V2
PROMPT    (aqui esta el riesgo: una chica que reciba texto libre revienta)
PROMPT ================================================================
SELECT NAME AS proc, LINE AS linea,
       TO_NUMBER(REGEXP_SUBSTR(TEXT, 'VARCHAR2\s*\(\s*([0-9]+)', 1, 1, 'i', 1)) AS ancho,
       TRIM(TEXT) AS texto
  FROM USER_SOURCE
 WHERE NAME IN ('PR_SERVICIO_MED_EXAMEN1_V2', 'PR_SERVICIO_MED_EXAMEN2_V2')
   AND TYPE = 'PROCEDURE'
   AND REGEXP_LIKE(TEXT, 'VARCHAR2\s*\(\s*[0-9]+', 'i')
   AND TO_NUMBER(REGEXP_SUBSTR(TEXT, 'VARCHAR2\s*\(\s*([0-9]+)', 1, 1, 'i', 1)) < 200
 ORDER BY NAME, LINE;

PROMPT
PROMPT ================================================================
PROMPT 2) TODAS LAS DECLARACIONES VARCHAR2 (con su ancho) PARA REFERENCIA
PROMPT ================================================================
SELECT NAME AS proc, LINE AS linea,
       TO_NUMBER(REGEXP_SUBSTR(TEXT, 'VARCHAR2\s*\(\s*([0-9]+)', 1, 1, 'i', 1)) AS ancho,
       TRIM(TEXT) AS texto
  FROM USER_SOURCE
 WHERE NAME IN ('PR_SERVICIO_MED_EXAMEN1_V2', 'PR_SERVICIO_MED_EXAMEN2_V2')
   AND TYPE = 'PROCEDURE'
   AND REGEXP_LIKE(TEXT, 'VARCHAR2\s*\(\s*[0-9]+', 'i')
 ORDER BY NAME, LINE;

PROMPT
PROMPT ================================================================
PROMPT 3) TODAS LAS LECTURAS get_varchar2 (variable := ruta JSON del EMNI)
PROMPT    para cruzar cada ruta con el campo del formulario
PROMPT ================================================================
SELECT NAME AS proc, LINE AS linea, TRIM(TEXT) AS texto
  FROM USER_SOURCE
 WHERE NAME IN ('PR_SERVICIO_MED_EXAMEN1_V2', 'PR_SERVICIO_MED_EXAMEN2_V2')
   AND TYPE = 'PROCEDURE'
   AND INSTR(LOWER(TEXT), 'get_varchar2') > 0
 ORDER BY NAME, LINE;

PROMPT
PROMPT ================================================================
PROMPT 4) ANCHO REAL DE LAS COLUMNAS DE TEXTO DEL EXAMEN (el 2do candado:
PROMPT    la variable puede ser ancha pero la columna angosta, como PENSION 20)
PROMPT ================================================================
SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE, CHAR_LENGTH AS ancho
  FROM USER_TAB_COLUMNS
 WHERE DATA_TYPE LIKE '%CHAR%'
   AND CHAR_LENGTH < 200
   AND TABLE_NAME IN (
       'SERV_MED_ANT_LABORALES', 'SERV_MED_ANT_PATOLOGICOS', 'SERV_MED_ANT_NO_PATOLOGICOS',
       'SERV_MED_ANT_GIN_OBSTETRICOS', 'SERV_MED_CUELLO', 'SERV_MED_CABEZA', 'SERV_MED_TORAX',
       'SERV_MED_ABDOMEN', 'SERV_MED_EXTREMIDADES', 'SERV_MED_COLUMNA', 'SERV_MED_PIEL',
       'SERV_MED_NEUROLOGICO', 'SERV_MED_OJOS', 'SERV_MED_OIDOS', 'SERV_MED_NARIZ',
       'SERV_MED_BOCA', 'SERV_MED_GENITALES', 'SERV_MED_SIGNOS_VITALES', 'SERV_MED_SOMATOMETRIA')
 ORDER BY TABLE_NAME, COLUMN_NAME;

SPOOL OFF

SET FEEDBACK ON
PROMPT
PROMPT === Fin. Salida en C:\miguel\diagnostico-examen12-varchar-angostos.txt ===
PROMPT === Mandame ese archivo para el analisis de riesgo. ===
