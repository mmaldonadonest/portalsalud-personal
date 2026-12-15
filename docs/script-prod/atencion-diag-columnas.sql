-- =============================================================================
-- DIAGNOSTICO (4-dic-2026): columnas de SERV_MED_XLS_ATENCION vs lo que el INSERT necesita.
--   SOLO LECTURA. No cambia nada. BASE: BIOMETRICO de PRODUCCION (conectado como BIOMETRICO).
--   SALIDA: C:\miguel\atencion-columnas.txt  -> mandame ese .txt.
-- =============================================================================
SET LINESIZE 200
SET PAGESIZE 200
SET TRIMSPOOL ON
SET FEEDBACK ON
COLUMN COLUMN_NAME FORMAT A24
COLUMN DATA_TYPE   FORMAT A14

SPOOL C:\miguel\atencion-columnas.txt

PROMPT === 1) Confirmar donde estoy (usuario, PDB) ===
SELECT USER AS conectado_como, SYS_CONTEXT('USERENV','CON_NAME') AS pdb FROM DUAL;

PROMPT
PROMPT === 2) TODAS las columnas que hoy tiene SERV_MED_XLS_ATENCION ===
SELECT COLUMN_ID, COLUMN_NAME, DATA_TYPE, CHAR_LENGTH
  FROM USER_TAB_COLUMNS
 WHERE TABLE_NAME = 'SERV_MED_XLS_ATENCION'
 ORDER BY COLUMN_ID;

PROMPT
PROMPT === 3) Columnas del INSERT que FALTAN (deberia salir vacio) ===
SELECT c.COLUMN_VALUE AS columna_que_falta
  FROM TABLE(SYS.ODCIVARCHAR2LIST(
    'LOTE_ID','ORIGEN_FILA','NSS','NOMBRE','APELLIDO_PATERNO','APELLIDO_MATERNO','PREDIO','AREA','FECHA','RAMO',
    'CAUSA','LESION_ME','DIAGNOSTICO','TRATAMIENTO','CUENTA','RANGO_EDAD','GENERO','EDAD','PUESTO','EN_BIOMETRICO')) c
 WHERE c.COLUMN_VALUE NOT IN (
    SELECT COLUMN_NAME FROM USER_TAB_COLUMNS WHERE TABLE_NAME = 'SERV_MED_XLS_ATENCION');

SPOOL OFF
PROMPT === Fin. Salida en C:\miguel\atencion-columnas.txt ===
