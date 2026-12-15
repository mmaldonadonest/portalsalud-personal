-- =============================================================================
-- Ancho de las columnas de SERV_MED_ANT_LABORALES (para corregir el ORA-06502
-- del campo "pension", 3-dic-2026). BASE: BIOMETRICO de PRODUCCION. SOLO LECTURA.
--
-- Correr con:  @C:\miguel\portalsalud-personal\docs\script-prod\ver-columna-pension.sql
-- =============================================================================
SET LINESIZE 160
SET PAGESIZE 100
COLUMN COLUMN_NAME FORMAT A24
COLUMN TIPO        FORMAT A22

PROMPT === Columnas de SERV_MED_ANT_LABORALES ===
SELECT COLUMN_NAME,
       DATA_TYPE || '(' || NVL(TO_CHAR(DATA_LENGTH), '') || ')' TIPO,
       CHAR_USED, NULLABLE
  FROM USER_TAB_COLUMNS
 WHERE TABLE_NAME = 'SERV_MED_ANT_LABORALES'
 ORDER BY COLUMN_ID;

PROMPT === El valor "pension" mas largo ya guardado (para dimensionar) ===
SELECT MAX(LENGTHB(PENSION)) max_bytes, MAX(LENGTH(PENSION)) max_chars, COUNT(*) filas
  FROM SERV_MED_ANT_LABORALES;
