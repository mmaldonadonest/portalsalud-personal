-- =============================================================================
-- CARGA DE EXCEL -- ACCIDENTES: la FECHA del accidente (INICIA) pasa a OPCIONAL (4-dic-2026)
--
-- BASE: BIOMETRICO de produccion (tabla del portal SERV_MED_XLS_ACCIDENTE). Lo corre el usuario.
--
-- Por que: el formato de SM "ACCIDENTABILIDAD 2026" trae ~30 casos PENDIENTE / JURIDICO (BAJA INCONCLUSO) /
--   IMPROCEDENTE que AUN NO tienen fecha de accidente (columna INICIA vacia). Con todo-o-nada esos 30 tronaban el
--   archivo completo. Decision del usuario: que entren y queden guardados para auditoria, aunque sin fecha NO aparezcan
--   en el tablero de Accidentabilidad ni en el reporte anual (todo filtra por rango de fechas) hasta que tengan fecha.
--   Para que el INSERT con FECHA nula no truene (ORA-01400: no se puede insertar NULL), hay que quitar el NOT NULL.
--
-- Que hace: quita el NOT NULL de SERV_MED_XLS_ACCIDENTE.FECHA SOLO si hoy lo tiene (idempotente; si ya acepta nulos,
--   no hace nada). No toca datos.
--
-- IMPORTANTE: correr ESTE script ANTES de instalar/usar el WAR nuevo para cargar accidentes; si no, truena el INSERT.
--
-- Reversa: solo si ninguna fila tiene FECHA nula -> ALTER TABLE SERV_MED_XLS_ACCIDENTE MODIFY (FECHA NOT NULL);
-- Correr con:  @C:\miguel\portalsalud-personal\docs\script-prod\excel-nss-24-accidente-fecha-opcional.sql
-- =============================================================================
SET SERVEROUTPUT ON SIZE UNLIMITED

PROMPT === Estado actual de SERV_MED_XLS_ACCIDENTE.FECHA (NULLABLE: Y = ya es opcional, N = obligatoria) ===
SELECT COLUMN_NAME, DATA_TYPE, NULLABLE
  FROM USER_TAB_COLUMNS
 WHERE TABLE_NAME = 'SERV_MED_XLS_ACCIDENTE' AND COLUMN_NAME = 'FECHA';

DECLARE
  v_nullable VARCHAR2(1);
BEGIN
  SELECT NULLABLE INTO v_nullable
    FROM USER_TAB_COLUMNS
   WHERE TABLE_NAME = 'SERV_MED_XLS_ACCIDENTE' AND COLUMN_NAME = 'FECHA';
  IF v_nullable = 'N' THEN
    EXECUTE IMMEDIATE 'ALTER TABLE SERV_MED_XLS_ACCIDENTE MODIFY (FECHA NULL)';
    DBMS_OUTPUT.PUT_LINE('Listo: FECHA ahora es OPCIONAL (se quito el NOT NULL).');
  ELSE
    DBMS_OUTPUT.PUT_LINE('Ya era opcional: FECHA (no se toca).');
  END IF;
EXCEPTION
  WHEN NO_DATA_FOUND THEN
    DBMS_OUTPUT.PUT_LINE('ERROR: no existe la columna FECHA en SERV_MED_XLS_ACCIDENTE.');
END;
/

PROMPT === Comprobacion: FECHA debe quedar con NULLABLE = Y ===
SELECT COLUMN_NAME, DATA_TYPE, NULLABLE
  FROM USER_TAB_COLUMNS
 WHERE TABLE_NAME = 'SERV_MED_XLS_ACCIDENTE' AND COLUMN_NAME = 'FECHA';

PROMPT === Si NULLABLE = Y, la carga de ACCIDENTES sin fecha funcionara. ===
