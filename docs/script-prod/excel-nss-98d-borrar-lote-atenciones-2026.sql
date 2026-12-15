-- =============================================================================
-- CARGA DE EXCEL -- QUITAR LA CARGA DE «ATENCIONES MEDICAS 2026.xlsx» (12-nov-2026)
--
-- BASE: BIOMETRICO de produccion (tablas del portal SERV_MED_XLS_* y SERV_MED_FS_FILE). Lo corre el usuario.
--
-- Por que: la carga entro bien (18,196 renglones, Inicio: Consultas «Excel 18,196»), pero al layout le faltan
-- columnas (edad, sexo y otras). Se quita para volver a cargar con el layout completo.
--
-- Que hace:
--   1) Encuentra el lote SOLO: layout ATENCIONES, archivo «ATENCIONES MEDICAS 2026%», cargado hoy. Si no hay
--      exactamente uno, no hace nada (y se puede fijar a mano en v_lote).
--   2) Borra sus renglones de SERV_MED_XLS_ATENCION y el renglon del lote en SERV_MED_XLS_LOTE.
--   3) El original subido (SERV_MED_FS_FILE, BUSINESS_KEY 'XLS_LOTE:<lote>' y ':CORRECCIONES') queda con
--      STATUS = 'DELETED' (borrado logico, como el resto del portal); el archivo se queda en disco.
-- Que NO hace: no toca otros lotes ni otros layouts. Esta carga no sustituyo nada: antes de cargar el Inicio
--   decia «Excel 0» en Consultas, asi que no habia atenciones de lotes anteriores que regresar.
-- Reversa: volver a cargar el Excel desde la pantalla.
--
-- CANDADOS: simulacro por defecto; el DELETE debe borrar exactamente lo contado; todo o nada.
-- Correr con:  @C:\miguel\portalsalud-personal\docs\script-prod\excel-nss-98d-borrar-lote-atenciones-2026.sql
-- =============================================================================
SET SERVEROUTPUT ON SIZE UNLIMITED

PROMPT === Lotes de ATENCIONES (para revisar) ===
SELECT ID, ARCHIVO, ESTADO, FILAS_LEIDAS, FILAS_VALIDAS, FILAS_DUPLICADAS, FILAS_ERROR,
       TO_CHAR(CREATED_AT, 'DD-MM-YYYY HH24:MI') CREADO, CREATED_BY
  FROM SERV_MED_XLS_LOTE WHERE LAYOUT = 'ATENCIONES' ORDER BY ID DESC;

DECLARE
  v_forzar CONSTANT VARCHAR2(1) := 'N';     -- <== 'N' simula | 'S' borra
  v_lote   NUMBER := NULL;                  -- <== dejar NULL para encontrarlo solo, o poner el numero
  v_archivo VARCHAR2(400);
  v_estado  VARCHAR2(30);
  v_n      NUMBER;
  v_borr   NUMBER;
  v_fs     NUMBER;
BEGIN
  DBMS_OUTPUT.PUT_LINE(CASE v_forzar WHEN 'S' THEN '*** BORRANDO ***' ELSE 'SIMULACRO (no se borra nada)' END);
  IF v_lote IS NULL THEN
    SELECT COUNT(*) INTO v_n FROM SERV_MED_XLS_LOTE
     WHERE LAYOUT = 'ATENCIONES' AND UPPER(ARCHIVO) LIKE 'ATENCIONES MEDICAS 2026%'
       AND CREATED_AT >= TRUNC(SYSDATE) AND ESTADO IN ('OK', 'CON_ERRORES');
    IF v_n <> 1 THEN
      DBMS_OUTPUT.PUT_LINE('*** Hay ' || v_n || ' lotes que coinciden (se espera 1). Poner v_lote a mano con la lista de arriba. No se hizo nada.');
      RETURN;
    END IF;
    SELECT ID INTO v_lote FROM SERV_MED_XLS_LOTE
     WHERE LAYOUT = 'ATENCIONES' AND UPPER(ARCHIVO) LIKE 'ATENCIONES MEDICAS 2026%'
       AND CREATED_AT >= TRUNC(SYSDATE) AND ESTADO IN ('OK', 'CON_ERRORES');
  END IF;

  SELECT ARCHIVO, ESTADO INTO v_archivo, v_estado FROM SERV_MED_XLS_LOTE WHERE ID = v_lote AND LAYOUT = 'ATENCIONES';
  SELECT COUNT(*) INTO v_n FROM SERV_MED_XLS_ATENCION WHERE LOTE_ID = v_lote;
  SELECT COUNT(*) INTO v_fs FROM SERV_MED_FS_FILE
   WHERE BUSINESS_KEY IN ('XLS_LOTE:' || v_lote, 'XLS_LOTE:' || v_lote || ':CORRECCIONES') AND STATUS = 'ACTIVE';
  DBMS_OUTPUT.PUT_LINE('Lote ' || v_lote || ' | ' || v_archivo || ' | ' || v_estado);
  DBMS_OUTPUT.PUT_LINE('  SERV_MED_XLS_ATENCION     ' || v_n || ' renglones a borrar');
  DBMS_OUTPUT.PUT_LINE('  SERV_MED_XLS_LOTE         1 renglon a borrar');
  DBMS_OUTPUT.PUT_LINE('  SERV_MED_FS_FILE          ' || v_fs || ' archivo(s) original(es) a marcar DELETED');

  IF v_forzar <> 'S' THEN
    DBMS_OUTPUT.PUT_LINE('Simulacro terminado. Si cuadra, correr con v_forzar = ''S''.');
    RETURN;
  END IF;

  DELETE FROM SERV_MED_XLS_ATENCION WHERE LOTE_ID = v_lote;
  v_borr := SQL%ROWCOUNT;
  IF v_borr <> v_n THEN
    RAISE_APPLICATION_ERROR(-20001, 'Se contaron ' || v_n || ' y el DELETE toco ' || v_borr || '. ROLLBACK.');
  END IF;
  UPDATE SERV_MED_FS_FILE SET STATUS = 'DELETED', UPDATED_AT = SYSTIMESTAMP, UPDATED_BY = 'excel-nss-98d'
   WHERE BUSINESS_KEY IN ('XLS_LOTE:' || v_lote, 'XLS_LOTE:' || v_lote || ':CORRECCIONES') AND STATUS = 'ACTIVE';
  DELETE FROM SERV_MED_XLS_LOTE WHERE ID = v_lote;
  COMMIT;
  DBMS_OUTPUT.PUT_LINE('Lote ' || v_lote || ' quitado: ' || v_borr || ' renglones. COMMIT hecho.');
EXCEPTION WHEN OTHERS THEN
  ROLLBACK;
  DBMS_OUTPUT.PUT_LINE('*** Error, no se borro nada (ROLLBACK): ' || SQLERRM);
  RAISE;
END;
/

PROMPT === Comprobacion: atenciones del Excel que quedan (con 'S' debe ser 0 si no hay otros lotes) ===
SELECT COUNT(*) ATENCIONES_EXCEL FROM SERV_MED_XLS_ATENCION;
PROMPT === Consultas del Excel en la vista del Inicio (con 'S' debe ser 0) ===
SELECT FUENTE, COUNT(*) N FROM SERV_MED_V_ATENCION GROUP BY FUENTE;
