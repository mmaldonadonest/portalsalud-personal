-- ============================================================================================
-- Pretest de diciembre 2026 en la grafica «Examen medico vs Pretest» - 11-dic-2026
--
-- Base: BIOMETRICO (base del PORTAL). SOLO LECTURA: no cambia nada. Lo corre el usuario.
--
-- Por que: Servicio Medico dice no haber capturado los 25 Pretest de diciembre que marca la grafica.
-- Como cuenta la grafica (VistaPretestRepository): cada vez que alguien pulsa «Guardar» en la pantalla
-- Pre-Test se crea una copia PRETESTHIST.<fecha y hora> en SERV_MED_TAG, y CADA copia cuenta como un Pretest
-- (aunque sea la misma persona el mismo dia, o un guardado sin cambios). Ningun otro proceso crea esas copias.
-- Aqui sale cada copia: quien la guardo (CREATED_BY), cuando, a que NSS y cuantas veces se guardo ese NSS ese dia.
--
-- Correr con:  @C:\miguel\portalsalud-personal\docs\script-prod\consulta-pretest-diciembre-11dic.sql
-- Salida en:   C:\miguel\pretest-diciembre-salida.txt
-- ============================================================================================
SET LINESIZE 250
SET PAGESIZE 500
SET TRIMSPOOL ON
COLUMN USUARIO FORMAT A30
COLUMN NOMBRE FORMAT A40
COLUMN PREDIO FORMAT A20
COLUMN CUENTA FORMAT A25
COLUMN GUARDADO FORMAT A19
SPOOL C:\miguel\pretest-diciembre-salida.txt

PROMPT === 1. Total de diciembre: guardados (lo que cuenta la grafica) vs personas distintas ===
SELECT COUNT(*) GUARDADOS, COUNT(DISTINCT t.NSS) PERSONAS
  FROM SERV_MED_TAG t
 WHERE t.TYPE LIKE 'PRETESTHIST.%'
   AND t.CREATED_AT >= DATE '2026-12-01' AND t.CREATED_AT < DATE '2027-01-01';

PROMPT === 2. Por dia y usuario que guardo ===
SELECT TRUNC(t.CREATED_AT) DIA, t.CREATED_BY USUARIO, COUNT(*) GUARDADOS, COUNT(DISTINCT t.NSS) PERSONAS
  FROM SERV_MED_TAG t
 WHERE t.TYPE LIKE 'PRETESTHIST.%'
   AND t.CREATED_AT >= DATE '2026-12-01' AND t.CREATED_AT < DATE '2027-01-01'
 GROUP BY TRUNC(t.CREATED_AT), t.CREATED_BY
 ORDER BY 1, 2;

PROMPT === 3. Detalle: cada guardado (VECES_ESE_DIA > 1 = la misma persona se guardo varias veces) ===
SELECT TO_CHAR(t.CREATED_AT, 'DD/MM/YYYY HH24:MI:SS') GUARDADO,
       t.CREATED_BY USUARIO,
       t.NSS,
       emp.NOMBRE,
       emp.PREDIO,
       emp.CUENTA,
       COUNT(*) OVER (PARTITION BY t.NSS, TRUNC(t.CREATED_AT)) VECES_ESE_DIA
  FROM SERV_MED_TAG t
  LEFT JOIN SERV_MED_V_EMPLEADO emp ON emp.NSS = t.NSS
 WHERE t.TYPE LIKE 'PRETESTHIST.%'
   AND t.CREATED_AT >= DATE '2026-12-01' AND t.CREATED_AT < DATE '2027-01-01'
 ORDER BY t.CREATED_AT;

SPOOL OFF
