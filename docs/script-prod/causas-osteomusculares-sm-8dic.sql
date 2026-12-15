-- ============================================================================================
-- Causas osteomusculares de SM en el catalogo de Causa del portal - 8-dic-2026
--
-- Base: BIOMETRICO (PDBPRD), base del portal. Tabla SERV_MED_CAT_CAUSA_CONSULTA.
--
-- Por que: la lamina 2 de CONSULTAS(1).pptx pide Osteomuscular obligatorio con las causas
-- osteomusculares (encerradas en rojo). El catalogo del portal no las tenia, asi que solo se pedia
-- con el tipo Fisioterapia. Se agregan con el MISMO texto del catalogo de SM (CatalogosNss
-- CAUSA_CONSULTA) para que cuadren con el Excel y los tableros.
-- El portal ya las reconoce (ExpedienteController.CAUSA_OSTEO y osteoRequerido en nss-search.html:
-- ALGIA|CONTUSION|CERVICAL|DORSAL|LUMBAR|FISIOTERAPIA); no hace falta otro WAR por esto.
--
-- Solo agrega; no borra ni cambia las causas que ya estan. Si alguna ya existe (sin importar
-- mayusculas) se salta. Se puede correr dos veces sin duplicar.
--
-- Correr con:  @C:\miguel\portalsalud-personal\docs\script-prod\causas-osteomusculares-sm-8dic.sql
-- Respaldo:    C:\miguel\respaldosql\causas-catalogo-antes-8dic.txt
-- Salida:      C:\miguel\causas-osteomusculares-salida.txt
-- ============================================================================================
SET LINESIZE 200 PAGESIZE 200
SET DEFINE OFF
SET SERVEROUTPUT ON
COLUMN NOMBRE FORMAT A45
COLUMN NOMBRE_USUARIO FORMAT A25

PROMPT === Respaldo del catalogo antes del cambio ===
SPOOL C:\miguel\respaldosql\causas-catalogo-antes-8dic.txt
SELECT REG_ID, NOMBRE, ACTIVO, TO_CHAR(FECHA_ALTA, 'YYYY-MM-DD HH24:MI') ALTA,
       TO_CHAR(FECHA_BAJA, 'YYYY-MM-DD HH24:MI') BAJA, NOMBRE_USUARIO
  FROM SERV_MED_CAT_CAUSA_CONSULTA
 ORDER BY REG_ID;
SPOOL OFF

SPOOL C:\miguel\causas-osteomusculares-salida.txt

PROMPT === Alta de las causas osteomusculares de SM ===
DECLARE
  TYPE t_lista IS TABLE OF VARCHAR2(200);
  causas t_lista := t_lista(
    'MT - ALGIA / MIALGIA /CONTUSION',
    'MP - ALGIA / MIALGIA /CONTUSION',
    'GRAL - ALGIA / MIALGIA /CONTUSION',
    'CERVICAL / DORSAL / LUMBAR',
    'FISIOTERAPIA');
  v_existe NUMBER;
BEGIN
  FOR i IN 1 .. causas.COUNT LOOP
    SELECT COUNT(*) INTO v_existe
      FROM SERV_MED_CAT_CAUSA_CONSULTA
     WHERE UPPER(TRIM(NOMBRE)) = UPPER(causas(i));
    IF v_existe = 0 THEN
      INSERT INTO SERV_MED_CAT_CAUSA_CONSULTA (NOMBRE, ID_USUARIO, NOMBRE_USUARIO)
      VALUES (causas(i), '747849849', 'SM 8-DIC');
      DBMS_OUTPUT.PUT_LINE('AGREGADA: ' || causas(i));
    ELSE
      DBMS_OUTPUT.PUT_LINE('YA EXISTIA (se salta): ' || causas(i));
    END IF;
  END LOOP;
  COMMIT;
END;
/

PROMPT === Catalogo despues del cambio (activas) ===
SELECT REG_ID, NOMBRE, ACTIVO, NOMBRE_USUARIO
  FROM SERV_MED_CAT_CAUSA_CONSULTA
 WHERE ACTIVO = 'Y'
 ORDER BY NOMBRE;

SPOOL OFF
