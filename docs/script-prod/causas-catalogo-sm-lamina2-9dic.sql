-- =============================================================================
-- Causas de consulta = lista de la lamina 2 de SM (CONSULTAS(1).pptx) - 9-dic-2026
--
-- BASE: BIOMETRICO de PRODUCCION (base del portal). Tabla SERV_MED_CAT_CAUSA_CONSULTA. Correr con F5.
--
-- QUE HACE:
--   1) Da de alta las causas de SM que faltan (texto exacto del catalogo de SM, CatalogosNss.CAUSA_CONSULTA,
--      el mismo del Excel, para que cuadren tableros y cargas). Si ya existe inactiva, la reactiva.
--   2) DESACTIVA (no borra) las demas causas activas: las 24 viejas del portal (Golpe/contusion, Mareo...).
--      Las consultas guardan el TEXTO de la causa, asi que las ya capturadas se siguen viendo igual.
--   FISIOTERAPIA y Otro no salen en la lamina: cada una tiene su interruptor abajo. Por default SE QUEDAN
--   ACTIVAS (el usuario no ha decidido); cambiar a 'S' solo si se decide quitarlas.
--
-- CANDADOS: simulacro con ROLLBACK ('N'); topes de altas y bajas; todo o nada.
-- RESPALDO: catalogo completo antes del cambio a C:\miguel\respaldosql\causas-catalogo-antes-lamina2-9dic.txt
-- REGRESAR: con el respaldo se sabe que estaba activo; reactivar es UPDATE ... SET ACTIVO = 'Y'.
-- SALIDA: C:\miguel\causas-catalogo-sm-lamina2-salida.txt
-- =============================================================================
SET SERVEROUTPUT ON SIZE UNLIMITED
SET LINESIZE 200 PAGESIZE 200 TRIMSPOOL ON
SET DEFINE OFF
COLUMN NOMBRE FORMAT A45
COLUMN NOMBRE_USUARIO FORMAT A20

SPOOL C:\miguel\respaldosql\causas-catalogo-antes-lamina2-9dic.txt
SELECT REG_ID, NOMBRE, ACTIVO, TO_CHAR(FECHA_ALTA, 'YYYY-MM-DD HH24:MI') ALTA,
       TO_CHAR(FECHA_BAJA, 'YYYY-MM-DD HH24:MI') BAJA, NOMBRE_USUARIO
  FROM SERV_MED_CAT_CAUSA_CONSULTA
 ORDER BY REG_ID;
SPOOL OFF

SPOOL C:\miguel\causas-catalogo-sm-lamina2-salida.txt
DECLARE
  v_forzar          CONSTANT VARCHAR2(1) := 'N';  -- <== 'N' simula (hace todo y ROLLBACK) | 'S' guarda
  v_quitar_fisio    CONSTANT VARCHAR2(1) := 'N';  -- <== 'S' = desactivar FISIOTERAPIA (no sale en la lamina)
  v_quitar_otro     CONSTANT VARCHAR2(1) := 'N';  -- <== 'S' = desactivar Otro (ya no habria causa libre)
  v_max_altas       CONSTANT NUMBER := 25;
  v_max_bajas       CONSTANT NUMBER := 30;

  TYPE t_lista IS TABLE OF VARCHAR2(200);
  -- Las 25 de la lamina, en su orden (el portal las muestra en orden alfabetico)
  sm t_lista := t_lista(
    'ACIDO PEPTICA', 'ALERGIA / INTOXICACION', 'BUCODENTAL', 'CIRCULATORIO', 'CURACION', 'DERMATOLOGICO',
    'DIGESTIVO', 'EMBARAZO (DETECCION/CONTROL)', 'ENDOCRINO', 'GENITOURINARIO', 'GINECOLOGICO', 'INYECCION',
    'NEUROLOGICO', 'OFTALMICO', 'OTICO', 'PSICOSOMATICO', 'RESPIRATORIO', 'TENSION ARTERIAL (DETEC/CONTROL)',
    'TOMA DE GLUCOSA', 'VACUNA / METODO PF / SEG SALUD', 'NOM 035',
    'MT - ALGIA / MIALGIA /CONTUSION', 'MP - ALGIA / MIALGIA /CONTUSION', 'GRAL - ALGIA / MIALGIA /CONTUSION',
    'CERVICAL / DORSAL / LUMBAR');
  v_existe  NUMBER;
  v_activo  CHAR(1);
  v_altas   NUMBER := 0;
  v_reacts  NUMBER := 0;
  v_bajas   NUMBER := 0;
  v_es_sm   BOOLEAN;
BEGIN
  -- 1) Altas / reactivaciones de la lista de SM
  FOR i IN 1 .. sm.COUNT LOOP
    SELECT COUNT(*), MAX(ACTIVO) INTO v_existe, v_activo
      FROM SERV_MED_CAT_CAUSA_CONSULTA WHERE UPPER(TRIM(NOMBRE)) = UPPER(sm(i));
    IF v_existe = 0 THEN
      INSERT INTO SERV_MED_CAT_CAUSA_CONSULTA (NOMBRE, ID_USUARIO, NOMBRE_USUARIO)
      VALUES (sm(i), '747849849', 'SM LAMINA2 9-DIC');
      v_altas := v_altas + 1;
      DBMS_OUTPUT.PUT_LINE('ALTA:        ' || sm(i));
    ELSIF v_activo = 'N' THEN
      UPDATE SERV_MED_CAT_CAUSA_CONSULTA SET ACTIVO = 'Y', FECHA_BAJA = NULL
       WHERE UPPER(TRIM(NOMBRE)) = UPPER(sm(i));
      v_reacts := v_reacts + 1;
      DBMS_OUTPUT.PUT_LINE('REACTIVADA:  ' || sm(i));
    ELSE
      DBMS_OUTPUT.PUT_LINE('ya estaba:   ' || sm(i));
    END IF;
  END LOOP;

  -- 2) Bajas: toda causa activa que no sea de la lista (respetando los interruptores de FISIOTERAPIA y Otro)
  FOR c IN (SELECT REG_ID, NOMBRE FROM SERV_MED_CAT_CAUSA_CONSULTA WHERE ACTIVO = 'Y' ORDER BY NOMBRE) LOOP
    v_es_sm := FALSE;
    FOR i IN 1 .. sm.COUNT LOOP
      IF UPPER(TRIM(c.NOMBRE)) = UPPER(sm(i)) THEN v_es_sm := TRUE; END IF;
    END LOOP;
    IF v_es_sm THEN
      NULL;
    ELSIF UPPER(TRIM(c.NOMBRE)) = 'FISIOTERAPIA' AND v_quitar_fisio <> 'S' THEN
      DBMS_OUTPUT.PUT_LINE('se queda:    ' || c.NOMBRE || '  (interruptor v_quitar_fisio = N)');
    ELSIF UPPER(TRIM(c.NOMBRE)) = 'OTRO' AND v_quitar_otro <> 'S' THEN
      DBMS_OUTPUT.PUT_LINE('se queda:    ' || c.NOMBRE || '  (interruptor v_quitar_otro = N)');
    ELSE
      UPDATE SERV_MED_CAT_CAUSA_CONSULTA SET ACTIVO = 'N', FECHA_BAJA = SYSDATE WHERE REG_ID = c.REG_ID;
      v_bajas := v_bajas + 1;
      DBMS_OUTPUT.PUT_LINE('DESACTIVADA: ' || c.NOMBRE);
    END IF;
  END LOOP;

  DBMS_OUTPUT.PUT_LINE('---');
  DBMS_OUTPUT.PUT_LINE('Altas: ' || v_altas || ' | Reactivadas: ' || v_reacts || ' | Desactivadas: ' || v_bajas);

  IF v_altas + v_reacts > v_max_altas OR v_bajas > v_max_bajas THEN
    ROLLBACK;
    DBMS_OUTPUT.PUT_LINE('ROLLBACK: se pasa de los topes. Nada cambio. Pasale esta salida a Claude.');
  ELSIF v_forzar <> 'S' THEN
    ROLLBACK;
    DBMS_OUTPUT.PUT_LINE('SIMULACRO: se hizo todo y se deshizo (ROLLBACK). Nada cambio.');
    DBMS_OUTPUT.PUT_LINE('Si cuadra, cambia v_forzar a ''S'' y vuelve a correr.');
  ELSE
    COMMIT;
    DBMS_OUTPUT.PUT_LINE('GUARDADO.');
  END IF;
END;
/

PROMPT === Causas activas (lo que vera el medico al capturar) ===
SELECT REG_ID, NOMBRE, NOMBRE_USUARIO FROM SERV_MED_CAT_CAUSA_CONSULTA WHERE ACTIVO = 'Y' ORDER BY NOMBRE;
SPOOL OFF
