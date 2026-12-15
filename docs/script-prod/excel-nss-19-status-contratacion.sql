-- ============================================================================================
-- Status de contratacion en el layout 2 (EXAMEN NUEVO INGRESO) - 19-nov-2026
--
-- Base: BIOMETRICO (PDBPRD) - tabla del PORTAL SERV_MED_XLS_EXAMEN_ING. NO va a ORDS.
--
-- Por que: el formato 2026 de Servicio Medico («2 EXAMEN NUEVO INGRESO 2026», hoja EMNI) trae la columna
-- STATUS DE CONTRATACION (SI = contratado, NO = no contratado; 4,680 / 5,015 en 2026). El cargador la guarda
-- en STATUS_CONTRATACION.
--
-- Que hace: agrega STATUS_CONTRATACION VARCHAR2(2) a SERV_MED_XLS_EXAMEN_ING (si ya existe, no hace nada).
-- No toca datos ni vistas (las graficas no la usan todavia). Idempotente.
--
-- ORDEN: correr ESTE script ANTES de cargar nuevo ingreso con el WAR que la trae. Con ese WAR y sin este
-- script, SOLO la carga de nuevo ingreso falla (columna inexistente); el resto del portal no se entera.
--
-- Reversa (solo despues de regresar al WAR anterior):
--   ALTER TABLE SERV_MED_XLS_EXAMEN_ING DROP COLUMN STATUS_CONTRATACION;
--
-- Correr con:  @C:\miguel\portalsalud-personal\docs\script-prod\excel-nss-19-status-contratacion.sql
-- Salida en:   C:\miguel\status-contratacion-salida.txt
-- ============================================================================================
SET SERVEROUTPUT ON
SET DEFINE OFF
SPOOL C:\miguel\status-contratacion-salida.txt

PROMPT === 1) Columna STATUS_CONTRATACION en SERV_MED_XLS_EXAMEN_ING (si ya existe, no hace nada) ===
DECLARE
  n NUMBER;
BEGIN
  SELECT COUNT(*) INTO n FROM USER_TAB_COLUMNS
   WHERE TABLE_NAME = 'SERV_MED_XLS_EXAMEN_ING' AND COLUMN_NAME = 'STATUS_CONTRATACION';
  IF n = 0 THEN
    EXECUTE IMMEDIATE 'ALTER TABLE SERV_MED_XLS_EXAMEN_ING ADD (STATUS_CONTRATACION VARCHAR2(2))';
    DBMS_OUTPUT.PUT_LINE('STATUS_CONTRATACION agregada');
  ELSE
    DBMS_OUTPUT.PUT_LINE('STATUS_CONTRATACION ya existia');
  END IF;
END;
/

PROMPT === 2) Comprobacion: debe salir STATUS_CONTRATACION VARCHAR2(2) ===
SELECT COLUMN_NAME, DATA_TYPE, DATA_LENGTH FROM USER_TAB_COLUMNS
 WHERE TABLE_NAME = 'SERV_MED_XLS_EXAMEN_ING' AND COLUMN_NAME = 'STATUS_CONTRATACION';

SPOOL OFF
