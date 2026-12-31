-- =============================================================================
-- CONSULTAS QUE SE PERDIAN SIN AVISO (24-dic-2026): ampliar a 4000 los textos de la consulta medica
--   y clonar el WS de alta  Servcio/consulta  ->  Servcio/consulta_v2
-- =============================================================================
-- BASE    : BIOMETRICO de PRODUCCION (tabla TBL_SERV_CONSULTA_MEDICA y modulo ORDS "Portal_medico", ruta
--           /Servcio/). Correr CONECTADO COMO BIOMETRICO, con F5. Lo corre el usuario.
--
-- CAUSA: el handler POST Servcio/consulta copia cada texto a variables VARCHAR2(500) y la tabla tiene
--   las columnas en VARCHAR2(500). Con una nota mas larga (500 BYTES: acentos y ñ cuentan 2) Oracle da
--   error, el handler hace ROLLBACK y contesta HTTP 200 «Error al proceso de insercion». El portal lo
--   tomaba como guardado: la consulta no quedaba (24-dic: 3 consultas de 2 trabajadores).
--
-- QUE HACE:
--   0) Revision previa: esquema correcto, handler vivo encontrado, consulta_v2 NO existe, sin indices
--      sobre las 4 columnas. Si algo no cuadra se detiene SIN hacer nada.
--   1) RESPALDO en C:\miguel\respaldosql\ : definicion de la tabla y codigo del handler vivo.
--   2) ALTER TABLE: MOTIVO_CONSULTA, EXPLORACION_FISICA, DIAGNOSTICO y TRATAMIENTO de 500 a 4000 BYTE
--      (solo las que midan menos de 4000). No mueve datos; es inmediato.
--   3) Handler POST Servcio/consulta_v2: COPIA EXACTA del vivo con tres cambios:
--        a) CVAR12..CVAR15 (motivo, exploracion, diagnostico, tratamiento) de VARCHAR2(500) a VARCHAR2(4000)
--        b) kdata (donde guarda el error) de VARCHAR2(250) a VARCHAR2(4000)
--        c) en el EXCEPTION anota el error en SERV_MED_LOG_PROC (bitacora de E-024), si existe
--   4) Verificacion.
-- QUE NO HACE: no toca el handler Servcio/consulta (lo sigue usando el WAR actual y el PHP). No cambia
--   ni borra datos. El WS de lectura (conuslta_medica_usuario) no se toca: lee las columnas directo.
--
-- ORDEN: correr ESTE script ANTES de instalar el WAR que apunta a Servcio/consulta_v2. El WAR actual
--   sigue funcionando igual despues de correrlo (columnas mas anchas no le afectan).
--
-- Si sale ORA-00054 (recurso ocupado) en el paso 2: alguien guardaba en ese instante; volver a correr.
--   El script se puede repetir: lo que ya este hecho no lo repite (salvo si consulta_v2 ya existe:
--   entonces se detiene en el paso 0 para no pisarlo).
--
-- REVERSA:
--   - Handler:  BEGIN ORDS.DELETE_TEMPLATE(p_module_name => 'Portal_medico', p_pattern => 'consulta_v2'); COMMIT; END;
--               (y regresar al WAR anterior)
--   - Columnas: NO hace falta regresarlas; mas anchas no rompen nada. Solo se pueden volver a 500 si
--               ningun texto pasa de 500 bytes (ver el paso 4).
--
-- SALIDA: C:\miguel\consulta-alta-v2-4000-24dic-salida.txt
-- Correr con:  @C:\miguel\portalsalud-personal\docs\script-prod\consulta-alta-v2-4000-24dic.sql
-- =============================================================================
SET SERVEROUTPUT ON SIZE UNLIMITED
WHENEVER SQLERROR EXIT ROLLBACK
SPOOL C:\miguel\consulta-alta-v2-4000-24dic-salida.txt

PROMPT === 0) Revision previa ===
DECLARE
  n NUMBER;
BEGIN
  SELECT COUNT(*) INTO n FROM USER_TABLES WHERE TABLE_NAME = 'TBL_SERV_CONSULTA_MEDICA';
  IF n <> 1 THEN
    RAISE_APPLICATION_ERROR(-20001, 'No encuentro TBL_SERV_CONSULTA_MEDICA en este esquema: conectate como BIOMETRICO. No se hizo nada.');
  END IF;
  SELECT COUNT(*) INTO n
    FROM USER_ORDS_HANDLERS h
    JOIN USER_ORDS_TEMPLATES t ON t.ID = h.TEMPLATE_ID
    JOIN USER_ORDS_MODULES m ON m.ID = t.MODULE_ID
   WHERE m.NAME = 'Portal_medico' AND t.URI_TEMPLATE = 'consulta' AND h.METHOD = 'POST';
  IF n <> 1 THEN
    RAISE_APPLICATION_ERROR(-20002, 'No encuentro el handler POST Servcio/consulta (' || n || '). No se hizo nada.');
  END IF;
  SELECT COUNT(*) INTO n
    FROM USER_ORDS_TEMPLATES t JOIN USER_ORDS_MODULES m ON m.ID = t.MODULE_ID
   WHERE m.NAME = 'Portal_medico' AND t.URI_TEMPLATE = 'consulta_v2';
  IF n > 0 THEN
    RAISE_APPLICATION_ERROR(-20003, 'Ya existe Servcio/consulta_v2: no lo piso. Revisar antes de volver a correr. No se hizo nada.');
  END IF;
  -- un indice sobre un texto de 4000 podria impedir el ALTER: si lo hay, mejor revisarlo antes
  SELECT COUNT(*) INTO n FROM USER_IND_COLUMNS
   WHERE TABLE_NAME = 'TBL_SERV_CONSULTA_MEDICA'
     AND COLUMN_NAME IN ('MOTIVO_CONSULTA', 'EXPLORACION_FISICA', 'DIAGNOSTICO', 'TRATAMIENTO');
  IF n > 0 THEN
    RAISE_APPLICATION_ERROR(-20004, 'Hay ' || n || ' indice(s) sobre las columnas a ampliar: revisar antes. No se hizo nada.');
  END IF;
  DBMS_OUTPUT.PUT_LINE('OK: esquema ' || USER || ', tabla y handler encontrados, consulta_v2 no existe, sin indices.');
END;
/

PROMPT --- Objetos que dependen de la tabla (informativo: Oracle los recompila solos si quedan invalidos)
COLUMN NAME FORMAT A40
COLUMN TYPE FORMAT A20
SELECT NAME, TYPE FROM USER_DEPENDENCIES
 WHERE REFERENCED_NAME = 'TBL_SERV_CONSULTA_MEDICA' AND REFERENCED_TYPE = 'TABLE'
 ORDER BY TYPE, NAME;

PROMPT --- Ancho actual y texto mas largo guardado (bytes)
COLUMN COLUMN_NAME FORMAT A22
SELECT COLUMN_NAME, DATA_TYPE, DATA_LENGTH, CHAR_USED FROM USER_TAB_COLUMNS
 WHERE TABLE_NAME = 'TBL_SERV_CONSULTA_MEDICA'
   AND COLUMN_NAME IN ('MOTIVO_CONSULTA', 'EXPLORACION_FISICA', 'DIAGNOSTICO', 'TRATAMIENTO')
 ORDER BY COLUMN_NAME;
SELECT MAX(LENGTHB(MOTIVO_CONSULTA)) MAX_MOTIVO, MAX(LENGTHB(EXPLORACION_FISICA)) MAX_EXPLORACION,
       MAX(LENGTHB(DIAGNOSTICO)) MAX_DIAGNOSTICO, MAX(LENGTHB(TRATAMIENTO)) MAX_TRATAMIENTO
  FROM TBL_SERV_CONSULTA_MEDICA;
SPOOL OFF

-- ---------- 1) RESPALDO (antes de cambiar nada) ----------
SET PAGESIZE 0
SET LINESIZE 32767
SET LONG 1000000
SET LONGCHUNKSIZE 32767
SET TRIMSPOOL ON
SET FEEDBACK OFF
SET HEADING OFF
SET VERIFY OFF
SET ECHO OFF
SPOOL C:\miguel\respaldosql\TBL_SERV_CONSULTA_MEDICA_ddl_antes_24dic2026.sql
SELECT '-- RESPALDO de la definicion de TBL_SERV_CONSULTA_MEDICA (BIOMETRICO de produccion), '
       || TO_CHAR(SYSDATE, 'DD-MM-YYYY HH24:MI') || ', antes de consulta-alta-v2-4000-24dic.sql' FROM DUAL;
SELECT '-- Solo referencia: NO correr (crearia la tabla). Para regresar una columna: ALTER TABLE ... MODIFY.' FROM DUAL;
SELECT DBMS_METADATA.GET_DDL('TABLE', 'TBL_SERV_CONSULTA_MEDICA') FROM DUAL;
SPOOL OFF
SPOOL C:\miguel\respaldosql\Servcio_consulta_POST_antes_24dic2026.sql
SELECT '-- RESPALDO del handler POST Servcio/consulta (modulo Portal_medico, BIOMETRICO de produccion), '
       || TO_CHAR(SYSDATE, 'DD-MM-YYYY HH24:MI') || '. Este script NO lo modifica; se guarda como referencia.' FROM DUAL;
SELECT h.SOURCE
  FROM USER_ORDS_HANDLERS h
  JOIN USER_ORDS_TEMPLATES t ON t.ID = h.TEMPLATE_ID
  JOIN USER_ORDS_MODULES m ON m.ID = t.MODULE_ID
 WHERE m.NAME = 'Portal_medico' AND t.URI_TEMPLATE = 'consulta' AND h.METHOD = 'POST';
SPOOL OFF
SET PAGESIZE 50
SET LINESIZE 200
SET HEADING ON
SET FEEDBACK ON

SPOOL C:\miguel\consulta-alta-v2-4000-24dic-salida.txt APPEND
PROMPT Respaldos en C:\miguel\respaldosql\ (revisar que existan y no esten vacios):
PROMPT   TBL_SERV_CONSULTA_MEDICA_ddl_antes_24dic2026.sql
PROMPT   Servcio_consulta_POST_antes_24dic2026.sql

PROMPT === 2) Ampliar las 4 columnas a 4000 BYTE ===
DECLARE
  v_cols VARCHAR2(400);
BEGIN
  FOR c IN (SELECT COLUMN_NAME FROM USER_TAB_COLUMNS
             WHERE TABLE_NAME = 'TBL_SERV_CONSULTA_MEDICA'
               AND COLUMN_NAME IN ('MOTIVO_CONSULTA', 'EXPLORACION_FISICA', 'DIAGNOSTICO', 'TRATAMIENTO')
               AND DATA_LENGTH < 4000
             ORDER BY COLUMN_NAME) LOOP
    v_cols := v_cols || CASE WHEN v_cols IS NOT NULL THEN ', ' END || c.COLUMN_NAME || ' VARCHAR2(4000 BYTE)';
  END LOOP;
  IF v_cols IS NULL THEN
    DBMS_OUTPUT.PUT_LINE('Las 4 columnas ya median 4000: nada que ampliar.');
  ELSE
    EXECUTE IMMEDIATE 'ALTER TABLE TBL_SERV_CONSULTA_MEDICA MODIFY (' || v_cols || ')';
    DBMS_OUTPUT.PUT_LINE('Ampliadas: ' || v_cols);
  END IF;
END;
/

PROMPT === 3) Handler POST Servcio/consulta_v2 (copia del vivo con variables de 4000) ===
DECLARE
  v_src   CLOB;
  v_nuevo CLOB;
  v_log   NUMBER;

  -- cada patron debe aparecer EXACTAMENTE una vez en el codigo vivo; si no, no se crea nada
  PROCEDURE exactamente_una(p_patron IN VARCHAR2, p_que IN VARCHAR2) IS
    n NUMBER := REGEXP_COUNT(v_src, p_patron, 1, 'i');
  BEGIN
    IF n <> 1 THEN
      RAISE_APPLICATION_ERROR(-20010, 'El handler vivo no tiene la forma esperada (' || p_que || ': ' || n
        || ' veces). No se creo consulta_v2.');
    END IF;
  END;
BEGIN
  SELECT h.SOURCE INTO v_src
    FROM USER_ORDS_HANDLERS h
    JOIN USER_ORDS_TEMPLATES t ON t.ID = h.TEMPLATE_ID
    JOIN USER_ORDS_MODULES m ON m.ID = t.MODULE_ID
   WHERE m.NAME = 'Portal_medico' AND t.URI_TEMPLATE = 'consulta' AND h.METHOD = 'POST';

  -- que las variables sean las de esos 4 campos (como en docs/contextoWS.txt)
  exactamente_una('cvar12\s*:=\s*apex_json\.get_varchar2\s*\(\s*p_path\s*=>\s*''MOTIVO_CONSULTA''', 'cvar12 = MOTIVO_CONSULTA');
  exactamente_una('cvar13\s*:=\s*apex_json\.get_varchar2\s*\(\s*p_path\s*=>\s*''EXPLORACION_FISICA''', 'cvar13 = EXPLORACION_FISICA');
  exactamente_una('cvar14\s*:=\s*apex_json\.get_varchar2\s*\(\s*p_path\s*=>\s*''DIAGNOSTICO''', 'cvar14 = DIAGNOSTICO');
  exactamente_una('cvar15\s*:=\s*apex_json\.get_varchar2\s*\(\s*p_path\s*=>\s*''TRATAMIENTO''', 'cvar15 = TRATAMIENTO');
  exactamente_una('CVAR12\s+varchar2\s*\(\s*500\s*\)', 'declaracion CVAR12');
  exactamente_una('CVAR13\s+varchar2\s*\(\s*500\s*\)', 'declaracion CVAR13');
  exactamente_una('CVAR14\s+varchar2\s*\(\s*500\s*\)', 'declaracion CVAR14');
  exactamente_una('CVAR15\s+varchar2\s*\(\s*500\s*\)', 'declaracion CVAR15');
  exactamente_una('kdata\s+varchar2\s*\(\s*250\s*\)', 'declaracion kdata');
  exactamente_una('kdata\s*:=\s*sqlerrm\s*;', 'kdata := sqlerrm');

  v_nuevo := v_src;
  v_nuevo := REGEXP_REPLACE(v_nuevo, 'CVAR12\s+varchar2\s*\(\s*500\s*\)', 'CVAR12 varchar2(4000)', 1, 1, 'i');
  v_nuevo := REGEXP_REPLACE(v_nuevo, 'CVAR13\s+varchar2\s*\(\s*500\s*\)', 'CVAR13 varchar2(4000)', 1, 1, 'i');
  v_nuevo := REGEXP_REPLACE(v_nuevo, 'CVAR14\s+varchar2\s*\(\s*500\s*\)', 'CVAR14 varchar2(4000)', 1, 1, 'i');
  v_nuevo := REGEXP_REPLACE(v_nuevo, 'CVAR15\s+varchar2\s*\(\s*500\s*\)', 'CVAR15 varchar2(4000)', 1, 1, 'i');
  v_nuevo := REGEXP_REPLACE(v_nuevo, 'kdata\s+varchar2\s*\(\s*250\s*\)', 'kdata varchar2(4000)', 1, 1, 'i');

  -- bitacora de E-024 (transaccion autonoma: el ROLLBACK del handler no la borra), solo si existe
  SELECT COUNT(*) INTO v_log FROM USER_OBJECTS WHERE OBJECT_NAME = 'PR_SERV_MED_LOG_PROC' AND OBJECT_TYPE = 'PROCEDURE';
  IF v_log = 1 THEN
    v_nuevo := REGEXP_REPLACE(v_nuevo, 'kdata\s*:=\s*sqlerrm\s*;',
      'kdata := sqlerrm; PR_SERV_MED_LOG_PROC(''Servcio/consulta_v2'', knns, SQLCODE, SQLERRM, DBMS_UTILITY.FORMAT_ERROR_BACKTRACE);',
      1, 1, 'i');
    DBMS_OUTPUT.PUT_LINE('Con bitacora: los errores quedan en SERV_MED_LOG_PROC.');
  ELSE
    DBMS_OUTPUT.PUT_LINE('Sin bitacora: PR_SERV_MED_LOG_PROC no existe en este esquema.');
  END IF;

  IF REGEXP_COUNT(v_nuevo, 'varchar2\s*\(\s*4000\s*\)', 1, 'i') < 5 THEN
    RAISE_APPLICATION_ERROR(-20011, 'El reemplazo no quedo completo. No se creo consulta_v2.');
  END IF;

  ORDS.DEFINE_TEMPLATE(p_module_name => 'Portal_medico', p_pattern => 'consulta_v2',
                       p_comments => '24-dic-2026: igual a consulta, textos de 4000 y error en SERV_MED_LOG_PROC');
  ORDS.DEFINE_HANDLER(p_module_name => 'Portal_medico', p_pattern => 'consulta_v2', p_method => 'POST',
                      p_source_type => ORDS.source_type_plsql, p_source => v_nuevo);
  COMMIT;
  DBMS_OUTPUT.PUT_LINE('Servcio/consulta_v2 publicado (POST).');
END;
/

PROMPT === 4) Verificacion ===
PROMPT --- Columnas (las 4 deben decir 4000)
SELECT COLUMN_NAME, DATA_TYPE, DATA_LENGTH, CHAR_USED FROM USER_TAB_COLUMNS
 WHERE TABLE_NAME = 'TBL_SERV_CONSULTA_MEDICA'
   AND COLUMN_NAME IN ('MOTIVO_CONSULTA', 'EXPLORACION_FISICA', 'DIAGNOSTICO', 'TRATAMIENTO')
 ORDER BY COLUMN_NAME;
PROMPT --- Handlers (deben salir consulta y consulta_v2, los dos POST)
COLUMN URI_TEMPLATE FORMAT A20
SELECT t.URI_TEMPLATE, h.METHOD, h.SOURCE_TYPE, DBMS_LOB.GETLENGTH(h.SOURCE) LARGO_CODIGO
  FROM USER_ORDS_HANDLERS h JOIN USER_ORDS_TEMPLATES t ON t.ID = h.TEMPLATE_ID JOIN USER_ORDS_MODULES m ON m.ID = t.MODULE_ID
 WHERE m.NAME = 'Portal_medico' AND t.URI_TEMPLATE IN ('consulta', 'consulta_v2')
 ORDER BY t.URI_TEMPLATE;
PROMPT --- Objetos invalidos que dependan de la tabla (si sale alguna vista o procedimiento, Oracle lo
PROMPT     recompila solo la siguiente vez que se use; si sigue INVALID despues, avisar)
SELECT o.OBJECT_NAME, o.OBJECT_TYPE, o.STATUS FROM USER_OBJECTS o
 WHERE o.STATUS <> 'VALID'
   AND o.OBJECT_NAME IN (SELECT NAME FROM USER_DEPENDENCIES WHERE REFERENCED_NAME = 'TBL_SERV_CONSULTA_MEDICA');
SPOOL OFF
WHENEVER SQLERROR CONTINUE
