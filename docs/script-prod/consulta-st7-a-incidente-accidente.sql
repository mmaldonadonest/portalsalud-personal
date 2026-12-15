-- =============================================================================
-- CONSULTAS GUARDADAS COMO «ST7» -> «Incidente/Accidente»   (preparado 8-dic-2026, NO correr aun)
--   SM pidio quitar «ST7» del Tipo de consulta porque duplica «Incidente/Accidente». El 8-dic se
--   quito solo del desplegable (consultas nuevas). Las ya guardadas se QUEDAN como ST7 por decision
--   del usuario. Este script es para cuando se pida pasarlas.
--
-- BASE: BIOMETRICO de produccion (base del portal; tabla TBL_SERV_CONSULTA_MEDICA, la que escribe
--   el WS de alta de consulta). Correr conectado como BIOMETRICO, con F5. Lo corre el usuario.
-- SALIDA:   C:\miguel\consulta-st7-salida.txt
-- RESPALDO: C:\miguel\respaldosql\consulta-st7-antes.txt  (REG_ID y valor original de cada renglon)
--
-- PARTE 1 (solo lectura): cuantas son y cuales. Con esto basta para saber si vale la pena.
-- PARTE 2: v_forzar = 'N' simula; 'S' actualiza. Tope v_maximo, el UPDATE debe tocar lo contado,
--   un solo COMMIT. El valor nuevo es 'incidente_accidente', el mismo que guarda hoy el portal.
--   Ojo: en los tableros y vistas (RAMO = TIPO_CONSULTA) esas consultas cambian de renglon.
-- =============================================================================
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 250
SET PAGESIZE 50000
SET TRIMSPOOL ON

-- ---------------------------------------------------------------- RESPALDO (lectura)
SPOOL C:\miguel\respaldosql\consulta-st7-antes.txt
SELECT REG_ID, TO_CHAR(FECHA, 'YYYY-MM-DD HH24:MI') FECHA, TIPO_CONSULTA
  FROM TBL_SERV_CONSULTA_MEDICA
 WHERE LOWER(TRIM(TIPO_CONSULTA)) = 'st7'
 ORDER BY REG_ID;
SPOOL OFF

SPOOL C:\miguel\consulta-st7-salida.txt

-- ---------------------------------------------------------------- PARTE 1: cuantas (lectura)
PROMPT === Consultas ST7 por anio (sin NSS ni nombres) ===
SELECT TO_CHAR(FECHA, 'YYYY') ANIO, TRIM(TIPO_CONSULTA) VALOR, COUNT(*) N
  FROM TBL_SERV_CONSULTA_MEDICA
 WHERE LOWER(TRIM(TIPO_CONSULTA)) = 'st7'
 GROUP BY TO_CHAR(FECHA, 'YYYY'), TRIM(TIPO_CONSULTA)
 ORDER BY 1, 2;

PROMPT === Detalle: causa y area de cada una ===
SELECT REG_ID, TO_CHAR(FECHA, 'YYYY-MM-DD HH24:MI') FECHA,
       SUBSTR(CAUSA, 1, 30) CAUSA, SUBSTR(AREA_DE_ACCIDENTE, 1, 25) AREA,
       SUBSTR(NOMBRE_USUARIO, 1, 30) CAPTURO
  FROM TBL_SERV_CONSULTA_MEDICA
 WHERE LOWER(TRIM(TIPO_CONSULTA)) = 'st7'
 ORDER BY FECHA;

-- ---------------------------------------------------------------- PARTE 2: actualizar
DECLARE
  v_forzar CONSTANT VARCHAR2(1) := 'N';     -- <== 'N' simula | 'S' actualiza
  v_maximo CONSTANT NUMBER      := 500;     -- <== subir solo si la PARTE 1 da mas y se acepto
  v_antes  NUMBER;
BEGIN
  SELECT COUNT(*) INTO v_antes
    FROM TBL_SERV_CONSULTA_MEDICA
   WHERE LOWER(TRIM(TIPO_CONSULTA)) = 'st7';

  DBMS_OUTPUT.PUT_LINE(CASE v_forzar WHEN 'S' THEN '*** ACTUALIZANDO ***' ELSE 'SIMULACRO (no se cambia nada)' END);
  DBMS_OUTPUT.PUT_LINE('Consultas ST7: ' || v_antes);

  IF v_antes = 0 THEN
    DBMS_OUTPUT.PUT_LINE('No hay nada que pasar.');
    RETURN;
  END IF;
  IF v_antes > v_maximo THEN
    DBMS_OUTPUT.PUT_LINE('*** Pasa del tope de ' || v_maximo || '. No se cambio NADA.');
    RETURN;
  END IF;
  IF v_forzar <> 'S' THEN
    DBMS_OUTPUT.PUT_LINE('Simulacro terminado. Revisar la PARTE 1 y correr con v_forzar = ''S''.');
    RETURN;
  END IF;

  UPDATE TBL_SERV_CONSULTA_MEDICA
     SET TIPO_CONSULTA = 'incidente_accidente'
   WHERE LOWER(TRIM(TIPO_CONSULTA)) = 'st7';
  IF SQL%ROWCOUNT <> v_antes THEN
    RAISE_APPLICATION_ERROR(-20001, 'Se contaron ' || v_antes || ' y el UPDATE toco ' || SQL%ROWCOUNT);
  END IF;

  COMMIT;
  DBMS_OUTPUT.PUT_LINE('Listo: ' || v_antes || ' consultas pasadas a incidente_accidente. COMMIT hecho.');
EXCEPTION WHEN OTHERS THEN
  ROLLBACK;
  DBMS_OUTPUT.PUT_LINE('*** Error, no se cambio nada (ROLLBACK): ' || SQLERRM);
  RAISE;
END;
/

-- Comprobacion (solo lectura). Despues de correr con 'S' debe dar 0.
SELECT COUNT(*) QUEDAN_ST7 FROM TBL_SERV_CONSULTA_MEDICA WHERE LOWER(TRIM(TIPO_CONSULTA)) = 'st7';

SPOOL OFF
