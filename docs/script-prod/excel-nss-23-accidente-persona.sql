-- =============================================================================
-- CARGA DE EXCEL -- ACCIDENTES: guardar los datos de la persona (4-dic-2026)
--
-- BASE: BIOMETRICO de produccion (tabla del portal SERV_MED_XLS_ACCIDENTE). Lo corre el usuario.
--
-- Por que: para auditoria, un accidente con NSS en ceros y SIN nombre se ve ficticio. Se toma el Excel de SM
--   "ACCIDENTABILIDAD 2026" como base y el layout de ACCIDENTES empieza a GUARDAR los datos de la persona:
--   NOMBRE, CUENTA, PUESTO (esas columnas YA existen en la tabla) + EDAD (como rango) y EMPRESA (NO existian).
--   Sin estas 2 columnas el INSERT fallaria con ORA-00904 (Spring: «bad SQL grammar»):
--     INSERT INTO SERV_MED_XLS_ACCIDENTE (... ,RANGO_EDAD,EMPRESA, ...) VALUES (...)
--
-- Que hace: agrega SOLO las columnas que falten (idempotente; si ya existen, no hace nada). No toca datos.
--   RANGO_EDAD -> VARCHAR2(20 CHAR) (viene como "26 - 35", se guarda "26-35", igual que atenciones/examenes)
--   EMPRESA    -> VARCHAR2(160 CHAR)
--
-- IMPORTANTE: correr ESTE script ANTES de instalar/usar el WAR nuevo para cargar accidentes; si no, truena el INSERT.
--
-- Reversa: ALTER TABLE SERV_MED_XLS_ACCIDENTE DROP COLUMN RANGO_EDAD / EMPRESA.
-- Correr con:  @C:\miguel\portalsalud-personal\docs\script-prod\excel-nss-23-accidente-persona.sql
-- =============================================================================
SET SERVEROUTPUT ON SIZE UNLIMITED

PROMPT === Columnas del INSERT que HOY faltan en SERV_MED_XLS_ACCIDENTE (deberia salir solo RANGO_EDAD y EMPRESA) ===
WITH esperadas AS (
  SELECT COLUMN_VALUE col FROM TABLE(SYS.ODCIVARCHAR2LIST(
    'LOTE_ID','ORIGEN_FILA','NSS','PREDIO','AREA','FECHA','TIPO_RIESGO','DX_IMSS','SDI','PAGO_60',
    'FECHA_AVISO_ST7','FECHA_ALTA_ST2','DIAS','COSTO','STATUS_CALIFICACION','DESCRIPCION','CAUSA_RT','STATUS',
    'FECHA_CALIFICACION','OBSERVACIONES','NOMBRE','CUENTA','PUESTO','RANGO_EDAD','EMPRESA'))
)
SELECT e.col AS columna_que_falta
  FROM esperadas e
 WHERE NOT EXISTS (SELECT 1 FROM USER_TAB_COLUMNS u
                    WHERE u.TABLE_NAME = 'SERV_MED_XLS_ACCIDENTE' AND u.COLUMN_NAME = e.col)
 ORDER BY e.col;

DECLARE
  PROCEDURE agregar(p_col VARCHAR2, p_tipo VARCHAR2) IS
    v_n NUMBER;
  BEGIN
    SELECT COUNT(*) INTO v_n FROM USER_TAB_COLUMNS
     WHERE TABLE_NAME = 'SERV_MED_XLS_ACCIDENTE' AND COLUMN_NAME = p_col;
    IF v_n = 0 THEN
      EXECUTE IMMEDIATE 'ALTER TABLE SERV_MED_XLS_ACCIDENTE ADD (' || p_col || ' ' || p_tipo || ')';
      DBMS_OUTPUT.PUT_LINE('Agregada: ' || p_col || ' ' || p_tipo);
    ELSE
      DBMS_OUTPUT.PUT_LINE('Ya existia: ' || p_col || ' (no se toca)');
    END IF;
  END;
BEGIN
  agregar('RANGO_EDAD', 'VARCHAR2(20 CHAR)');
  agregar('EMPRESA',    'VARCHAR2(160 CHAR)');
END;
/

PROMPT === Comprobacion: las 2 columnas ya existen con su ancho ===
SELECT COLUMN_NAME, DATA_TYPE, CHAR_LENGTH
  FROM USER_TAB_COLUMNS
 WHERE TABLE_NAME = 'SERV_MED_XLS_ACCIDENTE'
   AND COLUMN_NAME IN ('RANGO_EDAD','EMPRESA')
 ORDER BY COLUMN_NAME;

PROMPT === Si la primera consulta ya no devuelve filas, la carga de ACCIDENTES funcionara. ===
