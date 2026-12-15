-- =============================================================================
-- APLICACION (3-dic-2026): subir a 200 las columnas y variables de texto del examen,
--   para que ningun campo de captura libre vuelva a tronar como pension (ORA-06502/12899).
-- =============================================================================
-- BASE  : BIOMETRICO de PRODUCCION. Conectado como BIOMETRICO. Lo corre el usuario.
--
-- *** CORRER SOLO CON NADIE CAPTURANDO EXAMENES ***
--   El ALTER TABLE toma un lock breve; si alguien esta guardando un examen en ese instante
--   puede fallarle. Verificar que no hay capturas en curso antes de correr.
--
-- QUE HACE:
--   PASO 1  RESPALDO del clon PR_SERVICIO_MED_EXAMEN2_V2 a C:\miguel\respaldosql\ (ejecutable).
--   PASO 2  Sube a 200 CHAR toda columna VARCHAR2 < 200 (menos NSS) de las tablas del examen.
--           Solo ENSANCHA: es metadato, no reescribe datos, no se pierde nada. Las que ya miden
--           >= 200 no se tocan. (Revisar antes con examen-inventario-columnas-texto.sql.)
--   PASO 3  Recompila PR_SERVICIO_MED_EXAMEN2_V2 subiendo sus variables de 100/50/20 a 200:
--             - CVAR1..CVAR36 y kgiro/knombre_puesto/kantiguedad/kriesgo/kturno/kepp: VARCHAR2(100) -> 200
--             - ksalida: VARCHAR2(50) -> 200 ; zvar y zvar1: VARCHAR2(20) -> 200
--           NO toca zvar2 (ya quedo en 100 CHAR con el fix de pension), ni l_response_buffer,
--           ni kmessage, ni kno_trabajo (es el ordinal), ni kaccion/kfecha/knombre_cuenta/Kno_empleados.
--           Si no encuentra las VARCHAR2(100) esperadas, se detiene sin tocar el proc.
--   PR_SERVICIO_MED_EXAMEN1_V2 NO se recompila: sus CVAR ya son VARCHAR2(500); solo necesitaba el
--   ensanche de columnas del PASO 2 (p.ej. las de GIN-obstetricos que median 20).
--
-- QUE NO HACE: no toca los procs ORIGINALES (PR_SERVICIO_MED_EXAMEN1/2) ni Servcio/Medico. No borra datos.
--
-- REVERSA:
--   - Procedimiento:  @C:\miguel\respaldosql\PR_SERVICIO_MED_EXAMEN2_V2_antes_ensanche200_03dic2026.sql
--   - Columnas: no hay reversa practica (ni necesaria): ensanchar no pierde datos. Si se quisiera,
--     MODIFY columna VARCHAR2(<ancho anterior>) solo funciona si los datos caben.
--
-- Correr con F5 (como script) o:
--   @C:\miguel\portalsalud-personal\docs\script-prod\examen-ensancha-varchar-200.sql
-- =============================================================================
SET SERVEROUTPUT ON SIZE UNLIMITED
WHENEVER SQLERROR EXIT ROLLBACK

-- ---------- PASO 1: RESPALDO del clon EXAMEN2_V2 ----------
SET PAGESIZE 0
SET LINESIZE 4000
SET LONG 200000
SET TRIMSPOOL ON
SET FEEDBACK OFF
SET HEADING OFF
SET VERIFY OFF
SET ECHO OFF
SPOOL C:\miguel\respaldosql\PR_SERVICIO_MED_EXAMEN2_V2_antes_ensanche200_03dic2026.sql
SELECT '-- RESPALDO de PR_SERVICIO_MED_EXAMEN2_V2 (BIOMETRICO prod), '
       || TO_CHAR(SYSDATE, 'DD-MM-YYYY HH24:MI') || ', antes de examen-ensancha-varchar-200.sql' FROM DUAL;
SELECT '-- Restaurar: conectado como BIOMETRICO, correr este archivo completo (F5).' FROM DUAL;
SELECT CASE WHEN LINE = 1 THEN 'CREATE OR REPLACE ' END || RTRIM(TEXT, CHR(10) || CHR(13))
  FROM USER_SOURCE
 WHERE NAME = 'PR_SERVICIO_MED_EXAMEN2_V2' AND TYPE = 'PROCEDURE'
 ORDER BY LINE;
SELECT '/' FROM DUAL;
SPOOL OFF
SET PAGESIZE 50
SET HEADING ON
SET FEEDBACK ON

PROMPT === Respaldo: renglones guardados del clon (debe ser > 0) ===
SELECT COUNT(*) RENGLONES_RESPALDADOS FROM USER_SOURCE
 WHERE NAME = 'PR_SERVICIO_MED_EXAMEN2_V2' AND TYPE = 'PROCEDURE';

-- ---------- PASO 2: ensanchar columnas de texto a 200 ----------
DECLARE
  TYPE t_tablas IS TABLE OF VARCHAR2(40);
  v_tablas t_tablas := t_tablas(
    'SERV_MED_ANT_PATOLOGICOS','SERV_MED_INMUNIZACIONES','SERV_MED_ANT_GIN_OBSTETRICOS',
    'SERV_MED_ANT_PER_PATOLOGICOS','SERV_MED_OFTALMOLOGICO','SERV_MED_DIGESTIVO','SERV_MED_RENAL',
    'SERV_MED_SIST_NERVIOSO','SERV_MED_MUS_ESQUELETICO','SERV_MED_CARDIO_NO_PATO','SERV_MED_TOXI_NO_PATO',
    'SERV_MED_ENDOCRI_NO_PATO','SERV_MED_PADECI_ACTUAL','SERV_MED_INT_APARATO_SIST',
    'SERV_MED_EXPLORACION_FISICA','SERV_MED_CRANEO','SERV_MED_CUELLO','SERV_MED_AGUDEZA_VISUAL',
    'SERV_MED_NARIZ','SERV_MED_COLUMNA_VERTEBRAL','SERV_MED_BOCA','SERV_MED_OIDOS','SERV_MED_TORAX',
    'SERV_MED_COLUMNA_VERTEBRAL_AUX','SERV_MED_ABDOMEN','SERV_MED_GENITALES','SERV_MED_URINARIO',
    'SERV_MED_EXTREMIDADES','SERV_MED_PIEL','SERV_MED_DIENTES','SERV_MED_ESTUDIOS_REALIZADOS',
    'SERV_MED_DIAGNOSTICO','SERV_MED_PLAN_TERAPIA','SERV_MED_RESULTADO_EXAMEN',
    'SERV_MED_ANT_LABORALES','SERV_MED_DET_ANT_LABORALES');
  v_cambiadas NUMBER := 0;
BEGIN
  FOR i IN 1 .. v_tablas.COUNT LOOP
    FOR c IN (SELECT COLUMN_NAME FROM USER_TAB_COLUMNS
               WHERE TABLE_NAME = v_tablas(i)
                 AND DATA_TYPE IN ('VARCHAR2', 'CHAR', 'NVARCHAR2')
                 AND CHAR_LENGTH < 200
                 AND COLUMN_NAME <> 'NSS') LOOP
      EXECUTE IMMEDIATE 'ALTER TABLE ' || v_tablas(i)
                        || ' MODIFY ("' || c.COLUMN_NAME || '" VARCHAR2(200 CHAR))';
      v_cambiadas := v_cambiadas + 1;
      DBMS_OUTPUT.PUT_LINE('  ' || v_tablas(i) || '.' || c.COLUMN_NAME || ' -> 200 CHAR');
    END LOOP;
  END LOOP;
  DBMS_OUTPUT.PUT_LINE('PASO 2: columnas ensanchadas a 200 = ' || v_cambiadas);
END;
/

-- ---------- PASO 3: recompilar EXAMEN2_V2 subiendo sus variables ----------
DECLARE
  v_src   CLOB;
  v_nuevo CLOB;
  n_cien  NUMBER;
  v_estado VARCHAR2(20);
BEGIN
  DBMS_LOB.CREATETEMPORARY(v_src, TRUE);
  FOR l IN (SELECT TEXT FROM USER_SOURCE
             WHERE NAME = 'PR_SERVICIO_MED_EXAMEN2_V2' AND TYPE = 'PROCEDURE' ORDER BY LINE) LOOP
    DBMS_LOB.APPEND(v_src, l.TEXT);
  END LOOP;
  IF DBMS_LOB.GETLENGTH(v_src) = 0 THEN
    RAISE_APPLICATION_ERROR(-20060, 'No existe PR_SERVICIO_MED_EXAMEN2_V2. No se hizo nada.');
  END IF;

  -- VARCHAR2(100) -> VARCHAR2(200): son CVAR1..36 + kgiro/knombre_puesto/kantiguedad/kriesgo/kturno/kepp.
  -- (No casa con "100 CHAR" de zvar2, ni con 32767/250/50/20.)
  n_cien := REGEXP_COUNT(v_src, 'VARCHAR2\s*\(\s*100\s*\)', 1, 'i');
  DBMS_OUTPUT.PUT_LINE('PASO 3: declaraciones VARCHAR2(100) encontradas = ' || n_cien || ' (se esperan ~42)');
  IF n_cien = 0 THEN
    RAISE_APPLICATION_ERROR(-20061, 'No se encontraron VARCHAR2(100): ya corregido o el codigo cambio. No se hizo nada.');
  END IF;

  v_nuevo := REGEXP_REPLACE(v_src, 'VARCHAR2\s*\(\s*100\s*\)', 'VARCHAR2(200)', 1, 0, 'i');
  -- las tres chicas de antecedentes laborales (por nombre, para no tocar kno_trabajo/kaccion/etc.)
  v_nuevo := REGEXP_REPLACE(v_nuevo, '(\bksalida\s+)VARCHAR2\s*\(\s*50\s*\)', '\1VARCHAR2(200)', 1, 1, 'i');
  v_nuevo := REGEXP_REPLACE(v_nuevo, '(\bzvar\s+)VARCHAR2\s*\(\s*20\s*\)',   '\1VARCHAR2(200)', 1, 1, 'i');
  v_nuevo := REGEXP_REPLACE(v_nuevo, '(\bzvar1\s+)VARCHAR2\s*\(\s*20\s*\)',  '\1VARCHAR2(200)', 1, 1, 'i');

  EXECUTE IMMEDIATE 'CREATE OR REPLACE ' || v_nuevo;
  SELECT STATUS INTO v_estado FROM USER_OBJECTS
   WHERE OBJECT_NAME = 'PR_SERVICIO_MED_EXAMEN2_V2' AND OBJECT_TYPE = 'PROCEDURE';
  DBMS_OUTPUT.PUT_LINE('PR_SERVICIO_MED_EXAMEN2_V2 recompilado: ' || v_estado);
  IF v_estado <> 'VALID' THEN
    RAISE_APPLICATION_ERROR(-20062, 'El clon quedo INVALIDO: revisar USER_ERRORS y restaurar el respaldo.');
  END IF;
END;
/

PROMPT === Verificacion 1: ya no quedan columnas de texto < 200 (menos NSS) en las tablas del examen ===
SELECT TABLE_NAME, COLUMN_NAME, CHAR_LENGTH
  FROM USER_TAB_COLUMNS
 WHERE DATA_TYPE IN ('VARCHAR2','CHAR','NVARCHAR2') AND CHAR_LENGTH < 200 AND COLUMN_NAME <> 'NSS'
   AND TABLE_NAME IN ('SERV_MED_EXPLORACION_FISICA','SERV_MED_ABDOMEN','SERV_MED_CUELLO',
       'SERV_MED_ANT_GIN_OBSTETRICOS','SERV_MED_ANT_LABORALES','SERV_MED_DET_ANT_LABORALES')
 ORDER BY TABLE_NAME, COLUMN_NAME;

PROMPT === Verificacion 2: EXAMEN2_V2 ya no tiene VARCHAR2(100) y esta VALID ===
SELECT STATUS FROM USER_OBJECTS WHERE OBJECT_NAME = 'PR_SERVICIO_MED_EXAMEN2_V2' AND OBJECT_TYPE = 'PROCEDURE';
SELECT COUNT(*) AS varchar2_100_restantes FROM USER_SOURCE
 WHERE NAME = 'PR_SERVICIO_MED_EXAMEN2_V2' AND TYPE = 'PROCEDURE'
   AND REGEXP_LIKE(TEXT, 'VARCHAR2\s*\(\s*100\s*\)', 'i');

WHENEVER SQLERROR CONTINUE
PROMPT
PROMPT === Fin. Si todo quedo VALID y sin columnas < 200, el blindaje a 200 esta aplicado. ===
