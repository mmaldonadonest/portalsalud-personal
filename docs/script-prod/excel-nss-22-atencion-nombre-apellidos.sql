-- =============================================================================
-- CARGA DE EXCEL -- ATENCIONES: columnas NOMBRE / APELLIDO_PATERNO / APELLIDO_MATERNO (4-dic-2026)
--
-- BASE: BIOMETRICO de produccion (tabla del portal SERV_MED_XLS_ATENCION). Lo corre el usuario.
--
-- Por que: el 3-dic el layout de ATENCIONES empezo a cargar el nombre (NOMBRE (S) + apellidos), pero esas
--   columnas NUNCA se crearon en la tabla. Al cargar, el INSERT falla con ORA-00904 (Spring: «bad SQL grammar»):
--     INSERT INTO SERV_MED_XLS_ATENCION (... ,NOMBRE,APELLIDO_PATERNO,APELLIDO_MATERNO, ...) VALUES (...)
--
-- Que hace: agrega SOLO las columnas que falten (idempotente; si ya existen, no hace nada). No toca datos.
--   NOMBRE / APELLIDO_PATERNO / APELLIDO_MATERNO -> VARCHAR2(160 CHAR), nulas (los renglones viejos no traen nombre).
--
-- Tipos tomados del layout (LayoutNss.ATENCIONES): textoObligatorio(NOMBRE,160) y textoQuePuedeFaltar(apellidos,160).
--
-- Reversa: ALTER TABLE SERV_MED_XLS_ATENCION DROP COLUMN NOMBRE / APELLIDO_PATERNO / APELLIDO_MATERNO.
-- Correr con:  @C:\miguel\portalsalud-personal\docs\script-prod\excel-nss-22-atencion-nombre-apellidos.sql
-- =============================================================================
SET SERVEROUTPUT ON SIZE UNLIMITED

PROMPT === Columnas del INSERT que HOY faltan en SERV_MED_XLS_ATENCION (deberia salir solo las de nombre) ===
WITH esperadas AS (
  SELECT COLUMN_VALUE col FROM TABLE(SYS.ODCIVARCHAR2LIST(
    'LOTE_ID','ORIGEN_FILA','NSS','NOMBRE','APELLIDO_PATERNO','APELLIDO_MATERNO','PREDIO','AREA','FECHA','RAMO',
    'CAUSA','LESION_ME','DIAGNOSTICO','TRATAMIENTO','CUENTA','RANGO_EDAD','GENERO','EDAD','PUESTO','EN_BIOMETRICO'))
)
SELECT e.col AS columna_que_falta
  FROM esperadas e
 WHERE NOT EXISTS (SELECT 1 FROM USER_TAB_COLUMNS u
                    WHERE u.TABLE_NAME = 'SERV_MED_XLS_ATENCION' AND u.COLUMN_NAME = e.col)
 ORDER BY e.col;

DECLARE
  PROCEDURE agregar(p_col VARCHAR2, p_tipo VARCHAR2) IS
    v_n NUMBER;
  BEGIN
    SELECT COUNT(*) INTO v_n FROM USER_TAB_COLUMNS
     WHERE TABLE_NAME = 'SERV_MED_XLS_ATENCION' AND COLUMN_NAME = p_col;
    IF v_n = 0 THEN
      EXECUTE IMMEDIATE 'ALTER TABLE SERV_MED_XLS_ATENCION ADD (' || p_col || ' ' || p_tipo || ')';
      DBMS_OUTPUT.PUT_LINE('Agregada: ' || p_col || ' ' || p_tipo);
    ELSE
      DBMS_OUTPUT.PUT_LINE('Ya existia: ' || p_col || ' (no se toca)');
    END IF;
  END;
BEGIN
  agregar('NOMBRE',           'VARCHAR2(160 CHAR)');
  agregar('APELLIDO_PATERNO', 'VARCHAR2(160 CHAR)');
  agregar('APELLIDO_MATERNO', 'VARCHAR2(160 CHAR)');
END;
/

PROMPT === Comprobacion: las 3 columnas ya existen con su ancho ===
SELECT COLUMN_NAME, DATA_TYPE, CHAR_LENGTH
  FROM USER_TAB_COLUMNS
 WHERE TABLE_NAME = 'SERV_MED_XLS_ATENCION'
   AND COLUMN_NAME IN ('NOMBRE','APELLIDO_PATERNO','APELLIDO_MATERNO')
 ORDER BY COLUMN_NAME;

PROMPT === Si la primera consulta ya no devuelve filas, la carga de ATENCIONES funcionara. ===
