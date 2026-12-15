-- =====================================================================================================
-- BASE: PORTAL (JDBC, esquema BIOMETRICO). NO es ORDS ni SSO.
-- 8-dic-2026 · Bandeja EMNI: boton «Llegó» (hora en que el candidato se presenta en Servicio Medico).
--
-- Agrega 5 columnas a SERV_MED_EXAMEN_SOLICITUD (no crea tablas, no toca datos):
--   LLEGADA_AT          hora en que llego el candidato (la que se muestra y cuenta para el tiempo de espera)
--   LLEGADA_POR         usuario que registro / corrigio / quito la llegada (el ultimo)
--   LLEGADA_REG_AT      cuando se hizo ese ultimo registro
--   LLEGADA_ANTES       hora anterior a la ultima correccion o a quitarla («corregida (antes 11:20)»)
--   LLEGADA_QUITADA_AT  cuando se quito por error (vacio si la llegada esta vigente)
-- El historial completo (quien, cuando, hora anterior y nueva, motivo) queda en SERV_MED_AUD_EVENT.
--
-- Se puede correr mas de una vez: si la columna ya existe, lo dice y sigue.
-- DDL: no lleva COMMIT. Respaldo de la estructura ANTES del cambio:
--   C:\miguel\respaldosql\serv_med_examen_solicitud-estructura-antes-llegada-8dic.txt
-- ORDEN: correr ESTE script ANTES de instalar el WAR que trae el boton (si el WAR llega primero, la bandeja
-- sigue funcionando pero sin el boton «Llegó», hasta que existan las columnas).
-- =====================================================================================================
SET SERVEROUTPUT ON
SET ECHO OFF
SET FEEDBACK ON
SET LINESIZE 200
SET PAGESIZE 200
SET TRIMSPOOL ON

SPOOL C:\miguel\respaldosql\serv_med_examen_solicitud-estructura-antes-llegada-8dic.txt
PROMPT === Estructura de SERV_MED_EXAMEN_SOLICITUD antes del cambio ===
SELECT COLUMN_ID, COLUMN_NAME, DATA_TYPE, DATA_LENGTH, NULLABLE
  FROM USER_TAB_COLUMNS
 WHERE TABLE_NAME = 'SERV_MED_EXAMEN_SOLICITUD'
 ORDER BY COLUMN_ID;
SELECT COUNT(*) AS SOLICITUDES FROM SERV_MED_EXAMEN_SOLICITUD;
SPOOL OFF

DECLARE
  PROCEDURE agregar(p_col VARCHAR2, p_tipo VARCHAR2) IS
  BEGIN
    EXECUTE IMMEDIATE 'ALTER TABLE SERV_MED_EXAMEN_SOLICITUD ADD (' || p_col || ' ' || p_tipo || ')';
    DBMS_OUTPUT.PUT_LINE(p_col || ' agregada');
  EXCEPTION WHEN OTHERS THEN
    IF SQLCODE = -1430 THEN DBMS_OUTPUT.PUT_LINE(p_col || ' ya existia'); ELSE RAISE; END IF;
  END;
BEGIN
  agregar('LLEGADA_AT',         'TIMESTAMP(6)');
  agregar('LLEGADA_POR',        'VARCHAR2(100)');
  agregar('LLEGADA_REG_AT',     'TIMESTAMP(6)');
  agregar('LLEGADA_ANTES',      'TIMESTAMP(6)');
  agregar('LLEGADA_QUITADA_AT', 'TIMESTAMP(6)');
END;
/

PROMPT === Verificacion: deben salir las 5 columnas LLEGADA_* ===
SELECT COLUMN_NAME, DATA_TYPE, NULLABLE
  FROM USER_TAB_COLUMNS
 WHERE TABLE_NAME = 'SERV_MED_EXAMEN_SOLICITUD' AND COLUMN_NAME LIKE 'LLEGADA%'
 ORDER BY COLUMN_ID;
